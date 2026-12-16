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
import androidx.compose.runtime.Composable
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
object HandLive { var open by mutableStateOf(false) }

private enum class Phase { PLAY, REVEAL, BREAK, RESULT }

private class HandBall(val inn: Int, val no: Int, val batter: String, val bowler: String, val bat: Int, val bowl: Int)

private class Innings(val team: Int, val runs: Int, val wkts: Int, val balls: Int)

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

    fun asMatch(by: String): LoggedMatch {
        val all = teams.flatten()
        val perRuns = all.associateWith { n -> log.filter { it.batter == n && it.bat != it.bowl }.sumOf { it.bat } }
        val w = winner()
        val id = System.currentTimeMillis()
        return LoggedMatch(
            id = id,
            game = "handc",
            title = if (teams[0].size == 1) "Hand cricket, ${teams[0][0]} v ${teams[1][0]}" else "Hand cricket, 2 v 2",
            scores = perRuns,
            winner = w?.let { teams[it].joinToString(" & ") } ?: "",
            margin = margin(),
            notes = "${summary(first)} v ${summary(second)}",
            events = log.map { b ->
                MatchEvent("${id}_${b.inn}_${b.no}", "ball", b.batter, b.bowler, "${b.bat},${b.bowl}", id + b.no, b.inn * 100 + b.no)
            },
            source = "live",
            by = by,
        )
    }
}

@Composable
fun HandCricketLive(who: String?, repo: MatchRepo?, onBack: () -> Unit) {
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
        Modifier.then(if (on) Modifier.background(Orange) else Modifier.border(1.5.dp, Paper.copy(alpha = 0.5f)))
            .pointerInput(label) { detectTapGestures { onClick() } }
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
private fun Panel(label: String, head: String, big: String, line: String, buttons: List<Pair<String, () -> Unit>>) {
    Column(Modifier.fillMaxSize().background(Orange).statusBarsPadding().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 28.dp)) {
        BasicText(label, style = sans(800, 11.sp, Black, tracking = 1.4.sp))
        Spacer(Modifier.height(10.dp))
        BasicText(head, style = sans(900, 40.sp, Black, tracking = (-1.6).sp, line = 40.sp))
        Spacer(Modifier.weight(1f))
        BasicText(big, style = sans(900, 80.sp, Black, tracking = (-4).sp, line = 76.sp))
        Spacer(Modifier.height(8.dp))
        BasicText(line, style = sans(600, 14.sp, Black, line = 19.sp))
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            buttons.forEachIndexed { i, (text, act) ->
                Box(
                    Modifier.then(if (i == 0) Modifier.background(Black) else Modifier.border(1.5.dp, Black))
                        .pointerInput(text) { detectTapGestures { act() } }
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
            // the six throws; the first hand listed for each number
            Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1..3, 4..6).forEach { row ->
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { n ->
                            Box(
                                Modifier.weight(1f).fillMaxSize().border(1.5.dp, ink.copy(alpha = 0.6f))
                                    .pointerInput(n, batting) { detectTapGestures { if (batting) g.throwBat(n) else g.throwBowl(n) } },
                            ) {
                                BasicText(
                                    "$n", Modifier.align(Alignment.TopStart).padding(8.dp),
                                    style = sans(300, 30.sp, if (n == 6) (if (batting) Black else Orange) else ink, tracking = (-1).sp, line = 30.sp),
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
            Para("Nothing played live yet. Press PLAY LIVE under the match log.", Black)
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
