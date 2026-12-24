package app.taiga

import android.graphics.Paint
import android.graphics.Typeface
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private val BALL_COLORS = mapOf(
    0 to Color(0xFFF6F4EE),
    1 to Color(0xFFD9A326),
    2 to Color(0xFF28559A),
    3 to Color(0xFFC23B2B),
    4 to Color(0xFF5D3A7A),
    5 to Color(0xFFD46A28),
    6 to Color(0xFF2B6F4B),
    7 to Color(0xFF7A2D2D),
    8 to Color(0xFF1A1A1A),
    9 to Color(0xFFD9A326),
    10 to Color(0xFF28559A),
    11 to Color(0xFFC23B2B),
    12 to Color(0xFF5D3A7A),
    13 to Color(0xFFD46A28),
    14 to Color(0xFF2B6F4B),
    15 to Color(0xFF7A2D2D),
)

private enum class PoolCard { NONE, ANGLE, SPIN }

private fun respotCueIfMissing(balls: List<Pool3D.Ball>): Pair<List<Pool3D.Ball>, Boolean> {
    val cue = balls.firstOrNull { it.id == 0 } ?: return balls to false
    if (cue.status == Pool3D.BallStatus.ON_TABLE) return balls to false
    val spots = listOf(
        -Pool3D.HALF_W * 0.50 to 0.0,
        -Pool3D.HALF_W * 0.50 to 0.16,
        -Pool3D.HALF_W * 0.50 to -0.16,
        -Pool3D.HALF_W * 0.30 to 0.0,
        0.0 to 0.0,
    )
    val chosen = spots.firstOrNull { (sx, sy) ->
        balls.none { it.id != 0 && it.status == Pool3D.BallStatus.ON_TABLE && hypot(it.x - sx, it.y - sy) < Pool3D.BALL_R * 2.3 }
    } ?: (-Pool3D.HALF_W * 0.50 to 0.0)
    val updated = balls.map {
        if (it.id == 0) Pool3D.Ball(0, chosen.first, chosen.second) else it
    }
    return updated to true
}

private fun summarizeShot(result: Pool3D.ShotResult, respotted: Boolean): List<Pair<String, Boolean>> {
    val chips = mutableListOf<Pair<String, Boolean>>()
    val hopMm = ((result.maxCueHeight - Pool3D.BALL_R) * 1000.0).roundToInt()
    if (hopMm >= 10) chips.add("HOP ${hopMm}MM" to true)
    if (result.clearedIds.isNotEmpty()) {
        val list = result.clearedIds.sorted().joinToString(",") { "#$it" }
        chips.add("CLEARED $list" to true)
    }
    val offBalls = result.events.filterIsInstance<Pool3D.ShotEvent.OffTable>().map { it.ballId }.distinct()
    if (offBalls.isNotEmpty()) {
        val label = if (0 in offBalls) "OFF TABLE" else "OFF #${offBalls.joinToString(",")}"
        chips.add(label to true)
    }
    val pocketed = result.events.filterIsInstance<Pool3D.ShotEvent.Pocketed>().map { it.ballId }.distinct()
    if (0 in pocketed) chips.add("SCRATCH" to true)
    val objPotted = pocketed.filter { it != 0 }
    if (objPotted.isNotEmpty()) chips.add("POTTED #${objPotted.joinToString(",")}" to false)
    if (result.firstHitId == null && offBalls.isEmpty() && pocketed.isEmpty()) chips.add("NO HIT" to false)
    if (respotted) chips.add("RE-SPOTTED" to false)
    if (chips.isEmpty()) chips.add("CLEAN ROLL" to false)
    return chips.take(3)
}

@Composable
fun Pool3DScreen(who: String?, onBack: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val bg = StageBg
    val ink = StageInk
    val accent = Orange
    val onAccent = OnAccent
    val hair = ink.copy(alpha = 0.22f)
    val muted = ink.copy(alpha = 0.56f)
    val tableHaze = rememberHazeState()
    val frostStyle = remember { HazeBlurStyle { blurRadius(26.dp) } }
    val pillStyle = remember { HazeBlurStyle { blurRadius(20.dp) } }
    val cardBg = bg.copy(alpha = if (bg.luminance() > 0.45f) 0.72f else 0.68f)

    // Equal weight for all scenarios: start cleanly on RACK with lowest legal pitch and centered tip
    var preset by remember { mutableStateOf(Pool3D.Preset.RACK) }
    var balls by remember { mutableStateOf(Pool3D.presetBalls(Pool3D.Preset.RACK)) }
    var aimYaw by remember { mutableDoubleStateOf(0.0) } // 0 rad = +X = straight up portrait table
    var elevDeg by remember { mutableDoubleStateOf(Pool3D.cueConstraint(Pool3D.presetBalls(Pool3D.Preset.RACK), 0.0).minElevationDeg) }
    var tipX by remember { mutableDoubleStateOf(0.0) }
    var tipY by remember { mutableDoubleStateOf(0.0) }

    var activeShot by remember { mutableStateOf<Pool3D.ShotResult?>(null) }
    var playFrame by remember { mutableIntStateOf(0) }
    var lastTrail by remember { mutableStateOf<List<Pool3D.BallSnap>>(emptyList()) }
    var summary by remember { mutableStateOf<List<Pair<String, Boolean>>>(emptyList()) }
    var lastOffCue by remember { mutableStateOf<Pool3D.BallSnap?>(null) }
    var openCard by remember { mutableStateOf(PoolCard.NONE) }
    var livePull by remember { mutableDoubleStateOf(0.0) }

    val shooting = activeShot != null
    val constraint = remember(balls, aimYaw) { Pool3D.cueConstraint(balls, aimYaw) }
    val effectiveElev = elevDeg.coerceIn(constraint.minElevationDeg, 75.0)
    val effectiveTipY = tipY.coerceIn(constraint.minTipY, 0.75)

    // Hardware back closes an open floating card before exiting the screen
    BackHandler {
        if (openCard != PoolCard.NONE) openCard = PoolCard.NONE else onBack()
    }

    // Rise tip up automatically if center is blocked; clamp pitch upward when rail/ball obstructs
    LaunchedEffect(constraint.minElevationDeg, constraint.minTipY) {
        if (elevDeg < constraint.minElevationDeg) elevDeg = constraint.minElevationDeg
        if (tipY < constraint.minTipY) tipY = constraint.minTipY
    }

    fun applyPreset(p: Pool3D.Preset) {
        haptic.performHapticFeedback(Hx.tick)
        val b = Pool3D.presetBalls(p)
        val c = Pool3D.cueConstraint(b, 0.0)
        preset = p
        balls = b
        aimYaw = 0.0
        elevDeg = c.minElevationDeg          // lowest possible angle in every scenario
        tipX = 0.0                           // center by default...
        tipY = 0.0.coerceAtLeast(c.minTipY)  // ...unless blocked, then rise up
        activeShot = null
        playFrame = 0
        lastTrail = emptyList()
        summary = emptyList()
        lastOffCue = null
        openCard = PoolCard.NONE
    }

    fun fireShot(power: Double) {
        if (shooting) return
        openCard = PoolCard.NONE
        val shot = Pool3D.simulate(
            balls,
            Pool3D.ShotInput(
                aimYaw = aimYaw,
                elevationDeg = effectiveElev,
                tipX = tipX,
                tipY = effectiveTipY,
                power = power.coerceIn(0.08, 1.0),
            ),
        )
        playFrame = 0
        lastOffCue = null
        summary = emptyList()
        activeShot = shot
    }

    LaunchedEffect(activeShot) {
        val shot = activeShot ?: return@LaunchedEffect
        val frames = shot.frames
        if (frames.size <= 1) {
            activeShot = null
            return@LaunchedEffect
        }
        val frameDurationNs = 16_666_667L // 5 substeps at 300 Hz = 1/60 s
        val startNs = withFrameNanos { it }
        var lastIdx = 0
        val hasJump = shot.maxCueHeight > Pool3D.BALL_R * 1.45
        if (hasJump) haptic.performHapticFeedback(Hx.open) else haptic.performHapticFeedback(Hx.tick)

        while (true) {
            val nowNs = withFrameNanos { it }
            val idx = ((nowNs - startNs) / frameDurationNs).toInt().coerceIn(0, frames.lastIndex)
            if (idx != lastIdx) {
                playFrame = idx
                lastIdx = idx
            }
            if (idx >= frames.lastIndex) break
        }

        lastTrail = frames.mapNotNull { f -> f.firstOrNull { it.id == 0 } }
        val cueFinal = shot.finalBalls.firstOrNull { it.id == 0 }
        lastOffCue = if (cueFinal != null && cueFinal.status == Pool3D.BallStatus.OFF_TABLE) {
            Pool3D.BallSnap(0, cueFinal.x.toFloat(), cueFinal.y.toFloat(), cueFinal.z.toFloat(), cueFinal.status)
        } else null

        val (settled, respotted) = respotCueIfMissing(shot.finalBalls)
        summary = summarizeShot(shot, respotted)
        val notable = shot.clearedIds.isNotEmpty() ||
            shot.events.any { it is Pool3D.ShotEvent.Pocketed || it is Pool3D.ShotEvent.OffTable }
        if (notable) haptic.performHapticFeedback(Hx.open) else haptic.performHapticFeedback(Hx.land)
        balls = settled
        activeShot = null
    }

    val shownBalls: List<Pool3D.BallSnap> = activeShot?.let { s ->
        s.frames.getOrElse(playFrame) { s.frames.last() }
    } ?: balls.map { Pool3D.BallSnap(it.id, it.x.toFloat(), it.y.toFloat(), it.z.toFloat(), it.status) }

    val shownTrail: List<Pool3D.BallSnap> = activeShot?.let { s ->
        s.frames.take((playFrame + 1).coerceAtMost(s.frames.size)).mapNotNull { f -> f.firstOrNull { it.id == 0 } }
    } ?: lastTrail

    Box(Modifier.fillMaxSize().background(bg)) {
        // Everything behind the frosted floating cards & bottom pills is captured in tableHaze
        Column(
            Modifier
                .fillMaxSize()
                .hazeSource(tableHaze)
                .background(bg)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp)
                .padding(top = 6.dp, bottom = 10.dp),
        ) {
            // ── Compact Top Header ──
            Row(Modifier.fillMaxWidth().height(38.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .border(1.dp, hair, CircleShape)
                        .press("back") { onBack() },
                    contentAlignment = Alignment.Center,
                ) {
                    Arrow(Dir.W, 18.dp, ink)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        BasicText("POOL 3D", style = geo(700, 11.sp, accent, tracking = 1.6.sp))
                        if (who != null) BasicText("· $who", style = geo(600, 10.sp, muted, tracking = 1.1.sp))
                    }
                    BasicText(
                        if (constraint.reason != null) {
                            "Min ${constraint.minElevationDeg.roundToInt()}° (${constraint.reason.lowercase()})"
                        } else {
                            preset.hint
                        },
                        style = sans(500, 10.5.sp, muted, line = 12.sp),
                        maxLines = 1,
                    )
                }
                Box(
                    Modifier
                        .height(32.dp)
                        .border(1.dp, hair, RoundedCornerShape(8.dp))
                        .press("reset") { applyPreset(preset) }
                        .padding(horizontal = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText("RESET", style = geo(700, 9.5.sp, ink, tracking = 1.2.sp))
                }
            }

            Spacer(Modifier.height(8.dp))

            // ── Equal-weight scenario selector ──
            Row(
                Modifier.fillMaxWidth().height(30.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Pool3D.Preset.entries.forEach { p ->
                    val on = preset == p
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(6.dp))
                            .then(if (on) Modifier.background(ink) else Modifier.border(1.dp, hair, RoundedCornerShape(6.dp)))
                            .press(p.id) { applyPreset(p) },
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            p.label,
                            style = geo(700, 9.5.sp, if (on) bg else ink, tracking = 1.3.sp),
                            maxLines = 1,
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // ── Main Resting Arena: BIG Portrait Table (left) + Centered Power Lever (right) ──
            Row(
                Modifier.weight(1f).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier.weight(1f).fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    PortraitPoolTableCanvas(
                        balls = shownBalls,
                        trail = shownTrail,
                        lastOffCue = if (!shooting) lastOffCue else null,
                        aimYaw = aimYaw,
                        elevDeg = effectiveElev,
                        tipX = tipX,
                        tipY = effectiveTipY,
                        constraint = constraint,
                        shooting = shooting,
                        bg = bg,
                        ink = ink,
                        accent = accent,
                        onAim = { newYaw ->
                            aimYaw = newYaw
                            if (lastTrail.isNotEmpty()) lastTrail = emptyList()
                            if (summary.isNotEmpty()) summary = emptyList()
                            if (lastOffCue != null) lastOffCue = null
                        },
                    )
                }

                // Vertical pull-down power lever centered vertically on the right
                Box(
                    Modifier.width(56.dp).fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    VerticalPowerLever(
                        ink = ink,
                        accent = accent,
                        hair = hair,
                        muted = muted,
                        enabled = !shooting && openCard == PoolCard.NONE,
                        onPullChange = { livePull = it },
                        onShoot = { power ->
                            livePull = 0.0
                            fireShot(power)
                        },
                    )
                }
            }

            Spacer(Modifier.height(74.dp)) // room for floating bottom Angle pill + small Spin ball
        }

        // ── Bottom Floating Frosted Bar (Angle pill on left, status in middle, small Spin ball on right) ──
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Cue Angle pill (matches 56dp height of the ball button on the right)
            CueAnglePill(
                elevDeg = effectiveElev,
                constraint = constraint,
                active = openCard == PoolCard.ANGLE,
                haze = tableHaze,
                style = pillStyle,
                cardBg = cardBg,
                ink = ink,
                accent = accent,
                onTap = {
                    haptic.performHapticFeedback(Hx.tick)
                    openCard = if (openCard == PoolCard.ANGLE) PoolCard.NONE else PoolCard.ANGLE
                },
            )

            // Quiet inline status chip between controls
            Box(Modifier.weight(1f).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                when {
                    shooting -> {
                        val liveCue = shownBalls.firstOrNull { it.id == 0 }
                        val hopMm = liveCue?.let { ((it.z - Pool3D.BALL_R) * 1000.0).coerceAtLeast(0.0).roundToInt() } ?: 0
                        StatusChip(if (hopMm >= 8) "Z +${hopMm}MM" else "IN MOTION", accent, cardBg, tableHaze, pillStyle, true)
                    }
                    livePull >= 0.04 -> {
                        StatusChip("PULL ${(livePull * 100).roundToInt()}%", accent, cardBg, tableHaze, pillStyle, true)
                    }
                    summary.isNotEmpty() -> {
                        val first = summary.first()
                        val text = summary.joinToString(" · ") { it.first }
                        StatusChip(text, if (first.second) accent else ink, cardBg, tableHaze, pillStyle, first.second)
                    }
                    else -> {
                        BasicText("AIM · PULL LEVER", style = geo(600, 9.sp, muted, tracking = 1.1.sp), maxLines = 1)
                    }
                }
            }

            // Small Cue-Ball Hit Area (56dp circle, bottom right matching bloob.io)
            SmallTipBallButton(
                tipX = tipX,
                tipY = effectiveTipY,
                minTipY = constraint.minTipY,
                active = openCard == PoolCard.SPIN,
                haze = tableHaze,
                style = pillStyle,
                ink = ink,
                accent = accent,
                onTap = {
                    haptic.performHapticFeedback(Hx.tick)
                    openCard = if (openCard == PoolCard.SPIN) PoolCard.NONE else PoolCard.SPIN
                },
            )
        }

        // ── Frosted Floating Settings Cards (Cue Angle & Spin) ──
        if (openCard != PoolCard.NONE) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.24f))
                    .pointerInput(Unit) { detectTapGestures { openCard = PoolCard.NONE } },
            ) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 80.dp)
                        .pointerInput(Unit) { detectTapGestures { } }, // consume taps inside card
                ) {
                    when (openCard) {
                        PoolCard.ANGLE -> FrostedAngleCard(
                            elevDeg = effectiveElev,
                            constraint = constraint,
                            haze = tableHaze,
                            style = frostStyle,
                            cardBg = cardBg,
                            ink = ink,
                            accent = accent,
                            onAccent = onAccent,
                            hair = hair,
                            muted = muted,
                            onChange = { elevDeg = it },
                            onDone = { openCard = PoolCard.NONE },
                        )
                        PoolCard.SPIN -> FrostedSpinCard(
                            tipX = tipX,
                            tipY = effectiveTipY,
                            minTipY = constraint.minTipY,
                            haze = tableHaze,
                            style = frostStyle,
                            cardBg = cardBg,
                            ink = ink,
                            accent = accent,
                            hair = hair,
                            muted = muted,
                            onChange = { x, y ->
                                tipX = x
                                tipY = y
                            },
                            onDone = { openCard = PoolCard.NONE },
                        )
                        PoolCard.NONE -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusChip(
    text: String,
    textColor: Color,
    cardBg: Color,
    haze: HazeState,
    style: HazeBlurStyle,
    highlight: Boolean,
) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .hazeBlur(input = HazeInput.Backdrop(haze), style = style)
            .background(cardBg)
            .border(1.dp, if (highlight) textColor.copy(alpha = 0.45f) else textColor.copy(alpha = 0.22f), RoundedCornerShape(50))
            .padding(horizontal = 11.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(text, style = geo(700, 9.sp, textColor, tracking = 0.9.sp), maxLines = 1)
    }
}

@Composable
private fun CueAnglePill(
    elevDeg: Double,
    constraint: Pool3D.CueConstraint,
    active: Boolean,
    haze: HazeState,
    style: HazeBlurStyle,
    cardBg: Color,
    ink: Color,
    accent: Color,
    onTap: () -> Unit,
) {
    val locked = constraint.reason != null
    val borderCol = if (active) accent else if (locked) accent.copy(alpha = 0.55f) else ink.copy(alpha = 0.28f)
    Row(
        Modifier
            .height(56.dp)
            .clip(RoundedCornerShape(50))
            .hazeBlur(input = HazeInput.Backdrop(haze), style = style)
            .background(cardBg)
            .border(1.2.dp, borderCol, RoundedCornerShape(50))
            .pointerInput(Unit) { detectTapGestures { onTap() } }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Mini side-profile cue pitch glyph
        Canvas(Modifier.size(width = 28.dp, height = 22.dp)) {
            val baseY = size.height * 0.80f
            val ballC = Offset(size.width * 0.78f, baseY - 4.dp.toPx())
            drawLine(ink.copy(alpha = 0.4f), Offset(0f, baseY), Offset(size.width, baseY), strokeWidth = 1.dp.toPx())
            val rad = Math.toRadians(elevDeg)
            val len = size.width * 0.62f
            val tip = Offset(ballC.x - (cos(rad) * 5.dp.toPx()).toFloat(), ballC.y - (sin(rad) * 5.dp.toPx()).toFloat())
            val butt = Offset(ballC.x - (cos(rad) * len).toFloat(), ballC.y - (sin(rad) * len).toFloat())
            drawLine(if (locked || active) accent else ink, tip, butt, strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(Color(0xFFF6F4EE), radius = 4.dp.toPx(), center = ballC)
            drawCircle(ink.copy(alpha = 0.7f), radius = 4.dp.toPx(), center = ballC, style = Stroke(0.9.dp.toPx()))
        }
        Column {
            BasicText("${elevDeg.roundToInt()}°", style = geo(700, 13.sp, if (locked || active) accent else ink, tracking = 0.4.sp))
            BasicText(
                if (locked) "LOCK" else "ANGLE",
                style = geo(700, 7.5.sp, if (locked) accent else ink.copy(alpha = 0.55f), tracking = 1.1.sp),
            )
        }
    }
}

@Composable
private fun SmallTipBallButton(
    tipX: Double,
    tipY: Double,
    minTipY: Double,
    active: Boolean,
    haze: HazeState,
    style: HazeBlurStyle,
    ink: Color,
    accent: Color,
    onTap: () -> Unit,
) {
    Box(
        Modifier
            .size(56.dp)
            .clip(CircleShape)
            .hazeBlur(input = HazeInput.Backdrop(haze), style = style)
            .border(1.5.dp, if (active) accent else ink.copy(alpha = 0.35f), CircleShape)
            .pointerInput(Unit) { detectTapGestures { onTap() } },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val r = size.width * 0.43f
            val circle = Path().apply { addOval(Rect(cx - r, cy - r, cx + r, cy + r)) }
            drawCircle(Color(0xFFF6F4EE), radius = r, center = Offset(cx, cy))
            if (minTipY > -0.74) {
                val blockY = cy - (minTipY.toFloat() * r)
                clipPath(circle) {
                    drawRect(accent.copy(alpha = 0.25f), topLeft = Offset(cx - r, blockY), size = Size(r * 2f, r * 2f))
                    drawLine(accent, Offset(cx - r, blockY), Offset(cx + r, blockY), strokeWidth = 1.2.dp.toPx())
                }
            }
            drawLine(Color.Black.copy(alpha = 0.16f), Offset(cx - r, cy), Offset(cx + r, cy), strokeWidth = 0.8f)
            drawLine(Color.Black.copy(alpha = 0.16f), Offset(cx, cy - r), Offset(cx, cy + r), strokeWidth = 0.8f)
            val tx = cx + (tipX.toFloat() * r)
            val ty = cy - (tipY.toFloat() * r)
            val arm = 4.dp.toPx()
            drawLine(accent, Offset(tx - arm, ty), Offset(tx + arm, ty), strokeWidth = 1.8.dp.toPx())
            drawLine(accent, Offset(tx, ty - arm), Offset(tx, ty + arm), strokeWidth = 1.8.dp.toPx())
        }
    }
}

@Composable
private fun VerticalPowerLever(
    ink: Color,
    accent: Color,
    hair: Color,
    muted: Color,
    enabled: Boolean,
    onPullChange: (Double) -> Unit,
    onShoot: (Double) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val pullAnim = remember { Animatable(0f) }
    var dragging by remember { mutableStateOf(false) }
    var lastQuarter by remember { mutableIntStateOf(0) }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        BasicText(
            if (dragging || pullAnim.value > 0.03f) "${(pullAnim.value * 100).roundToInt()}%" else "PWR",
            style = geo(700, 10.sp, if (dragging) accent else muted, tracking = 1.1.sp),
        )
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier
                .width(46.dp)
                .height(256.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(ink.copy(alpha = 0.06f))
                .border(1.dp, if (dragging) accent.copy(alpha = 0.7f) else hair, RoundedCornerShape(12.dp))
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectDragGestures(
                        onDragStart = { start ->
                            dragging = true
                            lastQuarter = 0
                            val p = (start.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            scope.launch { pullAnim.snapTo(p) }
                            onPullChange(p.toDouble())
                        },
                        onDragCancel = {
                            dragging = false
                            onPullChange(0.0)
                            scope.launch { pullAnim.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow)) }
                        },
                        onDragEnd = {
                            val power = pullAnim.value
                            dragging = false
                            onPullChange(0.0)
                            scope.launch { pullAnim.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium)) }
                            if (power >= 0.08f) {
                                onShoot(power.toDouble())
                            }
                        },
                    ) { change, _ ->
                        change.consume()
                        val p = (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val q = (p * 4f).toInt()
                        if (q != lastQuarter) {
                            haptic.performHapticFeedback(Hx.tick)
                            lastQuarter = q
                        }
                        scope.launch { pullAnim.snapTo(p) }
                        onPullChange(p.toDouble())
                    }
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val p = pullAnim.value.coerceIn(0f, 1f)
                val fillH = size.height * p
                // Brushed horizontal grooves (inspired by bloob.io's power lever)
                val step = 7.dp.toPx()
                var y = step
                while (y < size.height - 2.dp.toPx()) {
                    drawLine(ink.copy(alpha = 0.14f), Offset(6.dp.toPx(), y), Offset(size.width - 6.dp.toPx(), y), strokeWidth = 1.dp.toPx())
                    y += step
                }
                if (fillH > 1f) {
                    drawRect(accent.copy(alpha = 0.28f), topLeft = Offset.Zero, size = Size(size.width, fillH))
                    drawLine(accent, Offset(0f, fillH), Offset(size.width, fillH), strokeWidth = 3.dp.toPx())
                } else {
                    // Subtle resting handle near top
                    val hy = 16.dp.toPx()
                    drawLine(accent, Offset(8.dp.toPx(), hy), Offset(size.width - 8.dp.toPx(), hy), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        BasicText("↓ PULL", style = geo(700, 8.sp, muted, tracking = 0.9.sp))
    }
}

@Composable
private fun PortraitPoolTableCanvas(
    balls: List<Pool3D.BallSnap>,
    trail: List<Pool3D.BallSnap>,
    lastOffCue: Pool3D.BallSnap?,
    aimYaw: Double,
    elevDeg: Double,
    tipX: Double,
    tipY: Double,
    constraint: Pool3D.CueConstraint,
    shooting: Boolean,
    bg: Color,
    ink: Color,
    accent: Color,
    onAim: (Double) -> Unit,
) {
    val lightBg = bg.luminance() > 0.45f
    val cloth = if (lightBg) Color(0xFFE7E4DC) else Color(0xFF1A211D)
    val railFill = if (lightBg) Color(0xFF20201E) else Color(0xFF0E110F)
    val railStroke = ink.copy(alpha = 0.28f)
    val numPaint = remember(ink) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
    }

    // Rotate physics table 90 deg so the long side (2.24m, X) matches portrait height!
    // Mapping: screenX = cx + physY * scale, screenY = cy - physX * scale
    Box(
        Modifier
            .fillMaxHeight()
            .aspectRatio(0.55f, matchHeightConstraintsFirst = true)
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, ink.copy(alpha = 0.28f), RoundedCornerShape(10.dp))
            .background(railFill)
            .pointerInput(balls, shooting) {
                if (shooting) return@pointerInput
                fun updateAim(pos: Offset) {
                    val cue = balls.firstOrNull { it.id == 0 && it.status == Pool3D.BallStatus.ON_TABLE } ?: return
                    val pad = size.width * 0.085f
                    val innerW = (size.width - pad * 2f).coerceAtLeast(1f)
                    val innerH = (size.height - pad * 2f).coerceAtLeast(1f)
                    val scale = minOf(innerW / (Pool3D.HALF_H.toFloat() * 2f), innerH / (Pool3D.HALF_W.toFloat() * 2f))
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val physX = -(pos.y - cy) / scale
                    val physY = (pos.x - cx) / scale
                    val dx = physX - cue.x
                    val dy = physY - cue.y
                    if (hypot(dx, dy) > 0.03f) {
                        onAim(atan2(dy.toDouble(), dx.toDouble()))
                    }
                }
                detectTapGestures { updateAim(it) }
            }
            .pointerInput(balls, shooting) {
                if (shooting) return@pointerInput
                detectDragGestures { change, _ ->
                    change.consume()
                    val cue = balls.firstOrNull { it.id == 0 && it.status == Pool3D.BallStatus.ON_TABLE } ?: return@detectDragGestures
                    val pad = size.width * 0.085f
                    val innerW = (size.width - pad * 2f).coerceAtLeast(1f)
                    val innerH = (size.height - pad * 2f).coerceAtLeast(1f)
                    val scale = minOf(innerW / (Pool3D.HALF_H.toFloat() * 2f), innerH / (Pool3D.HALF_W.toFloat() * 2f))
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val physX = -(change.position.y - cy) / scale
                    val physY = (change.position.x - cx) / scale
                    val dx = physX - cue.x
                    val dy = physY - cue.y
                    if (hypot(dx, dy) > 0.03f) {
                        onAim(atan2(dy.toDouble(), dx.toDouble()))
                    }
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val pad = size.width * 0.085f
            val innerW = (size.width - pad * 2f).coerceAtLeast(1f)
            val innerH = (size.height - pad * 2f).coerceAtLeast(1f)
            val scale = minOf(innerW / (Pool3D.HALF_H.toFloat() * 2f), innerH / (Pool3D.HALF_W.toFloat() * 2f))
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val tw = Pool3D.HALF_H.toFloat() * 2f * scale // width = short side
            val th = Pool3D.HALF_W.toFloat() * 2f * scale // height = long side
            val tLeft = cx - tw * 0.5f
            val tTop = cy - th * 0.5f
            val ballR = Pool3D.BALL_R.toFloat() * scale

            fun toScreen(physX: Float, physY: Float) = Offset(cx + physY * scale, cy - physX * scale)

            // Playing surface
            drawRect(cloth, topLeft = Offset(tLeft, tTop), size = Size(tw, th))
            drawRect(railStroke, topLeft = Offset(tLeft, tTop), size = Size(tw, th), style = Stroke(1.2.dp.toPx()))

            // Head string (bottom quarter), center line, center & foot spots
            val markInk = if (lightBg) Color(0xFF1A1A1A).copy(alpha = 0.14f) else Color(0xFFF6F4EE).copy(alpha = 0.13f)
            val headY = cy + Pool3D.HALF_W.toFloat() * 0.50f * scale
            drawLine(markInk, Offset(tLeft, headY), Offset(tLeft + tw, headY), strokeWidth = 1f)
            drawLine(markInk, Offset(tLeft, cy), Offset(tLeft + tw, cy), strokeWidth = 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f)))
            drawCircle(markInk, radius = 3.dp.toPx(), center = Offset(cx, cy))
            drawCircle(markInk, radius = 2.5.dp.toPx(), center = toScreen(Pool3D.HALF_W.toFloat() * 0.45f, 0f))

            // Rail diamonds along vertical long rails and horizontal short rails
            val diamondColor = Color(0xFFF6F4EE).copy(alpha = 0.35f)
            for (i in 1..7) {
                if (i == 4) continue
                val dy = tTop + th * (i / 8f)
                drawCircle(diamondColor, radius = 1.6.dp.toPx(), center = Offset(tLeft - pad * 0.48f, dy))
                drawCircle(diamondColor, radius = 1.6.dp.toPx(), center = Offset(tLeft + tw + pad * 0.48f, dy))
            }
            for (i in 1..3) {
                val dx = tLeft + tw * (i / 4f)
                drawCircle(diamondColor, radius = 1.6.dp.toPx(), center = Offset(dx, tTop - pad * 0.48f))
                drawCircle(diamondColor, radius = 1.6.dp.toPx(), center = Offset(dx, tTop + th + pad * 0.48f))
            }

            // Pockets
            val pR = Pool3D.POCKET_R.toFloat() * scale * 0.85f
            Pool3D.POCKETS.forEach { (px, py) ->
                val p = toScreen(px.toFloat(), py.toFloat())
                drawCircle(Color(0xFF070707), radius = pR, center = p)
                drawCircle(accent.copy(alpha = 0.28f), radius = pR, center = p, style = Stroke(1f))
            }

            // Trajectory trail (dashed on cloth, solid accent when airborne)
            if (trail.size >= 2) {
                for (i in 1 until trail.size) {
                    val a = trail[i - 1]
                    val b = trail[i]
                    if (a.status == Pool3D.BallStatus.POCKETED || b.status == Pool3D.BallStatus.POCKETED) continue
                    val airborne = maxOf(a.z, b.z) > Pool3D.BALL_R.toFloat() * 1.25f
                    val col = if (airborne) accent else (if (lightBg) Color(0xFF161614).copy(alpha = 0.34f) else Color.White.copy(alpha = 0.34f))
                    val boost = ((maxOf(a.z, b.z) - Pool3D.BALL_R.toFloat()) / Pool3D.BALL_R.toFloat()).coerceIn(0f, 4f)
                    drawLine(
                        color = col,
                        start = toScreen(a.x, a.y),
                        end = toScreen(b.x, b.y),
                        strokeWidth = if (airborne) (1.8f + boost * 0.7f).dp.toPx() else 1.2.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = if (airborne) null else PathEffect.dashPathEffect(floatArrayOf(5f, 5f)),
                    )
                }
            }

            // Aim line, ghost ball & foreshortened cue shaft
            val cue = balls.firstOrNull { it.id == 0 && it.status == Pool3D.BallStatus.ON_TABLE }
            if (!shooting && cue != null) {
                val cuePos = toScreen(cue.x, cue.y)
                val fxPhys = cos(aimYaw).toFloat()
                val fyPhys = sin(aimYaw).toFloat()
                val aimEnd = findFirstRayContact(balls, cue, fxPhys, fyPhys)
                val aimCol = if (lightBg) Color(0xFF161614).copy(alpha = 0.45f) else Color(0xFFF6F4EE).copy(alpha = 0.48f)
                drawLine(aimCol, cuePos, toScreen(aimEnd.first, aimEnd.second), strokeWidth = 1.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 6f)))
                drawCircle(
                    if (elevDeg > 15.0) accent.copy(alpha = 0.75f) else aimCol,
                    radius = ballR,
                    center = toScreen(aimEnd.first, aimEnd.second),
                    style = Stroke(1.2.dp.toPx()),
                )

                // Forward direction on screen: (fyPhys, -fxPhys)
                val sx = fyPhys
                val sy = -fxPhys
                val shaftLen = (0.58f * scale) * cos(Math.toRadians(elevDeg)).toFloat().coerceAtLeast(0.28f)
                val tipGap = ballR * 1.45f
                val sStart = Offset(cuePos.x - sx * tipGap, cuePos.y - sy * tipGap)
                val sEnd = Offset(cuePos.x - sx * (tipGap + shaftLen), cuePos.y - sy * (tipGap + shaftLen))
                drawLine(Color(0xFF0A0A0A).copy(alpha = 0.25f), sStart + Offset(2f, 3f), sEnd + Offset(2f, 3f), strokeWidth = 5.dp.toPx(), cap = StrokeCap.Round)
                drawLine(if (lightBg) Color(0xFF282623) else Color(0xFFE7E2D8), sStart, sEnd, strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
                drawLine(accent, sStart, Offset(cuePos.x - sx * (tipGap + 8.dp.toPx()), cuePos.y - sy * (tipGap + 8.dp.toPx())), strokeWidth = 4.2.dp.toPx(), cap = StrokeCap.Round)

                if (constraint.reason != null) {
                    val tailDeg = Math.toDegrees(atan2((-sy).toDouble(), (-sx).toDouble())).toFloat()
                    drawArc(
                        color = accent,
                        startAngle = tailDeg - 32f,
                        sweepAngle = 64f,
                        useCenter = false,
                        topLeft = Offset(cuePos.x - ballR * 1.9f, cuePos.y - ballR * 1.9f),
                        size = Size(ballR * 3.8f, ballR * 3.8f),
                        style = Stroke(1.8.dp.toPx()),
                    )
                }
            }

            // Shadows + airborne ground rings
            val activeBalls = balls.filter { it.status == Pool3D.BallStatus.ON_TABLE }.sortedBy { it.z }
            activeBalls.forEach { b ->
                val h = (b.z - Pool3D.BALL_R.toFloat()).coerceAtLeast(0f)
                val ground = toScreen(b.x, b.y)
                val shadowOff = Offset(h * scale * 0.55f + 1.5f, h * scale * 0.72f + 2f)
                val shadowScale = (1f - h / (Pool3D.BALL_R.toFloat() * 14f)).coerceIn(0.62f, 1f)
                drawCircle(
                    Color.Black.copy(alpha = (0.34f - h / (Pool3D.BALL_R.toFloat() * 18f)).coerceIn(0.12f, 0.34f)),
                    radius = ballR * shadowScale,
                    center = ground + shadowOff,
                )
                if (b.z > Pool3D.BALL_R.toFloat() * 1.35f) {
                    drawCircle(accent.copy(alpha = 0.75f), radius = ballR * 1.15f, center = ground, style = Stroke(1.2.dp.toPx()))
                }
            }

            // Balls (sorted by height so jumping balls paint cleanly above blockers)
            activeBalls.forEach { b ->
                val h = (b.z - Pool3D.BALL_R.toFloat()).coerceAtLeast(0f)
                val ground = toScreen(b.x, b.y)
                val liftPx = h * scale * 0.58f
                val center = Offset(ground.x, ground.y - liftPx)
                val visR = ballR * (1f + (h / Pool3D.BALL_R.toFloat()) * 0.13f).coerceAtMost(1.62f)
                drawPoolBall(b.id, center, visR, accent, tipX, tipY, shooting, numPaint)
                if (b.z > Pool3D.BALL_R.toFloat() * 1.35f) {
                    drawLine(accent.copy(alpha = 0.55f), ground, center, strokeWidth = 1.dp.toPx())
                }
            }

            // Off-table ghost marker outside the rail
            val offToShow = buildList {
                balls.filter { it.status == Pool3D.BallStatus.OFF_TABLE }.forEach { add(it) }
                if (lastOffCue != null && balls.none { it.id == 0 && it.status == Pool3D.BallStatus.OFF_TABLE }) {
                    add(lastOffCue)
                }
            }
            offToShow.forEach { b ->
                val clampedX = b.x.coerceIn(-Pool3D.HALF_W.toFloat() - 0.04f, Pool3D.HALF_W.toFloat() + 0.04f)
                val clampedY = b.y.coerceIn(-Pool3D.HALF_H.toFloat() - 0.04f, Pool3D.HALF_H.toFloat() + 0.04f)
                val pos = toScreen(clampedX, clampedY)
                drawCircle(accent.copy(alpha = 0.35f), radius = ballR * 1.15f, center = pos, style = Stroke(1.5.dp.toPx()))
                val d = ballR * 0.55f
                drawLine(accent, Offset(pos.x - d, pos.y - d), Offset(pos.x + d, pos.y + d), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                drawLine(accent, Offset(pos.x + d, pos.y - d), Offset(pos.x - d, pos.y + d), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
            }
        }
    }
}

private fun DrawScope.drawPoolBall(
    id: Int,
    center: Offset,
    r: Float,
    accent: Color,
    tipX: Double,
    tipY: Double,
    shooting: Boolean,
    numPaint: Paint,
) {
    val baseColor = BALL_COLORS[id] ?: Color(0xFFCCCCCC)
    if (id in 9..15) {
        drawCircle(Color(0xFFF6F4EE), radius = r, center = center)
        val clip = Path().apply { addOval(Rect(center.x - r, center.y - r, center.x + r, center.y + r)) }
        clipPath(clip) {
            drawRect(baseColor, topLeft = Offset(center.x - r, center.y - r * 0.52f), size = Size(r * 2f, r * 1.04f))
        }
    } else {
        drawCircle(baseColor, radius = r, center = center)
    }

    drawCircle(Color.Black.copy(alpha = 0.35f), radius = r, center = center, style = Stroke(0.9f))
    drawCircle(Color.White.copy(alpha = 0.32f), radius = r * 0.25f, center = Offset(center.x - r * 0.30f, center.y - r * 0.30f))

    if (id == 0) {
        if (!shooting) {
            val dotX = center.x + (tipX.toFloat() * r * 0.65f)
            val dotY = center.y - (tipY.toFloat() * r * 0.65f)
            drawCircle(accent, radius = (r * 0.20f).coerceAtLeast(1.8f), center = Offset(dotX, dotY))
        }
    } else {
        drawCircle(Color(0xFFF8F6F0), radius = r * 0.48f, center = center)
        numPaint.color = Color(0xFF141412).toArgb()
        numPaint.textSize = r * 0.68f
        val fm = numPaint.fontMetrics
        val baseline = center.y - (fm.ascent + fm.descent) * 0.5f
        drawContext.canvas.nativeCanvas.drawText(id.toString(), center.x, baseline, numPaint)
    }
}

private fun findFirstRayContact(
    balls: List<Pool3D.BallSnap>,
    cue: Pool3D.BallSnap,
    fx: Float,
    fy: Float,
): Pair<Float, Float> {
    val xLim = (Pool3D.HALF_W - Pool3D.BALL_R).toFloat()
    val yLim = (Pool3D.HALF_H - Pool3D.BALL_R).toFloat()
    var bestT = Float.POSITIVE_INFINITY
    if (fx > 1e-5f) bestT = minOf(bestT, (xLim - cue.x) / fx)
    if (fx < -1e-5f) bestT = minOf(bestT, (-xLim - cue.x) / fx)
    if (fy > 1e-5f) bestT = minOf(bestT, (yLim - cue.y) / fy)
    if (fy < -1e-5f) bestT = minOf(bestT, (-yLim - cue.y) / fy)

    val minD = (Pool3D.BALL_R * 2.0).toFloat()
    balls.forEach { b ->
        if (b.id == 0 || b.status != Pool3D.BallStatus.ON_TABLE) return@forEach
        val rx = b.x - cue.x
        val ry = b.y - cue.y
        val proj = rx * fx + ry * fy
        if (proj <= 0f) return@forEach
        val perp2 = (rx * rx + ry * ry) - proj * proj
        if (perp2 < minD * minD) {
            val hitT = proj - sqrt((minD * minD - perp2).coerceAtLeast(0f))
            if (hitT > 0f && hitT < bestT) bestT = hitT
        }
    }
    if (!bestT.isFinite()) bestT = 0.5f
    return (cue.x + fx * bestT) to (cue.y + fy * bestT)
}

@Composable
private fun FrostedAngleCard(
    elevDeg: Double,
    constraint: Pool3D.CueConstraint,
    haze: HazeState,
    style: HazeBlurStyle,
    cardBg: Color,
    ink: Color,
    accent: Color,
    onAccent: Color,
    hair: Color,
    muted: Color,
    onChange: (Double) -> Unit,
    onDone: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .hazeBlur(input = HazeInput.Backdrop(haze), style = style)
            .background(cardBg)
            .border(1.dp, ink.copy(alpha = 0.25f), shape)
            .padding(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                BasicText("CUE PITCH", style = geo(700, 10.sp, accent, tracking = 1.5.sp))
                BasicText(
                    if (constraint.reason != null) "Min ${constraint.minElevationDeg.roundToInt()}° (${constraint.reason.lowercase()} behind cue)" else "Drag vertically to raise the cue butt",
                    style = sans(500, 11.sp, muted, line = 14.sp),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicText("${elevDeg.roundToInt()}°", style = geo(700, 20.sp, ink, tracking = (-0.5).sp))
                Box(
                    Modifier
                        .border(1.dp, hair, RoundedCornerShape(8.dp))
                        .press("angle_done") { onDone() }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    BasicText("DONE", style = geo(700, 9.sp, ink, tracking = 1.1.sp))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        ElevationProfileCanvas(
            elevDeg = elevDeg,
            constraint = constraint,
            ink = ink,
            accent = accent,
            onChange = onChange,
        )
        Spacer(Modifier.height(12.dp))
        val minInt = constraint.minElevationDeg.roundToInt()
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val presets = listOf("MIN" to constraint.minElevationDeg, "15°" to 15.0, "30°" to 30.0, "45°" to 45.0, "60°" to 60.0)
            presets.forEach { (label, deg) ->
                val blocked = deg < constraint.minElevationDeg - 0.5
                val active = abs(elevDeg - deg) < 1.8 || (label == "MIN" && abs(elevDeg - constraint.minElevationDeg) < 1.0 && minInt > 0)
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(8.dp))
                        .then(
                            when {
                                active -> Modifier.background(accent)
                                else -> Modifier.border(1.dp, if (blocked) hair.copy(alpha = 0.12f) else hair, RoundedCornerShape(8.dp))
                            },
                        )
                        .pointerInput(deg, blocked) {
                            if (!blocked) {
                                detectTapGestures {
                                    haptic.performHapticFeedback(Hx.tick)
                                    onChange(deg)
                                }
                            }
                        }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        label,
                        style = geo(
                            700,
                            9.5.sp,
                            when {
                                active -> onAccent
                                blocked -> muted.copy(alpha = 0.35f)
                                else -> ink
                            },
                            tracking = 0.6.sp,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun FrostedSpinCard(
    tipX: Double,
    tipY: Double,
    minTipY: Double,
    haze: HazeState,
    style: HazeBlurStyle,
    cardBg: Color,
    ink: Color,
    accent: Color,
    hair: Color,
    muted: Color,
    onChange: (Double, Double) -> Unit,
    onDone: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(18.dp)
    val spinLabel = when {
        tipY > 0.22 -> "FOLLOW"
        tipY < -0.22 -> "DRAW"
        abs(tipX) > 0.22 -> if (tipX > 0) "RIGHT ENGLISH" else "LEFT ENGLISH"
        else -> if (minTipY > 0.05) "UPPER HIT ONLY" else "CENTER"
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .hazeBlur(input = HazeInput.Backdrop(haze), style = style)
            .background(cardBg)
            .border(1.dp, ink.copy(alpha = 0.25f), shape)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                BasicText("TIP & SPIN", style = geo(700, 10.sp, accent, tracking = 1.5.sp))
                BasicText(spinLabel, style = sans(600, 11.sp, muted, line = 14.sp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .border(1.dp, hair, RoundedCornerShape(8.dp))
                        .press("tip_reset") {
                            haptic.performHapticFeedback(Hx.tick)
                            onChange(0.0, 0.0.coerceAtLeast(minTipY))
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    BasicText(if (minTipY > 0.0) "LOWEST" else "CENTER", style = geo(700, 9.sp, accent, tracking = 1.0.sp))
                }
                Box(
                    Modifier
                        .border(1.dp, hair, RoundedCornerShape(8.dp))
                        .press("spin_done") { onDone() }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    BasicText("DONE", style = geo(700, 9.sp, ink, tracking = 1.1.sp))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        TipStrikeCanvas(
            tipX = tipX,
            tipY = tipY,
            minTipY = minTipY,
            ink = ink,
            accent = accent,
            modifier = Modifier.size(188.dp),
            onChange = onChange,
        )
        Spacer(Modifier.height(10.dp))
        val tx = (tipX * 100).roundToInt()
        val ty = (tipY * 100).roundToInt()
        BasicText(
            "X ${if (tx >= 0) "+" else ""}$tx   ·   Y ${if (ty >= 0) "+" else ""}$ty" +
                if (minTipY > -0.74) "   ·   MIN Y +${(minTipY * 100).roundToInt()}" else "",
            style = geo(700, 10.sp, muted, tracking = 1.0.sp),
        )
    }
}

@Composable
private fun ElevationProfileCanvas(
    elevDeg: Double,
    constraint: Pool3D.CueConstraint,
    ink: Color,
    accent: Color,
    onChange: (Double) -> Unit,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(132.dp)
            .pointerInput(constraint.minElevationDeg, elevDeg) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    val deltaDeg = (-dragAmount.y / size.height.coerceAtLeast(1)) * 95.0
                    onChange((elevDeg + deltaDeg).coerceIn(constraint.minElevationDeg, 75.0))
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val slateY = h * 0.80f
            val ballR = 14.dp.toPx()
            val ballCenter = Offset(w * 0.76f, slateY - ballR)

            drawLine(ink.copy(alpha = 0.45f), Offset(0f, slateY), Offset(w, slateY), strokeWidth = 1.4.dp.toPx())

            if (constraint.reason == "RAIL") {
                val railX = w * 0.28f
                val railH = ballR * (Pool3D.RAIL_TOP_Z / Pool3D.BALL_R).toFloat()
                drawRect(ink.copy(alpha = 0.22f), topLeft = Offset(0f, slateY - railH), size = Size(railX, railH))
                drawLine(accent, Offset(railX, slateY - railH), Offset(railX, slateY), strokeWidth = 2.dp.toPx())
            }

            if (constraint.minElevationDeg > 0.5) {
                val wedgeR = w * 0.50f
                val minRad = Math.toRadians(constraint.minElevationDeg)
                val endX = ballCenter.x - (cos(minRad) * wedgeR).toFloat()
                val endY = ballCenter.y - (sin(minRad) * wedgeR).toFloat()
                val wedge = Path().apply {
                    moveTo(ballCenter.x, ballCenter.y)
                    lineTo(ballCenter.x - wedgeR, ballCenter.y)
                    lineTo(endX, endY)
                    close()
                }
                drawPath(wedge, accent.copy(alpha = 0.18f))
                drawLine(accent.copy(alpha = 0.75f), ballCenter, Offset(endX, endY), strokeWidth = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f)))
            }

            val rad = Math.toRadians(elevDeg)
            val stickLen = w * 0.58f
            val tipGap = ballR * 1.15f
            val tipPt = Offset(ballCenter.x - (cos(rad) * tipGap).toFloat(), ballCenter.y - (sin(rad) * tipGap).toFloat())
            val buttPt = Offset(ballCenter.x - (cos(rad) * (tipGap + stickLen)).toFloat(), ballCenter.y - (sin(rad) * (tipGap + stickLen)).toFloat())
            drawLine(ink, tipPt, buttPt, strokeWidth = 3.5.dp.toPx(), cap = StrokeCap.Round)
            drawLine(
                accent,
                tipPt,
                Offset(ballCenter.x - (cos(rad) * (tipGap + 10.dp.toPx())).toFloat(), ballCenter.y - (sin(rad) * (tipGap + 10.dp.toPx())).toFloat()),
                strokeWidth = 4.dp.toPx(),
                cap = StrokeCap.Round,
            )

            drawCircle(Color(0xFFF6F4EE), radius = ballR, center = ballCenter)
            drawCircle(ink.copy(alpha = 0.6f), radius = ballR, center = ballCenter, style = Stroke(1.3.dp.toPx()))
            drawLine(ink.copy(alpha = 0.25f), Offset(ballCenter.x - 36.dp.toPx(), ballCenter.y), Offset(ballCenter.x - ballR, ballCenter.y), strokeWidth = 1f)
        }
    }
}

@Composable
private fun TipStrikeCanvas(
    tipX: Double,
    tipY: Double,
    minTipY: Double,
    ink: Color,
    accent: Color,
    modifier: Modifier = Modifier,
    onChange: (Double, Double) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Box(
        modifier
            .pointerInput(minTipY) {
                fun apply(pos: Offset) {
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val r = (minOf(size.width, size.height) * 0.45f).coerceAtLeast(1f)
                    var nx = ((pos.x - cx) / r).toDouble()
                    var ny = (-(pos.y - cy) / r).toDouble()
                    val mag = hypot(nx, ny)
                    if (mag > 0.75) {
                        nx = nx / mag * 0.75
                        ny = ny / mag * 0.75
                    }
                    ny = ny.coerceIn(minTipY, 0.75)
                    val maxX = sqrt((0.75 * 0.75 - ny * ny).coerceAtLeast(0.0))
                    nx = nx.coerceIn(-maxX, maxX)
                    onChange(nx, ny)
                }
                detectTapGestures {
                    haptic.performHapticFeedback(Hx.tick)
                    apply(it)
                }
            }
            .pointerInput(minTipY) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val r = (minOf(size.width, size.height) * 0.45f).coerceAtLeast(1f)
                    var nx = ((change.position.x - cx) / r).toDouble()
                    var ny = (-(change.position.y - cy) / r).toDouble()
                    val mag = hypot(nx, ny)
                    if (mag > 0.75) {
                        nx = nx / mag * 0.75
                        ny = ny / mag * 0.75
                    }
                    ny = ny.coerceIn(minTipY, 0.75)
                    val maxX = sqrt((0.75 * 0.75 - ny * ny).coerceAtLeast(0.0))
                    nx = nx.coerceIn(-maxX, maxX)
                    onChange(nx, ny)
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val r = minOf(size.width, size.height) * 0.45f

            val circlePath = Path().apply { addOval(Rect(cx - r, cy - r, cx + r, cy + r)) }
            drawCircle(Color(0xFFF6F4EE), radius = r, center = Offset(cx, cy))

            if (minTipY > -0.74) {
                val blockY = cy - (minTipY.toFloat() * r)
                clipPath(circlePath) {
                    drawRect(accent.copy(alpha = 0.22f), topLeft = Offset(cx - r, blockY), size = Size(r * 2f, r * 2f))
                    var hx = cx - r * 2f
                    while (hx < cx + r * 2f) {
                        drawLine(accent.copy(alpha = 0.55f), Offset(hx, blockY), Offset(hx + r * 1.4f, blockY + r * 1.4f), strokeWidth = 1.dp.toPx())
                        hx += 8.dp.toPx()
                    }
                    drawLine(accent, Offset(cx - r, blockY), Offset(cx + r, blockY), strokeWidth = 1.5.dp.toPx())
                }
            }

            drawLine(Color.Black.copy(alpha = 0.18f), Offset(cx - r, cy), Offset(cx + r, cy), strokeWidth = 1f)
            drawLine(Color.Black.copy(alpha = 0.18f), Offset(cx, cy - r), Offset(cx, cy + r), strokeWidth = 1f)
            drawCircle(ink.copy(alpha = 0.55f), radius = r, center = Offset(cx, cy), style = Stroke(1.4.dp.toPx()))
            drawCircle(ink.copy(alpha = 0.16f), radius = r * 0.75f, center = Offset(cx, cy), style = Stroke(0.8f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 4f))))

            val tx = cx + (tipX.toFloat() * r)
            val ty = cy - (tipY.toFloat() * r)
            val arm = 6.dp.toPx()
            drawLine(accent, Offset(tx - arm, ty), Offset(tx + arm, ty), strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Square)
            drawLine(accent, Offset(tx, ty - arm), Offset(tx, ty + arm), strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Square)
        }
    }
}
