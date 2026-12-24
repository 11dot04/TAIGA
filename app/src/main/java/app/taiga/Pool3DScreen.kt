package app.taiga

import android.graphics.Paint
import android.graphics.Typeface
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import kotlin.math.PI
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

private data class TableShotDefaults(
    val aimYaw: Double,
    val elevDeg: Double,
    val tipX: Double,
    val tipY: Double,
    val power: Double,
)

private fun presetDefaults(preset: Pool3D.Preset, balls: List<Pool3D.Ball>): TableShotDefaults = when (preset) {
    Pool3D.Preset.RACK -> TableShotDefaults(0.0, 0.0, 0.0, 0.0, 0.85)
    Pool3D.Preset.JUMP -> TableShotDefaults(0.0, 46.0, 0.0, 0.05, 0.72)
    Pool3D.Preset.RAIL -> {
        val c = Pool3D.cueConstraint(balls, 0.0)
        TableShotDefaults(0.0, c.minElevationDeg, 0.0, c.minTipY.coerceAtLeast(0.05), 0.58)
    }
    Pool3D.Preset.FLY -> TableShotDefaults(0.0, 52.0, 0.0, 0.0, 0.96)
}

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
    if (hopMm >= 12) chips.add("HOP ${hopMm}MM" to true)
    if (result.clearedIds.isNotEmpty()) {
        val list = result.clearedIds.sorted().joinToString(",") { "#$it" }
        chips.add("CLEARED $list" to true)
    }
    val offBalls = result.events.filterIsInstance<Pool3D.ShotEvent.OffTable>().map { it.ballId }.distinct()
    if (offBalls.isNotEmpty()) {
        val label = if (0 in offBalls) "CUE OFF TABLE" else "OFF #${offBalls.joinToString(",")}"
        chips.add(label to true)
    }
    val pocketed = result.events.filterIsInstance<Pool3D.ShotEvent.Pocketed>().map { it.ballId }.distinct()
    if (0 in pocketed) chips.add("SCRATCH" to true)
    val objPotted = pocketed.filter { it != 0 }
    if (objPotted.isNotEmpty()) chips.add("POTTED #${objPotted.joinToString(",")}" to false)
    if (result.firstHitId == null && offBalls.isEmpty() && pocketed.isEmpty()) chips.add("NO HIT" to false)
    if (respotted) chips.add("CUE RE-SPOTTED" to false)
    if (chips.isEmpty()) chips.add("CLEAN ROLL" to false)
    return chips.take(4)
}

@Composable
fun Pool3DScreen(who: String?, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val haptic = LocalHapticFeedback.current
    val bg = StageBg
    val ink = StageInk
    val accent = Orange
    val onAccent = OnAccent
    val hair = ink.copy(alpha = 0.24f)
    val muted = ink.copy(alpha = 0.56f)

    var preset by remember { mutableStateOf(Pool3D.Preset.JUMP) }
    var balls by remember { mutableStateOf(Pool3D.presetBalls(Pool3D.Preset.JUMP)) }
    val initDef = remember { presetDefaults(Pool3D.Preset.JUMP, Pool3D.presetBalls(Pool3D.Preset.JUMP)) }
    var aimYaw by remember { mutableDoubleStateOf(initDef.aimYaw) }
    var elevDeg by remember { mutableDoubleStateOf(initDef.elevDeg) }
    var tipX by remember { mutableDoubleStateOf(initDef.tipX) }
    var tipY by remember { mutableDoubleStateOf(initDef.tipY) }
    var power by remember { mutableDoubleStateOf(initDef.power) }

    var activeShot by remember { mutableStateOf<Pool3D.ShotResult?>(null) }
    var playFrame by remember { mutableIntStateOf(0) }
    var lastTrail by remember { mutableStateOf<List<Pool3D.BallSnap>>(emptyList()) }
    var summary by remember { mutableStateOf<List<Pair<String, Boolean>>>(emptyList()) }
    var lastOffCue by remember { mutableStateOf<Pool3D.BallSnap?>(null) }

    val shooting = activeShot != null
    val constraint = remember(balls, aimYaw) { Pool3D.cueConstraint(balls, aimYaw) }
    val effectiveElev = elevDeg.coerceIn(constraint.minElevationDeg, 75.0)
    val effectiveTipY = tipY.coerceIn(constraint.minTipY, 0.75)

    // Keep state synced when rotating behind a rail or blocking ball
    LaunchedEffect(constraint.minElevationDeg, constraint.minTipY) {
        if (elevDeg < constraint.minElevationDeg) elevDeg = constraint.minElevationDeg
        if (tipY < constraint.minTipY) tipY = constraint.minTipY
    }

    fun applyPreset(p: Pool3D.Preset) {
        haptic.performHapticFeedback(Hx.tick)
        val b = Pool3D.presetBalls(p)
        val d = presetDefaults(p, b)
        preset = p
        balls = b
        aimYaw = d.aimYaw
        elevDeg = d.elevDeg
        tipX = d.tipX
        tipY = d.tipY
        power = d.power
        activeShot = null
        playFrame = 0
        lastTrail = emptyList()
        summary = emptyList()
        lastOffCue = null
    }

    // Frame-accurate playback of the deterministic 3D shot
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

        // Capture cue trail so user can inspect the arc after it lands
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
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 14.dp, bottom = 92.dp),
        ) {
            // ── Header ──
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BasicText("POOL 3D", style = geo(700, 10.sp, accent, tracking = 1.6.sp))
                        if (who != null) {
                            BasicText("· $who", style = geo(600, 10.sp, muted, tracking = 1.2.sp))
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    BasicText("Table Physics", style = sans(900, 26.sp, ink, tracking = (-0.8).sp, line = 28.sp))
                }
                Box(
                    Modifier
                        .border(1.dp, hair)
                        .press("reset") { applyPreset(preset) }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                ) {
                    BasicText("RESET", style = geo(700, 10.sp, ink, tracking = 1.2.sp))
                }
            }

            Spacer(Modifier.height(4.dp))
            BasicText(
                if (constraint.reason != null) {
                    "${preset.hint} · Min ${constraint.minElevationDeg.roundToInt()}° (${constraint.reason.lowercase()} behind cue)"
                } else {
                    preset.hint
                },
                style = sans(500, 12.sp, muted, line = 16.sp),
            )

            Spacer(Modifier.height(12.dp))

            // ── Preset strip ──
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Pool3D.Preset.entries.forEach { p ->
                    val on = preset == p
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .then(if (on) Modifier.background(accent) else Modifier.border(1.dp, hair))
                            .press(p.id) { applyPreset(p) }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            p.label,
                            style = geo(700, 10.sp, if (on) onAccent else ink, tracking = 1.3.sp),
                            maxLines = 1,
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // ── 2.5D Architectural Top-Down Table ──
            PoolTableCanvas(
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

            Spacer(Modifier.height(10.dp))

            // ── Telemetry / Outcome strip ──
            Row(
                Modifier
                    .fillMaxWidth()
                    .border(1.dp, hair)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (shooting) {
                    val liveCue = shownBalls.firstOrNull { it.id == 0 }
                    val hopMm = liveCue?.let { ((it.z - Pool3D.BALL_R) * 1000.0).coerceAtLeast(0.0).roundToInt() } ?: 0
                    BasicText("IN MOTION", style = geo(700, 10.sp, accent, tracking = 1.3.sp))
                    BasicText("Z +${hopMm}MM", style = geo(700, 10.sp, ink, tracking = 1.1.sp))
                } else if (summary.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        summary.forEach { (text, hot) ->
                            BasicText(
                                text,
                                style = geo(700, 10.sp, if (hot) accent else ink, tracking = 0.9.sp),
                                maxLines = 1,
                            )
                        }
                    }
                } else {
                    BasicText("ELEV ${effectiveElev.roundToInt()}°", style = geo(700, 10.sp, ink, tracking = 1.0.sp))
                    BasicText(
                        "TIP ${if (tipX >= 0) "+" else ""}${(tipX * 100).roundToInt()} / ${if (effectiveTipY >= 0) "+" else ""}${(effectiveTipY * 100).roundToInt()}",
                        style = geo(700, 10.sp, muted, tracking = 0.8.sp),
                    )
                    BasicText(
                        if (constraint.reason != null) "LOCK ${constraint.reason}" else "FREE",
                        style = geo(700, 10.sp, if (constraint.reason != null) accent else muted, tracking = 1.0.sp),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // ── Side-Profile Elevation + Tip-Strike Control Row ──
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Elevation cross-section
                Column(
                    Modifier
                        .weight(1.38f)
                        .fillMaxHeight()
                        .border(1.dp, hair)
                        .padding(10.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        BasicText("CUE PITCH", style = geo(700, 9.sp, muted, tracking = 1.3.sp))
                        BasicText("${effectiveElev.roundToInt()}°", style = geo(700, 11.sp, if (constraint.reason != null) accent else ink, tracking = 0.6.sp))
                    }
                    Spacer(Modifier.height(6.dp))
                    ElevationProfileCanvas(
                        elevDeg = effectiveElev,
                        constraint = constraint,
                        ink = ink,
                        accent = accent,
                        enabled = !shooting,
                        onChange = { elevDeg = it },
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(0, 20, 40, 55).forEach { deg ->
                            val blocked = deg < constraint.minElevationDeg - 0.5
                            val active = abs(effectiveElev - deg) < 2.0
                            Box(
                                Modifier
                                    .weight(1f)
                                    .then(
                                        when {
                                            active -> Modifier.background(accent)
                                            else -> Modifier.border(1.dp, if (blocked) hair.copy(alpha = 0.12f) else hair)
                                        },
                                    )
                                    .pointerInput(deg, blocked, shooting) {
                                        if (!shooting && !blocked) {
                                            detectTapGestures {
                                                haptic.performHapticFeedback(Hx.tick)
                                                elevDeg = deg.toDouble()
                                            }
                                        }
                                    }
                                    .padding(vertical = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                BasicText(
                                    "$deg°",
                                    style = geo(
                                        700,
                                        9.sp,
                                        when {
                                            active -> onAccent
                                            blocked -> muted.copy(alpha = 0.35f)
                                            else -> ink
                                        },
                                        tracking = 0.4.sp,
                                    ),
                                )
                            }
                        }
                    }
                }

                // Tip-strike face (follow / draw / side english + locked lower zone)
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .border(1.dp, hair)
                        .padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        BasicText("TIP", style = geo(700, 9.sp, muted, tracking = 1.3.sp))
                        BasicText(
                            "CTR",
                            Modifier.pointerInput(constraint.minTipY, shooting) {
                                if (!shooting) {
                                    detectTapGestures {
                                        haptic.performHapticFeedback(Hx.tick)
                                        tipX = 0.0
                                        tipY = 0.0.coerceAtLeast(constraint.minTipY)
                                    }
                                }
                            },
                            style = geo(700, 9.sp, accent, tracking = 1.0.sp),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    TipStrikeCanvas(
                        tipX = tipX,
                        tipY = effectiveTipY,
                        minTipY = constraint.minTipY,
                        ink = ink,
                        accent = accent,
                        enabled = !shooting,
                        onChange = { x, y ->
                            tipX = x
                            tipY = y
                        },
                    )
                    Spacer(Modifier.height(6.dp))
                    val spinLabel = when {
                        effectiveTipY > 0.22 -> "FOLLOW"
                        effectiveTipY < -0.22 -> "DRAW"
                        abs(tipX) > 0.22 -> if (tipX > 0) "RIGHT ENG" else "LEFT ENG"
                        else -> "STUN / CENTER"
                    }
                    BasicText(spinLabel, style = geo(700, 8.5.sp, muted, tracking = 1.0.sp), maxLines = 1)
                }
            }

            Spacer(Modifier.height(12.dp))

            // ── Power bar + SHOOT trigger ──
            Row(
                Modifier.fillMaxWidth().height(54.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PowerSliderBar(
                    power = power,
                    ink = ink,
                    accent = accent,
                    hair = hair,
                    muted = muted,
                    enabled = !shooting,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onChange = { power = it },
                )
                Box(
                    Modifier
                        .width(104.dp)
                        .fillMaxHeight()
                        .background(if (shooting) ink.copy(alpha = 0.18f) else accent)
                        .pointerInput(shooting, balls, aimYaw, effectiveElev, tipX, effectiveTipY, power) {
                            if (!shooting) {
                                detectTapGestures {
                                    val shot = Pool3D.simulate(
                                        balls,
                                        Pool3D.ShotInput(
                                            aimYaw = aimYaw,
                                            elevationDeg = effectiveElev,
                                            tipX = tipX,
                                            tipY = effectiveTipY,
                                            power = power,
                                        ),
                                    )
                                    playFrame = 0
                                    lastOffCue = null
                                    summary = emptyList()
                                    activeShot = shot
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        if (shooting) "LIVE" else "SHOOT",
                        style = sans(900, 14.sp, if (shooting) ink else onAccent, tracking = 1.0.sp),
                    )
                }
            }
        }

        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}

@Composable
private fun PoolTableCanvas(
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
    val cloth = if (lightBg) Color(0xFFE7E4DC) else Color(0xFF1A1E1C)
    val railFill = if (lightBg) Color(0xFF20201E) else Color(0xFF0E100F)
    val railStroke = ink.copy(alpha = 0.25f)
    val numPaint = remember(ink) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
    }

    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1.78f)
            .border(1.dp, ink.copy(alpha = 0.28f))
            .background(railFill)
            .pointerInput(balls, shooting) {
                if (shooting) return@pointerInput
                fun updateAim(pos: Offset) {
                    val cue = balls.firstOrNull { it.id == 0 && it.status == Pool3D.BallStatus.ON_TABLE } ?: return
                    val pad = size.width * 0.06f
                    val innerW = (size.width - pad * 2f).coerceAtLeast(1f)
                    val innerH = (size.height - pad * 2f).coerceAtLeast(1f)
                    val scale = minOf(innerW / (Pool3D.HALF_W.toFloat() * 2f), innerH / (Pool3D.HALF_H.toFloat() * 2f))
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val cuePx = Offset(cx + cue.x * scale, cy + cue.y * scale)
                    val dx = pos.x - cuePx.x
                    val dy = pos.y - cuePx.y
                    if (hypot(dx, dy) > 8f) {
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
                    val pad = size.width * 0.06f
                    val innerW = (size.width - pad * 2f).coerceAtLeast(1f)
                    val innerH = (size.height - pad * 2f).coerceAtLeast(1f)
                    val scale = minOf(innerW / (Pool3D.HALF_W.toFloat() * 2f), innerH / (Pool3D.HALF_H.toFloat() * 2f))
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val cuePx = Offset(cx + cue.x * scale, cy + cue.y * scale)
                    val dx = change.position.x - cuePx.x
                    val dy = change.position.y - cuePx.y
                    if (hypot(dx, dy) > 8f) {
                        onAim(atan2(dy.toDouble(), dx.toDouble()))
                    }
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val pad = size.width * 0.06f
            val innerW = (size.width - pad * 2f).coerceAtLeast(1f)
            val innerH = (size.height - pad * 2f).coerceAtLeast(1f)
            val scale = minOf(innerW / (Pool3D.HALF_W.toFloat() * 2f), innerH / (Pool3D.HALF_H.toFloat() * 2f))
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val tw = Pool3D.HALF_W.toFloat() * 2f * scale
            val th = Pool3D.HALF_H.toFloat() * 2f * scale
            val tLeft = cx - tw * 0.5f
            val tTop = cy - th * 0.5f
            val ballR = Pool3D.BALL_R.toFloat() * scale

            fun toScreen(x: Float, y: Float) = Offset(cx + x * scale, cy + y * scale)

            // Playing surface
            drawRect(cloth, topLeft = Offset(tLeft, tTop), size = Size(tw, th))
            drawRect(railStroke, topLeft = Offset(tLeft, tTop), size = Size(tw, th), style = Stroke(1.2.dp.toPx()))

            // Subtle Swiss markings: head string, center line, spots
            val markInk = if (lightBg) Color(0xFF1A1A1A).copy(alpha = 0.14f) else Color(0xFFF6F4EE).copy(alpha = 0.12f)
            val headX = cx - Pool3D.HALF_W.toFloat() * 0.50f * scale
            drawLine(markInk, Offset(headX, tTop), Offset(headX, tTop + th), strokeWidth = 1f)
            drawLine(markInk, Offset(cx, tTop), Offset(cx, tTop + th), strokeWidth = 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f)))
            drawCircle(markInk, radius = 3.dp.toPx(), center = Offset(cx, cy))
            drawCircle(markInk, radius = 2.5.dp.toPx(), center = Offset(cx + Pool3D.HALF_W.toFloat() * 0.45f * scale, cy))

            // Rail diamonds
            val diamondColor = Color(0xFFF6F4EE).copy(alpha = 0.35f)
            for (i in 1..7) {
                if (i == 4) continue
                val dx = tLeft + tw * (i / 8f)
                drawCircle(diamondColor, radius = 1.6.dp.toPx(), center = Offset(dx, tTop - pad * 0.45f))
                drawCircle(diamondColor, radius = 1.6.dp.toPx(), center = Offset(dx, tTop + th + pad * 0.45f))
            }
            for (i in 1..3) {
                val dy = tTop + th * (i / 4f)
                drawCircle(diamondColor, radius = 1.6.dp.toPx(), center = Offset(tLeft - pad * 0.45f, dy))
                drawCircle(diamondColor, radius = 1.6.dp.toPx(), center = Offset(tLeft + tw + pad * 0.45f, dy))
            }

            // Pockets
            val pR = Pool3D.POCKET_R.toFloat() * scale * 0.85f
            Pool3D.POCKETS.forEach { (px, py) ->
                val p = toScreen(px.toFloat(), py.toFloat())
                drawCircle(Color(0xFF0A0A0A), radius = pR, center = p)
                drawCircle(accent.copy(alpha = 0.25f), radius = pR, center = p, style = Stroke(1f))
            }

            // Cue trajectory trail (dashed on cloth, bright accent while airborne)
            if (trail.size >= 2) {
                for (i in 1 until trail.size) {
                    val a = trail[i - 1]
                    val b = trail[i]
                    val airborne = maxOf(a.z, b.z) > Pool3D.BALL_R.toFloat() * 1.25f
                    if (a.status == Pool3D.BallStatus.POCKETED || b.status == Pool3D.BallStatus.POCKETED) continue
                    val strokeColor = if (airborne) accent else (if (lightBg) Color(0xFF1A1A1A).copy(alpha = 0.35f) else Color.White.copy(alpha = 0.35f))
                    val elevBoost = ((maxOf(a.z, b.z) - Pool3D.BALL_R.toFloat()) / Pool3D.BALL_R.toFloat()).coerceIn(0f, 4f)
                    drawLine(
                        color = strokeColor,
                        start = toScreen(a.x, a.y),
                        end = toScreen(b.x, b.y),
                        strokeWidth = if (airborne) (1.8f + elevBoost * 0.7f).dp.toPx() else 1.2.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = if (airborne) null else PathEffect.dashPathEffect(floatArrayOf(5f, 5f)),
                    )
                }
            }

            // Aim guide & foreshortened cue stick when idle
            val cue = balls.firstOrNull { it.id == 0 && it.status == Pool3D.BallStatus.ON_TABLE }
            if (!shooting && cue != null) {
                val cuePos = toScreen(cue.x, cue.y)
                val fx = cos(aimYaw).toFloat()
                val fy = sin(aimYaw).toFloat()
                val aimEnd = findFirstRayContact(balls, cue, fx, fy)
                val aimLineCol = if (lightBg) Color(0xFF161614).copy(alpha = 0.45f) else Color(0xFFF6F4EE).copy(alpha = 0.45f)
                drawLine(
                    aimLineCol,
                    start = cuePos,
                    end = toScreen(aimEnd.first, aimEnd.second),
                    strokeWidth = 1.2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 6f)),
                )
                // Ghost cue contact ball
                drawCircle(
                    if (elevDeg > 20.0) accent.copy(alpha = 0.75f) else aimLineCol,
                    radius = ballR,
                    center = toScreen(aimEnd.first, aimEnd.second),
                    style = Stroke(1.2.dp.toPx()),
                )

                // Cue shaft behind cue ball, foreshortened by cos(elevDeg)
                val shaftLen = (0.58f * scale) * cos(Math.toRadians(elevDeg)).toFloat().coerceAtLeast(0.28f)
                val tipGap = ballR * 1.45f
                val sStart = Offset(cuePos.x - fx * tipGap, cuePos.y - fy * tipGap)
                val sEnd = Offset(cuePos.x - fx * (tipGap + shaftLen), cuePos.y - fy * (tipGap + shaftLen))
                drawLine(Color(0xFF0A0A0A).copy(alpha = 0.25f), sStart + Offset(2f, 3f), sEnd + Offset(2f, 3f), strokeWidth = 5.dp.toPx(), cap = StrokeCap.Round)
                drawLine(if (lightBg) Color(0xFF282623) else Color(0xFFE7E2D8), sStart, sEnd, strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
                // Accent ferrule ring shows tip position clearly
                drawLine(accent, sStart, Offset(cuePos.x - fx * (tipGap + 8.dp.toPx()), cuePos.y - fy * (tipGap + 8.dp.toPx())), strokeWidth = 4.2.dp.toPx(), cap = StrokeCap.Round)

                if (constraint.reason != null) {
                    // Subtle arc on the obstructed tail side
                    drawArc(
                        color = accent,
                        startAngle = Math.toDegrees(aimYaw + PI).toFloat() - 32f,
                        sweepAngle = 64f,
                        useCenter = false,
                        topLeft = Offset(cuePos.x - ballR * 1.9f, cuePos.y - ballR * 1.9f),
                        size = Size(ballR * 3.8f, ballR * 3.8f),
                        style = Stroke(1.8.dp.toPx()),
                    )
                }
            }

            // Draw shadows first (all on-table & airborne balls)
            val activeBalls = balls.filter { it.status == Pool3D.BallStatus.ON_TABLE }.sortedBy { it.z }
            activeBalls.forEach { b ->
                val h = (b.z - Pool3D.BALL_R.toFloat()).coerceAtLeast(0f)
                val ground = toScreen(b.x, b.y)
                val shadowOff = Offset(h * scale * 0.55f + 1.5f, h * scale * 0.85f + 2f)
                val shadowScale = (1f - h / (Pool3D.BALL_R.toFloat() * 14f)).coerceIn(0.62f, 1f)
                drawCircle(
                    Color.Black.copy(alpha = (0.34f - h / (Pool3D.BALL_R.toFloat() * 18f)).coerceIn(0.12f, 0.34f)),
                    radius = ballR * shadowScale,
                    center = ground + shadowOff,
                )
                // Altitude target ring + leader line when airborne
                if (b.z > Pool3D.BALL_R.toFloat() * 1.35f) {
                    drawCircle(accent.copy(alpha = 0.72f), radius = ballR * 1.15f, center = ground, style = Stroke(1.2.dp.toPx()))
                }
            }

            // Draw spheres (sorted by z so jumping ball paints cleanly over blockers!)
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

            // Ghost marker where a ball flew off the table
            val offToShow = buildList {
                balls.filter { it.status == Pool3D.BallStatus.OFF_TABLE }.forEach { add(it) }
                if (lastOffCue != null && balls.none { it.id == 0 && it.status == Pool3D.BallStatus.OFF_TABLE }) {
                    add(lastOffCue)
                }
            }
            offToShow.forEach { b ->
                val clampedX = b.x.coerceIn(-Pool3D.HALF_W.toFloat() - 0.05f, Pool3D.HALF_W.toFloat() + 0.05f)
                val clampedY = b.y.coerceIn(-Pool3D.HALF_H.toFloat() - 0.05f, Pool3D.HALF_H.toFloat() + 0.05f)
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
        // Striped ball: ivory body with colored horizontal band
        drawCircle(Color(0xFFF6F4EE), radius = r, center = center)
        val clip = Path().apply { addOval(Rect(center.x - r, center.y - r, center.x + r, center.y + r)) }
        clipPath(clip) {
            drawRect(baseColor, topLeft = Offset(center.x - r, center.y - r * 0.52f), size = Size(r * 2f, r * 1.04f))
        }
    } else {
        drawCircle(baseColor, radius = r, center = center)
    }

    // Crisp Swiss edge stroke + tiny specular highlight
    drawCircle(Color.Black.copy(alpha = 0.35f), radius = r, center = center, style = Stroke(0.9f))
    drawCircle(Color.White.copy(alpha = 0.32f), radius = r * 0.25f, center = Offset(center.x - r * 0.30f, center.y - r * 0.30f))

    if (id == 0) {
        if (!shooting) {
            // Subtle strike-point indicator on the cue ball while aiming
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

/** Finds approximate first ball or rail contact along (fx, fy) for the hairline aim preview. */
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
private fun ElevationProfileCanvas(
    elevDeg: Double,
    constraint: Pool3D.CueConstraint,
    ink: Color,
    accent: Color,
    enabled: Boolean,
    onChange: (Double) -> Unit,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(98.dp)
            .pointerInput(enabled, constraint.minElevationDeg, elevDeg) {
                if (!enabled) return@pointerInput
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
            val ballCenter = Offset(w * 0.72f, slateY - 12.dp.toPx())
            val ballR = 12.dp.toPx()

            // Slate ground line
            drawLine(ink.copy(alpha = 0.45f), Offset(0f, slateY), Offset(w, slateY), strokeWidth = 1.4.dp.toPx())

            // Cushion + outer wood rail cross-section on the left when rail-constrained
            if (constraint.reason == "RAIL") {
                val railX = w * 0.24f
                val railH = ballR * (Pool3D.RAIL_TOP_Z / Pool3D.BALL_R).toFloat()
                drawRect(
                    ink.copy(alpha = 0.22f),
                    topLeft = Offset(0f, slateY - railH),
                    size = Size(railX, railH),
                )
                drawLine(accent, Offset(railX, slateY - railH), Offset(railX, slateY), strokeWidth = 1.8.dp.toPx())
            }

            // Locked pitch wedge (0 .. minElevationDeg) with diagonal hatch
            if (constraint.minElevationDeg > 0.5) {
                val wedgeR = w * 0.46f
                val minRad = Math.toRadians(constraint.minElevationDeg)
                val endX = ballCenter.x - (cos(minRad) * wedgeR).toFloat()
                val endY = ballCenter.y - (sin(minRad) * wedgeR).toFloat()
                val wedge = Path().apply {
                    moveTo(ballCenter.x, ballCenter.y)
                    lineTo(ballCenter.x - wedgeR, ballCenter.y)
                    lineTo(endX, endY)
                    close()
                }
                drawPath(wedge, accent.copy(alpha = 0.16f))
                drawLine(accent.copy(alpha = 0.70f), ballCenter, Offset(endX, endY), strokeWidth = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f)))
            }

            // Cue stick extending upward-left from ball center
            val rad = Math.toRadians(elevDeg)
            val stickLen = w * 0.56f
            val tipGap = ballR * 1.15f
            val tipPt = Offset(ballCenter.x - (cos(rad) * tipGap).toFloat(), ballCenter.y - (sin(rad) * tipGap).toFloat())
            val buttPt = Offset(ballCenter.x - (cos(rad) * (tipGap + stickLen)).toFloat(), ballCenter.y - (sin(rad) * (tipGap + stickLen)).toFloat())
            drawLine(ink, tipPt, buttPt, strokeWidth = 3.2.dp.toPx(), cap = StrokeCap.Round)
            drawLine(
                accent,
                tipPt,
                Offset(ballCenter.x - (cos(rad) * (tipGap + 8.dp.toPx())).toFloat(), ballCenter.y - (sin(rad) * (tipGap + 8.dp.toPx())).toFloat()),
                strokeWidth = 3.6.dp.toPx(),
                cap = StrokeCap.Round,
            )

            // Cue ball cross-section
            drawCircle(Color(0xFFF6F4EE), radius = ballR, center = ballCenter)
            drawCircle(ink.copy(alpha = 0.55f), radius = ballR, center = ballCenter, style = Stroke(1.2.dp.toPx()))
            // Horizontal reference tick
            drawLine(ink.copy(alpha = 0.25f), Offset(ballCenter.x - 28.dp.toPx(), ballCenter.y), Offset(ballCenter.x - ballR, ballCenter.y), strokeWidth = 1f)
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
    enabled: Boolean,
    onChange: (Double, Double) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .pointerInput(enabled, minTipY) {
                if (!enabled) return@pointerInput
                fun apply(pos: Offset) {
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val r = (minOf(size.width, size.height) * 0.44f).coerceAtLeast(1f)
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
            .pointerInput(enabled, minTipY) {
                if (!enabled) return@pointerInput
                detectDragGestures { change, _ ->
                    change.consume()
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val r = (minOf(size.width, size.height) * 0.44f).coerceAtLeast(1f)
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
            val r = minOf(size.width, size.height) * 0.44f

            // Cue ball face
            val circlePath = Path().apply { addOval(Rect(cx - r, cy - r, cx + r, cy + r)) }
            drawCircle(Color(0xFFF6F4EE), radius = r, center = Offset(cx, cy))

            // Blocked lower hemisphere hatched out when jacked up over rail/ball
            if (minTipY > -0.74) {
                val blockY = cy - (minTipY.toFloat() * r)
                clipPath(circlePath) {
                    drawRect(accent.copy(alpha = 0.22f), topLeft = Offset(cx - r, blockY), size = Size(r * 2f, r * 2f))
                    var hx = cx - r * 2f
                    while (hx < cx + r * 2f) {
                        drawLine(accent.copy(alpha = 0.55f), Offset(hx, blockY), Offset(hx + r * 1.4f, blockY + r * 1.4f), strokeWidth = 1.dp.toPx())
                        hx += 7.dp.toPx()
                    }
                    drawLine(accent, Offset(cx - r, blockY), Offset(cx + r, blockY), strokeWidth = 1.4.dp.toPx())
                }
            }

            // Hairline center axes + outline
            drawLine(Color.Black.copy(alpha = 0.20f), Offset(cx - r, cy), Offset(cx + r, cy), strokeWidth = 1f)
            drawLine(Color.Black.copy(alpha = 0.20f), Offset(cx, cy - r), Offset(cx, cy + r), strokeWidth = 1f)
            drawCircle(ink.copy(alpha = 0.55f), radius = r, center = Offset(cx, cy), style = Stroke(1.3.dp.toPx()))
            drawCircle(ink.copy(alpha = 0.16f), radius = r * 0.75f, center = Offset(cx, cy), style = Stroke(0.8f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 4f))))

            // Crisp + chalk mark at (tipX, tipY)
            val tx = cx + (tipX.toFloat() * r)
            val ty = cy - (tipY.toFloat() * r)
            val arm = 5.5.dp.toPx()
            drawLine(accent, Offset(tx - arm, ty), Offset(tx + arm, ty), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Square)
            drawLine(accent, Offset(tx, ty - arm), Offset(tx, ty + arm), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Square)
        }
    }
}

@Composable
private fun PowerSliderBar(
    power: Double,
    ink: Color,
    accent: Color,
    hair: Color,
    muted: Color,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onChange: (Double) -> Unit,
) {
    Box(
        modifier
            .border(1.dp, hair)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { pos ->
                    onChange((pos.x / size.width.coerceAtLeast(1)).toDouble().coerceIn(0.08, 1.0))
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectDragGestures { change, _ ->
                    change.consume()
                    onChange((change.position.x / size.width.coerceAtLeast(1)).toDouble().coerceIn(0.08, 1.0))
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val fillW = (size.width * power.toFloat()).coerceIn(0f, size.width)
            drawRect(accent.copy(alpha = 0.22f), topLeft = Offset.Zero, size = Size(fillW, size.height))
            drawLine(accent, Offset(fillW, 0f), Offset(fillW, size.height), strokeWidth = 2.5.dp.toPx())
            for (q in 1..3) {
                val qx = size.width * (q * 0.25f)
                drawLine(ink.copy(alpha = 0.14f), Offset(qx, size.height * 0.65f), Offset(qx, size.height), strokeWidth = 1f)
            }
        }
        Row(
            Modifier.fillMaxSize().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText("POWER", style = geo(700, 10.sp, muted, tracking = 1.4.sp))
            BasicText("${(power * 100).roundToInt()}%", style = geo(700, 13.sp, ink, tracking = 0.6.sp))
        }
    }
}
