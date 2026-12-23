package net.chesscam.android.lichess

import org.json.JSONObject

/** Both sides' remaining time in ms, as Lichess last gave it */
data class ClockTimes(val white: Long, val black: Long)

/** A Lichess game as its stream has it */
data class LichessGameState(
    /** The start position as FEN, or null for the standard one */
    val start: String?,
    /** Every move so far, in UCI */
    val moves: List<String>,
    /** Null for untimed games (unlimited and correspondence), though Lichess still sends times for them */
    val clock: ClockTimes?,
    val ongoing: Boolean
)

/** Reads one connection's events: a gameFull opens it, and gameState events follow. */
class GameStreamParser {
    private var full: JSONObject? = null

    /** The game after this event, or null for one that doesn't change it, such as chat */
    fun parse(event: JSONObject): LichessGameState? {
        val state = when (event.getString("type")) {
            "gameFull" -> {
                full = event
                event.getJSONObject("state")
            }

            "gameState" -> event

            else -> return null
        }
        val game = checkNotNull(full) { "Lichess sent a move before the game" }
        val fen = game.optString("initialFen", STANDARD)
        return LichessGameState(
            start = fen.takeUnless { it == STANDARD },
            moves = state.getString("moves").split(" ").filter { it.isNotEmpty() },
            clock = if (game.isNull("clock")) null else ClockTimes(state.getLong("wtime"), state.getLong("btime")),
            ongoing = state.getString("status") == "started"
        )
    }

    private companion object {
        const val STANDARD = "startpos"
    }
}
