package app.taiga

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextStyle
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

/** The small up-right arrow beside a name: a square bracket head and a short stem, sized to the cap height. */
@Composable
fun NorthEast(size: Dp, color: Color = Paper, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val u = this.size.width / 20f
        val p = Path().apply {
            moveTo(3f * u, 17f * u); lineTo(16.5f * u, 3.5f * u)
            moveTo(4f * u, 3.5f * u); lineTo(16.5f * u, 3.5f * u); lineTo(16.5f * u, 16f * u)
        }
        drawPath(p, color, style = Stroke(1.7f * u, cap = StrokeCap.Butt, join = StrokeJoin.Miter))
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

/** The back arrow: a long thin shaft with a squared head, drawn (not a glyph) so it centres on the label. */
@Composable
fun LeftArrow(width: Dp, color: Color = Paper, modifier: Modifier = Modifier) {
    Canvas(modifier.size(width, width / 2)) {
        val u = this.size.width / 20f
        val p = Path().apply {
            moveTo(19f * u, 5f * u); lineTo(1.5f * u, 5f * u)
            moveTo(6.5f * u, 0.5f * u); lineTo(1.5f * u, 5f * u); lineTo(6.5f * u, 9.5f * u)
        }
        drawPath(p, color, style = Stroke(1.7f * u, cap = StrokeCap.Butt, join = StrokeJoin.Miter))
    }
}

/** Directions for [Arrow], as clockwise degrees from the icon's own north-east. */
object Dir {
    const val NE = 0f
    const val E = 45f
    const val SE = 90f
    const val S = 135f
    const val SW = 180f
    const val W = 225f
    const val NW = 270f
    const val N = 315f
}

private val ArrowPath: Path by lazy { PathParser().parsePathString("M6.4,18L5,16.6L14.6,7H6V5H18V17H16V8.4L6.4,18Z").toPath() }

/** The one arrow (Material's "arrow outward"), turned to point wherever it is needed. */
@Composable
fun Arrow(deg: Float, size: Dp, color: Color = Paper, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val k = this.size.width / 24f
        rotate(deg, Offset(this.size.width / 2f, this.size.height / 2f)) {
            scale(k, k, pivot = Offset.Zero) { drawPath(ArrowPath, color) }
        }
    }
}

/** A caps label with the arrow after it, centred on the same line. */
@Composable
fun ArrowLabel(text: String, deg: Float, style: TextStyle, color: Color, arrow: Dp = 22.dp, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        BasicText(text, style = style)
        Arrow(deg, arrow, color)
    }
}

/** Single 12-vertex filled `+` polygon (never double-blends translucent fills at the centre). */
internal fun swissPlusPath(cx: Float, cy: Float, arm: Float, half: Float): Path = Path().apply {
    moveTo(cx - half, cy - arm)
    lineTo(cx + half, cy - arm)
    lineTo(cx + half, cy - half)
    lineTo(cx + arm, cy - half)
    lineTo(cx + arm, cy + half)
    lineTo(cx + half, cy + half)
    lineTo(cx + half, cy + arm)
    lineTo(cx - half, cy + arm)
    lineTo(cx - half, cy + half)
    lineTo(cx - arm, cy + half)
    lineTo(cx - arm, cy - half)
    lineTo(cx - half, cy - half)
    close()
}

/** Swiss registration `+`: active, live, selected, coordinate. */
@Composable
fun PlusMark(size: Dp, color: Color = Orange, weight: Float = 0.24f, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val arm = this.size.minDimension / 2f
        val half = ((this.size.minDimension * weight).coerceAtLeast(1.4.dp.toPx())) / 2f
        drawPath(swissPlusPath(this.size.width / 2f, this.size.height / 2f, arm, half), color)
    }
}

/** Swiss `×`: versus, closed, off, cancel. Drawn as a single rotated plus path. */
@Composable
fun CrossMark(size: Dp, color: Color = Orange, weight: Float = 0.22f, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val arm = this.size.minDimension * 0.44f
        val half = ((this.size.minDimension * weight).coerceAtLeast(1.4.dp.toPx())) / 2f
        rotate(45f, Offset(this.size.width / 2f, this.size.height / 2f)) {
            drawPath(swissPlusPath(this.size.width / 2f, this.size.height / 2f, arm, half), color)
        }
    }
}

/** Crisp 8-spoke Swiss asterisk `*`: highlights, titles, footnotes, and slur redactions. */
@Composable
fun AsteriskMark(size: Dp, color: Color = Orange, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        val r = this.size.minDimension * 0.48f
        val stroke = (this.size.minDimension * 0.16f).coerceAtLeast(1.3.dp.toPx())
        for (i in 0 until 4) {
            rotate(i * 45f, c) {
                drawLine(color, Offset(c.x, c.y - r), Offset(c.x, c.y + r), stroke, StrokeCap.Butt)
            }
        }
    }
}

/** Open target ring `◎`: live audio, vinyl, Walkie, or open slot. */
@Composable
fun RingMark(size: Dp, color: Color = Orange, filledCentre: Boolean = true, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        val stroke = (this.size.minDimension * 0.15f).coerceAtLeast(1.2.dp.toPx())
        drawCircle(color, radius = this.size.minDimension * 0.42f, center = c, style = Stroke(stroke))
        if (filledCentre) drawCircle(color, radius = this.size.minDimension * 0.16f, center = c)
    }
}

/** One typographic print mark per member so colour is never the only differentiator. */
@Composable
fun FriendMark(name: String, size: Dp, color: Color = Orange, modifier: Modifier = Modifier) {
    when (name) {
        "ARYR" -> PlusMark(size, color, modifier = modifier)
        "ARYK" -> AsteriskMark(size, color, modifier = modifier)
        "NIKK" -> CrossMark(size, color, modifier = modifier)
        else -> RingMark(size, color, modifier = modifier)
    }
}

/** Print-production corner crop brackets `⌜ ⌝ ⌞ ⌟` framing active or selected cards. */
@Composable
fun CropCorners(color: Color, length: Dp = 8.dp, stroke: Dp = 1.6.dp, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val l = length.toPx()
        val s = stroke.toPx()
        val w = size.width
        val h = size.height
        val p = Path().apply {
            moveTo(0f, l); lineTo(0f, 0f); lineTo(l, 0f)
            moveTo(w - l, 0f); lineTo(w, 0f); lineTo(w, l)
            moveTo(w, h - l); lineTo(w, h); lineTo(w - l, h)
            moveTo(l, h); lineTo(0f, h); lineTo(0f, h - l)
        }
        drawPath(p, color, style = Stroke(s, cap = StrokeCap.Square, join = StrokeJoin.Miter))
    }
}
