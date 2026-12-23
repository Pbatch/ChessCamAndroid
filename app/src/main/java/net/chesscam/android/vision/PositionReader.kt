package net.chesscam.android.vision

import net.chesscam.core.Color

/**
 * Reads a position off a frame's 64x13 state in square order (a1..h8). A port of the core's read.rs, which the
 * library's bindings don't export yet.
 */
object PositionReader {
    private const val LABELS = "bknpqrBKNPQR."
    private const val EMPTY = 12
    private const val BLACK_KING = 1
    private const val WHITE_KING = 7

    /** The most likely position with exactly one king a side, as FEN. It may still not be a legal one. */
    fun fen(state: List<Double>, turn: Color): String {
        val side = if (turn == Color.WHITE) "w" else "b"
        return "${placement(state)} $side - - 0 1"
    }

    fun placement(state: List<Double>): String {
        require(state.size == 64 * LABELS.length) { "State has ${state.size} values" }
        val (blackKing, whiteKing) = kingSquares(state)
        val labels = IntArray(64) { square ->
            when (square) {
                blackKing -> BLACK_KING
                whiteKing -> WHITE_KING
                else -> bestLabel(state, square)
            }
        }
        return (7 downTo 0).joinToString("/") { rank ->
            buildString {
                var empty = 0
                for (file in 0 until 8) {
                    val label = labels[8 * rank + file]
                    if (label == EMPTY) {
                        empty++
                        continue
                    }
                    if (empty > 0) append(empty)
                    empty = 0
                    append(LABELS[label])
                }
                if (empty > 0) append(empty)
            }
        }
    }

    private fun at(state: List<Double>, square: Int, label: Int) = state[square * LABELS.length + label]

    /** A piece is only placed if the model rates it above an empty square, and a pawn never on a back rank. */
    private fun bestLabel(state: List<Double>, square: Int): Int {
        val backRank = square / 8 == 0 || square / 8 == 7
        var best = EMPTY
        for (label in 0 until EMPTY) {
            val fits = label != BLACK_KING && label != WHITE_KING && !(backRank && LABELS[label].lowercaseChar() == 'p')
            if (fits && at(state, square, label) > at(state, square, best)) best = label
        }
        return best
    }

    /** The king squares (black, white) with the highest combined score */
    private fun kingSquares(state: List<Double>): Pair<Int, Int> {
        fun topTwo(label: Int) = (0 until 64).sortedByDescending { at(state, it, label) }.take(2)
        val (black1, black2) = topTwo(BLACK_KING)
        val (white1, white2) = topTwo(WHITE_KING)
        if (black1 != white1) return black1 to white1
        val blackMoves = at(state, black2, BLACK_KING) + at(state, white1, WHITE_KING)
        val whiteMoves = at(state, black1, BLACK_KING) + at(state, white2, WHITE_KING)
        return if (blackMoves > whiteMoves) black2 to white1 else black1 to white2
    }
}
