package app.taiga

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
    onProfile: (String) -> Unit,
    onStory: (String) -> Unit,
    onWho: () -> Unit,
) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var selected by remember { mutableStateOf<String?>(null) }

    BoxWithConstraints(Modifier.fillMaxSize().background(Black)) {
        val maxW = maxWidth
        val maxH = maxHeight
        val wPx = with(density) { maxW.toPx() }
        val hPx = with(density) { maxH.toPx() }
        val k = wPx / Sil.W
        val wmH = Sil.H * k
        val footerPx = with(density) { 96.dp.toPx() }
        val topInset = WindowInsets.statusBars.getTop(density).toFloat()
        val dockY = topInset + with(density) { 6.dp.toPx() }
        val wm0 = hPx - footerPx - wmH          // wordmark top at rest
        val travel = (wm0 - dockY).coerceAtLeast(1f)
        val headerH = with(density) { 56.dp.toPx() } + topInset

        // p: 0 at rest → 1 when docked. q drives the shrink, f the fade of silhouettes and labels.
        fun p() = (scroll.value / travel).coerceIn(0f, 1f)
        fun q() = smooth(0.5f, 1f, p())
        fun f() = smooth(0f, 0.4f, p())

        // 1. The scrolling content
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Box(Modifier.fillMaxWidth().height(maxH)) {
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
                                else if (selected == hit) onProfile(hit) else selected = hit
                            }
                        },
                )
                Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 18.dp, vertical = 22.dp)
                        .graphicsLayer { alpha = 1f - f() },
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    BasicText(
                        "THE ABSURDLY IRRELEVANT\nGENTLEMEN’S ASSN.",
                        style = sans(600, 13.sp, Paper, line = 17.sp),
                    )
                    Column(horizontalAlignment = Alignment.End) {
                        BasicText("SINCE 2017", style = sans(600, 13.sp, Paper, line = 17.sp))
                        BasicText("TAP ONE OF US", style = sans(500, 11.sp, Paper.copy(alpha = 0.6f), line = 17.sp))
                    }
                }
            }
            Highlights(seen, onStory)
            Wall()
            Spacer(Modifier.height(24.dp))
        }

        // 2. Header bar (fades in as the wordmark docks); tapping the docked wordmark scrolls to the top
        val docked by remember { derivedStateOf { scroll.value / travel > 0.8f } }
        Box(
            Modifier.fillMaxWidth().height(with(density) { headerH.toDp() })
                .graphicsLayer { alpha = q() }
                .background(Black),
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
                    translate(0f, -Sil.TOP) { drawPath(sil.wordmark, Paper) }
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
            NameLabel(
                name = n,
                anchorX = { sil.heads.getValue(n) * k },
                anchorY = { wm0 - scroll.value + (sil.bounds.getValue(n).top - Sil.TOP) * k - 3f },
                alpha = { 1f - f() },
                onOpen = { onProfile(n) },
            )
        }

        // 5. "COMPANION APP"
        BasicText(
            "COMPANION\nAPP",
            Modifier.padding(start = 18.dp, top = with(density) { (topInset + 18.dp.toPx()).toDp() })
                .graphicsLayer { alpha = 1f - smooth(0f, 0.45f, p()) },
            style = sans(700, 15.sp, Paper, line = 16.sp),
        )

        // 6. The arrows: a big scroll-down mark at rest, the small who-are-you icon once docked
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset {
                    val top = (topInset + 18.dp.toPx()) * (1f - q()) + (topInset + 19.dp.toPx()) * q()
                    IntOffset(-18.dp.roundToPx(), top.toInt())
                }
                .graphicsLayer {
                    val s = 1f - (1f - 36f / 117f) * q()
                    scaleX = s; scaleY = s
                    transformOrigin = TransformOrigin(1f, 0f)
                }
                .pointerInput(Unit) {
                    detectTapGestures {
                        if (q() > 0.6f) onWho() else scope.launch { scroll.animateScrollTo(travel.toInt()) }
                    }
                },
        ) { ArrowsMark(117.dp) }
    }
}

/** Name, achievements above it (right-aligned to the name), a dotted line down to the silhouette. */
@Composable
private fun NameLabel(
    name: String,
    anchorX: () -> Float,
    anchorY: () -> Float,
    alpha: () -> Float,
    onOpen: () -> Unit,
) {
    val density = LocalDensity.current
    Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha() }) {
        Column(
            Modifier
                .layout { m, c ->
                    val p = m.measure(Constraints())
                    val x = anchorX() - 15.dp.toPx()
                    val y = anchorY()
                    layout(p.width, p.height) { p.place(x.toInt(), (y - p.height).toInt()) }
                },
            horizontalAlignment = Alignment.End,
        ) {
            // Achievements hang left from the name's right edge and don't widen the label
            Column(
                Modifier
                    .layout { m, _ ->
                        val p = m.measure(Constraints())
                        layout(0, p.height) { p.place(-p.width - (24 + 6).dp.roundToPx(), 0) }
                    },
                horizontalAlignment = Alignment.End,
            ) {
                ACHIEVEMENTS.getValue(name).forEach { a -> AchLine(a) }
            }
            Spacer(Modifier.height(4.dp))
            Row(
                Modifier.pointerInput(name) { detectTapGestures { onOpen() } }.padding(top = 4.dp, bottom = 4.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(name, style = sans(600, 17.sp, Paper, tracking = 0.6.sp))
                Spacer(Modifier.width(6.dp))
                NorthEast(18.dp)
            }
            Canvas(Modifier.align(Alignment.Start).padding(start = 15.dp).width(2.dp).height(12.dp)) {
                drawLine(
                    Paper, Offset(1f, 0f), Offset(1f, size.height),
                    strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1f, 4.dp.toPx())),
                )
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
        BasicText(label, style = sans(300, 11.sp, Paper, tracking = 0.6.sp, line = 13.sp))
        if (mult != null) {
            Box(Modifier.layout { m, _ ->
                val p = m.measure(Constraints())
                layout(0, p.height) { p.place(2.dp.roundToPx(), -1.dp.roundToPx()) }
            }) { BasicText(mult, style = sans(300, 8.sp, Paper, line = 10.sp)) }
        }
    }
}

@Composable
private fun Highlights(seen: Set<String>, onStory: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 40.dp, bottom = 36.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText("HIGH", style = sans(300, 22.sp, Paper, tracking = (-0.4).sp))
            BasicText("LIGHTS", style = sans(800, 22.sp, Paper, tracking = (-0.4).sp))
            Spacer(Modifier.width(12.dp))
            CurvedArrow(34.dp)
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            STORIES.forEach { s ->
                Column(Modifier.width(108.dp).pointerInput(s.id) { detectTapGestures { onStory(s.id) } }) {
                    StoryRing(s, s.id in seen)
                    Spacer(Modifier.height(10.dp))
                    BasicText(s.caption, style = sans(500, 12.sp, Paper.copy(alpha = 0.8f), line = 15.sp))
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
    Column(Modifier.fillMaxWidth().background(Paper).padding(horizontal = 18.dp).padding(top = 36.dp)) {
        BasicText("ON THE WALL", style = sans(600, 12.sp, Black, tracking = 1.4.sp))
        Spacer(Modifier.height(18.dp))
        QUOTES.take(2).forEach { PullQuote(it, ink = Black, rule = Orange) }
    }
}
