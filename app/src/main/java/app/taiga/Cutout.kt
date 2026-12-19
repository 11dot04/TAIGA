package app.taiga

import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.Inflater
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The subject mask: 1 where the person is, 0 where the background is. The model gives a small, soft
 * mask; this turns it into one that follows the real edges of the photo at any size, and packs it
 * small enough to save next to the picture. Pure Kotlin, nothing from Android.
 */
object Cutout {

    /** A mask and its size. */
    class Mask(val w: Int, val h: Int, val v: FloatArray)

    /** Bilinear resize of a mask. */
    fun resize(m: Mask, w: Int, h: Int): FloatArray {
        if (m.w == w && m.h == h) return m.v
        val out = FloatArray(w * h)
        val sx = m.w.toFloat() / w
        val sy = m.h.toFloat() / h
        for (y in 0 until h) {
            val fy = ((y + 0.5f) * sy - 0.5f).coerceIn(0f, m.h - 1f)
            val y0 = fy.toInt(); val y1 = min(y0 + 1, m.h - 1); val ty = fy - y0
            for (x in 0 until w) {
                val fx = ((x + 0.5f) * sx - 0.5f).coerceIn(0f, m.w - 1f)
                val x0 = fx.toInt(); val x1 = min(x0 + 1, m.w - 1); val tx = fx - x0
                val top = m.v[y0 * m.w + x0] * (1 - tx) + m.v[y0 * m.w + x1] * tx
                val bot = m.v[y1 * m.w + x0] * (1 - tx) + m.v[y1 * m.w + x1] * tx
                out[y * w + x] = top * (1 - ty) + bot * ty
            }
        }
        return out
    }

    /**
     * Snap the mask to the picture's own edges (a guided filter: the mask is smoothed, but not across
     * strong edges in [guide], the photo's brightness). That cleans the soft halo a small model leaves
     * around hair and shoulders. Then a small curve makes the edge crisp but still anti-aliased.
     */
    fun refine(mask: FloatArray, guide: FloatArray, w: Int, h: Int): FloatArray {
        val r = max(3, w / 90)
        val eps = 0.012f
        val meanI = box(guide, w, h, r)
        val meanP = box(mask, w, h, r)
        val ip = FloatArray(w * h) { guide[it] * mask[it] }
        val ii = FloatArray(w * h) { guide[it] * guide[it] }
        val corrIP = box(ip, w, h, r)
        val corrII = box(ii, w, h, r)
        val a = FloatArray(w * h)
        val b = FloatArray(w * h)
        for (i in a.indices) {
            val varI = corrII[i] - meanI[i] * meanI[i]
            val covIP = corrIP[i] - meanI[i] * meanP[i]
            a[i] = covIP / (varI + eps)
            b[i] = meanP[i] - a[i] * meanI[i]
        }
        val ma = box(a, w, h, r)
        val mb = box(b, w, h, r)
        return FloatArray(w * h) {
            val q = (ma[it] * guide[it] + mb[it]).coerceIn(0f, 1f)
            val t = ((q - 0.40f) / 0.38f).coerceIn(0f, 1f)   // a touch tight, so no pale halo of background stays
            t * t * (3f - 2f * t)
        }
    }

    /** Mean over a (2r+1) square, edges clamped. */
    private fun box(s: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val t = FloatArray(s.size)
        val o = FloatArray(s.size)
        val n = (2 * r + 1).toFloat()
        for (y in 0 until h) {
            val row = y * w
            var acc = 0f
            for (x in -r..r) acc += s[row + x.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                t[row + x] = acc / n
                acc += s[row + (x + r + 1).coerceIn(0, w - 1)] - s[row + (x - r).coerceIn(0, w - 1)]
            }
        }
        for (x in 0 until w) {
            var acc = 0f
            for (y in -r..r) acc += t[y.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                o[y * w + x] = acc / n
                acc += t[(y + r + 1).coerceIn(0, h - 1) * w + x] - t[(y - r).coerceIn(0, h - 1) * w + x]
            }
        }
        return o
    }

    /**
     * How wide the person's head is, as a fraction of the picture's width, read off the mask alone: walk down
     * from the top of the figure, take the widest the figure gets before the neck pinches in, and stop there.
     * A tight crop with no neck in it falls back to the widest part of the top half. This is what lets two
     * portraits taken at different distances be drawn with heads of the same size.
     */
    fun headWidth(m: Mask): Float {
        val rows = FloatArray(m.h) { y -> var c = 0; for (x in 0 until m.w) if (m.v[y * m.w + x] > 0.5f) c++; c.toFloat() / m.w }
        val sm = FloatArray(m.h) { y -> (rows[max(0, y - 1)] + rows[y] + rows[min(m.h - 1, y + 1)]) / 3f }
        val top = sm.indexOfFirst { it > 0.03f }
        if (top < 0) return 0.4f
        var widest = 0f
        val limit = min(m.h - 1, top + (m.h - top) * 6 / 10)       // never look below 60% of the figure
        for (y in top..limit) {
            if (sm[y] > widest) widest = sm[y]
            // a neck: well past the first slice of head, and the figure is clearly narrower than its widest
            if (widest > 0.18f && y > top + m.h / 10 && sm[y] < widest * 0.84f) break
        }
        return widest.coerceIn(0.12f, 0.9f)
    }

    /** How far down the picture the top of the head is, as a fraction of its height (0 when the hair touches the top). */
    fun headTop(m: Mask): Float {
        for (y in 0 until m.h) {
            var c = 0
            for (x in 0 until m.w) if (m.v[y * m.w + x] > 0.5f) c++
            if (c.toFloat() / m.w > 0.03f) return y.toFloat() / m.h
        }
        return 0.05f
    }

    // ------------------------------------------------------------ saving

    /** Width, height, then one byte per pixel, deflated and base64: a few KB for a mask this size. */
    fun encode(m: Mask): String {
        val raw = ByteArray(4 + m.w * m.h)
        raw[0] = (m.w shr 8).toByte(); raw[1] = m.w.toByte()
        raw[2] = (m.h shr 8).toByte(); raw[3] = m.h.toByte()
        for (i in 0 until m.w * m.h) raw[4 + i] = (m.v[i].coerceIn(0f, 1f) * 255f).roundToInt().toByte()
        val d = Deflater(Deflater.BEST_COMPRESSION)
        d.setInput(raw); d.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (!d.finished()) out.write(buf, 0, d.deflate(buf))
        d.end()
        return Base64.getEncoder().withoutPadding().encodeToString(out.toByteArray())
    }

    /** The mask saved by [encode], or null if the text is not one. */
    fun decode(s: String?): Mask? {
        if (s.isNullOrEmpty()) return null
        return runCatching {
            val inf = Inflater()
            inf.setInput(Base64.getDecoder().decode(s))
            val out = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            while (!inf.finished()) {
                val n = inf.inflate(buf)
                if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break
                out.write(buf, 0, n)
            }
            inf.end()
            val raw = out.toByteArray()
            val w = ((raw[0].toInt() and 255) shl 8) or (raw[1].toInt() and 255)
            val h = ((raw[2].toInt() and 255) shl 8) or (raw[3].toInt() and 255)
            if (w <= 0 || h <= 0 || raw.size < 4 + w * h) return null
            Mask(w, h, FloatArray(w * h) { (raw[4 + it].toInt() and 255) / 255f })
        }.getOrNull()
    }
}
