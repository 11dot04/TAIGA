package app.taiga

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.random.Random

/** Whether the live hand cricket screen is open. */
object HandLive {
    var open by mutableStateOf(false)

    /** A room to open straight away (from the invite strip), instead of the first screen. */
    var target: String? = null
}

private enum class Phase { PLAY, REVEAL, BREAK, RESULT }

internal class HandBall(val inn: Int, val no: Int, val batter: String, val bowler: String, val bat: Int, val bowl: Int)

internal class Innings(val team: Int, val runs: Int, val wkts: Int, val balls: Int)

/** One match, played face to face: the batter's half of the phone at the bottom, the bowler's upside down at the top. */
private class Game(val teams: List<List<String>>, val limit: Int, val firstBat: Int) {
    var phase by mutableStateOf(Phase.PLAY)
    var inn by mutableIntStateOf(1)
    var batTeam by mutableIntStateOf(firstBat)
    var runs by mutableIntStateOf(0)
    var wkts by mutableIntStateOf(0)
    var balls by mutableIntStateOf(0)
    var batPick by mutableStateOf<Int?>(null)
    var bowlPick by mutableStateOf<Int?>(null)
    var batGlyph by mutableStateOf("")
    var bowlGlyph by mutableStateOf("")
    var lastOut by mutableStateOf(false)
    var first: Innings? = null
    var second: Innings? = null
    val log = ArrayList<HandBall>()

    val bowlTeam get() = 1 - batTeam
    val batter get() = teams[batTeam][minOf(wkts, teams[batTeam].size - 1)]
    val bowler get() = teams[bowlTeam][balls % teams[bowlTeam].size]
    val target get() = (first?.runs ?: 0) + 1
    fun label(t: Int) = teams[t].joinToString(" + ")

    private fun over() = wkts >= teams[batTeam].size || (limit > 0 && balls >= limit) || (inn == 2 && runs >= target)

    fun throwBat(n: Int) { if (phase == Phase.PLAY && batPick == null) { batPick = n; maybeReveal() } }
    fun throwBowl(n: Int) { if (phase == Phase.PLAY && bowlPick == null) { bowlPick = n; maybeReveal() } }

    private fun maybeReveal() {
        val a = batPick ?: return
        val b = bowlPick ?: return
        lastOut = a == b
        batGlyph = Hands.BY_NUMBER.getValue(a).random()
        bowlGlyph = Hands.BY_NUMBER.getValue(b).random()
        log.add(HandBall(inn, balls + 1, batter, bowler, a, b))
        if (lastOut) wkts++ else runs += a
        balls++
        phase = Phase.REVEAL
    }

    /** After the reveal: the next ball, the innings break, or the result. */
    fun next() {
        batPick = null; bowlPick = null
        if (!over()) { phase = Phase.PLAY; return }
        if (inn == 1) { first = Innings(batTeam, runs, wkts, balls); phase = Phase.BREAK }
        else { second = Innings(batTeam, runs, wkts, balls); phase = Phase.RESULT }
    }

    fun startChase() {
        inn = 2; batTeam = 1 - batTeam; runs = 0; wkts = 0; balls = 0; phase = Phase.PLAY
    }

    /** The winning team, or null for a tie. */
    fun winner(): Int? {
        val a = first ?: return null
        val b = second ?: return null
        return when { b.runs > a.runs -> b.team; b.runs < a.runs -> a.team; else -> null }
    }

    fun margin(): String {
        val a = first ?: return ""
        val b = second ?: return ""
        return when {
            b.runs > a.runs -> (teams[b.team].size - b.wkts).let { w -> "by $w wicket" + if (w == 1) "" else "s" }
            b.runs < a.runs -> (a.runs - b.runs).let { r -> "by $r run" + if (r == 1) "" else "s" }
            else -> "Tie"
        }
    }

    fun summary(i: Innings?) = if (i == null) "" else "${label(i.team)} ${i.runs}/${i.wkts} (${i.balls} balls)"

    fun asMatch(by: String): LoggedMatch = makeMatch(System.currentTimeMillis(), teams, log, first!!, second!!, by)
}

private fun winnerOf(a: Innings, b: Innings): Int? =
    when { b.runs > a.runs -> b.team; b.runs < a.runs -> a.team; else -> null }

private fun marginOf(teams: List<List<String>>, a: Innings, b: Innings): String = when {
    b.runs > a.runs -> (teams[b.team].size - b.wkts).let { w -> "by $w wicket" + if (w == 1) "" else "s" }
    b.runs < a.runs -> (a.runs - b.runs).let { r -> "by $r run" + if (r == 1) "" else "s" }
    else -> "Tie"
}

private fun label(teams: List<List<String>>, t: Int) = teams[t].joinToString(" + ")

private fun inningsLine(teams: List<List<String>>, i: Innings) = "${label(teams, i.team)} ${i.runs}/${i.wkts} (${i.balls} balls)"

/** One finished match as it is logged, whether it was played on one phone or on four. */
private fun makeMatch(id: Long, teams: List<List<String>>, log: List<HandBall>, a: Innings, b: Innings, by: String): LoggedMatch {
    val perRuns = teams.flatten().associateWith { n -> log.filter { it.batter == n && it.bat != it.bowl }.sumOf { it.bat } }
    val w = winnerOf(a, b)
    return LoggedMatch(
        id = id,
        game = "handc",
        title = if (teams[0].size == 1) "Hand cricket, ${teams[0][0]} v ${teams[1][0]}" else "Hand cricket, 2 v 2",
        scores = perRuns,
        winner = w?.let { teams[it].joinToString(" & ") } ?: "",
        margin = marginOf(teams, a, b),
        notes = "${inningsLine(teams, a)} v ${inningsLine(teams, b)}",
        events = log.map { x ->
            MatchEvent("${id}_${x.inn}_${x.no}", "ball", x.batter, x.bowler, "${x.bat},${x.bowl}", id + x.no, x.inn * 100 + x.no)
        },
        source = "live",
        by = by,
    )
}

@Composable
private fun LocalLive(who: String?, repo: MatchRepo?, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val haptic = LocalHapticFeedback.current
    var game by remember { mutableStateOf<Game?>(null) }
    var teams by remember { mutableStateOf<List<List<String>>>(emptyList()) }
    var limit by remember { mutableIntStateOf(6) }
    var logged by remember { mutableStateOf(false) }
    val g = game

    Box(Modifier.fillMaxSize().background(Black).pointerInput(Unit) { detectTapGestures { } }) {
        if (g == null) {
            Setup(who, limit, { limit = it }, onStart = { t, first ->
                teams = t; logged = false
                game = Game(t, limit, first)
                haptic.performHapticFeedback(Hx.open)
            }, onBack)
        } else {
            LaunchedEffect(g.phase, g.balls, g.inn) {
                if (g.phase == Phase.REVEAL) {
                    haptic.performHapticFeedback(if (g.lastOut) Hx.land else Hx.tick)
                    delay(1700)
                    g.next()
                }
            }
            when (g.phase) {
                Phase.PLAY, Phase.REVEAL -> Column(Modifier.fillMaxSize()) {
                    Pad(g, batting = false, Modifier.weight(1f).rotate(180f))
                    Spacer(Modifier.fillMaxWidth().height(3.dp).background(Paper))
                    Pad(g, batting = true, Modifier.weight(1f))
                }
                Phase.BREAK -> Panel(
                    "INNINGS BREAK", g.summary(g.first), "Target ${g.target}",
                    if (g.limit > 0) "${g.label(1 - g.firstBat)} chase it in ${g.limit} balls." else "${g.label(1 - g.firstBat)} chase it.",
                    listOf("START THE CHASE" to { g.startChase() }),
                )
                Phase.RESULT -> {
                    val w = g.winner()
                    Panel(
                        g.margin().uppercase().let { if (w == null) "NOBODY WON" else it },
                        if (w == null) "Tie." else g.label(w) + ".",
                        "${g.first?.runs} to ${g.second?.runs}",
                        g.summary(g.first) + "\n" + g.summary(g.second),
                        listOf(
                            (if (logged) "LOGGED" else "LOG IT") to {
                                if (!logged) { repo?.add(g.asMatch(who ?: "")); logged = true; haptic.performHapticFeedback(Hx.open) }
                            },
                            "REMATCH" to { game = Game(teams, limit, 1 - g.firstBat); logged = false },
                            "BACK" to onBack,
                        ),
                    )
                }
            }
        }
        if (g == null || g.phase == Phase.BREAK || g.phase == Phase.RESULT) BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}

@Composable
private fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.press(label) { onClick() }.then(if (on) Modifier.background(Orange) else Modifier.border(1.5.dp, Paper.copy(alpha = 0.5f)))
            .padding(horizontal = 16.dp, vertical = 11.dp),
    ) { BasicText(label, style = sans(800, 12.sp, if (on) Black else Paper, tracking = 1.sp), maxLines = 1, softWrap = false) }
}

@Composable
private fun Setup(who: String?, limit: Int, onLimit: (Int) -> Unit, onStart: (List<List<String>>, Int) -> Unit, onBack: () -> Unit) {
    var doubles by remember { mutableStateOf(false) }
    val picks = remember { mutableStateListOf<String>().also { l -> who?.let { if (it in ORDER) l.add(it) } } }
    var pairing by remember { mutableIntStateOf(0) }
    val pairs = remember {
        listOf(
            listOf(listOf(ORDER[0], ORDER[1]), listOf(ORDER[2], ORDER[3])),
            listOf(listOf(ORDER[0], ORDER[2]), listOf(ORDER[1], ORDER[3])),
            listOf(listOf(ORDER[0], ORDER[3]), listOf(ORDER[1], ORDER[2])),
        )
    }
    val ready = doubles || picks.size == 2
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(top = 28.dp, bottom = 140.dp)) {
        Column(Modifier.padding(horizontal = 18.dp)) {
            BasicText("HAND CRICKET", style = sans(800, 11.sp, Orange, tracking = 1.4.sp))
            BasicText("Play live", style = sans(800, 54.sp, Paper, tracking = (-2.4).sp, line = 54.sp))
            Spacer(Modifier.height(10.dp))
            BasicText(
                "One phone between two. The bowler sits at the top and plays upside down, the batter at the bottom. Throw on your own half; nothing shows until both have thrown.",
                style = sans(400, 14.sp, Paper.copy(alpha = 0.75f), line = 20.sp),
            )
            Spacer(Modifier.height(26.dp))
            BasicText("FORMAT", style = sans(800, 10.sp, Paper.copy(alpha = 0.55f), tracking = 1.4.sp))
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("1 v 1", !doubles) { doubles = false }
                Chip("2 v 2", doubles) { doubles = true }
            }
            Spacer(Modifier.height(22.dp))
            if (!doubles) {
                BasicText("WHO PLAYS (PICK TWO)", style = sans(800, 10.sp, Paper.copy(alpha = 0.55f), tracking = 1.4.sp))
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ORDER.forEach { n ->
                        Chip(n, n in picks) { if (n in picks) picks.remove(n) else if (picks.size < 2) picks.add(n) }
                    }
                }
            } else {
                BasicText("TEAMS", style = sans(800, 10.sp, Paper.copy(alpha = 0.55f), tracking = 1.4.sp))
                Spacer(Modifier.height(8.dp))
                pairs.forEachIndexed { i, p ->
                    Box(Modifier.padding(bottom = 8.dp)) {
                        Chip("${p[0].joinToString(" + ")}   v   ${p[1].joinToString(" + ")}", pairing == i) { pairing = i }
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
            BasicText("BALLS EACH", style = sans(800, 10.sp, Paper.copy(alpha = 0.55f), tracking = 1.4.sp))
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("6", limit == 6) { onLimit(6) }
                Chip("12", limit == 12) { onLimit(12) }
                Chip("UNTIL OUT", limit == 0) { onLimit(0) }
            }
            Spacer(Modifier.height(10.dp))
            BasicText(
                if (doubles) "Each side has two batters. The innings ends when both are out or the balls run out."
                else "One wicket: the innings ends when the batter is out or the balls run out.",
                style = sans(400, 12.sp, Paper.copy(alpha = 0.55f), line = 17.sp),
            )
            Spacer(Modifier.height(30.dp))
            Box(
                Modifier.background(if (ready) Orange else Paper.copy(alpha = 0.15f))
                    .pointerInput(ready, doubles, pairing, picks.size) {
                        detectTapGestures {
                            if (!ready) return@detectTapGestures
                            val t = if (doubles) pairs[pairing] else listOf(listOf(picks[0]), listOf(picks[1]))
                            onStart(t, Random.nextInt(2))
                        }
                    }
                    .padding(horizontal = 22.dp, vertical = 15.dp),
            ) { BasicText("TOSS AND START", style = sans(800, 13.sp, if (ready) Black else Paper.copy(alpha = 0.4f), tracking = 1.2.sp)) }
        }
    }
}

/** A full-screen card between phases: a small label, a headline, a big figure and a line, with its buttons. */
@Composable
private fun Panel(label: String, head: String, big: String, line: String, buttons: List<Pair<String, () -> Unit>>, foot: String? = null) {
    Column(Modifier.fillMaxSize().background(Orange).statusBarsPadding().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 28.dp)) {
        BasicText(label, style = sans(800, 11.sp, Black, tracking = 1.4.sp))
        Spacer(Modifier.height(10.dp))
        BasicText(head, style = sans(900, 40.sp, Black, tracking = (-1.6).sp, line = 40.sp))
        Spacer(Modifier.weight(1f))
        BasicText(big, style = sans(900, 80.sp, Black, tracking = (-4).sp, line = 76.sp))
        Spacer(Modifier.height(8.dp))
        BasicText(line, style = sans(600, 14.sp, Black, line = 19.sp))
        if (foot != null) {
            Spacer(Modifier.height(18.dp))
            BasicText("HOW IT PLAYS", style = sans(800, 10.sp, Black, tracking = 1.4.sp))
            Spacer(Modifier.height(6.dp))
            BasicText(foot, style = sans(500, 12.sp, Black.copy(alpha = 0.8f), line = 16.sp))
        }
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            buttons.forEachIndexed { i, (text, act) ->
                Box(
                    Modifier.press(text) { act() }.then(if (i == 0) Modifier.background(Black) else Modifier.border(1.5.dp, Black))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) { BasicText(text, style = sans(800, 12.sp, if (i == 0) Orange else Black, tracking = 1.sp), maxLines = 1, softWrap = false) }
            }
        }
        Spacer(Modifier.height(70.dp))
    }
}

/** One player's half of the phone. */
@Composable
private fun Pad(g: Game, batting: Boolean, modifier: Modifier) {
    val ground = if (batting) Orange else Black
    val ink = if (batting) Black else Paper
    val mine = if (batting) g.batPick else g.bowlPick
    val name = if (batting) g.batter else g.bowler
    Column(modifier.fillMaxWidth().background(ground).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            Column {
                BasicText(if (batting) "BATTING" else "BOWLING", style = sans(800, 10.sp, ink.copy(alpha = 0.6f), tracking = 1.4.sp))
                BasicText(name, style = sans(900, 30.sp, ink, tracking = (-1.2).sp, line = 30.sp))
            }
            Column(horizontalAlignment = Alignment.End) {
                BasicText("${g.label(g.batTeam)} ${g.runs}/${g.wkts}", style = sans(800, 16.sp, ink, tracking = (-0.4).sp))
                val left = if (g.limit > 0) " · ${(g.limit - g.balls).coerceAtLeast(0)} LEFT" else ""
                BasicText("BALL ${g.balls + if (g.phase == Phase.PLAY) 1 else 0}$left", style = sans(700, 10.sp, ink.copy(alpha = 0.6f), tracking = 1.sp))
                if (g.inn == 2) BasicText("NEED ${(g.target - g.runs).coerceAtLeast(0)}", style = sans(800, 10.sp, ink, tracking = 1.sp))
            }
        }
        Spacer(Modifier.height(12.dp))
        if (g.phase == Phase.REVEAL) {
            // both hands, the batter's first
            Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Hand(g.batGlyph, 112.dp, ink)
                    BasicText("BAT ${g.batPick}", style = sans(800, 11.sp, ink.copy(alpha = 0.7f), tracking = 1.sp))
                }
                BasicText(
                    if (g.lastOut) "OUT." else "+${g.batPick}",
                    Modifier.padding(bottom = 18.dp), style = sans(900, 64.sp, ink, tracking = (-3).sp, line = 60.sp),
                )
                Column(horizontalAlignment = Alignment.End) {
                    Hand(g.bowlGlyph, 112.dp, ink)
                    BasicText("BOWL ${g.bowlPick}", style = sans(800, 11.sp, ink.copy(alpha = 0.7f), tracking = 1.sp))
                }
            }
        } else if (mine != null) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                BasicText("LOCKED", style = sans(900, 40.sp, ink, tracking = (-1.5).sp))
            }
        } else {
            ThrowGrid(ink, if (batting) Black else Orange, Modifier.weight(1f)) { n -> if (batting) g.throwBat(n) else g.throwBowl(n) }
        }
    }
}

/** The six throws, the first hand listed for each number. Fills whatever room it is given. */
@Composable
private fun ThrowGrid(ink: Color, sixInk: Color, modifier: Modifier, enabled: Boolean = true, onPick: (Int) -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(1..3, 4..6).forEach { row ->
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { n ->
                    Box(
                        Modifier.weight(1f).fillMaxSize().then(if (enabled) Modifier.press(n) { onPick(n) } else Modifier).border(1.5.dp, ink.copy(alpha = 0.6f)),
                    ) {
                        BasicText(
                            "$n", Modifier.align(Alignment.TopStart).padding(8.dp),
                            style = sans(300, 30.sp, if (n == 6) sixInk else ink, tracking = (-1).sp, line = 30.sp),
                        )
                        Box(Modifier.align(Alignment.BottomEnd).padding(8.dp)) {
                            Hand(Hands.BY_NUMBER.getValue(n).first(), 64.dp, ink)
                        }
                    }
                }
            }
        }
    }
}

// ---- Stats ---------------------------------------------------------------------------------------

/** What the live games say about each of us. */
@Composable
fun HandStats(matches: List<LoggedMatch>) {
    val live = remember(matches) { matches.filter { it.game == "handc" && it.source == "live" } }
    Sec(Orange) {
        Head("Live", "stats", Black)
        Spacer(Modifier.height(10.dp))
        if (live.isEmpty()) {
            Para("Nothing played live yet. Press PLAY LIVE at the top of this page.", Black)
            return@Sec
        }
        Para("${live.size} match" + (if (live.size == 1) "" else "es") + " played face to face.", Black)
        Spacer(Modifier.height(14.dp))
        val head = listOf("", "W", "RUNS", "OUT", "WKT", "BEST", "SIX")
        Row(Modifier.fillMaxWidth()) {
            head.forEachIndexed { i, t ->
                BasicText(t, Modifier.weight(if (i == 0) 1.5f else 1f), style = sans(800, 9.sp, Black.copy(alpha = 0.65f), tracking = 0.8.sp))
            }
        }
        ORDER.forEach { n ->
            val played = live.filter { n in it.scores.keys }
            val balls = live.flatMap { it.events }.filter { it.kind == "ball" }
            val bat = balls.filter { it.who == n }
            val runs = played.sumOf { it.scores[n] ?: 0 }
            val outs = bat.count { e -> e.note.substringBefore(',') == e.note.substringAfter(',') }
            val wickets = balls.count { it.target == n && it.note.substringBefore(',') == it.note.substringAfter(',') }
            val sixes = bat.count { e -> e.note.substringBefore(',') == "6" && e.note.substringAfter(',') != "6" }
            val best = played.maxOfOrNull { it.scores[n] ?: 0 } ?: 0
            val wins = played.count { n in winnersOf(it) }
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(Black.copy(alpha = 0.3f)))
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText(n, Modifier.weight(1.5f), style = sans(900, 16.sp, Black, tracking = (-0.4).sp))
                listOf("$wins/${played.size}", "$runs", "$outs", "$wickets", "$best", "$sixes").forEach {
                    BasicText(it, Modifier.weight(1f), style = sans(700, 15.sp, Black))
                }
            }
        }
        val rate = ORDER.mapNotNull { n ->
            val b = live.flatMap { it.events }.filter { it.kind == "ball" && it.who == n }
            if (b.size < 6) null else n to (live.sumOf { it.scores[n] ?: 0 }.toFloat() / b.size)
        }.maxByOrNull { it.second }
        if (rate != null) {
            Spacer(Modifier.height(8.dp))
            Para("Best scoring rate: ${rate.first}, ${"%.1f".format(rate.second)} runs a ball.", Black)
        }
    }
}

@Composable
private fun Para(text: String, ink: Color) {
    BasicText(text, style = sans(400, 14.sp, ink.copy(alpha = 0.85f), line = 20.sp))
}

// ---- Online: everyone on their own phone ----------------------------------------------------------
//
// A match lives in one Firestore document, handlive/{id}. Every throw is a small transaction on it, so the
// game logic below is plain functions over the document's fields. Whoever completes the second throw of a
// ball resolves it inside that same transaction. The opponent's throw sits in the document until then, so the
// hiding is done by the screens, which is fine between friends.

private fun Map<String, Any?>.rInt(k: String) = (this[k] as? Number)?.toInt() ?: 0
internal fun Map<String, Any?>.rStr(k: String) = this[k] as? String ?: ""
internal fun Map<String, Any?>.rNames(k: String): List<String> = (this[k] as? List<*>)?.map { it.toString() } ?: emptyList()
private fun Map<String, Any?>.rTeams() = listOf(rNames("t0"), rNames("t1"))

internal object Rooms {
    fun batter(m: Map<String, Any?>): String { val t = m.rTeams()[m.rInt("batTeam")]; return t[minOf(m.rInt("wkts"), t.size - 1)] }
    fun bowler(m: Map<String, Any?>): String { val t = m.rTeams()[1 - m.rInt("batTeam")]; return t[m.rInt("balls") % t.size] }

    fun fresh(host: String, t0: List<String>, t1: List<String>, limit: Int, firstBat: Int, id: Long): Map<String, Any> = mapOf(
        "host" to host, "t0" to t0, "t1" to t1, "limit" to limit, "firstBat" to firstBat, "at" to id,
        "status" to "lobby", "joined" to listOf(host), "seen" to RoomPresence.fresh(host), "inn" to 1, "batTeam" to firstBat,
        "runs" to 0, "wkts" to 0, "balls" to 0, "ballNo" to 0, "pickBat" to 0, "pickBowl" to 0,
        "lastBat" to 0, "lastBowl" to 0, "lastOut" to false, "log" to "",
    )

    fun join(m: Map<String, Any?>, name: String): Map<String, Any>? {
        val t = m.rTeams()
        val all = t[0] + t[1]
        val joined = m.rNames("joined")
        if (name !in all || name in joined) return null
        val now = joined + name
        val up = mutableMapOf<String, Any>("joined" to now)
        if (now.size == all.size) up["status"] = "play"
        return up
    }

    fun pick(m: Map<String, Any?>, name: String, v: Int): Map<String, Any>? {
        if (m.rStr("status") != "play" || v !in 1..6) return null
        var a = m.rInt("pickBat")
        var b = m.rInt("pickBowl")
        if (name == batter(m) && a == 0) a = v
        else if (name == bowler(m) && b == 0) b = v
        else return null
        if (a == 0 || b == 0) return mapOf("pickBat" to a, "pickBowl" to b)

        val t = m.rTeams()
        val bt = m.rInt("batTeam")
        val inn = m.rInt("inn")
        val out = a == b
        var runs = m.rInt("runs")
        var wk = m.rInt("wkts")
        val balls = m.rInt("balls") + 1
        if (out) wk++ else runs += a
        val up = mutableMapOf<String, Any>(
            "pickBat" to 0, "pickBowl" to 0, "lastBat" to a, "lastBowl" to b, "lastOut" to out,
            "ballNo" to m.rInt("ballNo") + 1, "runs" to runs, "wkts" to wk, "balls" to balls,
            "log" to m.rStr("log") + "$inn|$balls|${batter(m)}|${bowler(m)}|$a|$b;",
        )
        val limit = m.rInt("limit")
        val over = wk >= t[bt].size || (limit > 0 && balls >= limit) || (inn == 2 && runs > m.rInt("f_runs"))
        if (over) {
            val p = if (inn == 1) "f" else "s"
            up["${p}_team"] = bt; up["${p}_runs"] = runs; up["${p}_wkts"] = wk; up["${p}_balls"] = balls
            up["status"] = if (inn == 1) "break" else "done"
        }
        return up
    }

    fun chase(m: Map<String, Any?>): Map<String, Any>? =
        if (m.rStr("status") != "break") null else mapOf(
            "inn" to 2, "batTeam" to 1 - m.rInt("batTeam"), "runs" to 0, "wkts" to 0, "balls" to 0,
            "pickBat" to 0, "pickBowl" to 0, "status" to "play",
        )

    fun innings(m: Map<String, Any?>, p: String) = Innings(m.rInt("${p}_team"), m.rInt("${p}_runs"), m.rInt("${p}_wkts"), m.rInt("${p}_balls"))

    fun balls(m: Map<String, Any?>): List<HandBall> = m.rStr("log").split(';').filter { it.isNotBlank() }.map { e ->
        val f = e.split('|')
        HandBall(f[0].toInt(), f[1].toInt(), f[2], f[3], f[4].toInt(), f[5].toInt())
    }

    fun asMatch(id: String, m: Map<String, Any?>, by: String) =
        makeMatch(id.toLong(), m.rTeams(), balls(m), innings(m, "f"), innings(m, "s"), by)
}

/** The first screen: one phone or online, and the online rooms that are still open. */
@Composable
fun HandCricketLive(who: String?, repo: MatchRepo?, verified: Boolean, onBack: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val canOnline = who != null && who in ORDER && verified && Cloud.available(ctx)
    val first = remember { HandLive.target }
    var mode by remember { mutableStateOf(if (first != null) "room" else "") }
    var openId by remember { mutableStateOf(first ?: "") }
    LaunchedEffect(Unit) { HandLive.target = null }
    when (mode) {
        "local" -> LocalLive(who, repo) { mode = "" }
        "new" -> OnlineSetup(who ?: "", onCreate = { id, room -> Cloud.createRoom(id, room); openId = id; mode = "room" }) { mode = "" }
        "room" -> OnlineRoom(openId, who ?: "", repo) { mode = "" }
        "tour" -> HandTourScreen(openId, who ?: "", repo) { mode = "" }
        else -> Chooser(
            who, canOnline, onLocal = { mode = "local" }, onNew = { mode = "new" }, onOpen = { openId = it; mode = "room" },
            onNewTour = { val id = System.currentTimeMillis(); HandTourLive.create(id.toString(), HandTourLive.fresh(who ?: "", id)); openId = id.toString(); mode = "tour" },
            onOpenTour = { openId = it; mode = "tour" },
            onBack = onBack,
        )
    }
}

@Composable
private fun Chooser(who: String?, canOnline: Boolean, onLocal: () -> Unit, onNew: () -> Unit, onOpen: (String) -> Unit, onNewTour: () -> Unit, onOpenTour: (String) -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var rooms by remember { mutableStateOf<List<Pair<String, Map<String, Any?>>>>(emptyList()) }
    DisposableEffect(canOnline) {
        val off: () -> Unit = if (canOnline) Cloud.listenRooms { rooms = it } else ({})
        onDispose { off() }
    }
    var tours by remember { mutableStateOf<List<Pair<String, Map<String, Any?>>>>(emptyList()) }
    DisposableEffect(canOnline) {
        val off: () -> Unit = if (canOnline) HandTourLive.listAll { tours = it } else ({})
        onDispose { off() }
    }
    val clock = rememberRoomClock()
    val openTours = tours.filter { (_, m) -> m.rStr("status") != "done" && RoomPresence.alive(m, clock) && (who in m.rNames("joined") || m.rStr("status") == "lobby") }.sortedByDescending { it.first }
    val pastTours = tours.filter { (_, m) -> m.rStr("status") == "done" }.sortedByDescending { (it.second["at"] as? Number)?.toLong() ?: 0L }
    val mine = rooms.filter { (_, m) -> RoomPresence.alive(m, clock) && who in (m.rNames("t0") + m.rNames("t1")) }.sortedByDescending { it.first }
    val watchRooms = rooms.filter { (_, m) -> RoomPresence.alive(m, clock) && m.rStr("status") != "lobby" && who !in (m.rNames("t0") + m.rNames("t1")) }.sortedByDescending { it.first }
    Box(Modifier.fillMaxSize().background(Black).pointerInput(Unit) { detectTapGestures { } }) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(top = 28.dp, bottom = 140.dp, start = 18.dp, end = 18.dp)) {
            BasicText("HAND CRICKET", style = sans(800, 11.sp, Orange, tracking = 1.4.sp))
            BasicText("Play live", style = sans(800, 54.sp, Paper, tracking = (-2.4).sp, line = 54.sp))
            Spacer(Modifier.height(24.dp))
            Column(
                Modifier.fillMaxWidth().press(canOnline) { if (canOnline) onNew() }.background(if (canOnline) Orange else Paper.copy(alpha = 0.15f))
                    .padding(18.dp),
            ) {
                BasicText("ONLINE", style = sans(900, 30.sp, if (canOnline) Black else Paper.copy(alpha = 0.5f), tracking = (-1.2).sp))
                Spacer(Modifier.height(6.dp))
                BasicText(
                    if (canOnline) "Everyone on their own phone, wherever they are. 1 v 1 or 2 v 2. You open a room, the others join it from here."
                    else "Needs a signed-in account that has been verified with an invite code.",
                    style = sans(500, 13.sp, if (canOnline) Black else Paper.copy(alpha = 0.5f), line = 18.sp),
                )
            }
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier.fillMaxWidth().press("tour") { if (canOnline) onNewTour() }.border(1.5.dp, if (canOnline) Orange else Paper.copy(alpha = 0.3f)).padding(18.dp),
            ) {
                BasicText("TOURNAMENT", style = sans(900, 30.sp, if (canOnline) Orange else Paper.copy(alpha = 0.5f), tracking = (-1.2).sp))
                Spacer(Modifier.height(6.dp))
                BasicText(
                    "3 or 4 players, each on their own phone. Round robin, then playoffs. Host picks overs, wickets, points, and playoff format.",
                    style = sans(500, 13.sp, Paper.copy(alpha = 0.75f), line = 18.sp),
                )
            }
            Spacer(Modifier.height(10.dp))
            Column(Modifier.fillMaxWidth().press { onLocal() }.border(1.5.dp, Paper.copy(alpha = 0.5f)).padding(18.dp)) {
                BasicText("SAME PHONE", style = sans(900, 30.sp, Paper, tracking = (-1.2).sp))
                Spacer(Modifier.height(6.dp))
                BasicText("Two people face to face over one screen. Bowler on top, upside down.", style = sans(500, 13.sp, Paper.copy(alpha = 0.75f), line = 18.sp))
            }
            Spacer(Modifier.height(10.dp))
            HowItPlays()
            if (openTours.isNotEmpty()) {
                Spacer(Modifier.height(28.dp))
                BasicText("TOURNAMENTS", style = sans(800, 10.sp, Paper.copy(alpha = 0.55f), tracking = 1.4.sp))
                Spacer(Modifier.height(8.dp))
                openTours.forEach { (id, m) ->
                    val st = when (m.rStr("status")) { "lobby" -> "WAITING ${m.rNames("joined").size}/4"; "playoff" -> "PLAYOFFS"; else -> "LEAGUE" }
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 8.dp).press(id) { onOpenTour(id) }.border(1.5.dp, Orange).padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText("${m.rStr("host")}'s tournament", Modifier.weight(1f), style = sans(800, 15.sp, Paper, tracking = (-0.3).sp))
                        BasicText(st, style = sans(800, 10.sp, Orange, tracking = 1.sp))
                    }
                }
            }
            if (mine.isNotEmpty()) {
                Spacer(Modifier.height(28.dp))
                BasicText("OPEN ROOMS", style = sans(800, 10.sp, Paper.copy(alpha = 0.55f), tracking = 1.4.sp))
                Spacer(Modifier.height(8.dp))
                mine.forEach { (id, m) ->
                    val t = m.rTeams()
                    val st = when (m.rStr("status")) {
                        "lobby" -> "WAITING ${m.rNames("joined").size}/${t[0].size + t[1].size}"
                        "break" -> "INNINGS BREAK"
                        else -> "PLAYING"
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 8.dp).press(id) { onOpen(id) }.border(1.5.dp, Orange).padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(label(t, 0) + "  v  " + label(t, 1), Modifier.weight(1f), style = sans(800, 15.sp, Paper, tracking = (-0.3).sp))
                        BasicText(st, style = sans(800, 10.sp, Orange, tracking = 1.sp))
                    }
                }
            }
            if (watchRooms.isNotEmpty()) {
                Spacer(Modifier.height(28.dp))
                BasicText("LIVE TO WATCH", style = sans(800, 10.sp, Paper.copy(alpha = 0.55f), tracking = 1.4.sp))
                Spacer(Modifier.height(8.dp))
                watchRooms.forEach { (id, m) ->
                    val t = m.rTeams()
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 8.dp).press("w-$id") { onOpen(id) }.border(1.dp, Paper.copy(alpha = 0.35f)).padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(label(t, 0) + "  v  " + label(t, 1), Modifier.weight(1f), style = sans(700, 15.sp, Paper, tracking = (-0.3).sp))
                        BasicText("WATCH", style = sans(800, 10.sp, Orange, tracking = 1.sp))
                    }
                }
            }
            if (pastTours.isNotEmpty()) {
                Spacer(Modifier.height(28.dp))
                BasicText("PAST TOURNAMENTS", style = sans(800, 10.sp, Paper.copy(alpha = 0.55f), tracking = 1.4.sp))
                Spacer(Modifier.height(8.dp))
                pastTours.forEach { (id, m) ->
                    @Suppress("UNCHECKED_CAST")
                    val gs = Tourney.parse(m["games"] as? Map<String, Any?>)
                    val pl = m.rNames("players").filter { it in ORDER }.ifEmpty { ORDER }
                    val cfg = TCfg.parse(m["cfg"] as? Map<String, Any?>)
                    val champ = m.rStr("champion").ifBlank { Tourney.champion(gs, pl, cfg) ?: "—" }
                    val at = (m["at"] as? Number)?.toLong() ?: 0L
                    val dLabel = if (at > 0L) java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.US).format(java.util.Date(at)) else ""
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 8.dp).press("pt-$id") { onOpenTour(id) }.border(1.dp, Paper.copy(alpha = 0.25f)).padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            BasicText("$champ won", style = sans(800, 15.sp, Paper, tracking = (-0.3).sp))
                            BasicText("${pl.size} players · $dLabel", style = sans(500, 11.sp, Paper.copy(alpha = 0.55f)))
                        }
                        BasicText("TABLE", style = sans(800, 10.sp, Paper.copy(alpha = 0.65f), tracking = 1.sp))
                    }
                }
            }
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}

@Composable
private fun OnlineSetup(who: String, onCreate: (String, Map<String, Any>) -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val others = ORDER.filter { it != who }
    var doubles by remember { mutableStateOf(false) }
    var pick by remember { mutableStateOf(others.first()) }
    var limit by remember { mutableIntStateOf(6) }
    Box(Modifier.fillMaxSize().background(Black).pointerInput(Unit) { detectTapGestures { } }) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(top = 28.dp, bottom = 140.dp, start = 18.dp, end = 18.dp)) {
            BasicText("ONLINE", style = sans(800, 11.sp, Orange, tracking = 1.4.sp))
            BasicText("Open a room", style = sans(800, 44.sp, Paper, tracking = (-2).sp, line = 44.sp))
            Spacer(Modifier.height(22.dp))
            BasicText("FORMAT", style = sans(800, 10.sp, Paper.copy(alpha = 0.55f), tracking = 1.4.sp))
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("1 v 1", !doubles) { doubles = false }
                Chip("2 v 2", doubles) { doubles = true }
            }
            Spacer(Modifier.height(22.dp))
            BasicText(if (doubles) "YOUR PARTNER" else "YOUR OPPONENT", style = sans(800, 10.sp, Paper.copy(alpha = 0.55f), tracking = 1.4.sp))
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { others.forEach { n -> Chip(n, pick == n) { pick = n } } }
            if (doubles) {
                Spacer(Modifier.height(8.dp))
                BasicText("Against " + others.filter { it != pick }.joinToString(" + ") + ".", style = sans(400, 12.sp, Paper.copy(alpha = 0.55f), line = 17.sp))
            }
            Spacer(Modifier.height(22.dp))
            BasicText("BALLS EACH", style = sans(800, 10.sp, Paper.copy(alpha = 0.55f), tracking = 1.4.sp))
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("6", limit == 6) { limit = 6 }
                Chip("12", limit == 12) { limit = 12 }
                Chip("UNTIL OUT", limit == 0) { limit = 0 }
            }
            Spacer(Modifier.height(10.dp))
            BasicText("The others see the room in their list and join it. The match starts when everyone is in.", style = sans(400, 12.sp, Paper.copy(alpha = 0.55f), line = 17.sp))
            Spacer(Modifier.height(30.dp))
            Box(
                Modifier.background(Orange).pointerInput(doubles, pick, limit) {
                    detectTapGestures {
                        val t0 = if (doubles) listOf(who, pick) else listOf(who)
                        val t1 = if (doubles) others.filter { it != pick } else listOf(pick)
                        val id = System.currentTimeMillis()
                        onCreate(id.toString(), Rooms.fresh(who, t0, t1, limit, Random.nextInt(2), id))
                    }
                }.padding(horizontal = 22.dp, vertical = 15.dp),
            ) { BasicText("OPEN THE ROOM", style = sans(800, 13.sp, Black, tracking = 1.2.sp)) }
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}

@Composable
internal fun OnlineRoom(id: String, who: String, repo: MatchRepo?, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    RoomHeartbeat("handlive", id, who)
    val haptic = LocalHapticFeedback.current
    var room by remember { mutableStateOf<Map<String, Any?>?>(null) }
    DisposableEffect(id) {
        val off = Cloud.listenRoom(id) { room = it }
        onDispose { off() }
    }
    val m = room
    val ballNo = m?.rInt("ballNo") ?: 0
    var seen by remember { mutableIntStateOf(-1) }
    var showing by remember { mutableStateOf(false) }
    LaunchedEffect(ballNo, m != null) {
        if (m == null) return@LaunchedEffect
        if (seen < 0) { seen = ballNo; return@LaunchedEffect }
        if (ballNo > seen) {
            showing = true
            haptic.performHapticFeedback(if (m["lastOut"] == true) Hx.land else Hx.tick)
            delay(1700)
            showing = false
            seen = ballNo
        }
    }
    val status = m?.rStr("status") ?: ""
    // when the room goes from waiting (or the break) to play, everybody gets the same short countdown
    var prev by remember { mutableStateOf("") }
    var count by remember { mutableIntStateOf(0) }
    var cdLabel by remember { mutableStateOf("") }
    LaunchedEffect(status) {
        val was = prev
        prev = status
        if (status == "play" && (was == "lobby" || was == "break")) {
            cdLabel = if (was == "lobby") "FIRST INNINGS" else "THE CHASE"
            for (n in 3 downTo 1) { count = n; haptic.performHapticFeedback(Hx.tick); delay(850) }
            haptic.performHapticFeedback(Hx.open)
            count = 0
        }
    }
    // every player's phone files the result; only the first write can land
    LaunchedEffect(status) {
        if (m != null && status == "done" && who in (m.rNames("t0") + m.rNames("t1"))) {
            runCatching { repo?.add(Rooms.asMatch(id, m, who)) }
        }
    }

    Box(Modifier.fillMaxSize().background(Black).pointerInput(Unit) { detectTapGestures { } }) {
        if (m == null) {
            Column(Modifier.fillMaxSize().statusBarsPadding().padding(18.dp)) {
                BasicText("Opening the room", style = sans(800, 30.sp, Paper, tracking = (-1).sp))
            }
        } else if (showing || status == "play") {
            RoomPlay(m, who, showing) { n -> Cloud.roomUpdate(id, { Rooms.pick(it, who, n) }) }
        } else {
            val t = m.rTeams()
            when (status) {
                "lobby" -> {
                    val joined = m.rNames("joined")
                    val total = t[0].size + t[1].size
                    val waiting = (t[0] + t[1]).filter { it !in joined }
                    Panel(
                        "ROOM", label(t, 0) + " v " + label(t, 1), "${joined.size}/$total",
                        if (waiting.isEmpty()) "Starting." else "Waiting for " + waiting.joinToString(" and ") + ". They join from Play live.",
                        buildList<Pair<String, () -> Unit>> {
                            if (who !in joined && who in (t[0] + t[1])) add("JOIN" to { Cloud.roomUpdate(id, { Rooms.join(it, who) }) })
                            add("BACK" to onBack)
                        },
                        foot = RULES_TEXT,
                    )
                }
                "break" -> {
                    val f = Rooms.innings(m, "f")
                    Panel(
                        "INNINGS BREAK", inningsLine(t, f), "Target ${f.runs + 1}",
                        label(t, 1 - f.team) + (if (m.rInt("limit") > 0) " chase it in ${m.rInt("limit")} balls." else " chase it."),
                        listOf("START THE CHASE" to { Cloud.roomUpdate(id, { Rooms.chase(it) }) }, "BACK" to onBack),
                    )
                }
                "done" -> {
                    val a = Rooms.innings(m, "f")
                    val b = Rooms.innings(m, "s")
                    val w = winnerOf(a, b)
                    Panel(
                        marginOf(t, a, b).uppercase().let { if (w == null) "NOBODY WON" else it },
                        if (w == null) "Tie." else label(t, w) + ".",
                        "${a.runs} to ${b.runs}",
                        inningsLine(t, a) + "\n" + inningsLine(t, b) + "\nLogged to the match history.",
                        listOf("BACK" to onBack),
                    )
                }
            }
        }
        if (m != null) Countdown(count, cdLabel, label(m.rTeams(), 0) + "  v  " + label(m.rTeams(), 1))
        if ((m == null || showing || status == "play") && count == 0) BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}

/** The wipe and the 3, 2, 1 between the lobby and the first ball (and again before the chase). */
@Composable
private fun Countdown(count: Int, label: String, teams: String) {
    var shown by remember { mutableIntStateOf(3) }
    if (count > 0) shown = count
    val pop = remember { Animatable(1f) }
    LaunchedEffect(count) {
        if (count > 0) { pop.snapTo(1.7f); pop.animateTo(1f, tween(520)) }
    }
    AnimatedVisibility(
        visible = count > 0,
        enter = slideInVertically(tween(320)) { it },
        exit = slideOutVertically(tween(380)) { -it },
    ) {
        Column(
            Modifier.fillMaxSize().background(Orange).pointerInput(Unit) { detectTapGestures { } }.statusBarsPadding().navigationBarsPadding().padding(18.dp),
        ) {
            BasicText(label, style = sans(800, 11.sp, Black, tracking = 1.4.sp))
            BasicText(teams, Modifier.padding(top = 6.dp), style = sans(900, 26.sp, Black, tracking = (-1).sp, line = 28.sp))
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                BasicText(
                    "$shown", Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value },
                    style = sans(900, 220.sp, Black, tracking = (-12).sp, line = 200.sp),
                )
            }
            BasicText("Throw on your own phone. Nothing shows until both have thrown.", style = sans(600, 13.sp, Black, line = 18.sp))
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * The whole match on one screen. The top half is the board, the same on every phone: the score, and the last
 * ball played out with both hands. The bottom half is yours: the throw pad if you are batting or bowling.
 */
@Composable
private fun RoomPlay(m: Map<String, Any?>, who: String, reveal: Boolean, onPick: (Int) -> Unit) {
    val t = m.rTeams()
    val bt = m.rInt("batTeam")
    val batter = Rooms.batter(m)
    val bowler = Rooms.bowler(m)
    val role = when (who) { batter -> "bat"; bowler -> "bowl"; else -> "watch" }
    val limit = m.rInt("limit")
    val balls = m.rInt("balls")
    val myPick = if (role == "bat") m.rInt("pickBat") else if (role == "bowl") m.rInt("pickBowl") else 0
    val thrown = (if (m.rInt("pickBat") > 0) 1 else 0) + (if (m.rInt("pickBowl") > 0) 1 else 0)
    val last = m.rStr("log").split(';').filter { it.isNotBlank() }.lastOrNull()?.split('|')
    val ballNo = m.rInt("ballNo")
    val lastBat = m.rInt("lastBat")
    val lastBowl = m.rInt("lastBowl")
    val out = m["lastOut"] == true
    val bg = remember(ballNo) { Hands.BY_NUMBER.getValue(lastBat.coerceIn(1, 6)).random() }
    val bwg = remember(ballNo) { Hands.BY_NUMBER.getValue(lastBowl.coerceIn(1, 6)).random() }
    val inning = m.rInt("inn")
    val done = m.rStr("status") != "play"
    Column(Modifier.fillMaxSize().background(Black)) {
        // the board
        Column(Modifier.weight(1.1f).fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                Column {
                    BasicText(
                        if (inning == 1) "FIRST INNINGS" else "THE CHASE",
                        style = sans(800, 10.sp, Orange, tracking = 1.4.sp),
                    )
                    BasicText(label(t, bt), style = sans(900, 26.sp, Paper, tracking = (-1).sp, line = 28.sp))
                    BasicText("v " + label(t, 1 - bt), style = sans(600, 13.sp, Paper.copy(alpha = 0.6f)))
                }
                Column(horizontalAlignment = Alignment.End) {
                    BasicText("${m.rInt("runs")}/${m.rInt("wkts")}", style = sans(900, 44.sp, Paper, tracking = (-2).sp, line = 44.sp))
                    val left = if (limit > 0) " · ${(limit - balls).coerceAtLeast(0)} LEFT" else ""
                    BasicText("BALL ${if (done) balls else balls + 1}$left", style = sans(700, 10.sp, Paper.copy(alpha = 0.6f), tracking = 1.sp))
                    if (inning == 2) BasicText("NEED ${(m.rInt("f_runs") + 1 - m.rInt("runs")).coerceAtLeast(0)}", style = sans(800, 10.sp, Orange, tracking = 1.sp))
                }
            }
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                if (reveal && last != null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Hand(bg, 96.dp, Paper)
                            BasicText("BAT $lastBat", style = sans(800, 11.sp, Paper.copy(alpha = 0.7f), tracking = 1.sp))
                            BasicText(last.getOrNull(2) ?: "", style = sans(700, 12.sp, Paper))
                        }
                        BasicText(
                            if (out) "OUT." else "+$lastBat",
                            style = sans(900, 56.sp, if (out) Orange else Paper, tracking = (-3).sp, line = 56.sp),
                        )
                        Column(horizontalAlignment = Alignment.End) {
                            Hand(bwg, 96.dp, Paper)
                            BasicText("BOWL $lastBowl", style = sans(800, 11.sp, Paper.copy(alpha = 0.7f), tracking = 1.sp))
                            BasicText(last.getOrNull(3) ?: "", style = sans(700, 12.sp, Paper))
                        }
                    }
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        BasicText(
                            when {
                                role == "watch" -> if (thrown == 0) "Nobody has thrown." else "$thrown of 2 thrown."
                                myPick > 0 -> "Locked."
                                else -> "Your throw."
                            },
                            style = sans(900, 32.sp, Paper, tracking = (-1.2).sp),
                        )
                        BasicText(
                            if (role == "watch") "$batter is batting, $bowler is bowling." else if (myPick > 0) "Waiting for " + (if (role == "bat") bowler else batter) + "." else "Nothing shows until both have thrown.",
                            Modifier.padding(top = 6.dp), style = sans(500, 13.sp, Paper.copy(alpha = 0.65f), line = 18.sp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.fillMaxWidth().height(3.dp).background(Paper))
        // your pad
        val pad = if (role == "bat") Orange else Black
        val ink = if (role == "bat") Black else Paper
        Column(
            Modifier.weight(1f).fillMaxWidth().background(pad).navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 64.dp),
        ) {
            BasicText(
                when (role) { "bat" -> "YOU ARE BATTING, v $bowler"; "bowl" -> "YOU ARE BOWLING, v $batter"; else -> "WATCHING" },
                style = sans(800, 10.sp, ink.copy(alpha = 0.65f), tracking = 1.4.sp),
            )
            Spacer(Modifier.height(10.dp))
            when {
                role == "watch" -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    BasicText("Your throws are for the other two.", style = sans(500, 13.sp, ink.copy(alpha = 0.6f)))
                }
                myPick > 0 && !reveal -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    BasicText("LOCKED", style = sans(900, 40.sp, ink, tracking = (-1.5).sp))
                }
                else -> ThrowGrid(
                    ink, if (role == "bat") Black else Orange,
                    Modifier.fillMaxWidth().weight(1f).graphicsLayer { alpha = if (reveal) 0.3f else 1f },
                    enabled = !reveal, onPick = onPick,
                )
            }
        }
    }
}
