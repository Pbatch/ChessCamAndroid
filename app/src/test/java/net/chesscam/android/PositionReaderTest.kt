package net.chesscam.android

import net.chesscam.android.vision.PositionReader
import net.chesscam.core.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class PositionReaderTest {
    private val labels = "bknpqrBKNPQR."

    /** A state sure of each square of a FEN's placement */
    private fun stateOf(placement: String): MutableList<Double> {
        val state = MutableList(64 * 13) { 0.001 }
        placement.split("/").forEachIndexed { row, rank ->
            val squares = rank.flatMap { c -> if (c.isDigit()) List(c.digitToInt()) { '.' } else listOf(c) }
            squares.forEachIndexed { file, c -> state[(8 * (7 - row) + file) * 13 + labels.indexOf(c)] = 0.9 }
        }
        return state
    }

    @Test
    fun `reads back a position`() {
        val placement = "r1bqk2r/pppp1ppp/2n2n2/2b1p3/2B1P3/2N2N2/PPPP1PPP/R1BQK2R"
        assertEquals("$placement b - - 0 1", PositionReader.fen(stateOf(placement), Color.BLACK))
    }

    @Test
    fun `gives each side one king`() {
        // A second, less likely white king on a1 becomes the next best piece there
        val state = stateOf("4k3/8/8/8/8/8/8/K3K3")
        state[labels.indexOf('K')] = 0.5
        state[labels.indexOf('Q')] = 0.4
        assertEquals("4k3/8/8/8/8/8/8/Q3K3", PositionReader.placement(state))
    }

    @Test
    fun `parts kings on the same square`() {
        val state = stateOf("8/8/8/8/8/8/8/4K3")
        state[4 * 13 + labels.indexOf('k')] = 0.95
        state[60 * 13 + labels.indexOf('k')] = 0.6
        assertEquals("4k3/8/8/8/8/8/8/4K3", PositionReader.placement(state))
    }

    @Test
    fun `puts no pawns on the back ranks`() {
        assertEquals("4k3/8/8/8/8/8/P7/4K3", PositionReader.placement(stateOf("P3k3/8/8/8/8/8/P7/4K3")))
    }
}
