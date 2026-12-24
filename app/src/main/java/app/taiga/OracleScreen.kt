package app.taiga

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Every contest the app can see: the Ludo matchdays, the pool sessions and the Season 6 pen matches. */
fun oracleContests(ludo: Ludo, pool: List<Sess>): List<Contest> {
    val out = ArrayList<Contest>()
    val days = ludo.res.values.minOfOrNull { it.size } ?: 0
    for (i in 0 until days) out.add(Contest(ludo.res.mapValues { it.value[i].toDouble() }))
    for (s in pool) {
        val places = HashMap<String, Double>()
        ORDER.indices.forEach { i -> s.v.getOrNull(i)?.let { places[ORDER[i]] = -it.toDouble() } }
        if (places.size >= 2) out.add(Contest(places))
    }
    for (m in S6) out.add(Contest(mapOf(m.x to -m.sx.toDouble(), m.y to -m.sy.toDouble())))
    return out
}

private fun pct(p: Double) = "${(p * 100).roundToInt()}%"

/**
 * Who is actually better, and is it even real? Strengths with their uncertainty, the chance each person is the strongest,
 * and a permutation test of whether luck alone could spread the four of you this far apart.
 */
@Composable
fun OracleScreen(contests: List<Contest>, onDismiss: () -> Unit) {
    val fit by produceState<SkillFit?>(null, contests) { value = withContext(Dispatchers.Default) { Skill.analyse(contests, PLAYERS) } }
    var a by remember { mutableStateOf("ARYR") }
    var b by remember { mutableStateOf("NIKK") }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        AutoStatusIcons()
        Box(Modifier.fillMaxSize().background(Black)) {
            Column(
                Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 120.dp),
            ) {
                BasicText("THE ORACLE", style = sans(700, 12.sp, Orange, tracking = 1.6.sp))
                Spacer(Modifier.height(6.dp))
                BasicText("Skill or luck?", style = sans(800, 44.sp, Paper, tracking = (-1.6).sp))
                Spacer(Modifier.height(10.dp))
                val f = fit
                if (f == null) {
                    BasicText("Working it out…", style = sans(500, 14.sp, Paper.copy(alpha = 0.7f)))
                } else if (f.contests == 0) {
                    BasicText("Nothing to go on yet.", style = sans(500, 14.sp, Paper.copy(alpha = 0.7f)))
                } else {
                    val verdict = if (f.luckP < 0.05) "Too wide to be luck" else "Luck could explain it"
                    BasicText(verdict, style = sans(800, 22.sp, Orange))
                    Spacer(Modifier.height(6.dp))
                    BasicText(
                        (if (f.luckP < 0.05) "Shuffling the results at random spreads the four of you this far apart only ${pct(f.luckP)} of the time."
                        else "Shuffling the results at random spreads the four of you this far apart ${pct(f.luckP)} of the time.") +
                            " Counted from ${f.contests} contests and ${f.pairs} head-to-head results.",
                        style = sans(500, 14.sp, Paper.copy(alpha = 0.75f), line = 20.sp),
                    )
                    Spacer(Modifier.height(28.dp))
                    Label("Strength, with the range it could really be", Paper.copy(alpha = 0.6f))
                    Spacer(Modifier.height(12.dp))
                    f.names.sortedByDescending { f.strength.getValue(it) }.forEach { n ->
                        Column(Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
                            Row(verticalAlignment = Alignment.Bottom) {
                                BasicText(n, style = sans(900, 28.sp, Paper, tracking = (-1).sp))
                                Spacer(Modifier.weight(1f))
                                BasicText("${pct(f.strongest.getValue(n))} chance of being the strongest", style = sans(600, 12.sp, Paper.copy(alpha = 0.7f)))
                            }
                            Spacer(Modifier.height(8.dp))
                            val lo = f.low.getValue(n); val hi = f.high.getValue(n); val mid = f.strength.getValue(n)
                            Canvas(Modifier.fillMaxWidth().height(14.dp)) {
                                fun x(v: Double) = (((v + 3.0) / 6.0).coerceIn(0.0, 1.0) * size.width).toFloat()
                                drawLine(Paper.copy(alpha = 0.2f), Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1f * density)
                                drawLine(Paper.copy(alpha = 0.2f), Offset(x(0.0), 0f), Offset(x(0.0), size.height), 1f * density)
                                drawLine(Paper, Offset(x(lo), size.height / 2), Offset(x(hi), size.height / 2), 3f * density)
                                drawCircle(Orange, 6f * density, Offset(x(mid), size.height / 2))
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Label("If these two met", Paper.copy(alpha = 0.6f))
                    Spacer(Modifier.height(8.dp))
                    Chips(f.names, a, b) { a = it; if (b == it) b = f.names.first { n -> n != it } }
                    Spacer(Modifier.height(8.dp))
                    Chips(f.names, b, a) { b = it }
                    Spacer(Modifier.height(18.dp))
                    val p = f.beats(a, b)
                    val (lo, hi) = f.beatsRange(a, b)
                    BasicText(pct(p), style = sans(900, 72.sp, Paper, tracking = (-3).sp, line = 72.sp))
                    BasicText(
                        "chance $a beats $b in one meeting. It could honestly be anywhere from ${pct(lo)} to ${pct(hi)}.",
                        style = sans(500, 14.sp, Paper.copy(alpha = 0.75f), line = 20.sp),
                    )
                    Spacer(Modifier.height(28.dp))
                    BasicText(
                        "Method: a Bradley–Terry strength for each person, fitted to every pairwise result in Ludo, Cutthroat Pool and Season 6, " +
                            "with ties counted as half. The ranges come from re-running the history 400 times with contests drawn at random. " +
                            "The luck figure comes from shuffling the places inside each contest 1,000 times. Four people and a few dozen contests is " +
                            "not much data, so wide ranges are the honest answer.",
                        style = sans(500, 12.sp, Paper.copy(alpha = 0.55f), line = 17.sp),
                    )
                }
            }
            BasicText(
                "Close", style = sans(800, 18.sp, Paper),
                modifier = Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start = 24.dp, bottom = 28.dp).clickable(onClick = onDismiss),
            )
        }
    }
}

@Composable
private fun Chips(names: List<String>, selected: String, other: String, onPick: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        names.forEach { n ->
            val on = n == selected
            val off = n == other
            Box(
                Modifier.weight(1f).background(if (on) Paper else Black).border(1.5.dp, Paper.copy(alpha = if (off) 0.2f else 1f))
                    .clickable(enabled = !off) { onPick(n) }.padding(vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) { BasicText(n, style = sans(800, 13.sp, if (on) Black else Paper.copy(alpha = if (off) 0.25f else 1f), tracking = 0.2.sp)) }
        }
    }
}
