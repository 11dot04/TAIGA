package app.taiga

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The two-arrow mark from the concept, traced from the drawing. Aspect ratio 2:1. */
private const val ARROWS_D =
    "M19 18 L20 71 L100 72 L20 153 L57 191 L139 111 L140 192 L193 192 L193 144 L155 106 L155 104 L193 66 " +
    "L195 66 L233 104 L233 106 L196 144 L242 192 L368 192 L368 138 L288 137 L368 56 L331 18 L250 98 L248 97 " +
    "L248 17 L195 17 L194 66 L145 17 Z"

private val arrowsPath: Path by lazy { PathParser().parsePathString(ARROWS_D).toPath() }

@Composable
fun ArrowsMark(width: Dp, color: Color = Paper, modifier: Modifier = Modifier) {
    Canvas(modifier.size(width, width / 2)) {
        val k = size.width / 349f
        withTransform({
            scale(k, k, pivot = Offset.Zero)
            translate(-19f, -17f)
        }) { drawPath(arrowsPath, color) }
    }
}

/** The small up-right arrow beside a name. Short stem, thin line. */
@Composable
fun NorthEast(size: Dp, color: Color = Paper, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val u = this.size.width / 20f
        val p = Path().apply {
            moveTo(5f * u, 15f * u); lineTo(16f * u, 4f * u)
            moveTo(7f * u, 4f * u); lineTo(16f * u, 4f * u); lineTo(16f * u, 13f * u)
        }
        drawPath(p, color, style = Stroke(1.6f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** The arrow beside HIGHLIGHTS: a long thin shaft with a curved tip. */
@Composable
fun CurvedArrow(width: Dp, color: Color = Paper, modifier: Modifier = Modifier) {
    Canvas(modifier.size(width, width / 2)) {
        val u = this.size.width / 40f
        val p = Path().apply {
            moveTo(1f * u, 10f * u); lineTo(36f * u, 10f * u)
            moveTo(27f * u, 3f * u)
            quadraticBezierTo(32f * u, 9f * u, 37f * u, 10f * u)
            quadraticBezierTo(32f * u, 11f * u, 27f * u, 17f * u)
        }
        drawPath(p, color, style = Stroke(1.6f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
