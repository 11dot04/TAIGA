package app.taiga

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun LudoPlayScreen(who: String?, repo: MatchRepo?, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val store = remember(ctx) { LudoSaveStore(ctx) }
    var state by remember(store) { mutableStateOf(store.load() ?: LudoEngine.newGame()) }
    var announcement by remember(store) {
        mutableStateOf(
            if (state.revision > 0) "Picked up where the last game stopped. NEW GAME starts over."
            else "Four players. One phone. Pass it after every turn.",
        )
    }
    // while the die tumbles or a token walks, the screen takes no input
    var busy by remember { mutableStateOf(false) }
    var tumbling by remember { mutableStateOf(false) }
    var face by remember { mutableStateOf<Int?>(null) }      // what the die shows
    var spin by remember { mutableStateOf(0f) }
    var mover by remember { mutableStateOf<Mover?>(null) }   // the token being walked along its path
    // what happened this sitting, kept for the match record, and whether it has been logged
    val log = remember { mutableListOf<MatchEvent>() }
    var logged by remember { mutableStateOf(false) }
    fun note(event: LudoEvent) {
        val n = log.size
        val e = when (event) {
            is LudoEvent.DieRolled -> MatchEvent("l$n", "roll", event.playerId, note = "${event.value}")
            is LudoEvent.TokenEntered -> MatchEvent("l$n", "enter", event.playerId)
            is LudoEvent.TokenMoved -> MatchEvent("l$n", "move", event.playerId, note = "${walkIndex(event.from)}>${walkIndex(event.to)}")
            is LudoEvent.TokenCaptured -> MatchEvent("l$n", "capture", event.byPlayerId, event.ownerId)
            is LudoEvent.TokenFinished -> MatchEvent("l$n", "home", event.playerId)
            is LudoEvent.PlayerPlaced -> MatchEvent("l$n", "placed", event.playerId, note = "${event.place}")
            else -> return
        }
        log += e
    }
    val scope = rememberCoroutineScope()
    // starting over mid-game asks twice, so a stray tap does not throw the game away
    var sure by remember { mutableStateOf(false) }
    LaunchedEffect(sure) { if (sure) { delay(3000); sure = false } }
    BackHandler(onBack = onBack)
    LaunchedEffect(state) { store.save(state) }

    val current = state.player(state.currentPlayerId)
    val legal = remember(state) { LudoEngine.legalMoves(state) }

    /** Plays one move: the token walks, then the state lands. The caller holds `busy`. */
    suspend fun play(tokenId: String) {
        val result = LudoEngine.apply(state, LudoCommand.MoveToken(state.currentPlayerId, tokenId, commandId(state, "move"), state.revision))
        if (result !is LudoTransition.Accepted) return
        result.events.forEach(::note)
        val moved = result.events.filterIsInstance<LudoEvent.TokenMoved>().firstOrNull()
        if (moved != null) walk(moved, tokenId, { haptic.performHapticFeedback(Hx.tick) }) { mover = it }
        mover = null
        state = result.state
        announcement = result.events.lastOrNull { it !is LudoEvent.TurnPassed }?.let(::eventCopy) ?: "Move complete."
        val turn = result.events.filterIsInstance<LudoEvent.TurnPassed>().firstOrNull()
        if (turn != null) announcement += " ${turn.toPlayerId}'s turn."
        when {
            result.events.any { it is LudoEvent.TokenCaptured } -> haptic.performHapticFeedback(Hx.hit)
            result.events.any { it is LudoEvent.TokenFinished } -> haptic.performHapticFeedback(Hx.open)
            else -> haptic.performHapticFeedback(Hx.land)
        }
    }

    Column(
        Modifier.fillMaxSize().background(Black).statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                BasicText("TAIGA · LUDO", style = sans(800, 10.sp, Orange, tracking = 1.5.sp))
                BasicText(if (state.phase == LudoPhase.COMPLETE) "The order" else "${state.currentPlayerId}'s turn", style = sans(800, 25.sp, Paper, tracking = (-0.8).sp))
            }
            if (state.phase != LudoPhase.COMPLETE) {
                BasicText(
                    if (sure) "SURE? TAP AGAIN" else "NEW GAME",
                    Modifier.press(sure) {
                        if (sure) {
                            store.clear()
                            state = LudoEngine.newGame()
                            face = null
                            log.clear(); logged = false
                            announcement = "Four players. One phone. Pass it after every turn."
                            sure = false
                        } else sure = true
                    }.padding(vertical = 4.dp),
                    style = sans(800, 10.sp, if (sure) Orange else Paper, tracking = 0.8.sp),
                )
            }
        }
        Spacer(Modifier.weight(1f))
        // each name sits at its own corner of the board: the yards are ARYR top left, NIKK top right,
        // AYUR bottom left, ARYK bottom right
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            PlayerTag("ARYR", state, Alignment.Start)
            PlayerTag("NIKK", state, Alignment.End)
        }
        Spacer(Modifier.height(6.dp))
        LudoBoard(state, if (busy) emptySet() else legal, mover) { tokenId ->
            if (!busy) scope.launch { busy = true; play(tokenId); busy = false }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            PlayerTag("AYUR", state, Alignment.Start)
            PlayerTag("ARYK", state, Alignment.End)
        }
        Spacer(Modifier.weight(1f))
        if (state.phase == LudoPhase.COMPLETE) {
            Column(Modifier.fillMaxWidth().background(Paper).padding(14.dp)) {
                BasicText("MATCH COMPLETE", style = sans(800, 10.sp, Orange, tracking = 1.4.sp))
                Spacer(Modifier.height(5.dp))
                state.placements.forEachIndexed { i, id ->
                    val points = listOf(4, 2, 1, 0)[i]
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        BasicText("${i + 1}.", Modifier.size(28.dp), style = sans(800, 16.sp, Black))
                        BasicText(id, Modifier.weight(1f), style = sans(800, 17.sp, inkOf(id)))
                        BasicText("$points PTS", style = sans(800, 11.sp, Black, tracking = 0.8.sp))
                    }
                }
                Spacer(Modifier.height(4.dp))
                BasicText(
                    if (logged) "Added to match history." else "Played on one phone. Add it to match history?",
                    style = sans(400, 11.sp, Black.copy(alpha = 0.65f)),
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionBox(if (logged) "LOGGED" else "LOG IT", !logged && repo != null) {
                        val id = System.currentTimeMillis()
                        repo?.add(
                            LoggedMatch(
                                id = id, game = "ludo",
                                scores = ludoPointsForOrder(state.placements), order = state.placements,
                                winner = state.placements.firstOrNull() ?: "",
                                notes = "Played on one phone.",
                                events = log.toList(), source = "live", by = who ?: "",
                            ),
                        )
                        logged = true
                        haptic.performHapticFeedback(Hx.open)
                    }
                    ActionBox("NEW GAME", true) {
                        store.clear()
                        state = LudoEngine.newGame()
                        face = null
                        log.clear(); logged = false
                        announcement = "Four players. One phone. Pass it after every turn."
                    }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Die(face ?: state.die, current?.id?.let(::inkOf) ?: Orange, tumbling, spin)
                Column(Modifier.weight(1f)) {
                    BasicText(current?.id ?: "", style = sans(800, 13.sp, current?.id?.let(::inkOf) ?: Paper))
                    BasicText(
                        when (state.phase) {
                            LudoPhase.AWAIT_ROLL -> "Roll the die."
                            LudoPhase.AWAIT_MOVE -> "Tap a highlighted token."
                            LudoPhase.COMPLETE -> "Finished."
                        }, style = sans(500, 11.sp, Paper.copy(alpha = 0.7f)),
                    )
                }
                ActionBox("ROLL", state.phase == LudoPhase.AWAIT_ROLL && !busy) {
                    scope.launch {
                        busy = true
                        tumbling = true
                        repeat(10) {
                            face = Random.nextInt(1, 7)
                            spin += 80f + Random.nextInt(0, 70)
                            if (it % 2 == 0) haptic.performHapticFeedback(Hx.tick)
                            delay(70)
                        }
                        val value = Random.nextInt(1, 7)
                        face = value
                        spin = Math.ceil(spin / 360.0).toFloat() * 360f   // settle square
                        tumbling = false
                        haptic.performHapticFeedback(Hx.land)
                        delay(260)
                        val result = LudoEngine.apply(state, LudoCommand.Roll(state.currentPlayerId, value, commandId(state, "roll"), state.revision))
                        if (result is LudoTransition.Accepted) {
                            result.events.forEach(::note)
                            state = result.state
                            val rest = result.events.filter { it !is LudoEvent.DieRolled }.joinToString(" ") { eventCopy(it) }
                            announcement = "Rolled $value. $rest".trim()
                            if (result.events.any { it is LudoEvent.NoLegalMove }) haptic.performHapticFeedback(Hx.deny)
                            // one token that can move, or several on the same square: nothing to choose, so play it
                            val options = LudoEngine.legalMoves(state)
                            val squares = state.player(state.currentPlayerId)?.tokens?.filter { it.id in options }?.map { it.position }?.toSet().orEmpty()
                            if (options.isNotEmpty() && squares.size == 1) {
                                announcement = "Rolled $value. Only one move, played for you."
                                delay(450)
                                play(options.sorted().first())
                            }
                        }
                        busy = false
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        BasicText(announcement, Modifier.fillMaxWidth(), style = sans(500, 11.sp, Paper.copy(alpha = 0.72f), line = 15.sp))
        if (state.phase != LudoPhase.COMPLETE && state.placements.isNotEmpty()) {
            Spacer(Modifier.height(5.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                state.placements.forEachIndexed { i, id ->
                    BasicText("${i + 1}  $id", Modifier.weight(1f), style = sans(700, 9.sp, inkOf(id), tracking = 0.2.sp))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        BackPill(onBack, Modifier.align(Alignment.Start))
    }
}

/** A player's name at the corner of their yard; the one whose turn it is gets a solid block. */
@Composable
private fun PlayerTag(id: String, state: LudoState, side: Alignment.Horizontal) {
    val home = state.player(id)?.tokens?.count { it.position == TokenPosition.Finished } ?: 0
    val active = state.phase != LudoPhase.COMPLETE && state.currentPlayerId == id
    val ink = if (id == "NIKK") Paper else inkOf(id)
    Column(
        Modifier.background(if (active) ink else Color.Transparent).padding(horizontal = 7.dp, vertical = 3.dp),
        horizontalAlignment = side,
    ) {
        BasicText(id, style = sans(800, 14.sp, if (active) Black else ink, tracking = 0.3.sp))
        BasicText("$home/4 HOME", style = sans(700, 8.sp, if (active) Black.copy(alpha = 0.7f) else Paper.copy(alpha = 0.6f), tracking = 0.6.sp))
    }
}

@Composable
private fun ActionBox(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.background(if (enabled) Orange else Paper.copy(alpha = 0.15f))
            .press(label) { if (enabled) onClick() }
            .padding(horizontal = 15.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) { BasicText(label, style = sans(800, 11.sp, if (enabled) Black else Paper.copy(alpha = 0.35f), tracking = 1.sp)) }
}

/** A token being walked from one square to the next: where it is now, in cells, and which one it is. */
private class Mover(val tokenId: String, val x: Float, val y: Float)

/** Progress along a player's whole walk: the yard is -1, the ring 0..50, the home lane 51..55, home 56. */
private fun walkIndex(p: TokenPosition): Int = when (p) {
    TokenPosition.Yard -> -1
    is TokenPosition.Track -> p.progress
    is TokenPosition.Home -> 50 + p.progress
    TokenPosition.Finished -> 56
}

private fun positionAt(walk: Int): TokenPosition = when {
    walk < 0 -> TokenPosition.Yard
    walk <= 50 -> TokenPosition.Track(walk)
    walk <= 55 -> TokenPosition.Home(walk - 50)
    else -> TokenPosition.Finished
}

private fun cellOf(rules: LudoRules, playerId: String, position: TokenPosition, tokenIndex: Int): BoardLayout.Cell = when (position) {
    TokenPosition.Yard -> BoardLayout.yardCells(playerId, rules)[tokenIndex]
    is TokenPosition.Track -> BoardLayout.track[(rules.startIndexByPlayer.getValue(playerId) + position.progress) % rules.trackSize]
    is TokenPosition.Home -> BoardLayout.homeLane(playerId, rules)[position.progress - 1]
    TokenPosition.Finished -> BoardLayout.homeLane(playerId, rules).last()
}

/** Walks the token over every square between where it was and where it lands, one hop each. */
private suspend fun walk(moved: LudoEvent.TokenMoved, tokenId: String, onHop: () -> Unit, show: (Mover) -> Unit) {
    val rules = LudoRules.STANDARD
    val index = tokenId.substringAfterLast('-').toInt() - 1
    val from = walkIndex(moved.from)
    val to = walkIndex(moved.to)
    val start = cellOf(rules, moved.playerId, moved.from, index)
    val anim = Animatable(Offset(start.col + 0.5f, start.row + 0.5f), Offset.VectorConverter)
    show(Mover(tokenId, anim.value.x, anim.value.y))
    for (w in (from + 1)..to) {
        val c = cellOf(rules, moved.playerId, positionAt(w), index)
        val long = from < 0   // out of the yard is a longer hop
        onHop()
        anim.animateTo(Offset(c.col + 0.5f, c.row + 0.5f), tween(if (long) 320 else 150, easing = LinearOutSlowInEasing)) {
            show(Mover(tokenId, value.x, value.y))
        }
    }
}

/** The area tint of a colour. NIKK is paper, which vanishes on a paper board, so his areas are a warm grey. */
private fun tintOf(id: String): Color = if (id == "NIKK") Color(0xFF8A8A82) else inkOf(id)

@Composable
private fun Die(face: Int?, ring: Color, tumbling: Boolean, spin: Float) {
    val rotation by animateFloatAsState(spin, tween(70), label = "dieSpin")
    val grow by animateFloatAsState(if (tumbling) 1.14f else 1f, tween(120), label = "dieGrow")
    Canvas(Modifier.size(58.dp).graphicsLayer { rotationZ = rotation; scaleX = grow; scaleY = grow }) {
        val u = size.width
        drawRoundRect(Paper, Offset.Zero, size, CornerRadius(u * 0.2f))
        drawRoundRect(ring, Offset.Zero, size, CornerRadius(u * 0.2f), style = Stroke(u * 0.07f))
        val pips = when (face) {
            1 -> listOf(1 to 1)
            2 -> listOf(0 to 0, 2 to 2)
            3 -> listOf(0 to 0, 1 to 1, 2 to 2)
            4 -> listOf(0 to 0, 2 to 0, 0 to 2, 2 to 2)
            5 -> listOf(0 to 0, 2 to 0, 1 to 1, 0 to 2, 2 to 2)
            6 -> listOf(0 to 0, 2 to 0, 0 to 1, 2 to 1, 0 to 2, 2 to 2)
            else -> emptyList()
        }
        if (face == null) drawRoundRect(Black, Offset(u * 0.32f, u * 0.46f), Size(u * 0.36f, u * 0.08f), CornerRadius(u * 0.04f))
        pips.forEach { (cx, cy) -> drawCircle(Black, u * 0.085f, Offset(u * (0.25f + 0.25f * cx), u * (0.25f + 0.25f * cy))) }
    }
}

@Composable
private fun LudoBoard(state: LudoState, legalMoves: Set<String>, mover: Mover?, onMove: (String) -> Unit) {
    val rules = LudoRules.STANDARD
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        0f, 1f, infiniteRepeatable(tween(850), RepeatMode.Reverse), label = "halo",
    )
    Canvas(
        Modifier.fillMaxWidth().aspectRatio(1f).background(Paper)
            .pointerInput(state.revision, legalMoves) {
                detectTapGestures { point ->
                    val centers = tokenCenters(state, size.width.toFloat(), rules)
                    val hit = centers.filter { it.token.id in legalMoves }.minByOrNull {
                        val dx = it.x - point.x; val dy = it.y - point.y; dx * dx + dy * dy
                    }
                    if (hit != null) {
                        val dx = hit.x - point.x; val dy = hit.y - point.y
                        if (dx * dx + dy * dy <= (size.width / 22f) * (size.width / 22f)) onMove(hit.token.id)
                    }
                }
            },
    ) {
        val cell = size.width / 15f
        fun rect(c: BoardLayout.Cell) = Offset(c.col * cell, c.row * cell) to Size(cell, cell)
        val players = rules.turnOrder
        val baseColors = players.associateWith { tintOf(it) }
        drawRect(Paper)
        val bases = mapOf(
            "ARYR" to BoardLayout.Cell(0, 0), "NIKK" to BoardLayout.Cell(0, 9),
            "ARYK" to BoardLayout.Cell(9, 9), "AYUR" to BoardLayout.Cell(9, 0),
        )
        bases.forEach { (id, top) ->
            drawRect(baseColors.getValue(id).copy(alpha = 0.23f), Offset(top.col * cell, top.row * cell), Size(cell * 6, cell * 6))
            BoardLayout.yardCells(id, rules).forEach { y ->
                val cx = (y.col + 0.5f) * cell
                val cy = (y.row + 0.5f) * cell
                drawCircle(Paper, cell * 0.72f, Offset(cx, cy))
                drawCircle(baseColors.getValue(id), cell * 0.48f, Offset(cx, cy), style = Stroke(cell * 0.07f))
            }
        }
        BoardLayout.track.forEachIndexed { i, c ->
            val (top, sz) = rect(c)
            val startOwner = rules.startIndexByPlayer.entries.firstOrNull { it.value == i }?.key
            val fill = when {
                startOwner != null -> baseColors.getValue(startOwner)
                i in rules.safeTrackIndices -> Color(0xFFD9D9D2)
                else -> Paper
            }
            drawRect(fill, top, sz)
            drawRect(Black.copy(alpha = 0.25f), top, sz, style = Stroke(cell * 0.035f))
            if (i in rules.safeTrackIndices && startOwner == null) drawCircle(Orange, cell * 0.10f, Offset(top.x + cell / 2, top.y + cell / 2))
        }
        players.forEach { id ->
            BoardLayout.homeLane(id, rules).forEachIndexed { index, c ->
                val (top, sz) = rect(c)
                drawRect(baseColors.getValue(id).copy(alpha = if (index == 5) 0.52f else 0.30f), top, sz)
                drawRect(Black.copy(alpha = 0.25f), top, sz, style = Stroke(cell * 0.035f))
            }
        }
        // the centre: one triangle for each lane, in its owner's colour
        val mid = Offset(7.5f * cell, 7.5f * cell)
        fun tri(owner: String, p: Offset, q: Offset) {
            val path = Path().apply { moveTo(p.x, p.y); lineTo(q.x, q.y); lineTo(mid.x, mid.y); close() }
            drawPath(path, baseColors.getValue(owner))
            drawPath(path, Black.copy(alpha = 0.5f), style = Stroke(cell * 0.04f))
        }
        tri("ARYR", Offset(6 * cell, 9 * cell), Offset(6 * cell, 6 * cell))
        tri("NIKK", Offset(6 * cell, 6 * cell), Offset(9 * cell, 6 * cell))
        tri("ARYK", Offset(9 * cell, 6 * cell), Offset(9 * cell, 9 * cell))
        tri("AYUR", Offset(9 * cell, 9 * cell), Offset(6 * cell, 9 * cell))

        // the token being walked is drawn last, lifted, so it passes over the others
        tokenCenters(state, size.width, rules).filter { it.token.id != mover?.tokenId }.forEach { placed ->
            val owner = placed.token.id.substringBeforeLast('-')
            val index = placed.token.id.substringAfterLast('-').toInt() - 1
            drawToken(Offset(placed.x, placed.y), cell * 0.36f * placed.scale, inkOf(owner), index, cell,
                halo = if (placed.token.id in legalMoves) pulse else null, lifted = false)
        }
        if (mover != null) {
            val owner = mover.tokenId.substringBeforeLast('-')
            val index = mover.tokenId.substringAfterLast('-').toInt() - 1
            drawToken(Offset(mover.x * cell, mover.y * cell), cell * 0.40f, inkOf(owner), index, cell, halo = null, lifted = true)
        }
    }
}

/**
 * One token: a heavy black ring so every colour holds on the board (NIKK's paper included), the player's colour
 * inside, and a mark that tells a player's four tokens apart: dot, bar, triangle, diamond.
 */
private fun DrawScope.drawToken(at: Offset, r: Float, color: Color, index: Int, cell: Float, halo: Float?, lifted: Boolean) {
    if (halo != null) drawCircle(Orange, r * (1.55f + 0.12f * halo), at, alpha = 0.55f + 0.45f * halo, style = Stroke(cell * 0.11f))
    if (lifted) drawCircle(Black.copy(alpha = 0.28f), r * 1.2f, at + Offset(0f, r * 0.42f))
    drawCircle(Black, r * 1.2f, at)
    drawCircle(color, r, at)
    val dark = (color.red * 0.299f + color.green * 0.587f + color.blue * 0.114f) > 0.55f
    val mark = if (dark) Black else Paper
    val m = r * 0.5f
    when (index) {
        0 -> drawCircle(mark, m * 0.62f, at)
        1 -> drawRoundRect(mark, Offset(at.x - m, at.y - m * 0.28f), Size(m * 2f, m * 0.56f), CornerRadius(m * 0.2f))
        2 -> drawPath(Path().apply { moveTo(at.x, at.y - m); lineTo(at.x + m, at.y + m * 0.8f); lineTo(at.x - m, at.y + m * 0.8f); close() }, mark)
        else -> drawPath(Path().apply { moveTo(at.x, at.y - m); lineTo(at.x + m, at.y); lineTo(at.x, at.y + m); lineTo(at.x - m, at.y); close() }, mark)
    }
}

private data class TokenCenter(val token: LudoToken, val x: Float, val y: Float, val scale: Float)

private fun tokenCenters(state: LudoState, boardSize: Float, rules: LudoRules): List<TokenCenter> {
    val cell = boardSize / 15f
    val cells = state.players.flatMap { player -> player.tokens.mapIndexed { i, token ->
        Triple(player.id, token, cellOf(rules, player.id, token.position, i))
    } }
    // tokens sharing a square are shrunk and spread, so each can be seen and tapped
    return cells.groupBy { it.third }.values.flatMap { group ->
        val n = group.size
        val scale = when (n) { 1 -> 1f; 2 -> 0.74f; 3 -> 0.64f; else -> 0.58f }
        val spots = when (n) {
            1 -> listOf(Offset(0f, 0f))
            2 -> listOf(Offset(-0.22f, 0f), Offset(0.22f, 0f))
            3 -> listOf(Offset(0f, -0.24f), Offset(-0.24f, 0.2f), Offset(0.24f, 0.2f))
            else -> listOf(Offset(-0.23f, -0.23f), Offset(0.23f, -0.23f), Offset(-0.23f, 0.23f), Offset(0.23f, 0.23f))
        }
        group.mapIndexed { index, (_, token, c) ->
            val o = spots[index % spots.size]
            TokenCenter(token, (c.col + 0.5f + o.x) * cell, (c.row + 0.5f + o.y) * cell, scale)
        }
    }
}

private fun commandId(state: LudoState, kind: String) = "$kind-${state.revision}-${System.nanoTime()}"

private fun eventCopy(event: LudoEvent): String = when (event) {
    is LudoEvent.DieRolled -> "${event.playerId} rolled ${event.value}."
    is LudoEvent.TokenEntered -> "${event.playerId} brought a token out."
    is LudoEvent.TokenMoved -> "${event.playerId} moved a token."
    is LudoEvent.TokenCaptured -> "${event.byPlayerId} sent ${event.ownerId}'s token home."
    is LudoEvent.TokenFinished -> "${event.playerId} brought a token home."
    is LudoEvent.PlayerPlaced -> "${event.playerId} finished in place ${event.place}."
    is LudoEvent.TurnPassed -> "${event.toPlayerId}'s turn."
    is LudoEvent.NoLegalMove -> "${event.playerId} has no legal move."
    is LudoEvent.SixesForfeit -> "Three sixes. Turn forfeited."
    is LudoEvent.GameCompleted -> "All four players are home."
}
