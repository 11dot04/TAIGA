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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

private const val DB_BOXES = 4 // 4x4 boxes = 5x5 dots
private const val DB_H_COUNT = (DB_BOXES + 1) * DB_BOXES // 20 horizontal edges
private const val DB_V_COUNT = DB_BOXES * (DB_BOXES + 1) // 20 vertical edges
private const val DB_B_COUNT = DB_BOXES * DB_BOXES       // 16 boxes

/** State of one async Dots & Boxes match stored under dotsboxes/{id}. */
data class DbGame(
    val id: String,
    val players: List<String>,
    val turn: Int,
    val h: List<String>,     // owner handle or ""
    val v: List<String>,     // owner handle or ""
    val boxes: List<String>, // owner handle or ""
    val status: String,      // "active" or "done"
    val updatedAt: Long,
) {
    fun currentPlayer(): String = players.getOrElse(turn % players.size.coerceAtLeast(1)) { players.firstOrNull() ?: "" }
    fun scores(): Map<String, Int> = players.associateWith { p -> boxes.count { it == p } }
    fun winners(): List<String> {
        val sc = scores()
        val best = sc.values.maxOrNull() ?: 0
        return if (best <= 0) emptyList() else players.filter { sc[it] == best }
    }
}

fun dbGameFrom(id: String, d: Map<String, Any?>): DbGame? {
    val players = (d["players"] as? List<*>)?.map { it.toString() }?.filter { it in ORDER }.orEmpty()
    if (players.size < 2) return null
    val h = (d["h"] as? List<*>)?.map { it.toString() }?.take(DB_H_COUNT).orEmpty().let { it + List((DB_H_COUNT - it.size).coerceAtLeast(0)) { "" } }
    val v = (d["v"] as? List<*>)?.map { it.toString() }?.take(DB_V_COUNT).orEmpty().let { it + List((DB_V_COUNT - it.size).coerceAtLeast(0)) { "" } }
    val boxes = (d["boxes"] as? List<*>)?.map { it.toString() }?.take(DB_B_COUNT).orEmpty().let { it + List((DB_B_COUNT - it.size).coerceAtLeast(0)) { "" } }
    return DbGame(
        id = id,
        players = players,
        turn = (d["turn"] as? Number)?.toInt() ?: 0,
        h = h,
        v = v,
        boxes = boxes,
        status = d["status"]?.toString() ?: "active",
        updatedAt = (d["updatedAt"] as? Number)?.toLong() ?: 0L,
    )
}

fun dbGameToMap(g: DbGame): Map<String, Any> = mapOf(
    "players" to g.players,
    "turn" to g.turn,
    "h" to g.h,
    "v" to g.v,
    "boxes" to g.boxes,
    "status" to g.status,
    "updatedAt" to g.updatedAt,
)

private fun applyMove(g: DbGame, isHoriz: Boolean, idx: Int, by: String): DbGame {
    val h = g.h.toMutableList()
    val v = g.v.toMutableList()
    val boxes = g.boxes.toMutableList()
    if (isHoriz) {
        if (idx !in h.indices || h[idx].isNotEmpty()) return g
        h[idx] = by
    } else {
        if (idx !in v.indices || v[idx].isNotEmpty()) return g
        v[idx] = by
    }
    var gained = 0
    for (r in 0 until DB_BOXES) for (c in 0 until DB_BOXES) {
        val bi = r * DB_BOXES + c
        if (boxes[bi].isNotEmpty()) continue
        val top = h[r * DB_BOXES + c].isNotEmpty()
        val bot = h[(r + 1) * DB_BOXES + c].isNotEmpty()
        val left = v[r * (DB_BOXES + 1) + c].isNotEmpty()
        val right = v[r * (DB_BOXES + 1) + c + 1].isNotEmpty()
        if (top && bot && left && right) {
            boxes[bi] = by
            gained++
        }
    }
    val done = boxes.all { it.isNotEmpty() }
    val nextTurn = if (gained > 0 || done) g.turn else (g.turn + 1) % g.players.size
    return g.copy(h = h, v = v, boxes = boxes, turn = nextTurn, status = if (done) "done" else "active", updatedAt = System.currentTimeMillis())
}

/**
 * Async Dots & Boxes (4x4 boxes, 5x5 dots) for 2 to 4 friends playing over hours or days.
 */
@Composable
fun DotsBoxesScreen(who: String?, verified: Boolean, onBack: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    var games by remember { mutableStateOf<List<DbGame>>(emptyList()) }
    var activeId by remember { mutableStateOf<String?>(null) }
    var pickedOpps by remember { mutableStateOf<Set<String>>(emptySet()) }

    DisposableEffect(verified) {
        val stop = if (verified) Cloud.listenDotsBoxes { games = it } else null
        onDispose { stop?.invoke() }
    }

    val open = games.firstOrNull { it.id == activeId }
    BackHandler { if (open != null) activeId = null else onBack() }

    val bg = SheetBg
    val fg = SheetInk
    val hair = fg.copy(alpha = 0.22f)

    Box(Modifier.fillMaxSize().background(bg).pointerInput(Unit) { detectTapGestures { } }) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 22.dp).padding(bottom = 110.dp),
        ) {
            BasicText("ASYNC / DAILY", style = geo(700, 10.sp, Orange, tracking = 1.4.sp))
            Spacer(Modifier.height(6.dp))
            BasicText("DOTS & BOXES", style = sans(900, 40.sp, fg, tracking = (-1.8).sp, line = 38.sp))
            Spacer(Modifier.height(8.dp))

            if (!verified || who == null) {
                BasicText("Claim your name first to play async matches with the others.", style = sans(400, 14.sp, fg.copy(alpha = 0.72f)))
            } else if (open != null) {
                val cur = open.currentPlayer()
                val myTurn = open.status == "active" && cur == who
                val sc = open.scores()
                val statusText = when {
                    open.status == "done" -> {
                        val w = open.winners()
                        if (w.size == 1) "${w.first()} WON" else "TIED · ${w.joinToString(" × ")}"
                    }
                    myTurn -> "YOUR TURN"
                    else -> "WAITING ON $cur"
                }
                BasicText(statusText, style = geo(700, 10.sp, if (myTurn || open.status == "done") Orange else fg.copy(alpha = 0.6f), tracking = 1.2.sp))
                Spacer(Modifier.height(14.dp))

                // Score row
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    open.players.forEach { p ->
                        val active = open.status == "active" && cur == p
                        Column(
                            Modifier.weight(1f)
                                .border(if (active) 2.dp else 1.dp, if (active) Orange else hair)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            BasicText(p, style = geo(700, 9.sp, inkOf(p).let { if (bg == BrandPaper && p == "NIKK") BrandBlack else it }, tracking = 0.8.sp))
                            BasicText("${sc[p] ?: 0}", style = sansNum(900, 26.sp, fg, tracking = (-1).sp))
                        }
                    }
                }
                Spacer(Modifier.height(22.dp))

                // Interactive 5x5 dot grid
                Canvas(
                    Modifier.fillMaxWidth().aspectRatio(1f)
                        .background(BrandBlack)
                        .border(1.dp, hair)
                        .pointerInput(open, myTurn) {
                            if (!myTurn) return@pointerInput
                            detectTapGestures { pos ->
                                val pad = size.width * 0.10f
                                val cell = (size.width - pad * 2f) / DB_BOXES
                                var bestDist = cell * 0.42f
                                var bestH = true
                                var bestIdx = -1
                                // Horizontal edges
                                for (r in 0..DB_BOXES) for (c in 0 until DB_BOXES) {
                                    val idx = r * DB_BOXES + c
                                    if (open.h[idx].isNotEmpty()) continue
                                    val mx = pad + (c + 0.5f) * cell
                                    val my = pad + r * cell
                                    val d = kotlin.math.hypot(pos.x - mx, pos.y - my)
                                    if (d < bestDist && abs(pos.y - my) < cell * 0.34f) {
                                        bestDist = d; bestH = true; bestIdx = idx
                                    }
                                }
                                // Vertical edges
                                for (r in 0 until DB_BOXES) for (c in 0..DB_BOXES) {
                                    val idx = r * (DB_BOXES + 1) + c
                                    if (open.v[idx].isNotEmpty()) continue
                                    val mx = pad + c * cell
                                    val my = pad + (r + 0.5f) * cell
                                    val d = kotlin.math.hypot(pos.x - mx, pos.y - my)
                                    if (d < bestDist && abs(pos.x - mx) < cell * 0.34f) {
                                        bestDist = d; bestH = false; bestIdx = idx
                                    }
                                }
                                if (bestIdx >= 0) {
                                    haptic.performHapticFeedback(Hx.tick)
                                    Cloud.saveDotsBoxes(applyMove(open, bestH, bestIdx, who))
                                }
                            }
                        },
                ) {
                    val pad = size.width * 0.10f
                    val cell = (size.width - pad * 2f) / DB_BOXES
                    val txtPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        textAlign = android.graphics.Paint.Align.CENTER
                        textSize = cell * 0.24f
                        typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
                    }
                    // Claimed boxes
                    for (r in 0 until DB_BOXES) for (c in 0 until DB_BOXES) {
                        val owner = open.boxes[r * DB_BOXES + c]
                        if (owner.isNotEmpty()) {
                            val col = inkOf(owner)
                            val x0 = pad + c * cell + 3.dp.toPx()
                            val y0 = pad + r * cell + 3.dp.toPx()
                            drawRect(col.copy(alpha = 0.26f), Offset(x0, y0), Size(cell - 6.dp.toPx(), cell - 6.dp.toPx()))
                            txtPaint.color = col.toArgb()
                            drawContext.canvas.nativeCanvas.drawText(owner, pad + (c + 0.5f) * cell, pad + (r + 0.58f) * cell, txtPaint)
                        }
                    }
                    // Unclaimed faint guide lines + claimed edges
                    for (r in 0..DB_BOXES) for (c in 0 until DB_BOXES) {
                        val owner = open.h[r * DB_BOXES + c]
                        val a = Offset(pad + c * cell, pad + r * cell)
                        val b = Offset(pad + (c + 1) * cell, pad + r * cell)
                        if (owner.isEmpty()) drawLine(BrandPaper.copy(alpha = 0.12f), a, b, 1.5.dp.toPx(), StrokeCap.Round)
                        else drawLine(inkOf(owner), a, b, 4.5.dp.toPx(), StrokeCap.Round)
                    }
                    for (r in 0 until DB_BOXES) for (c in 0..DB_BOXES) {
                        val owner = open.v[r * (DB_BOXES + 1) + c]
                        val a = Offset(pad + c * cell, pad + r * cell)
                        val b = Offset(pad + c * cell, pad + (r + 1) * cell)
                        if (owner.isEmpty()) drawLine(BrandPaper.copy(alpha = 0.12f), a, b, 1.5.dp.toPx(), StrokeCap.Round)
                        else drawLine(inkOf(owner), a, b, 4.5.dp.toPx(), StrokeCap.Round)
                    }
                    // Dots
                    for (r in 0..DB_BOXES) for (c in 0..DB_BOXES) {
                        drawCircle(BrandPaper, 4.5.dp.toPx(), Offset(pad + c * cell, pad + r * cell))
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    BasicText(
                        "ALL MATCHES",
                        Modifier.pointerInput(Unit) { detectTapGestures { activeId = null } }.padding(vertical = 8.dp),
                        style = geo(700, 10.sp, fg.copy(alpha = 0.7f), tracking = 1.sp),
                    )
                    BasicText(
                        "DELETE",
                        Modifier.pointerInput(open.id) {
                            detectTapGestures {
                                Cloud.deleteDotsBoxes(open.id)
                                activeId = null
                            }
                        }.padding(vertical = 8.dp),
                        style = geo(700, 10.sp, Orange, tracking = 1.sp),
                    )
                }
            } else {
                // Lobby: start new match + browse active/completed matches
                BasicText("Close boxes in your ink. Completing a box grants another turn.", style = sans(400, 13.5.sp, fg.copy(alpha = 0.72f), line = 19.sp))
                Spacer(Modifier.height(20.dp))
                BasicText("NEW MATCH", style = geo(700, 9.sp, Orange, tracking = 1.2.sp))
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ORDER.filter { it != who }.forEach { opp ->
                        val on = opp in pickedOpps
                        Box(
                            Modifier.weight(1f).height(42.dp)
                                .background(if (on) fg else bg)
                                .border(1.dp, if (on) fg else hair)
                                .pointerInput(opp) {
                                    detectTapGestures {
                                        haptic.performHapticFeedback(Hx.tick)
                                        pickedOpps = if (on) pickedOpps - opp else pickedOpps + opp
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(opp, style = geo(700, 10.sp, if (on) bg else fg, tracking = 0.8.sp))
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier.fillMaxWidth().height(46.dp)
                        .background(if (pickedOpps.isNotEmpty()) Orange else fg.copy(alpha = 0.12f))
                        .pointerInput(pickedOpps, who) {
                            if (pickedOpps.isEmpty()) return@pointerInput
                            detectTapGestures {
                                val players = listOf(who) + ORDER.filter { it in pickedOpps }
                                val id = "db_${System.currentTimeMillis()}"
                                val g = DbGame(
                                    id = id,
                                    players = players,
                                    turn = 0,
                                    h = List(DB_H_COUNT) { "" },
                                    v = List(DB_V_COUNT) { "" },
                                    boxes = List(DB_B_COUNT) { "" },
                                    status = "active",
                                    updatedAt = System.currentTimeMillis(),
                                )
                                Cloud.saveDotsBoxes(g)
                                pickedOpps = emptySet()
                                activeId = id
                                haptic.performHapticFeedback(Hx.open)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        if (pickedOpps.isEmpty()) "PICK OPPONENTS ABOVE" else "START · ${who} × ${ORDER.filter { it in pickedOpps }.joinToString(" × ")}",
                        style = geo(700, 10.sp, if (pickedOpps.isNotEmpty()) OnAccent else fg.copy(alpha = 0.45f), tracking = 1.sp),
                    )
                }

                if (games.isNotEmpty()) {
                    Spacer(Modifier.height(26.dp))
                    BasicText("MATCHES", style = geo(700, 9.sp, fg.copy(alpha = 0.55f), tracking = 1.2.sp))
                    Spacer(Modifier.height(6.dp))
                    games.forEach { g ->
                        val cur = g.currentPlayer()
                        val myTurn = g.status == "active" && cur == who
                        val sc = g.scores()
                        Spacer(Modifier.fillMaxWidth().height(1.dp).background(hair))
                        Row(
                            Modifier.fillMaxWidth()
                                .pointerInput(g.id) { detectTapGestures { activeId = g.id } }
                                .padding(vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                BasicText(
                                    g.players.joinToString(" × "),
                                    style = sans(800, 16.sp, fg, tracking = (-0.3).sp),
                                )
                                BasicText(
                                    g.players.joinToString(" · ") { "$it ${sc[it] ?: 0}" },
                                    style = sansNum(500, 12.sp, fg.copy(alpha = 0.62f)),
                                )
                            }
                            BasicText(
                                when {
                                    g.status == "done" -> "DONE"
                                    myTurn -> "YOUR TURN"
                                    else -> cur
                                },
                                style = geo(700, 9.sp, if (myTurn) Orange else fg.copy(alpha = 0.55f), tracking = 0.9.sp),
                            )
                        }
                    }
                    Spacer(Modifier.fillMaxWidth().height(1.dp).background(hair))
                }
            }
        }
        BackPill({ if (open != null) activeId = null else onBack() }, Modifier.align(Alignment.BottomStart))
    }
}
