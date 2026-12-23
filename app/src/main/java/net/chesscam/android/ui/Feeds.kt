package net.chesscam.android.ui

import android.graphics.Bitmap
import android.graphics.Matrix
import android.hardware.display.DisplayManager
import android.os.SystemClock
import android.util.Log
import android.util.Size
import android.view.TextureView
import androidx.camera.core.AspectRatio
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import net.chesscam.android.mode.VideoPlayer
import net.chesscam.android.mode.shownWidth
import net.chesscam.android.recorder.Recorder

/** The frame the way up it shows. Coordinates in it are the session's video pixels. */
private fun upright(image: ImageProxy): Bitmap {
    val bitmap = image.toBitmap()
    val degrees = image.imageInfo.rotationDegrees
    if (degrees == 0) return bitmap
    val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, false)
}

/** The camera's preview, whose frames also go to the recorder */
@Composable
fun CameraFeed(recorder: Recorder, front: Boolean, onError: (Exception) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val currentOnError = rememberUpdatedState(onError)
    val view = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FIT_CENTER } }

    LaunchedEffect(recorder, front, lifecycle) {
        // The same shape for both, so the recorder sees what the preview shows
        fun shape() = ResolutionSelector.Builder().setAspectRatioStrategy(
            AspectRatioStrategy(AspectRatio.RATIO_16_9, AspectRatioStrategy.FALLBACK_RULE_AUTO)
        )
        val preview = Preview.Builder().setResolutionSelector(shape().build()).build()
        val frameSize = ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(shape().setResolutionStrategy(frameSize).build())
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
        // Turning a landscape phone right round isn't a configuration change, so it is watched for here
        val displays = context.getSystemService(DisplayManager::class.java)
        val turned = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(id: Int) = Unit
            override fun onDisplayRemoved(id: Int) = Unit
            override fun onDisplayChanged(id: Int) {
                view.display?.let { analysis.targetRotation = it.rotation }
            }
        }
        val executor = Executors.newSingleThreadExecutor { Thread(it, "camera") }
        var provider: ProcessCameraProvider? = null
        try {
            provider = ProcessCameraProvider.awaitInstance(context)
            preview.surfaceProvider = view.surfaceProvider
            view.display?.let { analysis.targetRotation = it.rotation }
            displays.registerDisplayListener(turned, null)
            analysis.setAnalyzer(executor) { image ->
                image.use { recorder.offer(SystemClock.elapsedRealtimeNanos() / 1e6) { upright(it) } }
            }
            val camera = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            provider.bindToLifecycle(lifecycle, camera, preview, analysis)
            awaitCancellation()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Camera", "Unable to start the camera", e)
            currentOnError.value(e)
        } finally {
            displays.unregisterDisplayListener(turned)
            provider?.unbind(preview, analysis)
            analysis.clearAnalyzer()
            executor.shutdown()
        }
    }
    AndroidView({ view }, modifier)
}

/** The video in the middle, in its own shape */
@Composable
fun VideoFeed(player: VideoPlayer, modifier: Modifier = Modifier) {
    val shape = player.size?.let { (it.shownWidth / it.height).toFloat() } ?: (16f / 9)
    Box(modifier, contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { TextureView(it).also(player::show) },
            onRelease = player::hide,
            modifier = Modifier.aspectRatio(shape)
        )
    }
}
