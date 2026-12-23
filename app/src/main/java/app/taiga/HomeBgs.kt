package app.taiga

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** Single non-overlapping Swiss plus path used on the map plot and sector markers. */
private fun bgPlusPath(cx: Float, cy: Float, arm: Float, half: Float): Path = Path().apply {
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

/**
 * F1 circuit outline marking how much of today has elapsed.
 * Clean closed Swiss loop with sector markers and a live position dot.
 */
@Composable
fun DayLapBackground(modifier: Modifier, bg: Color, ink: Color, accent: Color) {
    var sec by remember { mutableLongStateOf(LocalTime.now().toSecondOfDay().toLong()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            sec = LocalTime.now().toSecondOfDay().toLong()
        }
    }
    val frac = (sec / 86400f).coerceIn(0f, 1f)
    val hh = (sec / 3600).toString().padStart(2, '0')
    val mm = ((sec % 3600) / 60).toString().padStart(2, '0')
    val pct = (frac * 100f).toInt()

    Box(modifier.fillMaxSize()) {
        Canvas(
            Modifier.fillMaxSize().drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(0.66f to Color.Transparent, 0.86f to bg))
            },
        ) {
            val w = size.width
            val h = size.height
            // Normalized Suzuka/Monza-inspired flowing closed circuit in upper 58% of hero
            val pts = listOf(
                0.20f to 0.34f,
                0.42f to 0.24f,
                0.62f to 0.25f,
                0.79f to 0.20f,
                0.86f to 0.30f,
                0.74f to 0.38f,
                0.64f to 0.37f,
                0.56f to 0.46f,
                0.74f to 0.50f,
                0.68f to 0.56f,
                0.38f to 0.53f,
                0.24f to 0.51f,
                0.14f to 0.44f,
            ).map { (x, y) -> Offset(x * w, y * h) }

            val track = Path().apply {
                val last = pts.last()
                val first = pts.first()
                moveTo((last.x + first.x) / 2f, (last.y + first.y) / 2f)
                for (i in pts.indices) {
                    val cur = pts[i]
                    val next = pts[(i + 1) % pts.size]
                    quadraticBezierTo(cur.x, cur.y, (cur.x + next.x) / 2f, (cur.y + next.y) / 2f)
                }
                close()
            }

            // Faint orthogonal Swiss guide grid
            val step = 48.dp.toPx()
            var gx = step
            while (gx < w) {
                drawLine(ink, Offset(gx, 0f), Offset(gx, h * 0.68f), 1f, alpha = 0.06f)
                gx += step
            }
            var gy = step
            while (gy < h * 0.68f) {
                drawLine(ink, Offset(0f, gy), Offset(w, gy), 1f, alpha = 0.06f)
                gy += step
            }

            // Unelapsed track outline
            drawPath(track, ink.copy(alpha = 0.22f), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

            val pm = PathMeasure()
            pm.setPath(track, true)
            val total = pm.length
            val elapsed = Path()
            pm.getSegment(0f, total * frac, elapsed, true)
            drawPath(elapsed, accent, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

            // Sector + markers at 0, 1/3, 2/3
            listOf(0f, 1f / 3f, 2f / 3f).forEach { f ->
                val p = pm.getPosition(total * f)
                drawPath(bgPlusPath(p.x, p.y, 5.dp.toPx(), 1.1.dp.toPx()), ink.copy(alpha = 0.5f))
            }

            // Live dot at current time
            val nowPt = pm.getPosition(total * frac)
            drawCircle(accent.copy(alpha = 0.26f), 14.dp.toPx(), nowPt)
            drawCircle(bg, 6.dp.toPx(), nowPt)
            drawCircle(accent, 4.dp.toPx(), nowPt)
        }
        Column(
            Modifier.align(Alignment.TopStart).padding(start = 18.dp, top = 112.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            BasicText("DAY LAP · $pct%", style = geo(700, 10.sp, accent, tracking = 1.2.sp))
            BasicText("$hh:$mm", style = sansNum(800, 32.sp, ink, tracking = (-1.2).sp))
        }
    }
}

/**
 * Minimalist vector outline of India with our live weather-town coordinates plotted as `+` marks.
 */
@Composable
fun IndiaMapBackground(
    places: Map<String, Place>,
    modifier: Modifier,
    bg: Color,
    ink: Color,
    accent: Color,
) {
    // Representative fallback coords if a friend hasn't synced a weather town yet.
    val fallback = mapOf(
        "ARYR" to (26.12 to 85.39), // Muzaffarpur
        "ARYK" to (28.61 to 77.21), // Delhi
        "NIKK" to (25.21 to 75.86), // Kota
        "AYUR" to (22.57 to 88.36), // Kolkata
    )
    // Approximate India bounding box in lat/lon for clean projection
    val minLon = 67.5; val maxLon = 97.5
    val minLat = 6.8; val maxLat = 36.2

    // Simplified recognisable India coastline/border polygon (lat, lon)
    val outline = listOf(
        35.5 to 74.5, 34.8 to 77.8, 32.8 to 79.0, 31.0 to 78.8, 29.8 to 80.3,
        28.6 to 81.2, 27.6 to 84.5, 26.8 to 88.2, 28.0 to 90.0, 27.8 to 93.5,
        28.8 to 96.5, 26.8 to 95.3, 25.2 to 94.5, 23.4 to 93.0, 22.0 to 92.4,
        24.2 to 91.5, 26.0 to 90.0, 24.4 to 88.6, 22.2 to 88.8, 21.6 to 87.2,
        19.6 to 85.4, 17.7 to 83.2, 15.8 to 80.8, 13.0 to 80.2, 10.2 to 79.6,
        8.1 to 77.5, 9.8 to 76.2, 12.8 to 74.8, 15.5 to 73.7, 19.0 to 72.8,
        21.2 to 72.6, 20.8 to 70.4, 22.6 to 68.8, 23.8 to 69.8, 25.8 to 70.5,
        28.0 to 72.8, 30.8 to 74.0, 32.6 to 74.6,
    )

    Box(modifier.fillMaxSize()) {
        Canvas(
            Modifier.fillMaxSize().drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(0.66f to Color.Transparent, 0.86f to bg))
            },
        ) {
            val mapW = size.width * 0.82f
            val mapH = size.height * 0.50f
            val left = (size.width - mapW) / 2f
            val top = size.height * 0.14f

            fun proj(lat: Double, lon: Double): Offset {
                val x = left + ((lon - minLon) / (maxLon - minLon)).toFloat() * mapW
                val y = top + (1f - ((lat - minLat) / (maxLat - minLat)).toFloat()) * mapH
                return Offset(x, y)
            }

            // Faint lat/lon grid hairlines
            listOf(12.0, 18.0, 24.0, 30.0).forEach { lat ->
                val y = proj(lat, minLon).y
                drawLine(ink, Offset(left, y), Offset(left + mapW, y), 1f, alpha = 0.08f)
            }
            listOf(72.0, 78.0, 84.0, 90.0).forEach { lon ->
                val x = proj(minLat, lon).x
                drawLine(ink, Offset(x, top), Offset(x, top + mapH), 1f, alpha = 0.08f)
            }

            val path = Path().apply {
                outline.forEachIndexed { i, (lat, lon) ->
                    val pt = proj(lat, lon)
                    if (i == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
                }
                close()
            }
            drawPath(path, ink.copy(alpha = 0.05f))
            drawPath(path, ink.copy(alpha = 0.34f), style = Stroke(1.3.dp.toPx(), join = StrokeJoin.Round))

            val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = ink.copy(alpha = 0.8f).toArgb()
                textSize = 9.dp.toPx()
                typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
                letterSpacing = 0.08f
            }

            ORDER.forEach { name ->
                val pl = places[name]
                val coords = if (pl != null && (pl.lat != 0.0 || pl.lon != 0.0)) pl.lat to pl.lon else fallback[name] ?: return@forEach
                val pt = proj(coords.first, coords.second)
                drawPath(bgPlusPath(pt.x, pt.y, 7.dp.toPx(), 1.5.dp.toPx()), accent)
                drawContext.canvas.nativeCanvas.drawText(name, pt.x + 10.dp.toPx(), pt.y + 3.dp.toPx(), labelPaint)
            }
        }
        BasicText(
            "COORDINATES · ${places.size.coerceAtLeast(1)} LIVE",
            Modifier.align(Alignment.TopStart).padding(start = 18.dp, top = 112.dp),
            style = geo(700, 10.sp, accent, tracking = 1.2.sp),
        )
    }
}

/**
 * Swiss poster countdown to TAIGA's 10th anniversary (2027).
 */
@Composable
fun CountdownBackground(modifier: Modifier, bg: Color, ink: Color, accent: Color) {
    val today = remember { LocalDate.now() }
    val target = remember(today) {
        val ten = LocalDate.of(2027, 1, 1)
        if (!today.isAfter(ten)) ten else LocalDate.of(today.year + 1, 1, 1)
    }
    val days = remember(today, target) { ChronoUnit.DAYS.between(today, target).coerceAtLeast(0L) }
    val start = remember(target) { LocalDate.of(2017, 1, 1) }
    val totalDays = ChronoUnit.DAYS.between(start, target).coerceAtLeast(1L).toFloat()
    val progress = (ChronoUnit.DAYS.between(start, today).toFloat() / totalDays).coerceIn(0f, 1f)

    Box(modifier.fillMaxSize()) {
        DotMatrixField(
            Modifier.fillMaxSize().drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(0.66f to Color.Transparent, 0.86f to bg))
            },
            color = ink,
            alpha = 0.12f,
            spacing = 22.dp,
            dotRadius = 1.3.dp,
            withCross = true,
            crossAt = Offset(0.84f, 0.3f),
            crossColor = accent.copy(alpha = 0.55f),
            ignoreSetting = true,
        )
        Column(
            Modifier.align(Alignment.CenterStart).padding(horizontal = 18.dp).padding(bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BasicText(
                if (target.year == 2027) "TEN YEARS · 2017 → 2027" else "NEXT CHAPTER · ${target.year}",
                style = geo(700, 10.sp, accent, tracking = 1.4.sp),
            )
            BasicText(
                days.toString().padStart(3, '0'),
                style = sansNum(900, 104.sp, ink, tracking = (-5).sp, line = 92.sp),
            )
            BasicText(
                if (days == 1L) "DAY TO GO" else "DAYS TO GO",
                style = geo(700, 11.sp, ink.copy(alpha = 0.6f), tracking = 1.6.sp),
            )
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(0.75f).height(4.dp)) {
                Box(Modifier.weight(progress.coerceAtLeast(0.01f)).height(4.dp).padding(end = 2.dp)) {
                    Canvas(Modifier.fillMaxSize()) { drawRect(accent) }
                }
                Box(Modifier.weight((1f - progress).coerceAtLeast(0.01f)).height(4.dp)) {
                    Canvas(Modifier.fillMaxSize()) { drawRect(ink.copy(alpha = 0.16f)) }
                }
            }
        }
    }
}

/** Crisp Swiss halftone dot grid background for Home. */
@Composable
fun GridHeroBackground(modifier: Modifier, ink: Color, accent: Color) {
    Box(modifier.fillMaxSize()) {
        DotMatrixField(
            Modifier.fillMaxSize(),
            color = ink,
            alpha = 0.18f,
            spacing = 20.dp,
            dotRadius = 1.5.dp,
            withCross = true,
            crossAt = Offset(0.78f, 0.34f),
            crossColor = accent.copy(alpha = 0.8f),
            ignoreSetting = true,
        )
    }
}
