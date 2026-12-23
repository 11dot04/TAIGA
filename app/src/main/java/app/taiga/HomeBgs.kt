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

/** Real Suzuka International Racing Course coordinates (jp-1962.geojson), cos(34.84°) aspect-corrected. */
private val SUZUKA_ASPECT = 1.873f
private val SUZUKA_PTS = listOf(
    0.854f to 0.534f, 0.988f to 0.839f, 0.998f to 0.875f, 1.000f to 0.907f, 0.990f to 0.968f,
    0.981f to 0.991f, 0.967f to 1.000f, 0.942f to 0.982f, 0.891f to 0.836f, 0.876f to 0.819f,
    0.844f to 0.815f, 0.825f to 0.799f, 0.816f to 0.772f, 0.802f to 0.684f, 0.778f to 0.649f,
    0.742f to 0.645f, 0.723f to 0.633f, 0.708f to 0.604f, 0.703f to 0.571f, 0.704f to 0.542f,
    0.719f to 0.448f, 0.714f to 0.420f, 0.700f to 0.393f, 0.675f to 0.369f, 0.654f to 0.355f,
    0.627f to 0.351f, 0.607f to 0.356f, 0.575f to 0.385f, 0.549f to 0.429f, 0.500f to 0.542f,
    0.424f to 0.557f, 0.415f to 0.550f, 0.412f to 0.531f, 0.388f to 0.300f, 0.385f to 0.244f,
    0.390f to 0.213f, 0.404f to 0.150f, 0.405f to 0.136f, 0.399f to 0.126f, 0.391f to 0.124f,
    0.366f to 0.192f, 0.345f to 0.255f, 0.332f to 0.280f, 0.310f to 0.306f, 0.278f to 0.318f,
    0.245f to 0.318f, 0.209f to 0.301f, 0.164f to 0.262f, 0.142f to 0.228f, 0.122f to 0.182f,
    0.098f to 0.074f, 0.084f to 0.022f, 0.070f to 0.004f, 0.048f to 0.001f, 0.016f to 0.016f,
    0.002f to 0.044f, 0.001f to 0.078f, 0.006f to 0.107f, 0.024f to 0.139f, 0.052f to 0.184f,
    0.111f to 0.260f, 0.155f to 0.301f, 0.211f to 0.339f, 0.296f to 0.397f, 0.374f to 0.445f,
    0.424f to 0.478f, 0.443f to 0.475f, 0.486f to 0.443f, 0.514f to 0.407f, 0.575f to 0.300f,
    0.592f to 0.275f, 0.603f to 0.262f, 0.609f to 0.264f, 0.622f to 0.287f, 0.637f to 0.281f,
    0.655f to 0.254f, 0.679f to 0.243f, 0.704f to 0.249f, 0.728f to 0.269f, 0.754f to 0.308f,
)

/**
 * Faithful Suzuka International Racing Course (figure-8) showing how much of today has elapsed.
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
            // Fit Suzuka with true 1.873:1 aspect ratio inside the upper hero sky.
            val drawW = w * 0.90f
            val drawH = drawW / SUZUKA_ASPECT
            val ox = (w - drawW) / 2f
            val oy = h * 0.28f

            val pts = SUZUKA_PTS.map { (x, y) -> Offset(ox + x * drawW, oy + y * drawH) }
            val track = Path().apply {
                moveTo(pts[0].x, pts[0].y)
                for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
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

            // Subtle tarmac halo + crisp circuit centerline
            drawPath(track, ink.copy(alpha = 0.09f), style = Stroke(10.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(track, ink.copy(alpha = 0.28f), style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

            // Elapsed accent arc
            val pm = PathMeasure()
            pm.setPath(track, true)
            val total = pm.length
            val elapsed = Path()
            pm.getSegment(0f, total * frac, elapsed, true)
            drawPath(elapsed, accent, style = Stroke(3.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

            // Checkered start/finish marker at t = 0
            val sf = pm.getPosition(0f)
            val sq = 2.8.dp.toPx()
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
                drawPath(swissPlusPath(p.x, p.y, 4.5.dp.toPx(), 1.1.dp.toPx()), ink.copy(alpha = 0.65f))
                drawContext.canvas.nativeCanvas.drawText(lbl, p.x + 7.dp.toPx(), p.y + 3.dp.toPx(), labelPaint)
            }

            // Live car dot
            val nowPt = pm.getPosition(total * frac)
            drawCircle(accent.copy(alpha = 0.25f), 12.dp.toPx(), nowPt)
            drawCircle(bg, 5.5.dp.toPx(), nowPt)
            drawCircle(accent, 3.8.dp.toPx(), nowPt)
        }
        Row(
            Modifier.align(Alignment.TopStart).padding(start = 18.dp, top = 110.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                BasicText("SUZUKA / $sector / $pct%", style = geo(700, 9.sp, accent, tracking = 1.2.sp))
                BasicText("$hh:$mm", style = sansNum(800, 30.sp, ink, tracking = (-1.2).sp, line = 30.sp))
                BasicText("5.807 KM · DAY LAP", style = geo(600, 7.5.sp, ink.copy(alpha = 0.45f), tracking = 0.9.sp))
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
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { CountdownState.load(ctx) }
    val today = remember { LocalDate.now() }
    val ev = CountdownState.activeTarget()
    val target = ev.date
    val days = ChronoUnit.DAYS.between(today, target).coerceAtLeast(0L)
    val start = remember(target) {
        if (ev.id == "anniv" && target.year == 2027) LocalDate.of(2017, 4, 4) else today.minusDays(30)
    }
    val totalDays = ChronoUnit.DAYS.between(start, target).coerceAtLeast(1L).toFloat()
    val progress = (ChronoUnit.DAYS.between(start, today).toFloat() / totalDays).coerceIn(0f, 1f)
    val dateStr = remember(target) {
        "${target.dayOfMonth.toString().padStart(2, '0')} ${target.month.name.take(3)} ${target.year}"
    }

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
                "${ev.title.uppercase()} / $dateStr",
                style = geo(700, 9.5.sp, accent, tracking = 1.3.sp),
                maxLines = 1,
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
