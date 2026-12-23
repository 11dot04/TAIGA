package app.taiga

import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.*

/** A vintage survey sheet of invented ground: index lines, inline rotated heights, and a faint grid. */
@Composable
fun Contours(
    seed: Int,
    modifier: Modifier = Modifier,
    peaks: List<Pair<Offset, Float>> = emptyList(),
    strength: Float = 1f,
    accent: Color = Orange,
    bg: Color = Black,
) {
    Spacer(modifier.drawWithCache {
        val dp = density
        val cell = 4f * dp
        val nx = (size.width / cell).toInt() + 2
        val ny = (size.height / cell).toInt() + 2
        fun hash(i: Double, j: Double, s: Int): Double { val v = sin(i * 127.1 + j * 311.7 + s * 74.7) * 43758.5453; return v - floor(v) }
        fun noise(x: Double, y: Double, scale: Double, s: Int): Double {
            val fx = x / scale; val fy = y / scale
            val i = floor(fx); val j = floor(fy)
            var u = fx - i; var v = fy - j
            u = u * u * (3 - 2 * u); v = v * v * (3 - 2 * v)
            return ((hash(i, j, s) * (1 - u) + hash(i + 1, j, s) * u) * (1 - v) + (hash(i, j + 1, s) * (1 - u) + hash(i + 1, j + 1, s) * u) * v) * 2 - 1
        }
        val z = Array(ny) { row -> FloatArray(nx) { col ->
            val x = col * 4.0; val y = row * 4.0
            var h = noise(x, y, 110.0, seed) * 0.34 + noise(x, y, 48.0, seed + 1) * 0.14 + noise(x, y, 20.0, seed + 2) * 0.03
            for ((at, high) in peaks) {
                val px = x - at.x * size.width / dp; val py = y - at.y * size.height / dp
                h += high * exp(-(px * px + py * py) / (2 * 52.0 * 52.0))
            }
            h.toFloat()
        } }
        val step = 0.065f
        val thin = Path()
        val heavy = Path()
        // k -> (midpoint, tangent degrees keeping text upright)
        val labels = HashMap<Int, Pair<Offset, Float>>()
        val cx = FloatArray(4)
        val cy = FloatArray(4)
        for (y in 0 until ny - 1) for (x in 0 until nx - 1) {
            val a = z[y][x]; val b = z[y][x + 1]; val c = z[y + 1][x + 1]; val d = z[y + 1][x]
            for (k in ceil(minOf(a, b, c, d) / step).toInt()..floor(maxOf(a, b, c, d) / step).toInt()) {
                val l = k * step
                var n = 0
                if ((a > l) != (b > l)) { cx[n] = x + (l - a) / (b - a); cy[n] = y.toFloat(); n++ }
                if ((b > l) != (c > l)) { cx[n] = x + 1f; cy[n] = y + (l - b) / (c - b); n++ }
                if ((c > l) != (d > l)) { cx[n] = x + 1f - (l - c) / (d - c); cy[n] = y + 1f; n++ }
                if ((d > l) != (a > l)) { cx[n] = x.toFloat(); cy[n] = y + 1f - (l - d) / (a - d); n++ }
                val major = k.mod(5) == 0
                val path = if (major) heavy else thin
                for (i in 0 until n - 1 step 2) { path.moveTo(cx[i] * cell, cy[i] * cell); path.lineTo(cx[i + 1] * cell, cy[i + 1] * cell) }
                // Place one inline rotated elevation number per major contour, using local gradient tangent.
                if (major && n > 1 && k !in labels && y > ny * (0.14f + 0.11f * (k / 5).mod(5)) && x > nx / 7 && x < nx * 6 / 7) {
                    val mx = (cx[0] + cx[1]) * 0.5f * cell
                    val my = (cy[0] + cy[1]) * 0.5f * cell
                    val gx = if (x in 1 until nx - 1) z[y][x + 1] - z[y][x - 1] else b - a
                    val gy = if (y in 1 until ny - 1) z[y + 1][x] - z[y - 1][x] else d - a
                    var deg = Math.toDegrees(atan2(gx.toDouble(), -gy.toDouble())).toFloat()
                    if (deg > 90f) deg -= 180f
                    if (deg < -90f) deg += 180f
                    labels[k] = Offset(mx, my) to deg
                }
            }
        }
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = accent.copy(alpha = (0.92f * strength).coerceIn(0f, 1f)).toArgb()
            textSize = 9.5f * dp
            textAlign = android.graphics.Paint.Align.CENTER
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
            letterSpacing = 0.08f
        }
        val bgArgb = bg.toArgb()
        val maskPaint = android.graphics.Paint().apply { color = bgArgb }
        onDrawBehind {
            var g = 98f * dp
            while (g < size.width) { drawLine(accent, Offset(g, 0f), Offset(g, size.height), 1f, alpha = 0.07f * strength); g += 98f * dp }
            g = 120f * dp
            while (g < size.height) { drawLine(accent, Offset(0f, g), Offset(size.width, g), 1f, alpha = 0.07f * strength); g += 120f * dp }
            drawPath(thin, accent.copy(alpha = 0.22f * strength), style = androidx.compose.ui.graphics.drawscope.Stroke(0.75f * dp, cap = StrokeCap.Round))
            drawPath(heavy, accent.copy(alpha = 0.52f * strength), style = androidx.compose.ui.graphics.drawscope.Stroke(1.35f * dp, cap = StrokeCap.Round))
            val nc = drawContext.canvas.nativeCanvas
            labels.forEach { (k, pair) ->
                val (at, deg) = pair
                val text = "${300 + k * 20}"
                val hw = paint.measureText(text) * 0.5f + 3f * dp
                nc.save()
                nc.translate(at.x, at.y)
                nc.rotate(deg)
                nc.drawRect(-hw, -5.5f * dp, hw, 5.5f * dp, maskPaint)
                nc.drawText(text, 0f, 3.2f * dp, paint)
                nc.restore()
            }
        }
    })
}

/** A page that grows out of the spot that was tapped. */
@Composable
fun Grow(from: Offset, content: @Composable () -> Unit) {
    val origin = remember { from }
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, spring(dampingRatio = 0.9f, stiffness = 320f)) }
    Box(Modifier.fillMaxSize().graphicsLayer {
        val v = a.value.coerceIn(0f, 1f)
        transformOrigin = TransformOrigin(origin.x / size.width.coerceAtLeast(1f), origin.y / size.height.coerceAtLeast(1f))
        scaleX = 0.2f + 0.8f * v
        scaleY = scaleX
        alpha = (v * 3f).coerceAtMost(1f)
        clip = v < 0.99f
        shape = RoundedCornerShape((48 * (1 - v)).dp)
    }) { content() }
}

/** The Moon and whatever was above the horizon at 9 pm on the day. */
@Composable
fun SkyThatNight(date: String) {
    // Assumed: the sessions were in Kolkata, in the evening
    val sky = remember(date) {
        runCatching {
            Heavens.at(LocalDate.parse(date).atTime(21, 0).toInstant(ZoneOffset.ofHoursMinutes(5, 30)).toEpochMilli(), 22.57, 88.36)
        }.getOrNull()
    } ?: return
    var orrery by remember { mutableStateOf(false) }
    val night = remember(date) { LocalDate.parse(date).atTime(21, 0).toInstant(ZoneOffset.ofHoursMinutes(5, 30)).toEpochMilli() }
    if (orrery) OrreryScreen(night) { orrery = false }
    val up = sky.bodies.filter { it.key != Body.SUN && it.value.up }
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp)) {
        BasicText("The sky that night", style = sans(800, 26.sp, Paper, tracking = (-0.8).sp))
        Box(Modifier.fillMaxWidth().height(220.dp)) {
            Contours(date.hashCode(), Modifier.fillMaxSize(), strength = 0.8f)
            Canvas(Modifier.fillMaxSize()) {
                // the horizon is the bottom edge, north to north from left to right
                fun at(h: Horizon) = Offset((h.az / 360).toFloat() * size.width, size.height * (1f - (h.alt / 90).toFloat()))
                sky.stars.filter { it.h.up }.forEach { drawCircle(Paper, (2.8f - it.mag.toFloat()).coerceIn(0.6f, 3f) * density, at(it.h)) }
                up.forEach { (b, h) -> drawCircle(Orange, (if (b == Body.MOON) 11 else 5) * density, at(h)) }
                drawLine(Orange, Offset(0f, size.height), Offset(size.width, size.height), 2 * density)
            }
        }
        Spacer(Modifier.height(10.dp))
        BasicText(
            "Moon ${(sky.moon.illumination * 100).roundToInt()}% lit. Up: ${up.keys.joinToString { it.label }.ifEmpty { "no planets" }}. Kolkata, 9 pm.",
            style = sans(500, 14.sp, Paper.copy(alpha = 0.7f), line = 20.sp),
        )
        Spacer(Modifier.height(14.dp))
        BasicText("See the whole system from above", style = sans(800, 16.sp, Orange), modifier = Modifier.clickable { orrery = true })
    }
}
