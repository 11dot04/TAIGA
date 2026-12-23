package app.taiga

import androidx.compose.ui.draw.drawWithContent
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.animation.core.animate
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.flow.drop
import kotlin.math.abs
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max

/**
 * Home. A black leading screen with the TAIGA wordmark and four silhouettes at the foot of it.
 * Scrolling carries the wordmark up until it docks as the header (the silhouettes fade out on the way).
 */
@Composable
fun HomeScreen(
    sil: Sil,
    seen: Set<String>,
    onProfile: (String, Offset) -> Unit,
    onStory: (String) -> Unit,
    onWho: () -> Unit,
    onPitch: (String) -> Unit,
    onForReal: () -> Unit,
    onAbout: () -> Unit = {},
    onPlaylist: () -> Unit = {},
    onH2H: () -> Unit = {},
    onPlay: () -> Unit = {},
    wins: Map<String, Int> = emptyMap(),
    who: String? = null,
    verified: Boolean = false,
    places: Map<String, Place> = emptyMap(),
    walkie: Map<String, VoiceDrop> = emptyMap(),
    nowPlaying: Map<String, NowPlaying> = emptyMap(),
    statuses: Map<String, Pair<String, Long>> = emptyMap(),
    onWalkie: () -> Unit = {},
    onVinyl: () -> Unit = {},
    onCountdown: () -> Unit = {},
) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    var selected by remember { mutableStateOf<String?>(null) }

    BoxWithConstraints(Modifier.fillMaxSize().background(StageBg)) {
        val maxW = maxWidth
        val maxH = maxHeight
        val wPx = with(density) { maxW.toPx() }
        val hPx = with(density) { maxH.toPx() }
        val k = wPx / Sil.W
        val wmH = Sil.H * k
        // the footer clears the floating index, and the wordmark rises with it. With the update band up,
        // the band already covers the system bar.
        val navPx = if (updateBandShowing()) 0 else WindowInsets.navigationBars.getBottom(density)
        val footerBottom = with(density) { navPx.toDp() } + 80.dp
        val footerPx = with(density) { (footerBottom + 74.dp).toPx() }
        val topInset = WindowInsets.statusBars.getTop(density).toFloat()
        val dockY = topInset + with(density) { 6.dp.toPx() }
        val wm0 = hPx - footerPx - wmH          // wordmark top at rest
        val travel = (wm0 - dockY).coerceAtLeast(1f)
        val headerH = with(density) { 56.dp.toPx() } + topInset

        // p: 0 at rest → 1 when docked. q drives the shrink, f the fade of silhouettes and labels.
        fun p() = (scroll.value / travel).coerceIn(0f, 1f)
        fun q() = smooth(0.5f, 1f, p())
        fun f() = smooth(0f, 0.4f, p())

        // Highlights land just under the docked header
        val snapTo = (hPx + with(density) { 40.dp.toPx() } - headerH - with(density) { 20.dp.toPx() }).toInt()

        // The wordmark never rests half way: it settles on the full screen or on the dock.
        LaunchedEffect(snapTo) {
            snapshotFlow { scroll.isScrollInProgress }.collect { moving ->
                if (moving) return@collect
                // Give a fling a moment to take over, so the two never fight and strand it half way.
                delay(80)
                val v = scroll.value
                if (!scroll.isScrollInProgress && v in 1 until snapTo) {
                    scroll.animateScrollTo(if (v < snapTo / 2) 0 else snapTo, spring(stiffness = Spring.StiffnessMediumLow))
                }
            }
        }

        // Flings decide where the wordmark lands: a flick carries it the whole way (to the dock, or
        // back to the silhouettes) in the direction of the flick; a slow release picks the nearer end.
        // A very hard flick upwards is let through so it can run on into the content.
        val defaultFling = ScrollableDefaults.flingBehavior()
        var dir by remember { mutableIntStateOf(0) }
        LaunchedEffect(Unit) {
            var prev = 0
            snapshotFlow { scroll.value }.collect { v -> if (v != prev) { dir = if (v > prev) 1 else -1; prev = v } }
        }
        val dockFling = remember(snapTo, defaultFling) {
            object : FlingBehavior {
                override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
                    val start = scroll.value
                    if (start !in 1 until snapTo || (dir > 0 && abs(initialVelocity) > 4500f)) {
                        return with(defaultFling) { performFling(initialVelocity) }
                    }
                    val target = if (abs(initialVelocity) > 250f) (if (dir > 0) snapTo else 0)
                    else (if (start < snapTo / 2) 0 else snapTo)
                    var last = start.toFloat()
                    animate(last, target.toFloat(), animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) { v, _ ->
                        scrollBy(v - last); last = v
                    }
                    return 0f
                }
            }
        }

        // 1. The scrolling content
        val heroHaze = rememberHazeState()
        Column(Modifier.fillMaxSize().verticalScroll(scroll, flingBehavior = dockFling)) {
            Box(Modifier.fillMaxWidth().height(maxH)) {
                Summits(
                    wins = wins,
                    modifier = Modifier.fillMaxWidth().height(maxH)
                        .hazeSource(heroHaze)
                        .graphicsLayer { translationY = scroll.value * 0.4f; alpha = 1f - f() },
                    places = places,
                    onPick = onProfile,
                )
                if (ThemeState.active.homeWidgets) {
                    val widgetBottom = with(density) { (hPx - wm0).toDp() } + 16.dp
                    HomeHeroWidgets(
                        haze = heroHaze,
                        who = who,
                        places = places,
                        nowPlaying = nowPlaying,
                        walkie = walkie,
                        statuses = statuses,
                        visible = selected == null,
                        onWalkie = onWalkie,
                        onVinyl = onVinyl,
                        onCountdown = onCountdown,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = widgetBottom)
                            .graphicsLayer { alpha = 1f - f() },
                    )
                }
                Box(
                    Modifier
                        .offset { IntOffset(0, wm0.toInt()) }
                        .size(maxW, with(density) { wmH.toDp() })
                        .pointerInput(sil) {
                            detectTapGestures { o ->
                                val x = o.x / k
                                val y = o.y / k + Sil.TOP
                                val hit = PLAYERS.firstOrNull { n ->
                                    sil.bounds.getValue(n).inflate(44f).contains(Offset(x, y))
                                }
                                if (hit == null) selected = null
                                else if (selected == hit) { haptic.performHapticFeedback(Hx.open); onProfile(hit, Offset(o.x, o.y + wm0 - scroll.value)) } else { selected = hit; haptic.performHapticFeedback(Hx.tick) }
                            }
                        },
                )
                Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 22.dp, bottom = footerBottom)
                        .graphicsLayer { alpha = 1f - f() },
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    val foot = sans(700, 13.sp, StageInk, tracking = (-0.2).sp, line = 18.sp)
                    BasicText("THE ABSURDLY IRRELEVANT\nGENTLEMEN’S ASSN.", style = foot)
                    BasicText(
                        buildAnnotatedString {
                            append("SINCE 2017\n")
                            withStyle(SpanStyle(color = StageInk.copy(alpha = 0.5f))) { append("TAP ONE OF US") }
                        },
                        style = foot.copy(textAlign = TextAlign.End),
                    )
                }
            }
            HomePulse(
                who = who,
                verified = verified,
                places = places,
                walkie = walkie,
                nowPlaying = nowPlaying,
                statuses = statuses,
                onWalkie = onWalkie,
                onVinyl = onVinyl,
            )
            Highlights(seen, onStory)
            PlayBanner(onPlay = onPlay)
            DiceSection(onPitch)
            ForRealFeature(onForReal)
            Wall()
            Spacer(Modifier.height(96.dp))
        }

        // 2. Header bar (fades in as the wordmark docks); tapping the docked wordmark scrolls to the top
        val docked by remember { derivedStateOf { scroll.value / travel > 0.8f } }
        LaunchedEffect(Unit) {
            snapshotFlow { docked }.drop(1).collect { haptic.performHapticFeedback(Hx.dock) }
        }
        Box(
            Modifier.fillMaxWidth().height(with(density) { headerH.toDp() })
                .graphicsLayer { alpha = q() }
                .background(StageBg),
        )
        if (docked) {
            Box(
                Modifier.width(maxW * 0.45f).height(with(density) { headerH.toDp() })
                    .pointerInput(Unit) { detectTapGestures { scope.launch { scroll.animateScrollTo(0) } } },
            )
        }

        // 3. The wordmark and the silhouettes, travelling with the scroll
        Box(
            Modifier
                .size(maxW, with(density) { wmH.toDp() })
                .graphicsLayer {
                    val sc = 1f - 0.67f * q()
                    translationY = max(wm0 - scroll.value, dockY)
                    scaleX = sc; scaleY = sc
                    transformOrigin = TransformOrigin(0f, 0f)
                }
                .clipToBounds(),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                scale(k, pivot = Offset.Zero) {
                    translate(0f, -Sil.TOP) { drawPath(sil.wordmark, StageInk) }
                }
            }
            Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - f() }) {
                scale(k, pivot = Offset.Zero) {
                    translate(0f, -Sil.TOP) { sil.figs.values.forEach { drawPath(it, Orange) } }
                }
            }
        }

        // 4. Name labels: only for the one silhouette that was tapped
        selected?.let { n ->
            val tallest = PLAYERS.minOf { sil.bounds.getValue(it).top }
            NameLabel(
                name = n,
                anchorX = { sil.heads.getValue(n) * k },
                levelY = { wm0 - scroll.value + (tallest - Sil.TOP) * k - with(density) { 16.dp.toPx() } },
                figTopY = { wm0 - scroll.value + (sil.bounds.getValue(n).top - Sil.TOP) * k },
                alpha = { 1f - f() },
                onOpen = {
                    haptic.performHapticFeedback(Hx.open); onProfile(n, Offset(sil.heads.getValue(n) * k, wm0 - scroll.value + (sil.bounds.getValue(n).top - Sil.TOP) * k))
                },
            )
        }

        // 5. "COMPANION APP" (hidden while editing Home widgets so the edit bar gets a clean header)
        if (!HomeWidgetState.editing) {
            BasicText(
                "COMPANION\nAPP",
                Modifier.padding(start = 18.dp, top = with(density) { (topInset + 18.dp.toPx()).toDp() })
                    .graphicsLayer { alpha = 1f - smooth(0f, 0.45f, p()) },
                style = sans(700, 15.sp, StageInk, line = 16.sp),
            )
        }

        // 6. The arrows: a big scroll-down mark at rest, the small who-are-you mark once docked.
        if (!HomeWidgetState.editing) {
            val dockedW = 48f
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset {
                        val dockedTop = topInset + ((56.dp.toPx() - dockedW.dp.toPx() / 2f) / 2f)
                        val top = (topInset + 18.dp.toPx()) * (1f - q()) + dockedTop * q()
                        IntOffset(-(18.dp.toPx() * (1f - q()) + 16.dp.toPx() * q()).toInt(), top.toInt())
                    }
                    .graphicsLayer {
                        val s = 1f - (1f - dockedW / 117f) * q()
                        scaleX = s; scaleY = s
                        transformOrigin = TransformOrigin(1f, 0f)
                    }
                    .then(
                        if (docked) Modifier
                        else Modifier.pointerInput(Unit) {
                            detectTapGestures { scope.launch { scroll.animateScrollTo(snapTo) } }
                        },
                    ),
            ) { ArrowsMark(117.dp, StageInk) }
            if (docked) {
                Row(
                    Modifier.align(Alignment.TopEnd)
                        .offset { IntOffset(0, topInset.toInt()) }
                        .height(56.dp),
                ) {
                    ArrowZone(48.dp) { scope.launch { scroll.animateScrollTo(0) } }   // ↖ back to the silhouettes
                    ArrowZone(40.dp) { onWho() }                                       // ↘ who are you
                }
            }
        } else {
            HomeWidgetEditBar(
                haze = heroHaze,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
    }
}

@Composable
private fun ArrowZone(width: Dp, onTap: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    var down by remember { mutableStateOf(false) }
    Box(
        Modifier.width(width).fillMaxHeight()
            .pointerInput(Unit) {
                detectTapGestures(onPress = { down = true; tryAwaitRelease(); down = false }) {
                    haptic.performHapticFeedback(Hx.tick)
                    onTap()
                }
            },
    ) {
        if (down) Box(Modifier.fillMaxSize().padding(horizontal = 3.dp, vertical = 6.dp).background(Orange.copy(alpha = 0.3f)))
    }
}

/**
 * Every name sits on one common level above the tallest figure; the dotted line is what lengthens
 * for the figures further down. Achievements sit directly over the name, right-aligned to it.
 */
@Composable
private fun NameLabel(
    name: String,
    anchorX: () -> Float,
    levelY: () -> Float,
    figTopY: () -> Float,
    alpha: () -> Float,
    onOpen: () -> Unit,
) {
    val achs = ACHIEVEMENTS.getValue(name)
    val appear = remember(name) { Animatable(0f) }
    val line = remember(name) { Animatable(0f) }
    val items = remember(name) { List(achs.size) { Animatable(0f) } }
    LaunchedEffect(name) {
        launch { appear.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow)) }
        launch { delay(110); line.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) }
        items.forEachIndexed { i, a ->
            launch { delay(80L + 55L * (achs.lastIndex - i)); a.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium)) }
        }
    }
    Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha() }) {
        Canvas(Modifier.fillMaxSize()) {
            val x = anchorX()
            val y0 = levelY() + 3.dp.toPx()
            val y1 = figTopY() - 3.dp.toPx()
            if (y1 > y0) {
                drawLine(
                    StageInk, Offset(x, y0), Offset(x, y0 + (y1 - y0) * line.value),
                    strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1f, 4.dp.toPx())),
                )
            }
        }
        Column(
            Modifier
                .layout { m, _ ->
                    val p = m.measure(Constraints())
                    val x = anchorX() - 15.dp.toPx()
                    val y = levelY()
                    layout(p.width, p.height) { p.place(x.toInt(), (y - p.height).toInt()) }
                }
                .graphicsLayer {
                    this.alpha = appear.value.coerceIn(0f, 1f)
                    translationY = (1f - appear.value) * 14.dp.toPx()
                },
            horizontalAlignment = Alignment.End,
        ) {
            // Achievements hang left from the name's right edge and don't widen the label
            Column(
                Modifier.layout { m, _ ->
                    val p = m.measure(Constraints())
                    layout(0, p.height) { p.place(-p.width - (6 + 14).dp.roundToPx(), 0) }
                },
                horizontalAlignment = Alignment.End,
            ) {
                achs.forEachIndexed { i, a ->
                    Box(Modifier.graphicsLayer {
                        this.alpha = items[i].value.coerceIn(0f, 1f)
                        translationY = (1f - items[i].value) * 8.dp.toPx()
                    }) { AchLine(a) }
                }
            }
            Row(
                Modifier.pointerInput(name) { detectTapGestures { onOpen() } },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(name, style = geo(300, 19.sp, StageInk, tracking = 0.3.sp, line = 20.sp))
                Spacer(Modifier.width(6.dp))
                NorthEast(14.dp, StageInk)
            }
        }
    }
}

/** "PFL 3x": the multiplier hangs to the side so PFL lines up with the other lines. */
@Composable
private fun AchLine(text: String) {
    val parts = text.split(" ")
    val mult = parts.getOrNull(1)?.takeIf { it.endsWith("x") }
    val label = if (mult != null) parts[0] else text
    Row(verticalAlignment = Alignment.Top) {
        BasicText(label, style = geo(300, 8.sp, StageInk, tracking = 0.5.sp, line = 9.5.sp))
        if (mult != null) {
            Box(Modifier.layout { m, _ ->
                val p = m.measure(Constraints())
                layout(0, p.height) { p.place(2.dp.roundToPx(), -1.dp.roundToPx()) }
            }) { BasicText(mult, style = geo(300, 6.sp, StageInk, line = 8.sp)) }
        }
    }
}

@Composable
private fun Highlights(seen: Set<String>, onStory: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 40.dp, bottom = 36.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText("HIGH", style = sans(300, 22.sp, StageInk, tracking = (-0.4).sp))
            BasicText("LIGHTS", style = sans(800, 22.sp, StageInk, tracking = (-0.4).sp))
            Spacer(Modifier.width(12.dp))
            CurvedArrow(34.dp, StageInk)
            Spacer(Modifier.weight(1f))
            RegCross(14.dp, Orange, active = true)
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            STORIES.forEach { s ->
                Column(Modifier.width(108.dp).pointerInput(s.id) { detectTapGestures { onStory(s.id) } }) {
                    StoryRing(s, s.id in seen)
                    Spacer(Modifier.height(10.dp))
                    BasicText(s.caption, style = sans(500, 12.sp, StageInk.copy(alpha = 0.8f), line = 15.sp))
                }
            }
        }
    }
}

/** A ring cut into one segment per story page; grey once opened. */
@Composable
private fun StoryRing(s: Story, seen: Boolean) {
    val n = s.pages.size
    Box(Modifier.size(108.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 9.dp.toPx()
            val inset = stroke / 2f
            val gap = if (n == 1) 0f else 12f
            val sweep = 360f / n - gap
            for (i in 0 until n) {
                drawArc(
                    color = if (seen) Grey else Orange,
                    startAngle = -90f + i * 360f / n + gap / 2f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - stroke, size.height - stroke),
                    style = Stroke(stroke, cap = StrokeCap.Butt),
                )
            }
            drawCircle(Paper, radius = size.width / 2f - stroke - 5.dp.toPx())
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BasicText(s.month, style = sans(800, 9.sp, Black, tracking = 0.6.sp))
            BasicText(s.day, style = sans(900, 40.sp, Black, tracking = (-1.6).sp, line = 40.sp))
        }
    }
}

@Composable
private fun Wall() {
    Column(Modifier.fillMaxWidth().background(StageBg).padding(horizontal = 18.dp).padding(top = 36.dp)) {
        BasicText("ON THE WALL", style = sans(600, 12.sp, StageInk, tracking = 1.4.sp))
        Spacer(Modifier.height(18.dp))
        QUOTES.take(2).forEach { PullQuote(it, ink = StageInk, rule = Orange) }
    }
}
