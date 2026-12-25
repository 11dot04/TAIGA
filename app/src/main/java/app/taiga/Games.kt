package app.taiga

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.withStyle
import kotlinx.coroutines.delay

/** Players in the order the catalogue uses. */
val ORDER = listOf("ARYR", "ARYK", "NIKK", "AYUR")

class GameDef(
    val key: String,
    val name: String,     // short name, as on the catalogue
    val unit: String,
    val total: Int,
    val noun: String,
    val cup: Int,         // index into Art.cups
    val slot: Int,        // where the total sits among the five cells
    val v: Map<String, Int>,
    val school: Boolean = false,
    /** Only games for three or more players have a row on the Games tab. */
    val onTab: Boolean = true,
)

val GAMES = listOf(
    GameDef("ludo", "Ludo", "days", 15, "points", 0, 4, mapOf("ARYR" to 28, "ARYK" to 27, "NIKK" to 27, "AYUR" to 23)),
    GameDef("pool", "Pool", "frames", 79, "frames", 1, 0, mapOf("ARYR" to 39, "ARYK" to 17, "NIKK" to 23, "AYUR" to 0)),
    GameDef("bingo", "Bingo", "rounds", 8, "rounds won", 2, 2, mapOf("ARYR" to 5, "ARYK" to 2, "NIKK" to 1)),
    GameDef("rps", "RPS", "games", 7, "wins", 3, 4, mapOf("ARYR" to 5, "ARYK" to 1, "NIKK" to 1)),
    GameDef("cricket", "Cricket", "matches", 3, "wins", 4, 1, mapOf("ARYR" to 1, "ARYK" to 0, "NIKK" to 2)),
    GameDef("race1", "F1", "races", 9, "races won", 5, 3, mapOf("ARYR" to 4, "ARYK" to 5, "NIKK" to 0)),
    GameDef("among", "Among Us", "impostor wins", 4, "impostor wins", 6, 0, mapOf("ARYR" to 1, "ARYK" to 1, "NIKK" to 1, "AYUR" to 1), onTab = false),
    GameDef("pfl", "Pen fight", "seasons", 6, "titles", 7, 2, mapOf("ARYR" to 3, "ARYK" to 0, "NIKK" to 3, "AYUR" to 0), school = true),
    GameDef("handc", "Hand cricket", "tourneys", 2, "titles", 8, 4, mapOf("ARYR" to 0, "ARYK" to 2, "NIKK" to 0, "AYUR" to 1), school = true),
    GameDef("dots", "Dots & Boxes", "matches", 0, "wins", 4, 2, mapOf("ARYR" to 0, "ARYK" to 0, "NIKK" to 0, "AYUR" to 0)),
    GameDef("duel", "Duel series", "fixtures", 11, "fixtures won", 6, 3, mapOf("ARYR" to 7, "ARYK" to 4), onTab = false),
    GameDef("digit", "Digit war", "season", 1, "titles", 9, 1, mapOf("ARYR" to 1, "ARYK" to 0, "NIKK" to 0, "AYUR" to 0), school = true),
)

private val NUM_WORDS = listOf("NO", "ONE", "TWO", "THREE", "FOUR", "FIVE", "SIX", "SEVEN", "EIGHT", "NINE", "TEN", "ELEVEN", "TWELVE")

@Composable
fun GamesScreen(
    who: String?,
    art: Art,
    active: Boolean,
    matches: List<LoggedMatch> = emptyList(),
    onOpen: (String) -> Unit,
    onWho: () -> Unit,
    onHold: (String) -> Unit = {},
    onLog: (String) -> Unit = {},
    onAutoPool: () -> Unit = {},
    onAutoLudo: () -> Unit = {},
    onPlayLudo: () -> Unit = {},
    onDotsBoxes: () -> Unit = {},
    onDailyWord: () -> Unit = {},
    onPool3D: () -> Unit = {},
    onSignalRoom: () -> Unit = {},
) {
    val haptic = LocalHapticFeedback.current
    val handTours = LocalHandTours.current
    val dotsGames = LocalDotsBoxes.current
    val games = remember(matches, handTours, dotsGames) { liveGames(matches, handTours, dotsGames).filter { it.onTab } }
    Column(Modifier.fillMaxSize().background(SheetBg).statusBarsPadding().verticalScroll(rememberScrollState())) {
        // The poster
        Poster(listOf("WHO", "KEEPS—", "WINNING"), SheetInk)
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 22.dp), verticalAlignment = Alignment.Bottom) {
            BasicText("${NUM_WORDS.getOrElse(games.size) { games.size.toString() }} GAMES ON FILE. TAP A ROW\nFOR THE WHOLE RECORD.", Modifier.weight(1f), style = sans(700, 14.sp, SheetInk, tracking = (-0.2).sp, line = 18.sp))
            BasicText("TGA", style = sans(800, 14.sp, SheetInk, tracking = (-0.2).sp))
        }

        PlaySection(onHand = { HandLive.open = true }, onLudo = onPlayLudo, onPool = onAutoPool, onWatcher = onAutoLudo, onDotsBoxes = onDotsBoxes, onDailyWord = onDailyWord, onPool3D = onPool3D, onSignalRoom = onSignalRoom)

        // Your record, up front
        if (who == null) {
            ArrowLabel(
                "WHO ARE YOU? TAP TO SEE YOUR RECORD", Dir.E, sans(700, 12.sp, Orange, tracking = 1.2.sp), Orange, 22.dp,
                Modifier.padding(horizontal = 18.dp).pointerInput(Unit) { detectTapGestures { onWho() } }.padding(vertical = 6.dp),
            )
            Spacer(Modifier.height(14.dp))
        } else {
            Label("Your record · $who", Orange, Modifier.padding(horizontal = 18.dp))
            Spacer(Modifier.height(10.dp))
            val mine = games.filter { it.v.containsKey(who) }.sortedByDescending { it.v[who] }
            BrowseStrip(mine.size, 96.dp, Modifier.padding(horizontal = 18.dp)) { i ->
                val g = mine[i]
                val x = g.v.getValue(who)
                val lead = x > 0 && g.v.values.none { it > x }
                val cardBg = if (lead) Orange else if (x > 0) SheetInk else Stone
                val ink = if (lead) OnAccent else if (x > 0) SheetBg else BrandBlack
                Column(
                    Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp))
                        .pointerInput(g.key) { detectTapGestures(onLongPress = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onHold(g.key) }) { onOpen(g.key) } }
                        .background(cardBg)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .wrapContentWidth(Alignment.Start, unbounded = true),
                ) {
                    BasicText("$x", style = sans(800, 28.sp, ink, tracking = (-1).sp), softWrap = false, maxLines = 1)
                    BasicText(g.name.uppercase(), style = sans(700, 10.sp, ink, tracking = 0.8.sp), softWrap = false, maxLines = 1)
                }
            }
            Spacer(Modifier.height(22.dp))
        }

        // Legend
        Row(Modifier.padding(horizontal = 18.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                PlusMark(12.dp, Orange)
                BasicText("LEADS", style = sans(700, 13.sp, SheetInk, tracking = (-0.2).sp))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Arrow(Dir.E, 14.dp, SheetInk)
                BasicText("NEXT", style = sans(700, 13.sp, SheetInk, tracking = (-0.2).sp))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                CrossMark(11.dp, Stone)
                BasicText("THE REST", style = sans(700, 13.sp, SheetInk, tracking = (-0.2).sp))
            }
        }
        Spacer(Modifier.height(10.dp))

        var school = false
        games.forEachIndexed { i, g ->
            if (g.school && !school) {
                school = true
                Row(Modifier.padding(start = 18.dp, top = 26.dp, bottom = 10.dp)) {
                    BasicText(buildLead("From the "), style = sans(400, 22.sp, SheetInk, tracking = (-0.6).sp))
                }
            }
            CatalogueRow(i, g, who, art, onOpen, onHold)
        }
        Spacer(Modifier.height(40.dp))
    }
}

private fun buildLead(s: String) = androidx.compose.ui.text.buildAnnotatedString {
    withStyle(androidx.compose.ui.text.SpanStyle(fontFamily = Sans, fontWeight = androidx.compose.ui.text.font.FontWeight(800))) { append(s + "School days") }
}

@Composable
private fun CatalogueRow(idx: Int, g: GameDef, who: String?, art: Art, onOpen: (String) -> Unit, onHold: (String) -> Unit) {
    val haptic = LocalHapticFeedback.current
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(idx * 45L); a.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 150f)) }
    val all = g.v.values
    Column(
        Modifier.fillMaxWidth().pointerInput(g.key) {
            detectTapGestures(onLongPress = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onHold(g.key) }) { onOpen(g.key) }
        },
    ) {
        Spacer(Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(1.dp).background(SheetInk.copy(alpha = 0.22f)))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 18.dp)
                .graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 24.dp.toPx() },
            verticalAlignment = Alignment.Top,
        ) {
            val cells = ORDER.map<String, @Composable () -> Unit> { n ->
                {
                    val x = g.v[n]
                    Column(Modifier.weight(1f).padding(horizontal = 2.dp)) {
                        if (x == null) Spacer(Modifier.height(62.dp)) else {
                            val better = all.count { it > x }
                            val col = if (x == 0) Stone else if (better == 0) Orange else if (better == 1) SheetInk else Stone
                            Canvas(Modifier.fillMaxWidth().height(62.dp)) { cup(art.cups[g.cup], col, outline = x == 0) }
                            Spacer(Modifier.height(6.dp))
                            Row(Modifier.fillMaxWidth()) {
                                BasicText(n, Modifier.weight(1f), style = sans(700, 10.sp, if (n == who) Orange else SheetInk, tracking = (-0.1).sp))
                                BasicText("$x", style = sans(700, 10.sp, if (n == who) Orange else SheetInk))
                            }
                        }
                    }
                }
            }.toMutableList()
            cells.add(g.slot, {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    BasicText("${g.total}", style = sansNum(300, if ("${g.total}".length > 2) 40.sp else 52.sp, SheetInk, tracking = (-2.5).sp, line = 62.sp), softWrap = false)
                    Spacer(Modifier.height(4.dp))
                    BasicText(g.name, style = sans(600, 10.sp, SheetInk).copy(textAlign = TextAlign.Center), maxLines = 1)
                    BasicText(g.unit, style = sans(500, 10.sp, SheetInk.copy(alpha = 0.6f)).copy(textAlign = TextAlign.Center), maxLines = 1)
                }
            })
            cells.forEach { it() }
        }
    }
}

/** The page for one game, without the back button, so the deck can show it as a card. */
@Composable
fun GameBody(
    key: String,
    who: String?,
    scrollable: Boolean = true,
    matches: List<LoggedMatch> = emptyList(),
    repo: MatchRepo? = null,
    onLog: (String) -> Unit = {},
    onAutoPool: () -> Unit = {},
    onAutoLudo: () -> Unit = {},
    onOpenLog: (Long?) -> Unit = {},
    onOpenPast: () -> Unit = {},
    onPlayLudo: () -> Unit = {},
) {
    Column(Modifier.fillMaxSize().background(Black).verticalScroll(rememberScrollState(), enabled = scrollable)) {
        if (key != "handc") {
            Spacer(Modifier.statusBarsPadding())
            Spacer(Modifier.height(24.dp))
        }
        when (key) {
            "pool", "ludo" -> SeasonedGame(key, who, matches, onOpenPast, onPlayLudo)
            "race1" -> F1View(matches)
            "among" -> AmongView(matches)
            "rps" -> RpsView()
            "bingo" -> BingoView(matches)
            "cricket" -> CricketView(matches)
            "pfl" -> PflView()
            "handc" -> {
                PlayTile(Modifier.fillMaxWidth().statusBarsPadding(), "handc") { HandLive.open = true }
                HandView(); HandStats(matches)
                PastSeasonsEntry(handTourSeasons(LocalHandTours.current), onOpenPast)
            }
            "dots" -> DotsBoxesView(LocalDotsBoxes.current)
            "digit" -> DigitView()
            "duel" -> DuelView(matches)
        }
        MatchHistorySection(
            gameKey = key,
            matches = matches,
            repo = repo,
            onLogNew = { onLog(key) },
            onAutoLaunch = when (key) {
                "pool" -> onAutoPool
                "ludo" -> onAutoLudo
                "handc" -> ({ HandLive.open = true })
                else -> null
            },
            autoLabel = when (key) { "pool" -> "BLOOB.IO"; "handc" -> "PLAY LIVE"; else -> "WATCH LUDO" },
            onOpenLog = onOpenLog,
        )
        Spacer(Modifier.height(96.dp))
    }
}

@Composable
fun GameDetail(
    key: String,
    who: String?,
    art: Art,
    wipe: Boolean = true,
    matches: List<LoggedMatch> = emptyList(),
    repo: MatchRepo? = null,
    onLog: (String) -> Unit = {},
    onAutoPool: () -> Unit = {},
    onAutoLudo: () -> Unit = {},
    onEdit: (LoggedMatch) -> Unit = {},
    stories: Map<Long, MatchStory>? = null,
    storyStatus: Map<Long, String> = emptyMap(),
    onStory: (LoggedMatch) -> Unit = {},
    onHold: (String) -> Unit = {},
    onPlayLudo: () -> Unit = {},
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val haptic = LocalHapticFeedback.current
    var logOpen by remember { mutableStateOf(false) }
    var dayId by remember { mutableStateOf<Long?>(null) }
    var seasonOpen by remember { mutableStateOf<Int?>(null) }
    var pastOpen by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val votes = LocalVotes.current
    CompositionLocalProvider(LocalOpenDay provides { id: Long -> dayId = id }) {
    Box(
        Modifier.fillMaxSize().background(Black).pointerInput(key) {
            // holding any quiet part of the page opens the deck on this game
            detectTapGestures(onLongPress = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onHold(key) }) { }
        },
    ) {
        GameBody(
            key, who, true, matches, repo, onLog, onAutoPool, onAutoLudo,
            onOpenLog = { id -> if (id == null) { logOpen = true } else { dayId = id } },
            onOpenPast = { pastOpen = true },
            onPlayLudo = onPlayLudo,
        )
        BackPill(onBack, Modifier.align(Alignment.BottomStart), tag = "game:$key")
        LogPill({ onLog(key) }, Modifier.align(Alignment.BottomEnd), tag = "game:$key")
        if (logOpen) {
            MatchLogScreen(key, matches, { onLog(key) }, { dayId = it }) { logOpen = false }
        }
        if (pastOpen) {
            val past = if (key == "handc") handTourSeasons(LocalHandTours.current)
                else seasonsOf(key, record(ctx, key, matches), votes.proposals).filter { it.closed }
            PastSeasonsScreen(key, past, { seasonOpen = it }) { pastOpen = false }
            NameWall(listOf("SEASONS"))
        }
        seasonOpen?.let { n ->
            SeasonScreen(key, n, who, matches) { seasonOpen = null }
            NameWall(listOf("SEASON"))
        }
        // a deleted session drops out of the list, which closes its page
        dayId?.let { id -> record(ctx, key, matches).firstOrNull { it.id == id } }?.let { m ->
            MatchdayScreen(m, matches, repo, onEdit, stories, storyStatus, onStory) { dayId = null }
            NameWall(winnersOf(m).ifEmpty { listOf(GAMES.firstOrNull { it.key == key }?.name ?: key) })
        }
        if (wipe) WipeCurtain(GAMES.firstOrNull { it.key == key }?.name ?: key)
    }
    }
}

/** Ludo and pool: what is waiting for a vote, the running season, then the shelf of past ones. */
@Composable
private fun SeasonedGame(key: String, who: String?, matches: List<LoggedMatch>, onOpenPast: () -> Unit, onPlayLudo: () -> Unit) {
    val ctx = LocalContext.current
    val votes = LocalVotes.current
    val open = LocalOpenDay.current
    val seasons = remember(key, matches, votes.proposals) { seasonsOf(key, record(ctx, key, matches), votes.proposals) }
    val waiting = votes.proposals.filter { it.game == key && !(it.action == "end" && it.passed) }
    if (waiting.isNotEmpty()) Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
        waiting.forEach { p ->
            Column(Modifier.fillMaxWidth().pointerInput(p.id) { detectTapGestures { open(p.match) } }.padding(bottom = 12.dp)) {
                BasicText("WAITING · ${p.approvals.size} OF ${p.need}", style = sans(800, 10.sp, Orange, tracking = 1.4.sp))
                BasicText(p.headline(), style = sans(700, 15.sp, Paper, line = 19.sp))
            }
        }
    }
    val current = seasons.last()
    if (key == "ludo") LudoView(who, current, onPlayLudo) else PoolView(current)
    PastSeasonsEntry(seasons.dropLast(1), onOpenPast)
}

/** A finished season on its own page, led by its champion. */
@Composable
private fun SeasonScreen(key: String, n: Int, who: String?, matches: List<LoggedMatch>, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val votes = LocalVotes.current
    val handTours = LocalHandTours.current
    val season = if (key == "handc") handTourSeasons(handTours).firstOrNull { it.n == n && it.closed }
        else seasonsOf(key, record(ctx, key, matches), votes.proposals).firstOrNull { it.n == n && it.closed }
    season ?: return
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val posterHeight = remember { intArrayOf(0) }
    Box(Modifier.fillMaxSize().background(Black).pointerInput(Unit) { detectTapGestures { } }) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Box(Modifier.onSizeChanged { posterHeight[0] = it.height }) {
                WinnerPoster(
                    kicker = "CHAMPION",
                    winners = championsOf(season),
                    side = listOf(
                        GAMES.firstOrNull { it.key == key }?.name ?: key,
                        when (key) {
                            "handc" -> "Completed tourney"
                            "ludo" -> "${season.days.size} matchday" + if (season.days.size == 1) "" else "s"
                            else -> "${season.days.size} session" + if (season.days.size == 1) "" else "s"
                        },
                    ),
                    number = seasonNumber(n),
                    unit = if (key == "handc") "TOURNEY" else "SEASON",
                    game = key,
                ) { scope.launch { scroll.animateScrollTo(posterHeight[0]) } }
            }
            when (key) {
                "ludo" -> LudoView(who, season)
                "handc" -> HandStats(matches)
                else -> PoolView(season)
            }
            Spacer(Modifier.height(96.dp))
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}
