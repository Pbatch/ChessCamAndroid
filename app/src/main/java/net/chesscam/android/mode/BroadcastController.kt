package net.chesscam.android.mode

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import net.chesscam.android.R
import net.chesscam.android.lichess.LichessClient
import net.chesscam.android.lichess.Study
import net.chesscam.android.lichess.describeLichessError
import net.chesscam.android.lichess.isTransient
import net.chesscam.android.recorder.Recorder
import net.chesscam.android.recorder.toPgn
import net.chesscam.core.Header

/** Pushes the game to a round of the user's Lichess broadcast, whenever it changes. */
class BroadcastController(
    private val context: Context,
    scope: CoroutineScope,
    private val lichess: LichessClient,
    private val token: String,
    recorder: Recorder,
    private val errors: Errors
) {
    var round by mutableStateOf<Study?>(null)
    var board by mutableStateOf<Int?>(null)
    var timeControl by mutableStateOf(TimeControl.UNKNOWN)

    private data class Target(val round: Study, val board: Int, val timeControl: TimeControl)

    private val target get() = round?.let { round -> board?.let { Target(round, it, timeControl) } }

    init {
        scope.launch {
            // One push at a time, so an older game can't land after a newer one. Each has the whole game, so those
            // that come up meanwhile can be skipped but for the last.
            snapshotFlow { target }.filterNotNull()
                .combine(recorder.game) { target, game -> target to game }
                .conflate()
                .collect { (target, game) -> push(target, game.toPgn(headers(target.board, target.timeControl))) }
        }
    }

    suspend fun rounds(): List<Study> = lichess.rounds(token)

    private suspend fun push(target: Target, pgn: String) {
        try {
            lichess.pushRound(token, target.round.id, pgn)
            errors.clear(ErrorSource.BROADCAST)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Broadcast", "Unable to push the round", e)
            val message = context.getString(R.string.broadcast_updateFailed, context.describeLichessError(e))
            // The next move's push has the whole game, so it catches the broadcast up
            val shown = if (isTransient(e)) context.getString(R.string.broadcast_willRetry, message) else message
            errors.show(ErrorSource.BROADCAST, shown)
        }
    }

    companion object {
        const val BOARDS = 64

        fun headers(board: Int, timeControl: TimeControl) = listOf(
            Header("Site", "$board"),
            Header("White", "White $board"),
            Header("Black", "Black $board"),
            Header("Board", "$board"),
            Header("TimeControl", timeControl.tag),
            Header("Annotator", "ChessCam")
        )
    }
}
