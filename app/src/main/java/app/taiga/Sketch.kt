package app.taiga

import androidx.compose.foundation.border
import android.graphics.Bitmap
import android.graphics.Paint
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlin.math.hypot

/*
 * One sheet a day that all four draw on. Each person has a colour. The sheet is a list of strokes,
 * with points on a 1000 x 1000 board, and each day gets a fresh one.
 */

/** Kept as an alias to the active theme accent so no yellow survives a theme switch. */
val Acid: Color get() = Orange

data class Stroke4(val by: String, val points: String, val at: Long)

fun inkOf(name: String): Color = when (name) {
    "ARYR" -> Color(0xFF14D9C4)   // teal
    "ARYK" -> Color(0xFFFF2D55)   // red
    "NIKK" -> Paper
    else -> Orange                // AYUR: follows the active accent
}

fun today(): String = LocalDate.now().toString()

/** A stroke as closely spaced dots, x and y in turn, close enough to read as one line. */
fun dotsOf(points: String, step: Float = 5f): FloatArray {
    val v = points.split(' ', ',').mapNotNull { it.toFloatOrNull() }
    if (v.size < 2) return FloatArray(0)
    val out = ArrayList<Float>()
    out.add(v[0])
    out.add(v[1])
    var x = v[0]
    var y = v[1]
    var i = 2
    while (i + 1 < v.size) {
        var d = hypot(v[i] - x, v[i + 1] - y)
        while (d >= step) {
            x += (v[i] - x) / d * step
            y += (v[i + 1] - y) / d * step
            out.add(x)
            out.add(y)
            d -= step
        }
        i += 2
    }
    return out.toFloatArray()
}

private const val DOT = 10f

/** The same sheet as a picture, for the widget. */
fun sketchBitmap(strokes: List<Stroke4>, px: Int = 600): Bitmap {
    val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    c.drawColor(Black.toArgb())
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val k = px / 1000f
    strokes.forEach { s ->
        paint.color = inkOf(s.by).toArgb()
        val d = dotsOf(s.points)
        var i = 0
        while (i + 1 < d.size) {
            c.drawCircle(d[i] * k, d[i + 1] * k, DOT * k, paint)
            i += 2
        }
    }
    return bmp
}

@Composable
fun SketchScreen(who: String?, verified: Boolean, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val day = remember { today() }
    var strokes by remember { mutableStateOf(emptyList<Stroke4>()) }
    DisposableEffect(verified) {
        val stop = if (verified) Cloud.listenSketch(day) {
            strokes = it
            Widgets.refresh(ctx)
        } else null
        onDispose { stop?.invoke() }
    }
    val live = remember { mutableStateListOf<Offset>() }
    val me = who ?: ""
    Box(Modifier.fillMaxSize().background(Black).pointerInput(Unit) { detectTapGestures { } }) {
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 18.dp)) {
            Spacer(Modifier.height(24.dp))
            Head("Today's", "sheet", Paper, 1)
            Spacer(Modifier.height(6.dp))
            BasicText(
                if (verified) "Draw. The other three see it. A new sheet tomorrow." else "Claim your name to draw with the others.",
                style = sans(400, 14.sp, Paper.copy(alpha = 0.7f)),
            )
            Spacer(Modifier.height(18.dp))
            Canvas(
                Modifier.fillMaxWidth().aspectRatio(1f).background(Black).border(1.dp, Paper.copy(alpha = 0.2f)).clipToBounds()
                    .pointerInput(verified, me) {
                        if (!verified) return@pointerInput
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            val k = 1000f / size.width
                            live.clear()
                            live.add(Offset(down.position.x * k, down.position.y * k))
                            while (true) {
                                val c = awaitPointerEvent().changes.firstOrNull() ?: break
                                if (!c.pressed) break
                                c.consume()
                                val p = Offset(c.position.x * k, c.position.y * k)
                                if ((p - live.last()).getDistance() > 8f) live.add(p)
                            }
                            val points = live.joinToString(" ") { "${it.x.toInt()},${it.y.toInt()}" }
                            Cloud.addStroke(day, Stroke4(me, points, System.currentTimeMillis()))
                            live.clear()
                        }
                    },
            ) {
                val k = size.width / 1000f
                fun paint(dots: FloatArray, ink: Color) {
                    var i = 0
                    while (i + 1 < dots.size) {
                        drawCircle(ink, DOT * k, Offset(dots[i] * k, dots[i + 1] * k))
                        i += 2
                    }
                }
                strokes.forEach { paint(dotsOf(it.points), inkOf(it.by)) }
                paint(dotsOf(live.joinToString(" ") { "${it.x},${it.y}" }), inkOf(me))
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    ORDER.forEach { n -> BasicText(n, style = sans(800, 11.sp, inkOf(n), tracking = 0.6.sp)) }
                }
                BasicText(
                    "UNDO MINE",
                    Modifier.pointerInput(me, strokes) {
                        detectTapGestures { strokes.lastOrNull { it.by == me }?.let { Cloud.removeStroke(day, it) } }
                    }.padding(vertical = 8.dp),
                    style = sans(700, 11.sp, Paper.copy(alpha = 0.7f), tracking = 0.8.sp),
                )
            }
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}
