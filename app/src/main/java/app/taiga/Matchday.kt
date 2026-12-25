package app.taiga

import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import kotlinx.coroutines.launch

/*
 * One session on its own page. The top is a poster: the winner's halftone portrait standing across
 * an orange block, their name set large, the session number on its side. Under it, everything the
 * log knows about the day, on black.
 */

/** Who took the day; more than one on a tie. */
internal fun winnersOf(m: LoggedMatch): List<String> {
    if (m.source == "live") return m.winner.split("&", ",").map { it.trim() }.filter { it in ORDER }
    m.order.firstOrNull()?.let { return listOf(it) }
    val best = m.scores.values.maxOrNull() ?: 0
    if (best > 0) return ORDER.filter { m.scores[it] == best }
    return m.winner.split("&", ",").map { it.trim() }.filter { it in ORDER }
}

@Composable
private fun DayPortrait(name: String, width: Dp, modifier: Modifier, fadeLeft: Boolean = false, fadeRight: Boolean = false) {
    // Someone with their own photo gets the poster look (crushed black, orange ghost); the stock dots until it is ready
    val day = rememberDayLayers(LocalAvatars.current[name])
    if (day != null) {
        // the top and the inner side sit inside the poster, so they fade; the foot and the outer side bleed off
        Canvas(
            modifier.size(width, width * (Art.PH / Art.PW))
                .feather(left = if (fadeLeft) 0.16f else 0f, right = if (fadeRight) 0.16f else 0f, top = 0.06f),
        ) {
            drawImage(
                day,
                dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()),
                filterQuality = androidx.compose.ui.graphics.FilterQuality.Low,
            )
        }
        return
    }
    val dots = LocalArt.current.portraits.getValue(name)
    // its own layer, so scrolling never draws the thousands of dots again
    Canvas(modifier.size(width, width * (Art.PH / Art.PW)).graphicsLayer { }) {
        val k = size.width / Art.PW
        var i = 0
        while (i < dots.size) {
            drawCircle(BrandBlack, dots[i + 2] * k, Offset(dots[i] * k, dots[i + 1] * k))
            i += 3
        }
    }
}

/** The second ink of a two-winner print. The first is the app's orange. */
private val RISO_BLUE = Color(0xFF2846D7)

/** What the block behind a two-winner print is: riso yellow, which lets both the orange and the blue show. */
private val RISO_YELLOW = Color(0xFFFFE800)

/** How many times the speckle redraws after the poster opens, at about 12 a second. */
private const val BOIL_STEPS = 36

/**
 * Two winners, printed like a riso poster: each in one ink (orange and blue), laid over each other with a
 * multiply, so where they overlap it goes dark. The second ink drifts in from a little off to one side and
 * settles, and the speckle redraws for a few seconds while it does. The ink layers are made off the main
 * thread; until they are ready the poster shows nothing here, and it is only used when both people have a
 * photo that has been cut out.
 */
@Composable
private fun RisoDuo(a: String, b: String, width: Dp, startPad: Dp, maxHeight: Dp, modifier: Modifier) {
    val avatars = LocalAvatars.current
    val inkA = rememberInkLayers(avatars[a], Orange.toArgb(), 1, fadeLeft = false, fadeRight = true)
    val inkB = rememberInkLayers(avatars[b], RISO_BLUE.toArgb(), 4, fadeLeft = true, fadeRight = false)
    val drift = remember { Animatable(1f) }
    var step by remember { mutableIntStateOf(0) }
    val ready = inkA != null && inkB != null
    LaunchedEffect(ready, a, b) {
        if (!ready) return@LaunchedEffect
        drift.snapTo(1f)
        step = 0
        launch { drift.animateTo(0f, tween(1700, easing = FastOutSlowInEasing)) }
        repeat(BOIL_STEPS) { delay(83); step++ }
    }
    if (inkA == null || inkB == null) return
    // Heads of one size and one height: a tight crop has a big head and a loose one a small head, so each
    // portrait is scaled to the size where both heads are as wide as their average, then the one whose head
    // sits higher is pushed down until the tops of the two heads line up. Their feet bleed off the poster, so
    // nothing floats. Never so big that the hair would run into the name above.
    val ph0 = width * (Art.PH / Art.PW)
    val hA = (avatars[a]?.headFrac ?: 0.4f).coerceIn(0.16f, 0.92f)
    val hB = (avatars[b]?.headFrac ?: 0.4f).coerceIn(0.16f, 0.92f)
    val tA = avatars[a]?.headTop ?: 0.05f
    val tB = avatars[b]?.headTop ?: 0.05f
    val room = maxHeight / ph0
    // Pick a single target head fraction (scaled equally) so both co-winners have identical head sizes
    val baseRatio = kotlin.math.sqrt(hA * hB).coerceIn(0.28f, 0.56f)
    val sA0 = baseRatio / hA
    val sB0 = baseRatio / hB
    // Scale both together by the exact same factor so neither dwarfs the other
    val maxHeadClear = maxOf(sA0 * (1f - tA), sB0 * (1f - tB)).coerceAtLeast(0.01f)
    val grow = minOf(1.35f, room / maxHeadClear, 2.0f / maxOf(sA0, sB0)).coerceAtLeast(0.45f)
    val sA = sA0 * grow
    val sB = sB0 * grow
    Canvas(modifier.fillMaxWidth().height(maxHeight).clipToBounds()) {
        val pw = width.toPx()
        val ph = pw * (Art.PH / Art.PW)
        val foot = size.height
        val topA = foot - ph * sA * (1f - tA)
        val topB = foot - ph * sB * (1f - tB)
        val line = maxOf(topA, topB)
        // the first ink stays put; the second starts a little right and low and eases into place
        val centreA = startPad.toPx() + pw / 2f
        val centreB = size.width - pw / 2f + drift.value * 0.12f * pw
        drawImage(
            inkA[step % 3], dstOffset = IntOffset((centreA - pw * sA / 2f).roundToInt(), (foot - ph * sA + (line - topA)).roundToInt()),
            dstSize = IntSize((pw * sA).roundToInt(), (ph * sA).roundToInt()),
            blendMode = BlendMode.Multiply, filterQuality = FilterQuality.Low,
        )
        drawImage(
            inkB[(step + 1) % 3], dstOffset = IntOffset((centreB - pw * sB / 2f).roundToInt(), (foot - ph * sB + (line - topB) + drift.value * 0.03f * ph).roundToInt()),
            dstSize = IntSize((pw * sB).roundToInt(), (ph * sB).roundToInt()),
            blendMode = BlendMode.Multiply, filterQuality = FilterQuality.Low,
        )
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
    game: String = "",
    onDown: () -> Unit,
) {
    val art = LocalArt.current
    val avatars = LocalAvatars.current
    val density = LocalDensity.current
    var nameBottom by remember { mutableStateOf(0) }
    val posterBg = BrandPaper
    val posterInk = BrandBlack
    BoxWithConstraints(Modifier.fillMaxWidth().background(posterBg)) {
        val w = maxWidth
        val h = w * 1.66f
        val duo = winners.size == 2 && avatars[winners[0]]?.hasMask == true && avatars[winners[1]]?.hasMask == true
        // Keep the accent block tall (~40% of poster height) while still cutting across with paper above and below.
        val blockTop = h * (if (duo) 0.56f else 0.50f)
        val blockH = h * (if (duo) 0.35f else 0.40f)
        val foot = 0.dp // portrait bleeds straight into the black/ink section below
        val under = with(density) { nameBottom.toDp() }
        Box(Modifier.fillMaxWidth().height(h)) {
            Box(Modifier.offset(x = 18.dp, y = blockTop).width(w - 18.dp).height(blockH).background(if (duo) RISO_YELLOW else Orange))

            // as wide as asked, unless the top of the hair would then run into the name
            fun fit(name: String, wanted: Dp): Dp {
                val dots = art.portraits.getValue(name)
                var top = Art.PH
                // a photo has no dot cloud to measure; its subject starts a little below the frame's top
                if (avatars[name] != null) top = Art.PH * 0.08f
                else for (i in dots.indices step 3) if (dots[i + 1] < top) top = dots[i + 1]
                return minOf(wanted, (h - foot - under - 14.dp) * (Art.PW / (Art.PH - top)))
            }
            val singleW = if (winners.size == 1) fit(winners[0], w * 0.92f) else 0.dp
            when (winners.size) {
                0 -> Unit
                1 -> DayPortrait(winners[0], singleW, Modifier.align(Alignment.BottomEnd), fadeLeft = true)
                else -> if (duo) {
                    val pw = minOf(fit(winners[0], w * 0.62f), fit(winners[1], w * 0.62f))
                    RisoDuo(winners[0], winners[1], pw, 18.dp + 46.dp, h - under - 14.dp, Modifier.align(Alignment.BottomStart))
                } else {
                    DayPortrait(winners[0], fit(winners[0], w * 0.62f), Modifier.align(Alignment.BottomStart).padding(start = 18.dp), fadeRight = true)
                    DayPortrait(winners[1], fit(winners[1], w * 0.62f), Modifier.align(Alignment.BottomEnd), fadeLeft = true)
                }
            }
            // Smart signature placement: query the ML Kit subject mask so the ink never collides with the face/ghost.
            if (winners.size == 1) LocalSignatures.current[winners[0]]?.let { sign ->
                val pocket = avatars[winners[0]]?.signaturePocket
                val ph = singleW * (Art.PH / Art.PW)
                val imgLeft = w - singleW
                val imgTop = h - ph
                val sigW: Dp
                val sigX: Dp
                val sigY: Dp
                if (pocket != null) {
                    val roomLeft = imgLeft + singleW * pocket.leftFrac
                    val roomRight = if (pocket.onLeft) imgLeft + singleW * pocket.rightFrac else w - 16.dp
                    val availW = (roomRight - roomLeft).coerceAtLeast(62.dp)
                    sigW = minOf(w * 0.25f, availW)
                    sigX = if (pocket.onLeft) maxOf(52.dp, roomLeft) else (roomRight - sigW).coerceAtLeast(18.dp)
                    sigY = maxOf(under + 18.dp, minOf(blockTop - 42.dp, imgTop + ph * pocket.yFrac))
                } else {
                    // Fallback pocket on the clear left paper beside the caption
                    sigW = w * 0.24f
                    sigX = 56.dp
                    sigY = under + 24.dp
                }
                SignatureInk(
                    sign, posterInk,
                    Modifier.offset(x = sigX, y = sigY).width(sigW).graphicsLayer { rotationZ = -7f },
                    delayMs = 1100,
                )
            }

            Column(
                Modifier.onSizeChanged { nameBottom = it.height }.statusBarsPadding().padding(start = 18.dp, top = 42.dp),
            ) {
                BasicText(kicker, style = geo(700, 11.sp, posterInk, tracking = 1.sp))
                Spacer(Modifier.height(4.dp))
                val big = when (winners.size) { 0, 1 -> 88.sp; 2 -> 54.sp; else -> 40.sp }
                val name = buildAnnotatedString {
                    if (winners.isEmpty()) append("—")
                    winners.forEachIndexed { i, w ->
                        if (i > 0) {
                            withStyle(SpanStyle(fontSize = big * 0.62f, letterSpacing = 0.sp)) { append(" × ") }
                        }
                        append(w)
                    }
                    if (winners.isNotEmpty()) append(".")
                }
                BasicText(name, style = sans(800, big, posterInk, tracking = (-4).sp, line = big))
            }

            // never runs down into the square: shrinks to the room there is
            val captionRoom = blockTop - 8.dp - (under + 12.dp)
            Row(Modifier.offset(x = 18.dp, y = under + 12.dp)) {
                side.reversed().forEachIndexed { i, line ->
                    val chars = line.length.coerceAtLeast(1)
                    val want = 11f
                    val fits = (captionRoom.value / (chars * 0.66f + 1f)).coerceIn(7f, want)
                    SidewaysText(line.uppercase(), sans(if (i == side.lastIndex) 800 else 500, fits.sp, posterInk, tracking = 0.4.sp))
                }
            }

            // Corner game icon box in crisp poster ink (BrandBlack) with paper glyph
            val bInk = if (duo) BrandBlack else OnAccent
            Box(
                Modifier.offset(x = 18.dp, y = blockTop).size(46.dp).background(posterInk)
                    .pointerInput(Unit) { detectTapGestures { onDown() } },
                contentAlignment = Alignment.Center,
            ) { if (game in GLYPHS) Glyph(game, 26.dp, posterBg) else Arrow(Dir.S, 22.dp, posterBg) }

            // Label over figures, both turned a quarter, fitting cleanly inside the accent band.
            val measurer = rememberTextMeasurer()
            val label = measurer.measure(unit, geo(700, 9.sp, bInk, tracking = 2.sp), softWrap = false)
            val digitRoom = (blockH - 46.dp - 22.dp).coerceAtLeast(40.dp)
            val roomPx = with(density) { digitRoom.toPx() }
            var fs = with(density) { (31.dp / 0.727f).toSp() }
            var big = measurer.measure(number, sansNum(900, fs, bInk, tracking = (-1).sp), softWrap = false)
            if (big.size.width > roomPx) {
                fs = fs * (roomPx / big.size.width)
                big = measurer.measure(number, sansNum(900, fs, bInk, tracking = (-1).sp), softWrap = false)
            }
            val labelBase = with(density) { 39.dp.toPx() }
            val length = with(density) { maxOf(big.size.width, label.size.width).toDp() }
            Canvas(Modifier.offset(x = 18.dp, y = blockTop + blockH - 12.dp - length).size(46.dp, length)) {
                // rotated a quarter clockwise: the text's top lands on the right, its start at the top
                rotate(90f, Offset.Zero) {
                    drawText(label, topLeft = Offset(0f, -labelBase - label.firstBaseline))
                    drawText(big, topLeft = Offset(0f, -big.firstBaseline))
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
                    game = m.game,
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
                if (m.game == "ludo" && season?.n == 1 && number == 15) {
                    BasicText("MATCHDAY FIFTEEN", style = sans(800, 12.sp, Orange, tracking = 1.2.sp))
                    Spacer(Modifier.height(8.dp))
                    BasicText(
                        "NIKK went out in a blaze of glory: five wins, two more than the champion himself. Perhaps that was the line of separation. Consistency against chaos.",
                        style = sans(500, 16.sp, Paper, line = 23.sp),
                    )
                    Spacer(Modifier.height(24.dp))
                }
                MatchDetail(m, m.game, if (past) null else repo, onEdit, if (past) null else stories, storyStatus, onStory)
                if (m.date.isNotBlank()) SkyThatNight(m.date)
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
