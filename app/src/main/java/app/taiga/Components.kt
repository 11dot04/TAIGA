package app.taiga

import kotlin.math.roundToInt
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView
import android.view.View
import androidx.compose.foundation.border
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.composed
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.draw.clip
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Back: a rounded paper pill with the arrow drawn so it
 * sits on the label's centre line. It flips to orange while pressed.
 */
@Composable
fun BackPill(onBack: () -> Unit, modifier: Modifier = Modifier) {
    // A blur cannot sample the layer it sits in, so here we only hold the place and BackHost draws the
    // button above. Inside a dialog (another window) it draws itself, without the blur.
    val hosted = LocalView.current === BackSlots.root
    val slot = remember { BackSlot() }
    slot.back = onBack
    DisposableEffect(hosted) {
        if (hosted) BackSlots.stack.add(slot)
        onDispose { BackSlots.stack.remove(slot) }
    }
    var spot by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // pages scale in, which moves us without a new layout, so keep looking for a moment
    LaunchedEffect(spot) {
        repeat(90) { withFrameNanos { }; spot?.takeIf { it.isAttached }?.let { slot.at = it.positionInRoot() } }
    }
    Box(modifier.navigationBarsPadding().padding(start = 18.dp, bottom = 16.dp)) {
        if (hosted) Spacer(Modifier.size(56.dp).onGloballyPositioned { spot = it; slot.at = it.positionInRoot() })
        else BackButton(onBack, null)
    }
}

class BackSlot {
    var at by mutableStateOf<Offset?>(null)
    var back: () -> Unit = {}
}

object BackSlots {
    var root: View? = null
    val stack = mutableStateListOf<BackSlot>()
}

/** Draws the Back button of whichever page is on top. */
@Composable
fun BackHost(haze: HazeState) {
    val slot = BackSlots.stack.lastOrNull() ?: return
    val at = slot.at ?: return
    BackButton({ slot.back() }, haze, Modifier.offset { IntOffset(at.x.roundToInt(), at.y.roundToInt()) })
}

@Composable
private fun BackButton(onBack: () -> Unit, haze: HazeState?, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    val back by rememberUpdatedState(onBack)
    var down by remember { mutableStateOf(false) }
    val sc by animateFloatAsState(if (down) 0.9f else 1f, spring(stiffness = Spring.StiffnessMedium), label = "back")
    val style = remember { HazeBlurStyle { blurRadius(22.dp) } }
    Box(
        modifier.size(56.dp)
            .graphicsLayer { scaleX = sc; scaleY = sc; shape = RoundedCornerShape(50); clip = true }
            .then(if (haze != null) Modifier.hazeBlur(input = HazeInput.Backdrop(haze), style = style) else Modifier)
            .background(if (down) Orange else Black.copy(alpha = if (haze != null) 0.38f else 0.7f))
            .border(1.dp, Paper.copy(alpha = 0.3f), RoundedCornerShape(50))
            .pointerInput(Unit) {
                detectTapGestures(onPress = { down = true; tryAwaitRelease(); down = false }) {
                    haptic.performHapticFeedback(Hx.tick)
                    back()
                }
            },
        contentAlignment = Alignment.Center,
    ) { Arrow(Dir.W, 26.dp, Paper) }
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

/**
 * What the status-bar fade of the page in front wants written in its top row. The row itself is
 * drawn by [TopChromeRow] above the edge blur, so the title and the way back to the top stay sharp.
 */
class TopEntry {
    var title by mutableStateOf("")
    var k by mutableFloatStateOf(0f)
    var onTop: () -> Unit = {}
}

object TopChrome { val stack = mutableStateListOf<TopEntry>() }

/** Draws the title and TOP of the frontmost page's fade. Put it after the edge blur, in the root Box. */
@Composable
fun BoxScope.TopChromeRow() {
    val e = TopChrome.stack.lastOrNull() ?: return
    if (e.k <= 0.01f) return
    Row(
        Modifier.align(Alignment.TopStart).fillMaxWidth().statusBarsPadding().height(34.dp).graphicsLayer { alpha = e.k }
            .padding(horizontal = 18.dp)
            .pointerInput(e) { detectTapGestures { e.onTop() } },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(e.title, style = sans(800, 11.sp, Paper, tracking = 1.4.sp))
        Spacer(Modifier.weight(1f))
        ArrowLabel("TOP", Dir.N, sans(700, 10.sp, Paper.copy(alpha = 0.6f), tracking = 1.2.sp), Paper.copy(alpha = 0.6f), 20.dp)
    }
}

/**
 * For a page whose sections scroll up under the status bar. At the very top it does nothing (dark
 * icons on the page's own colour). Once content starts to pass under the status bar, a black bar
 * (with a short soft edge, so it never smears over a bright section) comes in behind the icons (so they stay readable over any section colour), carrying a small
 * title and a tap-to-top. Put it after the scrolling content, inside the same Box.
 */
@Composable
fun StatusBarFade(scroll: ScrollState, title: String, active: Boolean = true) {
    val density = LocalDensity.current
    val statusPx = WindowInsets.statusBars.getTop(density).toFloat()
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val ramp = with(density) { 90.dp.toPx() }
    val k by remember { derivedStateOf { ((scroll.value - statusPx * 0.9f) / ramp).coerceIn(0f, 1f) } }
    val entry = remember { TopEntry() }
    DisposableEffect(active) {
        if (active) TopChrome.stack.add(entry)
        onDispose { TopChrome.stack.remove(entry) }
    }
    SideEffect {
        entry.title = title
        entry.k = k
        entry.onTop = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            scope.launch { scroll.animateScrollTo(0) }
        }
    }
    if (k > 0.01f) {
        val statusDp = with(density) { statusPx.toDp() }
        val solid = (statusDp + 34.dp).value / (statusDp + 46.dp).value
        Box(
            Modifier
                .fillMaxWidth()
                .height(statusDp + 46.dp)
                .graphicsLayer { alpha = k }
                .background(Brush.verticalGradient(0f to Black.copy(alpha = 0.97f), solid to Black.copy(alpha = 0.97f), 1f to Color.Transparent)),
        ) {
        }
    }
}


/** A tap with the app's feel: a small squeeze while the finger is down and a light tick on release. Put it first in the chain so the background squeezes too. */
fun Modifier.press(key: Any? = Unit, onTap: () -> Unit): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    val tap = rememberUpdatedState(onTap)
    var down by remember { mutableStateOf(false) }
    val sc by animateFloatAsState(if (down) 0.96f else 1f, spring(stiffness = Spring.StiffnessMedium), label = "press")
    this
        .graphicsLayer { scaleX = sc; scaleY = sc }
        .pointerInput(key) {
            detectTapGestures(onPress = { down = true; tryAwaitRelease(); down = false }) {
                haptic.performHapticFeedback(Hx.tick)
                tap.value()
            }
        }
}
