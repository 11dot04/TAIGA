package app.taiga

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A row that never cuts an item off. Like the Material multi-browse carousel, the items on show
 * are large, large, medium, small and they shrink as they leave; the position t (0..count-1) is
 * dragged, then snaps to a whole item.
 */
@Composable
fun BrowseStrip(count: Int, height: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier, content: @Composable (Int) -> Unit) {
    val t = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val maxT = (count - 1).coerceAtLeast(0).toFloat()
    fun settle() = scope.launch {
        val to = t.value.roundToInt().toFloat().coerceIn(0f, maxT)
        if (to != t.value) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        t.animateTo(to, spring(stiffness = Spring.StiffnessMediumLow))
    }
    Layout(
        content = { for (i in 0 until count) Box(Modifier.clipToBounds()) { content(i) } },
        modifier = modifier.fillMaxWidth().height(height).pointerInput(count) {
            val pitch = size.width * 0.28f
            detectHorizontalDragGestures(onDragEnd = { settle() }, onDragCancel = { settle() }) { change, dx ->
                change.consume()
                scope.launch { t.snapTo((t.value - dx / pitch).coerceIn(0f, maxT)) }
            }
        },
    ) { measurables, constraints ->
        val w = constraints.maxWidth.toFloat()
        val big = 0.30f * w; val mid = 0.21f * w; val small = 0.12f * w; val gap = 0.0233f * w
        fun lerp(a: Float, b: Float, f: Float) = a + (b - a) * f
        fun widthAt(d: Float): Float = when {
            d <= -1f -> 0f
            d <= 0f -> big * (d + 1f)
            d <= 1f -> big
            d <= 2f -> lerp(big, mid, d - 1f)
            d <= 3f -> lerp(mid, small, d - 2f)
            d <= 4f -> lerp(small, 0f, d - 3f)
            else -> 0f
        }
        val tt = t.value
        val placed = measurables.mapIndexed { i, m ->
            val wi = widthAt(i - tt).roundToInt().coerceAtLeast(0)
            m.measure(Constraints.fixed(wi, constraints.maxHeight)) to wi
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            var x = 0f
            placed.forEach { (p, wi) ->
                if (wi > 0) {
                    p.placeRelative(x.roundToInt(), 0)
                    x += wi + gap * (wi / small).coerceAtMost(1f)
                }
            }
        }
    }
}

/**
 * Hold a game on the Games screen: the page goes pure black and the game's page sits in the middle
 * as a card, the neighbours peeking either side. Swipe to switch game, tap a card to open it,
 * tap the black or press back to leave. The cards are the real pages, drawn at full size and
 * scaled down, so they stay faithful.
 */
@Composable
fun GameDeck(start: String, who: String?, matches: List<LoggedMatch> = emptyList(), onOpen: (String) -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    StatusIcons(dark = false)
    val keys = remember { GAMES.map { it.key } }
    val pager = rememberPagerState(initialPage = keys.indexOf(start).coerceAtLeast(0)) { keys.size }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }.drop(1).collect { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    }
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 260f)) }
    val shape = RoundedCornerShape(30.dp)
    // Tapping a card does not jump: the card itself grows to fill the screen, its corners
    // squaring off, the other cards and the labels fading, and only then is the page opened.
    var opening by remember { mutableStateOf<String?>(null) }
    val expand = remember { Animatable(0f) }
    LaunchedEffect(opening) {
        val o = opening
        if (o != null) {
            expand.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
            onOpen(o)
        }
    }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = appear.value.coerceIn(0f, 1f)))
            .pointerInput(Unit) { detectTapGestures { if (opening == null) onClose() } },
    ) {
        val sw = maxWidth
        val sh = maxHeight
        val padH = 44.dp
        val k = (sw - padH * 2).value / sw.value
        BasicText(
            "HOLD · SWIPE · TAP TO OPEN",
            Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 18.dp).graphicsLayer { alpha = 1f - expand.value },
            style = sans(700, 11.sp, Paper.copy(alpha = 0.6f), tracking = 1.4.sp),
        )
        HorizontalPager(
            pager, Modifier.align(Alignment.Center).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = padH), pageSpacing = 14.dp,
            userScrollEnabled = opening == null,
        ) { page ->
            val off = (abs(pager.currentPage - page + pager.currentPageOffsetFraction)).coerceIn(0f, 1f)
            val mine = opening == keys[page]
            Box(
                Modifier.fillMaxWidth().aspectRatio(sw.value / sh.value)
                    .graphicsLayer {
                        val e = expand.value
                        val s = (1f - 0.07f * off) * (1.12f - 0.12f * appear.value) * (if (mine) 1f + (1f / k - 1f) * e else 1f)
                        scaleX = s; scaleY = s
                        alpha = (1f - 0.45f * off) * appear.value * (if (opening != null && !mine) 1f - e else 1f)
                        this.shape = RoundedCornerShape((30f * (if (mine) 1f - e else 1f)).dp)
                        clip = true
                    }
                    .border(1.dp, Paper.copy(alpha = 0.22f * (1f - expand.value)), shape).background(Black),
            ) {
                Box(Modifier.requiredSize(sw, sh).graphicsLayer { scaleX = k; scaleY = k }) {
                    GameBody(keys[page], who, scrollable = false, matches = matches)
                }
                // the cards are for looking at: this layer takes the touches and turns a tap into "open"
                Box(Modifier.matchParentSize().pointerInput(page) { detectTapGestures { if (opening == null) opening = keys[page] } })
            }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 36.dp).graphicsLayer { alpha = 1f - expand.value },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicText(
                GAMES[pager.currentPage].name.uppercase(),
                style = sans(800, 26.sp, Paper, tracking = (-0.8).sp),
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                keys.indices.forEach { i ->
                    Spacer(Modifier.width(if (i == pager.currentPage) 22.dp else 6.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(if (i == pager.currentPage) Orange else Paper.copy(alpha = 0.3f)))
                }
            }
        }
    }
}

/** A wipe that carries the game's name across the screen and uncovers the page behind it. */
@Composable
fun WipeCurtain(title: String) {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(640, easing = FastOutSlowInEasing)) }
    val measurer = rememberTextMeasurer()
    if (p.value < 1f) {
        Canvas(Modifier.fillMaxSize()) {
            val v = p.value
            val left = if (v < 0.5f) 0f else (v - 0.5f) * 2f
            val right = if (v < 0.5f) v * 2f else 1f
            val fs = (size.width * 0.92f / (title.length * 0.62f)).coerceAtMost(size.width * 0.3f)
            val lay = measurer.measure(
                title.uppercase(), sans(800, fs.toSp(), Black, tracking = (-0.05f * fs).toSp()),
                softWrap = false, maxLines = 1,
            )
            clipRect(left * size.width, 0f, right * size.width, size.height) {
                drawRect(Orange)
                drawText(lay, topLeft = Offset((size.width - lay.size.width) / 2f, (size.height - lay.size.height) / 2f))
            }
        }
    }
}
