package net.chesscam.android

import java.io.IOException
import net.chesscam.android.lichess.ClockTimes
import net.chesscam.android.lichess.GameStreamParser
import net.chesscam.android.lichess.LichessClient
import net.chesscam.android.lichess.LichessException
import net.chesscam.android.lichess.LichessGameState
import net.chesscam.android.lichess.Pkce
import net.chesscam.android.lichess.isTransient
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LichessTest {
    private fun full(clock: String, fen: String = "startpos") = JSONObject(
        """{"type":"gameFull","initialFen":"$fen","clock":$clock,
            "state":{"type":"gameState","moves":"","wtime":600000,"btime":600000,"status":"started"}}"""
    )

    private val move = JSONObject(
        """{"type":"gameState","moves":"e2e4 e7e5","wtime":590000,"btime":595000,"status":"mate"}"""
    )

    @Test
    fun `challenge matches RFC 7636's example`() {
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            Pkce.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk")
        )
    }

    @Test
    fun `follows a game's stream`() {
        val parser = GameStreamParser()
        val timed = """{"initial":600000,"increment":0}"""
        assertEquals(LichessGameState(null, emptyList(), ClockTimes(600000, 600000), true), parser.parse(full(timed)))
        assertNull(parser.parse(JSONObject("""{"type":"chatLine","text":"hi"}""")))
        assertEquals(
            LichessGameState(null, listOf("e2e4", "e7e5"), ClockTimes(590000, 595000), false),
            parser.parse(move)
        )
    }

    @Test
    fun `an untimed game has no clock, and keeps its start position`() {
        val parser = GameStreamParser()
        val fen = "4k3/8/8/8/8/8/8/4K2R w K - 0 1"
        parser.parse(full("null", fen))
        val state = checkNotNull(parser.parse(move))
        assertNull(state.clock)
        assertEquals(fen, state.start)
    }

    @Test
    fun `a move before the game is an error`() {
        assertThrows(IllegalStateException::class.java) { GameStreamParser().parse(move) }
    }

    @Test
    fun `retries only what may work later`() {
        assertTrue(isTransient(IOException()))
        assertTrue(isTransient(LichessException(429, "")))
        assertTrue(isTransient(LichessException(502, "")))
        assertFalse(isTransient(LichessException(400, "")))
        assertFalse(isTransient(IllegalStateException()))
    }

    @Test
    fun `finds Lichess's reason`() {
        assertEquals("Not your turn", LichessClient.reason("""{"error":"Not your turn"}"""))
        assertEquals("Bad Gateway", LichessClient.reason(" Bad Gateway\n"))
    }
}
