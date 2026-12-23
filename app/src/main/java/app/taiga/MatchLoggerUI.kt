package app.taiga

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** The match log on a game's page: the latest few sessions, collapsed. Tapping one opens the full log. */
@Composable
fun MatchHistorySection(
    gameKey: String,
    matches: List<LoggedMatch>,
    repo: MatchRepo?,
    onLogNew: () -> Unit,
    onAutoLaunch: (() -> Unit)? = null,
    autoLabel: String = "AUTO-LOG",
    onOpenLog: (Long?) -> Unit = {},
) {
    val gameMatches = matches.filter { it.game == gameKey }.sortedByDescending { it.at }

    Sec(Black) {
        Head("Match", "log", Paper, 1)
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onAutoLaunch != null) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .border(1.5.dp, Orange, RoundedCornerShape(50))
                        .pointerInput(gameKey) { detectTapGestures { onAutoLaunch() } }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    BasicText(autoLabel, style = sans(800, 11.sp, Orange, tracking = 1.sp), maxLines = 1, softWrap = false)
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        if (gameMatches.isEmpty()) {
            BasicText(
                "No live matches logged yet. Tap LOG to record a score or match events.",
                style = sans(400, 14.sp, Paper.copy(alpha = 0.6f), line = 20.sp),
            )
        } else {
            gameMatches.take(3).forEach { m ->
                Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.22f)))
                MatchRowHeader(m, gameKey) { onOpenLog(m.id) }
            }
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.22f)))
            Row(
                Modifier
                    .fillMaxWidth()
                    .pointerInput(gameKey) { detectTapGestures { onOpenLog(null) } }
                    .padding(vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    "OPEN THE FULL LOG · ${gameMatches.size} ${if (gameMatches.size == 1) "SESSION" else "SESSIONS"}",
                    Modifier.weight(1f),
                    style = sans(800, 11.sp, Orange, tracking = 1.sp),
                )
                Arrow(Dir.NE, 18.dp, Orange)
            }
        }
    }
}

/** The whole log for one game as its own page: one line per session. Tapping one opens its page. */
@Composable
fun MatchLogScreen(
    gameKey: String,
    matches: List<LoggedMatch>,
    onLog: () -> Unit,
    onOpen: (Long) -> Unit,
    onBack: () -> Unit,
) {
    androidx.activity.compose.BackHandler(onBack = onBack)
    val list = matches.filter { it.game == gameKey }.sortedByDescending { it.at }
    Box(Modifier.fillMaxSize().background(Black)) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .padding(horizontal = 18.dp),
        ) {
            Spacer(Modifier.height(28.dp))
            Head("Match", "log", Paper, 1)
            Spacer(Modifier.height(6.dp))
            BasicText(
                (GAME_META[gameKey]?.name ?: gameKey).uppercase() + " · ${list.size} ${if (list.size == 1) "SESSION" else "SESSIONS"}",
                style = sans(700, 10.sp, Paper.copy(alpha = 0.55f), tracking = 1.2.sp),
            )
            Spacer(Modifier.height(18.dp))
            if (list.isEmpty()) {
                BasicText("Nothing logged yet. Tap LOG.", style = sans(400, 14.sp, Paper.copy(alpha = 0.6f), line = 20.sp))
            }
            list.forEach { m ->
                Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.22f)))
                MatchRowHeader(m, gameKey) { onOpen(m.id) }
            }
            Spacer(Modifier.height(130.dp))
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart), tag = "matchlog")
        LogPill(onLog, Modifier.align(Alignment.BottomEnd), tag = "matchlog")
    }
}

internal fun matchSummary(m: LoggedMatch, gameKey: String): String {
    val frames = if (gameKey == "pool") parseFrames(m.notes).first.size else 0
    return when {
        m.order.isNotEmpty() -> m.order.mapIndexed { i, p -> "${i + 1} $p" }.joinToString(" · ")
        m.scores.isNotEmpty() ->
            m.scores.entries.sortedByDescending { it.value }.joinToString(" · ") { "${it.key} ${it.value}" } +
                if (frames > 0) " · $frames FRAMES" else ""
        m.winner.isNotBlank() -> "${m.winner} won" + if (m.margin.isNotBlank()) " · ${m.margin}" else ""
        else -> ""
    }
}

@Composable
private fun MatchRowHeader(m: LoggedMatch, gameKey: String, onClick: () -> Unit) {
    val badge = when (m.source) {
        "bloob.io" -> " · BLOOB.IO"
        "ludo_king" -> " · LUDO KING"
        else -> ""
    }
    val summary = matchSummary(m, gameKey)
    Row(
        Modifier
            .fillMaxWidth()
            .pointerInput(m.id) { detectTapGestures { onClick() } }
            .padding(vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            BasicText((m.whenLabel.ifBlank { m.date } + badge).uppercase(), style = sans(700, 10.sp, Orange, tracking = 1.sp))
            if (m.title.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                BasicText(m.title, style = sans(800, 18.sp, Paper, tracking = (-0.3).sp), maxLines = 1)
            }
            if (summary.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                BasicText(summary, style = sans(600, 12.sp, Paper.copy(alpha = 0.65f), tracking = 0.3.sp, line = 17.sp), maxLines = 2)
            }
        }
        Spacer(Modifier.width(12.dp))
        Arrow(Dir.E, 20.dp, Paper.copy(alpha = 0.6f))
    }
}

/** Everything about one session: the result, the story, the frame tables, the events and the actions. */
@Composable
internal fun MatchDetail(
    m: LoggedMatch,
    gameKey: String,
    repo: MatchRepo?,
    onEdit: (LoggedMatch) -> Unit,
    stories: Map<Long, MatchStory>?,
    storyStatus: Map<Long, String>,
    onStory: (LoggedMatch) -> Unit,
) {
    var addingEvent by remember(m.id) { mutableStateOf(false) }
    var confirmDelete by remember(m.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
        if (repo != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    "EDIT",
                    Modifier.pointerInput(m.id) { detectTapGestures { onEdit(m) } }.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = sans(700, 10.sp, Paper.copy(alpha = 0.75f), tracking = 0.8.sp),
                )
                if (GAME_META[gameKey]?.eventKinds?.isNotEmpty() == true) BasicText(
                    "+ EVENT",
                    Modifier.pointerInput(m.id) { detectTapGestures { addingEvent = !addingEvent } }.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = sans(700, 10.sp, Paper.copy(alpha = 0.75f), tracking = 0.8.sp),
                )
                BasicText(
                    if (confirmDelete) "DELETE?" else "✕",
                    Modifier
                        .pointerInput(m.id) {
                            detectTapGestures {
                                if (confirmDelete) {
                                    confirmDelete = false
                                    repo.remove(m.id)
                                } else confirmDelete = true
                            }
                        }
                        .padding(start = 8.dp, top = 4.dp, bottom = 4.dp),
                    style = if (confirmDelete) sans(800, 10.sp, Orange, tracking = 0.8.sp) else sans(700, 12.sp, Paper.copy(alpha = 0.45f)),
                )
            }
        }

        Spacer(Modifier.height(4.dp))
        if (m.order.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                m.order.forEachIndexed { idx, p ->
                    Column(Modifier.weight(1f)) {
                        BasicText("${idx + 1}", style = sans(300, 26.sp, if (idx == 0) Orange else Paper, tracking = (-1).sp))
                        BasicText(p, style = sans(700, 11.sp, Paper.copy(alpha = 0.85f), tracking = 0.4.sp))
                    }
                }
            }
        } else if (m.scores.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                m.scores.entries.forEach { (p, v) ->
                    Column(Modifier.weight(1f)) {
                        BasicText("$v", style = sans(300, 28.sp, if (p == m.winner) Orange else Paper, tracking = (-1).sp))
                        BasicText(p, style = sans(700, 11.sp, Paper.copy(alpha = 0.85f), tracking = 0.4.sp))
                    }
                }
            }
        } else if (m.winner.isNotBlank()) {
            BasicText(
                "${m.winner} WON" + if (m.margin.isNotBlank()) " · ${m.margin}" else "",
                style = sans(800, 18.sp, Paper, tracking = (-0.3).sp),
            )
        }

        if (stories != null && repo != null) StoryBlock(m, stories[m.id], storyStatus[m.id], onStory)

        val parsed = if (gameKey == "pool") parseFrames(m.notes) else null
        val plainNotes = if (parsed != null) parsed.second else if (m.notes.isNotBlank()) listOf(m.notes) else emptyList()
        if (parsed != null && parsed.first.isNotEmpty()) PoolFrames(parsed.first)
        if (plainNotes.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            BasicText(plainNotes.joinToString("\n"), style = sans(400, 13.sp, Paper.copy(alpha = 0.72f), line = 18.sp))
        }

        if (m.events.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            if (gameKey == "pool") {
                PoolEvents(m.events)
            } else {
                m.events.forEach { ev ->
                    val targetPart = if (ev.target.isNotBlank()) " → ${ev.target}" else ""
                    val notePart = if (ev.note.isNotBlank()) " · ${ev.note}" else ""
                    BasicText(
                        "• ${ev.kind.uppercase()} · ${ev.who}$targetPart$notePart",
                        style = sans(600, 11.sp, Paper.copy(alpha = 0.75f), tracking = 0.3.sp, line = 16.sp),
                    )
                }
            }
        }

        if (addingEvent && repo != null) {
            Spacer(Modifier.height(10.dp))
            InlineEventAdder(gameKey) { ev ->
                repo.appendEvent(m.id, ev)
                addingEvent = false
            }
        }
    }
}

/** Which voice the next story is written in. Kept for the session. */
object StoryVoice { var slang by mutableStateOf(false) }

@Composable
private fun StoryBlock(m: LoggedMatch, story: MatchStory?, status: String?, onStory: (LoggedMatch) -> Unit) {
    val working = status == "pending" || status == "writing"
    val failed = status != null && status.startsWith("error")
    val outdated = story != null && story.hash != storyFacts(m).hashCode().toString()
    Spacer(Modifier.height(12.dp))
    if (story != null) {
        BasicText(story.title.ifBlank { "The story" }, style = sans(800, 17.sp, Paper, tracking = (-0.3).sp, line = 21.sp))
        Spacer(Modifier.height(6.dp))
        BasicText(story.text, style = sans(400, 14.sp, Paper.copy(alpha = 0.88f), line = 21.sp))
        Spacer(Modifier.height(8.dp))
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (working) { BarLoader(Orange); Spacer(Modifier.width(10.dp)) }
        val label = when {
            working -> "WRITING · THIS CAN TAKE A FEW MINUTES"
            failed -> "COULDN'T WRITE IT · TRY AGAIN"
            story == null -> "WRITE THE STORY"
            outdated -> "EDITED SINCE · REWRITE"
            else -> "REWRITE"
        }
        BasicText(
            label,
            Modifier
                .pointerInput(m.id, working) { detectTapGestures { if (!working) onStory(m) } }
                .padding(vertical = 6.dp),
            style = sans(800, 10.sp, if (working) Paper.copy(alpha = 0.5f) else Orange, tracking = 1.sp),
            maxLines = 1,
        )
    }
    if (!working) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText("VOICE", Modifier.padding(end = 10.dp), style = sans(700, 9.sp, Paper.copy(alpha = 0.45f), tracking = 1.sp))
            listOf(false to "JOURNAL", true to "SLANG").forEach { (slang, name) ->
                BasicText(
                    name,
                    Modifier.pointerInput(slang) { detectTapGestures { StoryVoice.slang = slang } }.padding(end = 14.dp, top = 4.dp, bottom = 6.dp),
                    style = sans(800, 10.sp, if (StoryVoice.slang == slang) Orange else Paper.copy(alpha = 0.5f), tracking = 1.sp),
                )
            }
        }
    }
}

internal data class FrameRow(val place: Int, val name: String, val shots: Int, val pots: Int, val fouls: Int)
internal data class FrameCard(val n: Int, val rows: List<FrameRow>)

private val FRAME_LINE = Regex("^Frame (\\d+): (.*)$")
private val FRAME_ROW = Regex("#(\\d+) (.+?): (\\d+) shots, (\\d+) pots, (\\d+) fouls")

/** Frame summaries written by the bloob.io logger, read back into rows. Anything else stays as plain text. */
internal fun parseFrames(notes: String): Pair<List<FrameCard>, List<String>> {
    val cards = mutableListOf<FrameCard>()
    val rest = mutableListOf<String>()
    notes.lines().filter { it.isNotBlank() }.forEach { line ->
        val head = FRAME_LINE.find(line.trim())
        val rows = head?.let { h ->
            FRAME_ROW.findAll(h.groupValues[2]).map {
                FrameRow(
                    it.groupValues[1].toInt(), normalizeFrameName(it.groupValues[2]),
                    it.groupValues[3].toInt(), it.groupValues[4].toInt(), it.groupValues[5].toInt(),
                )
            }.toList()
        }
        if (head != null && !rows.isNullOrEmpty()) cards.add(FrameCard(head.groupValues[1].toInt(), rows)) else rest.add(line)
    }
    return cards to rest
}

@Composable
private fun RowScope.StatCell(text: String, weight: Float, strong: Boolean = false, dim: Boolean = false) {
    BasicText(
        text,
        Modifier.weight(weight),
        style = sansNum(if (strong) 700 else 500, 14.sp, Paper.copy(alpha = if (dim) 0.45f else 1f), tracking = (-0.2).sp)
            .copy(textAlign = androidx.compose.ui.text.style.TextAlign.End),
        maxLines = 1,
        softWrap = false,
    )
}

@Composable
private fun PoolFrames(cards: List<FrameCard>) {
    // Session totals table above individual frames so everyone's haul is readable at a glance.
    if (cards.isNotEmpty()) {
        val grouped = cards.flatMap { c -> c.rows.map { r -> (r.place == 1) to r } }
            .groupBy { it.second.name }
            .map { (name, items) ->
                val wins = items.count { it.first }
                val shots = items.sumOf { it.second.shots }
                val pots = items.sumOf { it.second.pots }
                val fouls = items.sumOf { it.second.fouls }
                Triple(name, wins, Triple(shots, pots, fouls))
            }
            .sortedWith(compareByDescending<Triple<String, Int, Triple<Int, Int, Int>>> { it.second }.thenByDescending { it.third.second })
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            BasicText("SESSION TOTALS", Modifier.weight(2.0f), style = geo(700, 9.sp, Orange, tracking = 1.1.sp))
            listOf("W", "SHOTS", "POTS", "FOULS", "ACC").forEachIndexed { idx, h ->
                BasicText(
                    h,
                    Modifier.weight(if (idx == 0) 0.55f else if (idx == 4) 0.9f else 0.78f),
                    style = geo(700, 7.5.sp, Paper.copy(alpha = 0.45f), tracking = 0.6.sp).copy(textAlign = androidx.compose.ui.text.style.TextAlign.End),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        grouped.forEach { (name, wins, st) ->
            val (shots, pots, fouls) = st
            val isBot = name.endsWith("(bot)")
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.16f)))
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    name.uppercase(),
                    Modifier.weight(2.0f),
                    style = sans(if (wins > 0) 800 else 600, 12.sp, Paper.copy(alpha = if (isBot) 0.5f else 1f), tracking = 0.3.sp),
                    maxLines = 1,
                    softWrap = false,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                StatCell("$wins", 0.55f, strong = wins > 0, dim = wins == 0)
                StatCell("$shots", 0.78f)
                StatCell("$pots", 0.78f, strong = true)
                StatCell("$fouls", 0.78f, dim = fouls == 0)
                StatCell(if (shots > 0) "${pots * 100 / shots}%" else "–", 0.9f, dim = true)
            }
        }
    }
    cards.forEach { c ->
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            BasicText("FRAME ${c.n}", Modifier.weight(2.1f), style = geo(700, 9.5.sp, Orange, tracking = 1.2.sp))
            listOf("SHOTS", "POTS", "FOULS", "ACC").forEach { h ->
                BasicText(
                    h,
                    Modifier.weight(if (h == "ACC") 0.9f else 0.78f),
                    style = geo(700, 7.5.sp, Paper.copy(alpha = 0.45f), tracking = 0.6.sp).copy(textAlign = androidx.compose.ui.text.style.TextAlign.End),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        c.rows.forEach { r ->
            val isBot = r.name.endsWith("(bot)")
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.12f)))
            Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(2.1f), verticalAlignment = Alignment.Bottom) {
                    BasicText("${r.place}", style = sansNum(300, 26.sp, if (r.place == 1) Orange else Paper.copy(alpha = 0.7f), tracking = (-1).sp))
                    Spacer(Modifier.width(10.dp))
                    BasicText(
                        r.name.uppercase(),
                        Modifier.padding(bottom = 4.dp),
                        style = sans(if (r.place == 1) 800 else 700, 12.sp, Paper.copy(alpha = if (isBot) 0.5f else 1f), tracking = 0.3.sp),
                        maxLines = 1,
                        softWrap = false,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
                StatCell("${r.shots}", 0.78f)
                StatCell("${r.pots}", 0.78f, strong = true)
                StatCell("${r.fouls}", 0.78f, dim = r.fouls == 0)
                StatCell(if (r.shots > 0) "${r.pots * 100 / r.shots}%" else "–", 0.9f, dim = true)
            }
        }
    }
}

@Composable
private fun PoolEvents(events: List<MatchEvent>) {
    var showAll by remember(events.size) { mutableStateOf(false) }
    val pots = events.filter { it.kind == "Pot" }.groupBy { it.who to it.target }.entries
        .sortedWith(compareByDescending<Map.Entry<Pair<String, String>, List<MatchEvent>>> { it.value.size }.thenBy { it.key.first })
    val fouls = events.filter { it.kind == "Foul" }.groupBy { it.who }
    val swings = events.filter { it.kind == "Elimination" || it.kind == "Comeback" }
    val other = events.filter { it.kind !in setOf("Pot", "Foul", "Elimination", "Comeback") }

    @Composable
    fun Heading(text: String) {
        Spacer(Modifier.height(10.dp))
        BasicText(text, style = sans(800, 9.sp, Paper.copy(alpha = 0.5f), tracking = 1.2.sp))
        Spacer(Modifier.height(4.dp))
    }

    if (pots.isNotEmpty()) {
        Heading("POTS · WHO POTTED WHOSE")
        pots.forEach { (k, list) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText(k.first.uppercase(), style = sans(700, 12.sp, Paper, tracking = 0.4.sp))
                if (k.second.isNotBlank()) {
                    Spacer(Modifier.width(6.dp))
                    Arrow(Dir.E, 14.dp, Orange)
                    Spacer(Modifier.width(6.dp))
                    BasicText(k.second.uppercase(), style = sans(700, 12.sp, Paper.copy(alpha = 0.8f), tracking = 0.4.sp))
                }
                Spacer(Modifier.weight(1f))
                BasicText("×${list.size}", style = sans(800, 14.sp, Orange))
            }
        }
    }
    if (fouls.isNotEmpty()) {
        Heading("FOULS")
        fouls.forEach { (who, list) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
                BasicText(who.uppercase(), Modifier.width(72.dp), style = sans(700, 12.sp, Paper, tracking = 0.4.sp))
                BasicText(
                    list.map { it.note }.filter { it.isNotBlank() }.groupingBy { it }.eachCount()
                        .entries.joinToString(" · ") { (n, c) -> if (c > 1) "$n ×$c" else n }.ifBlank { "foul" },
                    Modifier.weight(1f),
                    style = sans(400, 12.sp, Paper.copy(alpha = 0.7f), line = 16.sp),
                )
                BasicText("×${list.size}", style = sans(800, 14.sp, Orange))
            }
        }
    }
    if (swings.isNotEmpty()) {
        Heading("ELIMINATIONS · COMEBACKS")
        val out = swings.filter { it.kind == "Elimination" }.groupingBy { it.who }.eachCount()
        val back = swings.filter { it.kind == "Comeback" }.groupingBy { it.who }.eachCount()
        (out.keys + back.keys).distinct().sortedByDescending { out[it] ?: 0 }.forEach { who ->
            val o = out[who] ?: 0
            val c = back[who] ?: 0
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText(who.uppercase(), Modifier.weight(1f), style = sans(700, 12.sp, Paper, tracking = 0.4.sp))
                BasicText("OUT", style = sans(700, 8.sp, Paper.copy(alpha = 0.45f), tracking = 0.8.sp))
                BasicText("×$o", Modifier.width(44.dp), style = sans(800, 14.sp, Orange).copy(textAlign = androidx.compose.ui.text.style.TextAlign.End))
                Spacer(Modifier.width(14.dp))
                BasicText("BACK", style = sans(700, 8.sp, Paper.copy(alpha = 0.45f), tracking = 0.8.sp))
                BasicText("×$c", Modifier.width(44.dp), style = sans(800, 14.sp, Paper).copy(textAlign = androidx.compose.ui.text.style.TextAlign.End))
            }
        }
    }
    if (other.isNotEmpty()) {
        Heading("OTHER")
        other.forEach { e ->
            BasicText(
                "${e.kind.uppercase()} · ${e.who}" + (if (e.target.isNotBlank()) " → ${e.target}" else "") + (if (e.note.isNotBlank()) " · ${e.note}" else ""),
                Modifier.padding(vertical = 2.dp),
                style = sans(600, 11.sp, Paper.copy(alpha = 0.8f), tracking = 0.3.sp),
            )
        }
    }
    Spacer(Modifier.height(8.dp))
    BasicText(
        if (showAll) "HIDE TIMELINE" else "SHOW TIMELINE (${events.size})",
        Modifier.pointerInput(events.size) { detectTapGestures { showAll = !showAll } }.padding(vertical = 6.dp),
        style = sans(700, 10.sp, Paper.copy(alpha = 0.6f), tracking = 1.sp),
    )
    if (showAll) {
        events.forEachIndexed { i, ev ->
            val targetPart = if (ev.target.isNotBlank()) " → ${ev.target}" else ""
            val notePart = if (ev.note.isNotBlank()) " · ${ev.note}" else ""
            BasicText(
                "${i + 1}  ${ev.kind.uppercase()} · ${ev.who}$targetPart$notePart",
                style = sans(500, 11.sp, Paper.copy(alpha = 0.65f), tracking = 0.3.sp, line = 16.sp),
            )
        }
    }
}

@Composable
private fun InlineEventAdder(gameKey: String, onAdd: (MatchEvent) -> Unit) {
    val meta = GAME_META[gameKey] ?: return
    var kind by remember { mutableStateOf(meta.eventKinds.firstOrNull() ?: "") }
    var who by remember { mutableStateOf(meta.players.first()) }
    var note by remember { mutableStateOf("") }
    Column(
        Modifier
            .fillMaxWidth()
            .border(1.dp, Paper.copy(alpha = 0.25f))
            .padding(12.dp),
    ) {
        Label("Event type", Orange)
        Spacer(Modifier.height(6.dp))
        ChipGrid(meta.eventKinds, kind) { kind = it }
        Spacer(Modifier.height(10.dp))
        Label("Player", Paper.copy(alpha = 0.6f))
        Spacer(Modifier.height(6.dp))
        ChipGrid(meta.players, who) { who = it }
        Spacer(Modifier.height(10.dp))
        TaigaInput(note, { note = it }, meta.noteHint)
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .background(Orange)
                .pointerInput(Unit) {
                    detectTapGestures {
                        onAdd(
                            MatchEvent(
                                id = System.currentTimeMillis().toString(),
                                kind = kind,
                                who = who,
                                note = note.trim(),
                            ),
                        )
                    }
                }
                .padding(vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicText("APPEND EVENT", style = sans(800, 11.sp, Black, tracking = 1.sp))
        }
    }
}

@Composable
fun MatchLogDialog(
    gameKey: String,
    who: String?,
    repo: MatchRepo?,
    onNeedWho: () -> Unit,
    onAutoPool: () -> Unit,
    onAutoLudo: () -> Unit,
    onDismiss: () -> Unit,
    editing: LoggedMatch? = null,
) {
    val meta = GAME_META[gameKey] ?: return
    val haptic = LocalHapticFeedback.current
    val ctx = LocalContext.current

    var title by remember { mutableStateOf(editing?.title ?: "") }
    var margin by remember { mutableStateOf(editing?.margin ?: "") }
    var notes by remember { mutableStateOf(editing?.notes ?: "") }
    var dateIso by remember { mutableStateOf(editing?.date?.takeIf { it.isNotBlank() } ?: todayIso()) }

    // Ranked 4 state (Ludo)
    val ranked = remember { mutableStateListOf<String>().apply { editing?.order?.let { addAll(it) } } }

    // Tally state (Pool, Bingo, RPS, F1, Among Us)
    val counts = remember { mutableStateMapOf<String, Int>().apply { ORDER.forEach { put(it, editing?.scores?.get(it) ?: 0) } } }
    val activePlayers = remember {
        mutableStateMapOf<String, Boolean>().apply {
            ORDER.forEach { p -> put(p, if (editing != null) editing.scores.containsKey(p) else p in meta.players) }
        }
    }

    // Head-to-head state
    val editPair = editing?.scores?.keys?.toList() ?: emptyList()
    var playerA by remember { mutableStateOf(editPair.getOrNull(0) ?: meta.players.getOrElse(0) { "ARYR" }) }
    var playerB by remember { mutableStateOf(editPair.getOrNull(1) ?: meta.players.getOrElse(1) { "ARYK" }) }
    var h2hWinner by remember { mutableStateOf(editing?.winner?.takeIf { it.isNotBlank() } ?: playerA) }

    // Winner-only state
    val winners = remember {
        mutableStateListOf<String>().apply {
            val prior = editing?.winner?.split(" & ")?.filter { it in ORDER }.orEmpty()
            if (prior.isNotEmpty()) addAll(prior) else add(who ?: "ARYR")
        }
    }

    // Draft events
    val draftEvents = remember { mutableStateListOf<MatchEvent>().apply { editing?.events?.let { addAll(it) } } }
    var evKind by remember { mutableStateOf(meta.eventKinds.firstOrNull() ?: "") }
    var evWho by remember { mutableStateOf(who?.takeIf { it in meta.players } ?: meta.players.first()) }
    var evTarget by remember { mutableStateOf("") }
    var evNote by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        AutoStatusIcons()
        Column(
            Modifier
                .fillMaxSize()
                .background(Black)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 20.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                BasicText((if (editing != null) "EDIT · " else "LOG · ") + meta.name.uppercase(), style = sans(700, 12.sp, Orange, tracking = 1.4.sp))
                BasicText(
                    "CLOSE ✕",
                    Modifier.pointerInput(Unit) { detectTapGestures { onDismiss() } }.padding(start = 24.dp, bottom = 8.dp),
                    style = sans(700, 12.sp, Paper.copy(alpha = 0.6f), tracking = 1.2.sp),
                )
            }

            if (editing == null && (gameKey == "pool" || gameKey == "ludo")) {
                Spacer(Modifier.height(14.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .border(1.5.dp, Orange)
                        .pointerInput(gameKey) {
                            detectTapGestures {
                                onDismiss()
                                if (gameKey == "pool") onAutoPool() else onAutoLudo()
                            }
                        }
                        .padding(14.dp),
                ) {
                    Column {
                        ArrowLabel(
                            if (gameKey == "pool") "AUTO-LOG ON BLOOB.IO" else "WATCH LUDO KING",
                            Dir.NE,
                            sans(800, 13.sp, Orange, tracking = 0.8.sp),
                            Orange,
                            20.dp,
                        )
                        Spacer(Modifier.height(4.dp))
                        BasicText(
                            if (gameKey == "pool") "Opens bloob.io inside TAIGA and watches frames & pots automatically."
                            else "Starts a floating pill over Ludo King and reads the results screen with on-device OCR.",
                            style = sans(400, 12.sp, Paper.copy(alpha = 0.7f), line = 17.sp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(22.dp))
            Label("Title (optional)", Paper.copy(alpha = 0.6f))
            Spacer(Modifier.height(6.dp))
            TaigaInput(title, { title = it }, "e.g. Matchday 16 or Session 9")

            Spacer(Modifier.height(18.dp))
            Label("Date", Paper.copy(alpha = 0.6f))
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .weight(1f)
                        .border(1.dp, Paper.copy(alpha = 0.45f))
                        .pointerInput(Unit) {
                            detectTapGestures {
                                val cal = java.util.Calendar.getInstance().apply {
                                    time = try { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(dateIso)!! } catch (e: Exception) { java.util.Date() }
                                }
                                val dlg = android.app.DatePickerDialog(
                                    ctx,
                                    { _, y, mo, d -> dateIso = String.format(java.util.Locale.US, "%04d-%02d-%02d", y, mo + 1, d) },
                                    cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH), cal.get(java.util.Calendar.DAY_OF_MONTH),
                                )
                                dlg.datePicker.maxDate = System.currentTimeMillis()
                                dlg.show()
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                ) {
                    BasicText(labelForDate(dateIso).uppercase() + if (dateIso == todayIso()) " · TODAY" else "", style = sans(700, 12.sp, Paper, tracking = 0.8.sp))
                }
                if (dateIso != todayIso()) {
                    BasicText(
                        "TODAY",
                        Modifier.pointerInput(Unit) { detectTapGestures { dateIso = todayIso() } }.padding(horizontal = 8.dp, vertical = 12.dp),
                        style = sans(700, 11.sp, Orange, tracking = 1.sp),
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            when (meta.mode) {
                ScoreMode.RANKED_4 -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Label("Tap finishing order (1st → 4th)", Orange)
                        if (ranked.isNotEmpty()) {
                            BasicText(
                                "RESET",
                                Modifier.pointerInput(Unit) { detectTapGestures { ranked.clear() } },
                                style = sans(700, 11.sp, Paper.copy(alpha = 0.6f), tracking = 0.8.sp),
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        STAND.forEach { p ->
                            val pos = ranked.indexOf(p)
                            val sel = pos >= 0
                            Box(
                                Modifier
                                    .weight(1f)
                                    .border(1.5.dp, if (sel) Orange else Paper.copy(alpha = 0.4f))
                                    .background(if (sel) Orange else Color.Transparent)
                                    .pointerInput(p) {
                                        detectTapGestures {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            if (p in ranked) ranked.remove(p) else ranked.add(p)
                                        }
                                    }
                                    .padding(vertical = 14.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    BasicText(
                                        if (sel) "#${pos + 1}" else if (ranked.size == STAND.size - 1) "#${STAND.size}" else "—",
                                        style = sans(800, 18.sp, if (sel) Black else Paper.copy(alpha = 0.5f)),
                                    )
                                    BasicText(p, style = sans(700, 11.sp, if (sel) Black else Paper, tracking = 0.6.sp))
                                }
                            }
                        }
                    }
                }

                ScoreMode.PLAYER_TALLY -> {
                    Label("${meta.unitLabel} per player", Orange)
                    Spacer(Modifier.height(10.dp))
                    ORDER.forEach { p ->
                        val on = activePlayers[p] == true
                        val v = counts[p] ?: 0
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp)
                                .border(1.dp, Paper.copy(alpha = if (on) 0.35f else 0.12f))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                Modifier
                                    .weight(1f)
                                    .pointerInput(p) {
                                        detectTapGestures { activePlayers[p] = activePlayers[p] != true }
                                    },
                            ) {
                                BasicText(p, style = sans(800, 16.sp, if (on) Paper else Paper.copy(alpha = 0.35f)))
                                BasicText(
                                    if (on) "PLAYED" else "SAT OUT (TAP TO INCLUDE)",
                                    style = sans(600, 9.sp, if (on) Orange else Paper.copy(alpha = 0.35f), tracking = 0.8.sp),
                                )
                            }
                            if (on) {
                                StepBtn("−") { val c = counts[p] ?: 0; if (c > 0) counts[p] = c - 1 }
                                BasicText(
                                    "$v",
                                    Modifier.width(46.dp),
                                    style = sans(300, 28.sp, Paper, tracking = (-1).sp).copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                                )
                                StepBtn("+") { counts[p] = (counts[p] ?: 0) + 1 }
                            }
                        }
                    }
                }

                ScoreMode.HEAD_TO_HEAD -> {
                    Label("Matchup", Orange)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            BasicText("PLAYER A", style = sans(700, 10.sp, Paper.copy(alpha = 0.6f)))
                            Spacer(Modifier.height(6.dp))
                            ChipGrid(meta.players, playerA) {
                                playerA = it
                                if (playerB == it) playerB = meta.players.first { n -> n != it }
                                h2hWinner = playerA
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    BasicText("PLAYER B", style = sans(700, 10.sp, Paper.copy(alpha = 0.6f)))
                    Spacer(Modifier.height(6.dp))
                    ChipGrid(meta.players.filter { it != playerA }, playerB) {
                        playerB = it
                        if (h2hWinner != playerA && h2hWinner != "DRAW") h2hWinner = playerB
                    }
                    Spacer(Modifier.height(12.dp))
                    Label("Winner", Orange)
                    Spacer(Modifier.height(6.dp))
                    ChipGrid(listOf(playerA, playerB, "DRAW"), h2hWinner) { h2hWinner = it }
                    Spacer(Modifier.height(12.dp))
                    Label("Margin / score (optional)", Paper.copy(alpha = 0.6f))
                    Spacer(Modifier.height(6.dp))
                    TaigaInput(margin, { margin = it }, "e.g. 10 wickets, 3–2, 2–0")
                }

                ScoreMode.WINNER_ONLY -> {
                    Label("Winner(s)", Orange)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ORDER.forEach { p ->
                            val sel = p in winners
                            Box(
                                Modifier
                                    .weight(1f)
                                    .border(1.5.dp, if (sel) Orange else Paper.copy(alpha = 0.4f))
                                    .background(if (sel) Orange else Color.Transparent)
                                    .pointerInput(p) {
                                        detectTapGestures {
                                            if (p in winners) { if (winners.size > 1) winners.remove(p) } else winners.add(p)
                                        }
                                    }
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                BasicText(p, style = sans(800, 13.sp, if (sel) Black else Paper))
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Label("Margin / detail (optional)", Paper.copy(alpha = 0.6f))
                    Spacer(Modifier.height(6.dp))
                    TaigaInput(margin, { margin = it }, "e.g. Season 3, Final 3–2")
                }
            }

            if (meta.eventKinds.isNotEmpty()) {
                Spacer(Modifier.height(22.dp))
                Label("Match events (optional)", Orange)
                Spacer(Modifier.height(8.dp))
                ChipGrid(meta.eventKinds, evKind) { evKind = it }
                Spacer(Modifier.height(8.dp))
                BasicText("WHO", style = sans(700, 10.sp, Paper.copy(alpha = 0.6f), tracking = 0.8.sp))
                Spacer(Modifier.height(6.dp))
                ChipGrid(meta.players, evWho) { evWho = it }
                Spacer(Modifier.height(8.dp))
                BasicText("TARGET (OPTIONAL)", style = sans(700, 10.sp, Paper.copy(alpha = 0.6f), tracking = 0.8.sp))
                Spacer(Modifier.height(6.dp))
                ChipGrid(listOf("NONE") + meta.players.filter { it != evWho }, evTarget.ifBlank { "NONE" }) {
                    evTarget = if (it == "NONE") "" else it
                }
                Spacer(Modifier.height(8.dp))
                TaigaInput(evNote, { evNote = it }, meta.noteHint)
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .border(1.dp, Paper.copy(alpha = 0.45f))
                        .pointerInput(Unit) {
                            detectTapGestures {
                                draftEvents.add(
                                    MatchEvent(
                                        id = "${System.currentTimeMillis()}_${draftEvents.size}",
                                        kind = evKind,
                                        who = evWho,
                                        target = evTarget,
                                        note = evNote.trim(),
                                    ),
                                )
                                evNote = ""
                            }
                        }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText("+ ADD EVENT TO MATCH", style = sans(700, 11.sp, Paper, tracking = 1.sp))
                }

                if (draftEvents.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    draftEvents.forEachIndexed { i, ev ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val tgt = if (ev.target.isNotBlank()) " → ${ev.target}" else ""
                            val nt = if (ev.note.isNotBlank()) " · ${ev.note}" else ""
                            BasicText("• ${ev.kind} · ${ev.who}$tgt$nt", Modifier.weight(1f), style = sans(600, 12.sp, Paper.copy(alpha = 0.85f)))
                            BasicText(
                                "EDIT",
                                Modifier.pointerInput(i) {
                                    detectTapGestures {
                                        // back into the form, so it can be changed and added again
                                        val e = draftEvents[i]
                                        evKind = e.kind.takeIf { it in meta.eventKinds } ?: evKind
                                        evWho = e.who.takeIf { it in meta.players } ?: evWho
                                        evTarget = e.target
                                        evNote = e.note
                                        draftEvents.removeAt(i)
                                    }
                                }.padding(start = 10.dp),
                                style = sans(700, 10.sp, Paper.copy(alpha = 0.7f), tracking = 0.8.sp),
                            )
                            BasicText("✕", Modifier.pointerInput(i) { detectTapGestures { draftEvents.removeAt(i) } }.padding(start = 10.dp), style = sans(700, 12.sp, Orange))
                        }
                    }
                }

            }

            Spacer(Modifier.height(18.dp))
            Label("Match notes (optional)", Paper.copy(alpha = 0.6f))
            Spacer(Modifier.height(6.dp))
            TaigaInput(notes, { notes = it }, "What happened?")

            Spacer(Modifier.height(24.dp))
            val canSave = when (meta.mode) {
                ScoreMode.RANKED_4 -> ranked.size >= STAND.size - 1
                ScoreMode.PLAYER_TALLY -> activePlayers.values.any { it } && (counts.values.sum() > 0 || draftEvents.isNotEmpty())
                ScoreMode.HEAD_TO_HEAD -> true
                ScoreMode.WINNER_ONLY -> winners.isNotEmpty()
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(if (canSave) Orange else Paper.copy(alpha = 0.15f))
                    .pointerInput(canSave, repo) {
                        detectTapGestures {
                            if (!canSave) return@detectTapGestures
                            if (repo == null) {
                                onNeedWho()
                                return@detectTapGestures
                            }
                            val now = System.currentTimeMillis()
                            val built = when (meta.mode) {
                                ScoreMode.RANKED_4 -> {
                                    val fullOrder = ranked + STAND.filter { it !in ranked }
                                    LoggedMatch(
                                        id = now,
                                        game = gameKey,
                                        title = title.trim(),
                                        scores = ludoPointsForOrder(fullOrder),
                                        order = fullOrder,
                                        winner = fullOrder.first(),
                                        notes = notes.trim(),
                                        events = draftEvents.toList(),
                                        by = who ?: "",
                                    )
                                }
                                ScoreMode.PLAYER_TALLY -> {
                                    val sc = ORDER.filter { activePlayers[it] == true }.associateWith { counts[it] ?: 0 }
                                    val top = sc.maxByOrNull { it.value }?.key ?: ""
                                    LoggedMatch(
                                        id = now,
                                        game = gameKey,
                                        title = title.trim(),
                                        scores = sc,
                                        winner = top,
                                        notes = notes.trim(),
                                        events = draftEvents.toList(),
                                        by = who ?: "",
                                    )
                                }
                                ScoreMode.HEAD_TO_HEAD -> {
                                    val sc = when (h2hWinner) {
                                        playerA -> mapOf(playerA to 1, playerB to 0)
                                        playerB -> mapOf(playerA to 0, playerB to 1)
                                        else -> mapOf(playerA to 0, playerB to 0)
                                    }
                                    LoggedMatch(
                                        id = now,
                                        game = gameKey,
                                        title = title.trim().ifBlank { "$playerA vs $playerB" },
                                        scores = sc,
                                        winner = h2hWinner,
                                        margin = margin.trim(),
                                        notes = notes.trim(),
                                        events = draftEvents.toList(),
                                        by = who ?: "",
                                    )
                                }
                                ScoreMode.WINNER_ONLY -> {
                                    val wStr = winners.joinToString(" & ")
                                    LoggedMatch(
                                        id = now,
                                        game = gameKey,
                                        title = title.trim(),
                                        scores = winners.associateWith { 1 },
                                        winner = wStr,
                                        margin = margin.trim(),
                                        notes = notes.trim(),
                                        events = draftEvents.toList(),
                                        by = who ?: "",
                                    )
                                }
                            }
                            val sameDay = editing != null && editing.date == dateIso
                            val match = built.copy(
                                id = editing?.id ?: now,
                                date = dateIso,
                                whenLabel = if (sameDay) editing!!.whenLabel else if (dateIso == todayIso()) nowLabel() else labelForDate(dateIso),
                                at = if (sameDay) editing!!.at else if (dateIso == todayIso()) now else noonMillis(dateIso),
                                source = editing?.source ?: built.source,
                                by = editing?.by?.takeIf { it.isNotBlank() } ?: built.by,
                            )
                            if (editing != null) repo.edit(match) else repo.add(match)
                            onDismiss()
                        }
                    }
                    .padding(vertical = 15.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    if (repo == null) "CLAIM YOUR NAME TO SAVE" else if (editing != null) "SAVE CHANGES" else "SAVE MATCH",
                    style = sans(800, 13.sp, if (canSave) Black else Paper.copy(alpha = 0.4f), tracking = 1.2.sp),
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun StepBtn(label: String, onClick: () -> Unit) {
    val latest by rememberUpdatedState(onClick)
    Box(
        Modifier
            .width(36.dp)
            .height(36.dp)
            .border(1.dp, Paper.copy(alpha = 0.4f))
            .pointerInput(label) { detectTapGestures { latest() } },
        contentAlignment = Alignment.Center,
    ) {
        BasicText(label, style = sans(700, 18.sp, Paper))
    }
}

@Composable
private fun ChipGrid(items: List<String>, selected: String, onSelect: (String) -> Unit) {
    val latest by rememberUpdatedState(onSelect)
    val rows = items.chunked(3)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { item ->
                    val on = item == selected
                    Box(
                        Modifier
                            .weight(1f)
                            .border(1.dp, if (on) Orange else Paper.copy(alpha = 0.35f))
                            .background(if (on) Orange else Color.Transparent)
                            .pointerInput(item) { detectTapGestures { latest(item) } }
                            .padding(vertical = 9.dp, horizontal = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            item.uppercase(),
                            style = sans(700, 10.sp, if (on) Black else Paper, tracking = 0.5.sp),
                            maxLines = 1,
                        )
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun TaigaInput(value: String, onChange: (String) -> Unit, hint: String) {
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            if (value.isEmpty()) {
                BasicText(hint, style = sans(400, 14.sp, Paper.copy(alpha = 0.35f)))
            }
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = sans(600, 15.sp, Paper),
                cursorBrush = SolidColor(Orange),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.35f)))
    }
}
