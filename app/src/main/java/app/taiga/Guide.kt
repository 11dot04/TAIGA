package app.taiga

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray

/*
 * Helping people find things: the NEW tags, the Play tile, the invite strip, the rules, the first-run
 * tour and the What's new page. Nothing here is a secret or touches shared data.
 */

/** Which features this phone has opened. A NEW tag stays until the feature has been opened once. */
object Fresh {
    private val opened = HashSet<String>()
    private var loaded = false
    private var rev by mutableIntStateOf(0)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("taiga", Context.MODE_PRIVATE)

    private fun load(ctx: Context) {
        if (loaded) return
        opened += prefs(ctx).getStringSet("opened", emptySet()) ?: emptySet()
        loaded = true
    }

    fun isNew(ctx: Context, key: String): Boolean {
        @Suppress("UNUSED_VARIABLE") val read = rev
        load(ctx)
        return key !in opened
    }

    fun mark(ctx: Context, key: String) {
        load(ctx)
        if (opened.add(key)) {
            prefs(ctx).edit().putStringSet("opened", opened.toSet()).apply()
            rev++
        }
    }
}

/** A small NEW tag for a feature nobody on this phone has opened yet. */
@Composable
fun NewTag(key: String, modifier: Modifier = Modifier, onOrange: Boolean = false) {
    val ctx = LocalContext.current
    if (!Fresh.isNew(ctx, key)) return
    Box(modifier.background(if (onOrange) Black else Orange).padding(horizontal = 6.dp, vertical = 3.dp)) {
        BasicText("NEW", style = sans(900, 9.sp, if (onOrange) Orange else Black, tracking = 1.sp))
    }
}

/** The big way in to a live match. Used on Home and at the top of the hand cricket page. */
@Composable
fun PlayTile(modifier: Modifier = Modifier, key: String, onPlay: () -> Unit) {
    val ctx = LocalContext.current
    val onAcc = OnAccent
    Column(
        modifier.fillMaxWidth().press(key) { Fresh.mark(ctx, "play"); onPlay() }.background(Orange).padding(horizontal = 18.dp, vertical = 22.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText("HAND CRICKET", style = geo(700, 10.sp, onAcc, tracking = 1.4.sp))
            Spacer(Modifier.width(8.dp))
            NewTag("play", onOrange = true)
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            BasicText("PLAY LIVE", Modifier.weight(1f), style = sans(900, 46.sp, onAcc, tracking = (-2.2).sp, line = 44.sp))
            Arrow(Dir.NE, 34.dp, onAcc)
        }
        Spacer(Modifier.height(8.dp))
        BasicText(
            "1 × 1 or 2 × 2, on one phone or each on your own. Open a room and the others join it.",
            style = sans(600, 14.sp, onAcc.copy(alpha = 0.88f), line = 19.sp),
        )
    }
}

/** The Home banner for the whole Play section: it opens the Games tab, where the section sits at the top. */
@Composable
fun PlayBanner(modifier: Modifier = Modifier, onPlay: () -> Unit) {
    val ctx = LocalContext.current
    val onAcc = OnAccent
    Column(
        modifier.fillMaxWidth().press("play-banner") { Fresh.mark(ctx, "play"); onPlay() }.background(Orange).padding(horizontal = 18.dp, vertical = 22.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText("HAND CRICKET / LUDO / POOL", style = geo(700, 10.sp, onAcc, tracking = 1.2.sp))
            Spacer(Modifier.width(8.dp))
            NewTag("play", onOrange = true)
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            BasicText("PLAY", Modifier.weight(1f), style = sans(900, 46.sp, onAcc, tracking = (-2.2).sp, line = 44.sp))
            Arrow(Dir.NE, 34.dp, onAcc)
        }
        Spacer(Modifier.height(8.dp))
        BasicText(
            "Live rooms for hand cricket and Ludo, tournaments included, and the two loggers for Pool and Ludo King. All in one place on the Games tab.",
            style = sans(600, 14.sp, onAcc.copy(alpha = 0.88f), line = 19.sp),
        )
    }
}

@Composable
private fun PlayCard(title: String, line: String, bg: Color, ink: Color, borderColor: Color?, modifier: Modifier, onTap: () -> Unit) {
    Column(
        modifier.press(title) { onTap() }.background(bg).then(if (borderColor != null) Modifier.border(1.dp, borderColor) else Modifier).padding(14.dp),
    ) {
        BasicText(title, style = sans(900, 19.sp, ink, tracking = (-0.6).sp, line = 19.sp))
        Spacer(Modifier.height(6.dp))
        BasicText(line, style = sans(600, 11.sp, ink.copy(alpha = 0.8f), line = 14.sp))
    }
}

/** Everything you can play or log, together at the top of the Games tab. */
@Composable
fun PlaySection(
    modifier: Modifier = Modifier,
    onHand: () -> Unit,
    onLudo: () -> Unit,
    onPool: () -> Unit,
    onWatcher: () -> Unit,
    onDotsBoxes: () -> Unit = {},
    onDailyWord: () -> Unit = {},
    onPool3D: () -> Unit = {},
    onSignalRoom: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val hair = SheetInk.copy(alpha = 0.35f)
    Column(modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText("PLAY", style = geo(700, 10.sp, Orange, tracking = 1.4.sp))
            Spacer(Modifier.width(8.dp))
            NewTag("play")
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlayCard("HAND CRICKET", "Live rooms, 1 × 1 or 2 × 2, and the tournament", Orange, OnAccent, null, Modifier.weight(1f).fillMaxHeight().heightIn(min = 118.dp)) { Fresh.mark(ctx, "play"); onHand() }
            PlayCard("LUDO", "Four phones, or one passed round", SheetInk, SheetBg, null, Modifier.weight(1f).fillMaxHeight().heightIn(min = 118.dp)) { Fresh.mark(ctx, "play"); onLudo() }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlayCard("DOTS & BOXES", "Async 4 × 4 grid, take turns over days", Color.Transparent, SheetInk, hair, Modifier.weight(1f).fillMaxHeight().heightIn(min = 104.dp)) { onDotsBoxes() }
            PlayCard("DAILY WORD", "One 5-letter word a day, spoiler-free board", Color.Transparent, SheetInk, hair, Modifier.weight(1f).fillMaxHeight().heightIn(min = 104.dp)) { onDailyWord() }
        }
        Spacer(Modifier.height(8.dp))
        PlayCard("THE SIGNAL ROOM", "Bayesian case files. Weigh evidence, update the odds, and score your confidence.", Orange, OnAccent, null, Modifier.fillMaxWidth().heightIn(min = 88.dp)) { Fresh.mark(ctx, "signal-room"); onSignalRoom() }
        Spacer(Modifier.height(8.dp))
        PlayCard("POOL 3D", "3D table physics: jump shots, rail-frozen cue pitch, spin and off-table fly-outs", Color.Transparent, SheetInk, hair, Modifier.fillMaxWidth().heightIn(min = 82.dp)) { onPool3D() }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlayCard("BLOOB.IO POOL", "Logs the games you play on bloob.io", Color.Transparent, SheetInk, hair, Modifier.weight(1f).fillMaxHeight().heightIn(min = 104.dp)) { onPool() }
            PlayCard("LUDO WATCHER", "Logs Ludo King games from your screen", Color.Transparent, SheetInk, hair, Modifier.weight(1f).fillMaxHeight().heightIn(min = 104.dp)) { onWatcher() }
        }
    }
}

private val RULES = listOf(
    "Every ball, the batter and the bowler each throw a number from 1 to 5, together. The thumb on its own is a 6.",
    "Different numbers: the batter scores what they threw. The same number: the batter is out.",
    "Each side bats once. An innings ends when the balls run out or every batter is out. Most runs wins.",
    "In 2 v 2 the next batter comes in after each wicket and the bowlers swap every ball.",
)

/** How hand cricket is played, in four lines. Folded away until asked for. */
@Composable
fun HowItPlays(modifier: Modifier = Modifier, open: Boolean = false) {
    var shown by remember { mutableStateOf(open) }
    Column(modifier.fillMaxWidth().press(shown) { shown = !shown }.border(1.5.dp, Paper.copy(alpha = 0.35f)).padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BasicText("HOW IT PLAYS", Modifier.weight(1f), style = sans(800, 11.sp, Paper, tracking = 1.4.sp))
            BasicText(if (shown) "HIDE" else "SHOW", style = sans(800, 10.sp, Orange, tracking = 1.sp))
        }
        if (shown) {
            RULES.forEach {
                Spacer(Modifier.height(10.dp))
                BasicText(it, style = sans(500, 13.sp, Paper.copy(alpha = 0.85f), line = 18.sp))
            }
        }
    }
}

/** The rules as one block of plain text, for the orange lobby panel. */
val RULES_TEXT: String get() = RULES.joinToString("\n")

/** A slim pill on every tab when someone has opened a hand cricket match that includes you and you have not joined. */
@Composable
fun BoxScope.RoomInviteStrip(who: String?, verified: Boolean, hidden: Boolean, onJoin: (String) -> Unit) {
    val ctx = LocalContext.current
    val can = who != null && who in ORDER && verified && Cloud.available(ctx)
    var rooms by remember { mutableStateOf<List<Pair<String, Map<String, Any?>>>>(emptyList()) }
    DisposableEffect(can) {
        val off: () -> Unit = if (can) Cloud.listenRooms { rooms = it } else ({})
        onDispose { off() }
    }
    if (hidden || !can) return
    val now = rememberRoomClock()
    val inv = rooms.filter { (_, m) ->
        m.rStr("status") == "lobby" && RoomPresence.alive(m, now) &&
            who in (m.rNames("t0") + m.rNames("t1")) && who !in m.rNames("joined")
    }.maxByOrNull { it.first } ?: return
    val host = inv.second.rStr("host")
    Box(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 52.dp, start = 14.dp, end = 14.dp)) {
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(Orange)
                .pointerInput(inv.first) { detectTapGestures { onJoin(inv.first) } }
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                "$host opened a hand cricket match",
                Modifier.weight(1f, fill = false),
                style = sans(800, 11.sp, Black, tracking = 0.2.sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(10.dp))
            BasicText("JOIN", style = sans(900, 11.sp, Black, tracking = 1.sp))
        }
    }
}

/** What the tour says, one card each. */
private val TOUR = listOf(
    Triple("01", "Four of us, one app", "Home has the stories and the four of us. Tap a face to open their page, and swipe sideways there to go to the next person."),
    Triple("02", "Play live", "Hand cricket is the big orange block on Home. Open a room and pick who plays, and the others join from their own phones. If a match is opened with you in it, a JOIN strip shows on every screen."),
    Triple("03", "Plans and the rest", "Plans is where you mark free days, pitch a place and vote. The next night out is a ticket. The Museum keeps everything else, and About has a map of every screen."),
)

@Composable
fun TourScreen(onDone: () -> Unit) {
    BackHandler { }
    var page by remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxSize().background(Black).pointerInput(Unit) { detectTapGestures { } }) {
        Crossfade(page, label = "tour") { i ->
            val (n, head, body) = TOUR[i]
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 28.dp)) {
                BasicText("$n / 0${TOUR.size}", style = sans(800, 11.sp, Orange, tracking = 1.4.sp))
                Spacer(Modifier.weight(1f))
                BasicText(head, style = sans(900, 56.sp, Paper, tracking = (-2.6).sp, line = 54.sp))
                Spacer(Modifier.height(18.dp))
                BasicText(body, style = sans(500, 16.sp, Paper.copy(alpha = 0.85f), line = 23.sp))
                Spacer(Modifier.height(36.dp))
            }
        }
        Row(
            Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(18.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (page < TOUR.lastIndex) {
                Box(Modifier.press("skip") { onDone() }.border(1.5.dp, Paper.copy(alpha = 0.5f)).padding(horizontal = 16.dp, vertical = 12.dp)) {
                    BasicText("SKIP", style = sans(800, 12.sp, Paper, tracking = 1.sp))
                }
            }
            Box(Modifier.press(page) { if (page < TOUR.lastIndex) page++ else onDone() }.background(Orange).padding(horizontal = 18.dp, vertical = 12.dp)) {
                BasicText(if (page < TOUR.lastIndex) "NEXT" else "START", style = sans(900, 12.sp, Black, tracking = 1.sp))
            }
        }
    }
}

/** One release in whatsnew.json. */
class NewsRelease(val v: String, val items: List<String>)

object News {
    private fun parts(v: String): List<Int>? = v.split('.').map { it.toIntOrNull() ?: return null }

    /** True when [a] is a newer version than [b]. Anything that is not a plain number version counts as not newer. */
    fun newer(a: String, b: String): Boolean {
        val x = parts(a) ?: return false
        val y = parts(b) ?: return false
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }

    fun all(ctx: Context): List<NewsRelease> = runCatching {
        val a = JSONArray(ctx.assets.open("whatsnew.json").bufferedReader().use { it.readText() })
        List(a.length()) { i ->
            val o = a.getJSONObject(i)
            val items = o.getJSONArray("items")
            NewsRelease(o.getString("v"), List(items.length()) { items.getString(it) })
        }
    }.getOrDefault(emptyList())

    /** Every release after [seen] up to and including [current], newest first. */
    fun since(ctx: Context, seen: String, current: String): List<NewsRelease> =
        if (parts(current) == null) emptyList()   // a build that is not a numbered release has nothing to announce
        else all(ctx).filter { newer(it.v, seen) && !newer(it.v, current) }
}

@Composable
fun WhatsNewScreen(releases: List<NewsRelease>, onDone: () -> Unit) {
    BackHandler(onBack = onDone)
    Box(Modifier.fillMaxSize().background(Paper).pointerInput(Unit) { detectTapGestures { } }) {
        Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 28.dp, bottom = 120.dp)) {
            BasicText("SINCE YOU LAST OPENED IT", style = sans(800, 11.sp, Black.copy(alpha = 0.6f), tracking = 1.4.sp))
            BasicText("What’s new", style = sans(900, 56.sp, Black, tracking = (-2.6).sp, line = 54.sp))
            releases.forEach { r ->
                Spacer(Modifier.height(30.dp))
                Spacer(Modifier.fillMaxWidth().height(1.dp).background(Black.copy(alpha = 0.25f)))
                Spacer(Modifier.height(12.dp))
                BasicText("VERSION ${r.v}", style = sans(800, 11.sp, Black, tracking = 1.4.sp))
                r.items.forEach {
                    Spacer(Modifier.height(10.dp))
                    Row {
                        Box(Modifier.padding(top = 7.dp).size(6.dp).clip(CircleShape).background(Orange))
                        Spacer(Modifier.width(10.dp))
                        BasicText(it, Modifier.weight(1f), style = sans(500, 15.sp, Black, line = 21.sp))
                    }
                }
            }
        }
        Box(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(18.dp).press("done") { onDone() }.background(Black).padding(horizontal = 18.dp, vertical = 12.dp)) {
            BasicText("GOT IT", style = sans(900, 12.sp, Orange, tracking = 1.sp))
        }
    }
}
