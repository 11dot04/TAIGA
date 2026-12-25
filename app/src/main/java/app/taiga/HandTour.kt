package app.taiga

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.FirebaseFirestore
import kotlin.random.Random

/** The tournament's shared document, `handtour/{id}`: who is in, and every game with its room and result. */
object HandTourLive {
    private val db get() = FirebaseFirestore.getInstance()
    private fun ref(id: String) = db.collection("handtour").document(id)
    private fun num(v: Any?) = (v as? Number)?.toInt() ?: 0

    fun fresh(host: String, id: Long): Map<String, Any> = mapOf(
        "host" to host, "at" to id, "status" to "lobby", "players" to ORDER, "joined" to listOf(host),
        "seen" to RoomPresence.fresh(host), "games" to emptyMap<String, Any>(), "cfg" to TCfg().toMap(),
    )

    /** The host's choices, while the tournament is still waiting for players. */
    fun setCfg(id: String, cfg: TCfg) {
        val r = ref(id)
        db.runTransaction<Boolean> { tx ->
            val cur = tx.get(r).data ?: return@runTransaction false
            if (cur["status"] != "lobby") return@runTransaction false
            tx.update(r, "cfg", cfg.toMap())
            true
        }
    }

    fun create(id: String, data: Map<String, Any>) { ref(id).set(data) }

    fun listAll(onChange: (List<Pair<String, Map<String, Any?>>>) -> Unit): () -> Unit {
        val r = db.collection("handtour")
            .addSnapshotListener { s, _ ->
                if (s != null) {
                    val list = s.documents.mapNotNull { d -> d.data?.let { d.id to it } }
                        .sortedByDescending { (it.second["at"] as? Number)?.toLong() ?: 0L }
                    onChange(list)
                }
            }
        return { r.remove() }
    }

    fun listen(id: String, onChange: (Map<String, Any?>) -> Unit): () -> Unit {
        val r = ref(id).addSnapshotListener { s, _ -> s?.data?.let(onChange) }
        return { r.remove() }
    }

    /** Takes a seat; the fourth one in starts the league automatically. */
    fun join(id: String, me: String) {
        val r = ref(id)
        db.runTransaction<Boolean> { tx ->
            val cur = tx.get(r).data ?: return@runTransaction false
            val joined = (cur["joined"] as? List<*>)?.map { it.toString() }.orEmpty()
            if (cur["status"] != "lobby" || me !in ORDER || me in joined) return@runTransaction false
            val now = joined + me
            val up = mutableMapOf<String, Any>("joined" to now)
            if (now.size == ORDER.size) {
                up["status"] = "league"
                up["players"] = ORDER
                up["games"] = Tourney.league(ORDER, TCfg.parse(cur["cfg"] as? Map<String, Any?>).meet)
            }
            tx.update(r, up)
            true
        }
    }

    /** Starts the tournament early with 3 players. */
    fun startNow(id: String, me: String) {
        val r = ref(id)
        db.runTransaction<Boolean> { tx ->
            val cur = tx.get(r).data ?: return@runTransaction false
            val joined = (cur["joined"] as? List<*>)?.map { it.toString() }.orEmpty()
            if (cur["status"] != "lobby" || me !in joined || joined.size < 3) return@runTransaction false
            val ordered = ORDER.filter { it in joined }
            val cfg = TCfg.parse(cur["cfg"] as? Map<String, Any?>)
            tx.update(r, mapOf("status" to "league", "players" to ordered, "games" to Tourney.league(ordered, cfg.meet)))
            true
        }
    }

    /** Records the room a game will be played in, once. */
    fun claim(id: String, key: String, room: String) {
        val r = ref(id)
        db.runTransaction<Boolean> { tx ->
            val cur = tx.get(r).data ?: return@runTransaction false
            val g = Tourney.parse(cur["games"] as? Map<String, Any?>).firstOrNull { it.key == key } ?: return@runTransaction false
            if (g.room.isNotBlank()) return@runTransaction false
            tx.update(r, "games.$key.room", room)
            true
        }
    }

    /** Files a finished room as the result of its game, and adds whatever game comes next. Safe to call from all phones. */
    fun settle(id: String, key: String, room: Map<String, Any?>) {
        if (room["status"] != "done") return
        val r = ref(id)
        db.runTransaction<Boolean> { tx ->
            val cur = tx.get(r).data ?: return@runTransaction false
            val players = (cur["players"] as? List<*>)?.map { it.toString() }?.filter { it in ORDER }.orEmpty().ifEmpty { ORDER }
            val games = Tourney.parse(cur["games"] as? Map<String, Any?>)
            val g = games.firstOrNull { it.key == key } ?: return@runTransaction false
            if (g.done) return@runTransaction false
            val firstBat = num(room["f_team"])      // team 0 is the first-named player
            val ra = if (firstBat == 0) num(room["f_runs"]) else num(room["s_runs"])
            val rb = if (firstBat == 0) num(room["s_runs"]) else num(room["f_runs"])
            val w = when { ra > rb -> g.a; rb > ra -> g.b; else -> "tie" }
            val cfg = TCfg.parse(cur["cfg"] as? Map<String, Any?>)
            val now = games.map { if (it.key == key) it.copy(w = w, ra = ra, rb = rb) else it }
            val up = mutableMapOf<String, Any>("games.$key.w" to w, "games.$key.ra" to ra.toLong(), "games.$key.rb" to rb.toLong())
            val add = Tourney.advance(now, players, cfg).filterKeys { k -> now.none { it.key == k } }
            add.forEach { (k, v) -> up["games.$k"] = v }
            val champ = Tourney.champion(now, players, cfg)
            if (champ != null) up["champion"] = champ
            up["status"] = when {
                Tourney.finished(now, players, cfg) -> "done"
                add.isNotEmpty() || now.any { it.stage != Tourney.STAGE_LEAGUE } -> "playoff"
                else -> "league"
            }
            tx.update(r, up)
            true
        }
    }
}

private fun playoffText(cfg: TCfg) = when (cfg.po) {
    "final" -> "The top two play the final and the other two play for third."
    "semis" -> "First plays fourth and second plays third. The winners meet in the final."
    "ipl" -> "First and second play Qualifier 1, and its winner goes straight to the final. Third and fourth play the eliminator, and the loser is out. The loser of Qualifier 1 meets the winner of the eliminator in Qualifier 2, and its winner takes the other place in the final."
    else -> "No playoffs. Whoever leads the league wins."
}

@Composable
private fun TourChip(label: String, on: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.then(if (enabled) Modifier.press(label) { onClick() } else Modifier)
            .background(if (on) Orange else Color.Transparent).border(1.5.dp, if (on) Orange else Paper.copy(alpha = if (enabled) 0.5f else 0.2f))
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) { BasicText(label, style = sans(800, 10.sp, if (on) Black else Paper.copy(alpha = if (enabled) 1f else 0.45f), tracking = 0.8.sp)) }
}

@Composable
private fun TourSetting(title: String, content: @Composable () -> Unit) {
    Spacer(Modifier.height(16.dp))
    BasicText(title, style = sans(800, 10.sp, Paper.copy(alpha = 0.55f), tracking = 1.4.sp))
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

private fun n(v: Any?) = (v as? Number)?.toInt() ?: 0

/** What is happening in the other room, in one line. */
private fun elsewhere(g: TGame, m: Map<String, Any?>): String {
    val head = "ELSEWHERE · ${g.a} v ${g.b} · "
    return head + when (m["status"]) {
        "lobby" -> "about to start"
        "break" -> "${if (n(m["f_team"]) == 0) g.a else g.b} ${n(m["f_runs"])}/${n(m["f_wkts"])}, innings break"
        "done" -> "finished"
        else -> {
            val bat = if (n(m["batTeam"]) == 0) g.a else g.b
            if (n(m["inn"]) == 1) "$bat ${n(m["runs"])}/${n(m["wkts"])}"
            else "${if (n(m["f_team"]) == 0) g.a else g.b} ${n(m["f_runs"])}/${n(m["f_wkts"])}, $bat ${n(m["runs"])}/${n(m["wkts"])} chasing ${n(m["f_runs"]) + 1}"
        }
    }
}

/** A tournament match: the ordinary room, with a strip across the top showing the score of the match going on next door. */
@Composable
private fun TourRoom(roomId: String, who: String, games: List<TGame>, repo: MatchRepo?, onClose: () -> Unit) {
    val other = games.firstOrNull { it.room.isNotBlank() && !it.done && it.a != who && it.b != who }
    var otherDoc by remember(other?.room) { mutableStateOf<Map<String, Any?>?>(null) }
    DisposableEffect(other?.room) {
        val off: () -> Unit = if (other != null) Cloud.listenRoom(other.room) { otherDoc = it } else ({})
        onDispose { off() }
    }
    // the second player takes their seat by opening the room
    DisposableEffect(roomId) {
        val off = Cloud.listenRoom(roomId) { m ->
            if (m != null && m.rStr("status") == "lobby" && who !in m.rNames("joined") && who in (m.rNames("t0") + m.rNames("t1"))) {
                Cloud.roomUpdate(roomId, { Rooms.join(it, who) })
            }
        }
        onDispose { off() }
    }
    val strip = if (other != null) otherDoc?.let { elsewhere(other, it) } else null
    Column(Modifier.fillMaxSize().background(Black)) {
        if (strip != null) {
            Box(Modifier.fillMaxWidth().background(Orange).statusBarsPadding().padding(horizontal = 14.dp, vertical = 5.dp)) {
                BasicText(strip, style = sans(800, 10.sp, Black, tracking = 0.4.sp), maxLines = 1)
            }
        }
        Box(Modifier.weight(1f).then(if (strip != null) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier)) {
            OnlineRoom(roomId, who, repo, onClose)
        }
    }
}

@Composable
fun HandTourScreen(id: String, who: String, repo: MatchRepo?, onBack: () -> Unit) {
    var tour by remember { mutableStateOf<Map<String, Any?>?>(null) }
    var open by remember { mutableStateOf<String?>(null) }
    DisposableEffect(id) {
        val off = HandTourLive.listen(id) { tour = it }
        onDispose { off() }
    }
    val t = tour
    val status = t?.rStr("status") ?: ""
    val players = t?.rNames("players")?.filter { it in ORDER }.orEmpty().ifEmpty { ORDER }
    val games = Tourney.parse(t?.get("games") as? Map<String, Any?>)
    val joined = t?.rNames("joined").orEmpty()
    val cfg = TCfg.parse(t?.get("cfg") as? Map<String, Any?>)
    BackHandler(onBack = { if (open != null) open = null else onBack() })
    if (status != "done") RoomHeartbeat("handtour", id, who)

    // any phone that sees a room finish files its result; the first one in wins and the rest do nothing
    val live = games.filter { it.room.isNotBlank() && !it.done }.joinToString(",") { "${it.key}:${it.room}" }
    DisposableEffect(live) {
        val offs = games.filter { it.room.isNotBlank() && !it.done }.map { g ->
            Cloud.listenRoom(g.room) { m -> if (m != null && m.rStr("status") == "done") HandTourLive.settle(id, g.key, m) }
        }
        onDispose { offs.forEach { it() } }
    }
    // the first-named player of a game opens its room
    val toOpen = games.firstOrNull { it.a == who && it.room.isBlank() && Tourney.playable(it, games) }
    LaunchedEffect(toOpen?.key) {
        if (toOpen != null) {
            val rid = System.currentTimeMillis()
            val roomDoc = Rooms.fresh(who, listOf(toOpen.a), listOf(toOpen.b), cfg.overs, Random.nextInt(2), rid) +
                ("tour" to true) +
                ("wickets" to cfg.wickets.toLong())
            Cloud.createRoom(rid.toString(), roomDoc)
            HandTourLive.claim(id, toOpen.key, rid.toString())
        }
    }

    val room = open
    if (room != null) {
        TourRoom(room, who, games, repo) { open = null }
        return
    }
    val mine = games.firstOrNull { (it.a == who || it.b == who) && Tourney.playable(it, games) }
    val champ = Tourney.champion(games, players, cfg)
    Box(Modifier.fillMaxSize().background(Black).pointerInput(Unit) { detectTapGestures { } }) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(top = 28.dp, bottom = 140.dp, start = 18.dp, end = 18.dp)) {
            BasicText("HAND CRICKET · TOURNAMENT", style = sans(800, 11.sp, Orange, tracking = 1.4.sp))
            BasicText(
                when {
                    t == null -> "Opening"
                    status == "lobby" -> "${joined.size}/4 in"
                    champ != null -> "$champ wins"
                    status == "playoff" -> "Playoffs"
                    else -> "League"
                },
                style = sans(800, 44.sp, Paper, tracking = (-1.8).sp, line = 44.sp),
            )
            Spacer(Modifier.height(18.dp))
            if (status == "lobby") {
                ORDER.forEach { p ->
                    val inn = p in joined
                    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        BasicText(p, Modifier.weight(1f), style = sans(800, 22.sp, if (inn) inkOf(p) else Paper.copy(alpha = 0.3f)))
                        BasicText(if (inn) "IN" else "WAITING", style = sans(800, 10.sp, if (inn) Paper else Paper.copy(alpha = 0.4f), tracking = 1.sp))
                    }
                }
                val host = t?.rStr("host") == who
                val mayEdit = host && t != null
                fun save(c: TCfg) { HandTourLive.setCfg(id, c) }
                TourSetting("OVERS") {
                    listOf(0 to "OPEN", 1 to "1", 2 to "2", 3 to "3", 5 to "5").forEach { (v, lbl) ->
                        TourChip(lbl, cfg.overs == v, mayEdit) { save(cfg.copy(overs = v)) }
                    }
                }
                TourSetting("WICKETS") {
                    listOf(1, 2, 3).forEach { v -> TourChip("$v", cfg.wickets == v, mayEdit) { save(cfg.copy(wickets = v)) } }
                }
                TourSetting("EACH PAIR PLAYS") {
                    TourChip("ONCE", cfg.meet == 1, mayEdit) { save(cfg.copy(meet = 1)) }
                    TourChip("TWICE", cfg.meet == 2, mayEdit) { save(cfg.copy(meet = 2)) }
                }
                TourSetting("POINTS FOR A WIN") {
                    listOf(2, 3).forEach { v -> TourChip("$v", cfg.win == v, mayEdit) { save(cfg.copy(win = v)) } }
                }
                TourSetting("POINTS FOR A TIE") {
                    listOf(0, 1).forEach { v -> TourChip("$v", cfg.tie == v, mayEdit) { save(cfg.copy(tie = v)) } }
                }
                TourSetting("PLAYOFFS") {
                    TourChip("FINAL", cfg.po == "final", mayEdit) { save(cfg.copy(po = "final")) }
                    TourChip("SEMIS", cfg.po == "semis", mayEdit) { save(cfg.copy(po = "semis")) }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TourChip("QUALIFIER AND ELIMINATOR", cfg.po == "ipl", mayEdit) { save(cfg.copy(po = "ipl")) }
                    TourChip("NONE", cfg.po == "none", mayEdit) { save(cfg.copy(po = "none")) }
                }
                if (cfg.po != "none") {
                    TourSetting("PLAYOFF SERIES") {
                        TourChip("ONE GAME", cfg.bo == 1, mayEdit) { save(cfg.copy(bo = 1)) }
                        TourChip("BEST OF 3", cfg.bo == 3, mayEdit) { save(cfg.copy(bo = 3)) }
                    }
                }
                Spacer(Modifier.height(14.dp))
                val ovText = if (cfg.overs == 0) "played until out" else "${cfg.overs} over${if (cfg.overs == 1) "" else "s"}"
                val wkText = "${cfg.wickets} wicket${if (cfg.wickets == 1) "" else "s"}"
                BasicText(
                    playoffText(cfg) + " Every game is $ovText, $wkText." + if (host) " Can start with 3 or 4 players." else " The host picks these.",
                    style = sans(400, 12.sp, Paper.copy(alpha = 0.55f), line = 17.sp),
                )
                Spacer(Modifier.height(20.dp))
                if (t != null && who !in joined && who in ORDER) {
                    Box(Modifier.background(Orange).press("join-tour") { HandTourLive.join(id, who) }.padding(horizontal = 22.dp, vertical = 15.dp)) {
                        BasicText("JOIN", style = sans(800, 13.sp, Black, tracking = 1.2.sp))
                    }
                }
                if (t != null && host && joined.size == 3) {
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.background(Paper).press("start-tour-3") { HandTourLive.startNow(id, who) }.padding(horizontal = 22.dp, vertical = 15.dp)) {
                        BasicText("START WITH 3 PLAYERS", style = sans(800, 13.sp, Black, tracking = 1.2.sp))
                    }
                }
            } else if (t != null) {
                // your match
                Column(Modifier.fillMaxWidth().background(if (mine?.room?.isNotBlank() == true) Orange else Paper.copy(alpha = 0.1f)).padding(16.dp)) {
                    val ink = if (mine?.room?.isNotBlank() == true) Black else Paper
                    when {
                        Tourney.finished(games, players, cfg) -> BasicText("That is the tournament. The games are in the match history.", style = sans(700, 14.sp, ink, line = 19.sp))
                        mine == null -> BasicText("Waiting for the others to finish before your next game.", style = sans(700, 14.sp, ink, line = 19.sp))
                        mine.room.isBlank() -> BasicText(
                            if (mine.a == who) "Opening your room against ${mine.b}." else "${mine.a} is opening the room. It shows here in a moment.",
                            style = sans(700, 14.sp, ink, line = 19.sp),
                        )
                        else -> {
                            BasicText("YOUR GAME", style = sans(800, 10.sp, Black, tracking = 1.4.sp))
                            Spacer(Modifier.height(4.dp))
                            BasicText("${mine.a} v ${mine.b}", style = sans(900, 28.sp, Black, tracking = (-1).sp))
                            Spacer(Modifier.height(10.dp))
                            Box(Modifier.background(Black).press("play-tour") { open = mine.room }.padding(horizontal = 20.dp, vertical = 13.dp)) {
                                BasicText("PLAY", style = sans(800, 12.sp, Paper, tracking = 1.2.sp))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
                BasicText("TABLE", style = sans(800, 10.sp, Paper.copy(alpha = 0.55f), tracking = 1.4.sp))
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                    BasicText("", Modifier.weight(1f), style = sans(700, 9.sp, Paper))
                    listOf("P", "W", "L", "T", "PTS", "RD").forEach { BasicText(it, Modifier.width(34.dp), style = sans(800, 9.sp, Paper.copy(alpha = 0.5f), tracking = 0.6.sp)) }
                }
                Tourney.table(games, players, cfg).forEachIndexed { i, r ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        BasicText("${i + 1}  ${r.name}", Modifier.weight(1f), style = sans(800, 16.sp, inkOf(r.name)))
                        listOf(r.played, r.won, r.lost, r.tied, r.pts, r.diff).forEach { BasicText("$it", Modifier.width(34.dp), style = sans(700, 13.sp, Paper)) }
                    }
                }
                games.groupBy { it.stage to (if (it.stage == "L") it.round else 0) }.forEach { (k, gs) ->
                    Spacer(Modifier.height(24.dp))
                    BasicText(Tourney.title(k.first, k.second, cfg), style = sans(800, 10.sp, Paper.copy(alpha = 0.55f), tracking = 1.4.sp))
                    Spacer(Modifier.height(6.dp))
                    gs.forEach { g ->
                        val involved = g.a == who || g.b == who
                        val canOpen = g.room.isNotBlank() && !g.done
                        val tail = when {
                            g.w == "tie" -> "TIE ${g.ra}-${g.rb}"
                            g.done -> "${g.w} won ${maxOf(g.ra, g.rb)}-${minOf(g.ra, g.rb)}".uppercase()
                            canOpen -> if (involved) "LIVE" else "WATCH"
                            Tourney.playable(g, games) -> "NEXT"
                            else -> "LATER"
                        }
                        Row(
                            Modifier.fillMaxWidth().then(if (canOpen) Modifier.press(g.key) { open = g.room } else Modifier)
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicText("${g.a} v ${g.b}", Modifier.weight(1f), style = sans(if (involved) 800 else 600, 15.sp, if (g.done) Paper.copy(alpha = 0.6f) else Paper))
                            BasicText(tail, style = sans(800, 10.sp, if (tail == "LIVE" || tail == "WATCH") Orange else Paper.copy(alpha = 0.6f), tracking = 0.8.sp))
                        }
                    }
                }
                val tw = if (cfg.po == "final" && players.size >= 4) Tourney.tieWinner(games, "T", cfg) else null
                if (tw != null) {
                    Spacer(Modifier.height(18.dp))
                    BasicText("$tw takes third.", style = sans(700, 13.sp, Paper.copy(alpha = 0.7f)))
                }
            }
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}
