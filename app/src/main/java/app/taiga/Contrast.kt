package app.taiga

import android.app.Activity
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/*
 * Contrast by looking. Instead of each screen saying whether it is light or dark, we read back a
 * few pixels of what is actually on screen, so it stays right while sections scroll past.
 */

/** Black reads better than white on anything brighter than this (WCAG relative luminance). */
private const val INK_FLIP = 0.179f

/** The window this composable is drawn in: the dialog's own inside a Dialog, else the activity's. */
@Composable
private fun currentWindow(): Window? {
    val view = LocalView.current
    return remember(view) {
        (view.parent as? DialogWindowProvider)?.window ?: run {
            var ctx = view.context
            while (ctx is ContextWrapper && ctx !is Activity) ctx = ctx.baseContext
            (ctx as? Activity)?.window
        }
    }
}

/** Share of light pixels in [rect], shrunk into [into]; null if the window cannot be read yet. */
private suspend fun Window.lightShare(rect: Rect, into: Bitmap): Float? {
    val clipped = Rect(rect)
    if (!clipped.intersect(0, 0, decorView.width, decorView.height)) return null
    val ok = suspendCancellableCoroutine { cont ->
        try {
            PixelCopy.request(this, clipped, into, { cont.resume(it == PixelCopy.SUCCESS) }, Handler(Looper.getMainLooper()))
        } catch (e: IllegalArgumentException) {
            cont.resume(false) // no surface yet
        }
    }
    if (!ok) return null
    val px = IntArray(into.width * into.height)
    into.getPixels(px, 0, into.width, 0, 0, into.width, into.height)
    return px.count { Color(it).luminance() > INK_FLIP }.toFloat() / px.size
}

/**
 * True while most of what lies in [regions] is light. It takes a clear majority to change, so it
 * does not flicker when an edge is passing through.
 */
@Composable
private fun rememberLight(window: Window?, initial: Boolean, regions: (Window) -> List<Rect>): State<Boolean> {
    val light = remember { mutableStateOf(initial) }
    val latest = rememberUpdatedState(regions)
    LaunchedEffect(window) {
        if (window == null) return@LaunchedEffect
        val bmp = Bitmap.createBitmap(32, 8, Bitmap.Config.ARGB_8888)
        while (true) {
            withFrameNanos { } // waits here while the app is in the background
            val shares = latest.value(window).mapNotNull { window.lightShare(it, bmp) }
            if (shares.isNotEmpty()) {
                val share = shares.average()
                if (share > 0.55) light.value = true else if (share < 0.45) light.value = false
            }
            delay(120)
        }
    }
    return light
}

/** Is what surrounds this pill light? Reads just above it and just past its right-hand end. */
@Composable
fun rememberLightAround(bounds: () -> Rect?): State<Boolean> = rememberLight(currentWindow(), initial = false) {
    val b = bounds() ?: return@rememberLight emptyList()
    val edge = b.height() / 4
    listOf(Rect(b.left, b.top - edge, b.right, b.top), Rect(b.right, b.top, b.right + edge, b.bottom))
}

/**
 * Keeps the status-bar icons readable over whatever is behind them: dark on light, light on dark.
 * Put it once in every window (the app, and each full-screen dialog). Android gives all the icons
 * one colour, so this goes by the two ends, where the icons sit.
 */
@Composable
fun AutoStatusIcons() {
    val window = currentWindow()
    val light = rememberLight(window, initial = false) { w ->
        val h = ViewCompat.getRootWindowInsets(w.decorView)?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: 0
        val width = w.decorView.width
        if (h <= 0 || width <= 0) emptyList()
        else listOf(Rect(0, 0, width * 35 / 100, h), Rect(width * 65 / 100, 0, width, h))
    }
    val view = LocalView.current
    LaunchedEffect(window, light.value) {
        if (window != null) WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = light.value
    }
}
