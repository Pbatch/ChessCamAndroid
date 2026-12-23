package net.chesscam.android.mode

import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import net.chesscam.android.ChessCamApplication
import net.chesscam.android.R
import net.chesscam.android.engine.Analysis
import net.chesscam.android.engine.stockfish
import net.chesscam.android.lichess.Study
import net.chesscam.android.lichess.User
import net.chesscam.android.lichess.describeLichessError
import net.chesscam.android.recorder.Recorder
import net.chesscam.android.recorder.toPgn
import net.chesscam.android.vision.PieceModel
import net.chesscam.android.vision.PositionReader
import net.chesscam.core.ChessException
import net.chesscam.core.Color
import net.chesscam.core.GameBoard
import net.chesscam.core.SessionOptions
import net.chesscam.core.startFen

/** Where an error that stays up came from, so only that source clears it */
enum class ErrorSource { STREAM, MOVE, BROADCAST, ENGINE }

/** The errors showing. Main thread only. */
class Errors {
    private val shown = mutableStateMapOf<ErrorSource, String>()
    val messages: Map<ErrorSource, String> get() = shown

    fun show(source: ErrorSource, message: String) {
        shown[source] = message
    }

    fun clear(source: ErrorSource) {
        shown.remove(source)
    }
}

/** One visit to a mode's screen, which starts a new game */
class ModeViewModel(private val app: ChessCamApplication, val mode: Mode, model: PieceModel, user: User?) :
    ViewModel() {
    val recorder = Recorder(
        model,
        SessionOptions(timed = mode == Mode.RECORD || mode == Mode.BROADCAST, play = mode == Mode.PLAY)
    )
    val errors = Errors()

    /** What last happened, a line each */
    var status by mutableStateOf<List<String>>(emptyList())
        private set
    var playing by mutableStateOf(false)
        private set

    /** ms spent recording this game */
    var elapsed by mutableLongStateOf(0)
        private set
    private var timer: Job? = null
    private var detectionFailed = false

    val play = if (mode == Mode.PLAY && user != null) {
        PlayController(app, viewModelScope, app.lichess, user.token, recorder, errors)
    } else {
        null
    }
    val broadcast = if (mode == Mode.BROADCAST && user != null) {
        BroadcastController(app, viewModelScope, app.lichess, user.token, recorder, errors)
    } else {
        null
    }
    val video = if (mode == Mode.UPLOAD) {
        VideoPlayer(app, viewModelScope, recorder, onEnd = ::pause, onError = {
            Log.e(TAG, "Unable to play the video", it)
            pause()
            videoLoaded = false
            say(R.string.video_loadFailed)
        })
    } else {
        null
    }
    var videoLoaded by mutableStateOf(false)
        private set

    /** Whether Stockfish's eval bar shows */
    var engineOn by mutableStateOf(false)
        private set

    /** Stockfish's latest, kept while it starts on the next position */
    var analysis by mutableStateOf<Analysis?>(null)
        private set
    private var engine: Job? = null

    /** Why reading can't start: the moves would have nowhere to go, or come from nowhere */
    val blocked: Int?
        get() = when {
            playing -> null

            play != null && play.selected == null -> R.string.camera_selectGameFirst

            broadcast != null && (broadcast.round == null || broadcast.board == null) ->
                R.string.camera_selectStudyBoardFirst

            video != null && !videoLoaded -> R.string.video_choose

            else -> null
        }

    init {
        // Off for the camera modes until asked for, as the players at the board could see it
        if (mode == Mode.UPLOAD) switchEngine(true)
        viewModelScope.launch {
            recorder.errors.collect { error ->
                if (error != null) {
                    detectionFailed = true
                    status = listOf(app.getString(R.string.detection_failed), error.message ?: error.toString())
                } else if (detectionFailed) {
                    detectionFailed = false
                    status = emptyList()
                }
            }
        }
    }

    fun say(@StringRes line: Int, vararg details: String) {
        status = listOf(app.getString(line), *details)
    }

    fun switchEngine(on: Boolean) {
        // It would help in a live Lichess game
        if (on == engineOn || mode == Mode.PLAY) return
        engineOn = on
        engine?.cancel()
        analysis = null
        if (!on) return
        errors.clear(ErrorSource.ENGINE)
        engine = viewModelScope.launch {
            try {
                val fens = recorder.game.map { it.fen }.distinctUntilChanged()
                stockfish("${app.applicationInfo.nativeLibraryDir}/libstockfish.so", fens).collect { analysis = it }
            } catch (e: IOException) {
                Log.e(TAG, "Stockfish failed", e)
                engineOn = false
                analysis = null
                errors.show(ErrorSource.ENGINE, app.getString(R.string.app_engineFailed))
            }
        }
    }

    fun togglePlaying() = if (playing) pause() else start()

    private fun start() {
        if (blocked != null || playing) return
        playing = true
        status = emptyList()
        recorder.start()
        video?.play()
        // Like the moves' times, it starts again on a game without moves
        val base = if (recorder.game.value.moves.isEmpty()) 0 else elapsed
        val since = SystemClock.elapsedRealtime()
        timer = viewModelScope.launch {
            while (true) {
                elapsed = base + SystemClock.elapsedRealtime() - since
                delay(250)
            }
        }
    }

    fun pause() {
        if (!playing) return
        playing = false
        recorder.pause()
        video?.pause()
        timer?.cancel()
    }

    /** Takes back every move. A video's tracker can be reset as it plays, where another game starts. */
    fun reset() {
        if (video == null) pause()
        recorder.reset()
        elapsed = 0
        say(R.string.camera_wasReset)
    }

    fun loadVideo(uri: Uri) {
        val video = video ?: return
        pause()
        // Another video shows another game, from another place
        recorder.reset(startFen())
        recorder.resetCrop()
        status = emptyList()
        videoLoaded = true
        video.load(uri)
    }

    fun setStandardPosition() {
        recorder.reset(startFen())
        say(R.string.position_set)
    }

    /** Reads the position on the board, and starts a new game from it with [turn] to move */
    fun detectPosition(turn: Color) {
        viewModelScope.launch {
            val state = withTimeoutOrNull(POSITION_TIMEOUT_MS) { recorder.readState() }
            if (state == null) {
                say(R.string.position_detectFailed)
                return@launch
            }
            val fen = PositionReader.fen(state, turn)
            try {
                // Checks the position is one that can be played from
                GameBoard(fen).close()
                recorder.reset(fen)
                say(R.string.position_set)
            } catch (e: ChessException.Illegal) {
                val problem = when (e.reason) {
                    "empty" -> R.string.position_errors_empty
                    "kings" -> R.string.position_errors_kings
                    "opposite-check" -> R.string.position_errors_oppositeCheck
                    "pawns-on-backrank" -> R.string.position_errors_pawnsOnBackrank
                    else -> null
                }
                say(R.string.position_invalid, if (problem == null) e.reason else app.getString(problem))
            }
        }
    }

    val pgn: String get() = recorder.game.value.toPgn()

    /** Runs a Lichess request, showing [failure] and why if it fails */
    private fun request(@StringRes failure: Int, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, app.getString(failure), e)
                say(failure, app.describeLichessError(e))
            }
        }
    }

    fun openInLichess(open: (Uri) -> Unit) = request(R.string.export_openFailed) {
        open(Uri.parse(app.lichess.importGame(pgn)))
        say(R.string.export_opened)
    }

    suspend fun studies(user: User): List<Study> = app.lichess.studies(user.token, user.username)

    fun addToStudy(user: User, study: Study) = request(R.string.export_exportFailed) {
        val name = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HH-mm-ss"))
        app.lichess.addToStudy(user.token, study.id, name, pgn)
        say(R.string.export_exported, "\"${study.name}/$name\"")
    }

    override fun onCleared() {
        video?.release()
        recorder.close()
    }

    private companion object {
        const val TAG = "Mode"
        const val POSITION_TIMEOUT_MS = 5000L
    }
}
