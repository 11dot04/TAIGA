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

/** Stroke weight as a fraction of the box. Most use 0.16; a glyph may carry its own. */
val GLYPH_WEIGHT: Map<String, Float> = emptyMap()

val GLYPHS: Map<String, List<Shape>> = mapOf(
    "ludo" to listOf(
        Shape.Dot(50f, 14f, 13f),
        Shape.Arc(50f, 100f, 42f, 180f, 180f),
    ),
    "pool" to listOf(
        Shape.Arc(50f, 50f, 42f, 0f, 270f),
        Shape.Dot(50f, 50f, 12f),
    ),
    "bingo" to listOf(
        Shape.Dot(12f, 12f, 12f),
        Shape.Dot(12f, 50f, 12f),
        Shape.Dot(12f, 88f, 12f),
        Shape.Dot(50f, 12f, 12f),
        Shape.Dot(50f, 50f, 12f),
        Shape.Dot(50f, 88f, 12f),
        Shape.Dot(88f, 12f, 12f),
        Shape.Dot(88f, 50f, 12f),
        Shape.Dot(88f, 88f, 12f),
    ),
    "rps" to listOf(
        Shape.Arc(50f, 0f, 42f, 0f, 180f),
        Shape.Arc(50f, 100f, 42f, 180f, 180f),
    ),
    "cricket" to listOf(
        Shape.Bar(8f, 38f, 8f, 100f),
        Shape.Bar(50f, 38f, 50f, 100f),
        Shape.Bar(92f, 38f, 92f, 100f),
        Shape.Dot(50f, 13f, 13f),
    ),
    "race1" to listOf(
        Shape.Bar(0f, 50f, 56f, 50f),
        Shape.Arc(100f, 0f, 46f, 90f, 90f),
        Shape.Arc(100f, 100f, 46f, 180f, 90f),
    ),
    "among" to listOf(
        Shape.Dot(50f, 14f, 13f),
        Shape.Arc(8f, 50f, 42f, 0f, 90f),
        Shape.Arc(92f, 50f, 42f, 90f, 90f),
    ),
    "pfl" to listOf(
        Shape.Arc(8f, 92f, 84f, 270f, 90f),
        Shape.Arc(8f, 92f, 52f, 270f, 90f),
        Shape.Dot(12f, 88f, 12f),
    ),
    "handc" to listOf(
        Shape.Bar(8f, 30f, 8f, 50f),
        Shape.Bar(36f, 0f, 36f, 50f),
        Shape.Bar(64f, 0f, 64f, 50f),
        Shape.Bar(92f, 30f, 92f, 50f),
        Shape.Arc(50f, 50f, 42f, 0f, 180f),
    ),
    "dots" to listOf(
        Shape.Dot(18f, 18f, 10f),
        Shape.Dot(82f, 18f, 10f),
        Shape.Dot(18f, 82f, 10f),
        Shape.Dot(82f, 82f, 10f),
        Shape.Bar(18f, 18f, 82f, 18f),
        Shape.Bar(18f, 18f, 18f, 82f),
    ),
    "digit" to listOf(
        Shape.Arc(50f, 50f, 42f, 270f, 270f),
        Shape.Arc(50f, 0f, 42f, 90f, 90f),
    ),
    "duel" to listOf(
        Shape.Dot(16f, 50f, 14f),
        Shape.Dot(84f, 50f, 14f),
        Shape.Bar(38f, 50f, 62f, 50f),
    ),
)

fun DrawScope.drawGlyph(key: String, color: Color, weight: Float = GLYPH_WEIGHT[key] ?: 0.16f) {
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
