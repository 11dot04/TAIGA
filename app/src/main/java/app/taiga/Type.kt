package app.taiga

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.floor
import kotlin.random.Random

/** Inter Tight: cap height and the room a descender needs, both in em. */
private const val CAP = 0.727f
private const val DESC = 0.2f

/**
 * Stacked headline lines at an exact baseline-to-baseline pitch.
 *
 * Why this exists: Compose keeps a text block's natural height for its first and last line unless
 * told to trim it, so a headline built from one single-line Text per line (or one paragraph per
 * line) ignores `lineHeight` and stays loose however small the number is. Here every line is
 * measured and drawn at `top + cap + i * pitch`, so [pitch] (in em) is exactly what you see.
 *
 * @param weights per line, the last one repeats (so `listOf(800)` means all heavy)
 * @param tracking letter spacing in em
 * @param indent extra left indent per line index
 * @param right line indexes that are set flush right
 * @param distress 0 = clean; around 0.5 is a very slight worn-ink look (see [erode])
 * @param descenders leave room under the last line for g, j, p, q, y
 * @param ascent room above the caps of the first line for ascenders and the dots of i and j, in em.
 *   A distressed layer clips to its bounds, which was cutting the dots off. Use 0 for all caps.
 */
@Composable
fun TightStack(
    lines: List<String>,
    fontSize: TextUnit,
    color: Color,
    modifier: Modifier = Modifier,
    weights: List<Int> = listOf(800),
    tracking: Float = -0.05f,
    pitch: Float = 0.84f,
    indent: Map<Int, Dp> = emptyMap(),
    right: Set<Int> = emptySet(),
    distress: Float = 0f,
    descenders: Boolean = true,
    ascent: Float = 0.12f,
    seed: Int = 7,
) {
    val measurer = rememberTextMeasurer()
    val d = LocalDensity.current
    val sizePx = with(d) { fontSize.toPx() }
    val layouts = remember(lines, fontSize, color, weights, tracking) {
        lines.mapIndexed { i, l ->
            val w = weights.getOrElse(i) { weights.lastOrNull() ?: 800 }
            measurer.measure(
                text = l,
                style = sans(w, fontSize, color, tracking = (tracking * fontSize.value).sp),
                softWrap = false,
                maxLines = 1,
            )
        }
    }
    val capPx = sizePx * CAP
    val pitchPx = sizePx * pitch
    val ascPx = sizePx * ascent
    val heightPx = ascPx + capPx + pitchPx * (lines.size - 1) + if (descenders) sizePx * DESC else 0f
    val layer = if (distress > 0f) Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen } else Modifier
    Canvas(modifier.fillMaxWidth().height(with(d) { heightPx.toDp() }).then(layer)) {
        layouts.forEachIndexed { i, l ->
            val x = if (i in right) this.size.width - l.size.width else (indent[i] ?: 0.dp).toPx()
            drawText(l, topLeft = Offset(x, ascPx + capPx + i * pitchPx - l.firstBaseline))
        }
        if (distress > 0f) erode(distress, seed)
    }
}

/**
 * Wears the ink away: small round dropouts and a few hairline scratches, punched out of whatever
 * has been drawn so far. Only meaningful on an offscreen layer (TightStack sets that up).
 */
fun DrawScope.erode(amount: Float, seed: Int = 7) {
    val dp = density
    val r = Random(seed)
    val area = size.width * size.height / (dp * dp)
    val holes = (area * 0.02f * amount).toInt()
    repeat(holes) {
        val rad = (0.35f + r.nextFloat() * 0.75f) * dp
        drawCircle(Color.Black, rad, Offset(r.nextFloat() * size.width, r.nextFloat() * size.height), alpha = 0.55f + 0.45f * r.nextFloat(), blendMode = BlendMode.DstOut)
    }
    repeat(holes / 12) {
        val a = r.nextFloat() * 6.2832f
        val len = (5f + r.nextFloat() * 11f) * dp
        val p = Offset(r.nextFloat() * size.width, r.nextFloat() * size.height)
        drawLine(
            Color.Black, p, Offset(p.x + kotlin.math.cos(a) * len, p.y + kotlin.math.sin(a) * len),
            strokeWidth = 0.55f * dp, blendMode = BlendMode.DstOut, alpha = 0.7f,
        )
    }
}

private fun hash2(ix: Int, iy: Int, s: Int): Float {
    var n = ix * 374761393 + iy * 668265263 + s * 1274126177
    n = (n xor (n ushr 13)) * 1274126177
    n = n xor (n ushr 16)
    return (n and 0xffff) / 65535f
}

private fun vnoise(x: Float, y: Float, s: Int): Float {
    val x0 = floor(x).toInt()
    val y0 = floor(y).toInt()
    val fx = x - x0
    val fy = y - y0
    val u = fx * fx * (3f - 2f * fx)
    val v = fy * fy * (3f - 2f * fy)
    val a = hash2(x0, y0, s)
    val b = hash2(x0 + 1, y0, s)
    val c = hash2(x0, y0 + 1, s)
    val e = hash2(x0 + 1, y0 + 1, s)
    return a + (b - a) * u + (c - a) * v + (a - b - c + e) * u * v
}

/**
 * The whole sheet printed with dots, not just the picture: a faint 45-degree halftone screen whose
 * dots swell and shrink with slow noise, then paper grain (dark and light specks that clump).
 * Drawn once on its own layer, so animations above it never make it redraw.
 */
@Composable
fun GrainField(modifier: Modifier = Modifier, seed: Int = 1, ink: Color = Black, paper: Color = Paper, strength: Float = 1f) {
    Canvas(modifier.graphicsLayer { }) {
        val dp = density
        val w = size.width
        val h = size.height
        val r = Random(seed)

        // 1. halftone screen: rows 0.707 apart, odd rows shifted half a step
        val pitch = 7f * dp
        val rowH = pitch * 0.7071f
        val buckets = Array(4) { ArrayList<Offset>() }
        var row = 0
        var y = 0f
        while (y < h + pitch) {
            var x = if (row % 2 == 0) 0f else pitch / 2f
            while (x < w + pitch) {
                val n = vnoise(x / (150f * dp), y / (150f * dp), seed) * 0.65f + vnoise(x / (42f * dp), y / (42f * dp), seed + 9) * 0.35f
                val s = n * n
                val b = (s * 4.2f).toInt()
                if (b >= 1) buckets[(b - 1).coerceAtMost(3)].add(Offset(x, y))
                x += pitch
            }
            y += rowH
            row++
        }
        buckets.forEachIndexed { i, pts ->
            if (pts.isNotEmpty()) drawPoints(
                pts, PointMode.Points, ink.copy(alpha = 0.16f * strength),
                strokeWidth = (0.9f + i * 0.55f) * dp, cap = StrokeCap.Round,
            )
        }

        // 2. paper grain: dark and light specks, with some clumps
        val area = w * h / (dp * dp)
        val dark = ArrayList<Offset>()
        val darkBig = ArrayList<Offset>()
        val light = ArrayList<Offset>()
        repeat((area * 0.011f * strength).toInt()) {
            val p = Offset(r.nextFloat() * w, r.nextFloat() * h)
            val c = vnoise(p.x / (60f * dp), p.y / (60f * dp), seed + 3)
            if (c < 0.42f && r.nextFloat() < 0.6f) return@repeat
            val roll = r.nextFloat()
            when {
                roll < 0.5f -> dark.add(p)
                roll < 0.58f -> darkBig.add(p)
                else -> light.add(p)
            }
        }
        repeat((area * 0.0004f * strength).toInt()) {
            val cx = r.nextFloat() * w
            val cy = r.nextFloat() * h
            repeat(5 + r.nextInt(9)) {
                val q = Offset(cx + (r.nextFloat() - 0.5f) * 18f * dp, cy + (r.nextFloat() - 0.5f) * 18f * dp)
                if (r.nextFloat() < 0.65f) dark.add(q) else light.add(q)
            }
        }
        drawPoints(dark, PointMode.Points, ink.copy(alpha = 0.34f * strength), strokeWidth = 1.1f * dp, cap = StrokeCap.Round)
        drawPoints(darkBig, PointMode.Points, ink.copy(alpha = 0.26f * strength), strokeWidth = 2.1f * dp, cap = StrokeCap.Round)
        drawPoints(light, PointMode.Points, paper.copy(alpha = 0.22f * strength), strokeWidth = 1.3f * dp, cap = StrokeCap.Round)
    }
}
