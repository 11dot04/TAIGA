package app.taiga

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

private const val TAU = 6.2831855f
private const val GRID = 25
private const val INSET = 0.76f
private const val STEP = 0.6f
private const val BUCKETS = 24

// ── quaternions, as [w, x, y, z] ────────────────────────────────────────────
private fun qm(a: FloatArray, b: FloatArray) = floatArrayOf(
    a[0] * b[0] - a[1] * b[1] - a[2] * b[2] - a[3] * b[3],
    a[0] * b[1] + a[1] * b[0] + a[2] * b[3] - a[3] * b[2],
    a[0] * b[2] - a[1] * b[3] + a[2] * b[0] + a[3] * b[1],
    a[0] * b[3] + a[1] * b[2] - a[2] * b[1] + a[3] * b[0],
)

private fun qa(x: Float, y: Float, z: Float, t: Float): FloatArray {
    val s = sin(t / 2f)
    return floatArrayOf(cos(t / 2f), x * s, y * s, z * s)
}

private fun qn(q: FloatArray): FloatArray {
    val l = hypot(hypot(q[0], q[1]), hypot(q[2], q[3]))
    return floatArrayOf(q[0] / l, q[1] / l, q[2] / l, q[3] / l)
}

private fun slerp(a: FloatArray, b0: FloatArray, t: Float): FloatArray {
    var b = b0
    var d = a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3]
    if (d < 0f) { b = floatArrayOf(-b[0], -b[1], -b[2], -b[3]); d = -d }
    if (d > 0.9995f) return qn(FloatArray(4) { a[it] + (b[it] - a[it]) * t })
    val o = acos(d)
    val s = sin(o)
    return FloatArray(4) { (a[it] * sin((1f - t) * o) + b[it] * sin(t * o)) / s }
}

private val PIPS = mapOf(
    1 to listOf(0 to 0),
    2 to listOf(-1 to -1, 1 to 1),
    3 to listOf(-1 to -1, 0 to 0, 1 to 1),
    4 to listOf(-1 to -1, 1 to -1, -1 to 1, 1 to 1),
    5 to listOf(-1 to -1, 1 to -1, 0 to 0, -1 to 1, 1 to 1),
    6 to listOf(-1 to -1, -1 to 0, -1 to 1, 1 to -1, 1 to 0, 1 to 1),
)

/** A face: its value, its normal, two edge directions, and the turn that brings it to the front. */
private class Face(val v: Int, val n: FloatArray, val a: FloatArray, val b: FloatArray, val q: FloatArray)

private val FACES = listOf(
    Face(1, floatArrayOf(0f, 0f, 1f), floatArrayOf(1f, 0f, 0f), floatArrayOf(0f, 1f, 0f), floatArrayOf(1f, 0f, 0f, 0f)),
    Face(6, floatArrayOf(0f, 0f, -1f), floatArrayOf(-1f, 0f, 0f), floatArrayOf(0f, 1f, 0f), qa(0f, 1f, 0f, PI.toFloat())),
    Face(2, floatArrayOf(1f, 0f, 0f), floatArrayOf(0f, 0f, -1f), floatArrayOf(0f, 1f, 0f), qa(0f, 1f, 0f, -PI.toFloat() / 2f)),
    Face(5, floatArrayOf(-1f, 0f, 0f), floatArrayOf(0f, 0f, 1f), floatArrayOf(0f, 1f, 0f), qa(0f, 1f, 0f, PI.toFloat() / 2f)),
    Face(3, floatArrayOf(0f, 1f, 0f), floatArrayOf(1f, 0f, 0f), floatArrayOf(0f, 0f, -1f), qa(1f, 0f, 0f, PI.toFloat() / 2f)),
    Face(4, floatArrayOf(0f, -1f, 0f), floatArrayOf(1f, 0f, 0f), floatArrayOf(0f, 0f, 1f), qa(1f, 0f, 0f, -PI.toFloat() / 2f)),
)

private class Roll(val from: FloatArray, val to: FloatArray, val value: Int, val ax: Float, val ay: Float, var t0: Float = -1f)

/**
 * A die made of dots (the web app's, ported). Each dot springs toward its place on a rounded cube,
 * so a roll scatters them and they gather again on the face that came up. Pips are the orange dots.
 */
private class DieSim {
    val n = 6 * GRID * GRID
    val px = FloatArray(n); val py = FloatArray(n); val pz = FloatArray(n)
    val nx = FloatArray(n); val ny = FloatArray(n); val nz = FloatArray(n)
    val pip = BooleanArray(n)
    val x = FloatArray(n); val y = FloatArray(n)
    val vx = FloatArray(n); val vy = FloatArray(n); val r = FloatArray(n); val k = FloatArray(n)
    val tilt = qm(qa(1f, 0f, 0f, 0.36f), qa(0f, 1f, 0f, -0.46f))
    var q = qm(tilt, floatArrayOf(1f, 0f, 0f, 0f))
    var spinX = 0.0025f
    var spinY = 0.006f
    var roll: Roll? = null
    var dragging = false
    var w = 0f
    var h = 0f
    var first = true
    private val rnd = Random(11)
    private val bodyPts = Array(BUCKETS) { FloatArray(n * 2) }
    private val pipPts = Array(BUCKETS) { FloatArray(n * 2) }
    private val bodyN = IntArray(BUCKETS)
    private val pipN = IntArray(BUCKETS)
    private val bodyPaint = Array(BUCKETS) { paint((it + 0.5f) * STEP * 2f, Paper.toArgb()) }
    private val pipPaint = Array(BUCKETS) { paint((it + 0.5f) * STEP * 2f, Orange.toArgb()) }

    private fun paint(width: Float, argb: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = width; color = argb
    }

    init {
        var i = 0
        for (f in FACES) {
            for (a in 0 until GRID) for (b in 0 until GRID) {
                val u = (a + (b % 2) * 0.5f) / (GRID - 0.5f) * 2f - 1f
                val v = b / (GRID - 1f) * 2f - 1f
                val c = FloatArray(3) { f.n[it] + f.a[it] * u + f.b[it] * v }
                val qc = FloatArray(3) { max(-INSET, min(INSET, c[it])) }
                val d = FloatArray(3) { c[it] - qc[it] }
                val l = hypot(hypot(d[0], d[1]), d[2]).let { if (it == 0f) 1f else it }
                px[i] = qc[0] + d[0] / l * (1f - INSET); py[i] = qc[1] + d[1] / l * (1f - INSET); pz[i] = qc[2] + d[2] / l * (1f - INSET)
                nx[i] = d[0] / l; ny[i] = d[1] / l; nz[i] = d[2] / l
                pip[i] = PIPS.getValue(f.v).any { (s, t) -> hypot(u - s * 0.5f, v - t * 0.5f) < 0.215f }
                k[i] = 0.12f + rnd.nextFloat() * 0.16f
                i++
            }
        }
    }

    fun size(width: Float, height: Float) { w = width; h = height }

    fun startRoll() {
        if (roll != null || w == 0f) return
        val f = FACES[rnd.nextInt(6)]
        val a = rnd.nextFloat() * TAU
        roll = Roll(q, qn(qm(tilt, f.q)), f.v, cos(a), sin(a))
        for (i in 0 until n) {
            val d = rnd.nextFloat() * TAU
            val m = w * 0.02f * (0.3f + rnd.nextFloat() * 1.6f)
            vx[i] += cos(d) * m; vy[i] += sin(d) * m
        }
    }

    fun drag(dxDp: Float) {
        if (roll != null) return
        spinY = dxDp * 0.011f; spinX = 0f
        q = qn(qm(qm(qa(0f, 1f, 0f, spinY), qa(1f, 0f, 0f, spinX)), q))
    }

    fun release() {
        spinX = (spinX * 0.4f).coerceIn(-0.05f, 0.05f)
        spinY = (spinY * 0.4f).coerceIn(-0.05f, 0.05f)
    }

    /** Advances the simulation. Returns the face value if a roll just landed, otherwise 0. */
    fun step(dtMs: Float, nowMs: Float): Int {
        if (w == 0f) return 0
        val k60 = dtMs / 16.667f
        var landed = 0
        val rl = roll
        if (rl != null) {
            if (rl.t0 < 0f) rl.t0 = nowMs
            val u = min(1f, (nowMs - rl.t0) / 1500f)
            val e = 1f - (1f - u).pow(3)
            q = qn(qm(qa(rl.ax, rl.ay, 0f, (1f - e) * TAU * 2f), slerp(rl.from, rl.to, e)))
            if (u >= 1f) { landed = rl.value; roll = null; spinX = 0f; spinY = 0f }
        } else if (!dragging && (spinX != 0f || spinY != 0f)) {
            q = qn(qm(qm(qa(0f, 1f, 0f, spinY * k60), qa(1f, 0f, 0f, spinX * k60)), q))
        }
        val qw = q[0]; val qx = q[1]; val qy = q[2]; val qz = q[3]
        val r0 = 1 - 2 * (qy * qy + qz * qz); val r1 = 2 * (qx * qy - qw * qz); val r2 = 2 * (qx * qz + qw * qy)
        val r3 = 2 * (qx * qy + qw * qz); val r4 = 1 - 2 * (qx * qx + qz * qz); val r5 = 2 * (qy * qz - qw * qx)
        val r6 = 2 * (qx * qz - qw * qy); val r7 = 2 * (qy * qz + qw * qx); val r8 = 1 - 2 * (qx * qx + qy * qy)
        val s = min(w, h) * 0.29f
        val cx = w / 2f; val cy = h / 2f
        java.util.Arrays.fill(bodyN, 0); java.util.Arrays.fill(pipN, 0)
        val damp = 0.62f.pow(k60)
        for (i in 0 until n) {
            val a = nx[i]; val b = ny[i]; val c = nz[i]
            val nzr = r6 * a + r7 * b + r8 * c
            val ppx = r0 * px[i] + r1 * py[i] + r2 * pz[i]
            val ppy = r3 * px[i] + r4 * py[i] + r5 * pz[i]
            val ppz = r6 * px[i] + r7 * py[i] + r8 * pz[i]
            val f = 4.2f / (4.2f - ppz)
            val hx = cx + ppx * s * f
            val hy = cy - ppy * s * f
            var rad = 0f
            if (nzr > 0.04f) {
                val nxr = r0 * a + r1 * b + r2 * c
                val nyr = r3 * a + r4 * b + r5 * c
                val l = max(0f, -0.45f * nxr + 0.62f * nyr + 0.64f * nzr)
                rad = s * (if (pip[i]) 0.029f else 0.004f + 0.024f * l * l) * f * min(1f, nzr * 3f)
            }
            if (first) { x[i] = rnd.nextFloat() * w; y[i] = rnd.nextFloat() * h }
            vx[i] = (vx[i] + (hx - x[i]) * k[i] * k60) * damp
            vy[i] = (vy[i] + (hy - y[i]) * k[i] * k60) * damp
            x[i] += vx[i]; y[i] += vy[i]
            r[i] += (rad - r[i]) * min(1f, 0.3f * k60)
            if (r[i] < 0.35f) continue
            val bk = (r[i] / STEP).toInt().coerceIn(0, BUCKETS - 1)
            if (pip[i]) { val m = pipN[bk]++; pipPts[bk][m * 2] = x[i]; pipPts[bk][m * 2 + 1] = y[i] }
            else { val m = bodyN[bk]++; bodyPts[bk][m * 2] = x[i]; bodyPts[bk][m * 2 + 1] = y[i] }
        }
        first = false
        return landed
    }

    fun draw(c: android.graphics.Canvas) {
        for (b in 0 until BUCKETS) if (bodyN[b] > 0) c.drawPoints(bodyPts[b], 0, bodyN[b] * 2, bodyPaint[b])
        for (b in 0 until BUCKETS) if (pipN[b] > 0) c.drawPoints(pipPts[b], 0, pipN[b] * 2, pipPaint[b])
    }
}

@Composable
private fun DotDie(modifier: Modifier, onRoll: () -> Unit, onLand: (Int) -> Unit) {
    val sim = remember { DieSim() }
    var tick by remember { mutableIntStateOf(0) }
    var visible by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current.density
    val winH = LocalWindowInfo.current.containerSize.height
    val rolled by rememberUpdatedState(onRoll)
    val landed by rememberUpdatedState(onLand)

    LaunchedEffect(visible) {
        if (!visible) return@LaunchedEffect
        var last = 0L
        while (true) {
            androidx.compose.runtime.withFrameNanos { t ->
                val dt = if (last == 0L) 16.7f else ((t - last) / 1_000_000f).coerceAtMost(48f)
                last = t
                val v = sim.step(dt, t / 1_000_000f)
                tick++
                if (v != 0) { haptic.performHapticFeedback(Hx.land); landed(v) }
            }
        }
    }

    Canvas(
        modifier
            .onGloballyPositioned { c ->
                val b = c.boundsInWindow()
                visible = c.isAttached && b.bottom > 0f && b.top < winH
            }
            .pointerInput(Unit) {
                detectTapGestures {
                    if (sim.roll == null) { haptic.performHapticFeedback(Hx.tick); rolled(); sim.startRoll() }
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { sim.dragging = true },
                    onDragEnd = { sim.dragging = false; sim.release() },
                    onDragCancel = { sim.dragging = false },
                ) { change, dx -> change.consume(); sim.drag(dx / density) }
            },
    ) {
        @Suppress("UNUSED_VARIABLE") val t = tick
        sim.size(size.width, size.height)
        drawIntoCanvas { sim.draw(it.nativeCanvas) }
    }
}

private val PICK = listOf(
    "Ludo", "Cutthroat Pool", "Bingo", "Rock Paper Scissors", "Real Cricket", "F1",
)

/** "Can't decide?": a die that picks the game, and a button that carries the pick over to Plans. */
@Composable
fun DiceSection(onPitch: (String) -> Unit) {
    var line by remember { mutableStateOf("Drag to turn it. Tap to roll for a game.") }
    var got by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().background(Black).padding(horizontal = 18.dp).padding(top = 40.dp, bottom = 36.dp)) {
        Head("Can’t", "decide?", Paper)
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            DotDie(
                Modifier.fillMaxWidth(0.86f).aspectRatio(1f),
                onRoll = { line = "Rolling."; got = null },
                onLand = { v -> got = PICK[v - 1]; line = "$v. ${PICK[v - 1]} it is." },
            )
        }
        BasicText(line, Modifier.padding(top = 4.dp), style = sans(300, 24.sp, Paper, tracking = (-0.6).sp, line = 26.sp))
        got?.let { g ->
            Spacer(Modifier.height(18.dp))
            Box(
                Modifier.fillMaxWidth().border(1.5.dp, Paper)
                    .pointerInput(g) { detectTapGestures { onPitch(g) } }
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) { BasicText("PITCH ${g.uppercase()}", style = sans(700, 12.sp, Paper, tracking = 1.sp)) }
        }
    }
}
