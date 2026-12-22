package app.taiga

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.*

/** The standings as a survey sheet: each of us is a summit, and wins are its height. */
@Composable
fun Summits(wins: Map<String, Int>, modifier: Modifier = Modifier, onPick: (String, Offset) -> Unit) {
    val spots = listOf(Offset(0.27f, 0.25f), Offset(0.73f, 0.33f), Offset(0.28f, 0.44f), Offset(0.72f, 0.52f))
    val most = (wins.values.maxOrNull() ?: 0).coerceAtLeast(1)
    val ranked = ORDER.sortedByDescending { wins[it] ?: 0 }
    val peaks = remember(wins) { ORDER.mapIndexed { i, n -> spots[i] to (0.3f + 0.7f * (wins[n] ?: 0) / most) } }
    BoxWithConstraints(modifier) {
        Contours(2017, Modifier.fillMaxSize().drawWithContent {
            drawContent()
            drawRect(Brush.verticalGradient(0.68f to Color.Transparent, 0.86f to Black))
        }, peaks)
        ORDER.forEachIndexed { i, n ->
            var at by remember { mutableStateOf(Offset.Zero) }
            val lead = (wins[n] ?: 0) == most
            val ink = if (lead) Orange else Paper
            Row(
                Modifier.offset(maxWidth * spots[i].x - 14.dp, maxHeight * spots[i].y - 22.dp)
                    .onGloballyPositioned { at = it.positionInRoot() }
                    .pointerInput(n) { detectTapGestures { onPick(n, at + it) } }
                    .background(Black.copy(alpha = 0.85f)).padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // a shape each, so nobody is told apart by colour alone
                Canvas(Modifier.size(12.dp)) {
                    when (i) {
                        0 -> drawCircle(ink)
                        1 -> drawRect(ink)
                        2 -> drawPath(Path().apply { moveTo(size.width / 2, 0f); lineTo(size.width, size.height); lineTo(0f, size.height); close() }, ink)
                        else -> drawRect(ink, Offset(0f, size.height * 0.33f), Size(size.width, size.height * 0.34f))
                    }
                }
                Spacer(Modifier.width(8.dp))
                Column {
                    BasicText("${ranked.indexOf(n) + 1}. $n", style = sans(900, 15.sp, ink))
                    BasicText("${wins[n] ?: 0} wins", style = sans(500, 12.sp, Paper))
                }
            }
        }
    }
}
