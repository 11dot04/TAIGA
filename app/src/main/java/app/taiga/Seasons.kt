package app.taiga

import androidx.compose.foundation.border
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Seasons. A season is a run of days; where one stops is a date that three of the four agreed on,
 * so nothing is ever moved or rewritten. The days played before the app (the built-in history) and
 * the logged ones are read as one record.
 */

/** [LoggedMatch.source] of a day that predates the app. It has no log, so nothing about it can change. */
const val RECORD = "record"

val SEASONED = setOf("ludo", "pool")

/** Opens a session's page. */
val LocalOpenDay = compositionLocalOf<(Long) -> Unit> { {} }

class GameSeason(val n: Int, val days: List<LoggedMatch>, val closed: Boolean, val endId: String? = null)

/** Every day of one game, oldest first. Built-in days get negative ids. */
fun record(ctx: Context, game: String, matches: List<LoggedMatch>): List<LoggedMatch> {
    val history = when (game) {
        "ludo" -> loadLudo(ctx).md.mapIndexed { i, d ->
            LoggedMatch(
                id = -(i + 1L), game = game, title = d.t, date = "", whenLabel = d.whenS,
                scores = ludoPointsForOrder(d.order), order = d.order, winner = d.order.first(),
                notes = d.x, source = RECORD, at = i.toLong(),
            )
        }
        "pool" -> POOL.mapIndexed { i, s ->
            val scores = ORDER.indices.mapNotNull { p -> s.v[p]?.let { ORDER[p] to it } }.toMap()
            LoggedMatch(
                id = -(i + 1L), game = game, date = s.d, whenLabel = dayLabel(s.d),
                scores = scores, source = RECORD, at = noonMillis(s.d) + i,
            )
        }
        else -> emptyList()
    }
    return (history + matches.filter { it.game == game }).sortedBy { it.at }
}

/** The last season in the list is the one being played; it may still be empty. */
fun seasonsOf(game: String, record: List<LoggedMatch>, proposals: List<Proposal>): List<GameSeason> {
    val out = mutableListOf<GameSeason>()
    var rest = record
    var n = 1
    if (game == "ludo") {
        // Season 01 was called at matchday fifteen, before the app
        out.add(GameSeason(n++, rest.filter { it.source == RECORD }, closed = true))
        rest = rest.filter { it.source != RECORD }
    }
    proposals.filter { it.action == "end" && it.game == game && it.passed }.sortedBy { it.cut }.forEach { end ->
        val (inside, after) = rest.partition { it.at <= end.cut }
        if (inside.isNotEmpty()) {
            out.add(GameSeason(n++, inside, closed = true, endId = end.id))
            rest = after
        }
    }
    out.add(GameSeason(n, rest, closed = false))
    return out
}

/** Ludo goes to the most points, pool to the most frames. */
fun championsOf(season: GameSeason): List<String> {
    val totals = ORDER.associateWith { p ->
        season.days.sumOf { m -> if (m.order.isNotEmpty()) ludoPointsForOrder(m.order)[p] ?: 0 else m.scores[p] ?: 0 }
    }
    val best = totals.values.maxOrNull() ?: 0
    return if (best > 0) ORDER.filter { totals[it] == best } else emptyList()
}

fun seasonNumber(n: Int) = n.toString().padStart(2, '0')

/** A line of type turned a quarter, taking up the space it actually covers. */
@Composable
fun SidewaysText(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    BasicText(
        text,
        modifier.layout { measurable, _ ->
            val p = measurable.measure(Constraints())
            layout(p.height, p.width) {
                p.placeWithLayer((p.height - p.width) / 2, (p.width - p.height) / 2) { rotationZ = 90f }
            }
        },
        style = style,
        softWrap = false,
    )
}

/** The way into the past seasons from a game's page: one yellow band. */
@Composable
fun PastSeasonsEntry(past: List<GameSeason>, onOpen: () -> Unit) {
    if (past.isEmpty()) return
    Box(
        Modifier.fillMaxWidth().background(Acid).pointerInput(past.size) { detectTapGestures { onOpen() } }
            .padding(horizontal = 18.dp, vertical = 30.dp),
    ) {
        Column {
            BasicText("${past.size} FINISHED", style = sans(800, 11.sp, Black, tracking = 1.4.sp))
            BasicText("Past\nseasons", style = sans(800, 54.sp, Black, tracking = (-2.4).sp, line = 50.sp))
        }
        Box(Modifier.align(Alignment.BottomEnd)) { Arrow(Dir.E, 34.dp, Black) }
    }
}

/**
 * Every finished season as a column of its own, stepping up toward the latest one. Yellow is the
 * season colour; the days stay orange.
 */
@Composable
fun PastSeasonsScreen(game: String, past: List<GameSeason>, onOpen: (Int) -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val unit = if (game == "ludo") "matchday" else "session"
    Box(Modifier.fillMaxSize().background(Black).pointerInput(Unit) { detectTapGestures { } }) {
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(top = 28.dp)) {
            Column(Modifier.padding(horizontal = 18.dp)) {
                BasicText("${GAMES.firstOrNull { it.key == game }?.name ?: game}".uppercase(), style = sans(800, 11.sp, Acid, tracking = 1.4.sp))
                BasicText("Past seasons", style = sans(800, 44.sp, Paper, tracking = (-2).sp, line = 44.sp))
            }
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val tallest = maxHeight - 110.dp
                val n = past.size
                val col = 132.dp
                Row(
                    Modifier.fillMaxSize().horizontalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, bottom = 96.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    past.forEachIndexed { i, s ->
                        val h = tallest * (0.42f + 0.58f * (if (n == 1) 1f else i / (n - 1f)))
                        Box(
                            Modifier.width(col).height(h).background(Acid).pointerInput(s.n) { detectTapGestures { onOpen(s.n) } },
                        ) {
                            SidewaysText(
                                "SEASON ${seasonNumber(s.n)}",
                                sans(900, 38.sp, Black, tracking = (-1).sp),
                                Modifier.align(Alignment.TopStart).padding(start = 6.dp, top = 12.dp),
                            )
                            Column(Modifier.align(Alignment.BottomStart).padding(10.dp)) {
                                BasicText(
                                    championsOf(s).joinToString("\n").ifBlank { "—" },
                                    style = sans(800, 18.sp, Black, tracking = (-0.4).sp, line = 19.sp),
                                )
                                Spacer(Modifier.height(4.dp))
                                BasicText(
                                    "${s.days.size} $unit" + if (s.days.size == 1) "" else "s",
                                    style = sans(700, 10.sp, Black.copy(alpha = 0.7f), tracking = 0.6.sp),
                                )
                            }
                        }
                    }
                    // The season being played now: an empty column to grow into
                    Box(Modifier.width(col).height(tallest).border(1.5.dp, Acid)) {
                        SidewaysText(
                            "SEASON ${seasonNumber((past.maxOfOrNull { it.n } ?: 0) + 1)}",
                            sans(900, 38.sp, Acid, tracking = (-1).sp),
                            Modifier.align(Alignment.TopStart).padding(start = 6.dp, top = 12.dp),
                        )
                        BasicText("RUNNING", Modifier.align(Alignment.BottomStart).padding(10.dp), style = sans(800, 11.sp, Acid, tracking = 1.4.sp))
                    }
                }
            }
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}
