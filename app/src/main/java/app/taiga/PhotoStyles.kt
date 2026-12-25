package app.taiga

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Looks a photo can be given. Each works on the whole frame, so it holds up on any crop; when the
 * photo has a subject mask the background drops out and only the person is drawn. [id] is what gets
 * saved, so never rename one; add new ones at the end.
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
 *
 * With a subject [mask] (1 = person, same size as the picture) the result is transparent around the
 * person, so it takes the colour of the page it sits on. Without one the whole frame is drawn.
 */
object PhotoStyles {

    /** Where the Hero dots live. Matches Art.PW / Art.PH. */
    const val W = 400
    const val H = 500

    // ---------------------------------------------------------------- entry points

    /**
     * Adjusts ARGB pixels before halftone conversion so darker photos do not get crushed.
     * [brightness] in -0.5..0.5, [contrast] in 0.5..2.0 (1.0 neutral),
     * [threshold] in 0.2..0.8 (0.5 neutral; lower lifts shadows, higher deepens darks).
     */
    fun adjustPixels(
        src: IntArray,
        brightness: Float = 0f,
        contrast: Float = 1f,
        threshold: Float = 0.5f,
    ): IntArray {
        val b = brightness.coerceIn(-0.5f, 0.5f)
        val c = contrast.coerceIn(0.5f, 2.0f)
        val t = threshold.coerceIn(0.2f, 0.8f)
        if (b == 0f && c == 1f && t == 0.5f) return src
        val gamma = 2f.pow((t - 0.5f) * 2f)
        // Build 256-entry LUT for fast interactive slider previews
        val lut = IntArray(256) { i ->
            val v0 = (i / 255f + b).coerceIn(0f, 1f)
            val v1 = ((v0 - 0.5f) * c + 0.5f).coerceIn(0f, 1f)
            val v2 = if (gamma == 1f) v1 else v1.pow(gamma)
            (v2.coerceIn(0f, 1f) * 255f).roundToInt()
        }
        return IntArray(src.size) { idx ->
            val p = src[idx]
            val a = p and 0xFF000000.toInt()
            val r = lut[(p shr 16) and 255]
            val g = lut[(p shr 8) and 255]
            val bl = lut[p and 255]
            a or (r shl 16) or (g shl 8) or bl
        }
    }

    /** The finished picture, ARGB, same size as the input. Transparent around the subject when there is a mask. */
    fun render(
        style: PhotoStyle, px: IntArray, w: Int, h: Int,
        amount: Float = 0.5f, inks: Inks = Inks(), mask: FloatArray? = null,
    ): IntArray {
        val a = amount.coerceIn(0f, 1f)
        if (style == PhotoStyle.LAB && mask != null) return dayLayers(px, w, h, a, inks, mask)
        if (style == PhotoStyle.HALFTONE) return dots(halftoneDots(dotTone(px, w, h, mask), w, h, a, mask, false), w, h, inks, mask)
        if (style == PhotoStyle.STIPPLE) return dots(stippleDots(dotTone(px, w, h, mask), w, h, a, mask), w, h, inks, mask)
        if (style == PhotoStyle.DITHER) return dither(dotTone(px, w, h, mask), w, h, a, inks, mask)
        if (style == PhotoStyle.RISO) return cut(riso(soft(dotTone(px, w, h, mask), w, h), w, h, a, inks), mask)
        val l = tone(px, w, h, mask)
        return when (style) {
            PhotoStyle.HALFTONE, PhotoStyle.STIPPLE, PhotoStyle.DITHER, PhotoStyle.RISO -> error("handled above")
            PhotoStyle.LINOCUT -> cut(linocut(soft(l, w, h), w, h, a, inks), mask)
            PhotoStyle.ENGRAVING -> cut(engraving(l, w, h, a, inks), mask)
            PhotoStyle.POSTER -> cut(poster(soft(l, w, h), w, h, a, inks), mask)
            PhotoStyle.LAB -> lab(soft(l, w, h), w, h, a, inks)
        }
    }

    /**
     * Dots (x, y, radius) in the image's own space, for the profile hero's dot animation. With a mask
     * there are no dots on the background, and the dots shrink away at the bottom edge when [fadeBottom]
     * is set, so the portrait does not end in a straight line.
     */
    fun dotsFor(
        px: IntArray, w: Int, h: Int, amount: Float = 0.5f,
        mask: FloatArray? = null, fadeBottom: Boolean = true,
        invert: Boolean = false,
    ): FloatArray = halftoneDots(dotTone(px, w, h, mask), w, h, amount.coerceIn(0f, 1f), mask, fadeBottom, invert)

    // ---------------------------------------------------------------- preparation

    /**
     * Brightness 0..1, ready for any look. The exposure is stretched over the subject only (so a bright
     * wall or a dark shirt does not decide it), then each pixel is pushed away from the average of its
     * surroundings. That local contrast is what keeps glasses, brows and hair texture alive when the
     * picture is reduced to dots or a few tones. Not blurred: each look softens it as much as it needs.
     */
    fun tone(px: IntArray, w: Int, h: Int, mask: FloatArray?): FloatArray {
        val n = w * h
        val raw = FloatArray(n) {
            val c = px[it]
            (0.2126f * ((c shr 16) and 255) + 0.7152f * ((c shr 8) and 255) + 0.0722f * (c and 255)) / 255f
        }
        val subject = if (mask != null && mask.count { it > 0.5f } > n / 20) mask else null
        val l = levels(raw, subject)
        // the local average, without the background pulling it: fill it with the subject's own mean
        var mean = 0.5f
        if (subject != null) {
            var s = 0f; var c = 0
            for (i in 0 until n) if (subject[i] > 0.5f) { s += l[i]; c++ }
            if (c > 0) mean = s / c
        }
        val base = if (subject == null) l else FloatArray(n) { if (subject[it] > 0.5f) l[it] else mean }
        val big = blur(base, w, h, max(6, w / 14), 3)
        val boosted = FloatArray(n) { (l[it] + 1.1f * (l[it] - big[it])).coerceIn(0f, 1f) }
        return levels(boosted, subject)
    }

    /**
     * The tone for dot looks. Dots need every part of the person to keep some ink: the lit face has to land
     * at mid-grey, not white, or it gets no dots at all, and the darkest cloth must keep texture, not go
     * solid. So the exposure is stretched over the subject only, then squeezed into a range with room at both
     * ends, and the local contrast is soft-limited instead of clipped.
     */
    fun dotTone(px: IntArray, w: Int, h: Int, mask: FloatArray?): FloatArray {
        val n = w * h
        val raw = FloatArray(n) {
            val c = px[it]
            (0.2126f * ((c shr 16) and 255) + 0.7152f * ((c shr 8) and 255) + 0.0722f * (c and 255)) / 255f
        }
        val subject = if (mask != null && mask.count { it > 0.5f } > n / 20) mask else null
        val l = levels(raw, subject, 0.005f)
        var mean = 0.5f
        if (subject != null) {
            var sum = 0f; var c = 0
            for (i in 0 until n) if (subject[i] > 0.5f) { sum += l[i]; c++ }
            if (c > 0) mean = sum / c
        }
        val base = if (subject == null) l else FloatArray(n) { if (subject[it] > 0.5f) l[it] else mean }
        // two scales of local contrast: a gentle broad one (so a lit cheek is not flung to white because hair
        // is next to it) and a stronger fine one for curls, lids and glasses, with the faintest texture (cloth
        // weave, noise) cut out so it does not turn into dirt
        val broad = blur(base, w, h, max(6, w / 9), 3)
        val fine = blur(base, w, h, max(2, w / 55), 2)
        return FloatArray(n) {
            val x = 0.14f + 0.72f * l[it]                                  // room at both ends
            val d1 = l[it] - fine[it]
            val core = if (d1 > 0.018f) d1 - 0.018f else if (d1 < -0.018f) d1 + 0.018f else 0f
            val y0 = x + 0.45f * (l[it] - broad[it]) + 1.15f * core
            val y = lerp(y0, smooth(0.04f, 0.96f, y0), 0.42f)              // a touch of S-curve: punchier lights and darks
            val top = if (y > 0.90f) 0.90f + (y - 0.90f) * 0.25f else y
            val bot = if (top < 0.08f) 0.08f + (top - 0.08f) * 0.25f else top
            bot.coerceIn(0f, 0.94f)
        }
    }

    private fun levels(l: FloatArray, subject: FloatArray?, tail: Float = 0.02f): FloatArray {
        val hist = IntArray(256)
        var cnt = 0
        for (i in l.indices) if (subject == null || subject[i] > 0.5f) {
            hist[(l[i] * 255f).toInt().coerceIn(0, 255)]++; cnt++
        }
        if (cnt == 0) return l
        var acc = 0
        var lo = 0
        while (lo < 255 && acc + hist[lo] < cnt * tail) { acc += hist[lo]; lo++ }
        acc = 0
        var hi = 255
        while (hi > 0 && acc + hist[hi] < cnt * tail) { acc += hist[hi]; hi-- }
        if (hi - lo < 24) { lo = max(0, lo - 12); hi = min(255, hi + 12) }   // nearly flat picture: do not blow it up
        val a = lo / 255f
        val span = (hi - lo) / 255f
        return FloatArray(l.size) { ((l[it] - a) / span).coerceIn(0f, 1f) }
    }

    /** One light blur, for looks that would otherwise turn sensor noise into speckle. */
    private fun soft(l: FloatArray, w: Int, h: Int) = blur(l, w, h, 1, 1)

    /** Box blur, [passes] times (three passes is close to a gaussian). Edges are clamped. */
    private fun blur(s: FloatArray, w: Int, h: Int, r: Int, passes: Int): FloatArray {
        var a = s
        val n = (2 * r + 1).toFloat()
        repeat(passes) {
            val t = FloatArray(a.size)
            val o = FloatArray(a.size)
            for (y in 0 until h) {
                val row = y * w
                var acc = 0f
                for (x in -r..r) acc += a[row + x.coerceIn(0, w - 1)]
                for (x in 0 until w) {
                    t[row + x] = acc / n
                    acc += a[row + (x + r + 1).coerceIn(0, w - 1)] - a[row + (x - r).coerceIn(0, w - 1)]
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
            a = o
        }
        return a
    }

    // ---------------------------------------------------------------- dot styles

    /**
     * Halftone on a 45-degree grid: the dot at each grid point covers as much of its cell as the picture is
     * dark there. The grid is as fine as the stock portraits' (about 4.7 units apart at the default), dark
     * tones are held just short of a solid blob so hair and cloth keep their texture, and thin dark lines
     * (glasses, brows, the edge of a jaw) get small dots of their own where the big dots are too coarse.
     * The dot count is kept near the stock portraits' so the hero's animation stays smooth.
     */
    private fun halftoneDots(l: FloatArray, w: Int, h: Int, amount: Float, mask: FloatArray?, fadeBottom: Boolean, invert: Boolean = false): FloatArray {
        val k = max(w, h) / 500f
        var cell = lerp(6.4f, 3.0f, amount) * k
        var dots = halftoneAt(l, w, h, cell, mask, fadeBottom, invert)
        for (attempt in 0 until 2) {
            val n = dots.size / 3
            if (n <= DOT_BUDGET) break
            cell *= sqrt(n.toFloat() / DOT_BUDGET)       // too many: a slightly coarser grid
            dots = halftoneAt(l, w, h, cell, mask, fadeBottom, invert)
        }
        return dots
    }

    private const val DOT_BUDGET = 7000

    private fun halftoneAt(l: FloatArray, w: Int, h: Int, cell: Float, mask: FloatArray?, fadeBottom: Boolean, invert: Boolean = false): FloatArray {
        val k = max(w, h) / 500f
        val ang = (45.0 * PI / 180.0).toFloat()
        val ca = cos(ang); val sa = sin(ang)
        val s1 = soft(l, w, h)
        val steps = (sqrt((w * w + h * h).toFloat()) / cell).toInt() / 2 + 2
        val out = Dots()
        for (j in -steps..steps) for (i in -steps..steps) {
            val u = i * cell; val v = j * cell
            val x = w / 2f + u * ca - v * sa
            var y = h / 2f + u * sa + v * ca
            if (x < 0f || x >= w || y < 0f || y >= h) continue
            val inM = inside(mask, w, h, x, y)
            if (inM < 0.05f) continue
            // at the foot the dots thin out and drift down instead of ending in a line
            val fb = bottomFade(fadeBottom, y, h)
            if (fb < 1f) {
                if (hash(i + 4096, j + 4096, 11) > fb.pow(0.6f)) continue
                y += (1f - fb) * cell * 1.6f * hash(i + 4096, j + 4096, 12)
            }
            val q = cell * 0.3f
            val avg = (bil(s1, w, h, x, y) * 2f + bil(s1, w, h, x - q, y) + bil(s1, w, h, x + q, y) +
                bil(s1, w, h, x, y - q) + bil(s1, w, h, x, y + q)) / 6f
            // Normal dark ink on light paper sizes dots by darkness (1 - avg); light ink on dark accents
            // sizes dots by highlight brightness (avg) so shadows stay dark and the face reads positively.
            val d = if (invert) avg else (1f - avg)
            val cover = 0.92f * d.coerceIn(0f, 1f).pow(if (invert) 1.15f else 1.3f)
            val r = min(cell * sqrt(cover / PI.toFloat()) * 1.2f, cell * 0.72f) * inM * (0.6f + 0.4f * fb)
            if (r > 0.45f * k) out.add(x, y, r)
        }
        // fine dots along thin edges, wherever the big dots left a gap
        val main = out.toArray()
        val cov = coverage(main, w, h)
        val small = blur(l, w, h, max(1, (k + 0.5f).toInt()), 2)
        val med = blur(l, w, h, max(3, (4 * k).toInt()), 2)
        val step = 2.3f * k
        var threshold = 0.04f
        for (attempt in 0 until 2) {
            val extra = Dots()
            var y = step / 2f
            while (y < h) {
                var x = step / 2f
                while (x < w) {
                    val i = y.toInt() * w + x.toInt()
                    val e = if (invert) (small[i] - med[i]) else (med[i] - small[i])
                    val keep = inside(mask, w, h, x, y) * bottomFade(fadeBottom, y, h)
                    if (e > threshold && cov[i] < 0.3f && keep > 0.3f) extra.add(x, y, min(1.7f * k, (0.8f + e * 6f) * k) * keep)
                    x += step
                }
                y += step
            }
            if (extra.n <= 1200 || attempt == 1) return main + extra.toArray()
            threshold *= 1.5f      // too many: only the strongest lines
        }
        return main
    }

    private fun inside(mask: FloatArray?, w: Int, h: Int, x: Float, y: Float): Float =
        if (mask == null) 1f else smooth(0.3f, 0.7f, bil(mask, w, h, x, y))

    private fun bottomFade(on: Boolean, y: Float, h: Int): Float = if (!on) 1f else 1f - smooth(0.80f, 1f, y / h)

    /** Stipple: many equal small dots, denser where it is dark, placed with a little jitter. */
    private fun stippleDots(l: FloatArray, w: Int, h: Int, amount: Float, mask: FloatArray?): FloatArray {
        val k = max(w, h) / 500f
        val step = lerp(3.8f, 2.2f, amount) * k
        val s1 = soft(l, w, h)
        val out = Dots()
        var gy = 0
        var y = step / 2f
        while (y < h) {
            var gx = 0
            var x = step / 2f
            while (x < w) {
                val jx = x + (hash(gx, gy, 1) - 0.5f) * step * 0.9f
                val jy = y + (hash(gx, gy, 2) - 0.5f) * step * 0.9f
                if (jx in 0f..(w - 1f) && jy in 0f..(h - 1f) && inside(mask, w, h, jx, jy) > 0.5f) {
                    val d = ((1f - bil(s1, w, h, jx, jy) - 0.12f) / 0.78f).coerceIn(0f, 1f).pow(0.85f)
                    if (hash(gx, gy, 3) < d * 1.25f) out.add(jx, jy, step * (0.3f + 0.2f * hash(gx, gy, 4)))
                }
                x += step; gx++
            }
            y += step; gy++
        }
        return out.toArray()
    }

    /** Dots to a picture: black dots on transparent when there is a mask, on the orange otherwise. */
    private fun dots(d: FloatArray, w: Int, h: Int, inks: Inks, mask: FloatArray?): IntArray {
        val cov = coverage(d, w, h)
        return if (mask != null) IntArray(w * h) { ((cov[it] * 255f).roundToInt() shl 24) or (inks.ink and 0xFFFFFF) }
        else IntArray(w * h) { mix(inks.accent, inks.ink, cov[it]) }
    }

    // ---------------------------------------------------------------- pixel styles

    /** Paint [argb] only where the subject is; the rest transparent. Without a mask the picture is returned as it is. */
    private fun cut(argb: IntArray, mask: FloatArray?): IntArray {
        if (mask == null) return argb
        return IntArray(argb.size) {
            val a = smooth(0.3f, 0.7f, mask[it])
            ((a * 255f).roundToInt() shl 24) or (argb[it] and 0xFFFFFF)
        }
    }

    /**
     * Risograph: orange and black printed one after the other on paper, the black layer a few pixels out
     * of register. Both inks are laid down through grain, not smoothly: the speckle thickens in the shadows
     * and thins in the lights, the ink is a little patchy from place to place, and the paper has a tooth.
     */
    private fun riso(l: FloatArray, w: Int, h: Int, amount: Float, k: Inks): IntArray {
        val out = IntArray(w * h)
        val kk = max(w, h) / 500f
        val shift = lerp(2f, 6f, amount) * kk
        val grit = lerp(0.40f, 0.62f, amount)
        val mottle = lowNoise(w, h, max(3, (7 * kk).toInt()), 31)
        val mottle2 = lowNoise(w, h, max(3, (9 * kk).toInt()), 32)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val g1 = grain(x, y, 5) - 0.5f
            val g2 = grain(x, y, 6) - 0.5f
            val dOrange = 1f - l[i]
            val dBlack = 1f - bil(l, w, h, x - shift, y - shift * 0.7f)
            val oc = smooth(0.17f, 0.23f, dOrange + g1 * grit + (mottle[i] - 0.5f) * 0.14f)
            val bc = smooth(0.58f, 0.64f, dBlack + g2 * grit + (mottle2[i] - 0.5f) * 0.12f)
            val paper = scale(k.paper, 0.965f + 0.07f * hash(x, y, 8))
            out[i] = mix(mix(paper, k.accent, oc), k.ink, bc)
        }
        return out
    }

    /**
     * One ink of a riso print, for laying two portraits over each other: the picture's darkness pushed
     * through grain, in a single colour, transparent everywhere else. Printed with a multiply blend, so
     * where two inks land on the same spot it goes dark. [seed] changes the speckle and nothing else, so a
     * few seeds played in turn make the grain boil. The sides given in the fade arguments (fractions of the
     * width or height) fade out, for edges of the picture that sit inside the page.
     */
    fun risoInk(
        px: IntArray, w: Int, h: Int, amount: Float, ink: Int, mask: FloatArray?, seed: Int,
        fadeLeft: Float = 0f, fadeRight: Float = 0f, fadeTop: Float = 0f, fadeBottom: Float = 0f,
    ): IntArray {
        val a = amount.coerceIn(0f, 1f)
        val s = soft(dotTone(px, w, h, mask), w, h)
        val k = max(w, h) / 500f
        val grit = lerp(0.52f, 0.72f, a)
        val thr = lerp(0.50f, 0.40f, a)
        val mottle = lowNoise(w, h, max(3, (8 * k).toInt()), seed * 7 + 3)
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            var alpha = if (mask == null) 1f else smooth(0.3f, 0.7f, mask[i])
            if (alpha <= 0f) continue
            if (fadeLeft > 0f) alpha *= smooth(0f, fadeLeft, x.toFloat() / w)
            if (fadeRight > 0f) alpha *= smooth(0f, fadeRight, (w - 1 - x).toFloat() / w)
            if (fadeTop > 0f) alpha *= smooth(0f, fadeTop, y.toFloat() / h)
            if (fadeBottom > 0f) alpha *= smooth(0f, fadeBottom, (h - 1 - y).toFloat() / h)
            if (alpha <= 0f) continue
            val dark = 1f - s[i]
            val v = dark + (grain(x, y, seed) - 0.5f) * grit + (mottle[i] - 0.5f) * 0.14f
            val cov = smooth(thr - 0.03f, thr + 0.03f, v) * alpha
            if (cov > 0f) out[i] = ((cov * 255f).roundToInt() shl 24) or (ink and 0xFFFFFF)
        }
        return out
    }

    /**
     * Ordered dither would turn glasses and hair into a pattern; error diffusion (Atkinson, the old Mac
     * look) keeps them. Chunky two-colour pixels: black on the orange, or black alone on transparent.
     */
    private fun dither(l: FloatArray, w: Int, h: Int, amount: Float, k: Inks, mask: FloatArray?): IntArray {
        val block = max(1, (lerp(4f, 2.2f, amount) * max(w, h) / 900f).roundToInt())
        val gw = (w + block - 1) / block
        val gh = (h + block - 1) / block
        val s = soft(l, w, h)
        val g = FloatArray(gw * gh)
        val live = BooleanArray(gw * gh)
        for (gy in 0 until gh) for (gx in 0 until gw) {
            val cx = min(w - 1f, gx * block + block / 2f); val cy = min(h - 1f, gy * block + block / 2f)
            g[gy * gw + gx] = bil(s, w, h, cx, cy).coerceIn(0f, 1f).pow(1.25f)
            live[gy * gw + gx] = mask == null || bil(mask, w, h, cx, cy) > 0.5f
        }
        for (gy in 0 until gh) for (gx in 0 until gw) {
            val i = gy * gw + gx
            if (!live[i]) { g[i] = 1f; continue }
            val o = g[i]
            val n = if (o > 0.5f) 1f else 0f
            g[i] = n
            val e = (o - n) / 8f
            for (d in ATKINSON) {
                val xx = gx + d[0]; val yy = gy + d[1]
                if (xx in 0 until gw && yy in 0 until gh && live[yy * gw + xx]) g[yy * gw + xx] += e
            }
        }
        val off = if (mask != null) 0 else k.accent
        return IntArray(w * h) {
            val gi = min(it / w / block, gh - 1) * gw + min(it % w / block, gw - 1)
            if (live[gi] && g[gi] <= 0.5f) k.ink else off
        }
    }

    /** Linocut: thick, hard, slightly wobbly carved lines; solid black in the deepest shadows. */
    private fun linocut(l: FloatArray, w: Int, h: Int, amount: Float, k: Inks): IntArray {
        val period = lerp(11f, 5.5f, amount) * (max(w, h) / 500f)
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val d = (1f - l[y * w + x]).coerceIn(0f, 1f).pow(0.8f)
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
        val s = blur(l, w, h, 1, 1)
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val d = smooth(0.06f, 0.96f, 1f - s[y * w + x])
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
     * The Man of the Day look with no mask: the photo crushed to near-black and multiplied over paper, an
     * orange block that bleeds off the edge, and a red ghost of the same shape pushed sideways and smeared.
     * With a mask this is [dayLayers] instead, so the poster's own colours show through.
     */
    private fun lab(l: FloatArray, w: Int, h: Int, amount: Float, k: Inks): IntArray {
        val bp = lerp(0.28f, 0.52f, amount)                 // the black point: higher means less face
        val ghostDx = w * 0.04f
        val bx0 = w * 0.10f; val by0 = h * 0.55f; val by1 = h * 0.94f
        val out = IntArray(w * h)
        val v = FloatArray(w * h) { smooth(bp, bp + 0.36f, l[it]) }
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
            var gs = 0f
            for (s in 0 until 7) {
                val sx = x - ghostDx.toInt() - s * 2
                gs += if (sx < 0) 0f else 1f - v[y * w + sx]
            }
            val gc = smooth(0.25f, 0.9f, gs / 7f)
            g *= lerp(1f, 0.20f, gc); b *= lerp(1f, 0.12f, gc)
            val m = 0.045f + 0.955f * v[i]
            val grain = 0.97f + 0.06f * hash(x, y, 9)
            out[i] = rgb(r * m * grain, g * m * grain, b * m * grain)
        }
        return out
    }

    /**
     * The Man of the Day look as transparent layers, to lay over a poster that already has its own paper
     * and orange block: a smeared red ghost, then the crushed subject in black on top. Light parts of the
     * photo stay clear, so the poster shows through. With a mask the background is gone completely; without
     * one the darkness itself acts as the cut-out.
     */
    fun dayLayers(px: IntArray, w: Int, h: Int, amount: Float = 0.5f, inks: Inks = Inks(), mask: FloatArray? = null): IntArray {
        val l = soft(tone(px, w, h, mask), w, h)
        // Softer black point and wider mid-tone ramp so highlights on skin don't clip to flat paper.
        val bp = lerp(0.18f, 0.36f, amount.coerceIn(0f, 1f))
        val ghostDx = (w * 0.04f).toInt()
        val v = FloatArray(w * h) {
            val crushed = smooth(bp, bp + 0.52f, l[it])
            if (mask != null) lerp(1f, crushed, smooth(0.3f, 0.7f, mask[it])) else crushed
        }
        val ghost = inks.accent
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

    /** How much of each pixel the dots cover, 0..1, anti-aliased. */
    private fun coverage(d: FloatArray, w: Int, h: Int): FloatArray {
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
        return cov
    }

    /** Dots to pixels: [fg] dots on [bg]. */
    fun rasterDots(d: FloatArray, w: Int, h: Int, bg: Int, fg: Int): IntArray {
        val cov = coverage(d, w, h)
        return IntArray(w * h) { mix(bg, fg, cov[it]) }
    }

    private val ATKINSON = arrayOf(intArrayOf(1, 0), intArrayOf(2, 0), intArrayOf(-1, 1), intArrayOf(0, 1), intArrayOf(1, 1), intArrayOf(0, 2))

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

    /** Ink grain: fine noise with a few two-pixel clumps in it, which is closer to a riso print than pure static. */
    private fun grain(x: Int, y: Int, seed: Int): Float =
        0.62f * hash(x, y, seed) + 0.38f * hash(x shr 1, y shr 1, seed + 101)

    /** Smooth noise 0..1, one random value every [cell] pixels with the gaps blended: patchy ink density. */
    private fun lowNoise(w: Int, h: Int, cell: Int, seed: Int): FloatArray {
        val gw = w / cell + 3
        val gh = h / cell + 3
        val g = FloatArray(gw * gh) { hash(it % gw, it / gw, seed) }
        return FloatArray(w * h) {
            val fx = (it % w).toFloat() / cell
            val fy = (it / w).toFloat() / cell
            val x0 = fx.toInt(); val y0 = fy.toInt()
            val tx = fx - x0; val ty = fy - y0
            val top = g[y0 * gw + x0] * (1 - tx) + g[y0 * gw + x0 + 1] * tx
            val bot = g[(y0 + 1) * gw + x0] * (1 - tx) + g[(y0 + 1) * gw + x0 + 1] * tx
            top * (1 - ty) + bot * ty
        }
    }

    private fun scale(c: Int, f: Float): Int {
        fun ch(sh: Int) = (((c shr sh) and 255) * f).roundToInt().coerceIn(0, 255)
        return (255 shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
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
