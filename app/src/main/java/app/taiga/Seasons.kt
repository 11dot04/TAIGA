package app.taiga

import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.Canvas
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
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

/** Shared snapshot of online hand cricket tournaments (`handtour`). */
val LocalHandTours = compositionLocalOf<List<Pair<String, Map<String, Any?>>>> { emptyList() }

/** Shared snapshot of async Dots & Boxes matches (`dotsboxes`). */
val LocalDotsBoxes = compositionLocalOf<List<DbGame>> { emptyList() }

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

/** Converts completed online hand-cricket tournaments (>= 3 players) into closed season entries. */
fun handTourSeasons(handTours: List<Pair<String, Map<String, Any?>>>): List<GameSeason> {
    val builtIn = GAMES.firstOrNull { it.key == "handc" }?.total ?: 0
    return handTours
        .mapNotNull { (id, doc) ->
            val champ = Tourney.completedChampion(doc) ?: return@mapNotNull null
            val at = (doc["at"] as? Number)?.toLong() ?: id.toLongOrNull() ?: 0L
            val scores = ORDER.associateWith { if (it == champ) 1 else 0 }
            val match = LoggedMatch(
                id = at,
                game = "handc",
                title = "Tourney",
                scores = scores,
                winner = champ,
                source = "tour",
                at = at,
            )
            at to match
        }
        .sortedBy { it.first }
        .mapIndexed { idx, (_, match) ->
            GameSeason(n = builtIn + idx + 1, days = listOf(match), closed = true)
        }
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

/** The way into the past seasons from a game's page: one paper band. */
@Composable
fun PastSeasonsEntry(past: List<GameSeason>, onOpen: () -> Unit) {
    if (past.isEmpty()) return
    Box(
        Modifier.fillMaxWidth().background(Paper).pointerInput(past.size) { detectTapGestures { onOpen() } }
            .padding(horizontal = 18.dp, vertical = 30.dp),
    ) {
        Column {
            BasicText("${past.size} FINISHED", style = geo(700, 10.sp, Orange, tracking = 1.4.sp))
            BasicText("Past\nseasons", style = sans(800, 54.sp, Black, tracking = (-2.4).sp, line = 50.sp))
        }
        Box(Modifier.align(Alignment.BottomEnd)) { Arrow(Dir.E, 34.dp, Black) }
    }
}

/**
 * Text that reads upward, from the bottom. Its box is as wide as the capitals are tall, so two lines
 * sit side by side with an even gap and no empty line space between them.
 */
@Composable
private fun UpText(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val r = measurer.measure(text, style, softWrap = false)
    val capH = with(density) { style.fontSize.toPx() } * 0.73f
    Canvas(modifier.size(with(density) { capH.toDp() }, with(density) { r.size.width.toDp() })) {
        rotate(-90f, Offset.Zero) { drawText(r, topLeft = Offset(-r.size.width.toFloat(), -(r.firstBaseline - capH))) }
    }
}

/**
 * Every finished season on one yellow screen: the season and its champion as two huge lines that
 * read upward from the bottom edge, one longer than the other. Tap a pair to open that season.
 */
@Composable
fun PastSeasonsScreen(game: String, past: List<GameSeason>, onOpen: (Int) -> Unit, onBack: () -> Unit) {
    var picked by remember { mutableStateOf<GameSeason?>(null) }
    var shown by remember { mutableStateOf<GameSeason?>(null) }
    BackHandler { if (picked != null) picked = null else onBack() }
    val p by animateFloatAsState(if (picked != null) 1f else 0f, spring(dampingRatio = 0.82f, stiffness = 260f), label = "rail")
    BoxWithConstraints(Modifier.fillMaxSize().background(Black).pointerInput(Unit) { detectTapGestures { } }) {
        val full = maxWidth
        val fullH = maxHeight
        // the record underneath, uncovered as the card slides into a rail
        shown?.let { s ->
            Column(Modifier.fillMaxSize().statusBarsPadding().padding(start = 90.dp, end = 18.dp, top = 24.dp)) {
                BasicText(seasonNumber(s.n), style = sans(900, 150.sp, Orange, tracking = (-8).sp), softWrap = false)
                BasicText(
                    when (game) {
                        "handc" -> "Completed tourney"
                        "ludo" -> "${s.days.size} matchday" + if (s.days.size == 1) "" else "s"
                        else -> "${s.days.size} session" + if (s.days.size == 1) "" else "s"
                    },
                    style = sans(500, 16.sp, Paper),
                )
                Spacer(Modifier.height(28.dp))
                ORDER.map { n -> n to s.days.sumOf { m -> if (m.order.isNotEmpty()) ludoPointsForOrder(m.order)[n] ?: 0 else m.scores[n] ?: 0 } }
                    .sortedByDescending { it.second }
                    .forEachIndexed { i, (n, score) ->
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.25f)))
                        Row(
                            Modifier.fillMaxWidth().graphicsLayer {
                                val t = (p * 2f - 0.6f - i * 0.15f).coerceIn(0f, 1f)
                                alpha = t; translationY = (1f - t) * 30.dp.toPx()
                            }.padding(vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            BasicText(n, style = sans(if (i == 0) 900 else 300, 30.sp, if (i == 0) Orange else Paper))
                            BasicText("$score", style = sans(800, 30.sp, Paper))
                        }
                    }
                BasicText("Full record", Modifier.pointerInput(s.n) { detectTapGestures { onOpen(s.n) } }.padding(vertical = 18.dp), style = sans(800, 16.sp, Orange))
            }
        }
        val spineW = 72.dp
        val pp = p.coerceIn(0f, 1f)
        val sheetW = full - (full - spineW) * pp
        val big = sans(900, 62.sp, OnAccent, tracking = (-2.6).sp, line = 56.sp)
        Box(Modifier.width(sheetW).fillMaxHeight().clipToBounds().background(Orange)) {
            Box(
                Modifier.wrapContentWidth(Alignment.Start, unbounded = true).width(full).fillMaxHeight()
                    .graphicsLayer { alpha = (1f - pp * 2f).coerceIn(0f, 1f) },
            ) {
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 18.dp, vertical = 22.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    ArrowsMark(30.dp, OnAccent)
                    Column(horizontalAlignment = Alignment.End) {
                        BasicText("${GAMES.firstOrNull { it.key == game }?.name ?: game}".uppercase(), style = sans(800, 11.sp, OnAccent, tracking = 1.4.sp))
                        BasicText("PAST SEASONS", style = sans(800, 11.sp, OnAccent.copy(alpha = 0.65f), tracking = 1.4.sp))
                    }
                }
                if (past.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                        BasicText("No finished seasons yet.", style = sans(600, 15.sp, OnAccent.copy(alpha = 0.78f)))
                    }
                } else {
                    Row(
                        Modifier.fillMaxSize()
                            .horizontalScroll(rememberScrollState(), reverseScrolling = true)
                            .padding(start = 18.dp, end = 18.dp, bottom = 110.dp),
                        horizontalArrangement = Arrangement.spacedBy(34.dp, Alignment.End),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        past.forEach { s ->
                            val isHidden = shown?.n == s.n && pp > 0.001f
                            Row(
                                Modifier
                                    .graphicsLayer { alpha = if (isHidden) 0f else 1f }
                                    .pointerInput(s.n) { detectTapGestures { if (picked == null) { picked = s; shown = s } } },
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Bottom,
                            ) {
                                UpText("SEASON ${seasonNumber(s.n)}", big)
                                UpText(championsOf(s).joinToString(" × ").ifBlank { "—" }, big)
                            }
                        }
                    }
                }
            }
            // Active pair keeps identical upward orientation: SEASON slides up into the spine, champion slides down off screen.
            shown?.takeIf { pp > 0.001f }?.let { s ->
                val seasonText = "SEASON ${seasonNumber(s.n)}"
                val champText = championsOf(s).joinToString(" × ").ifBlank { "—" }
                val density = LocalDensity.current
                val capH = with(density) { (62.sp.toPx() * 0.73f).toDp() }
                val gap = 10.dp
                // Approximate end X matching the right-aligned pair when picked from the bottom-right
                val restSeasonX = full - 18.dp - capH - gap - capH
                val targetSeasonX = (spineW - capH) / 2f
                val seasonX = restSeasonX + (targetSeasonX - restSeasonX) * pp
                val seasonScale = 1f - 0.28f * pp
                val restBottom = 110.dp
                val spineUpShift = fullH * 0.26f
                Box(
                    Modifier.align(Alignment.BottomStart)
                        .graphicsLayer {
                            translationX = seasonX.toPx()
                            translationY = (-restBottom - spineUpShift * pp).toPx()
                            scaleX = seasonScale
                            scaleY = seasonScale
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                        },
                ) {
                    UpText(seasonText, big)
                }
                Box(
                    Modifier.align(Alignment.BottomStart)
                        .graphicsLayer {
                            translationX = (restSeasonX + capH + gap).toPx()
                            translationY = (-restBottom + fullH * 0.75f * pp).toPx()
                            alpha = (1f - pp * 1.4f).coerceIn(0f, 1f)
                        },
                ) {
                    UpText(champText, big)
                }
            }
        }
        BackPill({ if (picked != null) picked = null else onBack() }, Modifier.align(Alignment.BottomStart))
    }
}
