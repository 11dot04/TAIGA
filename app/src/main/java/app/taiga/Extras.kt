package app.taiga

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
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

/** A vintage survey sheet of invented ground: thin contours, every fifth one heavy. */
@Composable
fun Contours(seed: Int, modifier: Modifier = Modifier) {
    Spacer(modifier.drawWithCache {
        val cell = 7.dp.toPx()
        val nx = (size.width / cell).toInt() + 2
        val ny = (size.height / cell).toInt() + 2
        val r = kotlin.random.Random(seed)
        val hills = List(7) { floatArrayOf(r.nextFloat() * nx, r.nextFloat() * ny, 7f + r.nextFloat() * 16f, r.nextFloat() * 1.4f - 0.4f) }
        val z = Array(ny) { y -> FloatArray(nx) { x ->
            var v = 0.04f * sin(x * 0.31f + seed) * cos(y * 0.23f)
            for (h in hills) v += h[3] * exp(-((x - h[0]).pow(2) + (y - h[1]).pow(2)) / (2 * h[2] * h[2]))
            v
        } }
        val thin = Path()
        val heavy = Path()
        for (step in -8..30) {
            val level = step * 0.075f
            val path = if (step % 5 == 0) heavy else thin
            for (y in 0 until ny - 1) for (x in 0 until nx - 1) {
                val v = floatArrayOf(z[y][x], z[y][x + 1], z[y + 1][x + 1], z[y + 1][x])
                val cuts = ArrayList<Offset>(4)
                for (e in 0..3) {
                    val a = v[e]; val b = v[(e + 1) % 4]
                    if ((a > level) == (b > level)) continue
                    val t = (level - a) / (b - a)
                    val p = when (e) { 0 -> Offset(t, 0f); 1 -> Offset(1f, t); 2 -> Offset(1f - t, 1f); else -> Offset(0f, 1f - t) }
                    cuts.add(Offset((x + p.x) * cell, (y + p.y) * cell))
                }
                for (i in 0 until cuts.size - 1 step 2) { path.moveTo(cuts[i].x, cuts[i].y); path.lineTo(cuts[i + 1].x, cuts[i + 1].y) }
            }
        }
        onDrawBehind {
            drawPath(thin, Orange.copy(alpha = 0.22f), style = androidx.compose.ui.graphics.drawscope.Stroke(0.7.dp.toPx()))
            drawPath(heavy, Orange.copy(alpha = 0.5f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.4.dp.toPx()))
        }
    })
}

/** Tall poster Devanagari in the phone's own face, stretched, with a slanted paper headline bar. */
@Composable
fun TallHindi(word: String, ink: Color, size: TextUnit, modifier: Modifier = Modifier) {
    Box(modifier.drawWithCache {
        onDrawWithContent {
            drawContent()
            val y = this.size.height * 0.3f
            drawLine(Paper, Offset(0f, y + 4.dp.toPx()), Offset(this.size.width, y - 4.dp.toPx()), 5.dp.toPx())
        }
    }.padding(vertical = 14.dp)) {
        BasicText(word, Modifier.graphicsLayer { scaleY = 1.7f }, style = TextStyle(color = ink, fontSize = size, fontWeight = FontWeight.Black), softWrap = false)
    }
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
    val up = sky.bodies.filter { it.key != Body.SUN && it.value.up }
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp)) {
        BasicText("The sky that night", style = sans(800, 26.sp, Paper, tracking = (-0.8).sp))
        Box(Modifier.fillMaxWidth().height(220.dp)) {
            Contours(date.hashCode(), Modifier.fillMaxSize())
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
    }
}
