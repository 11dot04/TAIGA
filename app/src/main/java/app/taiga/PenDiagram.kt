package app.taiga

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/*
 * A plain clicker pen, drawn in the style of an exploded technical drawing. It is a generic pen made of
 * lines, not a picture of anyone's actual pen. Tap to put it back together.
 */

private class PenPart(val label: String, val x0: Float, val len: Float, val x1: Float)

// assembled start, length, exploded start, in a 380 by 220 drawing; the pen runs left to right
private val PARTS = listOf(
    PenPart("CLICKER", 118f, 14f, 6f),
    PenPart("BARREL", 132f, 80f, 34f),
    PenPart("SPRING", 146f, 40f, 130f),
    PenPart("REFILL", 172f, 85f, 186f),
    PenPart("CONE AND TIP", 212f, 60f, 287f),
)

@Composable
fun PenDiagram(modifier: Modifier = Modifier, ink: androidx.compose.ui.graphics.Color = Black) {
    var apart by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(500); apart = true }
    val e by animateFloatAsState(if (apart) 1f else 0f, tween(1000), label = "pen")
    val measurer = rememberTextMeasurer()
    val labelStyle = sans(800, 9.sp, ink, tracking = 1.sp)
    Column(modifier.fillMaxWidth().press(apart) { apart = !apart }) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(380f / 220f)) {
            val s = size.width / 380f
            val cy = 110f
            val th = 15f                                   // half the pen's thickness
            val line = Stroke(width = 2f * s)
            fun px(x: Float) = x * s
            fun at(p: PenPart) = p.x0 + (p.x1 - p.x0) * e

            // the line the parts slide along
            drawLine(
                ink.copy(alpha = 0.35f * e), Offset(px(0f), px(cy)), Offset(px(380f), px(cy)),
                strokeWidth = 1f * s, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f * s, 5f * s)),
            )

            // barrel: an open tube, so what is inside shows
            val barrel = PARTS[1]
            drawRoundRect(Paper, Offset(px(at(barrel)), px(cy - th)), Size(px(barrel.len), px(2 * th)), CornerRadius(px(6f)))
            drawRoundRect(ink, Offset(px(at(barrel)), px(cy - th)), Size(px(barrel.len), px(2 * th)), CornerRadius(px(6f)), style = line)

            // clicker button
            val btn = PARTS[0]
            drawRoundRect(Orange, Offset(px(at(btn)), px(cy - 8f)), Size(px(btn.len), px(16f)), CornerRadius(px(4f)))
            drawRoundRect(ink, Offset(px(at(btn)), px(cy - 8f)), Size(px(btn.len), px(16f)), CornerRadius(px(4f)), style = line)

            // spring: a zigzag
            val spr = PARTS[2]
            val spring = Path().apply {
                val x = at(spr)
                moveTo(px(x), px(cy))
                val n = 8
                for (i in 1..n) lineTo(px(x + spr.len * i / n), px(cy + if (i % 2 == 1) -9f else 9f))
                lineTo(px(x + spr.len), px(cy))
            }
            drawPath(spring, ink, style = Stroke(width = 1.6f * s))

            // refill: a thin tube of ink with a point
            val rf = PARTS[3]
            drawRect(Orange, Offset(px(at(rf)), px(cy - 3f)), Size(px(rf.len), px(6f)))
            drawRect(ink, Offset(px(at(rf)), px(cy - 3f)), Size(px(rf.len), px(6f)), style = Stroke(width = 1.4f * s))
            val point = Path().apply {
                moveTo(px(at(rf) + rf.len), px(cy - 3f)); lineTo(px(at(rf) + rf.len + 9f), px(cy)); lineTo(px(at(rf) + rf.len), px(cy + 3f)); close()
            }
            drawPath(point, ink)

            // cone: the tapered front, with the tip
            val cn = PARTS[4]
            val cone = Path().apply {
                val x = at(cn)
                moveTo(px(x), px(cy - th)); lineTo(px(x + cn.len - 8f), px(cy - 4f)); lineTo(px(x + cn.len), px(cy))
                lineTo(px(x + cn.len - 8f), px(cy + 4f)); lineTo(px(x), px(cy + th)); close()
            }
            drawPath(cone, Paper)
            drawPath(cone, ink, style = line)
            drawLine(ink, Offset(px(at(cn) + cn.len - 8f), px(cy - 4f)), Offset(px(at(cn) + cn.len - 8f), px(cy + 4f)), strokeWidth = 1.4f * s)

            // names, with a leader line each, alternating above and below; they appear as it comes apart
            PARTS.forEachIndexed { i, p ->
                val mid = at(p) + p.len / 2f
                val up = i % 2 == 0
                val a = e * e
                val y0 = if (up) cy - th - 4f else cy + th + 4f
                val y1 = if (up) 52f else 168f
                drawLine(ink.copy(alpha = 0.6f * a), Offset(px(mid), px(y0)), Offset(px(mid), px(y1)), strokeWidth = 1f * s)
                val t = measurer.measure(p.label, labelStyle.copy(color = ink.copy(alpha = a)))
                val tx = (px(mid) - t.size.width / 2f).coerceIn(0f, size.width - t.size.width)
                drawText(t, topLeft = Offset(tx, if (up) px(y1) - t.size.height - 2f else px(y1) + 2f))
            }
        }
        Spacer(Modifier.height(4.dp))
        BasicText(
            if (apart) "A clicker pen, taken apart. Tap to put it back." else "Tap to take it apart.",
            style = sans(600, 12.sp, ink.copy(alpha = 0.7f)),
        )
    }
}
