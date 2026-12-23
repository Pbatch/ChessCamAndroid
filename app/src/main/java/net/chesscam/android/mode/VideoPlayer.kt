package net.chesscam.android.mode

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.view.TextureView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.chesscam.android.recorder.Recorder

/** Plays a video file, and offers its frames to the recorder as they show. Main thread only. */
class VideoPlayer(
    context: Context,
    scope: CoroutineScope,
    private val recorder: Recorder,
    private val onEnd: () -> Unit,
    private val onError: (PlaybackException) -> Unit
) {
    private val player = ExoPlayer.Builder(context).build().apply { volume = 0f }
    private var texture: TextureView? = null

    /** The size of the video as shown, once known */
    var size by mutableStateOf<VideoSize?>(null)
        private set
    var position by mutableLongStateOf(0)
        private set
    var duration by mutableLongStateOf(0)
        private set
    var speed by mutableFloatStateOf(1f)
        private set

    init {
        player.addListener(object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                size = videoSize.takeIf { it.width > 0 && it.height > 0 }
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) onEnd()
            }

            override fun onPlayerError(error: PlaybackException) = onError(error)
        })
        scope.launch {
            while (true) {
                position = player.currentPosition
                duration = maxOf(0, player.duration)
                if (player.playbackState == Player.STATE_READY) {
                    recorder.offer(SystemClock.elapsedRealtimeNanos() / 1e6, speed.toDouble(), ::grab)
                }
                delay(TICK_MS)
            }
        }
    }

    /** The frame showing, in the video's proportions rather than the view's */
    private fun grab() = size?.let { video ->
        val shrink = minOf(1.0, MAX_SIDE / maxOf(video.shownWidth, video.height.toDouble()))
        texture?.takeIf { it.isAvailable }
            ?.getBitmap((video.shownWidth * shrink).roundToInt(), (video.height * shrink).roundToInt())
    }

    fun show(view: TextureView) {
        texture = view
        player.setVideoTextureView(view)
    }

    fun hide(view: TextureView) {
        if (texture === view) texture = null
        player.clearVideoTextureView(view)
    }

    fun load(uri: Uri) {
        size = null
        player.setMediaItem(MediaItem.fromUri(uri))
        player.prepare()
    }

    fun play() {
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
        player.play()
    }

    fun pause() = player.pause()

    fun seek(ms: Long) {
        player.seekTo(ms)
        position = ms
    }

    fun nextSpeed() {
        speed = SPEEDS[(SPEEDS.indexOf(speed) + 1) % SPEEDS.size]
        player.setPlaybackSpeed(speed)
    }

    fun release() = player.release()

    private companion object {
        const val TICK_MS = 16L
        val SPEEDS = listOf(1f, 2f, 4f)

        // Plenty for a 320x320 model, even with the board small in the frame
        const val MAX_SIDE = 1920.0
    }
}

/** The width with square pixels, as a video's may not be */
val VideoSize.shownWidth: Double get() = width * pixelWidthHeightRatio.toDouble()
