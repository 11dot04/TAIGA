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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/** What is saved for one person: the photo (a small JPEG, base64) and the look they picked. */
class AvatarDoc(val img: String, val style: PhotoStyle, val at: Long)

/**
 * One person's photo, decoded once and kept. Looks are made from it on demand and remembered, so
 * switching back to one you have already seen is instant.
 */
class AvatarArt(val name: String, val doc: AvatarDoc, private val full: Bitmap) {
    /** The look picked now. Observable, so the picture changes the moment it is chosen. */
    var style by mutableStateOf(doc.style)
    private val looks = HashMap<String, ImageBitmap>()

    private fun pixels(w: Int, h: Int): IntArray {
        val b = if (full.width == w && full.height == h) full else Bitmap.createScaledBitmap(full, w, h, true)
        return IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }
    }

    /** Dots for the profile hero when the look is halftone, in the same 400 x 500 space as the stock portraits. */
    val heroDots: FloatArray by lazy { PhotoStyles.dotsFor(pixels(Art.PW.toInt(), Art.PH.toInt()), Art.PW.toInt(), Art.PH.toInt(), AMOUNT) }

    /** The finished picture for a look. Do not call on the main thread for the big size. */
    fun look(s: PhotoStyle, w: Int = LOOK_W, h: Int = LOOK_H): ImageBitmap = synchronized(looks) {
        looks.getOrPut("${s.id}@$w") {
            val px = pixels(w, h)
            val inks = if (s == PhotoStyle.ENGRAVING) ENGRAVING_INKS else Inks()
            val out = PhotoStyles.render(s, px, w, h, AMOUNT, inks)
            Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
        }
    }

    /** The Man of the Day layers: transparent, to sit on the poster's own paper and orange block. */
    fun dayLayers(w: Int = LOOK_W, h: Int = LOOK_H): ImageBitmap = synchronized(looks) {
        looks.getOrPut("day@$w") {
            val out = PhotoStyles.dayLayers(pixels(w, h), w, h, AMOUNT)
            Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
        }
    }

    companion object {
        /** The one knob every look has. Fixed for now; this is what a config value would drive. */
        const val AMOUNT = 0.5f
        const val LOOK_W = 720
        const val LOOK_H = 900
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
    private const val SAVE_W = 600
    private const val SAVE_H = 750

    /** Base64 JPEG, 4:5, about 60 to 90 KB, or null if the picture could not be read. */
    fun prepare(ctx: Context, uri: Uri): String? = runCatching {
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
        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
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

/** The poster layers, rendered off the main thread; null while they are being made. */
@Composable
fun rememberDayLayers(a: AvatarArt?): ImageBitmap? =
    produceState<ImageBitmap?>(null, a) {
        value = if (a == null) null else withContext(Dispatchers.Default) { a.dayLayers() }
    }.value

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
    var chosen by remember(mine) { mutableStateOf(mine?.style ?: PhotoStyle.HALFTONE) }
    val scope = rememberCoroutineScope()

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true; failed = false
        // decoding a big photo takes a moment, so not on the main thread
        scope.launch(Dispatchers.Default) {
            val b64 = Avatars.prepare(ctx, uri)
            withContext(Dispatchers.Main) {
                if (b64 != null && Cloud.available(ctx)) Cloud.setAvatar(name, b64, chosen)
                busy = false
                failed = b64 == null
            }
        }
    }

    Box(
        Modifier.fillMaxSize().background(Black.copy(alpha = 0.96f)).pointerInput(Unit) { detectTapGestures { } },
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 18.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                BasicText("YOUR LOOK", style = sans(800, 13.sp, Orange, tracking = 1.sp))
                Pill("DONE", Paper, Black) { onClose() }
            }
            Spacer(Modifier.height(14.dp))
            BasicText(
                if (mine == null) "Pick a photo and every look below is made from it." else "Tap a look. It is saved as you tap.",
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
                val big = rememberLook(mine, chosen, 360, 450)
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
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PhotoStyle.entries.forEach { s ->
                        val thumb = rememberLook(mine, s, 120, 150)
                        val on = s == chosen
                        Column(
                            Modifier.pointerInput(s, mine) {
                                detectTapGestures {
                                    haptic.performHapticFeedback(Hx.tick)
                                    chosen = s
                                    if (Cloud.available(ctx)) Cloud.setAvatarStyle(name, s)
                                }
                            },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                Modifier.width(78.dp).aspectRatio(0.8f).clip(RoundedCornerShape(4.dp)).background(Orange)
                                    .border(if (on) 3.dp else 0.dp, if (on) Paper else Color.Transparent, RoundedCornerShape(4.dp)),
                            ) {
                                if (thumb != null) Canvas(Modifier.fillMaxSize()) {
                                    drawImage(thumb, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.Low)
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            BasicText(s.label.uppercase(), style = sans(if (on) 800 else 600, 10.sp, if (on) Paper else Paper.copy(alpha = 0.6f), tracking = 0.6.sp))
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Pill(if (busy) "SAVING…" else "CHANGE PHOTO", Orange, Black) {
                    if (!busy) pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
            }
            if (failed) {
                Spacer(Modifier.height(10.dp))
                BasicText("That one would not open. Try another photo.", style = sans(600, 13.sp, Orange))
            }
        }
    }
}

/** Small rounded button, same family as the back pill. */
@Composable
fun Pill(label: String, fill: Color, ink: Color, modifier: Modifier = Modifier, onTap: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Box(
        modifier.clip(RoundedCornerShape(50)).background(fill)
            .pointerInput(Unit) { detectTapGestures { haptic.performHapticFeedback(Hx.tick); onTap() } }
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) { BasicText(label, style = sans(800, 12.sp, ink, tracking = 1.sp)) }
}
