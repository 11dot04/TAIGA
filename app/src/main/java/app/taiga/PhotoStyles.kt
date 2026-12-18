package app.taiga

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Looks a photo can be given. Each one works on the whole frame (no cut-outs), so it holds up on any
 * crop. [id] is what gets saved, so never rename one; add new ones at the end.
 */
enum class PhotoStyle(val id: String, val label: String) {
    HALFTONE("halftone", "Halftone"),
    STIPPLE("stipple", "Stipple"),
    RISO("riso", "Riso"),
    DITHER("dither", "Dither"),
    LINOCUT("linocut", "Linocut"),
    ENGRAVING("engraving", "Engraving"),
    POSTER("poster", "Poster"),
    LAB("lab", "Lab");

    companion object {
        fun of(id: String?): PhotoStyle = entries.firstOrNull { it.id == id } ?: HALFTONE
    }
}

/** The three colours every style is drawn in. ARGB ints. */
class Inks(
    val ink: Int = 0xFF0E0E0E.toInt(),
    val paper: Int = 0xFFF3F3EF.toInt(),
    val accent: Int = 0xFFFF3D00.toInt(),
)

/**
 * Photo to artwork, on the CPU, so it behaves the same on every Android version (AGSL would need 13).
 * Pure Kotlin on ARGB int arrays: nothing here touches Android, so it can be run and tested anywhere.
 *
 * Every style takes [amount] 0..1, its one main knob (finer or bolder). That is the number to expose
 * if the look is ever driven from config.
 */
object PhotoStyles {

    /** Where the Hero dots live. Matches Art.PW / Art.PH. */
    const val W = 400
    const val H = 500

    // ---------------------------------------------------------------- entry points

    /** The finished picture, ARGB, same size as the input. */
    fun render(
        style: PhotoStyle, px: IntArray, w: Int, h: Int,
        amount: Float = 0.5f, inks: Inks = Inks(), mask: FloatArray? = null,
    ): IntArray {
        val l = prep(px, w, h)
        val a = amount.coerceIn(0f, 1f)
        return when (style) {
            PhotoStyle.HALFTONE -> rasterDots(halftoneDots(l, w, h, a), w, h, inks.accent, inks.ink)
            PhotoStyle.STIPPLE -> rasterDots(stippleDots(l, w, h, a), w, h, inks.accent, inks.ink)
            PhotoStyle.RISO -> riso(l, w, h, a, inks)
            PhotoStyle.DITHER -> dither(l, w, h, a, inks)
            PhotoStyle.LINOCUT -> linocut(l, w, h, a, inks)
            PhotoStyle.ENGRAVING -> engraving(l, w, h, a, inks)
            PhotoStyle.POSTER -> poster(l, w, h, a, inks)
            PhotoStyle.LAB -> lab(l, w, h, a, inks, mask)
        }
    }

    /** Dots (x, y, radius) in the image's own space, for the profile hero's dot animation. */
    fun dotsFor(px: IntArray, w: Int, h: Int, amount: Float = 0.5f): FloatArray =
        halftoneDots(prep(px, w, h), w, h, amount.coerceIn(0f, 1f))

    // ---------------------------------------------------------------- preparation

    /**
     * Brightness 0..1 with the exposure stretched so the darkest 2% is black and the lightest 2% is white,
     * then a light blur so sensor noise does not turn into speckle. This is what makes a dim or flat
     * upload come out as strong as a good one.
     */
    fun prep(px: IntArray, w: Int, h: Int): FloatArray {
        val n = w * h
        val l = FloatArray(n)
        val hist = IntArray(256)
        for (i in 0 until n) {
            val c = px[i]
            val y = 0.2126f * ((c shr 16) and 255) + 0.7152f * ((c shr 8) and 255) + 0.0722f * (c and 255)
            l[i] = y / 255f
            hist[y.toInt().coerceIn(0, 255)]++
        }
        var acc = 0
        var lo = 0
        while (lo < 255 && acc + hist[lo] < n * 0.02f) { acc += hist[lo]; lo++ }
        acc = 0
        var hi = 255
        while (hi > 0 && acc + hist[hi] < n * 0.02f) { acc += hist[hi]; hi-- }
        if (hi - lo < 24) { lo = max(0, lo - 12); hi = min(255, hi + 12) }   // nearly flat picture: do not blow it up
        val a = lo / 255f
        val span = (hi - lo) / 255f
        for (i in 0 until n) l[i] = ((l[i] - a) / span).coerceIn(0f, 1f)
        return blur3(l, w, h)
    }

    private fun blur3(s: FloatArray, w: Int, h: Int): FloatArray {
        val t = FloatArray(s.size)
        val o = FloatArray(s.size)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            t[i] = (s[i - (if (x > 0) 1 else 0)] + s[i] + s[i + (if (x < w - 1) 1 else 0)]) / 3f
        }
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            o[i] = (t[i - (if (y > 0) w else 0)] + t[i] + t[i + (if (y < h - 1) w else 0)]) / 3f
        }
        return o
    }

    // ---------------------------------------------------------------- dot styles

    /**
     * Halftone on a 45-degree grid: the dot at each grid point covers as much of its cell as the
     * picture is dark there. At amount 0.5 this is about the density of the stock portraits.
     */
    private fun halftoneDots(l: FloatArray, w: Int, h: Int, amount: Float): FloatArray {
        val cell = lerp(8.5f, 4.5f, amount) * (max(w, h) / 500f)
        val ang = (45.0 * PI / 180.0).toFloat()
        val ca = cos(ang); val sa = sin(ang)
        val steps = (sqrt((w * w + h * h).toFloat()) / cell).toInt() / 2 + 2
        val out = Dots()
        for (j in -steps..steps) for (i in -steps..steps) {
            val u = i * cell; val v = j * cell
            val x = w / 2f + u * ca - v * sa
            val y = h / 2f + u * sa + v * ca
            if (x < 0f || x >= w || y < 0f || y >= h) continue
            // average over the cell, not one pixel, so the dot size is stable
            val q = cell * 0.3f
            val d = 1f - (bil(l, w, h, x, y) * 2f + bil(l, w, h, x - q, y) + bil(l, w, h, x + q, y) +
                bil(l, w, h, x, y - q) + bil(l, w, h, x, y + q)) / 6f
            val dd = smooth(0.05f, 0.95f, d)
            val r = min(cell * sqrt(dd / PI.toFloat()) * 1.15f, cell * 0.62f)
            if (r > 0.45f) out.add(x, y, r)
        }
        return out.toArray()
    }

    /** Stipple: many equal small dots, denser where it is dark, placed with a little jitter. */
    private fun stippleDots(l: FloatArray, w: Int, h: Int, amount: Float): FloatArray {
        val step = lerp(3.8f, 2.2f, amount) * (max(w, h) / 500f)
        val out = Dots()
        var gy = 0
        var y = step / 2f
        while (y < h) {
            var gx = 0
            var x = step / 2f
            while (x < w) {
                val jx = x + (hash(gx, gy, 1) - 0.5f) * step * 0.9f
                val jy = y + (hash(gx, gy, 2) - 0.5f) * step * 0.9f
                if (jx in 0f..(w - 1f) && jy in 0f..(h - 1f)) {
                    val d = Math.pow(smooth(0.04f, 0.85f, 1f - bil(l, w, h, jx, jy)).toDouble(), 0.65).toFloat()
                    if (hash(gx, gy, 3) < d * 1.5f) out.add(jx, jy, step * (0.26f + 0.18f * hash(gx, gy, 4)))
                }
                x += step; gx++
            }
            y += step; gy++
        }
        return out.toArray()
    }

    // ---------------------------------------------------------------- pixel styles

    /**
     * Risograph: orange and black printed one after the other on paper, the black layer a few pixels
     * out of register, with grit on every edge.
     */
    private fun riso(l: FloatArray, w: Int, h: Int, amount: Float, k: Inks): IntArray {
        val out = IntArray(w * h)
        val shift = lerp(2f, 7f, amount) * (max(w, h) / 500f)
        val grit = lerp(0.12f, 0.3f, amount)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val g1 = hash(x, y, 5) - 0.5f
            val g2 = hash(x, y, 6) - 0.5f
            val dOrange = 1f - l[i]
            val dBlack = 1f - bil(l, w, h, x - shift, y - shift * 0.7f)
            val oc = smooth(0.10f, 0.42f, dOrange + g1 * grit)
            val bc = smooth(0.52f, 0.70f, dBlack + g2 * grit)
            out[i] = mix(mix(k.paper, k.accent, oc), k.ink, bc)
        }
        return out
    }

    /** Ordered dither: chunky two-colour pixels, black on the orange. */
    private fun dither(l: FloatArray, w: Int, h: Int, amount: Float, k: Inks): IntArray {
        val px = lerp(5f, 2f, amount).roundToInt().coerceAtLeast(1) * max(1, max(w, h) / 500)
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val bx = x / px; val by = y / px
            val thr = (BAYER[(by and 7) * 8 + (bx and 7)] + 0.5f) / 64f
            val v = bil(l, w, h, (bx * px + px / 2f), (by * px + px / 2f)).let { it * it * 0.35f + it * 0.65f }.let { Math.pow(it.toDouble(), 1.6).toFloat() }
            out[y * w + x] = if (v < thr) k.ink else k.accent
        }
        return out
    }

    /** Linocut: thick, hard, slightly wobbly carved lines; solid black in the deepest shadows. */
    private fun linocut(l: FloatArray, w: Int, h: Int, amount: Float, k: Inks): IntArray {
        val period = lerp(11f, 5.5f, amount) * (max(w, h) / 500f)
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val d = Math.pow((1f - l[y * w + x]).toDouble(), 0.8).toFloat()
            val s = (y + 3.2f * sin(x * 0.05f) + 1.4f * sin(x * 0.17f + y * 0.03f)) / period
            val f = abs(fract(s) - 0.5f) * 2f              // 0 at the middle of a line, 1 between lines
            val t = smooth(0.14f, 0.80f, d) * 1.1f          // how wide the line is, 0..1
            val edge = (hash(x, y, 7) - 0.5f) * 0.06f
            val ink = when {
                d > 0.80f -> 1f
                d < 0.12f -> 0f
                else -> if (1f - f + edge < t) 1f else 0f
            }
            out[y * w + x] = if (ink > 0.5f) k.ink else k.paper
        }
        return out
    }

    /**
     * Banknote engraving: fine wavy lines that swell in the shadows, with a second set cutting across
     * them in the darkest parts. Drawn from the distance to each line so it stays smooth at any size.
     * Pass a dark green ink and a cream paper for the money look.
     */
    private fun engraving(l: FloatArray, w: Int, h: Int, amount: Float, k: Inks): IntArray {
        val period = lerp(5.2f, 2.8f, amount) * (max(w, h) / 500f)
        val a1 = (18.0 * PI / 180.0).toFloat(); val a2 = (-38.0 * PI / 180.0).toFloat()
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val d = smooth(0.06f, 0.96f, 1f - l[y * w + x])
            val c1 = lineCover(x, y, a1, period, d, wave = 1.7f)
            val d2 = ((d - 0.62f) / 0.38f).coerceIn(0f, 1f)
            val c2 = if (d2 > 0f) lineCover(x, y, a2, period * 1.1f, d2, wave = 1.3f) else 0f
            out[y * w + x] = mix(k.paper, k.ink, max(c1, c2))
        }
        return out
    }

    private fun lineCover(x: Int, y: Int, ang: Float, period: Float, d: Float, wave: Float): Float {
        val s = (y * cos(ang) - x * sin(ang) + wave * sin(x * 0.07f + y * 0.031f)) / period
        val dist = abs(fract(s) - 0.5f) * period           // pixels from the middle of the line
        val half = period * 0.5f * sqrt(d) * 1.05f
        return (half - dist + 0.5f).coerceIn(0f, 1f)
    }

    /** Pop poster: three flat tones (black, orange, paper) with a black outline where the picture changes fast. */
    private fun poster(l: FloatArray, w: Int, h: Int, amount: Float, k: Inks): IntArray {
        val t1 = lerp(0.24f, 0.36f, amount)
        val t2 = lerp(0.52f, 0.64f, amount)
        val edgeT = lerp(0.30f, 0.16f, amount)
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val v = l[y * w + x]
            val gx = bil(l, w, h, x + 1f, y.toFloat()) - bil(l, w, h, x - 1f, y.toFloat())
            val gy = bil(l, w, h, x.toFloat(), y + 1f) - bil(l, w, h, x.toFloat(), y - 1f)
            val edge = sqrt(gx * gx + gy * gy)
            out[y * w + x] = when {
                edge > edgeT -> k.ink
                v < t1 -> k.ink
                v < t2 -> k.accent
                else -> k.paper
            }
        }
        return out
    }

    /**
     * The Man of the Day look. The photo is crushed to near-black and multiplied over paper, an orange
     * block that bleeds off the edge, and a red ghost of the same shape pushed sideways and smeared. Only a
     * little of the lit side of the face survives. With a subject [mask] the background drops out
     * completely; without one the darkness itself acts as the cut-out.
     */
    private fun lab(l: FloatArray, w: Int, h: Int, amount: Float, k: Inks, mask: FloatArray?): IntArray {
        val bp = lerp(0.28f, 0.52f, amount)                 // the black point: higher means less face
        val ghostDx = w * 0.04f
        val bx0 = w * 0.10f; val by0 = h * 0.55f; val by1 = h * 0.94f
        val out = IntArray(w * h)
        val v = FloatArray(w * h)
        for (i in v.indices) {
            val crushed = smooth(bp, bp + 0.36f, l[i])
            v[i] = if (mask != null) lerp(1f, crushed, mask[i].coerceIn(0f, 1f)) else crushed
        }
        val ar = ((k.accent shr 16) and 255) / 255f
        val ag = ((k.accent shr 8) and 255) / 255f
        val ab = (k.accent and 255) / 255f
        val pr = ((k.paper shr 16) and 255) / 255f
        val pg = ((k.paper shr 8) and 255) / 255f
        val pb = (k.paper and 255) / 255f
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val inBlock = x >= bx0 && y >= by0 && y <= by1
            var r = if (inBlock) ar else pr
            var g = if (inBlock) ag else pg
            var b = if (inBlock) ab else pb
            // ghost: how dark the picture was a little to the left, smeared along the row
            var gs = 0f
            for (s in 0 until 7) {
                val sx = x - ghostDx.toInt() - s * 2
                gs += if (sx < 0) 0f else 1f - v[y * w + sx]
            }
            gs /= 7f
            val gc = smooth(0.25f, 0.9f, gs)
            r *= lerp(1f, 1f, gc); g *= lerp(1f, 0.20f, gc); b *= lerp(1f, 0.12f, gc)
            val m = 0.045f + 0.955f * v[i]
            val grain = 0.97f + 0.06f * hash(x, y, 9)
            out[i] = rgb(r * m * grain, g * m * grain, b * m * grain)
        }
        return out
    }

    /**
     * The Man of the Day look as transparent layers, to lay over a poster that already has its own paper
     * and orange block: a smeared red ghost, then the crushed subject in black on top. Light parts of the
     * photo stay clear, so the poster shows through. Same black-point knob as [PhotoStyle.LAB].
     */
    fun dayLayers(px: IntArray, w: Int, h: Int, amount: Float = 0.5f, inks: Inks = Inks(), mask: FloatArray? = null): IntArray {
        val l = prep(px, w, h)
        val bp = lerp(0.28f, 0.52f, amount.coerceIn(0f, 1f))
        val ghostDx = (w * 0.04f).toInt()
        val v = FloatArray(w * h) {
            val crushed = smooth(bp, bp + 0.36f, l[it])
            if (mask != null) lerp(1f, crushed, mask[it].coerceIn(0f, 1f)) else crushed
        }
        val ghost = 0xFFE01808.toInt()
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var gs = 0f
            for (s in 0 until 7) {
                val sx = x - ghostDx - s * 2
                gs += if (sx < 0) 0f else 1f - v[y * w + sx]
            }
            val aG = smooth(0.25f, 0.9f, gs / 7f) * 0.92f
            val aS = (1f - v[y * w + x]).coerceIn(0f, 1f)
            val a = aS + aG * (1f - aS)
            if (a <= 0.004f) { out[y * w + x] = 0; continue }
            fun ch(sh: Int): Int {
                val c = (((inks.ink shr sh) and 255) * aS + ((ghost shr sh) and 255) * aG * (1f - aS)) / a
                return c.roundToInt().coerceIn(0, 255)
            }
            out[y * w + x] = ((a * 255f).roundToInt().coerceIn(0, 255) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
        return out
    }

    // ---------------------------------------------------------------- helpers

    private class Dots {
        var a = FloatArray(6000)
        var n = 0
        fun add(x: Float, y: Float, r: Float) {
            if ((n + 1) * 3 > a.size) a = a.copyOf(a.size * 2)
            a[n * 3] = x; a[n * 3 + 1] = y; a[n * 3 + 2] = r; n++
        }
        fun toArray() = a.copyOf(n * 3)
    }

    /** Dots to pixels, anti-aliased: [fg] dots on [bg]. */
    fun rasterDots(d: FloatArray, w: Int, h: Int, bg: Int, fg: Int): IntArray {
        val cov = FloatArray(w * h)
        for (i in 0 until d.size / 3) {
            val cx = d[i * 3]; val cy = d[i * 3 + 1]; val r = d[i * 3 + 2]
            val x0 = floor(cx - r - 1f).toInt().coerceAtLeast(0)
            val x1 = floor(cx + r + 1f).toInt().coerceAtMost(w - 1)
            val y0 = floor(cy - r - 1f).toInt().coerceAtLeast(0)
            val y1 = floor(cy + r + 1f).toInt().coerceAtMost(h - 1)
            for (y in y0..y1) for (x in x0..x1) {
                val dx = x + 0.5f - cx; val dy = y + 0.5f - cy
                val c = (r - sqrt(dx * dx + dy * dy) + 0.5f).coerceIn(0f, 1f)
                if (c > cov[y * w + x]) cov[y * w + x] = c
            }
        }
        return IntArray(w * h) { mix(bg, fg, cov[it]) }
    }

    private val BAYER = intArrayOf(
        0, 32, 8, 40, 2, 34, 10, 42, 48, 16, 56, 24, 50, 18, 58, 26,
        12, 44, 4, 36, 14, 46, 6, 38, 60, 28, 52, 20, 62, 30, 54, 22,
        3, 35, 11, 43, 1, 33, 9, 41, 51, 19, 59, 27, 49, 17, 57, 25,
        15, 47, 7, 39, 13, 45, 5, 37, 63, 31, 55, 23, 61, 29, 53, 21,
    )

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
    private fun fract(x: Float) = x - floor(x)
    private fun smooth(a: Float, b: Float, x: Float): Float {
        val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** Bilinear read, clamped at the edges. */
    private fun bil(l: FloatArray, w: Int, h: Int, x: Float, y: Float): Float {
        val fx = (x - 0.5f).coerceIn(0f, w - 1f); val fy = (y - 0.5f).coerceIn(0f, h - 1f)
        val x0 = fx.toInt(); val y0 = fy.toInt()
        val x1 = min(x0 + 1, w - 1); val y1 = min(y0 + 1, h - 1)
        val tx = fx - x0; val ty = fy - y0
        val top = l[y0 * w + x0] * (1 - tx) + l[y0 * w + x1] * tx
        val bot = l[y1 * w + x0] * (1 - tx) + l[y1 * w + x1] * tx
        return top * (1 - ty) + bot * ty
    }

    /** Stable noise 0..1 for a pixel; the same picture always gives the same grain. */
    private fun hash(x: Int, y: Int, s: Int): Float {
        var h = x * 374761393 + y * 668265263 + s * 1274126177.toInt()
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFFFF) / 16777215f
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        val u = t.coerceIn(0f, 1f)
        fun ch(s: Int) = (((a shr s) and 255) * (1 - u) + ((b shr s) and 255) * u).roundToInt()
        return (255 shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    private fun rgb(r: Float, g: Float, b: Float): Int =
        (255 shl 24) or ((r * 255f).roundToInt().coerceIn(0, 255) shl 16) or
            ((g * 255f).roundToInt().coerceIn(0, 255) shl 8) or (b * 255f).roundToInt().coerceIn(0, 255)
}
