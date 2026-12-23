package app.taiga

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private const val DAY = 86_400_000L
private val STAMP = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH).withZone(ZoneOffset.ofHoursMinutes(5, 30))

/**
 * The solar system from above, where it really stood on a given night. Drag sideways to move through time,
 * or let it run. Distances are square-rooted so Mercury and Saturn fit on one sheet; angles are true.
 */
@Composable
fun OrreryScreen(startMillis: Long, onDismiss: () -> Unit) {
    var t by remember { mutableStateOf(startMillis) }
    var running by remember { mutableStateOf(false) }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) t += ((now - last) / 1e9 * 45 * DAY).toLong()
                last = now
            }
        }
    }
    val system = remember(t / 3_600_000L) { Heavens.system(t) }
    val phase = remember(t / 3_600_000L) { Heavens.moonPhase(t) }
    val ink = Paper
    val accent = Orange

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        AutoStatusIcons()
        Box(Modifier.fillMaxSize().background(Black)) {
            Canvas(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    detectHorizontalDragGestures { _, drag -> running = false; t += (drag / density * 2.0 * DAY).toLong() }
                },
            ) {
                val c = Offset(size.width / 2f, size.height * 0.5f)
                val reach = minOf(size.width, size.height * 0.8f) / 2f - 16 * density
                fun radius(au: Double) = (reach * sqrt(au / 10.0)).toFloat()
                fun place(lon: Double, au: Double): Offset {
                    val a = Math.toRadians(lon)
                    val r = radius(au)
                    return Offset(c.x + r * cos(a).toFloat(), c.y - r * sin(a).toFloat())
                }
                val label = android.graphics.Paint().apply {
                    isAntiAlias = true; textSize = 11 * density; color = ink.copy(alpha = 0.75f).toArgb(); letterSpacing = 0.08f
                }
                for (au in listOf(0.387, 0.723, 1.0, 1.524, 5.203, 9.555)) {
                    drawCircle(ink.copy(alpha = 0.16f), radius(au), c, style = Stroke(1f * density))
                }
                // the line to the March equinox, longitude 0
                drawLine(ink.copy(alpha = 0.16f), c, Offset(c.x + reach, c.y), 1f * density)
                drawCircle(accent, 9 * density, c)
                system.worlds.forEach { w ->
                    val p = place(w.lon, w.au)
                    val earth = w.name == "Earth"
                    val dot = when (w.name) { "Jupiter" -> 6f; "Saturn" -> 5.5f; "Mercury" -> 2.6f; else -> 3.6f } * density
                    drawCircle(if (earth) accent else ink, dot, p)
                    if (earth) drawCircle(accent, dot + 5 * density, p, style = Stroke(1f * density))
                    drawContext.canvas.nativeCanvas.drawText(w.name.uppercase(), p.x + dot + 6 * density, p.y + 4 * density, label)
                }
                system.worlds.first { it.name == "Earth" }.let { e ->
                    val p = place(e.lon, e.au)
                    val a = Math.toRadians(system.moonLon)
                    val m = Offset(p.x + 20 * density * cos(a).toFloat(), p.y - 20 * density * sin(a).toFloat())
                    drawCircle(ink.copy(alpha = 0.2f), 20 * density, p, style = Stroke(1f * density))
                    drawCircle(ink, 2.2f * density, m)
                }
            }
            Column(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(horizontal = 24.dp, vertical = 20.dp)) {
                BasicText("THE SYSTEM, FROM ABOVE", style = sans(700, 12.sp, accent, tracking = 1.6.sp))
                Spacer(Modifier.height(6.dp))
                BasicText(STAMP.format(Instant.ofEpochMilli(t)), style = sans(800, 44.sp, ink, tracking = (-1.6).sp))
                Spacer(Modifier.height(6.dp))
                val earth = system.worlds.first { it.name == "Earth" }
                BasicText(
                    "Earth ${"%.3f".format(Locale.ENGLISH, earth.au)} AU from the Sun. Moon ${(phase.illumination * 100).roundToInt()}% lit.",
                    style = sans(500, 14.sp, ink.copy(alpha = 0.7f), line = 20.sp),
                )
            }
            Column(Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(horizontal = 24.dp, vertical = 24.dp)) {
                BasicText(
                    "Drag sideways to move through time. Distances are square-rooted to fit; angles are true. Low-precision elements, good to a degree or so.",
                    style = sans(500, 12.sp, ink.copy(alpha = 0.55f), line = 17.sp),
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    BasicText("Next new moon", style = sans(800, 18.sp, ink), modifier = Modifier.clickable { running = false; t = Heavens.nextPhase(t, 0.0) })
                    BasicText("Next full moon", style = sans(800, 18.sp, ink), modifier = Modifier.clickable { running = false; t = Heavens.nextPhase(t, 180.0) })
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    BasicText(if (running) "Stop" else "Run", style = sans(800, 18.sp, accent), modifier = Modifier.clickable { running = !running })
                    BasicText("That night", style = sans(800, 18.sp, ink), modifier = Modifier.clickable { running = false; t = startMillis })
                    BasicText("Close", style = sans(800, 18.sp, ink.copy(alpha = 0.7f)), modifier = Modifier.clickable(onClick = onDismiss))
                }
            }
        }
    }
}
