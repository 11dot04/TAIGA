package app.taiga

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp

/**
 * A wall of names, as in the reel: bands of the same word over and over, alternately black and
 * orange, sliding in opposite directions. It covers the screen from the first frame, then the
 * bands leave one after another in steps, uncovering the page that opened beneath it.
 */
@Composable
fun NameWall(words: List<String>) {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(820, easing = LinearEasing)) }
    val measurer = rememberTextMeasurer()
    if (p.value >= 1f) return
    val word = words.filter { it.isNotBlank() }.joinToString(" ").ifBlank { "TAIGA" }.uppercase()
    Canvas(Modifier.fillMaxSize()) {
        val rows = 9
        val rh = size.height / rows
        val fs = rh * 0.98f
        val line = (word + "  ").repeat(8)
        val lay = measurer.measure(
            line, sans(900, (fs / 0.7275f * 0.72f).toSp(), Black, tracking = (-0.05f * fs).toSp()),
            softWrap = false, maxLines = 1,
        )
        for (i in 0 until rows) {
            val dir = if (i % 2 == 0) 1f else -1f
            // in: the word slides along its band while the band is already there
            val tin = FastOutSlowInEasing.transform((p.value / 0.5f).coerceIn(0f, 1f))
            // out: the bands leave one after another, which makes the stepped edge
            val tout = FastOutSlowInEasing.transform(((p.value - 0.42f - i * 0.04f) / 0.24f).coerceIn(0f, 1f))
            if (tout >= 1f) continue
            val dark = i % 2 == 0
            val ground = if (dark) Black else Orange
            val ink = if (dark) Orange else Black
            translate(left = dir * size.width * tout, top = 0f) {
                clipRect(0f, i * rh, size.width, (i + 1) * rh) {
                    drawRect(ground, Offset(0f, i * rh), Size(size.width, rh + 1f))
                    val x = -size.width * 0.4f - dir * size.width * 0.5f * (1f - tin) - (i * 23f)
                    drawText(lay, color = ink, topLeft = Offset(x, i * rh + (rh - lay.size.height) / 2f))
                }
            }
        }
    }
}

/** Eight bars rising and falling one after another, for anything that is being written or fetched. */
@Composable
fun BarLoader(color: Color = Orange, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "bars")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "p")
    Canvas(modifier.width(40.dp).height(14.dp)) {
        val n = 8
        val gap = size.width / n
        val w = gap * 0.55f
        for (i in 0 until n) {
            val x = (phase - i / n.toFloat() + 1f) % 1f
            val k = if (x < 0.5f) x * 2f else (1f - x) * 2f
            val h = size.height * (0.25f + 0.75f * k)
            drawRect(color, Offset(i * gap, size.height - h), Size(w, h))
        }
    }
}
