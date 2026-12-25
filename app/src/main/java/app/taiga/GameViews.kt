package app.taiga

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.ceil
import kotlin.random.Random

private fun join(a: List<String>) = if (a.size < 2) a.firstOrNull() ?: "" else a.dropLast(1).joinToString(", ") + " and " + a.last()

@Composable
private fun Body(text: String, ink: Color, modifier: Modifier = Modifier) {
    BasicText(text, modifier, style = sans(400, 15.sp, ink.copy(alpha = 0.78f), line = 22.sp))
}

@Composable
private fun Chip(text: String, on: Boolean, ink: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.border(1.5.dp, ink).background(if (on) Orange else Color.Transparent)
            .pointerInput(text) { detectTapGestures { onClick() } }.padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) { BasicText(text, style = sans(700, 13.sp, if (on) Black else ink, tracking = 0.4.sp)) }
}

@Composable
private fun Entry(l1: String, l2: String, name: String, text: String, ink: Color = Paper) {
    Column(Modifier.fillMaxWidth().padding(top = 22.dp)) {
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(ink.copy(alpha = 0.25f)))
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth()) {
            Label(l1, ink, Modifier.weight(1f))
            Label(l2, ink)
        }
        BasicText(name, Modifier.padding(top = 8.dp), style = sans(300, 64.sp, ink, tracking = (-2.8).sp, line = 56.sp))
        Spacer(Modifier.height(6.dp))
        Body(text, ink)
    }
}

// ───────── Cutthroat Pool ─────────

@Composable
fun PoolView(season: GameSeason) {
    val official = remember(season.days) { season.days.filter { isOrganisedContest(it) } }
    val friendlyCount = remember(season.days, official) { season.days.size - official.size }
    val pool = remember(official) { official.map { m -> Sess(m.date, ORDER.map { p -> m.scores[p] }) } }
    val ids = official.map { it.id }
    val openDay = LocalOpenDay.current
    if (pool.isEmpty()) {
        Sec(Black) {
            Head("Season", seasonNumber(season.n), Paper)
            Spacer(Modifier.height(12.dp))
            Body(
                if (friendlyCount > 0) "No 3+ player sessions yet. $friendlyCount friendly ${if (friendlyCount == 1) "match" else "matches"} kept out of the race."
                else "Nothing played yet. The table starts level.",
                Paper,
            )
        }
        return
    }
    var at by remember(pool.size) { mutableStateOf<Int?>(null) }
    var trace by remember { mutableStateOf<Int?>(null) }
    val series = ORDER.indices.map { i ->
        var t = 0f
        listOf(0f) + pool.map { t += (it.v[i] ?: 0); t }
    }
    val max = maxOf(1f, series.maxOf { it.last() })
    val u = (at ?: pool.size).coerceIn(0, pool.size)
    val now = ORDER.indices.map { series[it][u] }
    val top = now.max()
    val lead = ORDER.filterIndexed { i, _ -> now[i] == top }
    val hi = trace ?: ORDER.indexOf(lead[0])
    val step = maxOf(5f, ceil(max / 4f / 5f) * 5f)
    val ticks = generateSequence(0f) { it + step }.takeWhile { it <= max }.map { it to it.toInt().toString() }.toList()

    Sec(Black) {
        Label("Season ${seasonNumber(season.n)}", Orange)
        Spacer(Modifier.height(8.dp))
        Head("Cutthroat", "the race", Paper)
        Spacer(Modifier.height(12.dp))
        val friendlyNote = if (friendlyCount > 0) " $friendlyCount friendly ${if (friendlyCount == 1) "match" else "matches"} (< 3 players) excluded." else ""
        Body("Cutthroat is the game for three, and the only one on this list where being ahead makes you the target. ${series.sumOf { it.last().toInt() }} frames across ${pool.size} ${if (pool.size == 1) "session" else "sessions"}.$friendlyNote", Paper)
        Spacer(Modifier.height(22.dp))
        Row(Modifier.fillMaxWidth()) {
            ORDER.forEachIndexed { i, n ->
                Column(Modifier.weight(1f).pointerInput(i) { detectTapGestures { trace = i } }) {
                    BasicText("${now[i].toInt()}", style = sans(300, 54.sp, if (lead.contains(n)) Orange else Paper, tracking = (-2.5).sp, line = 58.sp))
                    BasicText(n, style = sans(if (i == hi) 800 else 600, 12.sp, if (i == hi) Orange else Paper, tracking = 0.6.sp))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        BasicText("Tap a name to trace its line.", style = sans(700, 12.sp, Dim))
        Spacer(Modifier.height(10.dp))
        LineChart(series, hi, u, { 1f - it / max }, ticks)
        Scrubber(u, pool.size) { at = it }
        BasicText(
            if (u == 0) "Before the first frame." else "After session $u, ${dayLabel(pool[u - 1].d).lowercase()}: ${join(lead)} ${if (lead.size > 1) "share the lead." else "leads."}",
            style = sans(400, 14.sp, Paper.copy(alpha = 0.8f), line = 20.sp),
        )
    }
    if (season.n == 1) Sec(Paper) {
        PullQuote(QUOTES[2], ink = Black, rule = Orange)
    }

    // Every session
    val days = pool.map { it.d }.distinct().reversed()
    Sec(Paper) {
        Head("Every", "session", Black, 1)
        Spacer(Modifier.height(18.dp))
        days.forEachIndexed { at, d ->
            val list = pool.filter { it.d == d }
            val tot = ORDER.indices.map { i -> list.sumOf { it.v[i] ?: 0 } }
            val win = ORDER.filterIndexed { i, _ -> tot[i] == tot.max() }
            val sessions = pool.indices.filter { pool[it].d == d }
            val month = d.take(7)
            if (at == 0 || days[at - 1].take(7) != month) MonthBreak(month, pool.count { it.d.take(7) == month })
            Spacer(Modifier.fillMaxWidth().height(2.dp).background(Black))
            Spacer(Modifier.height(10.dp))
            BasicText(dayLabel(d), style = sans(800, 26.sp, Black, tracking = (-0.8).sp))
            Row(Modifier.fillMaxWidth().pointerInput(ids[sessions[0]]) { detectTapGestures { openDay(ids[sessions[0]]) } }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText("MAN OF\nTHE DAY", style = sans(800, 12.sp, Black, tracking = (-0.2).sp, line = 13.sp))
                BasicText(win.joinToString(" & "), Modifier.weight(1f), style = sans(300, 44.sp, Black, tracking = 2.sp).copy(textAlign = TextAlign.End), maxLines = 1)
            }
            list.forEachIndexed { k, s ->
                val best = s.v.filterNotNull().maxOrNull() ?: 0
                Spacer(Modifier.fillMaxWidth().height(1.dp).background(Black.copy(alpha = 0.2f)))
                val id = ids[sessions[k]]
                Row(Modifier.fillMaxWidth().pointerInput(id) { detectTapGestures { openDay(id) } }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText("NO. ${k + 1}", Modifier.width(46.dp), style = sans(400, 12.sp, Black))
                    s.v.forEachIndexed { i, x ->
                        val w = x != null && x == best && best > 0
                        Column(Modifier.weight(1f)) {
                            BasicText(x?.toString() ?: "–", style = sans(800, 26.sp, if (w) Orange else if (x == null) Black.copy(alpha = 0.35f) else Black, tracking = (-0.8).sp))
                            BasicText(ORDER[i], style = sans(800, 9.sp, if (w) Orange else Black.copy(alpha = if (x == null) 0.4f else 1f), tracking = 0.4.sp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
        }
    }

    // By the numbers
    Sec(Black) {
        Head("By the", "numbers", Paper, 1)
        Spacer(Modifier.height(16.dp))
        val dayWins = ORDER.map { n -> days.count { d ->
            val list = pool.filter { it.d == d }
            val tot = ORDER.indices.map { i -> list.sumOf { it.v[i] ?: 0 } }
            tot[ORDER.indexOf(n)] == tot.max()
        } }
        val rows = listOf(
            "Frames" to ORDER.indices.map { i -> pool.sumOf { it.v[i] ?: 0 }.toString() },
            "Best session" to ORDER.indices.map { i -> (pool.mapNotNull { it.v[i] }.maxOrNull() ?: 0).toString() },
            "Per session" to ORDER.indices.map { i -> val p = pool.mapNotNull { it.v[i] }; if (p.isEmpty()) "–" else "%.1f".format(p.sum().toFloat() / p.size) },
            "Days won" to dayWins.map { it.toString() },
            "Sat out" to ORDER.indices.map { i -> pool.count { it.v[i] == null }.toString() },
        )
        StatTable(ORDER, rows, Paper)
    }
}

/** Where one month gives way to the next in the list of sessions: its name, on its side. */
@Composable
private fun MonthBreak(month: String, count: Int) {
    val name = MONTH_NAMES.getOrElse((month.drop(5).toIntOrNull() ?: 1) - 1) { month }
    Row(Modifier.fillMaxWidth().padding(bottom = 18.dp), verticalAlignment = Alignment.Bottom) {
        Box(Modifier.background(Orange).padding(horizontal = 6.dp, vertical = 10.dp)) {
            SidewaysText(name, sans(900, 34.sp, Black, tracking = (-1).sp))
        }
        Spacer(Modifier.width(10.dp))
        BasicText("${month.take(4)}\n$count ${if (count == 1) "SESSION" else "SESSIONS"}", style = sans(800, 11.sp, Black, tracking = 0.8.sp, line = 15.sp))
    }
}

private val MONTH_NAMES = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")

@Composable
fun StatTable(cols: List<String>, rows: List<Pair<String, List<String>>>, ink: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Spacer(Modifier.width(96.dp))
        cols.forEach { BasicText(it, Modifier.weight(1f), style = sans(700, 10.sp, ink.copy(alpha = 0.6f), tracking = 0.6.sp).copy(textAlign = TextAlign.End)) }
    }
    rows.forEach { (l, vs) ->
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(ink.copy(alpha = 0.2f)))
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(l.uppercase(), Modifier.width(96.dp), style = sans(700, 11.sp, ink, tracking = 0.4.sp))
            val nums = vs.mapNotNull { it.toFloatOrNull() }
            vs.forEach { v ->
                val f = v.toFloatOrNull()
                val top = f != null && when (l) {
                    "Avg finish" -> f == nums.min()
                    "Last place", "Sat out" -> false
                    else -> f == nums.max()
                }
                BasicText(v, Modifier.weight(1f), style = sans(if (top) 800 else 300, 24.sp, if (top) (if (ink == Black) Paper else Orange) else ink, tracking = (-0.8).sp).copy(textAlign = TextAlign.End))
            }
        }
    }
}

// ───────── Ludo ─────────

@Composable
fun LudoView(who: String?, season: GameSeason, onPlay: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val first = season.n == 1
    // Season 01 is the built-in record; later ones start from nothing
    val ludo = remember(season.days) {
        if (first) loadLudo(ctx)
        else liveLudo(Ludo(emptyList(), STAND.associateWith { emptyList<Int>() }, STAND.associateWith { emptyList<Int>() }), season.days.filter { isOrganisedContest(it) })
    }
    val ids = if (first) season.days.map { it.id } else season.days.filter { it.order.size >= 2 }.map { it.id }
    val openDay = LocalOpenDay.current
    if (ludo.md.isEmpty()) {
        Sec(Black) {
            Head("Season", seasonNumber(season.n), Paper)
            Spacer(Modifier.height(12.dp))
            if (onPlay != null) {
                PlayLudoAction(onPlay)
                Spacer(Modifier.height(14.dp))
            }
            Body("No matchdays yet. Everyone is on nought.", Paper)
        }
        return
    }
    var sel by remember { mutableStateOf(if (who != null && who in STAND) who else "ARYR") }
    val hi = STAND.indexOf(sel)
    var at by remember(ludo.md.size) { mutableStateOf(ludo.md.size - 1) }
    val maxMd = maxOf(0, ludo.md.size - 1)
    val pts = STAND.associateWith { ludo.cum.getValue(it)[at] }
    val topN = ludo.md[at].overall[0]
    val maxPts = maxOf(8f, ludo.cum.values.flatten().maxOrNull()?.toFloat() ?: 8f)
    Sec(Black) {
        Head("Season", seasonNumber(season.n), Paper)
        Spacer(Modifier.height(12.dp))
        if (onPlay != null) {
            PlayLudoAction(onPlay)
            Spacer(Modifier.height(14.dp))
        }
        Body("${ludo.md.size} ${if (ludo.md.size == 1) "matchday" else "matchdays"} on the board. ARYR ${pts["ARYR"]}, NIKK ${pts["NIKK"]}, ARYK ${pts["ARYK"]}, AYUR ${pts["AYUR"]}.", Paper)
        Spacer(Modifier.height(22.dp))
        Row(Modifier.fillMaxWidth()) {
            STAND.forEachIndexed { i, n ->
                Column(Modifier.weight(1f)) {
                    BasicText("${pts[n]}", style = sans(300, 54.sp, if (n == topN) Orange else Paper, tracking = (-2.5).sp, line = 58.sp))
                    BasicText(n, style = sans(600, 12.sp, Paper, tracking = 0.6.sp))
                }
            }
        }
        Spacer(Modifier.height(22.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            STAND.forEach { n -> Chip(n, n == sel, Paper, { sel = n }, Modifier.weight(1f)) }
        }
        Spacer(Modifier.height(22.dp))
        Label("Overall position, after each matchday", Dim)
        Spacer(Modifier.height(6.dp))
        LineChart(
            STAND.map { n -> ludo.md.map { (it.overall.indexOf(n) + 1).toFloat() } }, hi, at,
            { (it - 1f) / 3f }, listOf(1f, 2f, 3f, 4f).map { it to it.toInt().toString() },
        )
        Spacer(Modifier.height(18.dp))
        Label("Points, matchday by matchday", Dim)
        Spacer(Modifier.height(6.dp))
        LineChart(
            STAND.map { n -> ludo.cum.getValue(n).map { it.toFloat() } }, hi, at,
            { 1f - it / maxPts }, listOf(0f, 10f, 20f, maxPts).filter { it <= maxPts }.distinct().map { it to it.toInt().toString() },
        )
        Scrubber(at, maxMd) { at = it }
        val md = ludo.md[at]
        BasicText(
            "Matchday ${at + 1}, ${md.whenS}: ${md.order[0]} takes the day. ${md.overall[0]} leads overall.",
            style = sans(400, 14.sp, Paper.copy(alpha = 0.8f), line = 20.sp),
        )
        Spacer(Modifier.height(22.dp))
        Label("Where each of them finished, matchday by matchday", Dim)
        Spacer(Modifier.height(10.dp))
        STAND.forEach { n ->
            val r = ludo.res.getValue(n)
            val counts = (1..4).map { p -> r.count { it == p } }
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText(n, Modifier.width(56.dp), style = sans(if (n == sel) 800 else 600, 12.sp, if (n == sel) Orange else Paper, tracking = 0.6.sp))
                Row(Modifier.weight(1f).height(26.dp)) {
                    counts.forEachIndexed { k, c ->
                        if (c > 0) Box(
                            Modifier.weight(c.toFloat()).height(26.dp)
                                .background(listOf(Orange, Paper, Dim, Color(0xFF2B2B27))[k]),
                            contentAlignment = Alignment.Center,
                        ) { BasicText("$c", style = sans(800, 12.sp, if (k == 0 || k == 1) Black else Paper)) }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.padding(start = 56.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            listOf("1st" to Orange, "2nd" to Paper, "3rd" to Dim, "4th" to Color(0xFF2B2B27)).forEach { (t, c) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.size(10.dp).background(c)); Spacer(Modifier.width(5.dp))
                    BasicText(t, style = sans(700, 10.sp, Paper.copy(alpha = 0.7f)))
                }
            }
        }
    }

    Sec(Paper) {
        Head(numWord(ludo.md.size), if (ludo.md.size == 1) "day" else "days", Black, 1)
        Spacer(Modifier.height(14.dp))
        ludo.md.indices.reversed().forEach { i ->
            val m = ludo.md[i]
            Column(Modifier.fillMaxWidth().pointerInput(ids[i]) { detectTapGestures { openDay(ids[i]) } }) {
                Spacer(Modifier.fillMaxWidth().height(1.dp).background(Black.copy(alpha = 0.25f)))
                Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText("${i + 1}", Modifier.width(40.dp), style = sans(800, 24.sp, Black, tracking = (-0.8).sp))
                    Column(Modifier.weight(1f)) {
                        BasicText(m.t, style = sans(700, 16.sp, Black, tracking = (-0.2).sp, line = 19.sp))
                        BasicText(m.whenS, style = geo(400, 10.sp, Black.copy(alpha = 0.55f), tracking = 0.2.sp))
                    }
                    BasicText(m.order[0], style = sans(800, 13.sp, Orange, tracking = 0.6.sp))
                }
            }
        }
    }

    Sec(Orange) {
        Head("By the", "numbers", Black, 1)
        Spacer(Modifier.height(16.dp))
        val rows = listOf(
            "Wins" to STAND.map { n -> ludo.res.getValue(n).count { it == 1 }.toString() },
            "Avg finish" to STAND.map { n -> "%.1f".format(ludo.res.getValue(n).average()) },
            "Led overall" to STAND.map { n -> ludo.md.count { it.overall[0] == n }.toString() },
            "Last place" to STAND.map { n -> ludo.res.getValue(n).count { it == 4 }.toString() },
        )
        StatTable(STAND, rows, Black)
    }
}

@Composable
private fun PlayLudoAction(onPlay: () -> Unit) {
    Box(Modifier.fillMaxWidth().background(Orange).press("play-ludo", onPlay).padding(horizontal = 16.dp, vertical = 13.dp)) {
        BasicText("PLAY LUDO", style = sans(800, 12.sp, Black, tracking = 0.8.sp))
    }
}

// ───────── F1, Among Us ─────────

@Composable
fun F1View(matches: List<LoggedMatch> = emptyList()) {
    val extra = remember(matches) { matches.filter { it.game == "race1" } }
    val totals = remember(extra) {
        val base = mutableMapOf("ARYK" to 5, "ARYR" to 4, "NIKK" to 0)
        extra.forEach { m -> m.scores.forEach { (p, v) -> base[p] = (base[p] ?: 0) + v } }
        base.entries.sortedByDescending { it.value }.map { it.key to it.value }
    }
    val topW = maxOf(1, totals.maxOfOrNull { it.second } ?: 5)
    Sec(Black) {
        Head("29", "November", Paper)
        Spacer(Modifier.height(24.dp))
        totals.forEach { (n, w) ->
            val g = rememberGrow(w / topW.toFloat())
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                BasicText(n, Modifier.weight(1f), style = sans(700, 14.sp, Paper, tracking = 0.6.sp))
                BasicText("$w", style = sans(300, 56.sp, if (w == topW) Orange else Paper, tracking = (-2.5).sp, line = 58.sp))
            }
            Canvas(Modifier.fillMaxWidth().height(20.dp)) {
                drawLine(Color(0xFF2B2B27), Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.dp.toPx())
                val x = (size.width - 16.dp.toPx()) * g
                drawLine(if (w == topW) Orange else Paper, Offset(0f, size.height / 2), Offset(x, size.height / 2), 6.dp.toPx())
                val p = Path().apply { moveTo(x, 2.dp.toPx()); lineTo(x + 16.dp.toPx(), size.height / 2); lineTo(x, size.height - 2.dp.toPx()); close() }
                drawPath(p, if (w == topW) Orange else Paper)
            }
            Spacer(Modifier.height(18.dp))
        }
        Body("Nine races, three drivers. ARYK took five of them, ARYR four, and NIKK finished on a zero that this page will not dwell on.", Paper)
        Spacer(Modifier.height(12.dp))
        Body("The last race decided the night, five to four, and it went to ARYK.", Paper)
    }
}

@Composable
fun AmongView(matches: List<LoggedMatch> = emptyList()) {
    val extra = remember(matches) { matches.filter { it.game == "among" } }
    val counts = remember(extra) {
        ORDER.associateWith { p -> 1 + extra.sumOf { it.scores[p] ?: 0 } }
    }
    Sec(Black) {
        Head("29", "November", Paper)
        Spacer(Modifier.height(28.dp))
        Row(Modifier.fillMaxWidth()) {
            ORDER.forEachIndexed { i, n ->
                val a = remember { Animatable(0f) }
                LaunchedEffect(Unit) { delay(i * 120L); a.animateTo(1f, tween(500)) }
                Column(Modifier.weight(1f).graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 30.dp.toPx() }) {
                    BasicText("${counts[n] ?: 1}", style = sans(300, 80.sp, Orange, tracking = (-4).sp, line = 80.sp))
                    BasicText(n, style = sans(700, 12.sp, Paper, tracking = 0.6.sp))
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        Body("Four players and four impostor wins, one for each of them. It is the fairest scoreline in the app, and the least trustworthy.", Paper)
        Spacer(Modifier.height(12.dp))
        Body("The rest of the night — the votes, the accusations, who was wrongly ejected — went unrecorded, as the best nights tend to.", Paper)
    }
}

// ───────── Rock Paper Scissors ─────────

private val THROWS = mapOf("ARYR" to listOf(42, 40, 18), "ARYK" to listOf(41, 19, 40), "NIKK" to listOf(49, 31, 20))
private val RNOTE = mapOf(
    "ARYR" to "Five wins from seven, with a best streak of four.",
    "ARYK" to "Rock and scissors almost level. Paper, rarely.",
    "NIKK" to "Rock nearly half the time.",
)
private val HANDS = listOf("Rock", "Paper", "Scissors")
private val RPS_GLYPH = listOf("zero", "stop", "victory")

@Composable
fun RpsView() {
    var foe by remember { mutableStateOf("ARYR") }
    var you by remember { mutableStateOf(0) }
    var him by remember { mutableStateOf(0) }
    var out by remember { mutableStateOf("") }
    var last by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    Sec(Black) {
        Head("10", "November", Paper)
        Spacer(Modifier.height(22.dp))
        Row(Modifier.fillMaxWidth()) {
            listOf("ARYR" to 5, "ARYK" to 1, "NIKK" to 1).forEach { (n, w) ->
                Column(Modifier.weight(1f)) {
                    BasicText("$w", style = sans(300, 80.sp, if (w == 5) Orange else Paper, tracking = (-4).sp, line = 80.sp))
                    BasicText(n, style = sans(700, 12.sp, if (w == 5) Orange else Paper, tracking = 0.6.sp))
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Body("Seven games on 10 November: five to ARYR, one to ARYK, one to NIKK. There is no skill in rock, paper, scissors, which is not the same as no habits. What each of them reached for, and how often, is below.", Paper)
    }
    Sec(Paper) {
        Head("How they", "throw", Black)
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            THROWS.keys.forEach { n -> Chip(n, n == foe, Black, { foe = n; you = 0; him = 0; out = ""; last = null }, Modifier.weight(1f)) }
        }
        Spacer(Modifier.height(18.dp))
        val v = THROWS.getValue(foe)
        HANDS.forEachIndexed { i, h ->
            val g = rememberGrow(v[i] / v.max().toFloat())
            Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(40.dp).height(30.dp), contentAlignment = Alignment.BottomStart) { Hand(RPS_GLYPH[i], 30.dp, Black) }
                BasicText(h.uppercase(), Modifier.width(80.dp), style = sans(700, 12.sp, Black, tracking = 0.6.sp))
                Canvas(Modifier.weight(1f).height(22.dp)) { drawRect(Orange, size = Size(size.width * g, size.height)) }
                BasicText("${v[i]}%", Modifier.width(62.dp), style = sans(800, 24.sp, Black, tracking = (-0.8).sp).copy(textAlign = TextAlign.End))
            }
        }
        Spacer(Modifier.height(10.dp))
        Body(RNOTE.getValue(foe), Black)
    }
    Sec(Orange) {
        Head("Play the", "odds", Black)
        Spacer(Modifier.height(10.dp))
        Body("Pick one. The reply is drawn from $foe’s throw percentages.", Black)
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HANDS.forEachIndexed { mine, h ->
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(22.dp)).background(Black)
                        .pointerInput(mine, foe) {
                            detectTapGestures {
                                val t = THROWS.getValue(foe)
                                var x = Random.nextFloat() * t.sum()
                                var k = 0
                                while (k < 2 && (x - t[k]) > 0) { x -= t[k]; k++ }
                                val r = (mine - k + 3) % 3
                                if (r == 1) you++
                                if (r == 2) him++
                                last = mine to k
                                out = (if (r == 0) "Level." else if (r == 1) "You take it." else "$foe takes it.") + " You $you, $foe $him."
                            }
                        }
                        .padding(vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.height(64.dp), contentAlignment = Alignment.BottomCenter) { Hand(RPS_GLYPH[mine], 64.dp, Orange) }
                    Spacer(Modifier.height(10.dp))
                    BasicText(h.uppercase(), style = sans(700, 11.sp, Paper, tracking = 1.sp))
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        last?.let { (m, k) ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
                Hand(RPS_GLYPH[m], 84.dp, Black)
                BasicText("VS", Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp), style = sans(800, 18.sp, Black, tracking = 1.sp))
                Hand(RPS_GLYPH[k], 84.dp, Paper)
            }
            Spacer(Modifier.height(12.dp))
        }
        BasicText(out, style = sans(700, 15.sp, Black, line = 20.sp))
    }
}

// ───────── Bingo ─────────

private val CARD = listOf(9, 18, 40, 54, 68, 7, 19, 44, 51, 69, 2, 16, 0, 56, 74, 13, 28, 36, 48, 70, 10, 17, 32, 60, 66)
private val MARKED = listOf(3, 5, 6, 7, 10, 11, 17, 23)
private val LINE = listOf(20, 16, 12, 8, 4)
private val BROUNDS = listOf(0, 1, 2, 1, 1, 2, 1, 1)
private val BNAMES = listOf("NIKK", "ARYR", "ARYK")

@Composable
fun BingoView(matches: List<LoggedMatch> = emptyList()) {
    val extra = remember(matches) { matches.filter { it.game == "bingo" } }
    val totals = remember(extra) {
        BNAMES.mapIndexed { k, name ->
            BROUNDS.count { it == k } + extra.sumOf { it.scores[name] ?: 0 }
        }
    }
    Sec(Black) {
        Head("7", "November", Paper)
        Spacer(Modifier.height(10.dp))
        Body("Bingo asks for no skill and a great deal of attention. Eight rounds on 7 November, five of them ARYR’s, two ARYK’s and one NIKK’s. Below is the card that closed the last round.", Paper)
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth()) {
            "BINGO".forEach { BasicText("$it", Modifier.weight(1f), style = sans(800, 14.sp, Orange, tracking = 1.sp).copy(textAlign = TextAlign.Center)) }
        }
        Spacer(Modifier.height(6.dp))
        for (r in 0 until 5) {
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (c in 0 until 5) {
                    val i = r * 5 + c
                    BingoCell(CARD[i], if (i in LINE) 2 else if (i in MARKED) 1 else 0, LINE.indexOf(i), Modifier.weight(1f))
                }
            }
        }
    }
    Sec(Paper) {
        Head("Round by", "round", Black, 1)
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Spacer(Modifier.width(40.dp))
            BNAMES.forEach { BasicText(it, Modifier.weight(1f), style = sans(800, 12.sp, Black, tracking = 0.6.sp).copy(textAlign = TextAlign.Center)) }
        }
        BROUNDS.forEachIndexed { i, w ->
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(Black.copy(alpha = 0.2f)))
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText("${i + 1}", Modifier.width(40.dp), style = sans(400, 14.sp, Black))
                BNAMES.indices.forEach { k ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        if (k == w) Box(Modifier.size(30.dp).background(Orange), contentAlignment = Alignment.Center) { BasicText("W", style = sans(800, 14.sp, Black)) }
                        else BasicText("L", style = sans(600, 14.sp, Black.copy(alpha = 0.3f)))
                    }
                }
            }
        }
        Spacer(Modifier.fillMaxWidth().height(2.dp).background(Black))
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Spacer(Modifier.width(40.dp))
            BNAMES.indices.forEach { k ->
                val maxB = totals.maxOrNull() ?: 0
                BasicText("${totals[k]}", Modifier.weight(1f), style = sans(300, 56.sp, if (totals[k] == maxB) Orange else Black, tracking = (-2.5).sp, line = 60.sp).copy(textAlign = TextAlign.Center))
            }
        }
    }
}

@Composable
private fun BingoCell(n: Int, state: Int, order: Int, modifier: Modifier) {
    val a = remember { Animatable(if (state == 2) 0f else 1f) }
    LaunchedEffect(Unit) { if (state == 2) { delay(300L + order * 160L); a.animateTo(1f, tween(380)) } }
    val bg = if (state == 2) Orange.copy(alpha = a.value) else if (state == 1) Paper.copy(alpha = 0.18f) else Color.Transparent
    Box(
        modifier.aspectRatio(1f).background(bg).then(if (state == 0 || (state == 2 && a.value < 1f)) Modifier.border(1.dp, Color(0xFF2B2B27)) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            if (n == 0) "FREE" else "$n",
            style = sans(if (state == 0) 400 else 800, if (n == 0) 10.sp else 18.sp, if (state == 2 && a.value > .5f) Black else if (state == 0) Paper.copy(alpha = 0.55f) else Paper, tracking = (-0.3).sp),
        )
    }
}

// ───────── Real Cricket ─────────

private class Match(val a: String, val b: String, val w: String, val m: Int, val unit: String)
private val MATCHES = listOf(Match("NIKK", "ARYR", "NIKK", 10, "wickets"), Match("NIKK", "ARYK", "NIKK", 12, "runs"), Match("ARYK", "ARYR", "ARYR", 6, "runs"))

@Composable
fun CricketView(matches: List<LoggedMatch> = emptyList()) {
    val allMatches = remember(matches) {
        val extra = matches.filter { it.game == "cricket" }.map { m ->
            val keys = m.scores.keys.toList()
            val a = keys.getOrElse(0) { m.winner }
            val b = keys.getOrElse(1) { "" }
            val num = Regex("\\d+").find(m.margin)?.value?.toIntOrNull() ?: 1
            val unit = m.margin.replace(Regex("\\d+"), "").trim().ifBlank { "win" }
            Match(a, b, m.winner, num, unit)
        }
        MATCHES + extra
    }
    Sec(Black) {
        Head("Real", "Cricket", Paper)
        Spacer(Modifier.height(12.dp))
        Body("Three matches on the phone among three players, so the table was a closed circle. NIKK beat both of them, ARYR beat ARYK by six runs, and ARYK lost twice by margins small enough to count.", Paper)
        Spacer(Modifier.height(18.dp))
        allMatches.forEach { m ->
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.25f)))
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    BasicText("${m.w} WON", style = sans(800, 20.sp, Paper, tracking = (-0.4).sp))
                    BasicText("${m.a} vs ${m.b}", style = sans(400, 14.sp, Paper.copy(alpha = 0.6f)))
                }
                Column(horizontalAlignment = Alignment.End) {
                    BasicText("${m.m}", style = sans(300, 56.sp, Orange, tracking = (-2.5).sp, line = 58.sp))
                    BasicText(m.unit.uppercase(), style = sans(700, 10.sp, Paper, tracking = 0.8.sp))
                }
            }
        }
    }
    Sec(Paper) {
        Head("The", "table", Black, 1)
        Spacer(Modifier.height(14.dp))
        ORDER.mapNotNull { n ->
            val p = allMatches.count { it.a == n || it.b == n }
            if (p == 0) null else Triple(n, allMatches.count { it.w == n }, p)
        }.sortedByDescending { it.second }.forEach { (n, w, p) ->
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(Black.copy(alpha = 0.25f)))
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText(n, Modifier.weight(1f), style = sans(800, 22.sp, Black, tracking = (-0.4).sp))
                BasicText("$w won, ${p - w} lost", style = sans(400, 15.sp, Black.copy(alpha = 0.7f)))
            }
        }
    }
}

// ───────── School days ─────────

private class Season(val n: Int, val fmt: String, val who: String, val text: String)
private val PFL = listOf(
    Season(1, "Double round robin", "NIKK", "He and ARYR had practised together from the start. NIKK won the first final, and nobody looked surprised."),
    Season(2, "Double round robin", "ARYR", "NIKK walked into the final without his Parker. ARYR took it 3–2, the first time anyone had beaten him."),
    Season(3, "Double round robin", "NIKK", "The Parker came back. So did the title."),
    Season(4, "Double round robin", "ARYR", "ARYK denied NIKK the ticket to the final, the first one without him. In doing so, he managed to briefly threaten the PFL duopoly. It reasserted itself right after, and ARYR finished the job."),
    Season(5, "Single round robin", "ARYR", "Season 5’s unorthodox rules changed the flavour of the league: favourite pens banned, one Linc Glycer each. At any point in time, it was simply impossible to pick a favourite for the win. ARYR again, and for the first time someone else led."),
    Season(6, "Playoffs", "NIKK", "Old rules. ARYR beat him in Qualifier 1. NIKK came back past AYUR, then won the final 3–2."),
)
private val ARMS = listOf(
    Triple("Trimax", "ARYK", "The heaviest in the league. Very hard to shift."),
    Triple("Writometer", "ARYR, ARYK", "The long refill steadies its spin."),
    Triple("Parker", "NIKK", "Slides through a defence more than it smashes it."),
    Triple("Agni Amest", "NIKK", "So thin that a heavy pen hits it badly."),
    Triple("Win", "ARYR", "Spun in defence to knock bigger pens aside."),
    Triple("Luxor clicker", "ARYR", "His answer to the feel of the steel ones."),
    Triple("Rorito FantaFlo", "ARYR", "Sold as LiquiFlo when he started with it. For quick shots from the edge."),
    Triple("Butterflow", "AYUR", "Light and smooth. All hand speed."),
    Triple("Linc Glycer", "Everyone", "The standard issue. Nothing to hide behind."),
)

@Composable
fun PflView() {
    Sec(Black) {
        Head("Three", "each", Paper, 1)
        Spacer(Modifier.height(12.dp))
        Body("The Pen-Fighting League ran for six seasons, on school desks. Two names took every title.", Paper)
        PFL.forEach { Entry("Season ${it.n}", it.fmt, it.who, it.text) }
    }
    SeasonSix()
    Sec(Paper) {
        Head("House", "rules", Black, 1)
        Spacer(Modifier.height(18.dp))
        PenDiagram()
    }
    Sec(Orange) {
        Head("The", "armoury", Black, 1)
        Spacer(Modifier.height(14.dp))
        ARMS.forEach { (pen, who, note) ->
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(Black.copy(alpha = 0.3f)))
            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    BasicText(pen, Modifier.weight(1f), style = sans(800, 18.sp, Black, tracking = (-0.3).sp))
                    BasicText(who.uppercase(), style = sans(700, 11.sp, Black, tracking = 0.8.sp))
                }
                BasicText(note, style = sans(400, 14.sp, Black.copy(alpha = 0.78f), line = 19.sp))
            }
        }
    }
}

@Composable
fun HandView() {
    Sec(Paper) {
        Head("Six", "throws", Black)
        Spacer(Modifier.height(14.dp))
        Body("Hand cricket needs nothing but a right hand. On every ball the batter and the bowler throw a number together, from one finger to five, and the thumb on its own is a six. Match the bowler and you are out. Otherwise the number goes on the board.", Black)
        Spacer(Modifier.height(26.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
            listOf("one_us_china", "two_us_china", "three_us_china", "four_europe", "five_europe", "one_europe").forEachIndexed { i, g ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.height(56.dp), contentAlignment = Alignment.BottomCenter) { Hand(g, 56.dp, Black) }
                    Spacer(Modifier.height(8.dp))
                    BasicText("${i + 1}", style = sans(300, 38.sp, if (i == 5) Orange else Black, tracking = (-1.5).sp, line = 38.sp))
                }
            }
        }
        Spacer(Modifier.height(22.dp))
        Body("A four can be thrown with the thumb folded in or the little finger tucked away. Neither is a mistake. It is a choice, and the hand across from you is watching for it.", Black)
    }
    Sec(Black) {
        Head("The final", "never came", Paper)
        Entry("Season 1", "Champion", "ARYK", "ARYK became the first to qualify for the final of the very first Hand cricket league on league-phase merit alone. NIKK and ARYR, finishing second and third in that order, had to face each other in a qualifier for the second ticket. ARYR saw the green and the red in quick succession: he won the qualifier, then lost the final as ARYK took the maiden title. AYUR sat it out.")
        Entry("Season 2", "Shared", "ARYK & AYUR", "AYUR ran well ahead of the field. Having missed Season 1, his hand was new to everyone and nobody had an answer ready. The final could not be held, so two names went on it.")
        val liveTours = handTourSeasons(LocalHandTours.current)
        liveTours.forEach { s ->
            val champ = championsOf(s).joinToString(" & ").ifBlank { "—" }
            Entry("Season ${s.n}", "Champion", champ, "Completed online tournament counted automatically from the live bracket.")
        }
    }
}

@Composable
fun DotsBoxesView(games: List<DbGame>) {
    val done = games.filter { it.status == "done" }.sortedByDescending { it.updatedAt }
    val active = games.count { it.status == "active" }
    Sec(Paper) {
        Head("Dots &", "boxes", Black)
        Spacer(Modifier.height(14.dp))
        Body("Close the fourth side of a square to claim it and play again. Matches with three or more members count toward the Games row; two-player games are logged here as friendlies.", Black)
        Spacer(Modifier.height(18.dp))
        val meta = when {
            done.isEmpty() && active == 0 -> "No matches played yet."
            active > 0 -> "${done.size} finished · $active in progress."
            else -> "${done.size} finished."
        }
        BasicText(meta, style = sans(700, 12.sp, Orange, tracking = 0.4.sp))
    }
    Sec(Black) {
        Head("Completed", "matches", Paper)
        if (done.isEmpty()) {
            Spacer(Modifier.height(12.dp))
            Body("Finished matches will appear here automatically.", Paper.copy(alpha = 0.6f))
        } else {
            done.forEachIndexed { idx, g ->
                val winners = g.winners()
                val title = if (winners.size == 1) winners.first() else if (winners.size > 1) winners.joinToString(" & ") else "—"
                val role = when {
                    g.players.size < 3 -> "Friendly · ${g.size}×${g.size}"
                    winners.size > 1 -> "Tied · ${g.size}×${g.size}"
                    else -> "Winner · ${g.size}×${g.size}"
                }
                val scores = g.scores()
                val line = g.players.sortedByDescending { scores[it] ?: 0 }.joinToString(" · ") { p -> "$p ${scores[p] ?: 0}" }
                Entry("Match ${done.size - idx}", role, title, line)
            }
        }
    }
}

@Composable
fun DigitView() {
    Sec(Orange) {
        Head("One", "thumb", Black)
        Spacer(Modifier.height(14.dp))
        Body("Thumb fighting, which the group calls digit war, is a duel conducted with a single digit. Hands locked, thumbs bowing to each other in turn, and then the strike: pin the other thumb down and hold it. Everything else about you is a spectator.", Black)
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(190.dp), contentAlignment = Alignment.BottomEnd) { Hand("one_europe", 190.dp, Black) }
    }
    Sec(Black) {
        Head("Season", "one", Paper)
        Entry("Season 1", "Champion", "ARYR", "One season has been played, and ARYR won it. It is a short list, and he is the whole of it.")
    }
}

// ───────── Duel Series: Call of Duty Mobile, one against one ─────────

private class Fx(val md: String, val date: String, val map: String, val win: String, val score: String, val halves: String, val tag: String = "")

private val DUEL = listOf(
    Fx("1", "17 Aug 2024", "", "ARYK", "2–0", "5–1 · 5–1"),
    Fx("1", "17 Aug 2024", "", "ARYK", "2–0", "5–1 · 5–1"),
    Fx("1", "17 Aug 2024", "", "ARYK", "2–0", "5–2 · 5–4"),
    Fx("2", "19 Aug 2024", "", "ARYR", "2–1", "5–4 · 4–5 · 5–4"),
    Fx("2", "19 Aug 2024", "", "ARYK", "2–1", "5–3 · 3–5 · 5–4"),
    Fx("2", "19 Aug 2024", "", "ARYR", "1–0", "25–18"),
    Fx("3", "", "Killhouse", "ARYR", "2–0", "5–4 · 5–1", "pistol round"),
    Fx("3", "", "Killhouse", "ARYR", "2–0", "5–3 · 5–1", "sniper round"),
    Fx("3", "", "Shipment", "ARYR", "1–0", "8–1"),
    Fx("4", "", "Shipment", "ARYR", "1–0", "30–17"),
    Fx("5", "29 Aug 2024", "Killhouse", "ARYR", "3–0", "5–0 · 5–2 · 5–0", "SMG and shotgun rounds"),
)

private val NUMW = listOf("Zero", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen", "Seventeen", "Eighteen", "Nineteen", "Twenty")
private fun numWord(n: Int) = NUMW.getOrNull(n) ?: n.toString()

@Composable
fun DuelView(matches: List<LoggedMatch> = emptyList()) {
    val allDuel = remember(matches) {
        val extra = matches.filter { it.game == "duel" }.map { m ->
            Fx("+", m.date, m.title, m.winner, m.margin.ifBlank { "1–0" }, m.notes)
        }
        DUEL + extra
    }
    Sec(Orange) {
        val aryrWins = allDuel.count { it.win == "ARYR" }
        val arykWins = allDuel.count { it.win == "ARYK" }
        Head(numWord(aryrWins), "to ${numWord(arykWins).lowercase()}", Black)
        Spacer(Modifier.height(12.dp))
        Body("Call of Duty Mobile, one against one: ARYR against ARYK, five matchdays of Stage 1 in August 2024, on Killhouse and Shipment. Eleven fixtures survive in the record, and ARYR won seven of them.", Black)
        Spacer(Modifier.height(12.dp))
        Body("ARYK took the first matchday clean: three fixtures, three 2–0 wins. After that he won one more. ARYR took the other seven.", Black)
    }
    Sec(Black) {
        Head("Fixture", "by fixture", Paper)
        Spacer(Modifier.height(8.dp))
        allDuel.forEach { f ->
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.25f)))
            Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    BasicText(
                        listOf("MATCHDAY ${f.md}", f.date.ifBlank { null }).filterNotNull().joinToString(" · ").uppercase(),
                        style = sans(700, 11.sp, Orange, tracking = 1.sp),
                    )
                    Spacer(Modifier.height(4.dp))
                    BasicText(f.win, style = sans(800, 22.sp, Paper, tracking = (-0.5).sp))
                    BasicText(
                        listOf(f.map.ifBlank { null }, f.tag.ifBlank { null }, f.halves).filterNotNull().joinToString(" · "),
                        style = sans(400, 12.sp, Paper.copy(alpha = 0.65f), line = 16.sp),
                    )
                }
                BasicText(f.score, style = sans(300, 40.sp, Paper, tracking = (-1.5).sp, line = 40.sp))
            }
        }
        Spacer(Modifier.height(14.dp))
        Body("The record is as complete as the screenshots. Matchdays 3 and 4 were never dated.", Paper.copy(alpha = 0.7f))
    }
}
