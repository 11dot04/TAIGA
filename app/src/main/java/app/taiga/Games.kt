package app.taiga

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Players in the order used across the games tables. */
val ORDER = listOf("ARYR", "ARYK", "NIKK", "AYUR")

data class GameDef(
    val key: String,
    val name: String,
    val unit: String,       // what the total counts
    val total: Int,
    val noun: String,       // what the per-player value counts
    val cup: Int,           // index into Art.cups
    val v: Map<String, Int>, // missing = did not play
    val school: Boolean = false,
)

val GAMES = listOf(
    GameDef("ludo", "Ludo", "matchdays", 15, "points", 0, mapOf("ARYR" to 28, "ARYK" to 27, "NIKK" to 27, "AYUR" to 23)),
    GameDef("pool", "Cutthroat Pool", "frames", 79, "frames", 1, mapOf("ARYR" to 39, "ARYK" to 17, "NIKK" to 23, "AYUR" to 0)),
    GameDef("bingo", "Bingo", "rounds", 8, "rounds", 2, mapOf("ARYR" to 5, "ARYK" to 2, "NIKK" to 1)),
    GameDef("rps", "Rock Paper Scissors", "games", 7, "wins", 3, mapOf("ARYR" to 5, "ARYK" to 1, "NIKK" to 1)),
    GameDef("cricket", "Real Cricket", "matches", 3, "wins", 4, mapOf("ARYR" to 1, "ARYK" to 0, "NIKK" to 2)),
    GameDef("race1", "F1", "races", 9, "races won", 5, mapOf("ARYR" to 4, "ARYK" to 5, "NIKK" to 0)),
    GameDef("among", "Among Us", "impostor wins", 4, "impostor wins", 6, mapOf("ARYR" to 1, "ARYK" to 1, "NIKK" to 1, "AYUR" to 1)),
    GameDef("pfl", "Pen-Fighting League", "seasons", 6, "titles", 7, mapOf("ARYR" to 3, "ARYK" to 0, "NIKK" to 3, "AYUR" to 0), school = true),
    GameDef("handc", "Hand Cricket", "tournaments", 2, "titles", 8, mapOf("ARYR" to 0, "ARYK" to 2, "NIKK" to 0, "AYUR" to 1), school = true),
    GameDef("digit", "Digit War", "season", 1, "titles", 9, mapOf("ARYR" to 1, "ARYK" to 0, "NIKK" to 0, "AYUR" to 0), school = true),
)

private fun GameDef.rank(who: String): Int? {
    val x = v[who] ?: return null
    return v.values.count { it > x } + 1
}

private fun ordinal(n: Int) = when (n) { 1 -> "1st"; 2 -> "2nd"; 3 -> "3rd"; else -> "${n}th" }

@Composable
fun GamesScreen(who: String?, art: Art, onOpen: (String) -> Unit, onWho: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())) {
        Spacer(Modifier.height(28.dp))
        BasicText("GAMES", Modifier.padding(horizontal = 18.dp), style = sans(800, 52.sp, Paper, tracking = (-2).sp, line = 52.sp))
        Spacer(Modifier.height(22.dp))

        // Your record, up front
        if (who == null) {
            BasicText(
                "WHO ARE YOU? →",
                Modifier.padding(horizontal = 18.dp).pointerInput(Unit) { detectTapGestures { onWho() } }.padding(vertical = 8.dp),
                style = sans(700, 12.sp, Orange, tracking = 1.4.sp),
            )
        } else {
            BasicText("YOUR RECORD · $who", Modifier.padding(horizontal = 18.dp), style = sans(700, 12.sp, Orange, tracking = 1.4.sp))
            Spacer(Modifier.height(10.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GAMES.filter { it.v.containsKey(who) }.sortedBy { it.rank(who) }.forEach { g ->
                    Column(
                        Modifier.pointerInput(g.key) { detectTapGestures { onOpen(g.key) } }
                            .background(if (g.rank(who) == 1) Orange else Paper.copy(alpha = 0.1f))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        BasicText(ordinal(g.rank(who)!!), style = sans(800, 22.sp, if (g.rank(who) == 1) Black else Paper, tracking = (-0.6).sp))
                        BasicText(g.name.uppercase(), style = sans(600, 10.sp, if (g.rank(who) == 1) Black else Paper.copy(alpha = 0.8f), tracking = 0.8.sp))
                        BasicText("${g.v[who]} ${g.noun}", style = sans(400, 11.sp, if (g.rank(who) == 1) Black else Paper.copy(alpha = 0.6f)))
                    }
                }
            }
        }
        Spacer(Modifier.height(30.dp))

        // The catalogue: a cup for each player, orange for the leader
        var schoolShown = false
        GAMES.forEach { g ->
            if (g.school && !schoolShown) {
                schoolShown = true
                BasicText("FROM THE SCHOOL DAYS", Modifier.padding(start = 18.dp, top = 14.dp, bottom = 6.dp), style = sans(600, 11.sp, Paper.copy(alpha = 0.55f), tracking = 1.4.sp))
            }
            CatalogueRow(g, who, art, onOpen)
        }
        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun CatalogueRow(g: GameDef, who: String?, art: Art, onOpen: (String) -> Unit) {
    val all = g.v.values
    Column(Modifier.fillMaxWidth().pointerInput(g.key) { detectTapGestures { onOpen(g.key) } }) {
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.18f)))
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BasicText(g.name.uppercase(), style = sans(700, 13.sp, Paper, tracking = 0.6.sp, line = 16.sp))
                Spacer(Modifier.height(4.dp))
                BasicText("${g.total} ${g.unit}", style = sans(400, 12.sp, Paper.copy(alpha = 0.55f)))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ORDER.forEach { n ->
                    val x = g.v[n]
                    Column(Modifier.width(46.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (x == null) Spacer(Modifier.size(28.dp, 42.dp)) else {
                            val better = all.count { it > x }
                            Canvas(Modifier.size(28.dp, 42.dp)) {
                                scale(size.width / 40f, pivot = Offset.Zero) {
                                    when {
                                        x == 0 -> drawPath(art.cups[g.cup], Paper.copy(alpha = 0.3f), style = Stroke(1.4f))
                                        better == 0 -> drawPath(art.cups[g.cup], Orange)
                                        better == 1 -> drawPath(art.cups[g.cup], Paper)
                                        else -> drawPath(art.cups[g.cup], Paper.copy(alpha = 0.35f))
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        BasicText(
                            if (x == null) "·" else "$n $x",
                            style = geo(if (n == who) 700 else 400, 7.sp, if (n == who) Orange else Paper.copy(alpha = 0.7f), tracking = 0.2.sp).copy(textAlign = TextAlign.Center),
                        )
                    }
                }
            }
        }
    }
}

// ───────── one game ─────────

private val POOL_SESSIONS = listOf(
    "8 Nov" to listOf(9, 2, 2, null),
    "9 Nov" to listOf(4, 3, 1, null),
    "10 Nov" to listOf(3, 3, 0, null),
    "10 Nov" to listOf(5, 0, 1, null),
    "20 Nov" to listOf(5, 3, 3, null),
    "29 Nov" to listOf(2, 1, 2, 0),
    "29 Nov" to listOf(5, 3, 7, null),
    "30 Nov" to listOf(6, 2, 7, null),
)

@Composable
fun GameDetail(key: String, who: String?, art: Art, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val g = GAMES.first { it.key == key }
    val ranked = ORDER.filter { g.v.containsKey(it) }.sortedByDescending { g.v[it] }
    val top = g.v.values.max()
    val leaders = ranked.filter { g.v[it] == top }
    Box(Modifier.fillMaxSize().background(Black).pointerInput(Unit) { detectTapGestures { } }) {
        Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(28.dp))
            BasicText(if (g.school) "FROM THE SCHOOL DAYS" else "${g.total} ${g.unit}".uppercase(), Modifier.padding(horizontal = 18.dp), style = sans(600, 12.sp, Orange, tracking = 1.4.sp))
            Spacer(Modifier.height(10.dp))
            BasicText(g.name.uppercase(), Modifier.padding(horizontal = 18.dp), style = sans(800, 44.sp, Paper, tracking = (-1.6).sp, line = 44.sp))
            Spacer(Modifier.height(14.dp))
            val line = if (leaders.size == 1) "${leaders[0]} leads on $top ${g.noun}." else "${leaders.joinToString(" and ")} are level on $top ${g.noun}."
            BasicText(line, Modifier.padding(horizontal = 18.dp), style = sans(400, 15.sp, Paper.copy(alpha = 0.8f), line = 21.sp))
            Spacer(Modifier.height(26.dp))

            // Standings
            val max = top.coerceAtLeast(1)
            ranked.forEachIndexed { i, n ->
                val x = g.v.getValue(n)
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(n, Modifier.width(60.dp), style = sans(if (n == who) 800 else 600, 13.sp, if (n == who) Orange else Paper, tracking = 1.sp))
                    Canvas(Modifier.weight(1f).height(24.dp)) {
                        drawRect(Paper.copy(alpha = 0.1f))
                        drawRect(if (x == top) Orange else Paper, size = Size(size.width * x / max, size.height))
                    }
                    BasicText("$x", Modifier.width(46.dp).padding(start = 10.dp), style = sans(300, 24.sp, Paper, tracking = (-0.8).sp).copy(textAlign = TextAlign.End))
                }
            }
            Spacer(Modifier.height(28.dp))

            when (key) {
                "pool" -> {
                    Column(Modifier.padding(horizontal = 18.dp)) { PullQuote(QUOTES[2], ink = Paper, rule = Orange) }
                    BasicText("EVERY SESSION", Modifier.padding(horizontal = 18.dp), style = sans(700, 12.sp, Paper, tracking = 1.4.sp))
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp)) {
                        Spacer(Modifier.width(60.dp))
                        ORDER.forEach { BasicText(it, Modifier.weight(1f), style = geo(500, 8.sp, Paper.copy(alpha = 0.6f), tracking = 0.4.sp).copy(textAlign = TextAlign.End)) }
                    }
                    POOL_SESSIONS.forEach { (day, vals) ->
                        val best = vals.filterNotNull().max()
                        Spacer(Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(1.dp).background(Paper.copy(alpha = 0.15f)))
                        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            BasicText(day, Modifier.width(60.dp), style = geo(400, 11.sp, Paper.copy(alpha = 0.8f)))
                            vals.forEach { x ->
                                BasicText(
                                    x?.toString() ?: "—",
                                    Modifier.weight(1f),
                                    style = sans(if (x == best) 800 else 300, 18.sp, if (x == best) Orange else Paper.copy(alpha = if (x == null) 0.3f else 1f)).copy(textAlign = TextAlign.End),
                                )
                            }
                        }
                    }
                }
                "ludo" -> Note("Season 01 ran over fifteen matchdays. Wins per player: ARYR 3, NIKK 5, ARYK 4, AYUR 3. Ties are broken by position points, then wins, then total points.")
                "rps" -> {
                    Note("Played once, on 10 November.")
                    listOf(
                        Triple("ARYR", listOf(42, 40, 18), "Five wins from seven, with a best streak of four."),
                        Triple("ARYK", listOf(41, 19, 40), "Rock and scissors almost level. Paper, rarely."),
                        Triple("NIKK", listOf(49, 31, 20), "Rock nearly half the time."),
                    ).forEach { (n, t, s) ->
                        Column(Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
                            BasicText("$n · Rock ${t[0]}% · Paper ${t[1]}% · Scissors ${t[2]}%", style = sans(700, 12.sp, Paper, tracking = 0.4.sp))
                            BasicText(s, style = sans(400, 13.sp, Paper.copy(alpha = 0.7f), line = 18.sp))
                        }
                    }
                }
                "cricket" -> {
                    listOf("NIKK beat ARYR by 10 wickets", "NIKK beat ARYK by 12 runs", "ARYR beat ARYK by 6 runs").forEach {
                        BasicText(it, Modifier.padding(horizontal = 18.dp, vertical = 8.dp), style = sans(400, 15.sp, Paper))
                    }
                }
                "race1" -> Note("Online, at the end of the night on 29 November. ARYK took the last race.")
                "among" -> Note("29 November. Each of the four won once as the impostor.")
                "bingo" -> Note("Played on 7 November. Eight rounds.")
                "handc" -> Note("Two tournaments. ARYK won the first, with AYUR sitting out. The second title is shared between ARYK and AYUR, because the final couldn’t be held.")
                "pfl" -> Note("Six seasons. Only one season’s scores survive, but every winner is remembered. ARYR and NIKK finished level at three each.")
                "digit" -> Note("A single season. ARYR won it.")
            }
            Spacer(Modifier.height(110.dp).navigationBarsPadding())
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}

@Composable
private fun Note(text: String) {
    BasicText(text, Modifier.padding(horizontal = 18.dp, vertical = 6.dp), style = sans(400, 14.sp, Paper.copy(alpha = 0.7f), line = 20.sp))
}
