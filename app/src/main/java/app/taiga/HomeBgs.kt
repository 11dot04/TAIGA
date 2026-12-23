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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONArray
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/**
 * Sophisticated Grand Prix circuit (Suzuka/Spa-inspired flowing loop) marking today elapsed.
 * Features sweeping S-curves, hairpin, long back straight, pit lane hairline, checkered start/finish,
 * DRS dashes, S1/S2/S3 sector `+` marks, and a live position dot with trailing arc.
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
    val sector = when {
        frac < 1f / 3f -> "S1"
        frac < 2f / 3f -> "S2"
        else -> "S3"
    }

    Box(modifier.fillMaxSize()) {
        Canvas(
            Modifier.fillMaxSize().drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(0.66f to Color.Transparent, 0.86f to bg))
            },
        ) {
            val w = size.width
            val h = size.height
            // Technical 19-point closed GP circuit (normalized in upper 60% of hero)
            val pts = listOf(
                0.22f to 0.48f, // Main straight start
                0.56f to 0.49f, // End of main straight
                0.76f to 0.48f, // T1 braking
                0.86f to 0.41f, // T1-T2 fast right-hander
                0.82f to 0.34f, // Sweeping Esses 1
                0.73f to 0.35f, // Esses 2
                0.68f to 0.29f, // Esses 3
                0.79f to 0.25f, // Double-apex corner
                0.83f to 0.19f, // Back ridge
                0.67f to 0.17f, // Fast kink
                0.54f to 0.22f, // Hairpin entry
                0.48f to 0.29f, // Hairpin apex
                0.40f to 0.26f, // Hairpin exit
                0.34f to 0.19f, // Upper sweep
                0.20f to 0.22f, // Spoon curve entry
                0.13f to 0.30f, // Spoon curve apex
                0.21f to 0.36f, // Back straight entry
                0.14f to 0.41f, // Bus-stop chicane
                0.16f to 0.47f, // Final corner onto straight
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

            // Faint orthogonal engineering grid
            val step = 42.dp.toPx()
            var gx = step
            while (gx < w) {
                drawLine(ink, Offset(gx, 0f), Offset(gx, h * 0.66f), 1f, alpha = 0.055f)
                gx += step
            }
            var gy = step
            while (gy < h * 0.66f) {
                drawLine(ink, Offset(0f, gy), Offset(w, gy), 1f, alpha = 0.055f)
                gy += step
            }

            // Wide tarmac shadow halo + inner crisp edge
            drawPath(track, ink.copy(alpha = 0.08f), style = Stroke(12.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(track, ink.copy(alpha = 0.26f), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

            // Parallel pit-lane hairline below main straight
            val pitY = h * 0.515f
            val pitPath = Path().apply {
                moveTo(w * 0.26f, h * 0.485f)
                lineTo(w * 0.30f, pitY)
                lineTo(w * 0.60f, pitY)
                lineTo(w * 0.64f, h * 0.485f)
            }
            drawPath(pitPath, ink.copy(alpha = 0.28f), style = Stroke(1.3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

            // DRS zone dashed indicator along upper straight
            drawLine(
                accent.copy(alpha = 0.5f),
                Offset(w * 0.60f, h * 0.165f),
                Offset(w * 0.78f, h * 0.165f),
                1.4.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)),
            )

            // Elapsed accent arc
            val pm = PathMeasure()
            pm.setPath(track, true)
            val total = pm.length
            val elapsed = Path()
            pm.getSegment(0f, total * frac, elapsed, true)
            drawPath(elapsed, accent, style = Stroke(4.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

            // Checkered start/finish marker at t = 0
            val sf = pm.getPosition(0f)
            val sq = 3.dp.toPx()
            for (r in -1..1) for (c in 0..1) {
                val dark = (r + c) % 2 == 0
                drawRect(
                    if (dark) ink else bg,
                    Offset(sf.x - sq + c * sq, sf.y + r * sq - sq * 0.5f),
                    Size(sq, sq),
                )
            }

            // Sector + ticks at 1/3 and 2/3
            val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = ink.copy(alpha = 0.58f).toArgb()
                textSize = 8.dp.toPx()
                typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
                letterSpacing = 0.1f
            }
            listOf(1f / 3f to "S2", 2f / 3f to "S3").forEach { (f, lbl) ->
                val p = pm.getPosition(total * f)
                drawPath(swissPlusPath(p.x, p.y, 5.dp.toPx(), 1.1.dp.toPx()), ink.copy(alpha = 0.65f))
                drawContext.canvas.nativeCanvas.drawText(lbl, p.x + 8.dp.toPx(), p.y + 3.dp.toPx(), labelPaint)
            }

            // Live car dot
            val nowPt = pm.getPosition(total * frac)
            drawCircle(accent.copy(alpha = 0.25f), 14.dp.toPx(), nowPt)
            drawCircle(bg, 6.dp.toPx(), nowPt)
            drawCircle(accent, 4.dp.toPx(), nowPt)
        }
        Row(
            Modifier.align(Alignment.TopStart).padding(start = 18.dp, top = 110.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                BasicText("DAY LAP / $sector / $pct%", style = geo(700, 9.sp, accent, tracking = 1.2.sp))
                BasicText("$hh:$mm", style = sansNum(800, 30.sp, ink, tracking = (-1.2).sp, line = 30.sp))
            }
        }
    }
}

/** Cached loader for the simplified official DataMeet composite India outline in assets/india.json. */
private fun loadIndiaPolygons(ctx: android.content.Context): List<List<Pair<Double, Double>>> = runCatching {
    val raw = ctx.assets.open("india.json").bufferedReader().use { it.readText() }
    val arr = JSONArray(raw)
    List(arr.length()) { i ->
        val poly = arr.getJSONArray(i)
        List(poly.length()) { j ->
            val pt = poly.getJSONArray(j)
            pt.getDouble(0) to pt.getDouble(1) // lon to lat
        }
    }
}.getOrDefault(emptyList())

/**
 * Faithful composite outline of India (from assets/india.json) with proper cosine latitude
 * correction and our live weather-town coordinates plotted as Swiss `+` marks.
 */
@Composable
fun IndiaMapBackground(
    places: Map<String, Place>,
    modifier: Modifier,
    bg: Color,
    ink: Color,
    accent: Color,
) {
    val ctx = LocalContext.current
    val polygons = remember { loadIndiaPolygons(ctx) }
    val fallback = mapOf(
        "ARYR" to (26.12 to 85.39), // Muzaffarpur
        "ARYK" to (28.61 to 77.21), // Delhi
        "NIKK" to (25.21 to 75.86), // Kota
        "AYUR" to (25.24 to 86.98), // Bhagalpur
    )
    // True WGS84 bounding box of assets/india.json
    val minLon = 68.0; val maxLon = 97.6
    val minLat = 6.7; val maxLat = 37.2
    val cosLat = 0.924f // cos(22.5°)

    Box(modifier.fillMaxSize()) {
        Canvas(
            Modifier.fillMaxSize().drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(0.68f to Color.Transparent, 0.87f to bg))
            },
        ) {
            val lonSpan = ((maxLon - minLon) * cosLat).toFloat()
            val latSpan = (maxLat - minLat).toFloat()
            val availW = size.width * 0.84f
            val availH = size.height * 0.45f
            val scale = minOf(availW / lonSpan, availH / latSpan)
            val mapW = lonSpan * scale
            val mapH = latSpan * scale
            val left = (size.width - mapW) / 2f
            val top = size.height * 0.175f // clears "COORDINATES" label above Kashmir

            fun proj(lat: Double, lon: Double): Offset {
                val x = left + ((lon - minLon) * cosLat).toFloat() * scale
                val y = top + (maxLat - lat).toFloat() * scale
                return Offset(x, y)
            }

            // Faint graticule grid
            listOf(10.0, 16.0, 22.0, 28.0, 34.0).forEach { lat ->
                val y = proj(lat, minLon).y
                drawLine(ink, Offset(left, y), Offset(left + mapW, y), 1f, alpha = 0.065f)
            }
            listOf(70.0, 76.0, 82.0, 88.0, 94.0).forEach { lon ->
                val x = proj(minLat, lon).x
                drawLine(ink, Offset(x, top), Offset(x, top + mapH), 1f, alpha = 0.065f)
            }

            // Draw mainland + islands
            polygons.forEach { poly ->
                if (poly.size < 3) return@forEach
                val path = Path().apply {
                    poly.forEachIndexed { idx, (lon, lat) ->
                        val p = proj(lat, lon)
                        if (idx == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                    }
                    close()
                }
                drawPath(path, ink.copy(alpha = 0.06f))
                drawPath(path, ink.copy(alpha = 0.42f), style = Stroke(1.15.dp.toPx(), join = StrokeJoin.Round))
            }

            val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = ink.copy(alpha = 0.88f).toArgb()
                textSize = 8.5.dp.toPx()
                typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
                letterSpacing = 0.08f
            }

            // Stagger label offsets so nearby Bihar towns (ARYR/AYUR) never overlap
            ORDER.forEach { name ->
                val pl = places[name]
                val coords = if (pl != null && (pl.lat != 0.0 || pl.lon != 0.0)) pl.lat to pl.lon else fallback[name] ?: return@forEach
                val pt = proj(coords.first, coords.second)
                drawPath(swissPlusPath(pt.x, pt.y, 6.dp.toPx(), 1.35.dp.toPx()), accent)
                val (dx, dy, alignRight) = when (name) {
                    "NIKK" -> Triple(-9.dp.toPx(), 3.dp.toPx(), true)
                    "ARYR" -> Triple(8.dp.toPx(), -6.dp.toPx(), false)
                    "AYUR" -> Triple(8.dp.toPx(), 11.dp.toPx(), false)
                    else -> Triple(8.dp.toPx(), 3.dp.toPx(), false)
                }
                labelPaint.textAlign = if (alignRight) android.graphics.Paint.Align.RIGHT else android.graphics.Paint.Align.LEFT
                drawContext.canvas.nativeCanvas.drawText(name, pt.x + dx, pt.y + dy, labelPaint)
            }
        }
        BasicText(
            "COORDINATES / ${places.size.coerceAtLeast(1)} LIVE",
            Modifier.align(Alignment.TopStart).padding(start = 18.dp, top = 110.dp),
            style = geo(700, 9.sp, accent, tracking = 1.2.sp),
        )
    }
}

/**
 * Swiss poster countdown to TAIGA's 10th anniversary (4 April 2027).
 */
@Composable
fun CountdownBackground(modifier: Modifier, bg: Color, ink: Color, accent: Color) {
    val today = remember { LocalDate.now() }
    val target = remember(today) {
        val ten = LocalDate.of(2027, 4, 4)
        if (!today.isAfter(ten)) ten else LocalDate.of(today.year + 1, 4, 4)
    }
    val days = remember(today, target) { ChronoUnit.DAYS.between(today, target).coerceAtLeast(0L) }
    val start = remember(target) {
        if (target.year == 2027) LocalDate.of(2017, 4, 4) else LocalDate.of(target.year - 1, 4, 4)
    }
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
            crossAt = Offset(0.84f, 0.28f),
            crossColor = accent.copy(alpha = 0.6f),
            ignoreSetting = true,
        )
        Column(
            Modifier.align(Alignment.CenterStart).padding(horizontal = 18.dp).padding(bottom = 128.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BasicText(
                if (target.year == 2027) "TEN YEARS / 04 APR 2017 — 04 APR 2027" else "ANNIVERSARY / 04 APR ${target.year}",
                style = geo(700, 9.5.sp, accent, tracking = 1.3.sp),
            )
            BasicText(
                days.toString().padStart(3, '0'),
                style = sansNum(900, 102.sp, ink, tracking = (-5).sp, line = 90.sp),
            )
            BasicText(
                if (days == 1L) "DAY TO GO" else "DAYS TO GO",
                style = geo(700, 10.sp, ink.copy(alpha = 0.6f), tracking = 1.6.sp),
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
