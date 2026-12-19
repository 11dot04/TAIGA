package app.taiga

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Everyone's signature, by name. Empty when nobody has signed. */
val LocalSignatures = compositionLocalOf<Map<String, Sign>> { emptyMap() }

/**
 * A signature that writes itself: the strokes appear in the order and at the speed they were drawn (kept
 * brisk), with the pen wider where the hand slowed down. Give it a width; the height follows from the
 * signature's own shape. [replay] writes it again, [delayMs] waits before the first stroke.
 */
@Composable
fun SignatureInk(sign: Sign, color: Color, modifier: Modifier = Modifier, replay: Int = 0, delayMs: Int = 0) {
    val clock = remember(sign) { Animatable(0f) }
    LaunchedEffect(sign, replay) {
        clock.snapTo(0f)
        delay(delayMs.toLong())
        clock.animateTo(sign.duration.toFloat(), tween(sign.duration.coerceAtLeast(1), easing = LinearEasing))
    }
    Canvas(modifier.aspectRatio(sign.aspect)) {
        val w = size.width
        val h = size.height
        val base = w * 0.021f
        val now = clock.value.toInt()
        for ((si, st) in sign.smooth.withIndex()) {
            val pen = sign.pen[si]
            for (i in 1 until st.x.size) {
                if (st.t[i - 1] >= now) break
                var x1 = st.x[i]
                var y1 = st.y[i]
                if (st.t[i] > now) {                                   // the segment the pen is on right now
                    val f = (now - st.t[i - 1]).toFloat() / (st.t[i] - st.t[i - 1]).coerceAtLeast(1)
                    x1 = st.x[i - 1] + (st.x[i] - st.x[i - 1]) * f
                    y1 = st.y[i - 1] + (st.y[i] - st.y[i - 1]) * f
                }
                drawLine(
                    color, Offset(st.x[i - 1] * w, st.y[i - 1] * h), Offset(x1 * w, y1 * h),
                    strokeWidth = base * (pen[i - 1] + pen[i]) / 2f, cap = StrokeCap.Round,
                )
            }
        }
    }
}

/** The surface you sign on: records every touch with its time, and shows the ink as you go. */
@Composable
private fun SignaturePad(strokes: MutableList<List<RawPoint>>, modifier: Modifier) {
    var live by remember { mutableStateOf<List<RawPoint>>(emptyList()) }
    var tick by remember { mutableIntStateOf(0) }
    Canvas(
        modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
                val pts = ArrayList<RawPoint>()
                pts += RawPoint(down.position.x, down.position.y, down.uptimeMillis)
                live = pts
                do {
                    val ev = awaitPointerEvent()
                    val c = ev.changes.firstOrNull() ?: break
                    if (c.pressed) {
                        pts += RawPoint(c.position.x, c.position.y, c.uptimeMillis)
                        c.consume()
                        tick++
                    }
                } while (ev.changes.any { it.pressed })
                strokes += pts.toList()
                live = emptyList()
                tick++
            }
        },
    ) {
        tick.let { }                                                    // redraw as points arrive
        val ink = Color(0xFF0E0E0E)
        val line = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val all = strokes + listOf(live)
        for (s in all) {
            if (s.isEmpty()) continue
            if (s.size == 1) { drawCircle(ink, 1.6.dp.toPx(), Offset(s[0].x, s[0].y)); continue }
            val path = Path()
            path.moveTo(s[0].x, s[0].y)
            for (i in 1 until s.size) {                                  // through the midpoints, so it is round and not a polygon
                val mx = (s[i - 1].x + s[i].x) / 2f
                val my = (s[i - 1].y + s[i].y) / 2f
                path.quadraticTo(s[i - 1].x, s[i - 1].y, mx, my)
            }
            path.lineTo(s.last().x, s.last().y)
            drawPath(path, ink, style = line)
        }
        // the line you sign on
        drawLine(Color(0x22000000), Offset(size.width * 0.06f, size.height * 0.78f), Offset(size.width * 0.94f, size.height * 0.78f), strokeWidth = 1.5.dp.toPx())
    }
}

/**
 * Draw your signature. It is cleaned up when saved (the shake smoothed out, the timing kept), then writes
 * itself on your profile and on your Man of the Day poster.
 */
@Composable
fun SignatureSheet(name: String, mine: Sign?, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val ctx = LocalContext.current
    val strokes = remember { mutableStateListOf<List<RawPoint>>() }
    var note by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var replay by remember { mutableIntStateOf(0) }

    Box(Modifier.fillMaxSize().background(Black).pointerInput(Unit) { detectTapGestures { } }) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 18.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                BasicText("YOUR SIGNATURE", style = sans(800, 13.sp, Orange, tracking = 1.sp))
                Pill("DONE", Paper, Black) { onClose() }
            }
            Spacer(Modifier.height(14.dp))
            BasicText(
                "Sign with your finger. It writes itself again the way you wrote it.",
                style = sans(500, 15.sp, Paper.copy(alpha = 0.8f), line = 21.sp),
            )
            Spacer(Modifier.height(18.dp))
            Box(Modifier.fillMaxWidth().aspectRatio(1.7f).clip(RoundedCornerShape(6.dp)).background(Paper)) {
                SignaturePad(strokes, Modifier.fillMaxSize())
                if (strokes.isEmpty()) {
                    BasicText("Sign here", Modifier.align(Alignment.Center), style = sans(600, 16.sp, Black.copy(alpha = 0.25f)))
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Pill("CLEAR", Paper, Black) { strokes.clear(); note = null }
                Pill("UNDO", Paper, Black) { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex); note = null }
                Spacer(Modifier.weight(1f))
                Pill(if (saving) "SAVING…" else "SAVE", Orange, Black) {
                    if (saving) return@Pill
                    val sign = Signatures.fromRaw(strokes.toList())
                    when {
                        sign == null -> note = "That one could not be kept. Sign a little larger, and keep it simple."
                        !Cloud.available(ctx) -> note = "Signatures need the online version of the app."
                        else -> {
                            saving = true
                            note = null
                            Cloud.setSignature(name, Signatures.encode(sign)) { err ->
                                saving = false
                                if (err != null) note = "The signature would not save: $err" else onClose()
                            }
                        }
                    }
                }
            }
            if (mine != null) {
                Spacer(Modifier.height(26.dp))
                BasicText("YOURS NOW", style = sans(800, 11.sp, Paper.copy(alpha = 0.5f), tracking = 1.sp))
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(6.dp)).background(Paper)
                        .pointerInput(Unit) { detectTapGestures { replay++ } },
                    contentAlignment = Alignment.Center,
                ) {
                    SignatureInk(mine, Black, Modifier.padding(14.dp).heightIn(max = 82.dp), replay = replay, delayMs = 150)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill("PLAY AGAIN", Paper, Black) { replay++ }
                    Pill("REMOVE", Paper, Black) {
                        if (Cloud.available(ctx)) Cloud.clearSignature(name) { err -> if (err != null) note = "It would not remove: $err" }
                    }
                }
            }
            note?.let {
                Spacer(Modifier.height(10.dp))
                BasicText(it, style = sans(600, 13.sp, Orange))
            }
        }
    }
}
