package net.chesscam.android

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import net.chesscam.android.lichess.LichessClient
import net.chesscam.android.lichess.LichessException
import net.chesscam.android.lichess.LichessGameState
import net.chesscam.android.lichess.Study
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** The client against a fake Lichess. runTest skips the waits between retries. */
class LichessClientTest {
    private val server = MockWebServer()
    private lateinit var client: LichessClient

    @Before
    fun start() {
        server.start()
        client = LichessClient(server.url("/"))
    }

    @After
    fun stop() = server.close()

    private fun answer(code: Int = 200, body: String = "{}") = server.enqueue(MockResponse(code = code, body = body))

    private suspend fun refusal(block: suspend () -> Unit): LichessException {
        try {
            block()
        } catch (e: LichessException) {
            return e
        }
        fail("Lichess's refusal was lost")
        error("unreachable")
    }

    @Test
    fun `retries a move until Lichess has it`() = runTest {
        answer(502)
        answer(429)
        answer()
        var retries = 0
        client.playMoveUntilSent("secret", "game1", "e2e4") { retries++ }
        assertEquals(2, retries)
        assertEquals(3, server.requestCount)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/board/game/game1/move/e2e4", request.url.encodedPath)
        assertEquals("Bearer secret", request.headers["Authorization"])
    }

    @Test
    fun `takes a retry refused as a bad request as sent`() = runTest {
        answer(502)
        answer(400, """{"error":"Not your turn"}""")
        client.playMoveUntilSent("t", "g", "e2e4") { }
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `reports a move refused at first`() = runTest {
        answer(400, """{"error":"Not your turn"}""")
        val error = refusal { client.playMoveUntilSent("t", "g", "e2e4") { fail("retried") } }
        assertEquals("Not your turn", error.reason)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `follows a game again after losing it`() = runTest {
        val game = """{"type":"gameFull","clock":null,"state":{"moves":"e2e4","status":"started"}}"""
        val move = """{"type":"gameState","moves":"e2e4 e7e5","status":"resign"}"""
        answer(503)
        // Lichess keeps a quiet stream open with blank lines
        answer(body = "$game\n\n$move\n")
        val states = mutableListOf<LichessGameState>()
        val losses = mutableListOf<Boolean>()
        client.followGame("t", "g", { states += it }, { _, reconnecting -> losses += reconnecting })
        assertEquals(listOf(true), losses)
        assertEquals(listOf(listOf("e2e4"), listOf("e2e4", "e7e5")), states.map { it.moves })
        assertEquals(listOf(true, false), states.map { it.ongoing })
    }

    @Test
    fun `gives up on a game it may not follow`() = runTest {
        answer(401)
        val losses = mutableListOf<Boolean>()
        client.followGame("t", "g", { fail("no game") }, { _, reconnecting -> losses += reconnecting })
        assertEquals(listOf(false), losses)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `reports a game refused within a broadcast push`() = runTest {
        answer(body = """{"games":[{"tags":{},"moves":0,"error":"Bad PGN"}]}""")
        assertEquals("Bad PGN", refusal { client.pushRound("t", "r", "1. e4") }.reason)
        assertEquals("1. e4", server.takeRequest().body?.utf8())
    }

    @Test
    fun `lists only rounds it can push to, and studies that aren't rounds`() = runTest {
        val rounds = """
            {"round":{"id":"a","name":"Mine"},"study":{"writeable":true}}
            {"round":{"id":"b","name":"Theirs"},"study":{"writeable":false}}
        """.trimIndent()
        answer(body = rounds)
        assertEquals(listOf(Study("a", "Mine")), client.rounds("t"))
        answer(body = rounds)
        answer(body = """{"id":"a","name":"Mine"}""" + "\n" + """{"id":"c","name":"Openings"}""")
        assertEquals(listOf(Study("c", "Openings")), client.studies("t", "me"))
        assertTrue(server.requestCount == 3)
    }
}
