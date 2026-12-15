package app.taiga

import androidx.activity.compose.BackHandler
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/*
 * One session on its own page. The top is a poster: the winner's halftone portrait standing across
 * an orange block, their name set large, the session number on its side. Under it, everything the
 * log knows about the day, on black.
 */

/** Who took the day; more than one on a tie. */
internal fun winnersOf(m: LoggedMatch): List<String> {
    m.order.firstOrNull()?.let { return listOf(it) }
    val best = m.scores.values.maxOrNull() ?: 0
    if (best > 0) return ORDER.filter { m.scores[it] == best }
    return m.winner.split("&", ",").map { it.trim() }.filter { it in ORDER }
}

@Composable
private fun DayPortrait(name: String, width: Dp, modifier: Modifier) {
    val dots = LocalArt.current.portraits.getValue(name)
    // its own layer, so scrolling never draws the thousands of dots again
    Canvas(modifier.size(width, width * (Art.PH / Art.PW)).graphicsLayer { }) {
        val k = size.width / Art.PW
        var i = 0
        while (i < dots.size) {
            drawCircle(Black, dots[i + 2] * k, Offset(dots[i] * k, dots[i + 1] * k))
            i += 3
        }
    }
}

/**
 * The top of a session's or a season's page: portrait across an orange block, name set large, and
 * the number on its side in a strip exactly as wide as the square above it.
 */
@Composable
internal fun WinnerPoster(
    kicker: String,
    winners: List<String>,
    side: List<String>,
    number: String,
    unit: String,
    onDown: () -> Unit,
) {
    val art = LocalArt.current
    val density = LocalDensity.current
    var nameBottom by remember { mutableStateOf(0) }
    BoxWithConstraints(Modifier.fillMaxWidth().background(Paper)) {
        val w = maxWidth
        val h = w * 1.55f
        val blockTop = h * 0.56f
        val foot = 18.dp
        val under = with(density) { nameBottom.toDp() }
        Box(Modifier.fillMaxWidth().height(h)) {
            Box(Modifier.offset(x = 18.dp, y = blockTop).width(w - 18.dp).height(h - blockTop - foot).background(Orange))

            // as wide as asked, unless the top of the hair would then run into the name
            fun fit(name: String, wanted: Dp): Dp {
                val dots = art.portraits.getValue(name)
                var top = Art.PH
                for (i in dots.indices step 3) if (dots[i + 1] < top) top = dots[i + 1]
                return minOf(wanted, (h - foot - under - 12.dp) * (Art.PW / (Art.PH - top)))
            }
            when (winners.size) {
                0 -> Unit
                1 -> DayPortrait(winners[0], fit(winners[0], w * 0.92f), Modifier.align(Alignment.BottomEnd).padding(bottom = foot))
                else -> {
                    DayPortrait(winners[0], fit(winners[0], w * 0.62f), Modifier.align(Alignment.BottomStart).padding(start = 18.dp, bottom = foot))
                    DayPortrait(winners[1], fit(winners[1], w * 0.62f), Modifier.align(Alignment.BottomEnd).padding(bottom = foot))
                }
            }

            Column(
                Modifier.onSizeChanged { nameBottom = it.height }.statusBarsPadding().padding(start = 18.dp, top = 20.dp),
            ) {
                BasicText(kicker, style = sans(800, 12.sp, Black, tracking = 1.sp))
                Spacer(Modifier.height(4.dp))
                val name = if (winners.isEmpty()) "—" else winners.joinToString("\n") + "."
                val big = if (winners.size > 1) 56.sp else 88.sp
                BasicText(name, style = sans(800, big, Black, tracking = (-4).sp, line = big))
            }

            Row(Modifier.offset(x = 18.dp, y = under + 12.dp)) {
                side.reversed().forEachIndexed { i, line ->
                    SidewaysText(line.uppercase(), sans(if (i == side.lastIndex) 800 else 500, 11.sp, Black, tracking = 0.6.sp))
                }
            }

            // the square at the corner of the block: down to the details
            Box(
                Modifier.offset(x = 18.dp, y = blockTop).size(46.dp).background(Black)
                    .pointerInput(Unit) { detectTapGestures { onDown() } },
                contentAlignment = Alignment.Center,
            ) { Arrow(Dir.S, 22.dp, Paper) }

            // Figures whose cap height is the square's width, so both edges line up with it
            val measurer = rememberTextMeasurer()
            val size = with(density) { (46.dp / 0.727f).toSp() }
            val big = measurer.measure(number, sans(900, size, Black, tracking = (-1).sp), softWrap = false)
            val small = measurer.measure(unit, sans(800, 11.sp, Black, tracking = 2.sp), softWrap = false)
            val gap = with(density) { 10.dp.toPx() }
            val length = with(density) { (big.size.width + gap + small.size.width).toDp() }
            Canvas(Modifier.offset(x = 18.dp, y = h - foot - 14.dp - length).size(46.dp, length)) {
                rotate(90f, Offset.Zero) {
                    drawText(big, topLeft = Offset(0f, -big.firstBaseline))
                    drawText(small, topLeft = Offset(big.size.width + gap, -small.firstBaseline))
                }
            }
        }
    }
}

@Composable
fun MatchdayScreen(
    m: LoggedMatch,
    matches: List<LoggedMatch>,
    repo: MatchRepo?,
    onEdit: (LoggedMatch) -> Unit,
    stories: Map<Long, MatchStory>?,
    storyStatus: Map<Long, String>,
    onStory: (LoggedMatch) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val votes = LocalVotes.current
    val past = m.source == RECORD
    val seasons = remember(m.game, matches, votes.proposals) {
        if (m.game in SEASONED) seasonsOf(m.game, record(ctx, m.game, matches), votes.proposals) else emptyList()
    }
    val season = seasons.firstOrNull { s -> s.days.any { it.id == m.id } }
    val days = season?.days ?: record(ctx, m.game, matches)
    val number = days.indexOfFirst { it.id == m.id } + 1
    val winners = winnersOf(m)
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val posterHeight = remember { intArrayOf(0) }
    Box(Modifier.fillMaxSize().background(Black).pointerInput(Unit) { detectTapGestures { } }) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Box(Modifier.onSizeChanged { posterHeight[0] = it.height }) {
                WinnerPoster(
                    kicker = if (winners.isEmpty()) "NO WINNER" else if (m.game in SEASONED) "MAN OF THE DAY" else "WINNER",
                    winners = winners,
                    side = listOfNotNull(
                        (GAMES.firstOrNull { it.key == m.game }?.name ?: m.game) + (season?.let { " · Season ${seasonNumber(it.n)}" } ?: ""),
                        if (m.date.isBlank()) m.whenLabel else labelForDate(m.date),
                    ),
                    number = number.toString().padStart(3, '0'),
                    unit = if (m.game == "ludo") "MATCHDAY" else "SESSION",
                ) { scope.launch { scroll.animateScrollTo(posterHeight[0]) } }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
                Spacer(Modifier.height(24.dp))
                if (m.title.isNotBlank()) {
                    BasicText(m.title, style = sans(800, 26.sp, Paper, tracking = (-0.8).sp, line = 29.sp))
                    Spacer(Modifier.height(10.dp))
                }
                votes.proposals.filter { it.match == m.id && it.game == m.game && !(it.action == "end" && it.passed) }
                    .forEach { VoteStrip(it) }
                MatchDetail(m, m.game, if (past) null else repo, onEdit, if (past) null else stories, storyStatus, onStory)
                if (season != null) SeasonBreak(m, season, votes)
                Spacer(Modifier.height(110.dp))
            }
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}

/** "The season ended here" on a day of the running season; "reopen" on the day one was ended. */
@Composable
private fun SeasonBreak(m: LoggedMatch, season: GameSeason, votes: Votes) {
    val me = votes.me ?: return
    val ends = votes.proposals.filter { it.action == "end" && it.game == m.game }
    val here = ends.firstOrNull { it.id == season.endId && it.match == m.id }
    val label = when {
        here != null && votes.proposals.none { it.action == "reopen" && it.target == here.id } -> "REOPEN THIS SEASON"
        !season.closed && ends.none { !it.passed } -> "SEASON ${seasonNumber(season.n)} ENDED HERE"
        else -> return
    }
    var sure by remember(m.id, label) { mutableStateOf(false) }
    Spacer(Modifier.height(30.dp))
    Box(
        Modifier.fillMaxWidth().border(1.5.dp, Paper.copy(alpha = 0.5f))
            .pointerInput(m, label, sure, here?.id) {
                detectTapGestures {
                    if (!sure) {
                        sure = true
                    } else if (here != null) {
                        Cloud.propose(Proposal("reopen", here.id, m.game, m.id, me))
                    } else {
                        Cloud.propose(Proposal("end", "${m.game}_${m.id}", m.game, m.id, me, cut = m.at))
                    }
                }
            }
            .padding(vertical = 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(if (sure) "SURE? TWO OTHERS MUST AGREE" else label, style = sans(800, 12.sp, Paper, tracking = 1.2.sp))
    }
}
