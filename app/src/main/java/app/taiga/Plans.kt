package app.taiga

import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.Brush
import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** A pitched plan. [votes] maps a name to "in" or "out". */
/** A photo for a plan's ticket, found by the photo job: the picture, who took it, and their Unsplash page. */
class PlanPhoto(val url: String, val by: String, val link: String)

class Plan(val id: Long, val t: String, val d: String, val votes: Map<String, String>, val photo: PlanPhoto? = null)

/**
 * Local store for plans and free days. Everything goes through here so it can be swapped
 * for a shared backend later without touching the screen.
 */
class PlanStore(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("taiga", Context.MODE_PRIVATE)

    fun plans(): List<Plan> {
        val a = JSONArray(prefs.getString("plans", "[]"))
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            val v = o.optJSONObject("v")
            val votes: Map<String, String> = if (v == null) emptyMap() else v.keys().asSequence().associateWith { k -> v.getString(k) }
            Plan(o.getLong("id"), o.getString("t"), o.optString("d"), votes)
        }
    }

    fun savePlans(list: List<Plan>) {
        val a = JSONArray()
        list.forEach { p ->
            a.put(JSONObject().put("id", p.id).put("t", p.t).put("d", p.d).put("v", JSONObject(p.votes as Map<*, *>)))
        }
        prefs.edit().putString("plans", a.toString()).apply()
    }

    fun free(): Set<String> = prefs.getStringSet("free", emptySet()) ?: emptySet()
    fun saveFree(s: Set<String>) = prefs.edit().putStringSet("free", s).apply()
}

/** What the Plans screen talks to: this phone only, or the shared backend. */
interface PlanRepo {
    /** Starts listening; returns a function that stops. Callbacks fire right away with current data. */
    fun listen(onPlans: (List<Plan>) -> Unit, onFree: (Map<String, Set<String>>) -> Unit): () -> Unit
    fun add(p: Plan)
    /** An empty [v] takes your vote back. */
    fun vote(id: Long, v: String)
    fun remove(id: Long)
    fun setFree(days: Set<String>)
}

class LocalRepo(ctx: Context, private val who: String) : PlanRepo {
    private val store = PlanStore(ctx)
    private var plans = store.plans()
    private var onP: (List<Plan>) -> Unit = {}
    private var onF: (Map<String, Set<String>>) -> Unit = {}
    private fun push() { store.savePlans(plans); onP(plans) }
    override fun listen(onPlans: (List<Plan>) -> Unit, onFree: (Map<String, Set<String>>) -> Unit): () -> Unit {
        onP = onPlans; onF = onFree
        onPlans(plans); onFree(mapOf(who to store.free()))
        return { onP = {}; onF = {} }
    }
    override fun add(p: Plan) { plans = listOf(p) + plans; push() }
    override fun vote(id: Long, v: String) { plans = plans.map { if (it.id == id) Plan(it.id, it.t, it.d, if (v.isEmpty()) it.votes - who else it.votes + (who to v), it.photo) else it }; push() }
    override fun remove(id: Long) { plans = plans.filter { it.id != id }; push() }
    override fun setFree(days: Set<String>) { store.saveFree(days); onF(mapOf(who to days)) }
}

class CloudRepo(private val who: String) : PlanRepo {
    override fun listen(onPlans: (List<Plan>) -> Unit, onFree: (Map<String, Set<String>>) -> Unit): () -> Unit {
        val a = Cloud.listenPlans(onPlans)
        val b = Cloud.listenFree(onFree)
        return { a(); b() }
    }
    override fun add(p: Plan) = Cloud.addPlan(p, who)
    override fun vote(id: Long, v: String) = Cloud.vote(id, who, v)
    override fun remove(id: Long) = Cloud.removePlan(id)
    override fun setFree(days: Set<String>) = Cloud.setFree(who, days)
}

/** Big stacked headline with a uniform Swiss display scale across tabs and safe right-edge clearance. */
@Composable
fun Poster(lines: List<String>, ink: Color, indent: Set<Int> = setOf(1)) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 26.dp)) {
        val mw = maxWidth.value
        val indentDp = mw * 0.10f
        // Uniform ceiling so WHERE TO— NEXT, WHO KEEPS— WINNING, and THE MUSEUM match in size.
        val maxFit = lines.withIndex().minOf { (i, line) ->
            val avail = mw - if (i in indent) indentDp else 0f
            avail / (line.length.coerceAtLeast(1) * 0.62f)
        }
        val fs = minOf(68f, maxFit).sp
        TightStack(
            lines, fs, ink,
            weights = listOf(800), tracking = -0.05f, pitch = 0.82f,
            indent = indent.associateWith { indentDp.dp },
            descenders = false, ascent = 0f,
        )
    }
}

private val OWED = listOf(
    Triple("The real table", "ARYK is 0–2 down.", "Real pool rematch"),
    Triple("Season 01", "NIKK finished one point short.", "Ludo, Season 02"),
    Triple("F1", "ARYR trails ARYK by one race.", "F1 decider"),
    Triple("COD", "ARYR is one match down.", "COD rematch"),
    Triple("Real Cricket", "ARYK has lost both.", "Real Cricket rematch"),
)

@Composable
fun PlansScreen(
    who: String?, verified: Boolean, active: Boolean, onWho: () -> Unit, onForReal: () -> Unit,
    preset: String? = null, onPreset: () -> Unit = {}, onSketch: () -> Unit = {}, onTickets: () -> Unit = {},
    matches: List<LoggedMatch> = emptyList(),
) {
    val ctx = LocalContext.current
    val cloud = remember { Cloud.available(ctx) }
    // With the backend on, nothing is shown or written until this phone has claimed a name.
    val locked = cloud && !verified
    val me = who ?: "_"
    val repo: PlanRepo? = remember(cloud, verified, who) {
        if (locked) null else if (cloud) CloudRepo(who ?: "") else LocalRepo(ctx, me)
    }
    var plans by remember { mutableStateOf(emptyList<Plan>()) }
    var allFree by remember { mutableStateOf(emptyMap<String, Set<String>>()) }
    val planningHistory = remember(matches) {
        (listOf("ludo", "pool").flatMap { game -> record(ctx, game, matches) } +
            matches.filter { it.game !in setOf("ludo", "pool") && it.source != RECORD })
            .distinctBy { it.game to it.id }
    }
    DisposableEffect(repo) {
        val stop = repo?.listen({ plans = it }, { allFree = it })
        onDispose { stop?.invoke() }
    }
    val free = allFree[me] ?: emptySet()
    var pdate by remember { mutableStateOf("") }
    var idea by remember { mutableStateOf("") }
    var boardTop by remember { mutableStateOf(0f) }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()

    // A game picked on Home arrives as a pitch waiting to be sent, not as a plan already made.
    LaunchedEffect(preset) {
        if (preset != null) {
            idea = "$preset night"
            onPreset()
            kotlinx.coroutines.delay(150)
            scroll.animateScrollTo(boardTop.toInt())
        }
    }

    fun add(t: String) {
        val s = t.trim()
        if (s.isEmpty()) return
        if (repo == null) { onWho(); return }
        repo.add(Plan(System.currentTimeMillis(), s, pdate, emptyMap()))
        pdate = ""
    }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(SheetBg).imePadding().verticalScroll(scroll)) {
        // Poster matches Games and Museum headers; WeatherBand below carries the accent fill.
        val hInk = SheetInk
        Column(Modifier.fillMaxWidth().background(SheetBg).statusBarsPadding()) {
            Poster(listOf("WHERE", "TO—", "NEXT"), hInk)
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 22.dp), verticalAlignment = Alignment.Bottom) {
                BasicText("FREE DAYS, PITCHES, AND THE PLACES YOU’VE ALREADY BEEN.", Modifier.weight(1f), style = sans(700, 14.sp, hInk, tracking = (-0.2).sp, line = 18.sp))
                BasicText("TGA", style = sans(800, 14.sp, hInk, tracking = (-0.2).sp))
            }
            // The next hangout, as a sheet of its own; tapping it opens the tickets
            val next = plans.filter { it.d.isNotEmpty() && it.d >= today() }.minByOrNull { it.d } ?: plans.firstOrNull()
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 24.dp)
                    .pointerInput(Unit) { detectTapGestures { Fresh.mark(ctx, "tickets"); onTickets() } },
            ) {
                Spacer(Modifier.fillMaxWidth().height(1.dp).background(hInk.copy(alpha = 0.25f)))
                Spacer(Modifier.height(12.dp))
                BasicText(if (next == null) "NOTHING BOOKED" else "NEXT UP", style = geo(700, 10.sp, Orange, tracking = 1.4.sp))
                if (next != null) {
                    BasicText(next.t, Modifier.padding(top = 6.dp), style = sans(800, 40.sp, hInk, tracking = (-1.6).sp, line = 40.sp))
                    val d = runCatching { LocalDate.parse(next.d) }.getOrNull()
                    val ins = next.votes.count { it.value == "in" }
                    BasicText(
                        (if (d == null) "Date to be agreed" else "${d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.UK)} ${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.FULL, Locale.UK)}") + ", $ins of 4 in",
                        Modifier.padding(top = 8.dp), style = sans(600, 15.sp, hInk),
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ArrowLabel("TICKETS", Dir.NE, geo(700, 10.sp, hInk, tracking = 1.2.sp), hInk, 20.dp)
                    Spacer(Modifier.width(10.dp))
                    NewTag("tickets")
                }
            }
        }

        if (cloud) WeatherBand(
            who, verified, onWho,
            onPlan = {
                pdate = today()
                add("Aaj raat ka plan")
            },
            onSketch = onSketch,
        )

        // When are you free?
        Sec(Black) {
            Head("When are you", "free?", Paper, no = "1.0")
            Spacer(Modifier.height(20.dp))
            val today = LocalDate.now()
            val days = (0 until 14).map { today.plusDays(it.toLong()) }
            days.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    week.forEach { d ->
                        val key = d.toString()
                        val on = key in free
                        val sun = d.dayOfWeek.value == 7
                        Column(
                            Modifier.weight(1f)
                                .border(1.5.dp, if (on) Orange else Dim)
                                .background(if (on) Orange else Color.Transparent)
                                // keyed on the set too, or the tap works from a stale copy of it and undoes other days
                                .pointerInput(key, free, repo != null) {
                                    detectTapGestures {
                                        if (repo == null) { onWho(); return@detectTapGestures }
                                        val nf = if (key in free) free - key else free + key
                                        allFree = allFree + (me to nf)
                                        repo.setFree(nf)
                                        pdate = if (key in nf) key else ""
                                    }
                                }
                                .padding(vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            BasicText(
                                d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.UK).uppercase(),
                                style = sans(700, 9.sp, if (on) Black else if (sun) Orange else Paper.copy(alpha = 0.7f), tracking = 0.6.sp),
                            )
                            BasicText("${d.dayOfMonth}", style = sans(800, 22.sp, if (on) Black else Paper, tracking = (-0.8).sp))
                            // One dot per friend who is also free that day.
                            val others = allFree.count { (n, s) -> n != me && key in s }
                            BasicText(
                                if (others > 0) "●".repeat(others) else " ",
                                style = sans(700, 7.sp, if (on) Black else Orange, tracking = 1.sp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            val n = free.count { it >= today.toString() }
            BasicText(
                when {
                    locked -> "Plans are shared now. Say who you are, with your code, to see them."
                    n > 0 && cloud -> "You’ve marked $n ${if (n > 1) "days" else "day"}. A dot is a friend who is free too."
                    n > 0 -> "You’ve marked $n ${if (n > 1) "days" else "day"}. The others mark theirs on their own phones."
                    else -> "Tap the days that work for you."
                },
                style = sans(400, 14.sp, Paper.copy(alpha = 0.75f), line = 20.sp),
            )
        }

        PlansIntelligencePanel(
            allFree = allFree,
            matches = planningHistory,
            sharedAvailability = cloud && verified,
            onUseDate = { date ->
                pdate = date
                scope.launch { scroll.animateScrollTo(boardTop.toInt()) }
            },
            onPitchGame = { gameName ->
                idea = "$gameName night"
                scope.launch { scroll.animateScrollTo(boardTop.toInt()) }
            },
        )

        // On the board
        val bInk = OnAccent
        Column(Modifier.fillMaxWidth().background(Orange).padding(vertical = 34.dp).onGloballyPositioned { boardTop = it.positionInParent().y }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
                Head("On the", "board", bInk, no = "2.0", accentColor = bInk)
                Spacer(Modifier.height(10.dp))
                if (plans.isEmpty()) {
                    BasicText(if (locked) "Hidden until you’ve claimed a name." else "Nothing booked.\nSomebody pitch something.", Modifier.padding(vertical = 14.dp), style = sans(500, 16.sp, bInk, line = 22.sp))
                }
                plans.forEach { p ->
                    val mine = who?.let { p.votes[it] }
                    Column(Modifier.fillMaxWidth().padding(top = 18.dp)) {
                        Spacer(Modifier.fillMaxWidth().height(1.dp).background(bInk.copy(alpha = 0.5f)))
                        BasicText(p.t, Modifier.padding(top = 12.dp), style = sans(800, 28.sp, bInk, tracking = (-0.9).sp, line = 30.sp))
                        if (p.d.isNotEmpty()) {
                            val d = LocalDate.parse(p.d)
                            BasicText(
                                "${d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.UK)} ${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.FULL, Locale.UK)}",
                                style = sans(500, 14.sp, bInk.copy(alpha = 0.78f)),
                            )
                        }
                        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
                            ORDER.forEach { n ->
                                val v = p.votes[n]
                                Column(Modifier.weight(1f)) {
                                    BasicText(n, style = sans(800, 11.sp, bInk, tracking = 0.6.sp))
                                    BasicText(
                                        if (v == "in") "IN" else if (v == "out") "CAN’T" else if (n == who) "your call" else "waiting",
                                        style = sans(if (v == "in") 800 else 500, 12.sp, if (v == null) bInk.copy(alpha = 0.55f) else bInk),
                                    )
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            listOf("in" to "I’M IN", "out" to "CAN’T").forEach { (v, l) ->
                                Box(
                                    Modifier.height(40.dp).border(1.dp, bInk).background(if (mine == v) bInk else Color.Transparent)
                                        .pointerInput(p.id, who, mine) {
                                            detectTapGestures {
                                                if (who == null || repo == null) onWho() else repo.vote(p.id, if (mine == v) "" else v)
                                            }
                                        }
                                        .padding(horizontal = 18.dp),
                                    contentAlignment = Alignment.Center,
                                ) { BasicText(l, style = geo(700, 10.sp, if (mine == v) Orange else bInk, tracking = 0.8.sp)) }
                            }
                            Spacer(Modifier.weight(1f))
                            var sure by remember(p.id) { mutableStateOf(false) }
                            LaunchedEffect(sure) { if (sure) { delay(3000); sure = false } }
                            BasicText(
                                if (sure) "SURE? TAP AGAIN" else "REMOVE",
                                Modifier.pointerInput(p.id, sure) { detectTapGestures { if (sure) repo?.remove(p.id) else sure = true } }.padding(8.dp),
                                style = geo(700, 10.sp, if (sure) bInk else bInk.copy(alpha = 0.7f), tracking = 0.8.sp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(26.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("Ludo, Season 02", "Bingo night", "A pool rematch").forEach { t ->
                    Box(Modifier.height(40.dp).border(1.dp, bInk).pointerInput(t) { detectTapGestures { add(t) } }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                        BasicText("+ $t", style = sans(700, 12.sp, bInk, tracking = 0.2.sp), softWrap = false, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    BasicTextField(
                        value = idea,
                        onValueChange = { if (it.length <= 60) idea = it },
                        singleLine = true,
                        textStyle = sans(500, 18.sp, bInk),
                        cursorBrush = SolidColor(bInk),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { add(idea); idea = "" }),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            Column {
                                Box(Modifier.padding(vertical = 8.dp)) {
                                    if (idea.isEmpty()) BasicText("Pitch your own", style = sans(500, 18.sp, bInk.copy(alpha = 0.5f)))
                                    inner()
                                }
                                Spacer(Modifier.fillMaxWidth().height(2.dp).background(bInk))
                            }
                        },
                    )
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.height(40.dp).background(bInk).pointerInput(Unit) { detectTapGestures { add(idea); idea = "" } }.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                        BasicText("PITCH IT", style = geo(700, 10.sp, Orange, tracking = 0.8.sp))
                    }
                }
                if (pdate.isNotEmpty()) {
                    val d = LocalDate.parse(pdate)
                    BasicText(
                        "Dated ${d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.UK)} ${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.SHORT, Locale.UK)}, from your free days.",
                        Modifier.padding(top = 10.dp), style = sans(500, 12.sp, bInk.copy(alpha = 0.78f)),
                    )
                }
            }
        }

        // Been there
        Sec(Black) {
            Head("Been", "there", Paper, no = "3.0")
            Spacer(Modifier.height(18.dp))
            val img = remember {
                runCatching { BitmapFactory.decodeStream(ctx.assets.open("pool/reach_bw.jpg")).asImageBitmap() }.getOrNull()
            }
            if (img != null) {
                Box(Modifier.fillMaxWidth().height(300.dp).clipToBounds().pointerInput(Unit) { detectTapGestures { onForReal() } }) {
                    Image(img, "ARYR stretching across the pool table", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.78f))))
                    TightStack(
                        listOf("23 OCTOBER—", "POOL, COD", "& WWE"), 27.sp, Paper,
                        Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp, vertical = 16.dp),
                        weights = listOf(800), tracking = -0.035f, pitch = 0.82f, descenders = false, ascent = 0f,
                    )
                    Column(Modifier.align(Alignment.BottomEnd).padding(16.dp), horizontalAlignment = Alignment.End) {
                        BasicText("ONE TABLE\nTWO FRAMES", style = sans(700, 10.sp, Paper, tracking = 0.8.sp, line = 14.sp).copy(textAlign = TextAlign.End))
                        ArrowLabel("OPEN", Dir.NE, sans(700, 10.sp, Paper, tracking = 0.8.sp), Paper, 20.dp)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            listOf("Pool" to "ARYR 2–0 ARYK", "Call of Duty" to "ARYK 5–4 ARYR", "WWE" to "ARYR won one of two; the other a draw, or close to it").forEach { (k, v) ->
                Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.25f)))
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                    BasicText(k.uppercase(), Modifier.width(110.dp), style = sans(700, 11.sp, Orange, tracking = 0.8.sp))
                    BasicText(v, Modifier.weight(1f), style = sans(500, 15.sp, Paper, line = 20.sp))
                }
            }
        }

        // Still unsettled
        Sec(SheetBg) {
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(SheetInk.copy(alpha = 0.2f)))
            Spacer(Modifier.height(14.dp))
            Head("Still", "unsettled", SheetInk, no = "4.0")
            Spacer(Modifier.height(14.dp))
            OWED.forEach { (a, s, p) ->
                Spacer(Modifier.fillMaxWidth().height(1.dp).background(SheetInk.copy(alpha = 0.22f)))
                Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        BasicText(a, style = sans(800, 18.sp, SheetInk, tracking = (-0.4).sp))
                        BasicText(s, style = sans(400, 14.sp, SheetInk.copy(alpha = 0.7f)))
                    }
                    Box(
                        Modifier.height(40.dp).border(1.dp, SheetInk).pointerInput(p) {
                            detectTapGestures { add(p); scope.launch { scroll.animateScrollTo(boardTop.toInt()) } }
                        }.padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) { BasicText("PITCH IT", style = geo(700, 10.sp, SheetInk, tracking = 0.8.sp)) }
                }
            }
            Spacer(Modifier.height(96.dp))
        }
    }
        StatusBarFade(scroll, "PLANS", active)
    }
}
