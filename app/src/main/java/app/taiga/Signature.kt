package app.taiga

import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.Inflater
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A hand-drawn signature, kept as the strokes it was made of and when each point was drawn, so it can be
 * played back the way it was written. Coordinates run 0..1 across the signature's own bounding box (x by
 * its width, y by its height); [aspect] is that box's width over its height, so it can be drawn at any size.
 * Times are milliseconds from the start. Pure Kotlin, nothing from Android.
 */
class Sign(val aspect: Float, val strokes: List<Stroke>) {
    class Stroke(val x: FloatArray, val y: FloatArray, val t: IntArray)

    /** How long the whole signature takes to write, in ms. */
    val duration: Int get() = strokes.lastOrNull()?.t?.lastOrNull() ?: 0

    /** The same strokes with extra points between the saved ones, along a smooth curve, for drawing. */
    val smooth: List<Stroke> by lazy { strokes.map { Signatures.densify(it, aspect) } }

    /** Pen width at every point of [smooth], 0..1 where 1 is the widest (slow strokes are wider). */
    val pen: List<FloatArray> by lazy { smooth.map { Signatures.penWidths(it, aspect) } }
}

/** One touch point as it was drawn: where, in pixels, and when, in ms. */
class RawPoint(val x: Float, val y: Float, val t: Long)

object Signatures {

    private const val MAX_MS = 2400        // however long it took, it plays back in at most this
    private const val MIN_MS = 700
    private const val MAX_GAP = 160        // a pause between strokes is not played in full
    private const val MAX_POINTS = 900

    /**
     * Turn what a finger drew into a signature worth keeping: smooth the shake out of it, fit it to its own
     * bounding box, drop points that do not change the shape, and re-time it so it plays back briskly.
     * Null when there is nothing there, or it is too small to be a signature.
     */
    fun fromRaw(raw: List<List<RawPoint>>): Sign? {
        // a single touch (the dot of an i) becomes a tiny stroke, so it has something to draw
        val strokes = raw.filter { it.isNotEmpty() }.map {
            if (it.size == 1) listOf(it[0], RawPoint(it[0].x + 0.6f, it[0].y, it[0].t + 50)) else it
        }
        if (strokes.isEmpty()) return null
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        for (s in strokes) for (p in s) { minX = min(minX, p.x); maxX = max(maxX, p.x); minY = min(minY, p.y); maxY = max(maxY, p.y) }
        val bw = maxX - minX
        val bh = maxY - minY
        if (max(bw, bh) < 24f) return null                      // a tap, or a speck
        val bwN = max(bw, 1f); val bhN = max(bh, 1f)
        val eps = max(bw, bh) * 0.0022f
        val t0 = strokes.first().first().t

        val outX = ArrayList<FloatArray>(); val outY = ArrayList<FloatArray>(); val outT = ArrayList<IntArray>()
        var clock = 0L
        var lastEnd = 0L
        var first = true
        for (s in strokes) {
            val pts = smoothShake(s)
            val keep = simplify(pts, eps)
            val gap = if (first) 0L else min(MAX_GAP.toLong(), max(0L, s.first().t - lastEnd))
            clock += gap
            first = false
            val base = keep.first().t
            val xs = FloatArray(keep.size) { ((keep[it].x - minX) / bwN).coerceIn(0f, 1f) }
            val ys = FloatArray(keep.size) { ((keep[it].y - minY) / bhN).coerceIn(0f, 1f) }
            val ts = IntArray(keep.size) { (clock + (keep[it].t - base)).toInt() }
            clock += keep.last().t - base
            lastEnd = s.last().t
            outX += xs; outY += ys; outT += ts
        }
        // brisk, but never a blur: stretch or squeeze the whole thing to a sensible length
        val total = max(1L, clock)
        val k = when {
            total > MAX_MS -> MAX_MS.toFloat() / total
            total < MIN_MS -> MIN_MS.toFloat() / total
            else -> 1f
        }
        val list = outT.indices.map { i -> Sign.Stroke(outX[i], outY[i], IntArray(outT[i].size) { (outT[i][it] * k).roundToInt() }) }
        val n = list.sumOf { it.x.size }
        if (n > MAX_POINTS) return null
        if (list.size > 60) return null
        // the point times must not go backwards, and a point needs a step of at least 10 ms to be worth a byte
        return Sign((bwN / bhN).coerceIn(0.15f, 7.9f), list)
    }

    /** Average each point with its neighbours (1-2-1) so the tremor of a finger is gone but the loops stay. */
    private fun smoothShake(s: List<RawPoint>): List<RawPoint> {
        if (s.size < 3) return s
        return List(s.size) { i ->
            if (i == 0 || i == s.size - 1) s[i]
            else RawPoint(0.25f * s[i - 1].x + 0.5f * s[i].x + 0.25f * s[i + 1].x, 0.25f * s[i - 1].y + 0.5f * s[i].y + 0.25f * s[i + 1].y, s[i].t)
        }
    }

    /** Ramer-Douglas-Peucker: keep only the points that change the shape by more than [eps]. */
    private fun simplify(p: List<RawPoint>, eps: Float): List<RawPoint> {
        if (p.size < 3) return p
        val keep = BooleanArray(p.size)
        keep[0] = true; keep[p.size - 1] = true
        val stack = ArrayDeque<IntArray>()
        stack.addLast(intArrayOf(0, p.size - 1))
        while (stack.isNotEmpty()) {
            val (a, b) = stack.removeLast()
            var far = -1f; var idx = -1
            for (i in a + 1 until b) {
                val d = distToSegment(p[i], p[a], p[b])
                if (d > far) { far = d; idx = i }
            }
            if (far > eps && idx >= 0) { keep[idx] = true; stack.addLast(intArrayOf(a, idx)); stack.addLast(intArrayOf(idx, b)) }
        }
        return p.filterIndexed { i, _ -> keep[i] }
    }

    private fun distToSegment(p: RawPoint, a: RawPoint, b: RawPoint): Float {
        val dx = b.x - a.x; val dy = b.y - a.y
        val len2 = dx * dx + dy * dy
        if (len2 == 0f) return hypot(p.x - a.x, p.y - a.y)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / len2).coerceIn(0f, 1f)
        return hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
    }

    // ------------------------------------------------------------ smooth curve and pen

    /** A Catmull-Rom curve through the saved points, sampled finely enough that a drawn polyline looks round. */
    fun densify(s: Sign.Stroke, aspect: Float): Sign.Stroke {
        val n = s.x.size
        if (n < 3) return s
        val xs = ArrayList<Float>(); val ys = ArrayList<Float>(); val ts = ArrayList<Int>()
        for (i in 0 until n - 1) {
            val p0 = max(i - 1, 0); val p1 = i; val p2 = i + 1; val p3 = min(i + 2, n - 1)
            val seg = hypot((s.x[p2] - s.x[p1]) * aspect, s.y[p2] - s.y[p1])
            val steps = (seg / 0.012f).toInt().coerceIn(1, 14)
            for (k in 0 until steps) {
                val u = k.toFloat() / steps
                xs += cr(s.x[p0], s.x[p1], s.x[p2], s.x[p3], u)
                ys += cr(s.y[p0], s.y[p1], s.y[p2], s.y[p3], u)
                ts += (s.t[p1] + (s.t[p2] - s.t[p1]) * u).roundToInt()
            }
        }
        xs += s.x[n - 1]; ys += s.y[n - 1]; ts += s.t[n - 1]
        return Sign.Stroke(FloatArray(xs.size) { xs[it].coerceIn(0f, 1f) }, FloatArray(ys.size) { ys[it].coerceIn(0f, 1f) }, ts.toIntArray())
    }

    private fun cr(a: Float, b: Float, c: Float, d: Float, u: Float): Float {
        val u2 = u * u; val u3 = u2 * u
        return 0.5f * ((2 * b) + (-a + c) * u + (2 * a - 5 * b + 4 * c - d) * u2 + (-a + 3 * b - 3 * c + d) * u3)
    }

    /**
     * How wide the pen is at each point, 0.35..1: wide where the hand slowed down, thin where it flicked,
     * and tapered at the start and the end, which is what makes a stroke look written and not drawn.
     */
    fun penWidths(s: Sign.Stroke, aspect: Float): FloatArray {
        val n = s.x.size
        val w = FloatArray(n) { 1f }
        if (n < 2) return w
        val v = FloatArray(n)
        for (i in 1 until n) {
            val dt = max(1, s.t[i] - s.t[i - 1]) / 1000f
            v[i] = hypot((s.x[i] - s.x[i - 1]) * aspect, s.y[i] - s.y[i - 1]) / dt     // box heights per second
        }
        v[0] = v[1]
        repeat(3) { for (i in 1 until n - 1) v[i] = 0.25f * v[i - 1] + 0.5f * v[i] + 0.25f * v[i + 1] }
        for (i in 0 until n) w[i] = (0.38f + 0.62f * exp(-v[i] / 2.2f)).coerceIn(0.35f, 1f)
        val taper = min(8, n / 3)
        for (i in 0 until taper) {
            val f = 0.45f + 0.55f * i / taper
            w[i] *= f; w[n - 1 - i] *= f
        }
        return w
    }

    // ------------------------------------------------------------ saving

    /** A few KB: bytes, deflated, base64. One byte each for x, y and the time step (10 ms units). */
    fun encode(s: Sign): String {
        val out = ByteArrayOutputStream()
        out.write(1)
        out.write((s.aspect * 32f).roundToInt().coerceIn(1, 255))
        out.write(s.strokes.size)
        var prevEnd = 0
        for (st in s.strokes) {
            val n = st.x.size
            out.write(n shr 8); out.write(n and 255)
            out.write(((st.t[0] - prevEnd) / 10).coerceIn(0, 255))
            for (i in 0 until n) {
                out.write((st.x[i] * 255f).roundToInt().coerceIn(0, 255))
                out.write((st.y[i] * 255f).roundToInt().coerceIn(0, 255))
                out.write(if (i == 0) 0 else ((st.t[i] - st.t[i - 1]) / 10f).roundToInt().coerceIn(0, 255))
            }
            prevEnd = st.t[n - 1]
        }
        val d = Deflater(Deflater.BEST_COMPRESSION)
        d.setInput(out.toByteArray()); d.finish()
        val z = ByteArrayOutputStream()
        val buf = ByteArray(2048)
        while (!d.finished()) z.write(buf, 0, d.deflate(buf))
        d.end()
        return Base64.getEncoder().withoutPadding().encodeToString(z.toByteArray())
    }

    /** The signature saved by [encode], or null if the text is not one. */
    fun decode(text: String?): Sign? {
        if (text.isNullOrEmpty()) return null
        return runCatching {
            val inf = Inflater()
            inf.setInput(Base64.getDecoder().decode(text))
            val o = ByteArrayOutputStream()
            val buf = ByteArray(2048)
            while (!inf.finished()) {
                val n = inf.inflate(buf)
                if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break
                o.write(buf, 0, n)
            }
            inf.end()
            val b = o.toByteArray()
            fun u(i: Int) = b[i].toInt() and 255
            if (u(0) != 1) return null
            val aspect = u(1) / 32f
            val count = u(2)
            var p = 3
            var clock = 0
            val strokes = ArrayList<Sign.Stroke>()
            repeat(count) {
                val n = (u(p) shl 8) or u(p + 1)
                val gap = u(p + 2) * 10
                p += 3
                clock += gap
                val xs = FloatArray(n); val ys = FloatArray(n); val ts = IntArray(n)
                for (i in 0 until n) {
                    xs[i] = u(p) / 255f; ys[i] = u(p + 1) / 255f
                    if (i > 0) clock += u(p + 2) * 10
                    ts[i] = clock
                    p += 3
                }
                strokes += Sign.Stroke(xs, ys, ts)
            }
            if (strokes.isEmpty()) null else Sign(aspect, strokes)
        }.getOrNull()
    }
}
