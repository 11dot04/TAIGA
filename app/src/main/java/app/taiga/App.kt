package app.taiga

import android.Manifest
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.delay

val LocalArt = staticCompositionLocalOf<Art> { error("Art not provided") }

private val TABS = listOf("Home", "Games", "Plans", "Museum")

@Composable
fun App(sil: Sil, art: Art) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("taiga", Context.MODE_PRIVATE) }
    var tab by remember { mutableStateOf(0) }
    var story by remember { mutableStateOf<String?>(null) }
    var profile by remember { mutableStateOf<String?>(null) }
    var profileFrom by remember { mutableStateOf(Offset.Zero) }
    var swiped by remember { mutableStateOf(false) }
    var kickIn by remember { mutableFloatStateOf(0f) }
    // A new install gets the tour. An older install gets every release since the last version it saw.
    val curVer = remember { Updater.versionName(ctx) }
    var tour by remember { mutableStateOf(prefs.getString("seenVer", null) == null && prefs.getString("who", null) == null) }
    var news by remember {
        val seen = prefs.getString("seenVer", null) ?: if (prefs.getString("who", null) != null) "0.9.0" else null
        val list = if (seen == null) emptyList() else News.since(ctx, seen, curVer)
        // shown once: the version is marked seen as soon as the page is built, so quitting the app on it does not bring it back
        if (seen != null && curVer.firstOrNull()?.isDigit() == true) prefs.edit().putString("seenVer", curVer).apply()
        mutableStateOf(list)
    }
    LaunchedEffect(tour) { if (!tour && curVer.firstOrNull()?.isDigit() == true) prefs.edit().putString("seenVer", curVer).apply() }
    var who by remember { mutableStateOf(prefs.getString("who", null)) }
    var picking by remember { mutableStateOf(false) }
    val cloud = remember { Cloud.available(ctx) }
    var verified by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (cloud) Cloud.myName { n ->
            if (n != null) { who = n; prefs.edit().putString("who", n).apply(); verified = true }
        }
    }
    // everyone's photo; an upload is decoded once, and a change of look reuses the same decoded photo
    var avatars by remember { mutableStateOf<Map<String, AvatarArt>>(emptyMap()) }
    DisposableEffect(verified) {
        val stop = if (verified) Cloud.listenAvatars { docs ->
            val old = avatars
            avatars = docs.mapNotNull { (n, d) ->
                val prev = old[n]
                if (prev != null && prev.doc.img == d.img && prev.doc.mask == d.mask) { n to prev }
                else AvatarArt.from(n, d)?.let { n to it }
            }.toMap()
        } else null
        onDispose { stop?.invoke() }
    }
    // everyone's signature; one that has not changed keeps the same object, so it does not write itself again
    var signatures by remember { mutableStateOf<Map<String, Sign>>(emptyMap()) }
    val signCache = remember { HashMap<String, Pair<String, Sign>>() }
    DisposableEffect(verified) {
        val stop = if (verified) Cloud.listenSignatures { docs ->
            signatures = docs.mapNotNull { (n, text) ->
                val c = signCache[n]
                if (c != null && c.first == text) n to c.second
                else Signatures.decode(text)?.let { s -> signCache[n] = text to s; n to s }
            }.toMap()
        } else null
        onDispose { stop?.invoke() }
    }
    // completed & active hand cricket tournaments, shared so the Games tab aggregates finished champions live
    var handTours by remember { mutableStateOf<List<Pair<String, Map<String, Any?>>>>(emptyList()) }
    DisposableEffect(verified) {
        val stop = if (verified) HandTourLive.listAll { handTours = it } else null
        onDispose { stop?.invoke() }
    }
    // async Dots & Boxes matches, shared so completed 3+P games appear in the Games row and detail view
    var dotsGames by remember { mutableStateOf<List<DbGame>>(emptyList()) }
    DisposableEffect(verified) {
        val stop = if (verified) Cloud.listenDotsBoxes { dotsGames = it } else null
        onDispose { stop?.invoke() }
    }
    var game by remember { mutableStateOf<String?>(null) }
    var deck by remember { mutableStateOf<String?>(null) }
    var wipe by remember { mutableStateOf(true) }
    var forReal by remember { mutableStateOf(false) }
    var tickets by remember { mutableStateOf(false) }
    var pour by remember { mutableStateOf(false) }
    var about by remember { mutableStateOf(false) }
    var playlist by remember { mutableStateOf(false) }
    var chain by remember { mutableStateOf(false) }
    var h2h by remember { mutableStateOf(false) }
    var room by remember { mutableStateOf<String?>(null) }
    var pitch by remember { mutableStateOf<String?>(null) }
    var seen by remember { mutableStateOf(prefs.getStringSet("seen", emptySet()) ?: emptySet()) }
    var logGame by remember { mutableStateOf<String?>(null) }
    var editMatch by remember { mutableStateOf<LoggedMatch?>(null) }
    var bloobPool by remember { mutableStateOf(false) }
    var ludoWatcher by remember { mutableStateOf(false) }
    var ludoPlay by remember { mutableStateOf(false) }
    var sketch by remember { mutableStateOf(false) }
    var ground by remember { mutableStateOf(false) }
    var walkie by remember { mutableStateOf(false) }
    var vinyl by remember { mutableStateOf(false) }
    var themesOpen by remember { mutableStateOf(false) }
    var countdownOpen by remember { mutableStateOf(false) }
    var dotsBoxesOpen by remember { mutableStateOf(false) }
    var dailyWordOpen by remember { mutableStateOf(false) }
    var pool3dOpen by remember { mutableStateOf(false) }
    var signalRoomOpen by remember { mutableStateOf(false) }
    var themes by remember { mutableStateOf<Map<String, ThemeChoice>>(emptyMap()) }
    var places by remember { mutableStateOf<Map<String, Place>>(emptyMap()) }
    var walkieDrops by remember { mutableStateOf<Map<String, VoiceDrop>>(emptyMap()) }
    var nowPlaying by remember { mutableStateOf<Map<String, NowPlaying>>(emptyMap()) }
    var statuses by remember { mutableStateOf<Map<String, Pair<String, Long>>>(emptyMap()) }
    LaunchedEffect(Unit) {
        ThemeState.load(ctx)
        CountdownState.load(ctx)
    }
    DisposableEffect(verified) {
        val stops = if (verified) listOf(
            Cloud.listenThemes { docs ->
                themes = docs
                val mine = who?.let { docs[it] }
                if (mine != null && mine.at > ThemeState.own.at) {
                    ThemeState.applyOwn(ctx, mine, flash = false)
                }
            },
            Cloud.listenPlaces { places = it },
            Cloud.listenWalkie { walkieDrops = it },
            Cloud.listenNowPlaying { nowPlaying = it },
            Cloud.listenStatuses { statuses = it },
            Cloud.listenPlans { CountdownState.livePlans = it },
        ) else emptyList()
        onDispose { stops.forEach { it() } }
    }
    LaunchedEffect(Opened.target) {
        val t = Opened.target ?: return@LaunchedEffect
        when (t) {
            "walkie" -> walkie = true
            "vinyl" -> vinyl = true
            "sketch" -> { tab = 2; sketch = true }
            else -> { tab = 2; sketch = false }
        }
        Opened.target = null
    }

    LaunchedEffect(Unit) {
        Updater.check(ctx, quiet = true)
        GamesInstaller.check(ctx)
    }

    val matchRepo: MatchRepo? = remember(cloud, verified, who) {
        if (cloud && !verified) null else if (cloud) CloudMatchRepo(ctx, who ?: "") else LocalMatchRepo(ctx, who ?: "_")
    }
    var matches by remember { mutableStateOf(MatchStore(ctx).load()) }
    DisposableEffect(matchRepo) {
        val stop = matchRepo?.listen { matches = it }
        onDispose { stop?.invoke() }
    }

    // Stories are written by a scheduled job; the app asks for one and shows it once it exists.
    var stories by remember { mutableStateOf(emptyMap<Long, MatchStory>()) }
    var storyStatus by remember { mutableStateOf(emptyMap<Long, String>()) }
    var proposals by remember { mutableStateOf(emptyList<Proposal>()) }
    val storiesOn = cloud && verified
    DisposableEffect(storiesOn) {
        val stops = if (storiesOn) listOf(
            Cloud.listenStories { list -> stories = list.associateBy { it.id } },
            Cloud.listenStoryRequests { storyStatus = it },
            Cloud.listenProposals { proposals = it },
        ) else emptyList()
        onDispose { stops.forEach { it() } }
    }

    // Games being logged right now by someone else: a slim strip offers to follow the score in a notification.
    var live by remember { mutableStateOf(emptyList<LiveSession>()) }
    var liveClock by remember { mutableStateOf(System.currentTimeMillis()) }
    DisposableEffect(storiesOn) {
        val stop = if (storiesOn) Cloud.listenLive { live = it } else null
        onDispose { stop?.invoke() }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            liveClock = System.currentTimeMillis()
        }
    }
    var pendingFollow by remember { mutableStateOf<String?>(null) }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val id = pendingFollow
        pendingFollow = null
        if (ok && id != null) LiveFollowService.start(ctx, id)
    }

    val tapAt = remember { arrayOf(Offset.Zero) }
    val rootHaze = rememberHazeState()
    BackSlots.root = androidx.compose.ui.platform.LocalView.current
    val tabHaze = rememberHazeState()
    CompositionLocalProvider(LocalArt provides art, LocalAvatars provides avatars, LocalSignatures provides signatures, LocalHandTours provides handTours, LocalDotsBoxes provides dotsGames, LocalThemes provides themes, LocalVotes provides Votes(proposals, if (storiesOn) who else null)) {
    Box(Modifier.fillMaxSize().background(Black).pointerInput(Unit) {
        awaitEachGesture { tapAt[0] = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position }
    }) {
    Column(Modifier.fillMaxSize()) {
        PreviewBanner(onKeep = { chosen ->
            if (verified && who != null) Cloud.setTheme(who!!, chosen)
        })
        val previewing = ThemeState.preview != null
        Box(
            Modifier.weight(1f).fillMaxWidth()
                .then(if (previewing) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier),
        ) {
        Box(Modifier.fillMaxSize().hazeSource(rootHaze)) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                Box(Modifier.fillMaxSize().hazeSource(tabHaze)) {
                // Only one tab is ever composed. It gets a frame to build before it starts to move.
                val enter = remember(tab) { Animatable(0f) }
                LaunchedEffect(tab) {
                    withFrameNanos { }
                    enter.animateTo(1f, tween(220))
                }
                Box(Modifier.fillMaxSize().graphicsLayer {
                    alpha = enter.value.coerceAtLeast(0.01f)
                    scaleX = 0.97f + 0.03f * enter.value
                    scaleY = scaleX
                }) { when (tab) {
                    0 -> HomeScreen(
                        wins = remember(matches) {
                            val days = GAMES.flatMap { record(ctx, it.key, matches) }
                            ORDER.associateWith { p -> days.count { p in winnersOf(it) } }
                        },
                        sil = sil,
                        seen = seen,
                        onProfile = { n, from -> profileFrom = from; profile = n },
                        onStory = { id ->
                            seen = seen + id
                            prefs.edit().putStringSet("seen", seen).apply()
                            story = id
                        },
                        onWho = { picking = true },
                        onPitch = { pitch = it; tab = 2 },
                        onForReal = { forReal = true },
                        onAbout = { about = true },
                        onPlaylist = { playlist = true },
                        onH2H = { h2h = true },
                        onPlay = { tab = 1 },
                        who = who,
                        verified = verified,
                        places = places,
                        walkie = walkieDrops,
                        nowPlaying = nowPlaying,
                        statuses = statuses,
                        onWalkie = { walkie = true },
                        onVinyl = { vinyl = true },
                        onCountdown = { countdownOpen = true },
                    )
                    1 -> GamesScreen(
                        who = who,
                        art = art,
                        active = game == null && deck == null && !bloobPool && !ludoWatcher && logGame == null,
                        matches = matches,
                        onOpen = { wipe = false; game = it },
                        onWho = { picking = true },
                        onHold = { deck = it },
                        onLog = { logGame = it },
                        onAutoPool = { bloobPool = true },
                        onAutoLudo = { ludoWatcher = true },
                        onPlayLudo = { ludoPlay = true },
                        onDotsBoxes = { dotsBoxesOpen = true },
                        onDailyWord = { dailyWordOpen = true },
                        onPool3D = { pool3dOpen = true },
                        onSignalRoom = { signalRoomOpen = true },
                    )
                    2 -> PlansScreen(who, verified, active = !forReal, onWho = { picking = true }, onForReal = { forReal = true }, preset = pitch, onPreset = { pitch = null }, onSketch = { sketch = true }, onTickets = { tickets = true }, matches = matches)
                    3 -> MuseumScreen(
                        active = room == null && game == null && !forReal && !about && !playlist && !chain && !h2h && !pour && !walkie && !vinyl && !themesOpen,
                        onOpen = { k ->
                            when (k) {
                                "h2h" -> h2h = true
                                "playlist" -> playlist = true
                                "chain" -> chain = true
                                "about" -> about = true
                                "forreal" -> forReal = true
                                "pour" -> pour = true
                                "walkie" -> walkie = true
                                "vinyl" -> vinyl = true
                                "themes" -> themesOpen = true
                                else -> room = k
                            }
                        },
                    )
                    else -> Soon(TABS[tab])
                } }
                }
                // with a bottom band up, Home is shorter and the blur would sit on its last line
                if (tab != 0 || (!updateBandShowing() && !gamesPromoBandShowing())) TabBottomBlur(tabHaze)
            }
            UpdateBand()
            GamesPromoBand()
        }

        if (room == "covers") Grow(tapAt[0]) { CoversRoom(onBack = { room = null }, onGame = { game = it }) }
        if (room == "shelf") Grow(tapAt[0]) { ShelfRoom(onBack = { room = null }, onGame = { game = it }, onForReal = { forReal = true }) }
        if (room == "scribbles") Grow(tapAt[0]) { ScribbleArchiveScreen(verified, onOpenToday = { room = null; sketch = true }, onBack = { room = null }) }
        if (room == "almanac") Grow(tapAt[0]) { ActivityAlmanacScreen(matches = matches, onBack = { room = null }) }
        story?.let { id -> StoryViewer(STORIES.first { it.id == id }) { story = null } }
        deck?.let { k -> GameDeck(k, who, matches = matches, onOpen = { g -> deck = null; wipe = false; game = g }, onClose = { deck = null }) }
        game?.let { k ->
            Grow(tapAt[0]) {
            GameDetail(
                key = k,
                who = who,
                art = art,
                wipe = wipe,
                matches = matches,
                repo = matchRepo,
                onLog = { logGame = it },
                onAutoPool = { bloobPool = true },
                onAutoLudo = { ludoWatcher = true },
                onEdit = { editMatch = it; logGame = it.game },
                stories = if (storiesOn) stories else null,
                storyStatus = storyStatus,
                onStory = { m ->
                    val facts = storyFacts(m)
                    Cloud.requestStory(m, facts, facts.hashCode().toString(), who ?: "", if (StoryVoice.slang) "slang" else "journal")
                },
                onHold = { game = null; wipe = false; deck = it },
                onPlayLudo = { ludoPlay = true },
            ) { game = null }
            }
        }
        if (ludoPlay) LudoHub(who, matchRepo, verified) { ludoPlay = false }
        if (about) AboutScreen(
            onTour = { about = false; tour = true },
            onNews = { about = false; news = News.all(ctx).take(3) },
        ) { about = false }
        if (playlist) PlaylistScreen { playlist = false }
        if (chain) ChainScreen { chain = false }
        if (h2h) HeadToHeadScreen(matches = matches) { h2h = false }
        if (bloobPool) BloobPoolScreen(who = who, repo = matchRepo, matches = matches, onNeedWho = { picking = true }) { bloobPool = false }
        if (ludoWatcher) LudoWatcherDialog(who = who, onNeedWho = { picking = true }) { ludoWatcher = false }
        logGame?.let { gk ->
            MatchLogDialog(
                gameKey = gk,
                who = who,
                repo = matchRepo,
                onNeedWho = { picking = true },
                onAutoPool = { bloobPool = true },
                onAutoLudo = { ludoWatcher = true },
                onDismiss = { logGame = null; editMatch = null },
                editing = editMatch,
            )
        }
        if (HandLive.open) HandCricketLive(who, matchRepo, verified) { HandLive.open = false }
        if (pour) {
            PourScreen(who, verified, art) { pour = false }
            NameWall(ORDER)
        }
        if (tickets) {
            TicketsScreen(who, verified, onBack = { tickets = false }, onForReal = { forReal = true })
            NameWall(listOf("TICKETS"))
        }
        if (forReal) ForRealScreen(onBack = { forReal = false }, onPlans = { forReal = false; tab = 2 })
        profile?.let { n ->
            key(n) {
                ProfileScreen(
                    n, art, profileFrom, matches, me = if (verified) who else null,
                    arrivedBySwipe = swiped, arrival = kickIn,
                    onSwipe = { kick ->
                        val d = if (kick < 0f) 1 else -1
                        val next = ORDER[(ORDER.indexOf(n) + d + ORDER.size) % ORDER.size]
                        kickIn = kick
                        swiped = true
                        profile = next
                    },
                    onThemes = { themesOpen = true },
                ) { profile = null; swiped = false; kickIn = 0f }
            }
        }
        if (ground) GroundScreen { ground = false }
        if (sketch) SketchScreen(who, verified) { sketch = false }
        if (walkie) WalkieScreen(who, verified) { walkie = false }
        if (vinyl) NowPlayingScreen(who, verified) { vinyl = false }
        if (themesOpen) ThemeStudioScreen(who, verified) { themesOpen = false }
        if (countdownOpen) CountdownSheet { countdownOpen = false }
        if (dotsBoxesOpen) DotsBoxesScreen(who, verified) { dotsBoxesOpen = false }
        if (dailyWordOpen) DailyWordScreen(who, verified) { dailyWordOpen = false }
        if (pool3dOpen) Pool3DScreen(who, verified) { pool3dOpen = false }
        if (signalRoomOpen) SignalRoomScreen { signalRoomOpen = false }
        if (tour) TourScreen { tour = false }
        else if (news.isNotEmpty()) WhatsNewScreen(news) { news = emptyList() }
        if (picking) WhoDialog(
            current = who,
            cloud = cloud,
            onPick = { n ->
                who = n
                prefs.edit().putString("who", n).apply()
                picking = false
            },
            onClaimed = { n ->
                who = n
                prefs.edit().putString("who", n).apply()
                verified = true
                picking = false
            },
            onDismiss = { picking = false },
        )
        }
        // the web view in the pool screen cannot be blurred, and its controls reach the edges
        // full-screen play and drawing screens are flat: no edge blur and no page title laid over them
        val flat = ground || HandLive.open || pour || sketch || tickets || about || playlist || chain || h2h ||
            forReal || profile != null || game != null || room != null || story != null || deck != null || ludoPlay ||
            walkie || vinyl || themesOpen || countdownOpen || dotsBoxesOpen || dailyWordOpen || pool3dOpen || signalRoomOpen
        // Home draws its own header, and the blur would smear its text
        if (!bloobPool && !flat && tab != 0) EdgeBlur(rootHaze)
        if (!flat) TopChromeRow()
        if (!flat && !bloobPool && !ludoWatcher && logGame == null && !HandLive.open && !tour && news.isEmpty()) {
            FloatingIndex(TABS, tab, lift = if (updateBandShowing()) 72.dp else 0.dp, haze = rootHaze, onMap = { ground = true }) { tab = it }
        }
        RoomInviteStrip(who, verified, hidden = HandLive.open || ludoPlay || tour || news.isNotEmpty()) { id ->
            HandLive.target = id
            HandLive.open = true
        }
        if (!bloobPool && !ludoPlay) {
            val shown = live.filter { it.liveAt(liveClock) && it.by != who }.maxByOrNull { it.updatedAt }
            if (shown != null) {
                LiveStrip(shown, following = LiveFollow.id == shown.id) {
                    if (LiveFollow.id == shown.id) {
                        LiveFollowService.stop(ctx)
                    } else if (Build.VERSION.SDK_INT >= 33 &&
                        ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        pendingFollow = shown.id
                        notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        LiveFollowService.start(ctx, shown.id)
                    }
                }
            }
        }
        AutoStatusIcons()
        }
    }
    BackHost(rootHaze)
    RegistrationPlateOverlay()
    }
    }
}

@Composable
private fun Soon(name: String) {
    Box(Modifier.fillMaxSize().statusBarsPadding().padding(24.dp)) {
        Column(Modifier.align(Alignment.BottomStart)) {
            BasicText(name.uppercase(), style = sans(800, 44.sp, Paper, tracking = (-1.6).sp))
            Spacer(Modifier.height(8.dp))
            BasicText("Not built yet. Home comes first.", style = sans(400, 14.sp, Paper.copy(alpha = 0.6f)))
        }
    }
}

/**
 * Full-screen "who are you?". Four names set huge and staggered left, right, left, right (the same
 * stagger as the trophy grid). Heavy weight marks the current player; everyone else is light.
 */
@Composable
private fun WhoDialog(current: String?, cloud: Boolean, onPick: (String) -> Unit, onClaimed: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf<String?>(null) }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val haptic = LocalHapticFeedback.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        AutoStatusIcons()
        Column(Modifier.fillMaxSize().background(Black).padding(top = 64.dp, bottom = 36.dp, start = 18.dp, end = 18.dp)) {
            if (name == null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    BasicText("WHO ARE YOU?", style = sans(700, 12.sp, Orange, tracking = 1.4.sp))
                    BasicText("CLOSE ✕", Modifier.pointerInput(Unit) { detectTapGestures { onDismiss() } }.padding(start = 24.dp, bottom = 12.dp), style = sans(700, 12.sp, Paper.copy(alpha = 0.6f), tracking = 1.2.sp))
                }
                Spacer(Modifier.weight(1f))
                PLAYERS.reversed().forEachIndexed { i, n ->
                    val me = n == current
                    val appear = remember { Animatable(0f) }
                    LaunchedEffect(Unit) { delay(70L * i); appear.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 220f)) }
                    Column(
                        Modifier.fillMaxWidth()
                            .graphicsLayer { alpha = appear.value.coerceIn(0f, 1f); translationX = (1f - appear.value) * (if (i % 2 == 0) -60.dp.toPx() else 60.dp.toPx()) }
                            .pointerInput(n) {
                                detectTapGestures {
                                    haptic.performHapticFeedback(Hx.tick)
                                    if (cloud) name = n else onPick(n)
                                }
                            },
                    ) {
                        Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.25f)))
                        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.Bottom) {
                            BasicText("0${i + 1}", Modifier.padding(bottom = 14.dp).width(30.dp), style = sans(700, 11.sp, if (me) Orange else Paper.copy(alpha = 0.5f), tracking = 1.sp))
                            Box(Modifier.weight(1f), contentAlignment = if (i % 2 == 0) Alignment.CenterStart else Alignment.CenterEnd) {
                                BasicText(n, style = sans(if (me) 900 else 200, 76.sp, if (me) Orange else Paper, tracking = (-3.5).sp, line = 80.sp), softWrap = false)
                            }
                        }
                    }
                }
                Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.25f)))
                Spacer(Modifier.height(14.dp))
                BasicText("Pick yourself once. The app remembers.", style = sans(400, 13.sp, Paper.copy(alpha = 0.6f)))
            } else {
                BasicText("YOUR CODE", style = sans(700, 12.sp, Orange, tracking = 1.4.sp))
                Spacer(Modifier.weight(1f))
                BasicText(name!!, style = sans(200, 76.sp, Paper, tracking = (-3.5).sp, line = 80.sp))
                Spacer(Modifier.height(24.dp))
                BasicTextField(
                    value = code,
                    onValueChange = { if (it.length <= 24) { code = it; err = null } },
                    singleLine = true,
                    textStyle = sans(800, 30.sp, Paper, tracking = (-0.8).sp),
                    cursorBrush = SolidColor(Orange),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        if (!busy && code.isNotBlank()) {
                            busy = true
                            Cloud.claim(name!!, code) { e -> busy = false; if (e == null) onClaimed(name!!) else err = e }
                        }
                    }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.fillMaxWidth().height(2.dp).background(if (err != null) Orange else Paper.copy(alpha = 0.4f)))
                Spacer(Modifier.height(12.dp))
                BasicText(
                    err ?: if (busy) "Checking…" else "The code the group gave you. Done to confirm.",
                    style = sans(500, 13.sp, if (err != null) Orange else Paper.copy(alpha = 0.6f), line = 18.sp),
                )
                Spacer(Modifier.weight(1f))
                Row(Modifier.pointerInput(Unit) { detectTapGestures { name = null; code = ""; err = null } }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Arrow(Dir.W, 24.dp, Paper.copy(alpha = 0.7f))
                    Spacer(Modifier.width(6.dp))
                    BasicText("BACK", style = sans(700, 12.sp, Paper.copy(alpha = 0.7f), tracking = 1.2.sp))
                }
            }
        }
    }
}
