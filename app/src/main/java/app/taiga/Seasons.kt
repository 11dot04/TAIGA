package app.taiga

import android.content.Context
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

/** Past seasons, standing on a shelf like book spines. */
@Composable
fun SeasonSpines(past: List<GameSeason>, onOpen: (Int) -> Unit) {
    if (past.isEmpty()) return
    Sec(Black) {
        Head("Past", "seasons", Paper, 1)
        Row(
            Modifier.padding(top = 18.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            past.reversed().forEach { s ->
                val fill = if (s.n % 2 == 1) Orange else Paper
                Box(
                    Modifier.width(78.dp).height(280.dp).background(fill)
                        .pointerInput(s.n) { detectTapGestures { onOpen(s.n) } },
                ) {
                    SidewaysText(
                        "SEASON ${seasonNumber(s.n)}",
                        sans(900, 34.sp, Black, tracking = (-1).sp),
                        Modifier.align(Alignment.TopCenter).padding(top = 12.dp),
                    )
                    BasicText(
                        championsOf(s).joinToString("\n"),
                        Modifier.align(Alignment.BottomStart).padding(8.dp),
                        style = sans(800, 14.sp, Black, tracking = (-0.2).sp, line = 16.sp),
                    )
                }
            }
        }
    }
}
