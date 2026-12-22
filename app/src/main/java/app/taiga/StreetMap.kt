package app.taiga

import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.text.BasicTextField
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

/** A road as metres from the middle, north up. */
private class Road(val points: List<Offset>, val major: Boolean)

private fun load(dir: File, lat: Double, lon: Double): List<Road> {
    val file = File(dir, "streets_${lat}_$lon.json")
    // a saved copy that no longer parses (or is empty) is thrown away and fetched again, so it can never stick
    val saved = if (file.exists()) runCatching { JSONObject(file.readText()).getJSONArray("elements") }.getOrNull() else null
    val ways = if (saved != null && saved.length() > 0) saved else {
        file.delete()
        val text = fetch(lat, lon)
        val fresh = JSONObject(text).getJSONArray("elements")
        check(fresh.length() > 0) { "no streets found there" }
        file.writeText(text)
        fresh
    }
    val kx = 111_320.0 * cos(Math.toRadians(lat))
    return List(ways.length()) { i ->
        val w = ways.getJSONObject(i)
        val g = w.getJSONArray("geometry")
        val kind = w.getJSONObject("tags").optString("highway")
        Road(
            List(g.length()) { j -> g.getJSONObject(j).let { Offset(((it.getDouble("lon") - lon) * kx).toFloat(), ((lat - it.getDouble("lat")) * 110_540.0).toFloat()) } },
            kind in setOf("motorway", "trunk", "primary", "secondary", "tertiary"),
        )
    }
}

private fun parseSpot(s: String): Pair<Double, Double>? {
    val n = s.trim().trim('(', ')').split(",").map { it.trim().toDoubleOrNull() ?: return null }
    return if (n.size == 2 && n[0] in -85.0..85.0 && n[1] in -180.0..180.0) n[0] to n[1] else null
}

private val OVERPASS = listOf(
    "https://overpass.private.coffee/api/interpreter",
    "https://overpass-api.de/api/interpreter",
    "https://overpass.kumi.systems/api/interpreter",
)

/** Streets a person or a vehicle uses. Footpaths, steps and the like only make the answer large enough for a public server to refuse. */
private fun roadQuery(lat: Double, lon: Double) =
    "[out:json][timeout:25];way[highway][highway!~\"^(footway|path|steps|cycleway|bridleway|corridor|track|proposed|construction)$\"](around:800,$lat,$lon);out geom;"

/**
 * A busy server answers with a web page or an error code instead of data, so check before reading it, and try another.
 * A rate limit (429, 503) is quick to answer, so it gets one more go after a short pause. The message names what each
 * server said, so a failure can be reported and understood instead of guessed at.
 */
private fun fetch(lat: Double, lon: Double, servers: List<String> = OVERPASS, pauseMs: Long = 2000): String {
    val q = URLEncoder.encode(roadQuery(lat, lon), "UTF-8")
    val said = ArrayList<String>()
    for (server in servers) {
        val host = URL(server).host.removePrefix("overpass.").removePrefix("overpass-")
        for (attempt in 0..1) {
            try {
                val c = URL("$server?data=$q").openConnection() as HttpURLConnection
                c.setRequestProperty("User-Agent", "TAIGA-companion/1.0 (https://github.com/11dot04/TAIGA)")
                c.setRequestProperty("Referer", "https://github.com/11dot04/TAIGA")
                c.connectTimeout = 15000; c.readTimeout = 30000
                val code = c.responseCode
                if (code == 200) {
                    val body = c.inputStream.bufferedReader().use { it.readText() }
                    if (body.trimStart().startsWith("{")) return body
                    said += "$host sent a web page"
                    break
                }
                said += "$host $code"
                if ((code == 429 || code == 503) && attempt == 0) { Thread.sleep(pauseMs); continue }
                break
            } catch (e: java.io.IOException) {
                said += "$host no answer"
                break
            }
        }
    }
    error("the map servers are busy (${said.joinToString(", ")}), give it a minute")
}

/** Our ground: the streets draw themselves outward from the meeting spot. Pinch, drag and twist. */
@Composable
fun GroundScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val dir = ctx.filesDir
    val prefs = remember { ctx.getSharedPreferences("ground", 0) }
    // starts in central Kolkata until someone sets the spot
    var spot by remember { mutableStateOf(prefs.getString("spot", null) ?: "22.5726, 88.3639") }
    var draft by remember { mutableStateOf(spot) }
    var editing by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var roads by remember { mutableStateOf<List<Road>?>(null) }
    LaunchedEffect(spot, attempt) {
        roads = null; error = null
        val (lat, lon) = parseSpot(spot) ?: return@LaunchedEffect
        val result = withContext(Dispatchers.IO) { runCatching { load(dir, lat, lon) } }
        roads = result.getOrNull()
        error = result.exceptionOrNull()?.let { it.message ?: "no connection" }
    }
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(roads) { reveal.snapTo(0f); if (roads != null) reveal.animateTo(1f, tween(2400, easing = FastOutSlowInEasing)) }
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
            val small = sans(700, 15.sp, Orange)
            fun Modifier.tap(action: () -> Unit) = pointerInput(action) { detectTapGestures { action() } }.padding(vertical = 12.dp)
            if (error != null) BasicText("Couldn’t draw it: $error. Tap to retry.", Modifier.tap { attempt++ }, style = small)
            else if (roads == null) BasicText("Surveying… a busy server can take a minute or two.", Modifier.padding(vertical = 12.dp), style = small)
            BasicText(if (editing) "Cancel" else "Move the spot", Modifier.tap { editing = !editing; draft = spot }, style = small)
            if (editing) {
                BasicText("Long-press the place in Google Maps, then paste its two numbers.", style = sans(500, 13.sp, Paper))
                BasicTextField(
                    draft, { draft = it },
                    Modifier.padding(vertical = 10.dp).fillMaxWidth().background(Black).border(1.dp, Orange).padding(14.dp),
                    textStyle = sans(700, 20.sp, Paper), cursorBrush = SolidColor(Orange), singleLine = true,
                )
                val ok = parseSpot(draft) != null
                BasicText(if (ok) "Save and survey" else "Latitude, longitude", Modifier.tap {
                    if (ok) { spot = draft.trim(); prefs.edit().putString("spot", spot).apply(); editing = false }
                }, style = sans(900, 18.sp, if (ok) Orange else Paper.copy(alpha = 0.5f)))
            }
        }
        BasicText("© OpenStreetMap contributors\nThe spot is sent to public map servers to fetch the streets.", Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(18.dp), style = sans(500, 11.sp, Paper.copy(alpha = 0.6f)))
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}
