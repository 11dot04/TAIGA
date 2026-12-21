package app.taiga

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Approval by vote. Logging is one person's job; changing or removing what is logged takes two,
 * and ending or reopening a season takes three. The database rules (firestore.rules) hold the
 * same numbers, so keep them in step.
 */

/**
 * @property action "delete", "edit", "end" or "reopen"
 * @property target a match id; "game_matchId" for an end; the end's own id for a reopen
 * @property match the session this is about
 * @property cut for an end: the last moment that belongs to the season
 * @property after for an edit: the whole new document
 */
data class Proposal(
    val action: String,
    val target: String,
    val game: String,
    val match: Long,
    val by: String,
    val cut: Long = 0L,
    val approvals: Set<String> = setOf(by),
    val after: Map<String, Any?>? = null,
) {
    val id get() = "${action}_$target"
    val need get() = if (action == "end" || action == "reopen") 3 else 2
    val passed get() = approvals.size >= need
}

/** What is up for a vote, and who is looking. [me] is null until this phone has claimed a name. */
class Votes(val proposals: List<Proposal>, val me: String?)

val LocalVotes = compositionLocalOf { Votes(emptyList(), null) }

fun Proposal.headline(): String = when (action) {
    "delete" -> "$by wants to delete this"
    "edit" -> "$by wants to change this"
    "end" -> "$by says the season ended here"
    else -> "$by wants to reopen this season"
}

@Composable
private fun Choice(text: String, strong: Boolean, onClick: () -> Unit) {
    val latest by rememberUpdatedState(onClick)
    Box(
        Modifier
            .background(if (strong) Orange else Black)
            .border(1.5.dp, Orange)
            .pointerInput(text) { detectTapGestures { latest() } }
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) { BasicText(text, style = sans(800, 11.sp, if (strong) Black else Orange, tracking = 1.sp)) }
}

/** One open question, with the buttons this person is allowed to press. */
@Composable
fun VoteStrip(p: Proposal) {
    val me = LocalVotes.current.me
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp).border(1.5.dp, Orange).padding(14.dp)) {
        BasicText("${p.approvals.size} OF ${p.need}", style = sans(800, 10.sp, Orange, tracking = 1.4.sp))
        Spacer(Modifier.height(4.dp))
        BasicText(p.headline(), style = sans(800, 17.sp, Paper, tracking = (-0.3).sp, line = 21.sp))
        p.after?.let { after ->
            val m = Cloud.matchFrom(p.match, after)
            Spacer(Modifier.height(6.dp))
            BasicText(
                listOf(m.title, labelForDate(m.date), matchSummary(m, m.game), m.margin, m.notes.take(200))
                    .filter { it.isNotBlank() }.joinToString("\n"),
                style = sans(400, 12.sp, Paper.copy(alpha = 0.7f), line = 17.sp),
            )
        }
        Spacer(Modifier.height(8.dp))
        BasicText(
            "Agreed: " + p.approvals.sorted().joinToString(", "),
            style = sans(500, 12.sp, Paper.copy(alpha = 0.6f)),
        )
        if (me != null) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    // enough agreed but the change did not go through, say with no signal
                    p.passed -> Choice("APPLY", true) { Cloud.carryOut(p) }
                    me !in p.approvals -> Choice("APPROVE", true) { Cloud.approve(p, me) }
                }
                if (!p.passed && me in p.approvals) Choice(if (p.approvals == setOf(me)) "CANCEL" else "TAKE BACK", false) { Cloud.withdraw(p, me) }
                if (!p.passed && me !in p.approvals && (p.action == "delete" || p.action == "edit")) Choice("REJECT", false) { Cloud.reject(p) }
            }
        }
    }
}
