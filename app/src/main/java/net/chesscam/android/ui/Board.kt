package net.chesscam.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import net.chesscam.android.R

private val LIGHT = Color(0xFFF0D9B5)
private val DARK = Color(0xFFB58863)
private val LAST_MOVE = Color(0x809BC700)

// The solid shapes for both sides, told apart by colour. The selector keeps the pawn from showing as an emoji.
private val GLYPHS = mapOf('k' to "♚", 'q' to "♛", 'r' to "♜", 'b' to "♝", 'n' to "♞", 'p' to "♟")
    .mapValues { "${it.value}\uFE0E" }

private val NAMES = mapOf(
    'K' to R.string.board_pieces_whiteKing, 'Q' to R.string.board_pieces_whiteQueen,
    'R' to R.string.board_pieces_whiteRook, 'B' to R.string.board_pieces_whiteBishop,
    'N' to R.string.board_pieces_whiteKnight, 'P' to R.string.board_pieces_whitePawn,
    'k' to R.string.board_pieces_blackKing, 'q' to R.string.board_pieces_blackQueen,
    'r' to R.string.board_pieces_blackRook, 'b' to R.string.board_pieces_blackBishop,
    'n' to R.string.board_pieces_blackKnight, 'p' to R.string.board_pieces_blackPawn
)

/** A FEN's pieces by square name, e.g. e1 to K */
fun piecesOf(fen: String): Map<String, Char> = buildMap {
    fen.substringBefore(' ').split('/').forEachIndexed { row, rank ->
        var file = 0
        for (c in rank) {
            if (c.isDigit()) {
                file += c.digitToInt()
            } else {
                put("${'a' + file}${8 - row}", c)
                file++
            }
        }
    }
}

@Composable
fun Board(fen: String, lastMove: String, flipped: Boolean, modifier: Modifier = Modifier) {
    val pieces = piecesOf(fen)
    val described = pieces.map { (square, piece) ->
        stringResource(R.string.board_pieceOn, stringResource(NAMES.getValue(piece)), square)
    }
    val description = stringResource(
        R.string.board_label,
        if (described.isEmpty()) stringResource(R.string.board_empty) else described.joinToString()
    )
    val measurer = rememberTextMeasurer()
    Canvas(modifier.aspectRatio(1f).semantics { contentDescription = description }) {
        val side = size.width / 8
        val style = TextStyle(fontSize = (side * 0.8f).toSp())
        for (index in 0 until 64) {
            val (row, column) = index / 8 to index % 8
            val file = 'a' + if (flipped) 7 - column else column
            val square = "$file${if (flipped) row + 1 else 8 - row}"
            val corner = Offset(column * side, row * side)
            drawRect(if ((row + column) % 2 == 0) LIGHT else DARK, corner, Size(side, side))
            if (lastMove.length >= 4 && (square == lastMove.substring(0, 2) || square == lastMove.substring(2, 4))) {
                drawRect(LAST_MOVE, corner, Size(side, side))
            }
            val piece = pieces[square] ?: continue
            val glyph = measurer.measure(GLYPHS.getValue(piece.lowercaseChar()), style)
            val at = corner + Offset((side - glyph.size.width) / 2, (side - glyph.size.height) / 2)
            if (piece.isUpperCase()) {
                drawText(glyph, Color.White, at)
                drawText(glyph, Color.Black, at, drawStyle = Stroke(side * 0.025f))
            } else {
                drawText(glyph, Color.Black, at)
            }
        }
    }
}
