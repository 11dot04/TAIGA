package app.taiga

import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.random.Random
import kotlinx.coroutines.delay

@Composable
fun LudoPlayScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember(ctx) { LudoSaveStore(ctx) }
    var state by remember(store) { mutableStateOf(store.load() ?: LudoEngine.newGame()) }
    var announcement by remember(store) {
        mutableStateOf(
            if (state.revision > 0) "Picked up where the last game stopped. NEW GAME starts over."
            else "Four players. One phone. Pass it after every turn.",
        )
    }
    // starting over mid-game asks twice, so a stray tap does not throw the game away
    var sure by remember { mutableStateOf(false) }
    LaunchedEffect(sure) { if (sure) { delay(3000); sure = false } }
    BackHandler(onBack = onBack)
    LaunchedEffect(state) { store.save(state) }

    val current = state.player(state.currentPlayerId)
    val legal = remember(state) { LudoEngine.legalMoves(state) }
    Column(
        Modifier.fillMaxSize().background(Black).statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BasicText("TAIGA · LUDO", style = sans(800, 10.sp, Orange, tracking = 1.5.sp))
                BasicText(if (state.phase == LudoPhase.COMPLETE) "The order" else "${state.currentPlayerId}'s turn", style = sans(800, 25.sp, Paper, tracking = (-0.8).sp))
            }
            if (state.phase != LudoPhase.COMPLETE) {
                Column(horizontalAlignment = Alignment.End) {
                    BasicText("${state.placements.size}/4 HOME", style = sans(800, 10.sp, Paper.copy(alpha = 0.65f), tracking = 0.8.sp))
                    Spacer(Modifier.height(8.dp))
                    BasicText(
                        if (sure) "SURE? TAP AGAIN" else "NEW GAME",
                        Modifier.press(sure) {
                            if (sure) {
                                store.clear()
                                state = LudoEngine.newGame()
                                announcement = "Four players. One phone. Pass it after every turn."
                                sure = false
                            } else sure = true
                        }.padding(vertical = 4.dp),
                        style = sans(800, 10.sp, if (sure) Orange else Paper, tracking = 0.8.sp),
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            LudoRules.STANDARD.turnOrder.forEach { id ->
                val player = state.player(id)
                val finished = player?.tokens?.count { it.position == TokenPosition.Finished } ?: 0
                BasicText("● $id  $finished/4", style = sans(700, 9.sp, inkOf(id), tracking = 0.2.sp))
            }
        }
        Spacer(Modifier.height(8.dp))
        LudoBoard(state, legal) { tokenId ->
            val result = LudoEngine.apply(state, LudoCommand.MoveToken(state.currentPlayerId, tokenId, commandId(state, "move"), state.revision))
            if (result is LudoTransition.Accepted) {
                state = result.state
                announcement = result.events.lastOrNull()?.let(::eventCopy) ?: "Move complete."
            }
        }
        Spacer(Modifier.height(8.dp))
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
                BasicText("This result has not been added to match history.", style = sans(400, 11.sp, Black.copy(alpha = 0.65f)))
                Spacer(Modifier.height(10.dp))
                ActionBox("NEW GAME", true) {
                    store.clear()
                    state = LudoEngine.newGame()
                    announcement = "Four players. One phone. Pass it after every turn."
                }
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier.size(56.dp).background(Paper, CircleShape).border(2.dp, current?.id?.let(::inkOf) ?: Orange, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { BasicText(state.die?.toString() ?: "—", style = sans(900, 29.sp, Black, tracking = (-1).sp)) }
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
                ActionBox("ROLL", state.phase == LudoPhase.AWAIT_ROLL) {
                    val value = Random.nextInt(1, 7)
                    val result = LudoEngine.apply(state, LudoCommand.Roll(state.currentPlayerId, value, commandId(state, "roll"), state.revision))
                    if (result is LudoTransition.Accepted) {
                        state = result.state
                        announcement = result.events.lastOrNull()?.let(::eventCopy) ?: "Rolled $value."
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        BasicText(announcement, Modifier.fillMaxWidth(), style = sans(500, 11.sp, Paper.copy(alpha = 0.72f), line = 15.sp))
        if (state.phase != LudoPhase.COMPLETE) {
            Spacer(Modifier.height(5.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                state.placements.forEachIndexed { i, id ->
                    BasicText("${i + 1}  $id", Modifier.weight(1f), style = sans(700, 9.sp, inkOf(id), tracking = 0.2.sp))
                }
            }
        }
        Spacer(Modifier.weight(1f))
        BackPill(onBack, Modifier.align(Alignment.Start))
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

@Composable
private fun LudoBoard(state: LudoState, legalMoves: Set<String>, onMove: (String) -> Unit) {
    val rules = LudoRules.STANDARD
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
                        if (dx * dx + dy * dy <= (size.width / 30f) * (size.width / 30f)) onMove(hit.token.id)
                    }
                }
            },
    ) {
        val cell = size.width / 15f
        fun rect(c: BoardLayout.Cell) = Offset(c.col * cell, c.row * cell) to Size(cell, cell)
        val players = rules.turnOrder
        val baseColors = players.associateWith { inkOf(it) }
        drawRect(Paper)
        val bases = mapOf(
            "ARYR" to BoardLayout.Cell(0, 0), "NIKK" to BoardLayout.Cell(0, 9),
            "ARYK" to BoardLayout.Cell(9, 9), "AYUR" to BoardLayout.Cell(9, 0),
        )
        bases.forEach { (id, top) ->
            drawRect(baseColors.getValue(id).copy(alpha = 0.23f), Offset(top.col * cell, top.row * cell), Size(cell * 6, cell * 6))
            for (r in 0..1) for (c in 0..1) {
                val cx = (top.col + 1.5f + c * 2.5f) * cell
                val cy = (top.row + 1.5f + r * 2.5f) * cell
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
        val center = Path().apply {
            moveTo(6 * cell, 6 * cell); lineTo(9 * cell, 6 * cell); lineTo(7.5f * cell, 7.5f * cell); close()
            moveTo(9 * cell, 6 * cell); lineTo(9 * cell, 9 * cell); lineTo(7.5f * cell, 7.5f * cell); close()
            moveTo(9 * cell, 9 * cell); lineTo(6 * cell, 9 * cell); lineTo(7.5f * cell, 7.5f * cell); close()
            moveTo(6 * cell, 9 * cell); lineTo(6 * cell, 6 * cell); lineTo(7.5f * cell, 7.5f * cell); close()
        }
        drawPath(center, Color(0xFFD9D9D2))
        drawPath(center, Black.copy(alpha = 0.35f), style = Stroke(cell * 0.04f))

        val centers = tokenCenters(state, size.width, rules)
        centers.forEach { placed ->
            val token = placed.token
            val color = baseColors[token.id.substringBeforeLast('-')] ?: Orange
            val radius = cell * if (token.position is TokenPosition.Yard) 0.30f else 0.34f
            if (token.id in legalMoves) drawCircle(Orange, radius * 1.45f, Offset(placed.x, placed.y), style = Stroke(cell * 0.11f))
            drawCircle(Black.copy(alpha = 0.8f), radius * 1.15f, Offset(placed.x, placed.y))
            drawCircle(color, radius, Offset(placed.x, placed.y))
            drawCircle(Paper, radius * 0.28f, Offset(placed.x, placed.y))
        }
    }
}

private data class TokenCenter(val token: LudoToken, val x: Float, val y: Float)

private fun tokenCenters(state: LudoState, boardSize: Float, rules: LudoRules): List<TokenCenter> {
    val cell = boardSize / 15f
    val cells = state.players.flatMap { player -> player.tokens.mapIndexed { i, token ->
        val position = token.position
        val c = when (position) {
            TokenPosition.Yard -> BoardLayout.yardCells(player.id, rules)[i]
            is TokenPosition.Track -> BoardLayout.track[(rules.startIndexByPlayer.getValue(player.id) + position.progress) % rules.trackSize]
            is TokenPosition.Home -> BoardLayout.homeLane(player.id, rules)[position.progress - 1]
            TokenPosition.Finished -> BoardLayout.homeLane(player.id, rules).last()
        }
        Triple(player.id, token, c)
    } }
    return cells.groupBy { it.third }.values.flatMap { group ->
        group.mapIndexed { index, (_, token, c) ->
            val offsets = listOf(Offset(-0.18f, -0.18f), Offset(0.18f, -0.18f), Offset(-0.18f, 0.18f), Offset(0.18f, 0.18f))
            val offset = if (group.size == 1) Offset.Zero else offsets[index % offsets.size]
            TokenCenter(token, (c.col + 0.5f + offset.x) * cell, (c.row + 0.5f + offset.y) * cell)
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
