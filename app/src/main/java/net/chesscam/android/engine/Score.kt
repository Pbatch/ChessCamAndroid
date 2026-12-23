package net.chesscam.android.engine

import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sign

/** Centipawns, or moves to mate, which are negative when the other side mates. Mate in 0 is checkmate on the board. */
data class Score(val value: Int, val mate: Boolean = false)

/** [score] is from White's side */
data class Analysis(val fen: String, val score: Score)

private val SPACES = Regex("\\s+")

/**
 * The score of a UCI info line, from the side to move. Bounds (from an aspiration window failing) and lines without a
 * score, such as currmove updates, give null.
 */
fun parseScore(line: String): Score? {
    val tokens = line.trim().split(SPACES)
    if (tokens[0] != "info" || "lowerbound" in tokens || "upperbound" in tokens) return null
    val at = tokens.indexOf("score")
    if (at == -1) return null
    val value = tokens.getOrNull(at + 2)?.toIntOrNull() ?: return null
    return when (tokens[at + 1]) {
        "cp" -> Score(value)
        "mate" -> Score(value, mate = true)
        else -> null
    }
}

private fun whiteToMove(fen: String) = fen.split(" ").getOrNull(1) != "b"

/** From White's side, for a score from the side to move in [fen] */
fun Score.toWhite(fen: String) = if (whiteToMove(fen)) this else copy(value = -value)

/** Without a sign, as the side of the bar it sits on shows who is ahead: 0.3, 12, M3, or # */
fun Score.short(): String {
    if (mate) return if (value == 0) "#" else "M${abs(value)}"
    val pawns = abs(value) / 100.0
    return if (pawns < 10) "%.1f".format(Locale.ROOT, pawns) else "${pawns.roundToInt()}"
}

/** Lichess's winning chances (ui/lib/src/ceval/winningChances.ts), from -1 to 1 for White */
val Analysis.winningChances: Double
    get() {
        val centipawns = when {
            !score.mate -> score.value.coerceIn(-1000, 1000)

            // Mate on the board: the side to move has lost
            score.value == 0 -> return if (whiteToMove(fen)) -1.0 else 1.0

            else -> (21 - minOf(10, abs(score.value))) * 100 * score.value.sign
        }
        return 2 / (1 + exp(-0.00368208 * centipawns)) - 1
    }
