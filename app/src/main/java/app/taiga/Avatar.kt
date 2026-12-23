package app.taiga

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/**
 * What is saved for one person: the photo (a small JPEG, base64), the look they picked, and the subject
 * mask ([Cutout.encode]) that lets the background drop out. The mask is optional: an older upload has none.
 */
class AvatarDoc(val img: String, val style: PhotoStyle, val at: Long, val mask: String? = null)

/**
 * One person's photo, decoded once and kept. Looks are made from it on demand and remembered, so
 * switching back to one you have already seen is instant.
 */
class AvatarArt(val name: String, val doc: AvatarDoc, private val full: Bitmap) {
    /** The look in use. Fixed to halftone: whatever a saved photo says, nobody picks their own. */
    val style: PhotoStyle get() = Avatars.LOOK
    private val cut: Cutout.Mask? = Cutout.decode(doc.mask)
    private val looks = HashMap<String, ImageBitmap>()
    private val masks = HashMap<Int, FloatArray>()

    /** True once the background has been cut out. */
    val hasMask get() = cut != null

    /** The head's width as a fraction of the picture's, so two portraits can be drawn with heads of one size. */
    val headFrac: Float by lazy { cut?.let { Cutout.headWidth(it) } ?: 0.4f }

    /** How far down the picture the top of the head is, as a fraction of its height. */
    val headTop: Float by lazy { cut?.let { Cutout.headTop(it) } ?: 0.05f }

    /** Largest open side pocket beside the head/shoulder in the portrait's 0..1 coordinates (null if no mask). */
    data class SignaturePocket(val onLeft: Boolean, val leftFrac: Float, val rightFrac: Float, val yFrac: Float)

    val signaturePocket: SignaturePocket? by lazy {
        val m = cut ?: return@lazy null
        val y0 = (m.h * 0.12f).roundToInt().coerceIn(0, m.h - 1)
        val y1 = (m.h * 0.44f).roundToInt().coerceIn(y0 + 1, m.h)
        var minSubjectX = m.w
        var maxSubjectX = 0
        for (y in y0 until y1) {
            val row = y * m.w
            for (x in 0 until m.w) {
                if (m.v[row + x] > 0.35f) {
                    if (x < minSubjectX) minSubjectX = x
                    if (x > maxSubjectX) maxSubjectX = x
                }
            }
        }
        if (minSubjectX > maxSubjectX) return@lazy null
        val ghostBuf = 0.075f // leave room for the right-shifted accent ghost plate
        val leftSpace = (minSubjectX.toFloat() / m.w - 0.02f).coerceAtLeast(0f)
        val rightSpace = (1f - (maxSubjectX.toFloat() / m.w + ghostBuf)).coerceAtLeast(0f)
        if (rightSpace >= leftSpace && rightSpace >= 0.16f) {
            SignaturePocket(onLeft = false, leftFrac = (maxSubjectX.toFloat() / m.w + ghostBuf).coerceAtMost(0.9f), rightFrac = 0.98f, yFrac = 0.24f)
        } else if (leftSpace >= 0.16f) {
            SignaturePocket(onLeft = true, leftFrac = 0.04f, rightFrac = (minSubjectX.toFloat() / m.w - 0.02f).coerceAtLeast(0.14f), yFrac = 0.24f)
        } else {
            // Very tight crop: pick whichever side has slightly more room, pushed to the outer edge
            if (rightSpace >= leftSpace) SignaturePocket(false, 0.78f, 0.98f, 0.14f)
            else SignaturePocket(true, 0.04f, 0.26f, 0.14f)
        }
    }

    private fun pixels(w: Int, h: Int): IntArray {
        val b = if (full.width == w && full.height == h) full else Bitmap.createScaledBitmap(full, w, h, true)
        return IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }
    }

    /** The subject mask at this size, snapped to the photo's own edges; null when there is none. */
    private fun maskAt(w: Int, h: Int, px: IntArray): FloatArray? {
        val c = cut ?: return null
        return synchronized(masks) {
            masks.getOrPut(w) {
                val lum = FloatArray(w * h) {
                    val p = px[it]
                    (0.2126f * ((p shr 16) and 255) + 0.7152f * ((p shr 8) and 255) + 0.0722f * (p and 255)) / 255f
                }
                Cutout.refine(Cutout.resize(c, w, h), lum, w, h)
            }
        }
    }

    /** Dots for the profile hero when the look is halftone, in the same 400 x 500 space as the stock portraits. */
    val heroDots: FloatArray by lazy {
        val w = Art.PW.toInt(); val h = Art.PH.toInt()
        val px = pixels(w, h)
        PhotoStyles.dotsFor(px, w, h, AMOUNT, maskAt(w, h, px), fadeBottom = true, invert = false)
    }

    /** Darkroom-positive white halftone dots (highlights big, shadows open) for dark accent hero backgrounds. */
    val heroDotsLight: FloatArray by lazy {
        val w = Art.PW.toInt(); val h = Art.PH.toInt()
        val px = pixels(w, h)
        PhotoStyles.dotsFor(px, w, h, AMOUNT, maskAt(w, h, px), fadeBottom = true, invert = true)
    }

    /** The finished picture for a look, transparent around the person once the background is cut out. */
    fun look(s: PhotoStyle, w: Int = LOOK_W, h: Int = LOOK_H): ImageBitmap = synchronized(looks) {
        looks.getOrPut("${s.id}@$w") {
            val px = pixels(w, h)
            val inks = if (s == PhotoStyle.ENGRAVING) ENGRAVING_INKS else Inks()
            val out = PhotoStyles.render(s, px, w, h, AMOUNT, inks, maskAt(w, h, px))
            Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
        }
    }

    /** The Man of the Day layers: transparent, with riso ghost plate matching [accent]. */
    fun dayLayers(accent: Int = BrandOrange.toArgb(), w: Int = LOOK_W, h: Int = LOOK_H): ImageBitmap = synchronized(looks) {
        looks.getOrPut("day@$accent@$w") {
            val px = pixels(w, h)
            val out = PhotoStyles.dayLayers(px, w, h, AMOUNT, Inks(accent = accent), maskAt(w, h, px))
            Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
        }
    }

    /**
     * One ink of the two-winner riso print, with its speckle drawn from [seed]: the picture as grain in a
     * single colour, transparent around the person. The faded sides are the ones that sit inside the poster.
     */
    fun inkLayer(ink: Int, seed: Int, fadeLeft: Boolean, fadeRight: Boolean, w: Int = DUO_W, h: Int = DUO_H): ImageBitmap = synchronized(looks) {
        looks.getOrPut("ink$ink/$seed/$fadeLeft/$fadeRight@$w") {
            val px = pixels(w, h)
            val out = PhotoStyles.risoInk(
                px, w, h, AMOUNT, ink, maskAt(w, h, px), seed,
                fadeLeft = if (fadeLeft) 0.14f else 0f, fadeRight = if (fadeRight) 0.14f else 0f, fadeTop = 0.05f,
            )
            Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
        }
    }

    /** The photo at the small size the segmenter wants. */
    fun forCutting(): Bitmap = Bitmap.createScaledBitmap(full, CUT_W, CUT_H, true)

    companion object {
        /** The one knob every look has. Fixed for now; this is what a config value would drive. */
        const val AMOUNT = 0.5f
        const val LOOK_W = 720
        const val LOOK_H = 900
        const val CUT_W = 240
        const val DUO_W = 480
        const val DUO_H = 600
        const val CUT_H = 300
        private val ENGRAVING_INKS = Inks(ink = 0xFF16402F.toInt(), paper = 0xFFEDE8D5.toInt())

        fun from(name: String, doc: AvatarDoc): AvatarArt? = runCatching {
            val bytes = Base64.decode(doc.img, Base64.DEFAULT)
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            AvatarArt(name, doc, bmp.copy(Bitmap.Config.ARGB_8888, false))
        }.getOrNull()
    }
}

/** Everyone's photo, by name. Empty when nobody has uploaded one yet, which leaves the stock portraits alone. */
val LocalAvatars = compositionLocalOf<Map<String, AvatarArt>> { emptyMap() }

/** Turning a picked photo into the small JPEG that gets saved. */
object Avatars {
    /** Everyone is halftone for now. The other looks stay in the code, but nobody can pick them. */
    val LOOK = PhotoStyle.HALFTONE

    /** Photos whose cut-out has been tried this run. */
    val tried = HashSet<Int>()

    private const val SAVE_W = 600
    private const val SAVE_H = 750

    /** The photo as saved, and the subject mask for it (null if the segmenter found nobody or is unavailable). */
    class Prepared(val img: String, val mask: String?)

    /** Base64 JPEG, 4:5, about 60 to 90 KB, plus its mask; null if the picture could not be read. */
    fun prepare(ctx: Context, uri: Uri): Prepared? = runCatching {
        val src = decode(ctx, uri) ?: return null
        // 4:5 crop. If it has to be cut vertically, keep more of the top: faces sit high.
        val want = SAVE_W.toFloat() / SAVE_H
        var cw = src.width; var ch = src.height
        var x0 = 0; var y0 = 0
        if (src.width.toFloat() / src.height > want) { cw = (src.height * want).roundToInt(); x0 = (src.width - cw) / 2 }
        else { ch = (src.width / want).roundToInt(); y0 = ((src.height - ch) * 0.25f).roundToInt() }
        val crop = Bitmap.createBitmap(src, x0, y0, cw.coerceAtMost(src.width - x0), ch.coerceAtMost(src.height - y0))
        val small = Bitmap.createScaledBitmap(crop, SAVE_W, SAVE_H, true)
        val out = ByteArrayOutputStream()
        small.compress(Bitmap.CompressFormat.JPEG, 80, out)
        Prepared(Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP), cutOut(small))
    }.getOrNull()

    /**
     * Who is in the picture: ML Kit subject segmentation (the model downloads through Play services). Runs once, at
     * upload, and the result is saved with the photo, so nobody else's phone needs the model. Blocks, so
     * never call it on the main thread. Null means no usable mask, and the photo is drawn whole as before.
     */
    fun cutOut(photo: Bitmap): String? = runCatching {
        val small = Bitmap.createScaledBitmap(photo, AvatarArt.CUT_W, AvatarArt.CUT_H, true)
        val seg = SubjectSegmentation.getClient(
            SubjectSegmenterOptions.Builder().enableForegroundConfidenceMask().build(),
        )
        try {
            val r = Tasks.await(seg.process(InputImage.fromBitmap(small, 0)))
            val buf = r.foregroundConfidenceMask ?: return@runCatching null
            buf.rewind()
            // the mask comes back at the size of the picture that went in
            val n = small.width * small.height
            if (buf.remaining() < n) return@runCatching null
            val f = FloatArray(n) { buf.get() }
            // nearly nothing, or nearly everything, means it did not find a person to cut out
            val share = f.count { it > 0.5f } / n.toFloat()
            if (share < 0.04f || share > 0.97f) null else Cutout.encode(Cutout.Mask(small.width, small.height, f))
        } finally {
            seg.close()
        }
    }.getOrNull()

    private fun decode(ctx: Context, uri: Uri): Bitmap? {
        val target = 1600
        if (Build.VERSION.SDK_INT >= 28) {
            // ImageDecoder also applies the photo's rotation
            val s = ImageDecoder.createSource(ctx.contentResolver, uri)
            return ImageDecoder.decodeBitmap(s) { dec, info, _ ->
                dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val big = maxOf(info.size.width, info.size.height)
                if (big > target) dec.setTargetSampleSize(big / target)
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val sample = (maxOf(bounds.outWidth, bounds.outHeight) / target).coerceAtLeast(1)
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }
}

/** A look, rendered off the main thread; null while it is being made. */
@Composable
fun rememberLook(a: AvatarArt?, style: PhotoStyle, w: Int = AvatarArt.LOOK_W, h: Int = AvatarArt.LOOK_H): ImageBitmap? =
    produceState<ImageBitmap?>(null, a, style, w) {
        value = if (a == null) null else withContext(Dispatchers.Default) { a.look(style, w, h) }
    }.value

/**
 * The three speckle variants of one ink (playing them in turn makes the grain boil), made off the main
 * thread; null while they are being made.
 */
@Composable
fun rememberInkLayers(a: AvatarArt?, ink: Int, seedBase: Int, fadeLeft: Boolean, fadeRight: Boolean): List<ImageBitmap>? =
    produceState<List<ImageBitmap>?>(null, a, ink) {
        value = if (a == null) null else withContext(Dispatchers.Default) { List(3) { a.inkLayer(ink, seedBase + it, fadeLeft, fadeRight) } }
    }.value

/** The poster layers, rendered off the main thread with the active accent; null while they are being made. */
@Composable
fun rememberDayLayers(a: AvatarArt?): ImageBitmap? {
    val accent = Orange.toArgb()
    return produceState<ImageBitmap?>(null, a, accent) {
        value = if (a == null) null else withContext(Dispatchers.Default) { a.dayLayers(accent) }
    }.value
}

/**
 * Fade the named edges to nothing, over that fraction of the width or height. For the edges of a picture
 * that sit inside the page, where the subject would otherwise be cut off in a straight line. Edges that
 * bleed off the page are left alone.
 */
fun Modifier.feather(left: Float = 0f, top: Float = 0f, right: Float = 0f, bottom: Float = 0f): Modifier =
    this.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val w = size.width; val h = size.height
        if (left > 0f) drawRect(
            Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = 0f, endX = w * left),
            size = Size(w * left, h), blendMode = BlendMode.DstIn,
        )
        if (right > 0f) drawRect(
            Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = w * (1f - right), endX = w),
            topLeft = Offset(w * (1f - right), 0f), size = Size(w * right, h), blendMode = BlendMode.DstIn,
        )
        if (top > 0f) drawRect(
            Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = h * top),
            size = Size(w, h * top), blendMode = BlendMode.DstIn,
        )
        if (bottom > 0f) drawRect(
            Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = h * (1f - bottom), endY = h),
            topLeft = Offset(0f, h * (1f - bottom)), size = Size(w, h * bottom), blendMode = BlendMode.DstIn,
        )
    }

/**
 * Your own look: pick or change the photo, then tap one of the looks, each shown on your own face.
 * The choice is saved the moment you tap it.
 */
@Composable
fun LookSheet(name: String, mine: AvatarArt?, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val chosen = Avatars.LOOK
    val scope = rememberCoroutineScope()

    // A photo uploaded before the background could be cut out gets its mask the first time this opens.
    var cutting by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var signing by remember { mutableStateOf(false) }
    LaunchedEffect(mine?.doc?.img) {
        // once per photo and per run of the app: when the cut-out fails or does not save, trying again only loops
        if (mine != null && !mine.hasMask && Cloud.available(ctx) && Avatars.tried.add(mine.doc.img.hashCode())) {
            cutting = true
            val m = withContext(Dispatchers.Default) { Avatars.cutOut(mine.forCutting()) }
            if (m == null) note = "No person was found to cut out, so the photo shows whole."
            else Cloud.setAvatarMask(name, m) { err -> if (err != null) note = "The cut-out would not save: $err" }
            cutting = false
        }
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true; failed = false
        // decoding a big photo takes a moment, so not on the main thread
        scope.launch(Dispatchers.Default) {
            val p = Avatars.prepare(ctx, uri)
            withContext(Dispatchers.Main) {
                if (p != null && Cloud.available(ctx)) {
                    Cloud.setAvatar(name, p.img, p.mask, chosen) { err ->
                        busy = false
                        note = if (err != null) "The photo would not save: $err" else null
                    }
                } else busy = false
                failed = p == null
            }
        }
    }

    Box(
        Modifier.fillMaxSize().background(Black).pointerInput(Unit) { detectTapGestures { } },
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 18.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                BasicText("YOUR LOOK", style = sans(800, 13.sp, Orange, tracking = 1.sp))
                Pill("DONE", Paper, Black) { onClose() }
            }
            Spacer(Modifier.height(14.dp))
            BasicText(
                if (mine == null) "Pick a photo. It is cut out and set in halftone." else "This is how you show up. Change the photo any time.",
                style = sans(500, 15.sp, Paper.copy(alpha = 0.8f), line = 21.sp),
            )
            Spacer(Modifier.height(18.dp))

            if (mine == null) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(0.8f).clip(RoundedCornerShape(6.dp)).background(Orange).pointerInput(Unit) {
                        detectTapGestures { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    },
                    contentAlignment = Alignment.Center,
                ) { BasicText(if (busy) "…" else "CHOOSE A PHOTO", style = sans(800, 18.sp, Black, tracking = 1.sp)) }
            } else {
                // the big preview
                val big = rememberLook(mine, chosen, SHEET_W, SHEET_H)
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Box(Modifier.aspectRatio(0.8f).clip(RoundedCornerShape(6.dp)).background(Orange)) {
                        if (big != null) Canvas(Modifier.fillMaxSize()) {
                            drawImage(
                                big, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                                filterQuality = FilterQuality.Low,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Pill(if (busy) "SAVING…" else "CHANGE PHOTO", Orange, Black) {
                    if (!busy) pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
            }
            Spacer(Modifier.height(10.dp))
            Pill(if (LocalSignatures.current[name] == null) "ADD A SIGNATURE" else "YOUR SIGNATURE", Paper, Black) { signing = true }
            if (cutting) {
                Spacer(Modifier.height(10.dp))
                BasicText("Cutting out the background.", style = sans(500, 13.sp, Paper.copy(alpha = 0.6f)))
            }
            note?.let {
                Spacer(Modifier.height(10.dp))
                BasicText(it, style = sans(600, 13.sp, Orange))
            }
            if (failed) {
                Spacer(Modifier.height(10.dp))
                BasicText("That one would not open. Try another photo.", style = sans(600, 13.sp, Orange))
            }
        }
        if (signing) SignatureSheet(name, LocalSignatures.current[name]) { signing = false }
    }
}

private const val SHEET_W = 360
private const val SHEET_H = 450

/** Inline action button matching its group in height (44dp) with crisp frosted hairline border. */
@Composable
fun Pill(label: String, fill: Color, ink: Color, modifier: Modifier = Modifier, onTap: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val isAccent = fill == Orange
    val bg = if (isAccent) Black.copy(alpha = 0.72f) else fill.copy(alpha = 0.88f)
    val fg = if (isAccent) Paper else ink
    val edge = if (isAccent) Orange.copy(alpha = 0.85f) else Black.copy(alpha = 0.18f)
    Box(
        modifier
            .height(44.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(1.dp, edge, RoundedCornerShape(50))
            .pointerInput(Unit) { detectTapGestures { haptic.performHapticFeedback(Hx.tick); onTap() } }
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(label, style = sans(800, 11.sp, fg, tracking = 1.1.sp), maxLines = 1, softWrap = false)
    }
}
