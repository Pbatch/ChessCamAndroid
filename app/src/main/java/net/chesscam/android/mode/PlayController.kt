package net.chesscam.android.mode

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.chesscam.android.R
import net.chesscam.android.lichess.ClockTimes
import net.chesscam.android.lichess.LichessClient
import net.chesscam.android.lichess.LichessException
import net.chesscam.android.lichess.LichessGameState
import net.chesscam.android.lichess.OngoingGame
import net.chesscam.android.lichess.describeLichessError
import net.chesscam.android.recorder.Recorder
import net.chesscam.core.Color
import net.chesscam.core.Game
import net.chesscam.core.GameBoard
import net.chesscam.core.GameChange
import net.chesscam.core.startFen

/** Lichess's clock, with when it was received ([SystemClock.elapsedRealtime]) so it can be counted down */
data class PlayClock(val times: ClockTimes, val turn: Color, val running: Boolean, val receivedAt: Long) {
    fun remaining(color: Color, now: Long): Long {
        val time = if (color == Color.WHITE) times.white else times.black
        return if (running && color == turn) maxOf(0, time - (now - receivedAt)) else time
    }
}

/** The side to move in a FEN */
fun turnOf(fen: String): Color = if (fen.split(" ").getOrNull(1) == "b") Color.BLACK else Color.WHITE

/** Plays the board's moves in a Lichess game, and brings the opponent's to the recorder. */
class PlayController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val lichess: LichessClient,
    private val token: String,
    private val recorder: Recorder,
    private val errors: Errors
) {
    var selected by mutableStateOf<OngoingGame?>(null)
        private set
    var clock by mutableStateOf<PlayClock?>(null)
        private set
    private var following: Job? = null

    suspend fun games(): List<OngoingGame> = lichess.ongoingGames(token)

    fun select(game: OngoingGame) {
        if (game.id == selected?.id) return
        // Also stops retrying a move for the game being left
        following?.cancel()
        clock = null
        errors.clear(ErrorSource.STREAM)
        errors.clear(ErrorSource.MOVE)
        selected = game
        // The game's start and moves come from its stream
        recorder.reset(startFen())
        recorder.setColor(game.color)
        following = scope.launch { follow(game) }
    }

    private suspend fun follow(game: OngoingGame) = coroutineScope {
        val sending = launch { sendMoves(game) }
        lichess.followGame(
            token,
            game.id,
            onState = { state ->
                // The lines are read on an IO thread, but this state is the UI's
                withContext(Dispatchers.Main) { onState(game, state) }
            },
            onDisconnect = { error, reconnecting ->
                val message = context.getString(R.string.play_lostConnection, context.describeLichessError(error))
                val shown = if (reconnecting) context.getString(R.string.play_reconnecting, message) else message
                errors.show(ErrorSource.STREAM, shown)
            }
        )
        // The game is over, or can't be followed, so there is nothing to send to
        sending.cancel()
    }

    private fun onState(game: OngoingGame, state: LichessGameState) {
        // A game left while this waited
        if (selected?.id != game.id) return
        try {
            val start = state.start ?: startFen()
            val turn = sync(start, state.moves, game.color)
            clock = state.clock?.let { PlayClock(it, turn, state.ongoing, SystemClock.elapsedRealtime()) }
            errors.clear(ErrorSource.STREAM)
        } catch (e: Exception) {
            // The stream carries on, as a reconnect would only send the same event again
            Log.e(TAG, "Unable to handle a Lichess game event", e)
            errors.show(ErrorSource.STREAM, context.getString(R.string.play_followFailed))
        }
    }

    /**
     * Brings the recorder's game in line with Lichess's, and returns the side to move. Lichess is the truth, except for
     * moves it hasn't seen yet, which are the user's, still being sent.
     */
    private fun sync(start: String, moves: List<String>, color: Color): Color = GameBoard(start).use { board ->
        for (move in moves) {
            check(board.playUci(move)) { context.getString(R.string.app_illegalMove, move) }
        }
        val turn = turnOf(board.fen())
        val local = recorder.game.value
        if (!isAhead(local, start, board.history().map { it.san }, turn == color)) {
            recorder.setGame(GameChange(board.moves(), start, true, emptyList()))
        }
        turn
    }

    /** Whether the recorder already has all of Lichess's moves */
    private fun isAhead(local: Game, start: String, remote: List<String>, usersTurn: Boolean): Boolean {
        if (local.start != start) return false
        val sans = GameBoard.fromMoves(local.moves, start).use { board -> board.history().map { it.san } }
        // If the camera saw the opponent's move before Lichess sent it, it is still set, so the tracker starts again
        // for the user's turn
        val needsRestart = sans.size == remote.size && !local.fromOpponent && usersTurn
        return !needsRestart && sans.size >= remote.size && sans.subList(0, remote.size) == remote
    }

    private suspend fun sendMoves(game: OngoingGame) {
        var sent: String? = null
        recorder.game.collect { position ->
            // Only the user's moves are sent, so the last one is the user's when it is the opponent's turn
            val own = position.lastMove.isNotEmpty() && !position.fromOpponent && turnOf(position.fen) != game.color
            if (own && position.moves != sent) {
                sent = position.moves
                sendMove(game.id, position.lastMove)
            }
        }
    }

    private suspend fun sendMove(gameId: String, move: String) {
        try {
            lichess.playMoveUntilSent(token, gameId, move) { error ->
                errors.show(ErrorSource.MOVE, context.getString(R.string.play_retrying, describe(move, error)))
            }
            errors.clear(ErrorSource.MOVE)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errors.show(ErrorSource.MOVE, describe(move, e))
        }
    }

    /** Lichess refuses a move with a 400, which most often means the board doesn't match its game */
    private fun describe(move: String, error: Exception): String = when {
        error !is LichessException || error.status != 400 ->
            context.getString(R.string.play_sendFailed, context.describeLichessError(error))

        error.reason.isEmpty() -> context.getString(R.string.play_refused, move)

        else -> context.getString(R.string.play_refusedReason, move, error.reason)
    }

    private companion object {
        const val TAG = "Play"
    }
}
