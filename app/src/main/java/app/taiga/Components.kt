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
import androidx.compose.foundation.layout.Arrangement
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

/** Shared height and bottom clearance for all floating chrome buttons (matches FloatingIndex). */
val FloatHeight = 56.dp
val FloatBottom = 16.dp

/**
 * Back: a 56dp frosted circular button with real backdrop blur.
 * Registers a placeholder inside the blurred tree so BackHost draws it cleanly above the haze source.
 */
@Composable
fun BackPill(onBack: () -> Unit, modifier: Modifier = Modifier, tag: String = "") {
    val hosted = LocalView.current === BackSlots.root
    val slot = remember { BackSlot(tag) }
    slot.back = onBack
    DisposableEffect(hosted) {
        if (hosted) BackSlots.stack.add(slot)
        onDispose { BackSlots.stack.remove(slot) }
    }
    var spot by remember { mutableStateOf<LayoutCoordinates?>(null) }
    LaunchedEffect(spot) {
        repeat(90) { withFrameNanos { }; spot?.takeIf { it.isAttached }?.let { slot.at = it.positionInRoot() } }
    }
    Box(modifier.navigationBarsPadding().padding(start = 18.dp, bottom = FloatBottom)) {
        if (hosted) Spacer(Modifier.size(FloatHeight).onGloballyPositioned { spot = it; slot.at = it.positionInRoot() })
        else BackButton(onBack, null)
    }
}

class BackSlot(val tag: String = "") {
    var at by mutableStateOf<Offset?>(null)
    var back: () -> Unit = {}
}

class FloatSlot(val tag: String) {
    var at by mutableStateOf<Offset?>(null)
    var label by mutableStateOf("")
    var accent by mutableStateOf(false)
    var onTap: () -> Unit = {}
}

object BackSlots {
    var root: View? = null
    val stack = mutableStateListOf<BackSlot>()
    val extras = mutableStateListOf<FloatSlot>()
}

/** Draws the Back button and any matching frosted floating pills of the topmost page. */
@Composable
fun BackHost(haze: HazeState) {
    val slot = BackSlots.stack.lastOrNull() ?: return
    val at = slot.at
    if (at != null) {
        BackButton({ slot.back() }, haze, Modifier.offset { IntOffset(at.x.roundToInt(), at.y.roundToInt()) })
    }
    if (slot.tag.isNotEmpty()) {
        BackSlots.extras.filter { it.tag == slot.tag }.forEach { ex ->
            val pos = ex.at ?: return@forEach
            FrostedPillBody(
                label = ex.label,
                accent = ex.accent,
                haze = haze,
                onTap = { ex.onTap() },
                modifier = Modifier.offset { IntOffset(pos.x.roundToInt(), pos.y.roundToInt()) },
            )
        }
    }
}

@Composable
private fun BackButton(onBack: () -> Unit, haze: HazeState?, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    val back by rememberUpdatedState(onBack)
    var down by remember { mutableStateOf(false) }
    val sc by animateFloatAsState(if (down) 0.92f else 1f, spring(stiffness = Spring.StiffnessMedium), label = "back")
    val style = remember { HazeBlurStyle { blurRadius(22.dp) } }
    Box(
        modifier.size(FloatHeight)
            .graphicsLayer { scaleX = sc; scaleY = sc; shape = RoundedCornerShape(50); clip = true }
            .then(if (haze != null) Modifier.hazeBlur(input = HazeInput.Backdrop(haze), style = style) else Modifier)
            .background(if (down) Orange else Black.copy(alpha = if (haze != null) 0.44f else 0.72f))
            .border(1.dp, Paper.copy(alpha = 0.34f), RoundedCornerShape(50))
            .pointerInput(Unit) {
                detectTapGestures(onPress = { down = true; tryAwaitRelease(); down = false }) {
                    haptic.performHapticFeedback(Hx.tick)
                    back()
                }
            },
        contentAlignment = Alignment.Center,
    ) { Arrow(Dir.W, 24.dp, if (down) OnAccent else Paper) }
}

/**
 * Floating frosted pill matching BackPill's exact 56dp height and bottom clearance.
 * Uses real Haze backdrop blur when [tag] matches the topmost [BackPill]'s tag.
 */
@Composable
fun FloatPill(
    label: String,
    accent: Boolean = false,
    tag: String = "",
    modifier: Modifier = Modifier,
    onTap: () -> Unit,
) {
    val hosted = LocalView.current === BackSlots.root && tag.isNotEmpty()
    val slot = remember(tag) { FloatSlot(tag) }
    slot.label = label
    slot.accent = accent
    slot.onTap = onTap
    DisposableEffect(hosted, tag) {
        if (hosted) BackSlots.extras.add(slot)
        onDispose { BackSlots.extras.remove(slot) }
    }
    var spot by remember { mutableStateOf<LayoutCoordinates?>(null) }
    LaunchedEffect(spot, label) {
        repeat(90) { withFrameNanos { }; spot?.takeIf { it.isAttached }?.let { slot.at = it.positionInRoot() } }
    }
    if (hosted) {
        // Measure the exact pill box invisibly so BackHost places the blurred pill identically.
        Box(
            modifier.height(FloatHeight).onGloballyPositioned { spot = it; slot.at = it.positionInRoot() }
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (accent) Spacer(Modifier.size(7.dp))
                BasicText(
                    label,
                    style = sans(800, 12.sp, Color.Transparent, tracking = 1.2.sp),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    } else {
        FrostedPillBody(label, accent, haze = null, onTap = onTap, modifier = modifier)
    }
}

@Composable
private fun FrostedPillBody(
    label: String,
    accent: Boolean,
    haze: HazeState?,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val tap by rememberUpdatedState(onTap)
    var down by remember { mutableStateOf(false) }
    val sc by animateFloatAsState(if (down) 0.95f else 1f, spring(stiffness = Spring.StiffnessMedium), label = "pill")
    val style = remember { HazeBlurStyle { blurRadius(22.dp) } }
    val fill = when {
        down -> Orange
        haze != null -> Black.copy(alpha = 0.48f)
        else -> Black.copy(alpha = 0.76f)
    }
    val edge = if (accent && !down) Orange.copy(alpha = 0.85f) else Paper.copy(alpha = 0.34f)
    val ink = if (down) OnAccent else Paper
    Row(
        modifier
            .height(FloatHeight)
            .graphicsLayer { scaleX = sc; scaleY = sc; shape = RoundedCornerShape(50); clip = true }
            .then(if (haze != null) Modifier.hazeBlur(input = HazeInput.Backdrop(haze), style = style) else Modifier)
            .background(fill)
            .border(1.dp, edge, RoundedCornerShape(50))
            .pointerInput(Unit) {
                detectTapGestures(onPress = { down = true; tryAwaitRelease(); down = false }) {
                    haptic.performHapticFeedback(Hx.tick)
                    tap()
                }
            }
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (accent) {
            Box(Modifier.size(7.dp).background(if (down) OnAccent else Orange))
        }
        BasicText(
            label,
            style = sans(800, 12.sp, ink, tracking = 1.2.sp).copy(
                lineHeight = 12.sp,
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
            ),
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * Log: matches BackPill's exact 56dp height and frosted glass treatment with an accent marker,
 * so it stays legible even when an accent-coloured section scrolls behind it.
 */
@Composable
fun LogPill(onLog: () -> Unit, modifier: Modifier = Modifier, tag: String = "") {
    Box(modifier.navigationBarsPadding().padding(end = 18.dp, bottom = FloatBottom)) {
        FloatPill("+ LOG", accent = true, tag = tag, onTap = onLog)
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
