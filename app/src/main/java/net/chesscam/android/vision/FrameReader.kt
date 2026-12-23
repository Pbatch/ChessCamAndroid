package net.chesscam.android.vision

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import java.nio.ByteBuffer
import java.nio.ByteOrder
import net.chesscam.core.Roi

/** How many times a region can be halved before it is smaller than the model's input */
fun halvings(width: Double, height: Double, size: Int = PieceModel.SIZE): Int {
    var count = 0
    var shorter = minOf(width, height)
    while (shorter >= 2 * size) {
        shorter /= 2
        count++
    }
    return count
}

/**
 * Crops a frame to a region and resizes it to the model's input, as the web app's canvas does (getPixels in the
 * recorder's model.ts). The model was trained on square-resized images, so the aspect ratio isn't kept, and whatever of
 * the region is past the frame's edges is black. Not thread-safe: the bitmaps are reused.
 */
class FrameReader {
    private val output = Bitmap.createBitmap(PieceModel.SIZE, PieceModel.SIZE, Bitmap.Config.ARGB_8888)
    private val outputCanvas = Canvas(output)
    private val halves = mutableListOf<Bitmap>()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    // Despite its name, ARGB_8888 is RGBA in memory, which is what the model takes
    private val pixels = ByteBuffer.allocateDirect(PieceModel.SIZE * PieceModel.SIZE * 4).order(ByteOrder.nativeOrder())

    /** The region of the frame (all of it when null) as the model takes it. Valid until the next read. */
    fun read(frame: Bitmap, roi: Roi?): ByteBuffer {
        val region = roi ?: Roi(0.0, 0.0, frame.width.toDouble(), frame.height.toDouble())
        // Bilinear sampling skips pixels when it shrinks more than 2x, so the frame is halved (which averages) first,
        // like the browser's high-quality smoothing
        var source = frame
        for (level in 0 until halvings(region.width, region.height)) {
            source = halve(source, level)
        }
        val sx = PieceModel.SIZE / region.width
        val sy = PieceModel.SIZE / region.height
        val left = -region.x * sx
        val top = -region.y * sy
        outputCanvas.drawColor(Color.BLACK)
        outputCanvas.drawBitmap(
            source,
            null,
            RectF(
                left.toFloat(),
                top.toFloat(),
                (left + frame.width * sx).toFloat(),
                (top + frame.height * sy).toFloat()
            ),
            paint
        )
        pixels.rewind()
        output.copyPixelsToBuffer(pixels)
        return pixels
    }

    private fun halve(source: Bitmap, level: Int): Bitmap {
        val width = maxOf(1, source.width / 2)
        val height = maxOf(1, source.height / 2)
        val kept = halves.getOrNull(level)
        val target = if (kept != null && kept.width == width && kept.height == height) {
            kept
        } else {
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                if (kept == null) halves.add(it) else halves[level] = it
            }
        }
        Canvas(target).drawBitmap(source, null, RectF(0f, 0f, width.toFloat(), height.toFloat()), paint)
        return target
    }
}
