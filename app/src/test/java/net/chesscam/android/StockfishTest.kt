package net.chesscam.android

import net.chesscam.android.engine.Analysis
import net.chesscam.android.engine.Score
import net.chesscam.android.engine.Search
import net.chesscam.android.engine.parseScore
import net.chesscam.android.engine.short
import net.chesscam.android.engine.toWhite
import net.chesscam.android.engine.winningChances
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private const val START = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
private const val AFTER_E4 = "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1"

// Fool's mate: White is mated
private const val MATED = "rnb1kbnr/pppp1ppp/8/4p3/6Pq/5P2/PPPPP2P/RNBQKBNR w KQkq - 1 3"

class StockfishTest {
    private val sent = mutableListOf<String>()
    private val search = Search { sent += it }

    private fun takeSent() = sent.toList().also { sent.clear() }

    @Test
    fun `reads scores`() {
        assertEquals(Score(31), parseScore("info depth 20 seldepth 27 multipv 1 score cp 31 nodes 9 pv e2e4 e7e5"))
        assertEquals(Score(-2, mate = true), parseScore("info depth 5 score mate -2 pv h7h8"))
    }

    @Test
    fun `skips bounds and lines without a score`() {
        assertNull(parseScore("info depth 18 score cp 40 lowerbound pv e2e4"))
        assertNull(parseScore("info depth 18 currmove e2e4 currmovenumber 1"))
        assertNull(parseScore("info string NNUE evaluation enabled"))
        assertNull(parseScore("info depth 18 score"))
        assertNull(parseScore("bestmove e2e4"))
    }

    @Test
    fun `turns Black's scores to White's`() {
        assertEquals(Score(30), Score(30).toWhite(START))
        assertEquals(Score(-30), Score(30).toWhite(AFTER_E4))
        assertEquals(Score(-2, mate = true), Score(2, mate = true).toWhite(AFTER_E4))
    }

    @Test
    fun `shortens scores for the bar`() {
        assertEquals("1.8", Score(-184).short())
        assertEquals("12", Score(1249).short())
        assertEquals("M3", Score(-3, mate = true).short())
        assertEquals("#", Score(0, mate = true).short())
    }

    @Test
    fun `gives Lichess's winning chances`() {
        fun chances(score: Score, fen: String = START) = Analysis(fen, score).winningChances
        assertEquals(0.0, chances(Score(0)), 1e-9)
        assertEquals(0.5023, chances(Score(300)), 1e-4)
        assertEquals(chances(Score(1000)), chances(Score(5000)), 0.0)
        assertEquals(-0.9987, chances(Score(-1, mate = true)), 1e-4)
        assertEquals(chances(Score(10, mate = true)), chances(Score(15, mate = true)), 0.0)
        assertEquals(-1.0, chances(Score(0, mate = true), MATED), 0.0)
        assertEquals(1.0, chances(Score(0, mate = true), AFTER_E4), 0.0)
    }

    @Test
    fun `waits for the engine, then analyses the latest position`() {
        search.start()
        search.analyse(START)
        search.analyse(AFTER_E4)
        assertEquals(listOf("uci"), takeSent())
        search.onLine("uciok")
        assertEquals(listOf("position fen $AFTER_E4", "go depth 20"), takeSent())
        assertEquals(Analysis(AFTER_E4, Score(-25)), search.onLine("info depth 9 score cp 25 pv e7e5"))
    }

    @Test
    fun `ignores the old search until it has stopped`() {
        search.analyse(START)
        search.onLine("uciok")
        takeSent()
        search.analyse(AFTER_E4)
        assertEquals(listOf("stop"), takeSent())
        assertNull(search.onLine("info depth 10 score cp 31 pv e2e4"))
        search.onLine("bestmove e2e4")
        assertEquals(listOf("position fen $AFTER_E4", "go depth 20"), takeSent())
    }

    @Test
    fun `starts a new position once the last is finished`() {
        search.analyse(START)
        search.onLine("uciok")
        search.onLine("bestmove e2e4")
        takeSent()
        search.analyse(START)
        assertEquals(emptyList<String>(), takeSent())
        search.analyse(AFTER_E4)
        assertEquals(listOf("position fen $AFTER_E4", "go depth 20"), takeSent())
    }
}
