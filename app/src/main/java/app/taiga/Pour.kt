package app.taiga

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Where a friend's finger is on their screen, as a fraction of it. */
class Touch(val x: Float, val y: Float, val on: Boolean, val at: Long)

/**
 * The Pour. All four portraits, made of their own halftone dots, on one board. Tilt the phone and
 * the dots pour downhill and mix across the faces; shake it and they snap back into place; hold a
 * finger down and they swarm to it. When a friend has this screen open, their finger shows up here
 * as a ring in their colour and pulls the same dots.
 */
@Composable
fun PourScreen(who: String?, verified: Boolean, art: Art, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var size by remember { mutableStateOf(IntSize.Zero) }
    var frame by remember { mutableLongStateOf(0L) }
    val cloud = remember { Cloud.available(ctx) && verified && who != null }

    // ---- the phone's tilt, smoothed, and shakes ---------------------------------------------------
    val tilt = remember { FloatArray(3).also { it[1] = 9.8f } }
    val shake = remember { LongArray(1) }
    DisposableEffect(Unit) {
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                for (i in 0..2) tilt[i] += (e.values[i] - tilt[i]) * 0.18f
                val m = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2])
                val now = System.currentTimeMillis()
                if (abs(m - 9.81f) > 13f && now - shake[0] > 1200) shake[0] = now
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (accel != null) sm.registerListener(listener, accel, SensorManager.SENSOR_DELAY_GAME)
        onDispose { sm.unregisterListener(listener) }
    }

    // ---- friends' fingers ---------------------------------------------------------------------------
    val others = remember { mutableStateMapOf<String, Touch>() }
    DisposableEffect(cloud) {
        val stop = if (cloud) Cloud.listenTouch { all -> others.clear(); all.forEach { (n, t) -> if (n != who) others[n] = t } } else null
        onDispose { stop?.invoke(); if (cloud) who?.let { Cloud.setTouch(it, 0f, 0f, false) } }
    }

    // ---- the dots ---------------------------------------------------------------------------------------
    val sim = remember(size) {
        if (size.width == 0) null else {
            val cellW = size.width / 2f
            val k = min(cellW / Art.PW, (size.height * 0.36f) / Art.PH)
            val top = size.height * 0.5f - Art.PH * k
            val xs = ArrayList<Float>(); val ys = ArrayList<Float>(); val rs = ArrayList<Float>(); val who4 = ArrayList<Int>()
            ORDER.forEachIndexed { p, name ->
                val dots = art.portraits[name] ?: return@forEachIndexed
                val n = dots.size / 3
                val stride = max(1, (n + 1699) / 1700)
                val ox = (p % 2) * cellW + (cellW - Art.PW * k) / 2f
                val oy = top + (p / 2) * Art.PH * k + size.height * 0.02f
                var i = 0
                while (i < n) {
                    xs.add(ox + dots[i * 3] * k); ys.add(oy + dots[i * 3 + 1] * k)
                    rs.add(dots[i * 3 + 2] * k * (1f + 0.25f * (stride - 1))); who4.add(p)
                    i += stride
                }
            }
            Sim(xs.toFloatArray(), ys.toFloatArray(), rs.toFloatArray(), who4.toIntArray())
        }
    }

    var finger by remember { mutableStateOf<Offset?>(null) }
    var snapUntil by remember { mutableLongStateOf(0L) }

    // my finger goes out to the others, a few times a second
    val eased = remember { HashMap<String, Offset>() }
    LaunchedEffect(cloud) {
        if (!cloud) return@LaunchedEffect
        var wasOn = false
        var sentX = -1f; var sentY = -1f; var sentAt = 0L
        while (true) {
            // about 3 writes a second at most: every write is billed and fans out to the other phones
            kotlinx.coroutines.delay(350)
            val f = finger
            val w = size.width.toFloat().coerceAtLeast(1f)
            val h = size.height.toFloat().coerceAtLeast(1f)
            if (f != null) {
                val x = f.x / w; val y = f.y / h
                val now = System.currentTimeMillis()
                val moved = kotlin.math.abs(x - sentX) > 0.02f || kotlin.math.abs(y - sentY) > 0.02f
                // a held finger still refreshes every 3 s so friends' rings (8 s lifetime) stay lit
                if (!wasOn || moved || now - sentAt > 3000) {
                    Cloud.setTouch(who!!, x, y, true); sentX = x; sentY = y; sentAt = now; wasOn = true
                }
            } else if (wasOn) { Cloud.setTouch(who!!, 0f, 0f, false); wasOn = false }
        }
    }

    LaunchedEffect(sim) {
        val s = sim ?: return@LaunchedEffect
        var last = 0L
        var lastShake = 0L
        while (true) {
            androidx.compose.runtime.withFrameNanos { nanos ->
                val dt = if (last == 0L) 0.016f else ((nanos - last) / 1_000_000_000f).coerceAtMost(0.033f)
                last = nanos
                val nowMs = System.currentTimeMillis()
                if (shake[0] != lastShake) {
                    lastShake = shake[0]
                    snapUntil = nowMs + 900
                    haptic.performHapticFeedback(Hx.land)
                }
                val snapping = nowMs < snapUntil
                val raw = abs(tilt[0]) / 9.8f * 2.2f + max(0f, 1f - tilt[1] / 9.8f) * 2.2f
                val lean = if (snapping) 0f else ((raw - 0.25f).coerceIn(0f, 0.75f) / 0.75f)
                val gx = -tilt[0] / 9.8f * 2200f * lean
                val gy = tilt[1] / 9.8f * 2200f * lean
                val spring = if (snapping) 70f else 34f * (1f - 0.94f * lean)
                val damp = if (snapping) 9f else 5f * (1f - lean) + 0.9f
                // attractors: mine, and the friends' fingers
                val pulls = ArrayList<Offset>(4)
                finger?.let { pulls.add(it) }
                val w = size.width.toFloat(); val h = size.height.toFloat()
                for ((_, t) in others) if (t.on && nowMs - t.at < 8000) pulls.add(Offset(t.x * w, t.y * h))
                val reach = size.width * 0.5f
                val pad = 4f
                for (i in s.x.indices) {
                    var ax = (s.hx[i] - s.x[i]) * spring - s.vx[i] * damp + gx
                    var ay = (s.hy[i] - s.y[i]) * spring - s.vy[i] * damp + gy
                    for (f in pulls) {
                        val dx = f.x - s.x[i]; val dy = f.y - s.y[i]
                        val d = sqrt(dx * dx + dy * dy) + 8f
                        if (d < reach) {
                            val q = 1f - d / reach
                            val pull = q * q * 9000f
                            ax += dx / d * pull; ay += dy / d * pull
                            // a little swirl so they orbit instead of piling into one point
                            ax += -dy / d * pull * 0.45f; ay += dx / d * pull * 0.45f
                        }
                    }
                    s.vx[i] += ax * dt; s.vy[i] += ay * dt
                    s.x[i] += s.vx[i] * dt; s.y[i] += s.vy[i] * dt
                    if (s.x[i] < pad) { s.x[i] = pad; s.vx[i] = -s.vx[i] * 0.3f }
                    if (s.x[i] > w - pad) { s.x[i] = w - pad; s.vx[i] = -s.vx[i] * 0.3f }
                    if (s.y[i] < pad) { s.y[i] = pad; s.vy[i] = -s.vy[i] * 0.3f }
                    if (s.y[i] > h - pad) { s.y[i] = h - pad; s.vy[i] = -s.vy[i] * 0.3f }
                }
                frame = nanos
            }
        }
    }

    Box(
        Modifier.fillMaxSize().background(Black).onSizeChanged { size = it }.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                finger = down.position
                haptic.performHapticFeedback(Hx.tick)
                do {
                    val ev = awaitPointerEvent()
                    val c = ev.changes.firstOrNull() ?: break
                    if (c.pressed) finger = c.position
                } while (ev.changes.any { it.pressed })
                finger = null
            }
        },
    ) {
        val inks = remember { ORDER.map { inkOf(it) } }
        Canvas(Modifier.fillMaxSize()) {
            @Suppress("UNUSED_VARIABLE") val redraw = frame
            val s = sim ?: return@Canvas
            for (i in s.x.indices) drawCircle(inks[s.owner[i]], s.r[i].coerceAtLeast(0.8f), Offset(s.x[i], s.y[i]))
            // rings for the fingers: mine in paper, friends in their own colour
            val nowMs = System.currentTimeMillis()
            for ((name, t) in others) {
                if (!t.on || nowMs - t.at > 8000) continue
                val to = Offset(t.x * size.width, t.y * size.height)
                // updates come about three times a second, so ease between them
                val c = eased[name]?.let { it + (to - it) * 0.2f } ?: to
                eased[name] = c
                drawCircle(inkOf(name), 46f, c, style = Stroke(3f))
                drawCircle(inkOf(name), 6f, c)
            }
            finger?.let { drawCircle(Paper.copy(alpha = 0.6f), 46f, it, style = Stroke(3f)) }
        }
        BasicText(
            "THE POUR",
            Modifier.align(Alignment.TopStart).statusBarsPadding().padding(horizontal = 18.dp, vertical = 18.dp),
            style = sans(800, 11.sp, Orange, tracking = 1.4.sp),
        )
        BasicText(
            if (others.values.any { it.on }) "${others.filter { it.value.on }.keys.joinToString(" ")} IS HERE" else "TILT. SHAKE. HOLD.",
            Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(horizontal = 18.dp, vertical = 18.dp),
            style = sans(700, 10.sp, Paper.copy(alpha = 0.6f), tracking = 1.2.sp),
        )
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}

private class Sim(val hx: FloatArray, val hy: FloatArray, val r: FloatArray, val owner: IntArray) {
    val x = hx.copyOf()
    val y = hy.copyOf()
    val vx = FloatArray(hx.size)
    val vy = FloatArray(hx.size)
}
