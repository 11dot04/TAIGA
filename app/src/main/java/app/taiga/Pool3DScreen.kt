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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.launch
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

private enum class PoolCard { NONE, ANGLE, SPIN, ONLINE }
private enum class PoolTab(val label: String) { EIGHT_BALL("8-BALL"), CUTTHROAT("CUT"), ONLINE("ONLINE"), LAB("LAB") }

private fun rotateByQuat(
    vx: Float,
    vy: Float,
    vz: Float,
    qx: Float,
    qy: Float,
    qz: Float,
    qw: Float,
): Triple<Float, Float, Float> {
    val tx = 2f * (qy * vz - qz * vy)
    val ty = 2f * (qz * vx - qx * vz)
    val tz = 2f * (qx * vy - qy * vx)
    return Triple(
        vx + qw * tx + (qy * tz - qz * ty),
        vy + qw * ty + (qz * tx - qx * tz),
        vz + qw * tz + (qx * ty - qy * tx),
    )
}

private fun defaultPlayersFor(mode: Pool3DRules.GameMode, who: String?): List<String> {
    val start = who?.takeIf { it in ORDER } ?: "ARYR"
    val rotated = listOf(start) + ORDER.filter { it != start }
    return rotated.take(mode.playerCount)
}

private fun respotCueForLab(balls: List<Pool3D.Ball>): Pair<List<Pool3D.Ball>, Boolean> {
    val cue = balls.firstOrNull { it.id == 0 } ?: return balls to false
    if (cue.status == Pool3D.BallStatus.ON_TABLE) return balls to false
    val (sx, sy) = Pool3DRules.findLegalCueSpot(balls, kitchenOnly = false)
    return balls.map { if (it.id == 0) Pool3D.Ball(0, sx, sy) else it } to true
}

private fun summarizeLabShot(result: Pool3D.ShotResult, respotted: Boolean): String {
    val parts = mutableListOf<String>()
    val hopMm = ((result.maxCueHeight - Pool3D.BALL_R) * 1000.0).roundToInt()
    if (hopMm >= 10) parts.add("HOP ${hopMm}MM")
    if (result.clearedIds.isNotEmpty()) parts.add("CLEARED #${result.clearedIds.sorted().joinToString(",")}")
    val offBalls = result.events.filterIsInstance<Pool3D.ShotEvent.OffTable>().map { it.ballId }.distinct()
    if (offBalls.isNotEmpty()) parts.add(if (0 in offBalls) "OFF TABLE" else "OFF #${offBalls.joinToString(",")}")
    val pocketed = result.events.filterIsInstance<Pool3D.ShotEvent.Pocketed>().map { it.ballId }.distinct()
    if (0 in pocketed) parts.add("SCRATCH")
    val objPotted = pocketed.filter { it != 0 }
    if (objPotted.isNotEmpty()) parts.add("POTTED #${objPotted.joinToString(",")}")
    if (result.firstHitId == null && offBalls.isEmpty() && pocketed.isEmpty()) parts.add("NO HIT")
    if (respotted) parts.add("RE-SPOTTED")
    return if (parts.isEmpty()) "CLEAN ROLL" else parts.joinToString(" · ")
}

@Composable
fun Pool3DScreen(who: String?, verified: Boolean = false, onBack: () -> Unit) {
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
    val cardBg = bg.copy(alpha = if (bg.luminance() > 0.45f) 0.78f else 0.74f)

    var tab by remember { mutableStateOf(PoolTab.EIGHT_BALL) }
    var preset by remember { mutableStateOf(Pool3D.Preset.RACK) }
    var match by remember {
        mutableStateOf(Pool3DRules.startMatch(Pool3DRules.GameMode.EIGHT_BALL, defaultPlayersFor(Pool3DRules.GameMode.EIGHT_BALL, who)))
    }
    var balls by remember { mutableStateOf(Pool3DRules.startingBallsFor(match)) }
    var aimYaw by remember { mutableDoubleStateOf(0.0) } // 0 = +X = straight up portrait table
    var elevDeg by remember { mutableDoubleStateOf(0.0) }
    var tipX by remember { mutableDoubleStateOf(0.0) }
    var tipY by remember { mutableDoubleStateOf(0.0) }

    // Async Firestore multiplayer state
    var onlineGames by remember { mutableStateOf<List<Pool3DOnlineGame>>(emptyList()) }
    var activeOnlineId by remember { mutableStateOf<String?>(null) }
    var replayedShotNum by remember { mutableIntStateOf(0) }
    var pendingShotInput by remember { mutableStateOf<Pool3D.ShotInput?>(null) }
    var pendingPreBalls by remember { mutableStateOf<List<Pool3D.Ball>>(emptyList()) }
    var isReplaying by remember { mutableStateOf(false) }
    var replayLabel by remember { mutableStateOf<String?>(null) }

    DisposableEffect(verified) {
        val stop = if (verified) Cloud.listenPool3D { onlineGames = it } else null
        onDispose { stop?.invoke() }
    }

    val activeOnlineGame = remember(onlineGames, activeOnlineId) {
        activeOnlineId?.let { id -> onlineGames.firstOrNull { it.id == id } }
    }
    val hasWaitingOnline = remember(onlineGames, who) {
        who != null && onlineGames.any { it.match.winner == null && it.match.currentPlayer == who }
    }

    var activeShot by remember { mutableStateOf<Pool3D.ShotResult?>(null) }
    var playFrame by remember { mutableIntStateOf(0) }
    var lastTrail by remember { mutableStateOf<List<Pool3D.BallSnap>>(emptyList()) }
    var statusText by remember { mutableStateOf(match.lastCall) }
    var statusHot by remember { mutableStateOf(false) }
    var lastOffCue by remember { mutableStateOf<Pool3D.BallSnap?>(null) }
    var openCard by remember { mutableStateOf(PoolCard.NONE) }
    var livePull by remember { mutableDoubleStateOf(0.0) }

    val shooting = activeShot != null
    val isOnline = tab == PoolTab.ONLINE && activeOnlineGame != null
    val isSpectating = isOnline && (who == null || who !in match.players)
    val inMatch = tab != PoolTab.LAB
    val myTurn = !isOnline || (!isSpectating && match.currentPlayer == who)
    val ballInHand = inMatch && !shooting && myTurn && match.ballInHand && match.winner == null
    val constraint = remember(balls, aimYaw) { Pool3D.cueConstraint(balls, aimYaw) }
    val effectiveElev = elevDeg.coerceIn(constraint.minElevationDeg, 75.0)
    val effectiveTipY = tipY.coerceIn(constraint.minTipY, 0.75)

    BackHandler {
        if (openCard != PoolCard.NONE) openCard = PoolCard.NONE else onBack()
    }

    LaunchedEffect(constraint.minElevationDeg, constraint.minTipY) {
        if (elevDeg < constraint.minElevationDeg) elevDeg = constraint.minElevationDeg
        if (tipY < constraint.minTipY) tipY = constraint.minTipY
    }

    fun resetTipAndPitchFor(b: List<Pool3D.Ball>, yaw: Double) {
        val c = Pool3D.cueConstraint(b, yaw)
        elevDeg = c.minElevationDeg
        tipX = 0.0
        tipY = 0.0.coerceAtLeast(c.minTipY)
    }

    fun startNewMatch(mode: Pool3DRules.GameMode, players: List<String> = defaultPlayersFor(mode, who)) {
        val m = Pool3DRules.startMatch(mode, players)
        val freshBalls = Pool3DRules.startingBallsFor(m)
        activeOnlineId = null
        replayedShotNum = 0
        isReplaying = false
        replayLabel = null
        match = m
        balls = freshBalls
        aimYaw = 0.0
        resetTipAndPitchFor(freshBalls, 0.0)
        activeShot = null
        playFrame = 0
        lastTrail = emptyList()
        lastOffCue = null
        statusText = m.lastCall
        statusHot = false
        openCard = PoolCard.NONE
    }

    fun openOnlineGame(g: Pool3DOnlineGame) {
        tab = PoolTab.ONLINE
        activeOnlineId = g.id
        match = g.match
        balls = g.balls
        aimYaw = 0.0
        resetTipAndPitchFor(g.balls, 0.0)
        lastTrail = emptyList()
        lastOffCue = null
        statusText = g.match.lastCall.ifBlank { "${g.match.currentPlayer} TO SHOOT" }
        statusHot = g.match.lastFoul || g.match.winner != null
        openCard = PoolCard.NONE
        // Trigger automatic replay of the latest shot when opening the match
        replayedShotNum = if (g.lastShot != null) g.lastShot.shotNumber - 1 else 0
    }

    fun triggerReplay(rec: Pool3DShotRecord) {
        if (shooting) return
        val shot = rec.toShotInput()
        val res = Pool3D.simulate(rec.preBalls, shot)
        isReplaying = true
        replayLabel = "REPLAY · ${rec.by}"
        playFrame = 0
        lastOffCue = null
        activeShot = res
    }

    // Sync incoming Firestore updates and auto-replay any new shot by another player
    LaunchedEffect(activeOnlineGame, shooting) {
        val g = activeOnlineGame ?: return@LaunchedEffect
        if (shooting) return@LaunchedEffect
        val ls = g.lastShot
        if (ls != null && ls.shotNumber > replayedShotNum) {
            replayedShotNum = ls.shotNumber
            match = g.match
            balls = ls.preBalls
            triggerReplay(ls)
        } else if (match.shotCount != g.match.shotCount || match.turnIdx != g.match.turnIdx || match.winner != g.match.winner) {
            match = g.match
            balls = g.balls
            resetTipAndPitchFor(g.balls, aimYaw)
            statusText = g.match.lastCall.ifBlank { "${g.match.currentPlayer} TO SHOOT" }
            statusHot = g.match.lastFoul || g.match.winner != null
        }
    }

    fun applyLabPreset(p: Pool3D.Preset) {
        activeOnlineId = null
        isReplaying = false
        replayLabel = null
        val b = Pool3D.presetBalls(p)
        preset = p
        balls = b
        aimYaw = 0.0
        resetTipAndPitchFor(b, 0.0)
        activeShot = null
        playFrame = 0
        lastTrail = emptyList()
        lastOffCue = null
        statusText = p.hint.uppercase()
        statusHot = false
        openCard = PoolCard.NONE
    }

    fun switchTab(next: PoolTab) {
        haptic.performHapticFeedback(Hx.tick)
        if (next == PoolTab.ONLINE) {
            openCard = PoolCard.ONLINE
            return
        }
        tab = next
        when (next) {
            PoolTab.EIGHT_BALL -> startNewMatch(Pool3DRules.GameMode.EIGHT_BALL)
            PoolTab.CUTTHROAT -> startNewMatch(Pool3DRules.GameMode.CUTTHROAT)
            PoolTab.LAB -> applyLabPreset(preset)
            PoolTab.ONLINE -> Unit
        }
    }

    fun cyclePlayer(slotIdx: Int) {
        if (!inMatch || isOnline || shooting) return
        val cur = match.players[slotIdx]
        val available = ORDER.filter { it == cur || it !in match.players }
        if (available.size < 2) return
        val nextName = available[(available.indexOf(cur) + 1) % available.size]
        val nextPlayers = match.players.toMutableList().also { it[slotIdx] = nextName }
        haptic.performHapticFeedback(Hx.tick)
        startNewMatch(match.mode, nextPlayers)
    }

    fun fireShot(power: Double) {
        if (shooting || !myTurn || (inMatch && match.winner != null)) return
        openCard = PoolCard.NONE
        val input = Pool3D.ShotInput(
            aimYaw = aimYaw,
            elevationDeg = effectiveElev,
            tipX = tipX,
            tipY = effectiveTipY,
            power = power.coerceIn(0.08, 1.0),
        )
        pendingPreBalls = balls.map { it.copy() }
        pendingShotInput = input
        isReplaying = false
        replayLabel = null
        val shot = Pool3D.simulate(balls, input)
        playFrame = 0
        lastOffCue = null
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

        if (isReplaying) {
            val g = activeOnlineGame
            if (g != null) {
                match = g.match
                balls = g.balls
                statusText = g.match.lastCall.ifBlank { "${g.match.currentPlayer} TO SHOOT" }
                statusHot = g.match.lastFoul || g.match.winner != null
                resetTipAndPitchFor(g.balls, aimYaw)
            }
            isReplaying = false
            replayLabel = null
        } else if (inMatch) {
            val (nextMatch, nextBalls) = Pool3DRules.evaluateShot(match, shot)
            val prevGame = activeOnlineGame
            val inp = pendingShotInput
            val shooter = match.currentPlayer
            match = nextMatch
            balls = nextBalls
            statusText = nextMatch.lastCall
            statusHot = nextMatch.lastFoul || nextMatch.winner != null || shot.clearedIds.isNotEmpty()
            resetTipAndPitchFor(nextBalls, aimYaw)
            if (isOnline && prevGame != null && inp != null) {
                val updated = applyOnlineShot(
                    game = prevGame,
                    shooter = shooter,
                    preBalls = pendingPreBalls,
                    shot = inp,
                    result = shot,
                    nextMatch = nextMatch,
                    nextBalls = nextBalls,
                )
                replayedShotNum = updated.match.shotCount
                Cloud.savePool3D(updated)
            }
        } else {
            val (settled, respotted) = respotCueForLab(shot.finalBalls)
            balls = settled
            statusText = summarizeLabShot(shot, respotted)
            statusHot = shot.clearedIds.isNotEmpty() ||
                shot.events.any { it is Pool3D.ShotEvent.Pocketed || it is Pool3D.ShotEvent.OffTable }
        }
        pendingShotInput = null

        val notable = shot.clearedIds.isNotEmpty() ||
            shot.events.any { it is Pool3D.ShotEvent.Pocketed || it is Pool3D.ShotEvent.OffTable }
        if (notable) haptic.performHapticFeedback(Hx.open) else haptic.performHapticFeedback(Hx.land)
        activeShot = null
    }

    val shownBalls: List<Pool3D.BallSnap> = activeShot?.let { s ->
        s.frames.getOrElse(playFrame) { s.frames.last() }
    } ?: balls.map {
        Pool3D.BallSnap(it.id, it.x.toFloat(), it.y.toFloat(), it.z.toFloat(), it.status, it.qx.toFloat(), it.qy.toFloat(), it.qz.toFloat(), it.qw.toFloat())
    }

    // Track pocket sink progress (0 -> 1 over ~12 frames) so potted balls drop into the hole smoothly
    val pocketSink: Map<Int, Pair<Pool3D.BallSnap, Float>> = remember(activeShot, playFrame) {
        val s = activeShot ?: return@remember emptyMap()
        val out = mutableMapOf<Int, Pair<Pool3D.BallSnap, Float>>()
        for (ballId in 0..15) {
            var potFrame = -1
            var prevSnap: Pool3D.BallSnap? = null
            val limit = minOf(playFrame, s.frames.lastIndex)
            for (f in 1..limit) {
                val cur = s.frames[f].firstOrNull { it.id == ballId } ?: continue
                val prev = s.frames[f - 1].firstOrNull { it.id == ballId } ?: continue
                if (prev.status == Pool3D.BallStatus.ON_TABLE && cur.status == Pool3D.BallStatus.POCKETED) {
                    potFrame = f
                    prevSnap = prev
                    break
                }
            }
            if (potFrame >= 0 && prevSnap != null) {
                val prog = ((playFrame - potFrame) / 10f).coerceIn(0f, 1f)
                if (prog < 1f) out[ballId] = prevSnap to prog
            }
        }
        out
    }

    val shownTrail: List<Pool3D.BallSnap> = activeShot?.let { s ->
        s.frames.take((playFrame + 1).coerceAtMost(s.frames.size)).mapNotNull { f -> f.firstOrNull { it.id == 0 } }
    } ?: lastTrail

    Box(Modifier.fillMaxSize().background(bg).pointerInput(Unit) { detectTapGestures { } }) {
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
            // ── Compact Top Header: Back + Mode Switcher (8-BALL / CUT / ONLINE / LAB) + Action ──
            Row(Modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .border(1.dp, hair, CircleShape)
                        .press("back") { onBack() },
                    contentAlignment = Alignment.Center,
                ) { Arrow(Dir.W, 17.dp, ink) }

                Row(
                    Modifier.weight(1f).height(30.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    PoolTab.entries.forEach { t ->
                        val on = tab == t || (t == PoolTab.ONLINE && openCard == PoolCard.ONLINE)
                        val dot = t == PoolTab.ONLINE && hasWaitingOnline && !on
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(6.dp))
                                .then(if (on) Modifier.background(ink) else Modifier.border(1.dp, if (dot) accent else hair, RoundedCornerShape(6.dp)))
                                .press(t.name) { switchTab(t) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                if (dot) Box(Modifier.size(5.dp).clip(CircleShape).background(accent))
                                BasicText(t.label, style = geo(700, 8.2.sp, if (on) bg else ink, tracking = 0.7.sp), maxLines = 1)
                            }
                        }
                    }
                }

                val hasReplay = isOnline && activeOnlineGame?.lastShot != null
                Box(
                    Modifier
                        .height(30.dp)
                        .border(1.dp, if (hasReplay) accent.copy(alpha = 0.6f) else hair, RoundedCornerShape(6.dp))
                        .press("reset") {
                            haptic.performHapticFeedback(Hx.tick)
                            when {
                                hasReplay -> activeOnlineGame?.lastShot?.let { triggerReplay(it) }
                                inMatch -> startNewMatch(match.mode, match.players)
                                else -> applyLabPreset(preset)
                            }
                        }
                        .padding(horizontal = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        when {
                            hasReplay -> "REPLAY"
                            inMatch -> "NEW"
                            else -> "RESET"
                        },
                        style = geo(700, 8.5.sp, if (hasReplay) accent else ink, tracking = 0.9.sp),
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            // ── Player Scoreboard & Turn Strip (Match Mode) OR Lab Preset Strip ──
            if (inMatch) {
                MatchScoreStrip(
                    match = match,
                    balls = balls,
                    ink = ink,
                    accent = accent,
                    hair = hair,
                    muted = muted,
                    onTapPlayer = { cyclePlayer(it) },
                )
                if (!isOnline && match.mode == Pool3DRules.GameMode.CUTTHROAT && match.shotCount == 0) {
                    Spacer(Modifier.height(5.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        BasicText("PLAYERS", style = geo(700, 8.sp, muted, tracking = 1.0.sp))
                        Spacer(Modifier.width(2.dp))
                        (2..5).forEach { cnt ->
                            val on = match.players.size == cnt
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(22.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .then(if (on) Modifier.background(accent) else Modifier.border(1.dp, hair, RoundedCornerShape(5.dp)))
                                    .pointerInput(cnt) {
                                        detectTapGestures {
                                            haptic.performHapticFeedback(Hx.tick)
                                            val poolNames = (listOfNotNull(who?.takeIf { it in ORDER }) + ORDER + "G5").distinct()
                                            startNewMatch(Pool3DRules.GameMode.CUTTHROAT, poolNames.take(cnt))
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                BasicText("${cnt}P", style = geo(700, 8.5.sp, if (on) onAccent else ink, tracking = 0.6.sp))
                            }
                        }
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth().height(34.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pool3D.Preset.entries.forEach { p ->
                        val on = preset == p
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(6.dp))
                                .then(if (on) Modifier.background(accent) else Modifier.border(1.dp, hair, RoundedCornerShape(6.dp)))
                                .press(p.id) {
                                    haptic.performHapticFeedback(Hx.tick)
                                    applyLabPreset(p)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(p.label, style = geo(700, 9.5.sp, if (on) onAccent else ink, tracking = 1.2.sp), maxLines = 1)
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // ── Main Resting Arena: BIG Portrait Table (strictly fitted, never collides with lever!) + Centered Power Lever ──
            Row(
                Modifier.weight(1f).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BoxWithConstraints(
                    Modifier.weight(1f).fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    val ratio = 0.55f // short side / long side including bezel
                    val fitW = minOf(maxWidth, maxHeight * ratio)
                    val fitH = fitW / ratio
                    PortraitPoolTableCanvas(
                        balls = shownBalls,
                        pocketSink = pocketSink,
                        trail = shownTrail,
                        lastOffCue = if (!shooting) lastOffCue else null,
                        aimYaw = aimYaw,
                        elevDeg = effectiveElev,
                        tipX = tipX,
                        tipY = effectiveTipY,
                        constraint = constraint,
                        shooting = shooting || !myTurn,
                        ballInHand = ballInHand,
                        kitchenOnly = match.kitchenOnly,
                        bg = bg,
                        ink = ink,
                        accent = accent,
                        modifier = Modifier.size(width = fitW, height = fitH),
                        onAim = { newYaw ->
                            aimYaw = newYaw
                            if (lastTrail.isNotEmpty()) lastTrail = emptyList()
                            if (lastOffCue != null) lastOffCue = null
                        },
                        onMoveCue = { nx, ny ->
                            if (Pool3DRules.isValidCuePlacement(balls, nx, ny, match.kitchenOnly)) {
                                balls = balls.map { if (it.id == 0) it.copy(x = nx, y = ny) else it }
                                lastTrail = emptyList()
                            }
                        },
                    )
                }

                // Vertical pull-down power lever cleanly separated on the right
                Box(
                    Modifier.width(50.dp).fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    VerticalPowerLever(
                        ink = ink,
                        accent = accent,
                        hair = hair,
                        muted = muted,
                        enabled = !shooting && myTurn && openCard == PoolCard.NONE && (!inMatch || match.winner == null),
                        onPullChange = { livePull = it },
                        onShoot = { power ->
                            livePull = 0.0
                            fireShot(power)
                        },
                    )
                }
            }

            Spacer(Modifier.height(74.dp))
        }

        // ── Bottom Floating Frosted Bar (Angle pill left, wrapping log center, small Spin ball right) ──
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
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

            // Wrapping status chip (never clips!)
            Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                val (chipMsg, hot) = when {
                    isReplaying && replayLabel != null -> replayLabel!! to true
                    shooting -> {
                        val liveCue = shownBalls.firstOrNull { it.id == 0 }
                        val hopMm = liveCue?.let { ((it.z - Pool3D.BALL_R) * 1000.0).coerceAtLeast(0.0).roundToInt() } ?: 0
                        (if (hopMm >= 8) "Z +${hopMm}MM" else "IN MOTION") to true
                    }
                    livePull >= 0.04 -> "PULL ${(livePull * 100).roundToInt()}%" to true
                    isSpectating && match.winner == null -> "WATCHING · ${match.currentPlayer}\n${statusText}" to false
                    isOnline && !myTurn && match.winner == null -> "WAITING · ${match.currentPlayer}\n${statusText}" to false
                    ballInHand -> (if (match.kitchenOnly) "BALL IN HAND\nBEHIND LINE" else "BALL IN HAND\nDRAG CUE") to true
                    else -> statusText to statusHot
                }
                StatusChip(chipMsg, if (hot) accent else ink, cardBg, tableHaze, pillStyle, hot)
            }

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

        // ── Match Winner Frosted Banner ──
        if (inMatch && match.winner != null && !shooting && openCard == PoolCard.NONE) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 32.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .hazeBlur(input = HazeInput.Backdrop(tableHaze), style = frostStyle)
                    .background(cardBg)
                    .border(1.5.dp, accent, RoundedCornerShape(18.dp))
                    .padding(horizontal = 24.dp, vertical = 20.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    BasicText(match.mode.label, style = geo(700, 10.sp, accent, tracking = 1.6.sp))
                    Spacer(Modifier.height(4.dp))
                    BasicText("${match.winner} WINS", style = sans(900, 26.sp, ink, tracking = (-0.6).sp))
                    Spacer(Modifier.height(4.dp))
                    BasicText(match.lastCall, style = sans(500, 12.sp, muted, line = 16.sp).copy(textAlign = TextAlign.Center))
                    Spacer(Modifier.height(14.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(accent)
                            .press("rematch") {
                                if (isOnline && verified) {
                                    val g = newOnlinePool3DGame(match.mode, match.players)
                                    Cloud.savePool3D(g)
                                    openOnlineGame(g)
                                } else {
                                    startNewMatch(match.mode, match.players)
                                }
                            }
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                    ) {
                        BasicText("REMATCH", style = geo(700, 11.sp, onAccent, tracking = 1.4.sp))
                    }
                }
            }
        }

        // ── Frosted Floating Settings Cards (Cue Angle, Spin & Online Lobby) ──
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
                        .pointerInput(Unit) { detectTapGestures { } },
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
                        PoolCard.ONLINE -> FrostedOnlineLobbyCard(
                            who = who,
                            verified = verified,
                            games = onlineGames,
                            activeId = activeOnlineId,
                            haze = tableHaze,
                            style = frostStyle,
                            cardBg = cardBg,
                            ink = ink,
                            accent = accent,
                            onAccent = onAccent,
                            hair = hair,
                            muted = muted,
                            onOpen = { openOnlineGame(it) },
                            onCreate = { mode, players ->
                                val g = newOnlinePool3DGame(mode, players)
                                Cloud.savePool3D(g)
                                openOnlineGame(g)
                            },
                            onDelete = { id ->
                                Cloud.deletePool3D(id)
                                if (activeOnlineId == id) {
                                    activeOnlineId = null
                                    switchTab(PoolTab.EIGHT_BALL)
                                }
                            },
                            onClose = { openCard = PoolCard.NONE },
                        )
                        PoolCard.NONE -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun FrostedOnlineLobbyCard(
    who: String?,
    verified: Boolean,
    games: List<Pool3DOnlineGame>,
    activeId: String?,
    haze: HazeState,
    style: HazeBlurStyle,
    cardBg: Color,
    ink: Color,
    accent: Color,
    onAccent: Color,
    hair: Color,
    muted: Color,
    onOpen: (Pool3DOnlineGame) -> Unit,
    onCreate: (Pool3DRules.GameMode, List<String>) -> Unit,
    onDelete: (String) -> Unit,
    onClose: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(18.dp)
    val others = remember(who) { ORDER.filter { it != who } }
    var picked by remember(who) { mutableStateOf(others.take(1).toSet()) }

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
                BasicText("ONLINE RACKS", style = geo(700, 10.sp, accent, tracking = 1.5.sp))
                BasicText("Take turns across phones with full shot replay", style = sans(500, 11.sp, muted, line = 14.sp))
            }
            Box(
                Modifier
                    .border(1.dp, hair, RoundedCornerShape(8.dp))
                    .press("online_done") { onClose() }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                BasicText("CLOSE", style = geo(700, 9.sp, ink, tracking = 1.1.sp))
            }
        }

        Spacer(Modifier.height(12.dp))

        if (!verified || who == null || who !in ORDER) {
            BasicText(
                "Claim your handle on Home to start and join online racks.",
                style = sans(500, 12.sp, muted, line = 17.sp),
            )
            return@Column
        }

        // Active & finished games list
        if (games.isEmpty()) {
            Box(
                Modifier.fillMaxWidth().border(1.dp, hair, RoundedCornerShape(10.dp)).padding(14.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText("No online racks yet. Start one below.", style = sans(500, 12.sp, muted))
            }
        } else {
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(minOf((games.size * 58).dp, 196.dp))
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                games.forEach { g ->
                    val myTurn = g.match.winner == null && g.match.currentPlayer == who
                    val isOpen = g.id == activeId
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isOpen) accent.copy(alpha = 0.14f) else Color.Transparent)
                            .border(1.dp, if (myTurn || isOpen) accent.copy(alpha = 0.7f) else hair, RoundedCornerShape(10.dp))
                            .pointerInput(g.id) {
                                detectTapGestures {
                                    haptic.performHapticFeedback(Hx.open)
                                    onOpen(g)
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            BasicText(
                                g.match.players.joinToString(" × "),
                                style = sans(800, 12.5.sp, ink, tracking = 0.2.sp),
                                maxLines = 1,
                            )
                            BasicText(
                                "${g.match.mode.label} · ${g.match.shotCount} shots" +
                                    (if (g.match.winner != null) " · ${g.match.winner} won" else " · ${g.match.currentPlayer}'s turn"),
                                style = geo(600, 8.5.sp, if (myTurn) accent else muted, tracking = 0.6.sp),
                                maxLines = 1,
                            )
                        }
                        val isSpectate = who !in g.match.players && g.match.winner == null
                        if (myTurn) {
                            BasicText("YOUR TURN", style = geo(700, 8.sp, accent, tracking = 0.9.sp))
                            Spacer(Modifier.width(8.dp))
                        } else if (isSpectate) {
                            BasicText("WATCH", style = geo(700, 8.sp, muted, tracking = 0.9.sp))
                            Spacer(Modifier.width(8.dp))
                        }
                        Box(
                            Modifier
                                .border(1.dp, hair, RoundedCornerShape(6.dp))
                                .pointerInput(g.id) {
                                    detectTapGestures {
                                        haptic.performHapticFeedback(Hx.tick)
                                        onDelete(g.id)
                                    }
                                }
                                .padding(horizontal = 7.dp, vertical = 4.dp),
                        ) {
                            BasicText("×", style = sans(700, 12.sp, muted))
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        BasicText("NEW RACK · PICK OPPONENT(S)", style = geo(700, 9.sp, muted, tracking = 1.2.sp))
        Spacer(Modifier.height(8.dp))

        // Opponent picker (allow 1–3 other group handles for 2–4P online)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            others.forEach { p ->
                val on = p in picked
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .then(if (on) Modifier.background(ink) else Modifier.border(1.dp, hair, RoundedCornerShape(8.dp)))
                        .pointerInput(p, picked) {
                            detectTapGestures {
                                haptic.performHapticFeedback(Hx.tick)
                                picked = if (on && picked.size > 1) picked - p
                                else if (!on) picked + p
                                else picked
                            }
                        }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(p, style = geo(700, 10.sp, if (on) cardBg.copy(alpha = 1f) else ink, tracking = 0.8.sp))
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val can8 = picked.isNotEmpty()
            val canCut = picked.isNotEmpty()
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (can8) accent else ink.copy(alpha = 0.14f))
                    .pointerInput(who, picked) {
                        if (can8) {
                            detectTapGestures {
                                haptic.performHapticFeedback(Hx.open)
                                onCreate(Pool3DRules.GameMode.EIGHT_BALL, listOf(who, picked.first()))
                            }
                        }
                    }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText("NEW 8-BALL", style = geo(700, 10.sp, if (can8) onAccent else muted, tracking = 1.1.sp))
            }
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .then(if (canCut) Modifier.background(ink) else Modifier.border(1.dp, hair, RoundedCornerShape(8.dp)))
                    .pointerInput(who, picked) {
                        if (canCut) {
                            detectTapGestures {
                                haptic.performHapticFeedback(Hx.open)
                                onCreate(Pool3DRules.GameMode.CUTTHROAT, listOf(who) + picked.toList())
                            }
                        }
                    }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText("NEW CUT (${picked.size + 1}P)", style = geo(700, 10.sp, if (canCut) cardBg.copy(alpha = 1f) else muted.copy(alpha = 0.55f), tracking = 1.0.sp))
            }
        }
    }
}

@Composable
private fun MatchScoreStrip(
    match: Pool3DRules.MatchState,
    balls: List<Pool3D.Ball>,
    ink: Color,
    accent: Color,
    hair: Color,
    muted: Color,
    onTapPlayer: (Int) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(if (match.players.size >= 4) 4.dp else 6.dp),
    ) {
        match.players.forEachIndexed { idx, p ->
            val isTurn = idx == match.turnIdx && match.winner == null
            val group = match.groups[p] ?: Pool3DRules.Group.OPEN
            val ids = Pool3DRules.ballIdsForPlayer(match, p).sorted()
            val rem = Pool3DRules.remainingForPlayer(match, balls, p)
            val eliminated = match.mode == Pool3DRules.GameMode.CUTTHROAT && rem == 0
            val compact = match.players.size >= 4
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isTurn) accent.copy(alpha = 0.14f) else Color.Transparent)
                    .border(if (isTurn) 1.5.dp else 1.dp, if (isTurn) accent else hair, RoundedCornerShape(8.dp))
                    .pointerInput(p, idx) { detectTapGestures { onTapPlayer(idx) } }
                    .padding(horizontal = if (compact) 5.dp else 8.dp, vertical = 6.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        if (isTurn) BasicText("→", style = geo(700, 9.sp, accent))
                        BasicText(
                            p,
                            style = sans(800, if (compact) 10.sp else 11.5.sp, if (eliminated) muted.copy(alpha = 0.45f) else ink, tracking = 0.1.sp),
                            maxLines = 1,
                        )
                    }
                    BasicText(
                        if (match.mode == Pool3DRules.GameMode.EIGHT_BALL && group != Pool3DRules.Group.OPEN && rem == 0) "ON 8" else Pool3DRules.labelForPlayer(match, p),
                        style = geo(700, if (compact) 6.5.sp else 7.5.sp, if (isTurn) accent else muted, tracking = 0.4.sp),
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.height(4.dp))
                if (group != Pool3DRules.Group.OPEN) {
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                        ids.forEach { id ->
                            val onTable = balls.any { it.id == id && it.status == Pool3D.BallStatus.ON_TABLE }
                            val c = BALL_COLORS[id] ?: Color.Gray
                            Box(
                                Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (onTable) c else ink.copy(alpha = 0.14f))
                                    .border(0.6.dp, if (onTable && id in 9..15) Color.White.copy(alpha = 0.8f) else Color.Transparent, CircleShape),
                            )
                        }
                    }
                } else {
                    BasicText(
                        if (match.isBreak) "BREAK" else "OPEN TABLE",
                        style = geo(600, 7.5.sp, muted.copy(alpha = 0.7f), tracking = 0.8.sp),
                    )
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
            .clip(RoundedCornerShape(14.dp))
            .hazeBlur(input = HazeInput.Backdrop(haze), style = style)
            .background(cardBg)
            .border(1.dp, if (highlight) textColor.copy(alpha = 0.45f) else textColor.copy(alpha = 0.22f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text,
            style = geo(700, 8.5.sp, textColor, tracking = 0.7.sp, line = 11.sp).copy(textAlign = TextAlign.Center),
            maxLines = 2,
        )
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
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Canvas(Modifier.size(width = 24.dp, height = 20.dp)) {
            val baseY = size.height * 0.80f
            val ballC = Offset(size.width * 0.78f, baseY - 3.6.dp.toPx())
            drawLine(ink.copy(alpha = 0.4f), Offset(0f, baseY), Offset(size.width, baseY), strokeWidth = 1.dp.toPx())
            val rad = Math.toRadians(elevDeg)
            val len = size.width * 0.62f
            val tip = Offset(ballC.x - (cos(rad) * 4.5.dp.toPx()).toFloat(), ballC.y - (sin(rad) * 4.5.dp.toPx()).toFloat())
            val butt = Offset(ballC.x - (cos(rad) * len).toFloat(), ballC.y - (sin(rad) * len).toFloat())
            drawLine(if (locked || active) accent else ink, tip, butt, strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(Color(0xFFF6F4EE), radius = 3.6.dp.toPx(), center = ballC)
            drawCircle(ink.copy(alpha = 0.7f), radius = 3.6.dp.toPx(), center = ballC, style = Stroke(0.8.dp.toPx()))
        }
        Column {
            BasicText("${elevDeg.roundToInt()}°", style = geo(700, 12.5.sp, if (locked || active) accent else ink, tracking = 0.3.sp))
            BasicText(
                if (locked) "LOCK" else "ANGLE",
                style = geo(700, 7.sp, if (locked) accent else ink.copy(alpha = 0.55f), tracking = 1.0.sp),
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
            style = geo(700, 9.5.sp, if (dragging) accent else muted, tracking = 1.0.sp),
        )
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier
                .width(44.dp)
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
                            if (power >= 0.08f) onShoot(power.toDouble())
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
                    val hy = 16.dp.toPx()
                    drawLine(accent, Offset(8.dp.toPx(), hy), Offset(size.width - 8.dp.toPx(), hy), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        BasicText("↓ PULL", style = geo(700, 8.sp, muted, tracking = 0.8.sp))
    }
}

@Composable
private fun PortraitPoolTableCanvas(
    balls: List<Pool3D.BallSnap>,
    pocketSink: Map<Int, Pair<Pool3D.BallSnap, Float>>,
    trail: List<Pool3D.BallSnap>,
    lastOffCue: Pool3D.BallSnap?,
    aimYaw: Double,
    elevDeg: Double,
    tipX: Double,
    tipY: Double,
    constraint: Pool3D.CueConstraint,
    shooting: Boolean,
    ballInHand: Boolean,
    kitchenOnly: Boolean,
    bg: Color,
    ink: Color,
    accent: Color,
    modifier: Modifier = Modifier,
    onAim: (Double) -> Unit,
    onMoveCue: (Double, Double) -> Unit,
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

    var draggingCue by remember { mutableStateOf(false) }
    val curBalls by rememberUpdatedState(balls)
    val curShooting by rememberUpdatedState(shooting)
    val curBallInHand by rememberUpdatedState(ballInHand)
    val curOnAim by rememberUpdatedState(onAim)
    val curOnMoveCue by rememberUpdatedState(onMoveCue)

    // Rotate physics table 90 deg: screenX = cx + physY * scale, screenY = cy - physX * scale
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, ink.copy(alpha = 0.28f), RoundedCornerShape(10.dp))
            .background(railFill)
            .pointerInput(Unit) {
                detectTapGestures { pos ->
                    if (curShooting) return@detectTapGestures
                    val cue = curBalls.firstOrNull { it.id == 0 && it.status == Pool3D.BallStatus.ON_TABLE } ?: return@detectTapGestures
                    val pad = size.width * 0.085f
                    val innerW = (size.width - pad * 2f).coerceAtLeast(1f)
                    val innerH = (size.height - pad * 2f).coerceAtLeast(1f)
                    val scale = minOf(innerW / (Pool3D.HALF_H.toFloat() * 2f), innerH / (Pool3D.HALF_W.toFloat() * 2f))
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val physX = -(pos.y - cy) / scale
                    val physY = (pos.x - cx) / scale
                    if (curBallInHand) {
                        val cuePx = Offset(cx + cue.y * scale, cy - cue.x * scale)
                        val grabR = maxOf(Pool3D.BALL_R.toFloat() * scale * 4.5f, 44.dp.toPx())
                        if (hypot(pos.x - cuePx.x, pos.y - cuePx.y) < grabR) {
                            curOnMoveCue(physX.toDouble(), physY.toDouble())
                            return@detectTapGestures
                        }
                    }
                    val dx = physX - cue.x
                    val dy = physY - cue.y
                    if (hypot(dx, dy) > 0.03f) curOnAim(atan2(dy.toDouble(), dx.toDouble()))
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { start ->
                        if (curShooting) {
                            draggingCue = false
                            return@detectDragGestures
                        }
                        val cue = curBalls.firstOrNull { it.id == 0 && it.status == Pool3D.BallStatus.ON_TABLE }
                        if (curBallInHand && cue != null) {
                            val pad = size.width * 0.085f
                            val innerW = (size.width - pad * 2f).coerceAtLeast(1f)
                            val innerH = (size.height - pad * 2f).coerceAtLeast(1f)
                            val scale = minOf(innerW / (Pool3D.HALF_H.toFloat() * 2f), innerH / (Pool3D.HALF_W.toFloat() * 2f))
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.5f
                            val cuePx = Offset(cx + cue.y * scale, cy - cue.x * scale)
                            val grabR = maxOf(Pool3D.BALL_R.toFloat() * scale * 5.0f, 52.dp.toPx())
                            draggingCue = hypot(start.x - cuePx.x, start.y - cuePx.y) < grabR
                        } else {
                            draggingCue = false
                        }
                    },
                    onDragEnd = { draggingCue = false },
                    onDragCancel = { draggingCue = false },
                ) { change, _ ->
                    if (curShooting) return@detectDragGestures
                    change.consume()
                    val pad = size.width * 0.085f
                    val innerW = (size.width - pad * 2f).coerceAtLeast(1f)
                    val innerH = (size.height - pad * 2f).coerceAtLeast(1f)
                    val scale = minOf(innerW / (Pool3D.HALF_H.toFloat() * 2f), innerH / (Pool3D.HALF_W.toFloat() * 2f))
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val physX = (-(change.position.y - cy) / scale).toDouble()
                    val physY = ((change.position.x - cx) / scale).toDouble()
                    if (draggingCue && curBallInHand) {
                        curOnMoveCue(physX, physY)
                    } else {
                        val cue = curBalls.firstOrNull { it.id == 0 && it.status == Pool3D.BallStatus.ON_TABLE } ?: return@detectDragGestures
                        val dx = physX - cue.x
                        val dy = physY - cue.y
                        if (hypot(dx, dy) > 0.03) curOnAim(atan2(dy, dx))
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
            val tw = Pool3D.HALF_H.toFloat() * 2f * scale
            val th = Pool3D.HALF_W.toFloat() * 2f * scale
            val tLeft = cx - tw * 0.5f
            val tTop = cy - th * 0.5f
            val ballR = Pool3D.BALL_R.toFloat() * scale

            fun toScreen(physX: Float, physY: Float) = Offset(cx + physY * scale, cy - physX * scale)

            // Playing surface with subtle overhead lamp vignette so shadows read richly
            drawRect(cloth, topLeft = Offset(tLeft, tTop), size = Size(tw, th))
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = if (lightBg) 0.14f else 0.07f), Color.Black.copy(alpha = 0.18f)),
                    center = Offset(cx, cy),
                    radius = th * 0.62f,
                ),
                topLeft = Offset(tLeft, tTop),
                size = Size(tw, th),
            )
            // Inner cushion drop shadow around all 4 rails for real depth
            drawRect(Color.Black.copy(alpha = 0.25f), topLeft = Offset(tLeft, tTop), size = Size(tw, th), style = Stroke(3.dp.toPx()))
            drawRect(railStroke, topLeft = Offset(tLeft, tTop), size = Size(tw, th), style = Stroke(1.dp.toPx()))

            // Head string (bottom quarter), center line, spots
            val markInk = if (lightBg) Color(0xFF1A1A1A).copy(alpha = 0.14f) else Color(0xFFF6F4EE).copy(alpha = 0.13f)
            val headY = cy + Pool3D.HALF_W.toFloat() * 0.50f * scale
            if (ballInHand && kitchenOnly) {
                drawRect(accent.copy(alpha = 0.10f), topLeft = Offset(tLeft, headY), size = Size(tw, (tTop + th) - headY))
            }
            drawLine(if (ballInHand && kitchenOnly) accent.copy(alpha = 0.7f) else markInk, Offset(tLeft, headY), Offset(tLeft + tw, headY), strokeWidth = 1.2f)
            drawLine(markInk, Offset(tLeft, cy), Offset(tLeft + tw, cy), strokeWidth = 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f)))
            drawCircle(markInk, radius = 3.dp.toPx(), center = Offset(cx, cy))
            drawCircle(markInk, radius = 2.5.dp.toPx(), center = toScreen(Pool3D.HALF_W.toFloat() * 0.45f, 0f))

            // Rail diamonds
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
                drawCircle(Color(0xFF060606), radius = pR, center = p)
                drawCircle(Color.Black.copy(alpha = 0.45f), radius = pR + 2f, center = p, style = Stroke(2f))
                drawCircle(accent.copy(alpha = 0.25f), radius = pR, center = p, style = Stroke(1f))
            }

            // Trajectory trail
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

            // Sinking animation for newly pocketed balls
            pocketSink.values.forEach { (snap, prog) ->
                val center = toScreen(snap.x, snap.y)
                val shrink = (1f - prog * 0.65f).coerceAtLeast(0.2f)
                drawPoolBall3D(snap, center, ballR * shrink, accent, tipX, tipY, shooting = true, alpha = 1f - prog, numPaint = numPaint)
            }

            // Aim line, ghost ball & foreshortened cue stick
            val cue = balls.firstOrNull { it.id == 0 && it.status == Pool3D.BallStatus.ON_TABLE }
            if (!shooting && cue != null) {
                val cuePos = toScreen(cue.x, cue.y)
                if (ballInHand) {
                    drawCircle(accent.copy(alpha = 0.85f), radius = ballR * 1.65f, center = cuePos, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))))
                }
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

                val sx = fyPhys
                val sy = -fxPhys
                val shaftLen = (0.58f * scale) * cos(Math.toRadians(elevDeg)).toFloat().coerceAtLeast(0.28f)
                val tipGap = ballR * 1.45f
                val sStart = Offset(cuePos.x - sx * tipGap, cuePos.y - sy * tipGap)
                val sEnd = Offset(cuePos.x - sx * (tipGap + shaftLen), cuePos.y - sy * (tipGap + shaftLen))
                drawLine(Color.Black.copy(alpha = 0.28f), sStart + Offset(2.5f, 3.5f), sEnd + Offset(2.5f, 3.5f), strokeWidth = 5.dp.toPx(), cap = StrokeCap.Round)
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

            // Grounded contact shadows + offset cast shadows (separate cleanly when airborne!)
            val activeBalls = balls.filter { it.status == Pool3D.BallStatus.ON_TABLE }.sortedBy { it.z }
            activeBalls.forEach { b ->
                val h = (b.z - Pool3D.BALL_R.toFloat()).coerceAtLeast(0f)
                val ground = toScreen(b.x, b.y)
                val airborne = b.z > Pool3D.BALL_R.toFloat() * 1.35f
                val shadowOff = Offset(h * scale * 0.55f + 2.2f, h * scale * 0.72f + 3.0f)
                val shadowScale = (1f - h / (Pool3D.BALL_R.toFloat() * 14f)).coerceIn(0.60f, 1.04f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.Black.copy(alpha = (0.44f - h / (Pool3D.BALL_R.toFloat() * 16f)).coerceIn(0.14f, 0.44f)), Color.Transparent),
                        center = ground + shadowOff,
                        radius = ballR * shadowScale * 1.25f,
                    ),
                    radius = ballR * shadowScale * 1.25f,
                    center = ground + shadowOff,
                )
                if (!airborne) {
                    // Tight ambient occlusion ring right beneath resting balls so they sit solidly on the slate
                    drawCircle(Color.Black.copy(alpha = 0.24f), radius = ballR * 1.02f, center = ground + Offset(0.5f, 1.2f))
                } else {
                    drawCircle(accent.copy(alpha = 0.75f), radius = ballR * 1.15f, center = ground, style = Stroke(1.2.dp.toPx()))
                }
            }

            // 3D rolling spheres sorted by height
            activeBalls.forEach { b ->
                val h = (b.z - Pool3D.BALL_R.toFloat()).coerceAtLeast(0f)
                val ground = toScreen(b.x, b.y)
                val liftPx = h * scale * 0.58f
                val center = Offset(ground.x, ground.y - liftPx)
                val visR = ballR * (1f + (h / Pool3D.BALL_R.toFloat()) * 0.13f).coerceAtMost(1.62f)
                drawPoolBall3D(b, center, visR, accent, tipX, tipY, shooting, alpha = 1f, numPaint = numPaint)
                if (b.z > Pool3D.BALL_R.toFloat() * 1.35f) {
                    drawLine(accent.copy(alpha = 0.55f), ground, center, strokeWidth = 1.dp.toPx())
                }
            }

            // Off-table ghost marker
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

/**
 * Draws one billiard ball with 3D quaternion-driven rolling animation:
 * rotated stripe band, moving/foreshortening number badge, cue chalk dot,
 * spherical lighting gradient, and specular highlight.
 */
private fun DrawScope.drawPoolBall3D(
    b: Pool3D.BallSnap,
    center: Offset,
    r: Float,
    accent: Color,
    tipX: Double,
    tipY: Double,
    shooting: Boolean,
    alpha: Float,
    numPaint: Paint,
) {
    val baseColor = (BALL_COLORS[b.id] ?: Color(0xFFCCCCCC)).copy(alpha = alpha)
    val circle = Path().apply { addOval(Rect(center.x - r, center.y - r, center.x + r, center.y + r)) }

    // Rotate body axes into world space, then project onto portrait screen: (screenX = physY, screenY = -physX)
    val (p1x, p1y, p1z) = rotateByQuat(0f, 0f, 1f, b.qx, b.qy, b.qz, b.qw) // number badge pole
    val (sAx, sAy, _) = rotateByQuat(0f, 1f, 0f, b.qx, b.qy, b.qz, b.qw)   // stripe axis perpendicular to pole

    if (b.id in 9..15) {
        drawCircle(Color(0xFFF6F4EE).copy(alpha = alpha), radius = r, center = center)
        clipPath(circle) {
            val axisScrX = sAy
            val axisScrY = -sAx
            val bandDeg = Math.toDegrees(atan2(axisScrY.toDouble(), axisScrX.toDouble())).toFloat()
            rotate(degrees = bandDeg, pivot = center) {
                drawRect(baseColor, topLeft = Offset(center.x - r * 0.56f, center.y - r * 1.4f), size = Size(r * 1.12f, r * 2.8f))
            }
        }
    } else {
        drawCircle(baseColor, radius = r, center = center)
    }

    // Badge / chalk dot riding the sphere surface
    clipPath(circle) {
        if (b.id == 0) {
            if (!shooting) {
                val dotX = center.x + (tipX.toFloat() * r * 0.65f)
                val dotY = center.y - (tipY.toFloat() * r * 0.65f)
                drawCircle(accent.copy(alpha = alpha), radius = (r * 0.20f).coerceAtLeast(1.8f), center = Offset(dotX, dotY))
            } else {
                // While rolling, show a tiny moving chalk/measles dot driven by the quaternion
                val dot = if (p1z >= 0f) Triple(p1y, -p1x, p1z) else Triple(-p1y, p1x, -p1z)
                val dc = Offset(center.x + dot.first * r * 0.86f, center.y + dot.second * r * 0.86f)
                drawCircle(accent.copy(alpha = (0.35f + 0.65f * dot.third) * alpha), radius = (r * 0.17f).coerceAtLeast(1.4f), center = dc)
            }
        } else {
            // Draw whichever pole faces the camera so the number stays legible while unmistakably tumbling
            val facingFront = p1z >= 0f
            val scrX = if (facingFront) p1y else -p1y
            val scrY = if (facingFront) -p1x else p1x
            val depth = abs(p1z).coerceIn(0f, 1f)
            if (depth > 0.16f) {
                val badgeC = Offset(center.x + scrX * r * 0.86f, center.y + scrY * r * 0.86f)
                val badgeR = r * (0.34f + 0.15f * depth)
                drawCircle(Color(0xFFF8F6F0).copy(alpha = alpha * (0.55f + 0.45f * depth)), radius = badgeR, center = badgeC)
                if (depth > 0.38f) {
                    numPaint.color = Color(0xFF141412).copy(alpha = alpha * ((depth - 0.25f) / 0.75f).coerceIn(0f, 1f)).toArgb()
                    numPaint.textSize = badgeR * 1.38f
                    val fm = numPaint.fontMetrics
                    val baseline = badgeC.y - (fm.ascent + fm.descent) * 0.5f
                    drawContext.canvas.nativeCanvas.drawText(b.id.toString(), badgeC.x, baseline, numPaint)
                }
            }
        }

        // Spherical shading gradient (gives tangible 3D volume instead of flat circles)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.34f * alpha)),
                center = Offset(center.x - r * 0.28f, center.y - r * 0.28f),
                radius = r * 1.32f,
            ),
            radius = r,
            center = center,
        )
    }

    drawCircle(Color.Black.copy(alpha = 0.35f * alpha), radius = r, center = center, style = Stroke(0.9f))
    drawCircle(Color.White.copy(alpha = 0.42f * alpha), radius = r * 0.22f, center = Offset(center.x - r * 0.30f, center.y - r * 0.30f))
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
        ElevationProfileCanvas(elevDeg, constraint, ink, accent, onChange)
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
        TipStrikeCanvas(tipX, tipY, minTipY, ink, accent, Modifier.size(188.dp), onChange)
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
