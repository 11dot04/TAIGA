package app.taiga

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.sqrt

/*
 * Swiss / editorial grid primitives and printing-press motion.
 * Everything honours ThemeState.gridMarks, textureStrength, and reducedMotion.
 */

/**
 * Orthogonal dot matrix with an optional bold `+` registration cross (inspired by Swiss grid posters).
 * When [touchPoint] is supplied, dots near the finger swell subtly like a halftone lens.
 */
@Composable
fun DotMatrixField(
    modifier: Modifier = Modifier,
    color: Color = Paper,
    alpha: Float = 0.28f,
    spacing: Dp = 20.dp,
    dotRadius: Dp = 1.6.dp,
    withCross: Boolean = false,
    crossAt: Offset = Offset(0.5f, 0.5f),
    crossColor: Color = color,
    touchPoint: (() -> Offset?)? = null,
    ignoreSetting: Boolean = false,
) {
    if (!ignoreSetting && !ThemeState.gridMarks) return
    val tex = ThemeState.textureStrength
    Canvas(modifier.graphicsLayer { }) {
        val step = spacing.toPx().coerceAtLeast(8f)
        val baseR = dotRadius.toPx() * (0.72f + 0.28f * tex).coerceIn(0.6f, 1.5f)
        val dotAlpha = (alpha * (0.7f + 0.3f * tex)).coerceIn(0.05f, 1f)
        val fp = touchPoint?.invoke()
        val reach = step * 3.8f
        val cols = (size.width / step).toInt()
        val rows = (size.height / step).toInt()
        val startX = (size.width - cols * step) / 2f
        val startY = (size.height - rows * step) / 2f

        for (r in 0..rows) {
            val y = startY + r * step
            for (c in 0..cols) {
                val x = startX + c * step
                var rad = baseR
                var a = dotAlpha
                if (fp != null) {
                    val dx = x - fp.x
                    val dy = y - fp.y
                    val d = sqrt(dx * dx + dy * dy)
                    if (d < reach) {
                        val k = 1f - d / reach
                        rad = baseR * (1f + k * k * 1.9f)
                        a = (dotAlpha + k * 0.45f).coerceAtMost(0.95f)
                    }
                }
                drawCircle(color.copy(alpha = a), rad, Offset(x, y))
            }
        }

        if (withCross) {
            val cx = size.width * crossAt.x
            val cy = size.height * crossAt.y
            val arm = step * 0.9f
            val half = ((arm * 0.34f).coerceAtLeast(2.dp.toPx())) / 2f
            drawPath(crossPath(cx, cy, arm, half), crossColor)
        }
    }
}

/** Single 12-vertex filled `+` polygon so translucent fills never double-blend at the centre. */
private fun crossPath(cx: Float, cy: Float, arm: Float, half: Float): androidx.compose.ui.graphics.Path =
    androidx.compose.ui.graphics.Path().apply {
        moveTo(cx - half, cy - arm)
        lineTo(cx + half, cy - arm)
        lineTo(cx + half, cy - half)
        lineTo(cx + arm, cy - half)
        lineTo(cx + arm, cy + half)
        lineTo(cx + half, cy + half)
        lineTo(cx + half, cy + arm)
        lineTo(cx - half, cy + arm)
        lineTo(cx - half, cy + half)
        lineTo(cx - arm, cy + half)
        lineTo(cx - arm, cy - half)
        lineTo(cx - half, cy - half)
        close()
    }

/**
 * Crisp Swiss `+` registration mark that steps in discrete 90° mechanical ticks while [active]
 * (or on tap when [interactive] is true). Never floats or spins continuously.
 */
@Composable
fun RegCross(
    size: Dp = 20.dp,
    color: Color = Orange,
    strokeRatio: Float = 0.24f,
    active: Boolean = false,
    interactive: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(active, ThemeState.reducedMotion) {
        if (!active || ThemeState.reducedMotion) return@LaunchedEffect
        while (true) {
            delay(1400)
            step += 1
        }
    }
    val targetDeg = step * 90f
    val rot by animateFloatAsState(
        targetValue = targetDeg,
        animationSpec = if (ThemeState.reducedMotion) tween(0) else spring(dampingRatio = 0.72f, stiffness = 520f),
        label = "regcross",
    )
    Canvas(
        modifier
            .size(size)
            .graphicsLayer { rotationZ = rot }
            .then(
                if (interactive) Modifier.pointerInput(Unit) {
                    detectTapGestures {
                        haptic.performHapticFeedback(Hx.tick)
                        step += 1
                    }
                } else Modifier,
            ),
    ) {
        val arm = this.size.minDimension / 2f
        val half = ((this.size.minDimension * strokeRatio).coerceAtLeast(1.5.dp.toPx())) / 2f
        drawPath(crossPath(this.size.width / 2f, this.size.height / 2f, arm, half), color)
    }
}

/**
 * Clips text to its box and slides it straight up from the baseline on enter.
 * Respects ThemeState.reducedMotion by settling immediately.
 */
@Composable
fun BaselineReveal(
    key: Any = Unit,
    delayMs: Int = 0,
    durationMs: Int = 340,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val reduced = ThemeState.reducedMotion
    val p = remember(key) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(key, reduced) {
        if (reduced) { p.snapTo(1f); return@LaunchedEffect }
        p.snapTo(0f)
        if (delayMs > 0) delay(delayMs.toLong())
        p.animateTo(1f, tween(durationMs, easing = FastOutSlowInEasing))
    }
    Box(modifier.clipToBounds()) {
        Box(
            Modifier.graphicsLayer {
                translationY = (1f - p.value) * size.height * 1.05f
                alpha = (p.value * 1.4f).coerceIn(0.01f, 1f)
            },
        ) { content() }
    }
}

/**
 * Mechanical vertical counter slot for index numerals (`01`, `02`, `03`) and scores.
 */
@Composable
fun RollingIndex(
    value: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    val reduced = ThemeState.reducedMotion
    val p = remember(value) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(value, reduced) {
        if (reduced) { p.snapTo(1f); return@LaunchedEffect }
        p.snapTo(0f)
        p.animateTo(1f, tween(240, easing = FastOutSlowInEasing))
    }
    Box(modifier.clipToBounds()) {
        BasicText(
            value,
            Modifier.graphicsLayer {
                translationY = (1f - p.value) * size.height * 0.9f
            },
            style = style.copy(fontFeatureSettings = "tnum"),
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * Multi-column metadata row separated by razor-thin vertical rules (classic Swiss poster foot).
 */
@Composable
fun SwissMetaRow(
    columns: List<Pair<String, String>>,
    ink: Color,
    ruleColor: Color = ink.copy(alpha = 0.22f),
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        columns.forEachIndexed { i, (top, bottom) ->
            if (i > 0) {
                Box(Modifier.width(1.dp).fillMaxHeight().background(ruleColor))
            }
            Column(
                Modifier.weight(1f).padding(start = if (i == 0) 0.dp else 10.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                BasicText(top, style = geo(700, 9.sp, ink.copy(alpha = 0.65f), tracking = 0.9.sp), maxLines = 1)
                BasicText(bottom, style = sans(600, 11.sp, ink, line = 14.sp), maxLines = 2)
            }
        }
    }
}

/**
 * Three-pass risograph registration snap played over the root whenever the active theme changes
 * (or when previewing a friend's look). Zero draw work when idle.
 */
@Composable
fun RegistrationPlateOverlay() {
    val seq = ThemeState.plateSwitchSeq
    val haptic = LocalHapticFeedback.current
    val p = remember { Animatable(1f) }
    LaunchedEffect(seq) {
        if (seq == 0 || ThemeState.reducedMotion) return@LaunchedEffect
        haptic.performHapticFeedback(Hx.tick)
        p.snapTo(0f)
        p.animateTo(1f, tween(290, easing = LinearEasing))
    }
    if (p.value >= 1f) return
    val accent = Orange
    val ink = Black
    val paper = Paper
    Canvas(Modifier.fillMaxSize()) {
        val t = p.value
        // 0..0.38 plates sweep in out of register; 0.38..1.0 snap cleanly into lock and vanish
        val inv = (1f - t) * (1f - t)
        val bandH = size.height / 6f
        for (i in 0 until 6) {
            val dir = if (i % 2 == 0) 1f else -1f
            val delay = i * 0.045f
            val local = ((t - delay) / (1f - delay)).coerceIn(0f, 1f)
            val pass = if (local < 0.45f) local / 0.45f else 1f - (local - 0.45f) / 0.55f
            val w = size.width * (0.28f + 0.72f * pass) * (1f - local * 0.35f)
            val x = if (dir > 0) (1f - pass) * 28.dp.toPx() * -1f else size.width - w + (1f - pass) * 28.dp.toPx()
            val color = when (i % 3) {
                0 -> accent.copy(alpha = 0.72f * (1f - local))
                1 -> ink.copy(alpha = 0.55f * (1f - local))
                else -> paper.copy(alpha = 0.48f * (1f - local))
            }
            drawRect(color, Offset(x, i * bandH), Size(w, bandH + 1f))
        }
        // Thin horizontal registration hairlines snapping to center
        val offsetY = 14.dp.toPx() * inv
        drawRect(accent.copy(alpha = 0.9f * inv), Offset(0f, size.height * 0.5f - offsetY), Size(size.width, 2.dp.toPx()))
        drawRect(paper.copy(alpha = 0.8f * inv), Offset(0f, size.height * 0.5f + offsetY), Size(size.width, 1.dp.toPx()))
    }
}

/**
 * Slim Swiss banner shown at the top whenever you are previewing a friend's theme.
 * Lets you adopt it permanently or return to your own with one tap.
 */
@Composable
fun PreviewBanner(onKeep: (ThemeChoice) -> Unit) {
    val active = ThemeState.preview ?: return
    val (name, choice) = active
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val onAcc = OnAccent
    Row(
        Modifier
            .fillMaxWidth()
            .background(Orange)
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RegCross(12.dp, onAcc, active = true)
        Spacer(Modifier.width(8.dp))
        BasicText(
            "WEARING $name · ${choice.resolvedPreset().label}",
            Modifier.weight(1f),
            style = geo(700, 10.sp, onAcc, tracking = 1.sp),
            maxLines = 1,
        )
        BasicText(
            "KEEP",
            Modifier
                .border(1.dp, onAcc)
                .pointerInput(name, choice) {
                    detectTapGestures {
                        haptic.performHapticFeedback(Hx.open)
                        ThemeState.applyOwn(ctx, choice)
                        onKeep(choice)
                    }
                }
                .padding(horizontal = 9.dp, vertical = 4.dp),
            style = geo(700, 9.sp, onAcc, tracking = 1.sp),
        )
        Spacer(Modifier.width(8.dp))
        BasicText(
            "EXIT",
            Modifier
                .background(onAcc)
                .pointerInput(Unit) {
                    detectTapGestures {
                        haptic.performHapticFeedback(Hx.tick)
                        ThemeState.clearPreview()
                    }
                }
                .padding(horizontal = 9.dp, vertical = 4.dp),
            style = geo(700, 9.sp, Orange, tracking = 1.sp),
        )
    }
}
