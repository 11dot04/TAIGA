package app.taiga

import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.graphics.TransformOrigin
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

/** Turns a line of type a quarter turn, keeping its top-left corner where it was placed. */
private fun Modifier.sideways() = graphicsLayer {
    transformOrigin = TransformOrigin(0f, 0f)
    rotationZ = 90f
    translationX = size.height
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

@Composable
private fun DayPoster(m: LoggedMatch, number: Int, onDown: () -> Unit) {
    val winners = winnersOf(m)
    val ludo = m.game == "ludo"
    BoxWithConstraints(Modifier.fillMaxWidth().background(Paper)) {
        val w = maxWidth
        val h = w * 1.55f
        val blockTop = h * 0.56f
        Box(Modifier.fillMaxWidth().height(h)) {
            Box(Modifier.offset(x = 18.dp, y = blockTop).width(w - 18.dp).height(h - blockTop - 18.dp).background(Orange))

            when (winners.size) {
                0 -> Unit
                1 -> DayPortrait(winners[0], w * 0.92f, Modifier.align(Alignment.BottomEnd).padding(bottom = 18.dp))
                else -> {
                    DayPortrait(winners[0], w * 0.62f, Modifier.align(Alignment.BottomStart).padding(start = 18.dp, bottom = 18.dp))
                    DayPortrait(winners[1], w * 0.62f, Modifier.align(Alignment.BottomEnd).padding(bottom = 18.dp))
                }
            }

            Column(Modifier.statusBarsPadding().padding(start = 18.dp, top = 20.dp)) {
                BasicText(
                    if (winners.isEmpty()) "NO WINNER" else if (ludo || m.game == "pool") "MAN OF THE DAY" else "WINNER",
                    style = sans(800, 12.sp, Black, tracking = 1.sp),
                )
                Spacer(Modifier.height(4.dp))
                val name = if (winners.isEmpty()) "—" else winners.joinToString("\n") + "."
                val big = if (winners.size > 1) 56.sp else 88.sp
                BasicText(name, style = sans(800, big, Black, tracking = (-4).sp, line = big))
            }

            val density = LocalDensity.current
            Column(Modifier.offset(x = 18.dp, y = h * 0.30f).sideways()) {
                BasicText((GAME_META[m.game]?.name ?: m.game).uppercase(), style = sans(800, 11.sp, Black, tracking = 0.6.sp))
                BasicText(labelForDate(m.date).uppercase(), style = sans(500, 11.sp, Black, tracking = 0.6.sp))
            }

            // the square at the corner of the block: down to the details
            Box(
                Modifier.offset(x = 18.dp, y = blockTop).size(46.dp).background(Black)
                    .pointerInput(Unit) { detectTapGestures { onDown() } },
                contentAlignment = Alignment.Center,
            ) { Arrow(Dir.S, 22.dp, Paper) }

            Column(Modifier.offset(x = 30.dp, y = h - with(density) { 172.sp.toDp() }).sideways()) {
                BasicText(number.toString().padStart(3, '0'), style = sans(900, 62.sp, Black, tracking = (-2).sp, line = 62.sp), softWrap = false)
                BasicText(if (ludo) "MATCHDAY" else "SESSION", style = sans(800, 10.sp, Black, tracking = 2.sp))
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
    // the days played before the app started logging count too
    val before = remember(m.game) {
        when (m.game) {
            "ludo" -> loadLudo(ctx).md.size
            "pool" -> POOL.size
            else -> 0
        }
    }
    val number = before + 1 + matches.count { it.game == m.game && it.at < m.at }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val posterHeight = remember { intArrayOf(0) }
    Box(Modifier.fillMaxSize().background(Black).pointerInput(Unit) { detectTapGestures { } }) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Box(Modifier.onSizeChanged { posterHeight[0] = it.height }) {
                DayPoster(m, number) { scope.launch { scroll.animateScrollTo(posterHeight[0]) } }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
                Spacer(Modifier.height(24.dp))
                if (m.title.isNotBlank()) {
                    BasicText(m.title, style = sans(800, 26.sp, Paper, tracking = (-0.8).sp, line = 29.sp))
                    Spacer(Modifier.height(10.dp))
                }
                MatchDetail(m, m.game, repo, onEdit, stories, storyStatus, onStory)
                Spacer(Modifier.height(110.dp))
            }
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}
