package app.taiga

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.FirebaseFirestore

/** The four seats, in turn order. Every online game is these four. */
val LUDO_SEATS: List<String> = LudoRules.STANDARD.turnOrder

/** How a room is stored: one document per game, the engine's own state in it, and a `talk` collection for hands and messages. */
object LudoLive {
    private val db get() = FirebaseFirestore.getInstance()
    private fun room(id: String) = db.collection("ludolive").document(id)

    fun fresh(host: String, id: Long): Map<String, Any> = mapOf(
        "host" to host, "at" to id, "status" to "lobby", "seats" to LUDO_SEATS, "joined" to listOf(host),
        "seen" to RoomPresence.fresh(host), "state" to "", "rev" to 0L, "ev" to emptyList<String>(), "actor" to "", "log" to "",
    )

    fun create(id: String, data: Map<String, Any>) { room(id).set(data) }

    fun listenRooms(onChange: (List<Pair<String, Map<String, Any?>>>) -> Unit): () -> Unit {
        val r = db.collection("ludolive").whereGreaterThan("at", System.currentTimeMillis() - 12L * 3600_000L)
            .addSnapshotListener { s, _ -> if (s != null) onChange(s.documents.mapNotNull { d -> d.data?.let { d.id to it } }) }
        return { r.remove() }
    }

    fun listen(id: String, onChange: (Map<String, Any?>) -> Unit): () -> Unit {
        val r = room(id).addSnapshotListener { s, _ -> s?.data?.let(onChange) }
        return { r.remove() }
    }

    /** Takes a seat. The fourth player in starts the game. */
    fun join(id: String, me: String) {
        val ref = room(id)
        db.runTransaction<Boolean> { tx ->
            val cur = tx.get(ref).data ?: return@runTransaction false
            val joined = names(cur["joined"])
            if (cur["status"] != "lobby" || me !in LUDO_SEATS || me in joined) return@runTransaction false
            val now = joined + me
            val up = mutableMapOf<String, Any>("joined" to now)
            if (now.size == LUDO_SEATS.size) {
                up["status"] = "play"
                up["state"] = LudoStateCodec.encode(LudoEngine.newGame())
            }
            tx.update(ref, up)
            true
        }
    }

    /** Starts a waiting room with the players who are in, two or three of them. Everyone else watches. */
    fun start(id: String, me: String) {
        val ref = room(id)
        db.runTransaction<Boolean> { tx ->
            val cur = tx.get(ref).data ?: return@runTransaction false
            val joined = names(cur["joined"])
            if (cur["status"] != "lobby" || me !in joined || joined.size !in 2 until LUDO_SEATS.size) return@runTransaction false
            val rules = LudoRules.forPlayers(joined)
            tx.update(ref, mapOf("status" to "play", "state" to LudoStateCodec.encode(LudoEngine.newGame(rules)), "players" to rules.turnOrder))
            true
        }
    }

    /**
     * Applies one command to the room's own copy of the game, in a transaction, so two phones cannot both move.
     * [make] builds the command from the state as it is on the server.
     */
    fun act(id: String, me: String, make: (LudoState) -> LudoCommand, done: (Boolean) -> Unit) {
        val ref = room(id)
        db.runTransaction<Boolean> { tx ->
            val cur = tx.get(ref).data ?: return@runTransaction false
            if (cur["status"] != "play") return@runTransaction false
            val st = LudoStateCodec.decode(cur["state"] as? String ?: "") ?: return@runTransaction false
            if (st.currentPlayerId != me) return@runTransaction false
            val res = LudoEngine.apply(st, make(st)) as? LudoTransition.Accepted ?: return@runTransaction false
            val log = cur["log"] as? String ?: ""
            val entries = LudoLog.entries(st, res.events, res.state, parseLog(log, 0L))
            val up = mutableMapOf<String, Any>(
                "state" to LudoStateCodec.encode(res.state), "rev" to res.state.revision,
                "ev" to res.events.mapNotNull(::encodeEv), "actor" to me,
                "log" to log + entries.joinToString("") { "${it.kind}|${it.who}|${it.target}|${it.note}\n" },
            )
            if (res.state.phase == LudoPhase.COMPLETE) up["status"] = "done"
            tx.update(ref, up)
            true
        }.addOnCompleteListener { done(it.isSuccessful && it.result == true) }
    }

    fun talk(id: String, from: String, kind: String, v: String) {
        room(id).collection("talk").add(mapOf("from" to from, "kind" to kind, "v" to v.take(160), "at" to System.currentTimeMillis()))
    }

    /** Hands and messages sent after [since]. */
    fun listenTalk(id: String, since: Long, onNew: (Map<String, Any?>) -> Unit): () -> Unit {
        val r = room(id).collection("talk").whereGreaterThan("at", since).orderBy("at")
            .addSnapshotListener { s, _ ->
                s?.documentChanges?.filter { it.type == DocumentChange.Type.ADDED }?.forEach { c -> onNew(c.document.data) }
            }
        return { r.remove() }
    }

    fun names(v: Any?): List<String> = (v as? List<*>)?.map { it.toString() } ?: emptyList()

    fun num(v: Any?): Long = (v as? Number)?.toLong() ?: 0L

    fun parseLog(log: String, base: Long): List<MatchEvent> = log.split('\n').filter { it.isNotBlank() }.mapIndexed { i, line ->
        val f = line.split('|')
        MatchEvent("l$i", f[0], f.getOrElse(1) { "" }, f.getOrElse(2) { "" }, f.getOrElse(3) { "" }, base + i)
    }
}

/** What the room sends to the other phones about one move, so they can play it back. Positions are walk indexes. */
internal fun encodeEv(e: LudoEvent): String? = when (e) {
    is LudoEvent.DieRolled -> "r|${e.playerId}|${e.value}"
    is LudoEvent.TokenMoved -> "m|${e.playerId}|${e.tokenId}|${walkIndex(e.from)}|${walkIndex(e.to)}"
    is LudoEvent.TokenCaptured -> "c|${e.byPlayerId}|${e.tokenId}|${e.ownerId}"
    is LudoEvent.TokenFinished -> "h|${e.playerId}|${e.tokenId}"
    is LudoEvent.TokenEntered -> "e|${e.playerId}|${e.tokenId}"
    is LudoEvent.PlayerPlaced -> "p|${e.playerId}|${e.place}"
    is LudoEvent.TurnPassed -> "t|${e.fromPlayerId}|${e.toPlayerId}|${e.reason}"
    is LudoEvent.NoLegalMove -> "n|${e.playerId}|${e.die}"
    is LudoEvent.SixesForfeit -> "x|${e.playerId}"
    is LudoEvent.GameCompleted -> null
}

internal fun decodeEv(s: String): LudoEvent? {
    val f = s.split('|')
    return runCatching {
        when (f[0]) {
            "r" -> LudoEvent.DieRolled(f[1], f[2].toInt())
            "m" -> LudoEvent.TokenMoved(f[1], f[2], positionAt(f[3].toInt()), positionAt(f[4].toInt()))
            "c" -> LudoEvent.TokenCaptured(f[1], f[2], f[3])
            "h" -> LudoEvent.TokenFinished(f[1], f[2])
            "e" -> LudoEvent.TokenEntered(f[1], f[2])
            "p" -> LudoEvent.PlayerPlaced(f[1], f[2].toInt())
            "t" -> LudoEvent.TurnPassed(f[1], f[2], f[3])
            "n" -> LudoEvent.NoLegalMove(f[1], f[2].toInt())
            "x" -> LudoEvent.SixesForfeit(f[1])
            else -> null
        }
    }.getOrNull()
}

/**
 * The record of a game, for the match history and the story writer. Besides the plain moves it keeps the moments
 * a story turns on: how far each player had got when someone brought their first token out, when someone's last
 * token reached the home lane, and when someone finished; and how many squares a capture cost.
 */
object LudoLog {
    /** Squares a token has covered: 0 in the yard, 1 on the start square, 57 at home. */
    fun squares(p: TokenPosition): Int = when (p) {
        TokenPosition.Yard -> 0
        TokenPosition.Finished -> 57
        else -> walkIndex(p) + 1
    }

    /** Every player's total squares, as "ARYR=12,NIKK=0,...". */
    fun standings(state: LudoState): String =
        state.players.joinToString(",") { p -> "${p.id}=${p.tokens.sumOf { squares(it.position) }}" }

    private fun inLane(p: TokenPosition) = p is TokenPosition.Home || p == TokenPosition.Finished

    fun entries(before: LudoState, events: List<LudoEvent>, after: LudoState, prior: List<MatchEvent>): List<MatchEvent> {
        val out = mutableListOf<MatchEvent>()
        fun add(kind: String, who: String, target: String = "", note: String = "") {
            out += MatchEvent("l${prior.size + out.size}", kind, who, target, note, prior.size + out.size.toLong())
        }
        events.forEach { e ->
            when (e) {
                is LudoEvent.DieRolled -> add("roll", e.playerId, note = "${e.value}")
                is LudoEvent.TokenEntered -> {
                    if (prior.none { it.kind == "enter" && it.who == e.playerId }) add("first_out", e.playerId, note = standings(before))
                    add("enter", e.playerId)
                }
                is LudoEvent.TokenMoved -> {
                    add("move", e.playerId, note = "${walkIndex(e.from)}>${walkIndex(e.to)}")
                    val was = before.player(e.playerId)?.tokens
                    val now = after.player(e.playerId)?.tokens
                    if (was != null && now != null && !was.all { inLane(it.position) } && now.all { inLane(it.position) }) {
                        add("last_in_lane", e.playerId, note = standings(after))
                    }
                }
                is LudoEvent.TokenCaptured -> {
                    val lost = before.player(e.ownerId)?.tokens?.firstOrNull { it.id == e.tokenId }?.position?.let(::squares) ?: 0
                    add("capture", e.byPlayerId, e.ownerId, "lost=$lost")
                }
                is LudoEvent.TokenFinished -> add("home", e.playerId, note = standings(after))
                is LudoEvent.PlayerPlaced -> add("placed", e.playerId, note = "${e.place};${standings(after)}")
                is LudoEvent.SixesForfeit -> add("forfeit", e.playerId)
                else -> {}
            }
        }
        return out
    }
}

/** The first screen of Ludo: online or one phone, and the online games still open. */
@Composable
fun LudoHub(who: String?, repo: MatchRepo?, verified: Boolean, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val canOnline = who != null && who in LUDO_SEATS && verified && Cloud.available(ctx)
    var mode by remember { mutableStateOf("") }
    var openId by remember { mutableStateOf("") }
    when (mode) {
        "local" -> LudoPlayScreen(who, repo, null) { mode = "" }
        "room" -> LudoRoom(openId, who ?: "", repo) { mode = "" }
        else -> {
            BackHandler(onBack = onBack)
            var rooms by remember { mutableStateOf<List<Pair<String, Map<String, Any?>>>>(emptyList()) }
            DisposableEffect(canOnline) {
                val off: () -> Unit = if (canOnline) LudoLive.listenRooms { rooms = it } else ({})
                onDispose { off() }
            }
            val clock = rememberRoomClock()
            val mine = rooms.filter { (_, m) ->
                RoomPresence.alive(m, clock) && (who in LudoLive.names(m["seats"]) || m["status"] == "play")
            }.sortedByDescending { it.first }
            Box(Modifier.fillMaxSize().background(Black).pointerInput(Unit) { detectTapGestures { } }) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(top = 28.dp, bottom = 140.dp, start = 18.dp, end = 18.dp)) {
                    BasicText("LUDO", style = sans(800, 11.sp, Orange, tracking = 1.4.sp))
                    BasicText("Play", style = sans(800, 54.sp, Paper, tracking = (-2.4).sp, line = 54.sp))
                    Spacer(Modifier.height(24.dp))
                    Column(
                        Modifier.fillMaxWidth().press(canOnline) {
                            if (canOnline) {
                                val id = System.currentTimeMillis()
                                LudoLive.create(id.toString(), LudoLive.fresh(who ?: "", id))
                                openId = id.toString(); mode = "room"
                            }
                        }.background(if (canOnline) Orange else Paper.copy(alpha = 0.15f)).padding(18.dp),
                    ) {
                        BasicText("ONLINE", style = sans(900, 30.sp, if (canOnline) Black else Paper.copy(alpha = 0.5f), tracking = (-1.2).sp))
                        Spacer(Modifier.height(6.dp))
                        BasicText(
                            if (canOnline) "All four, each on their own phone. You open a room, the others join it from here. Your side of the board is always at the bottom right."
                            else "Needs a signed-in account that has been verified with an invite code.",
                            style = sans(500, 13.sp, if (canOnline) Black else Paper.copy(alpha = 0.5f), line = 18.sp),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Column(Modifier.fillMaxWidth().press("local") { mode = "local" }.background(Paper).padding(18.dp)) {
                        BasicText("ONE PHONE", style = sans(900, 30.sp, Black, tracking = (-1.2).sp))
                        Spacer(Modifier.height(6.dp))
                        BasicText("Pass it round. Results are logged only if you say so.", style = sans(500, 13.sp, Black, line = 18.sp))
                    }
                    if (mine.isNotEmpty()) {
                        Spacer(Modifier.height(26.dp))
                        BasicText("OPEN ROOMS", style = sans(800, 11.sp, Paper.copy(alpha = 0.6f), tracking = 1.2.sp))
                        mine.forEach { (id, m) ->
                            val joined = LudoLive.names(m["joined"])
                            Row(
                                Modifier.fillMaxWidth().press(id) { openId = id; mode = "room" }.padding(vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    BasicText("${m["host"]}'s room", style = sans(800, 18.sp, Paper))
                                    BasicText(
                                        if (m["status"] == "lobby") "Waiting, ${joined.size}/4 in" else "Playing",
                                        style = sans(500, 12.sp, Paper.copy(alpha = 0.6f)),
                                    )
                                }
                                BasicText(if (who in joined) "OPEN" else if (m["status"] == "play") "WATCH" else "JOIN", style = sans(800, 11.sp, Orange, tracking = 1.sp))
                            }
                        }
                    }
                }
                BackPill(onBack, Modifier.align(Alignment.BottomStart))
            }
        }
    }
}

/** A room: the waiting screen until all four are in, then the match. */
@Composable
private fun LudoRoom(id: String, me: String, repo: MatchRepo?, onBack: () -> Unit) {
    RoomHeartbeat("ludolive", id, me)
    var room by remember { mutableStateOf<Map<String, Any?>?>(null) }
    DisposableEffect(id) {
        val off = LudoLive.listen(id) { room = it }
        onDispose { off() }
    }
    val m = room
    val status = m?.get("status") as? String ?: ""
    if (m != null && status != "lobby") {
        LudoPlayScreen(me, repo, LudoOnline(id, me), onBack)
        return
    }
    BackHandler(onBack = onBack)
    val joined = LudoLive.names(m?.get("joined"))
    Box(Modifier.fillMaxSize().background(Black).pointerInput(Unit) { detectTapGestures { } }) {
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(top = 28.dp, start = 18.dp, end = 18.dp)) {
            BasicText("LUDO ROOM", style = sans(800, 11.sp, Orange, tracking = 1.4.sp))
            BasicText(if (m == null) "Opening the room" else "${joined.size}/4 in", style = sans(800, 44.sp, Paper, tracking = (-1.8).sp))
            Spacer(Modifier.height(18.dp))
            LUDO_SEATS.forEach { n ->
                val inn = n in joined
                Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(n, Modifier.weight(1f), style = sans(800, 22.sp, if (inn) inkOf(n) else Paper.copy(alpha = 0.3f)))
                    BasicText(if (inn) "IN" else "WAITING", style = sans(800, 10.sp, if (inn) Paper else Paper.copy(alpha = 0.4f), tracking = 1.sp))
                }
            }
            Spacer(Modifier.height(16.dp))
            BasicText(
                "The game starts when all four are in. The others find this room under Ludo, Play.",
                style = sans(400, 12.sp, Paper.copy(alpha = 0.55f), line = 17.sp),
            )
            Spacer(Modifier.height(22.dp))
            var sure by remember { mutableStateOf(false) }
            androidx.compose.runtime.LaunchedEffect(sure) { if (sure) { kotlinx.coroutines.delay(3000); sure = false } }
            if (m != null && me in joined && joined.size in 2 until LUDO_SEATS.size) {
                Box(Modifier.background(if (sure) Orange else Paper).press("start-now") { if (sure) LudoLive.start(id, me) else sure = true }.padding(horizontal = 22.dp, vertical = 15.dp)) {
                    BasicText(if (sure) "SURE? TAP AGAIN" else "START NOW WITH ${joined.size}", style = sans(800, 13.sp, Black, tracking = 1.2.sp))
                }
                Spacer(Modifier.height(8.dp))
                BasicText(
                    "Whoever is not in by then watches. A game with fewer than four players is not added to the match history.",
                    style = sans(400, 12.sp, Paper.copy(alpha = 0.55f), line = 17.sp),
                )
                Spacer(Modifier.height(14.dp))
            }
            if (m != null && me !in joined && me in LUDO_SEATS) {
                Box(Modifier.background(Orange).press("join") { LudoLive.join(id, me) }.padding(horizontal = 22.dp, vertical = 15.dp)) {
                    BasicText("JOIN", style = sans(800, 13.sp, Black, tracking = 1.2.sp))
                }
            }
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}

/** A hands row and a line to type in, for the people at the table. */
@Composable
internal fun TalkBar(onHand: (String) -> Unit, onSay: (String) -> Unit) {
    var hands by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    Column(Modifier.fillMaxWidth()) {
        if (hands) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Hands.REACTIONS.forEach { n ->
                    Box(Modifier.press(n) { onHand(n); hands = false }) { HandSticker(n, 38.dp, Black, Orange) }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BasicText("HANDS", Modifier.press("hands") { hands = !hands }.background(if (hands) Orange else Paper.copy(alpha = 0.15f)).padding(horizontal = 11.dp, vertical = 9.dp),
                style = sans(800, 10.sp, if (hands) Black else Paper, tracking = 0.8.sp))
            Box(Modifier.weight(1f).background(Paper.copy(alpha = 0.1f)).padding(horizontal = 10.dp, vertical = 9.dp)) {
                if (text.isEmpty()) BasicText("Say something", style = sans(500, 12.sp, Paper.copy(alpha = 0.4f)))
                BasicTextField(
                    text, { text = it.take(120) }, singleLine = true,
                    textStyle = sans(500, 12.sp, Paper), cursorBrush = SolidColor(Orange),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (text.isNotBlank()) { onSay(text.trim()); text = "" } }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            BasicText("SEND", Modifier.press("send") { if (text.isNotBlank()) { onSay(text.trim()); text = "" } }.padding(vertical = 9.dp),
                style = sans(800, 10.sp, Orange, tracking = 0.8.sp))
        }
    }
}
