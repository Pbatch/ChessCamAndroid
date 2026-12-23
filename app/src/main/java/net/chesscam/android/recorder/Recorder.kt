package net.chesscam.android.recorder

import android.graphics.Bitmap
import android.util.Log
import java.util.concurrent.Executors
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import net.chesscam.android.vision.FrameReader
import net.chesscam.android.vision.PieceModel
import net.chesscam.core.Color
import net.chesscam.core.Detection
import net.chesscam.core.Event
import net.chesscam.core.Game
import net.chesscam.core.GameChange
import net.chesscam.core.Header
import net.chesscam.core.Roi
import net.chesscam.core.Session
import net.chesscam.core.SessionOptions
import net.chesscam.core.Step
import net.chesscam.core.detectionFromOutputs

/** A region of a frame, with the size of the frame it is in */
data class Crop(val roi: Roi, val frameWidth: Int, val frameHeight: Int)

/**
 * Reads moves off a board, a frame at a time: the Android counterpart of the web library's createRecorder. What is done
 * with each read is the Rust core's ([Session]); this decides when to read, and runs the model on its own thread.
 *
 * Starts paused. A camera or video calls [offer] for every frame it has, whether or not one is needed.
 */
class Recorder(private val model: PieceModel, options: SessionOptions) : AutoCloseable {
    // Guards everything below it. Never held while the model runs, so the UI and camera threads don't wait for it.
    private val lock = Any()
    private val session = Session(options.copy(locates = model.locates))
    private var closed = false
    private var busy = false
    private var nextRead = 0.0
    private var positionRequest: PositionRequest? = null
    private var fpsSince = 0.0
    private var fpsFrames = 0

    private val worker = Executors.newSingleThreadExecutor { Thread(it, "recorder") }
    private val reader = FrameReader()

    private val _game = MutableStateFlow(session.game())
    private val _crop = MutableStateFlow<Crop?>(null)
    private val _fps = MutableStateFlow<Double?>(null)
    private val _errors = MutableSharedFlow<Throwable?>(extraBufferCapacity = 8)

    /** The game. A later one may take back or replace recent moves, as the tracker corrects a misread. */
    val game = _game.asStateFlow()

    /** The region being read, or null while looking for the board in the whole frame */
    val crop = _crop.asStateFlow()

    /** Reads a second, about once a second while running */
    val fps = _fps.asStateFlow()

    /** A failed frame (reading carries on with the next), or null for one that was read */
    val errors = _errors.asSharedFlow()

    private class PositionRequest {
        val sum = DoubleArray(64 * 13)
        var frames = 0
        val result = CompletableDeferred<List<Double>>()
    }

    /**
     * Offers a frame, at [now] ms on any monotonic clock, from a source playing at [rate] times real time. [grab] is
     * called on this thread, and only when the frame is to be read. The bitmap must not change afterwards.
     */
    fun offer(now: Double, rate: Double = 1.0, grab: () -> Bitmap?) {
        val request: PositionRequest?
        synchronized(lock) {
            if (closed) return
            session.tick(now, rate)
            request = positionRequest
            if (busy) return
            if (request == null) {
                if (!session.playing()) {
                    fpsFrames = 0
                    _fps.value = null
                    return
                }
                if (now < nextRead) return
                val interval = 1000.0 / (MAX_FPS * rate)
                // Steps by the interval, so the frames the camera ticks on don't round the rate down, but catches up by
                // at most half an interval after a slow frame
                nextRead = maxOf(nextRead + interval, now + interval / 2)
                countFrame(now)
            }
            busy = true
        }
        val frame = try {
            grab()
        } catch (e: RuntimeException) {
            _errors.tryEmit(e)
            null
        }
        synchronized(lock) {
            // Once closed the worker takes nothing more
            if (closed || frame == null) {
                busy = false
                return
            }
            worker.execute {
                try {
                    if (request == null) readMoves(frame) else readPosition(frame, request)
                } catch (e: Exception) {
                    Log.e(TAG, "Piece detection failed", e)
                    _errors.tryEmit(e)
                } finally {
                    synchronized(lock) { busy = false }
                }
            }
        }
    }

    private fun countFrame(now: Double) {
        if (fpsFrames == 0) {
            fpsSince = now
        } else if (now - fpsSince >= 1000) {
            _fps.value = 1000 * fpsFrames / (now - fpsSince)
            fpsSince = now
            fpsFrames = 0
        }
        fpsFrames++
    }

    private fun detect(frame: Bitmap, roi: Roi?): Detection {
        val outputs = model.run(reader.read(frame, roi))
        return detectionFromOutputs(
            outputs.probs.asList(),
            outputs.centroids?.asList(),
            outputs.positions?.asList(),
            roi ?: Roi(0.0, 0.0, frame.width.toDouble(), frame.height.toDouble())
        )
    }

    private fun readMoves(frame: Bitmap) {
        val width = frame.width.toDouble()
        val height = frame.height.toDouble()

        // Null once closed, as the session may be freed while the model runs
        fun <T> withSession(block: (Session) -> T): T? = synchronized(lock) { if (closed) null else block(session) }

        val (epoch, crop) = withSession { it.epoch() to it.crop() } ?: return
        val first = detect(frame, crop)
        withSession {
            val step = it.onRead(epoch, first, width, height)
            handle(step, frame)
            step
        }.let { step ->
            // While looking for the board, a rough fit of the whole frame proposes a crop to read the frame again in
            if (step is Step.ReadAgain) {
                val second = detect(frame, step.roi)
                withSession { handle(it.onReread(epoch, second, width, height), frame) }
            }
        }
    }

    /** Called with the lock held, so the game shown is always the session's latest */
    private fun handle(step: Step, frame: Bitmap) {
        when (step) {
            is Step.Read -> {
                show(step.events, frame.width, frame.height)
                _errors.tryEmit(null)
            }

            Step.NonFinite -> Log.w(TAG, "Skipped a frame with non-finite probabilities")

            // Read before the board was looked for afresh, or paused while the frame was read
            Step.Ignored, is Step.ReadAgain -> Unit
        }
    }

    private fun show(events: List<Event>, width: Int, height: Int) {
        for (event in events) {
            when (event) {
                is Event.Update -> _game.value = event.game
                is Event.Crop -> _crop.value = event.roi?.let { Crop(it, width, height) }
                is Event.Orientation -> Unit
            }
        }
    }

    private fun readPosition(frame: Bitmap, request: PositionRequest) {
        val crop = synchronized(lock) { if (closed) return else session.crop() }
        detect(frame, crop).update.forEachIndexed { i, p -> request.sum[i] += p / POSITION_FRAMES }
        request.frames++
        if (request.frames == POSITION_FRAMES) {
            synchronized(lock) { if (positionRequest === request) positionRequest = null }
            request.result.complete(request.sum.asList())
        }
    }

    /** The board's 64x13 state in square order, averaged over the next few frames. Meant for while paused. */
    suspend fun readState(): List<Double> {
        val request = PositionRequest()
        synchronized(lock) {
            check(!closed) { "The recorder is closed" }
            positionRequest?.result?.cancel()
            positionRequest = request
        }
        try {
            return request.result.await()
        } finally {
            synchronized(lock) { if (positionRequest === request) positionRequest = null }
        }
    }

    private inline fun ifOpen(block: () -> Unit) = synchronized(lock) { if (!closed) block() }

    /** Starts or resumes reading. A pause counts as no time at all, for move times or for corrections. */
    fun start() = ifOpen { session.start() }

    fun pause() = ifOpen { session.pause() }

    /** Looks for the board afresh, e.g. in a new video */
    fun resetCrop() = ifOpen { show(session.resetCrop(), 0, 0) }

    /** The side the user plays in play mode, or null to read whichever side is to move */
    fun setColor(color: Color?) = ifOpen { session.setColor(color) }

    /** Changes the game other than by the board; the tracker starts again from it */
    fun setGame(change: GameChange) = ifOpen { if (session.setGame(change)) _game.value = session.game() }

    /** Starts a new game, and the tracker afresh, from [start] or the game's own start position */
    fun reset(start: String? = null) = ifOpen {
        session.reset(start)
        _game.value = session.game()
    }

    /** Stops for good; the other methods then do nothing */
    override fun close() = ifOpen {
        closed = true
        positionRequest?.result?.cancel()
        session.close()
        worker.shutdown()
    }

    companion object {
        private const val TAG = "Recorder"

        /**
         * Reads a second at normal speed. The phone can do far more, but the trackers were tuned at the web app's 4, so
         * check a higher rate on the video benchmarks (ChessCamResearch) before raising this.
         */
        const val MAX_FPS = 4.0
        private const val POSITION_FRAMES = 3
    }
}

/** The game as PGN, with each move's time, if timed */
fun Game.toPgn(headers: List<Header> = emptyList()): String = net.chesscam.core.makePgn(this, headers)
