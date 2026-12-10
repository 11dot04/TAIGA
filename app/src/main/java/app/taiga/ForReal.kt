package app.taiga

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONArray
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

private class CutSpec(
    val bg: String, val cut: String, val word: String,
    val ox: Float, val oy: Float, val s0: Float, val ty: Float, val w0: Float, val w1: Float,
    val capA: String, val capB: String, val capR: String,
)

private val REACH = CutSpec("reach_bw.jpg", "reach_cut.webp", "ARYR", 1f, 0.5f, 1.42f, 0.03f, 0.25f, 0.17f, "Reaching", "for it", "Stripes\n2 frames")
private val BRIDGE = CutSpec("bridge_bw.jpg", "bridge_cut.webp", "ARYK", 0.55f, 0.36f, 1.8f, 0.17f, 0.06f, -0.09f, "Lining", "it up", "Solids\n0 frames")

@Composable
fun ForRealScreen(onBack: () -> Unit, onPlans: () -> Unit) {
    BackHandler(onBack = onBack)
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    BoxWithConstraints(Modifier.fillMaxSize().background(Black)) {
        val sh = maxHeight
        val mw = maxWidth.value
        val shPx = with(LocalDensity.current) { sh.toPx() }
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Hero(mw, onBack)
            Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 30.dp, bottom = 34.dp)) {
                Column {
                    // the numbers, stepping across the page like the 268 / 80+ / 7 DAYS block
                    TightStack(
                        listOf("1 TABLE", "2 FRAMES", "3 GAMES"), (mw * 0.105f).sp, Paper.copy(alpha = 0.62f),
                        weights = listOf(300), tracking = -0.035f, pitch = 0.9f,
                        indent = mapOf(1 to (mw * 0.2f).dp, 2 to (mw * 0.4f).dp), descenders = false, ascent = 0f,
                    )
                    Spacer(Modifier.height(26.dp))
                    BasicText("Black and white,\nstart to finish.", style = sans(500, 13.sp, Paper, line = 18.sp))
                }
                ScrollDot(Modifier.align(Alignment.BottomEnd)) { scope.launch { scroll.animateScrollTo((scroll.value + shPx * 0.9f).toInt()) } }
            }

            CutSection(scroll, sh, REACH, mw, true)

            // 2.0 frames
            Column(Modifier.fillMaxWidth().background(Orange).padding(horizontal = 18.dp, vertical = 38.dp)) {
                val fs = minOf(mw * 0.156f, 70f).sp
                listOf(Triple("2.0", "FRAMES", 1f), Triple("ARYR", "2", 1f), Triple("ARYK", "0", 0.55f)).forEach { (a, b, al) ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        BasicText(a, style = sans(200, fs, Black.copy(alpha = al), tracking = (-0.055f * fs.value).sp, line = fs * 0.9f), softWrap = false)
                        BasicText(b, style = sans(800, fs, Black.copy(alpha = al), tracking = (-0.055f * fs.value).sp, line = fs * 0.9f), softWrap = false)
                    }
                }
            }

            // The two frames
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 38.dp)) {
                Frame(scroll, shPx, "Frame one", "ARYR", "By", "one ball", listOf(Triple("1", Color(0xFFF2B200), 0)))
                Frame(scroll, shPx, "Frame two", "ARYR", "By", "three", listOf(Triple("7", Color(0xFFA30F38), 0), Triple("4", Color(0xFF54279A), 160), Triple("2", Color(0xFF1260C0), 320)))
            }

            CutSection(scroll, sh, BRIDGE, mw, false)

            // As it lay
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 38.dp)) {
                val fs = minOf(mw * 0.156f, 70f).sp
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    BasicText("AS IT", style = sans(200, fs, Paper, tracking = (-0.055f * fs.value).sp), softWrap = false)
                    BasicText("LAY", style = sans(800, fs, Paper, tracking = (-0.055f * fs.value).sp), softWrap = false)
                }
                Table()
            }

            // Same day
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 38.dp)) {
                val fs = minOf(mw * 0.156f, 70f).sp
                Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    BasicText("SAME", style = sans(200, fs, Paper, tracking = (-0.055f * fs.value).sp), softWrap = false)
                    BasicText("DAY", style = sans(800, fs, Paper, tracking = (-0.055f * fs.value).sp), softWrap = false)
                }
                listOf(
                    Triple("Call of Duty", "5–4", "ARYK, by a single match."),
                    Triple("WWE, two matches", "1–0", "ARYR won one. The other was a draw, or something like it."),
                ).forEach { (a, b, c) ->
                    Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.35f)))
                    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.Bottom) {
                        Column(Modifier.weight(1f)) {
                            BasicText(a.uppercase(), style = sans(700, 13.sp, Paper, tracking = 0.4.sp))
                            BasicText(c, Modifier.padding(top = 6.dp), style = sans(500, 13.sp, Paper.copy(alpha = 0.8f), line = 18.sp))
                        }
                        BasicText(b, style = sans(200, 84.sp, Paper, tracking = (-5.9).sp, line = 72.sp))
                    }
                }
            }
            Box(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp).border(1.5.dp, Paper)
                    .pointerInput(Unit) { detectTapGestures { onPlans() } }.padding(vertical = 16.dp),
                contentAlignment = Alignment.Center,
            ) { BasicText("PITCH THE REMATCH", style = sans(700, 12.sp, Paper, tracking = 1.sp)) }
            Spacer(Modifier.height(110.dp))
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}

@Composable
private fun Hero(mw: Float, onBack: () -> Unit) {
    val table = assetBitmap("pool/table_bw.jpg")
    Box(Modifier.fillMaxWidth().aspectRatio(0.75f)) {
        if (table != null) Image(table.asImageBitmap(), "The pool table after the second frame", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.78f), 0.46f to Color.Black.copy(alpha = 0.1f),
                    0.68f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.72f),
                ),
            ),
        )
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.pointerInput(Unit) { detectTapGestures { onBack() } }.padding(vertical = 8.dp, horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Arrow(Dir.W, 24.dp, Paper)
                    Spacer(Modifier.width(10.dp))
                    BasicText("PLANS", style = sans(800, 11.sp, Paper, tracking = 1.4.sp))
                }
                BasicText("TAIGA HANGOUT", Modifier.weight(1f), style = sans(700, 11.sp, Paper.copy(alpha = 0.7f), tracking = 1.4.sp).copy(textAlign = TextAlign.Center))
                BasicText("2026", style = sans(800, 11.sp, Paper, tracking = 1.4.sp))
            }
            // Set in caps, after the Aurora screens: the date steps in, the line under it hangs
            // right and dimmer, and everything runs tight.
            val fs = ((mw - 36f) / 7.8f).sp
            TightStack(
                listOf("23 OCTOBER—", "GAMES + GRUB"), fs, Paper,
                Modifier.padding(horizontal = 18.dp).padding(top = 12.dp),
                weights = listOf(400), tracking = -0.04f, pitch = 0.84f, indent = mapOf(1 to (mw * 0.12f).dp),
                descenders = false, ascent = 0f,
            )
            Spacer(Modifier.weight(1f))
            TightStack(
                listOf("THE DAY WE", "PLAYED POOL", "FOR REAL"), fs, Paper.copy(alpha = 0.62f),
                Modifier.padding(horizontal = 18.dp).padding(bottom = 20.dp),
                weights = listOf(400), tracking = -0.04f, pitch = 0.84f, right = setOf(0, 1, 2),
                descenders = false, ascent = 0f,
            )
        }
    }
}

@Composable
private fun CutSection(scroll: ScrollState, sh: Dp, spec: CutSpec, mw: Float, hint: Boolean) {
    val d = LocalDensity.current
    val shPx = with(d) { sh.toPx() }
    val total = shPx * 2.7f
    var top by remember { mutableStateOf(0f) }
    val bg = assetBitmap("pool/${spec.bg}")
    val cut = assetBitmap("pool/${spec.cut}")
    fun p() = ((scroll.value - top) / (total - shPx)).coerceIn(0f, 1f)
    Box(Modifier.fillMaxWidth().height(sh * 2.7f).onGloballyPositioned { top = it.positionInParent().y }) {
        Box(
            Modifier.fillMaxWidth().height(sh).background(Black)
                .graphicsLayer { translationY = (scroll.value - top).coerceIn(0f, total - shPx) },
        ) {
            BoxWithConstraints(Modifier.align(Alignment.Center).padding(top = 52.dp).fillMaxWidth().aspectRatio(0.75f)) {
                val hPx = with(d) { maxHeight.toPx() }
                val z = Modifier.fillMaxSize().graphicsLayer {
                    val e = smooth(0.12f, 0.62f, p())
                    val sc = spec.s0 + (1f - spec.s0) * e
                    transformOrigin = TransformOrigin(spec.ox, spec.oy)
                    scaleX = sc; scaleY = sc
                    translationY = spec.ty * size.height * (1f - e)
                }
                if (bg != null) Image(
                    bg.asImageBitmap(), null,
                    Modifier.fillMaxSize().graphicsLayer { alpha = smooth(0.24f, 0.66f, p()) }.then(z),
                    contentScale = ContentScale.Crop,
                )
                val wfs = minOf(mw * 0.39f, 172f).sp
                BasicText(
                    spec.word,
                    Modifier.fillMaxWidth().align(Alignment.TopCenter).graphicsLayer {
                        val e = smooth(0.12f, 0.62f, p())
                        translationY = (spec.w0 + (spec.w1 - spec.w0) * e) * hPx
                    },
                    style = sans(800, wfs, Paper, tracking = (-0.07f * wfs.value).sp, line = wfs * 0.8f).copy(textAlign = TextAlign.Center),
                    softWrap = false,
                )
                if (cut != null) Image(cut.asImageBitmap(), spec.word, z, contentScale = ContentScale.Crop)
            }
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 18.dp, vertical = 18.dp), verticalAlignment = Alignment.Bottom) {
                TightStack(
                    listOf(spec.capA, spec.capB), 25.sp, Paper, Modifier.weight(1f),
                    weights = listOf(300, 800), tracking = -0.024f, pitch = 0.98f,
                )
                BasicText(spec.capR, style = sans(700, 11.sp, Paper, line = 13.sp).copy(textAlign = TextAlign.End))
            }
            if (hint) BasicText("Scroll for the room", Modifier.align(Alignment.BottomStart).padding(start = 18.dp, bottom = 22.dp), style = sans(700, 11.sp, Paper))
        }
    }
}

@Composable
private fun Frame(scroll: ScrollState, shPx: Float, l1: String, l2: String, a: String, b: String, left: List<Triple<String, Color, Int>>) {
    var y by remember { mutableStateOf(Float.MAX_VALUE) }
    val inView by remember { derivedStateOf { scroll.value + shPx * 0.9f > y + 60f } }
    Column(Modifier.fillMaxWidth().padding(top = 28.dp).onGloballyPositioned { y = it.positionInParent().y + 0f }) {
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper))
        Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            BasicText(l1, Modifier.weight(1f), style = sans(700, 11.sp, Paper))
            BasicText(l2, style = sans(700, 11.sp, Paper))
        }
        val buf = buildAnnotatedString {
            withStyle(androidx.compose.ui.text.SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight(300))) { append("$a ") }
            withStyle(androidx.compose.ui.text.SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight(800))) { append(b) }
        }
        BasicText(buf, Modifier.padding(top = 8.dp, bottom = 18.dp), style = sans(300, 46.sp, Paper, tracking = (-1.8).sp, line = 44.sp))
        Row(Modifier.fillMaxWidth().height(74.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            left.forEach { (n, c, delayMs) -> RollBall(n, c, delayMs, inView) }
        }
    }
}

@Composable
private fun RollBall(n: String, c: Color, delayMs: Int, go: Boolean) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(go) { if (go) { delay(delayMs.toLong()); a.animateTo(1f, tween(1300, easing = CubicBezierEasing(0.15f, 0.9f, 0.25f, 1.08f))) } }
    Canvas(Modifier.size(74.dp).graphicsLayer { translationX = -380.dp.toPx() * (1f - a.value); rotationZ = -900f * (1f - a.value) }) {
        val r = size.width / 2f
        drawCircle(Color.Black.copy(alpha = 0.4f), r, Offset(r, r + 6.dp.toPx()))
        drawCircle(c, r, Offset(r, r))
        drawCircle(
            Brush.radialGradient(listOf(Color.White.copy(alpha = 0.7f), Color.Transparent), Offset(r * 0.68f, r * 0.56f), r * 0.52f),
            r, Offset(r, r),
        )
        drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent), Offset(r * 1.4f, r * 1.56f), r * 1.24f), r, Offset(r, r))
        drawCircle(Paper, 17.dp.toPx(), Offset(r, r))
        drawIntoCanvas {
            val p = android.graphics.Paint().apply {
                isAntiAlias = true; textAlign = android.graphics.Paint.Align.CENTER; textSize = 18.dp.toPx()
                color = android.graphics.Color.parseColor("#0E0E0E"); typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
            }
            it.nativeCanvas.drawText(n, r, r + 6.dp.toPx(), p)
        }
    }
}

// ───────── the table, as it lay ─────────

private class Ball(val c: Color, val n: String, var x: Float, var y: Float) {
    var vx = 0f; var vy = 0f; var gone = false
}

private val POCKETS = listOf(0f to 0f, 100f to 0f, 0f to 100f, 100f to 100f, 0f to 200f, 100f to 200f)
private const val R = 4f

@Composable
private fun Table() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val start = remember {
        val j = JSONArray(ctx.assets.open("balls.json").bufferedReader().use { it.readText() })
        val cols = listOf(Color(0xFF1260C0) to "2", Color(0xFF54279A) to "4", Color(0xFFA30F38) to "7", Paper to "")
        fun make() = cols.mapIndexed { i, (c, n) ->
            Ball(c, n, j.getJSONArray(i).getDouble(0).toFloat(), minOf(195f, j.getJSONArray(i).getDouble(1).toFloat()))
        }
        ::make
    }
    var balls by remember { mutableStateOf(start()) }
    var frame by remember { mutableIntStateOf(0) }
    var moving by remember { mutableStateOf(false) }
    var say by remember { mutableStateOf("After frame two. Tap the cloth to take a shot.") }

    LaunchedEffect(moving) {
        while (moving) {
            androidx.compose.runtime.withFrameNanos { }
            var live = false
            repeat(3) {
                for (b in balls) {
                    if (b.gone) continue
                    b.x += b.vx / 3f; b.y += b.vy / 3f
                    if (POCKETS.any { (px, py) -> hypot(b.x - px, b.y - py) < 7.5f }) {
                        b.gone = true; b.vx = 0f; b.vy = 0f
                        say = if (b.n.isNotEmpty()) "The ${b.n} drops." else "Cue ball in. Foul."
                        continue
                    }
                    if (b.x < R || b.x > 100f - R) { b.vx *= -0.86f; b.x = b.x.coerceIn(R, 100f - R) }
                    if (b.y < R || b.y > 200f - R) { b.vy *= -0.86f; b.y = b.y.coerceIn(R, 200f - R) }
                }
                for (i in 0 until 4) for (j in i + 1 until 4) {
                    val a = balls[i]; val c = balls[j]
                    if (a.gone || c.gone) continue
                    val dx = c.x - a.x; val dy = c.y - a.y; val d = hypot(dx, dy)
                    if (d > 0f && d < 2 * R) {
                        val nx = dx / d; val ny = dy / d
                        val v = (a.vx - c.vx) * nx + (a.vy - c.vy) * ny
                        val o = (2 * R - d) / 2f
                        a.x -= nx * o; a.y -= ny * o; c.x += nx * o; c.y += ny * o
                        if (v > 0f) { a.vx -= v * nx; a.vy -= v * ny; c.vx += v * nx; c.vy += v * ny }
                    }
                }
            }
            for (b in balls) {
                b.vx *= 0.982f; b.vy *= 0.982f
                if (hypot(b.vx, b.vy) > 0.06f) live = true else { b.vx = 0f; b.vy = 0f }
            }
            frame++
            if (!live) {
                moving = false
                if (balls[3].gone) { val f = start()[3]; balls[3].gone = false; balls[3].x = f.x; balls[3].y = f.y; frame++ }
            }
        }
    }

    Canvas(
        Modifier.padding(top = 22.dp).fillMaxWidth(0.82f).aspectRatio(0.6f)
            .pointerInput(Unit) {
                detectTapGestures { o ->
                    if (moving) return@detectTapGestures
                    if (balls.take(3).all { it.gone }) { balls = start(); say = "Racked as it was."; frame++; return@detectTapGestures }
                    val s = size.width / 120f
                    val sy = (size.height / s - 18f) / 200f
                    val x = o.x / s - 10f
                    val y = (o.y / s - 9f) / sy
                    val c = balls[3]
                    val dx = x - c.x; val dy = y - c.y; val d = hypot(dx, dy)
                    if (d < 1f) return@detectTapGestures
                    val v = minOf(9f, 3f + d * 0.06f)
                    c.vx = dx / d * v; c.vy = dy / d * v
                    say = "Tap again once it settles."
                    moving = true
                }
            },
    ) {
        frame.let { }
        val s = size.width / 120f
        val sy = (size.height / s - 18f) / 200f
        drawRect(Color(0xFF2B2B27), Offset(1f * s, 0f), Size(118f * s, size.height))
        drawRect(Orange, Offset(10f * s, 9f * s), Size(100f * s, 200f * sy * s))
        for ((px, py) in POCKETS) drawCircle(Black, 6f * s, Offset((10f + px) * s, (9f + py * sy) * s))
        for (b in balls) {
            if (b.gone) continue
            val cx = (10f + b.x) * s; val cy = (9f + b.y * sy) * s
            drawCircle(Color.Black.copy(alpha = 0.28f), R * s, Offset(cx + 1.4f * s, cy + 1.8f * s))
            drawCircle(b.c, R * s, Offset(cx, cy))
            if (b.n.isNotEmpty()) {
                drawCircle(Paper, 2.4f * s, Offset(cx, cy))
                drawIntoCanvas {
                    val p = android.graphics.Paint().apply {
                        isAntiAlias = true; textAlign = android.graphics.Paint.Align.CENTER; textSize = 3.6f * s
                        color = android.graphics.Color.parseColor("#0E0E0E"); typeface = android.graphics.Typeface.DEFAULT_BOLD
                    }
                    it.nativeCanvas.drawText(b.n, cx, cy + 1.3f * s, p)
                }
            }
        }
    }
    Box(Modifier.fillMaxWidth().padding(top = 16.dp), contentAlignment = Alignment.Center) {
        BasicText(say, style = sans(500, 14.sp, Paper, line = 20.sp).copy(textAlign = TextAlign.Center))
    }
}

/** Aurora's round "register" button, here saying where to go next: a slow pulse, orange, sharp type. */
@Composable
private fun ScrollDot(modifier: Modifier = Modifier, onTap: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val pulse by rememberInfiniteTransition(label = "dot").animateFloat(
        1f, 1.07f, infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "p",
    )
    Box(
        modifier.size(78.dp).graphicsLayer { scaleX = pulse; scaleY = pulse }.clip(CircleShape).background(Orange)
            .pointerInput(Unit) { detectTapGestures { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onTap() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BasicText("SCROLL", style = sans(800, 11.sp, Black, tracking = 1.sp))
            Arrow(Dir.S, 26.dp, Black)
        }
    }
}
