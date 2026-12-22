package app.taiga

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.*
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur

/** A round button at the side that becomes the menu: the circle itself grows into the panel. */
@Composable
fun FloatingIndex(tabs: List<String>, selected: Int, lift: Dp, haze: HazeState, onMap: () -> Unit, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val p by animateFloatAsState(if (open) 1f else 0f, spring(dampingRatio = 0.72f, stiffness = 300f), label = "menu")
    BackHandler(open) { open = false }
    val items = tabs + "Our ground"
    val style = remember { HazeBlurStyle { blurRadius(22.dp) } }
    Box(Modifier.fillMaxSize()) {
        if (open) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { open = false } })
        val shape = RoundedCornerShape(lerp(28.dp, 32.dp, p.coerceIn(0f, 1f)))
        Box(
            Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 18.dp, bottom = 16.dp + lift)
                .size((56 + 184 * p).dp, (56 + (items.size * 58 + 12) * p).dp)
                .clip(shape)
                .hazeBlur(input = HazeInput.Backdrop(haze), style = style)
                .background(Black.copy(alpha = 0.38f))
                .border(1.dp, Paper.copy(alpha = 0.3f), shape)
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            if (p > 0.05f) Column(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).width(240.dp).padding(top = 10.dp)) {
                items.forEachIndexed { i, name ->
                    Row(
                        Modifier.fillMaxWidth().height(58.dp)
                            .graphicsLayer {
                                val t = (p * 1.8f - i * 0.14f).coerceIn(0f, 1f)
                                alpha = t; translationX = (1f - t) * 40.dp.toPx()
                            }
                            .pointerInput(i) { detectTapGestures { open = false; if (i < tabs.size) onSelect(i) else onMap() } }
                            .padding(horizontal = 22.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(name, style = sans(if (i == selected) 900 else 400, 24.sp, if (i == selected) Orange else Paper, tracking = (-0.8).sp))
                        Spacer(Modifier.weight(1f))
                        if (i == selected) Box(Modifier.size(10.dp).background(Orange))
                    }
                }
            }
            Canvas(
                Modifier.align(Alignment.BottomEnd).size(56.dp)
                    .pointerInput(Unit) { detectTapGestures { open = !open } },
            ) {
                val t = p.coerceIn(0f, 1f)
                rotate(90f * t) { tabIcon(selected, 1f - t) }
                val c = center
                val r = 9.dp.toPx() * t
                if (t > 0f) rotate(-90f * (1f - t)) {
                    drawLine(Orange, c + Offset(-r, -r), c + Offset(r, r), 3.dp.toPx(), StrokeCap.Round)
                    drawLine(Orange, c + Offset(-r, r), c + Offset(r, -r), 3.dp.toPx(), StrokeCap.Round)
                }
            }
        }
    }
}

/** House, die, calendar, columns: drawn on a 24 unit grid. */
private fun DrawScope.tabIcon(i: Int, a: Float) {
    if (a <= 0f) return
    val u = 1.dp.toPx()
    val o = center - Offset(12 * u, 12 * u)
    fun line(x: Float, y: Float, x2: Float, y2: Float) =
        drawLine(Orange, o + Offset(x * u, y * u), o + Offset(x2 * u, y2 * u), 2.2f * u, StrokeCap.Round, alpha = a)
    fun box(x: Float, y: Float, w: Float, h: Float) =
        drawRect(Orange, o + Offset(x * u, y * u), Size(w * u, h * u), alpha = a, style = Stroke(2.2f * u))
    when (i) {
        0 -> { line(3f, 11f, 12f, 3f); line(12f, 3f, 21f, 11f); box(6f, 11f, 12f, 10f) }
        1 -> { box(4f, 4f, 16f, 16f); line(8.5f, 8.5f, 8.6f, 8.5f); line(12f, 12f, 12.1f, 12f); line(15.5f, 15.5f, 15.6f, 15.5f) }
        2 -> { box(4f, 5f, 16f, 15f); line(4f, 10f, 20f, 10f); line(8f, 2f, 8f, 6f); line(16f, 2f, 16f, 6f) }
        else -> { line(3f, 8f, 12f, 3f); line(12f, 3f, 21f, 8f); line(6f, 10f, 6f, 17f); line(12f, 10f, 12f, 17f); line(18f, 10f, 18f, 17f); line(3f, 20f, 21f, 20f) }
    }
}
