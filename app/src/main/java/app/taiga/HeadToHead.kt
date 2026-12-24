package app.taiga

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Head to head: pick two of the four and see how they have stood against each other in the games where
 * a result between two people exists. Every figure is counted from data already in the app; nothing is typed in.
 *  - Ludo: matchdays on which one finished ahead of the other (the four-way finishing order, 15 matchdays).
 *  - Cutthroat Pool: sessions in which both played, and who took more frames.
 *  - Pen-fighting Season 6: matches between them, group stage and playoffs.
 */

/** Wins for the first, wins for the second, draws. */
private class Tally(val a: Int, val b: Int, val draw: Int = 0) {
    val total get() = a + b + draw
}

internal class PenMatch(val x: String, val sx: Int, val y: String, val sy: Int)

/** Pen-fighting Season 6, from the tournament page. Scores are legs. */
internal val S6 = listOf(
    PenMatch("ARYR", 2, "AYUR", 0), PenMatch("NIKK", 3, "ARYK", 0),
    PenMatch("AYUR", 2, "ARYK", 1), PenMatch("ARYR", 2, "NIKK", 1),
    PenMatch("NIKK", 2, "AYUR", 0), PenMatch("ARYR", 2, "ARYK", 1),
    PenMatch("AYUR", 2, "ARYR", 1), PenMatch("ARYK", 2, "NIKK", 1),
    PenMatch("ARYK", 1, "AYUR", 1), PenMatch("NIKK", 2, "ARYR", 1),
    PenMatch("NIKK", 2, "AYUR", 1), PenMatch("ARYR", 2, "ARYK", 0),
    // playoffs
    PenMatch("ARYR", 3, "NIKK", 2), PenMatch("AYUR", 3, "ARYK", 2),
    PenMatch("NIKK", 3, "AYUR", 1), PenMatch("NIKK", 3, "ARYR", 2),
)

private fun ludoTally(l: Ludo, a: String, b: String): Tally {
    val ra = l.res[a] ?: return Tally(0, 0)
    val rb = l.res[b] ?: return Tally(0, 0)
    var wa = 0; var wb = 0; var d = 0
    ra.indices.forEach { i -> if (ra[i] < rb[i]) wa++ else if (rb[i] < ra[i]) wb++ else d++ }
    return Tally(wa, wb, d)
}

/** Sessions where both played; the first of each pair is whoever took more frames. Also the frames themselves. */
private fun poolTally(pool: List<Sess>, a: String, b: String): Pair<Tally, Pair<Int, Int>> {
    val ia = ORDER.indexOf(a); val ib = ORDER.indexOf(b)
    var wa = 0; var wb = 0; var d = 0; var fa = 0; var fb = 0
    pool.forEach { s ->
        val va = s.v[ia]; val vb = s.v[ib]
        if (va != null && vb != null) {
            fa += va; fb += vb
            if (va > vb) wa++ else if (vb > va) wb++ else d++
        }
    }
    return Tally(wa, wb, d) to (fa to fb)
}

private fun pflTally(a: String, b: String): Tally {
    var wa = 0; var wb = 0; var d = 0
    S6.filter { (it.x == a && it.y == b) || (it.x == b && it.y == a) }.forEach { m ->
        val sa = if (m.x == a) m.sx else m.sy
        val sb = if (m.x == a) m.sy else m.sx
        if (sa > sb) wa++ else if (sb > sa) wb++ else d++
    }
    return Tally(wa, wb, d)
}

@Composable
fun HeadToHeadScreen(matches: List<LoggedMatch> = emptyList(), onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val ludo = remember(matches) { liveLudo(loadLudo(ctx), matches) }
    val pool = remember(matches) { livePool(matches) }
    val haptic = LocalHapticFeedback.current
    var a by remember { mutableStateOf("ARYR") }
    var b by remember { mutableStateOf("NIKK") }
    var oracle by remember { mutableStateOf(false) }
    val names = remember { PLAYERS.reversed() }
    if (oracle) OracleScreen(remember(ludo, pool) { oracleContests(ludo, pool) }) { oracle = false }

    Box(Modifier.fillMaxSize().background(Black).pointerInput(Unit) { detectTapGestures { } }) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())
                .padding(start = 18.dp, end = 18.dp, top = 24.dp, bottom = 120.dp),
        ) {
            Head("Head", "to head", Paper, no = "1.0")
            Spacer(Modifier.height(22.dp))
            Label("First", Paper.copy(alpha = 0.6f))
            Spacer(Modifier.height(8.dp))
            NameRow(names, a, null) {
                haptic.performHapticFeedback(Hx.tick)
                a = it
                if (b == it) b = names.first { n -> n != it }
            }
            Spacer(Modifier.height(16.dp))
            Label("Against", Paper.copy(alpha = 0.6f))
            Spacer(Modifier.height(8.dp))
            NameRow(names, b, a) { haptic.performHapticFeedback(Hx.tick); b = it }
            Spacer(Modifier.height(26.dp))
            Row(Modifier.fillMaxWidth().padding(bottom = 22.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BasicText(a, style = sans(900, 32.sp, Paper, tracking = (-1.2).sp))
                CrossMark(16.dp, Orange)
                BasicText(b, style = sans(900, 32.sp, Paper.copy(alpha = 0.7f), tracking = (-1.2).sp))
                Spacer(Modifier.weight(1f))
                BasicText("COMPARISON", style = geo(600, 9.sp, Paper.copy(alpha = 0.45f), tracking = 1.sp))
            }

            val lt = ludoTally(ludo, a, b)
            Meeting(
                "Ludo", a, b, lt.a, lt.b,
                (if (lt.a >= lt.b) "$a finished ahead of $b on ${lt.a} of ${lt.total} matchdays." else "$b finished ahead of $a on ${lt.b} of ${lt.total} matchdays."),
            )
            val (pt, fr) = poolTally(pool, a, b)
            if (pt.total > 0) {
                Meeting(
                    "Cutthroat Pool", a, b, pt.a, pt.b,
                    "Sessions with both at the table: ${pt.total}. The frames ran ${fr.first}–${fr.second} to $a." +
                        (if (pt.draw > 0) " ${pt.draw} ${if (pt.draw == 1) "session was" else "sessions were"} level." else ""),
                )
            }
            val ft = pflTally(a, b)
            if (ft.total > 0) {
                Meeting(
                    "Pen-fighting, Season 6", a, b, ft.a, ft.b,
                    "${ft.total} matches between them, group stage and playoffs." + (if (ft.draw > 0) " ${ft.draw} drawn." else ""),
                )
            }
            Spacer(Modifier.height(4.dp))
            BasicText("Skill or luck? Ask the Oracle", style = sans(800, 16.sp, Orange), modifier = Modifier.clickable { oracle = true })
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}

@Composable
private fun NameRow(names: List<String>, selected: String, disabled: String?, onPick: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        names.forEach { n ->
            val on = n == selected
            val off = n == disabled
            Box(
                Modifier.weight(1f)
                    .background(if (on) Paper else Black)
                    .border(1.5.dp, Paper.copy(alpha = if (off) 0.2f else 1f))
                    .pointerInput(n, off) { if (!off) detectTapGestures { onPick(n) } }
                    .padding(vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(n, style = sans(800, 13.sp, if (on) Black else Paper.copy(alpha = if (off) 0.25f else 1f), tracking = 0.2.sp))
            }
        }
    }
}

@Composable
private fun Meeting(title: String, a: String, b: String, ta: Int, tb: Int, line: String) {
    val share = if (ta + tb == 0) 0.5f else ta.toFloat() / (ta + tb)
    val g = rememberGrow(share)
    Column(Modifier.fillMaxWidth().padding(bottom = 30.dp)) {
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.25f)))
        Spacer(Modifier.height(14.dp))
        Label(title, Paper.copy(alpha = 0.6f))
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            BasicText("$ta", style = sans(if (ta >= tb) 800 else 300, 72.sp, Paper, tracking = (-3).sp, line = 72.sp))
            BasicText("–", Modifier.padding(horizontal = 6.dp), style = sans(200, 72.sp, Paper, tracking = (-3).sp, line = 72.sp))
            BasicText("$tb", style = sans(if (tb >= ta) 800 else 300, 72.sp, Paper, tracking = (-3).sp, line = 72.sp))
        }
        Spacer(Modifier.height(10.dp))
        Canvas(Modifier.fillMaxWidth().height(6.dp)) {
            drawRect(Paper.copy(alpha = 0.2f))
            drawRect(Paper, Offset.Zero, Size(size.width * g, size.height))
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            BasicText(a, Modifier.weight(1f), style = sans(700, 11.sp, Paper, tracking = 0.6.sp))
            BasicText(b, style = sans(700, 11.sp, Paper.copy(alpha = 0.6f), tracking = 0.6.sp))
        }
        Spacer(Modifier.height(12.dp))
        BasicText(line, style = sans(400, 14.sp, Paper.copy(alpha = 0.8f), tracking = (-0.1).sp, line = 19.sp))
    }
}
