package net.chesscam.android.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import net.chesscam.android.recorder.Crop

/** Where a crop shows in a view that fits the whole frame in its middle; a front camera's preview is [mirrored] */
fun cropInView(crop: Crop, view: Size, mirrored: Boolean): Rect {
    val scale = minOf(view.width / crop.frameWidth, view.height / crop.frameHeight)
    val origin = Offset((view.width - crop.frameWidth * scale) / 2, (view.height - crop.frameHeight * scale) / 2)
    val x = if (mirrored) crop.frameWidth - crop.roi.x - crop.roi.width else crop.roi.x
    val shown = Rect(
        origin + Offset(x.toFloat() * scale, crop.roi.y.toFloat() * scale),
        Size(crop.roi.width.toFloat() * scale, crop.roi.height.toFloat() * scale)
    )
    // The crop's padding can go past the frame's edges
    return shown.intersect(Rect(origin, Size(crop.frameWidth * scale, crop.frameHeight * scale)))
}

/** ms as m:ss, or h:mm:ss from an hour */
fun formatTime(ms: Long): String {
    val seconds = ms / 1000
    val (h, m, s) = Triple(seconds / 3600, seconds / 60 % 60, seconds % 60)
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
