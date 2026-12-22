package app.taiga

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.cos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

// Placeholder: the middle of Kolkata. Change these two numbers to the real hangout.
private const val LAT = 22.5726
private const val LON = 88.3639

/** A road as metres from the middle, north up. */
private class Road(val points: List<Offset>, val major: Boolean)

private fun load(dir: File): List<Road> {
    val file = File(dir, "ground_${LAT}_$LON.json")
    val text = if (file.exists()) file.readText() else {
        val q = "[out:json][timeout:25];way[highway](around:1200,$LAT,$LON);out geom;"
        val c = URL("https://overpass-api.de/api/interpreter?data=" + URLEncoder.encode(q, "UTF-8")).openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", "TAIGA-app")
        c.connectTimeout = 15000; c.readTimeout = 30000
        c.inputStream.bufferedReader().readText().also { file.writeText(it) }
    }
    val ways = JSONObject(text).getJSONArray("elements")
    val kx = 111_320.0 * cos(Math.toRadians(LAT))
    return List(ways.length()) { i ->
        val w = ways.getJSONObject(i)
        val g = w.getJSONArray("geometry")
        val kind = w.getJSONObject("tags").optString("highway")
        Road(
            List(g.length()) { j -> g.getJSONObject(j).let { Offset(((it.getDouble("lon") - LON) * kx).toFloat(), ((LAT - it.getDouble("lat")) * 110_540.0).toFloat()) } },
            kind in setOf("motorway", "trunk", "primary", "secondary", "tertiary"),
        )
    }
}

/** Our ground: the streets draw themselves outward from the meeting spot. Pinch, drag and twist. */
@Composable
fun GroundScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val dir = LocalContext.current.filesDir
    var roads by remember { mutableStateOf<List<Road>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        roads = withContext(Dispatchers.IO) { runCatching { load(dir) }.getOrNull() }
        failed = roads == null
    }
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(roads) { if (roads != null) reveal.animateTo(1f, tween(2400, easing = FastOutSlowInEasing)) }
    val pulse by rememberInfiniteTransition(label = "spot").animateFloat(0f, 1f, infiniteRepeatable(tween(1800)), label = "pulse")
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var turn by remember { mutableFloatStateOf(-12f) }
    val paths = remember(roads) {
        val minor = Path(); val major = Path()
        roads?.forEach { r ->
            val path = if (r.major) major else minor
            r.points.forEachIndexed { i, o -> if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y) }
        }
        minor to major
    }
    Box(Modifier.fillMaxSize().background(Black)) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(Unit) {
                detectTransformGestures { _, drag, z, r -> pan += drag; zoom = (zoom * z).coerceIn(0.5f, 5f); turn += r }
            },
        ) {
            val s = size.width / 1300f * zoom
            val mid = center + pan
            val circle = Path().apply { addOval(androidx.compose.ui.geometry.Rect(mid, reveal.value * size.height * 1.5f + 1f)) }
            clipPath(circle) {
                withTransform({ translate(mid.x, mid.y); rotate(turn, Offset.Zero); scale(s, s, Offset.Zero) }) {
                    drawPath(paths.first, Orange.copy(alpha = 0.55f), style = Stroke(1.dp.toPx() / s, cap = StrokeCap.Round))
                    drawPath(paths.second, Orange, style = Stroke(5.dp.toPx() / s, cap = StrokeCap.Round))
                }
            }
            drawCircle(Paper, (10 + 40 * pulse).dp.toPx(), mid, alpha = 1f - pulse, style = Stroke(2.dp.toPx()))
            drawCircle(Paper, 7.dp.toPx(), mid)
        }
        Column(Modifier.statusBarsPadding().padding(18.dp)) {
            BasicText("OUR\nGROUND", style = sans(900, 72.sp, Paper, tracking = (-3.5).sp, line = 64.sp))
            if (roads == null) BasicText(if (failed) "The map needs a connection the first time." else "Surveying…", style = sans(500, 14.sp, Orange))
        }
        BasicText("© OpenStreetMap contributors", Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(18.dp), style = sans(500, 11.sp, Paper.copy(alpha = 0.6f)))
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}
