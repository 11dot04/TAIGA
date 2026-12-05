package app.taiga

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp

/**
 * The game glyphs, built from three shapes only: arcs, bars and dots, on a 100-unit grid with one
 * stroke weight and square ends. Generated from one spec so the set stays consistent; to add a
 * glyph, add its few shapes to [GLYPHS].
 */
sealed interface Shape {
    data class Arc(val cx: Float, val cy: Float, val r: Float, val start: Float, val sweep: Float) : Shape
    data class Bar(val x1: Float, val y1: Float, val x2: Float, val y2: Float) : Shape
    data class Dot(val cx: Float, val cy: Float, val r: Float) : Shape
}

val GLYPHS: Map<String, List<Shape>> = mapOf(
    "ludo" to listOf(
        Shape.Arc(50f, 50f, 34f, 20f, 50f),
        Shape.Arc(50f, 50f, 34f, 110f, 50f),
        Shape.Arc(50f, 50f, 34f, 200f, 50f),
        Shape.Arc(50f, 50f, 34f, 290f, 50f),
        Shape.Dot(50f, 50f, 9f),
    ),
    "pool" to listOf(
        Shape.Arc(50f, 50f, 38f, -60f, 300f),
        Shape.Dot(50f, 50f, 10f),
    ),
    "bingo" to listOf(
        Shape.Dot(24f, 24f, 7f),
        Shape.Dot(24f, 50f, 7f),
        Shape.Dot(24f, 76f, 7f),
        Shape.Dot(50f, 24f, 7f),
        Shape.Dot(50f, 50f, 7f),
        Shape.Dot(50f, 76f, 7f),
        Shape.Dot(76f, 24f, 7f),
        Shape.Dot(76f, 50f, 7f),
        Shape.Dot(76f, 76f, 7f),
    ),
    "rps" to listOf(
        Shape.Arc(50f, 50f, 34f, -78f, 96f),
        Shape.Arc(50f, 50f, 34f, 42f, 96f),
        Shape.Arc(50f, 50f, 34f, 162f, 96f),
    ),
    "cricket" to listOf(
        Shape.Bar(24f, 82f, 62f, 28f),
        Shape.Dot(76f, 72f, 9f),
    ),
    "race1" to listOf(
        Shape.Bar(30f, 88f, 30f, 45f),
        Shape.Bar(70f, 88f, 70f, 45f),
        Shape.Arc(50f, 45f, 20f, 180f, 180f),
    ),
    "among" to listOf(
        Shape.Arc(50f, 44f, 24f, 180f, 180f),
        Shape.Bar(26f, 44f, 26f, 80f),
        Shape.Bar(74f, 44f, 74f, 80f),
        Shape.Bar(26f, 87f, 74f, 87f),
        Shape.Bar(54f, 48f, 74f, 48f),
    ),
    "pfl" to listOf(
        Shape.Arc(18f, 82f, 22f, 270f, 90f),
        Shape.Arc(18f, 82f, 44f, 270f, 90f),
        Shape.Arc(18f, 82f, 66f, 270f, 90f),
        Shape.Dot(18f, 82f, 6f),
    ),
    "handc" to listOf(
        Shape.Arc(50f, 92f, 34f, 180f, 180f),
        Shape.Bar(24f, 52f, 24f, 30f),
        Shape.Bar(41f, 52f, 41f, 16f),
        Shape.Bar(59f, 52f, 59f, 16f),
        Shape.Bar(76f, 52f, 76f, 30f),
    ),
    "digit" to listOf(
        Shape.Arc(50f, 36f, 22f, 150f, 240f),
        Shape.Bar(50f, 58f, 50f, 70f),
        Shape.Dot(50f, 86f, 7f),
    ),
)

fun DrawScope.drawGlyph(key: String, color: Color, weight: Float = 0.1f) {
    val shapes = GLYPHS[key] ?: return
    val u = size.minDimension / 100f
    val w = 100f * weight * u
    val st = Stroke(width = w, cap = StrokeCap.Butt)
    shapes.forEach { s ->
        when (s) {
            is Shape.Arc -> drawArc(color, s.start, s.sweep, false, Offset((s.cx - s.r) * u, (s.cy - s.r) * u), Size(s.r * 2 * u, s.r * 2 * u), style = st)
            is Shape.Bar -> drawLine(color, Offset(s.x1 * u, s.y1 * u), Offset(s.x2 * u, s.y2 * u), strokeWidth = w, cap = StrokeCap.Butt)
            is Shape.Dot -> drawCircle(color, s.r * u, Offset(s.cx * u, s.cy * u))
        }
    }
}

@Composable
fun Glyph(key: String, size: Dp, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) { drawGlyph(key, color) }
}
