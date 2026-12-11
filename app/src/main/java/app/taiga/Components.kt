package app.taiga

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.graphics.Brush
import android.app.Activity
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/**
 * Back: a rounded paper pill with the arrow drawn so it
 * sits on the label's centre line. It flips to orange while pressed.
 */
@Composable
fun BackPill(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    var down by remember { mutableStateOf(false) }
    val sc by animateFloatAsState(if (down) 0.95f else 1f, spring(stiffness = Spring.StiffnessMedium), label = "back")
    Box(modifier.navigationBarsPadding().padding(start = 18.dp, bottom = 18.dp)) {
        Row(
            Modifier
                .graphicsLayer { scaleX = sc; scaleY = sc; transformOrigin = TransformOrigin(0f, 0.5f) }
                .clip(RoundedCornerShape(50))
                .background(if (down) Orange else Paper)
                .pointerInput(Unit) {
                    detectTapGestures(onPress = { down = true; tryAwaitRelease(); down = false }) {
                        haptic.performHapticFeedback(Hx.tick)
                        onBack()
                    }
                }
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Arrow(Dir.W, 26.dp, Black)
            Spacer(Modifier.width(6.dp))
            BasicText(
                "BACK",
                style = sans(800, 12.sp, Black, tracking = 1.6.sp).copy(
                    lineHeight = 12.sp,
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
                ),
            )
        }
    }
}

/**
 * Log: the same pill as BACK (same height, padding and type), in orange, on the opposite corner.
 * It turns paper while pressed.
 */
@Composable
fun LogPill(onLog: () -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    var down by remember { mutableStateOf(false) }
    val sc by animateFloatAsState(if (down) 0.95f else 1f, spring(stiffness = Spring.StiffnessMedium), label = "log")
    Box(modifier.navigationBarsPadding().padding(end = 18.dp, bottom = 18.dp)) {
        Row(
            Modifier
                .graphicsLayer { scaleX = sc; scaleY = sc; transformOrigin = TransformOrigin(1f, 0.5f) }
                .clip(RoundedCornerShape(50))
                .background(if (down) Paper else Orange)
                .pointerInput(Unit) {
                    detectTapGestures(onPress = { down = true; tryAwaitRelease(); down = false }) {
                        haptic.performHapticFeedback(Hx.tick)
                        onLog()
                    }
                }
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // BACK's arrow is 26dp tall: this box keeps the two pills exactly level and equal in height
            Box(Modifier.height(26.dp), contentAlignment = Alignment.Center) {
                BasicText(
                    "+ LOG",
                    style = sans(800, 12.sp, Black, tracking = 1.6.sp).copy(
                        lineHeight = 12.sp,
                        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
                    ),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/** Dark status-bar icons (for light backgrounds) while this is composed with dark = true. */
@Composable
fun StatusIcons(dark: Boolean) {
    val view = LocalView.current
    DisposableEffect(dark) {
        var ctx = view.context
        while (ctx is android.content.ContextWrapper && ctx !is Activity) ctx = ctx.baseContext
        val window = (ctx as? Activity)?.window
        if (window != null) WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = dark
        onDispose {
            if (window != null) WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = false
        }
    }
}

/**
 * For a page whose sections scroll up under the status bar. At the very top it does nothing (dark
 * icons on the page's own colour). Once content starts to pass under the status bar, a black fade
 * comes in behind the icons (so they stay readable over any section colour), carrying a small
 * title and a tap-to-top. Put it after the scrolling content, inside the same Box.
 */
@Composable
fun StatusBarFade(scroll: ScrollState, title: String, active: Boolean = true) {
    val density = LocalDensity.current
    val statusPx = WindowInsets.statusBars.getTop(density).toFloat()
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val atTop by remember { derivedStateOf { scroll.value < statusPx * 0.9f } }
    val ramp = with(density) { 90.dp.toPx() }
    val k by remember { derivedStateOf { ((scroll.value - statusPx * 0.9f) / ramp).coerceIn(0f, 1f) } }
    StatusIcons(dark = atTop && active)
    if (k > 0.01f) {
        val statusDp = with(density) { statusPx.toDp() }
        val solid = (statusDp + 34.dp).value / (statusDp + 70.dp).value
        Box(
            Modifier
                .fillMaxWidth()
                .height(statusDp + 70.dp)
                .graphicsLayer { alpha = k }
                .background(Brush.verticalGradient(0f to Black.copy(alpha = 0.95f), solid to Black.copy(alpha = 0.88f), 1f to Color.Transparent)),
        ) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().height(34.dp).padding(horizontal = 18.dp)
                    .pointerInput(Unit) {
                        detectTapGestures {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            scope.launch { scroll.animateScrollTo(0) }
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(title, style = sans(800, 11.sp, Paper, tracking = 1.4.sp))
                Spacer(Modifier.weight(1f))
                ArrowLabel("TOP", Dir.N, sans(700, 10.sp, Paper.copy(alpha = 0.6f), tracking = 1.2.sp), Paper.copy(alpha = 0.6f), 20.dp)
            }
        }
    }
}
