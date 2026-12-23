package net.chesscam.android

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import net.chesscam.android.lichess.ClockTimes
import net.chesscam.android.mode.PlayClock
import net.chesscam.android.mode.TimeControl
import net.chesscam.android.recorder.Crop
import net.chesscam.android.ui.cropInView
import net.chesscam.android.ui.formatTime
import net.chesscam.android.ui.piecesOf
import net.chesscam.android.vision.halvings
import net.chesscam.core.Color
import net.chesscam.core.Roi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UiTest {
    private val crop = Crop(Roi(100.0, 50.0, 200.0, 300.0), 1280, 720)

    @Test
    fun `maps a crop to a letterboxed preview`() {
        // 1280x720 fits 640x480 at half size, with bars of 60 above and below
        assertEquals(Rect(50f, 85f, 150f, 235f), cropInView(crop, Size(640f, 480f), mirrored = false))
        assertEquals(Rect(490f, 85f, 590f, 235f), cropInView(crop, Size(640f, 480f), mirrored = true))
    }

    @Test
    fun `keeps a crop's padding inside the picture`() {
        val past = Crop(Roi(-100.0, -100.0, 2000.0, 2000.0), 1280, 720)
        assertEquals(Rect(0f, 60f, 640f, 420f), cropInView(past, Size(640f, 480f), mirrored = false))
    }

    @Test
    fun `halves a region until it is less than twice the input`() {
        assertEquals(0, halvings(500.0, 639.0))
        assertEquals(1, halvings(1280.0, 720.0))
        assertEquals(2, halvings(1280.0, 1280.0))
    }

    @Test
    fun `reads pieces from a FEN`() {
        assertEquals(mapOf("e8" to 'k', "a1" to 'R', "e1" to 'K'), piecesOf("4k3/8/8/8/8/8/8/R3K3 w Q - 0 1"))
    }

    @Test
    fun `formats times`() {
        assertEquals("0:05", formatTime(5_999))
        assertEquals("1:01:01", formatTime(3_661_000))
    }

    @Test
    fun `counts down only the side to move`() {
        val clock = PlayClock(ClockTimes(10_000, 20_000), Color.WHITE, running = true, receivedAt = 1_000)
        assertEquals(7_000, clock.remaining(Color.WHITE, 4_000))
        assertEquals(20_000, clock.remaining(Color.BLACK, 4_000))
        assertEquals(0, clock.remaining(Color.WHITE, 60_000))
        assertEquals(10_000, clock.copy(running = false).remaining(Color.WHITE, 4_000))
    }

    @Test
    fun `writes time controls as PGN does`() {
        assertEquals("900+10", TimeControl.of(15, 10).tag)
        assertEquals("15+10", TimeControl.of(15, 10).name)
        assertNull(TimeControl.NO_CLOCK.name)
        assertNull(TimeControl.UNKNOWN.name)
    }
}
