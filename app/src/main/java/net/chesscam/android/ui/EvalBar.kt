package net.chesscam.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.chesscam.android.engine.Analysis
import net.chesscam.android.engine.short
import net.chesscam.android.engine.winningChances

private val BLACK_SIDE = Color(0xFF1B1B1B)
private val WHITE_SIDE = Color(0xFFF2F2F2)

/** Stockfish's evaluation: White fills from the bottom, and the score sits at the end of the side that is ahead */
@Composable
fun EvalBar(analysis: Analysis?, modifier: Modifier = Modifier) {
    val chances = analysis?.winningChances ?: 0.0
    Box(modifier.width(28.dp).background(BLACK_SIDE)) {
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(((chances + 1) / 2).toFloat())
                .background(WHITE_SIDE)
        )
        Box(Modifier.align(Alignment.Center).fillMaxWidth().height(1.dp).background(Color.Gray))
        if (analysis != null) {
            val whiteAhead = chances >= 0
            Text(
                analysis.score.short(),
                Modifier.align(
                    if (whiteAhead) Alignment.BottomCenter else Alignment.TopCenter
                ).padding(vertical = 2.dp),
                color = if (whiteAhead) BLACK_SIDE else WHITE_SIDE,
                fontSize = 11.sp,
                maxLines = 1
            )
        }
    }
}
