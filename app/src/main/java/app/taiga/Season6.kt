package app.taiga

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Pen-Fighting League, Season 6, from the tournament page.
 * Handles: Knightly = NIKK, Alpha13 = ARYR, Southern Mariner = AYUR, Rebel = ARYK.
 * Playoff scores are legs inside the match, not series counts.
 */

private class Standing(val who: String, val w: Int, val l: Int, val legs: String, val ld: Int, val form: String)

private val TABLE = listOf(
    Standing("NIKK", 4, 2, "11–6", 5, "LWLWW"),
    Standing("ARYR", 4, 2, "10–6", 4, "WWLLW"),
    Standing("AYUR", 2, 3, "6–9", -3, "WLWDL"),
    Standing("ARYK", 1, 4, "5–11", -6, "LLWDL"),
)

@Composable
fun SeasonSix() {
    Sec(Black) {
        Head("Season", "six", Paper, 1)
        Spacer(Modifier.height(20.dp))
        Article(
            listOf(
                Block.Lead("NIKK and ARYR finished level on four wins, one leg apart. NIKK beat ARYR in the final, 3–2."),
                Block.Mark(1, "Group stage"),
                Block.Para("Four players, a double round robin, six rounds. NIKK and ARYR each won four and lost two. NIKK took first place on leg difference, +5 to +4."),
                Block.Para("They met twice and won one each, both 2–1: ARYR in Round 2, NIKK in Round 5."),
            ),
            Paper, inset = 0.dp,
        )
        Spacer(Modifier.height(18.dp))
        Standings()
        Spacer(Modifier.height(14.dp))
        Article(
            listOf(
                Block.Para("AYUR finished third with two wins, three losses and a draw. ARYK took one win, four losses and the same draw, against AYUR in Round 5."),
            ),
            Paper, inset = 0.dp,
        )
        Article(
            listOf(
                Block.Mark(2, "Round by round"),
                Block.QA("R1", "ARYR 2–0 AYUR\nNIKK 3–0 ARYK"),
                Block.QA("R2", "AYUR 2–1 ARYK\nARYR 2–1 NIKK"),
                Block.QA("R3", "NIKK 2–0 AYUR\nARYR 2–1 ARYK"),
                Block.QA("R4", "AYUR 2–1 ARYR\nARYK 2–1 NIKK"),
                Block.QA("R5", "ARYK 1–1 AYUR\nNIKK 2–1 ARYR"),
                Block.QA("R6", "NIKK 2–1 AYUR\nARYR 2–0 ARYK"),
                Block.Para("NIKK lost twice, to ARYR in Round 2 and to ARYK in Round 4. ARYK’s one win was the second of those."),
            ),
            Paper, inset = 0.dp,
        )
        Article(
            listOf(
                Block.Mark(3, "Playoffs"),
                Block.Para("The top two met in Qualifier 1, the winner going straight to the final. Third and fourth played the eliminator, and its winner met the Qualifier 1 loser."),
            ),
            Paper, inset = 0.dp,
        )
        Spacer(Modifier.height(16.dp))
        Bracket()
        Spacer(Modifier.height(16.dp))
        Article(
            listOf(
                Block.Para("ARYR beat NIKK 3–2 in Qualifier 1. AYUR beat ARYK by the same score in the eliminator, then lost to NIKK 3–1 in Qualifier 2. NIKK met ARYR again in the final and won 3–2."),
            ),
            Paper, inset = 0.dp,
        )
    }
}

@Composable
private fun Standings() {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            Spacer(Modifier.width(26.dp))
            Spacer(Modifier.weight(1f))
            HeadCell("W", 26.dp)
            HeadCell("L", 26.dp)
            HeadCell("LEGS", 50.dp)
            HeadCell("LD", 34.dp)
            Spacer(Modifier.width(10.dp))
            HeadCell("FORM", 62.dp)
        }
        TABLE.forEachIndexed { i, s ->
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.25f)))
            Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText("${i + 1}", Modifier.width(26.dp), style = sans(800, 15.sp, if (i < 2) Orange else Paper.copy(alpha = 0.5f)))
                BasicText(s.who, Modifier.weight(1f), style = sans(800, 15.sp, Paper, tracking = (-0.2).sp))
                Cell("${s.w}", 26.dp)
                Cell("${s.l}", 26.dp)
                Cell(s.legs, 50.dp)
                Cell(if (s.ld > 0) "+${s.ld}" else "${s.ld}", 34.dp)
                Spacer(Modifier.width(10.dp))
                Row(Modifier.width(62.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    s.form.forEach { r ->
                        val m = Modifier.size(8.dp).clip(CircleShape)
                        when (r) {
                            'W' -> Spacer(m.background(Paper))
                            'L' -> Spacer(m.background(Paper.copy(alpha = 0.22f)))
                            else -> Spacer(m.border(1.dp, Paper.copy(alpha = 0.7f), CircleShape))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.25f)))
        Spacer(Modifier.height(8.dp))
        BasicText(
            "Form is the last five results, oldest first: filled for a win, dim for a loss, ringed for the draw.",
            style = sans(400, 11.sp, Paper.copy(alpha = 0.55f), line = 14.sp),
        )
    }
}

@Composable
private fun HeadCell(t: String, w: androidx.compose.ui.unit.Dp) {
    BasicText(t, Modifier.width(w), style = sans(700, 10.sp, Paper.copy(alpha = 0.55f), tracking = 0.8.sp))
}

@Composable
private fun Cell(t: String, w: androidx.compose.ui.unit.Dp) {
    BasicText(t, Modifier.width(w), style = sans(400, 14.sp, Paper.copy(alpha = 0.85f)))
}

@Composable
private fun Bracket() {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Tie("QUALIFIER 1", "ARYR", 3, "NIKK", 2)
            Tie("ELIMINATOR", "AYUR", 3, "ARYK", 2)
        }
        Column(Modifier.weight(1f)) { Tie("QUALIFIER 2", "NIKK", 3, "AYUR", 1) }
        Column(Modifier.weight(1f)) { Tie("FINAL", "NIKK", 3, "ARYR", 2) }
    }
}

@Composable
private fun Tie(label: String, a: String, sa: Int, b: String, sb: Int) {
    Column(Modifier.fillMaxWidth()) {
        BasicText(label, style = sans(700, 10.sp, Paper.copy(alpha = 0.6f), tracking = 0.6.sp))
        Spacer(Modifier.height(6.dp))
        Column(Modifier.fillMaxWidth().border(1.dp, Paper.copy(alpha = 0.35f))) {
            TieRow(a, sa, sa > sb)
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.35f)))
            TieRow(b, sb, sb > sa)
        }
    }
}

@Composable
private fun TieRow(who: String, n: Int, won: Boolean) {
    val w = if (won) 800 else 400
    val c = Paper.copy(alpha = if (won) 1f else 0.5f)
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 9.dp)) {
        BasicText(who, Modifier.weight(1f), style = sans(w, 14.sp, c))
        BasicText("$n", style = sans(w, 14.sp, c))
    }
}
