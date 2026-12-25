package app.taiga

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class MatchEvent(
    val id: String,
    val kind: String,
    val who: String,
    val target: String = "",
    val note: String = "",
    val at: Long = System.currentTimeMillis(),
    /** Which frame of the session this happened in (0 when it is not tied to one). */
    val frame: Int = 0,
)

data class LoggedMatch(
    val id: Long,
    val game: String,
    val title: String = "",
    val date: String = todayIso(),
    val whenLabel: String = nowLabel(),
    val scores: Map<String, Int> = emptyMap(),
    val order: List<String> = emptyList(),
    val winner: String = "",
    val margin: String = "",
    val notes: String = "",
    val events: List<MatchEvent> = emptyList(),
    val source: String = "manual",
    val by: String = "",
    val at: Long = id,
)

enum class ScoreMode {
    RANKED_4,     // 4-way finishing order (Ludo: 1st=4, 2nd=2, 3rd=1, 4th=0)
    PLAYER_TALLY, // Per-player integer tally (Pool frames, Bingo rounds, RPS wins, F1 races, Among Us impostor wins)
    HEAD_TO_HEAD, // Two players + winner + optional margin/score (Cricket, PFL, Duel)
    WINNER_ONLY,  // Pick winner(s) + optional season/tourney note (Hand cricket, Digit war)
}

data class GameMeta(
    val key: String,
    val name: String,
    val unitLabel: String,
    val mode: ScoreMode,
    val eventKinds: List<String>,
    val players: List<String> = ORDER,
    val noteHint: String = "Optional note",
)

val GAME_META = listOf(
    GameMeta("ludo", "Ludo", "Matchday", ScoreMode.RANKED_4, listOf("Capture", "Token Home", "Three Sixes"), STAND, "Optional note, e.g. squares lost"),
    GameMeta("pool", "Cutthroat Pool", "Frames", ScoreMode.PLAYER_TALLY, listOf("Pot", "Foul", "Elimination", "Comeback"), noteHint = "Optional note, e.g. potted two in one visit"),
    GameMeta("bingo", "Bingo", "Rounds won", ScoreMode.PLAYER_TALLY, listOf("Line", "Full House", "Missed Call"), listOf("ARYR", "ARYK", "NIKK")),
    GameMeta("rps", "Rock Paper Scissors", "Wins", ScoreMode.PLAYER_TALLY, listOf("Rock", "Paper", "Scissors", "Streak"), listOf("ARYR", "ARYK", "NIKK")),
    GameMeta("cricket", "Real Cricket", "Match", ScoreMode.HEAD_TO_HEAD, emptyList(), listOf("ARYR", "ARYK", "NIKK")),
    GameMeta("race1", "F1", "Races won", ScoreMode.PLAYER_TALLY, listOf("P1", "Pole", "Fastest Lap", "Overtake", "DNF"), listOf("ARYR", "ARYK", "NIKK")),
    GameMeta("among", "Among Us", "Impostor wins", ScoreMode.PLAYER_TALLY, listOf("Impostor Win", "Crew Win", "Wrong Eject", "Clutch")),
    GameMeta("pfl", "Pen fight", "Match / Title", ScoreMode.HEAD_TO_HEAD, listOf("Knockout", "Ring Out", "Leg Win", "Draw")),
    GameMeta("handc", "Hand cricket", "Tourney / Win", ScoreMode.WINNER_ONLY, emptyList()),
    GameMeta("dots", "Dots & Boxes", "Matches", ScoreMode.PLAYER_TALLY, listOf("Box", "Chain")),
    GameMeta("duel", "Duel series", "Fixture", ScoreMode.HEAD_TO_HEAD, emptyList(), listOf("ARYR", "ARYK")),
    GameMeta("digit", "Digit war", "Title / Bout", ScoreMode.WINNER_ONLY, listOf("Pin")),
).associateBy { it.key }

fun todayIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
fun nowLabel(): String = SimpleDateFormat("d MMM, HH:mm", Locale.US).format(Date())

/** Noon on the given yyyy-MM-dd day, in this phone's time zone: where a back-dated entry sits in the list. */
fun noonMillis(iso: String): Long = try {
    val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(iso)!!
    java.util.Calendar.getInstance().apply { time = d; set(java.util.Calendar.HOUR_OF_DAY, 12) }.timeInMillis
} catch (e: Exception) {
    System.currentTimeMillis()
}

fun labelForDate(iso: String): String = try {
    SimpleDateFormat("d MMM yyyy", Locale.US).format(SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(iso)!!)
} catch (e: Exception) {
    iso
}

fun ludoPointsForOrder(order: List<String>): Map<String, Int> {
    val pts = listOf(4, 2, 1, 0)
    return order.mapIndexed { idx, p -> p to (pts.getOrElse(idx) { 0 }) }.toMap()
}

// ───────── Player aliases for auto-loggers ─────────

object AliasStore {
    private const val PREF = "taiga_aliases"

    fun getAliases(ctx: Context, source: String): Map<String, String> {
        val p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val raw = p.getString(source, null)
        if (raw != null) {
            val out = mutableMapOf<String, String>()
            runCatching {
                val o = JSONObject(raw)
                o.keys().forEach { k -> out[k] = o.getString(k) }
            }
            if (out.isNotEmpty()) return out
        }
        return ORDER.associateWith { it }
    }

    fun saveAliases(ctx: Context, source: String, map: Map<String, String>) {
        val o = JSONObject()
        map.forEach { (player, alias) -> o.put(player, alias.trim().ifBlank { player }) }
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(source, o.toString()).apply()
    }

    /** Maps an observed in-game name back to one of the 4 TAIGA players, or null. */
    fun resolvePlayer(ctx: Context, source: String, observed: String): String? {
        val clean = observed.trim().lowercase()
        if (clean.isBlank()) return null
        val aliases = getAliases(ctx, source)
        aliases.entries.firstOrNull { (player, alias) ->
            val a = alias.trim().lowercase()
            clean == player.lowercase() || clean == a || (a.length >= 3 && clean.contains(a))
        }?.let { return it.key }
        return smartPlayerMatch(observed)
    }
}

/**
 * Pure-Kotlin fallback matching common first/full names to the four TAIGA handles so auto-logged
 * frame rows stay attributed even when a player forgot to save an alias beforehand.
 */
fun smartPlayerMatch(raw: String): String? {
    val c = raw.trim().lowercase()
    if (c.isBlank() || c.endsWith("(bot)") || c.startsWith("bot:")) return null
    ORDER.firstOrNull { c == it.lowercase() || c.contains(it.lowercase()) }?.let { return it }
    return when {
        c == "nikhil" || c.startsWith("nikhil") || c == "nik" -> "NIKK"
        c == "ayush" || c.startsWith("ayush") -> "AYUR"
        c == "aryan raj" || (c.contains("aryan") && c.contains("raj")) -> "ARYR"
        c == "aryan ojha" || (c.contains("aryan") && c.contains("ojha")) -> "ARYK"
        else -> null
    }
}

/** Returns the canonical TAIGA handle for a frame row when recognized, otherwise the trimmed raw name. */
fun normalizeFrameName(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.endsWith("(bot)")) return trimmed
    return smartPlayerMatch(trimmed) ?: trimmed
}

// ───────── Local JSON store + Repo abstraction ─────────

class MatchStore(ctx: Context) {
    private val p = ctx.getSharedPreferences("taiga_matches", Context.MODE_PRIVATE)

    fun load(): List<LoggedMatch> {
        val raw = p.getString("list", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i -> decodeMatch(arr.optJSONObject(i)) }
        }.getOrDefault(emptyList())
    }

    fun save(list: List<LoggedMatch>) {
        val arr = JSONArray()
        list.forEach { arr.put(encodeMatch(it)) }
        p.edit().putString("list", arr.toString()).apply()
    }

    private fun encodeMatch(m: LoggedMatch): JSONObject = JSONObject().apply {
        put("id", m.id)
        put("game", m.game)
        put("title", m.title)
        put("date", m.date)
        put("whenLabel", m.whenLabel)
        put("scores", JSONObject().apply { m.scores.forEach { (k, v) -> put(k, v) } })
        put("order", JSONArray().apply { m.order.forEach { put(it) } })
        put("winner", m.winner)
        put("margin", m.margin)
        put("notes", m.notes)
        put("events", JSONArray().apply {
            m.events.forEach { e ->
                put(JSONObject().apply {
                    put("id", e.id)
                    put("kind", e.kind)
                    put("who", e.who)
                    put("target", e.target)
                    put("note", e.note)
                    put("at", e.at)
                    put("frame", e.frame)
                })
            }
        })
        put("source", m.source)
        put("by", m.by)
        put("at", m.at)
    }

    private fun decodeMatch(o: JSONObject?): LoggedMatch? {
        if (o == null) return null
        val id = o.optLong("id", 0L)
        if (id == 0L) return null
        val scoresObj = o.optJSONObject("scores")
        val scores = mutableMapOf<String, Int>()
        scoresObj?.keys()?.forEach { k -> scores[k] = scoresObj.optInt(k, 0) }
        val orderArr = o.optJSONArray("order")
        val order = if (orderArr != null) (0 until orderArr.length()).map { orderArr.getString(it) } else emptyList()
        val evArr = o.optJSONArray("events")
        val events = if (evArr != null) {
            (0 until evArr.length()).mapNotNull { i ->
                val e = evArr.optJSONObject(i) ?: return@mapNotNull null
                MatchEvent(
                    id = e.optString("id", "${id}_$i"),
                    kind = e.optString("kind", ""),
                    who = e.optString("who", ""),
                    target = e.optString("target", ""),
                    note = e.optString("note", ""),
                    at = e.optLong("at", id),
                    frame = e.optInt("frame", 0),
                )
            }
        } else emptyList()
        return LoggedMatch(
            id = id,
            game = o.optString("game", ""),
            title = o.optString("title", ""),
            date = o.optString("date", ""),
            whenLabel = o.optString("whenLabel", ""),
            scores = scores,
            order = order,
            winner = o.optString("winner", ""),
            margin = o.optString("margin", ""),
            notes = o.optString("notes", ""),
            events = events,
            source = o.optString("source", "manual"),
            by = o.optString("by", ""),
            at = o.optLong("at", id),
        )
    }
}

interface MatchRepo {
    fun listen(onChange: (List<LoggedMatch>) -> Unit): () -> Unit
    fun add(match: LoggedMatch)
    fun edit(match: LoggedMatch)
    fun appendEvent(matchId: Long, event: MatchEvent)
    fun remove(matchId: Long)
}

class LocalMatchRepo(ctx: Context, private val who: String) : MatchRepo {
    private val store = MatchStore(ctx)
    private var list = store.load()
    private var cb: (List<LoggedMatch>) -> Unit = {}

    private fun push() {
        store.save(list)
        cb(list)
    }

    override fun listen(onChange: (List<LoggedMatch>) -> Unit): () -> Unit {
        cb = onChange
        onChange(list)
        return { cb = {} }
    }

    override fun add(match: LoggedMatch) {
        list = store.load()
        val m = if (match.by.isBlank()) match.copy(by = who) else match
        list = listOf(m) + list.filterNot { it.id == m.id }
        push()
    }

    override fun edit(match: LoggedMatch) = add(match)

    override fun appendEvent(matchId: Long, event: MatchEvent) {
        list = store.load()
        list = list.map { m ->
            if (m.id == matchId) m.copy(events = m.events + event) else m
        }
        push()
    }

    override fun remove(matchId: Long) {
        list = store.load()
        list = list.filterNot { it.id == matchId }
        push()
    }
}

class CloudMatchRepo(private val ctx: Context, private val who: String) : MatchRepo {
    private val store = MatchStore(ctx)

    override fun listen(onChange: (List<LoggedMatch>) -> Unit): () -> Unit {
        // Emit cached local matches immediately while Firestore connects.
        onChange(store.load())
        return Cloud.listenMatches { remote ->
            store.save(remote)
            onChange(remote)
        }
    }

    override fun add(match: LoggedMatch) {
        val m = if (match.by.isBlank()) match.copy(by = who) else match
        Cloud.addMatch(m)
    }

    /** Only adding events is one person's call; any other change waits for a second. */
    override fun edit(match: LoggedMatch) {
        val old = store.load().firstOrNull { it.id == match.id }
        when {
            old == null -> add(match)
            old == match -> Unit
            old.copy(events = match.events) == match && match.events.containsAll(old.events) -> Cloud.addMatch(match)
            else -> Cloud.proposeEdit(match, who)
        }
    }

    override fun appendEvent(matchId: Long, event: MatchEvent) {
        Cloud.appendMatchEvent(matchId, event)
    }

    override fun remove(matchId: Long) {
        val m = store.load().firstOrNull { it.id == matchId } ?: return
        Cloud.propose(Proposal("delete", matchId.toString(), m.game, matchId, who))
    }
}

/**
 * Helper for background services (like LudoWatcherService) to log a match directly
 * to Firestore (if verified/signed in) and local cache.
 */
object QuickMatchLogger {
    fun log(ctx: Context, who: String, match: LoggedMatch) {
        val store = MatchStore(ctx)
        val current = store.load()
        val m = if (match.by.isBlank()) match.copy(by = who) else match
        store.save(listOf(m) + current.filterNot { it.id == m.id })
        if (Cloud.available(ctx)) {
            Cloud.addMatch(m)
        }
    }
}

// ───────── Live aggregation into GAMES, POOL, Ludo ─────────

/** Majority rule: organised contests require at least 3 TAIGA members; smaller matches are friendlies. */
fun isOrganisedContest(m: LoggedMatch): Boolean {
    if (m.game == "duel") return true
    val participants = buildSet {
        m.order.filterTo(this) { it in ORDER }
        m.scores.entries.filter { it.key in ORDER && it.value > 0 }.forEach { add(it.key) }
    }
    if (participants.isNotEmpty()) return participants.size >= 3
    // Winner-only logs (like tourney champions) count when explicitly tagged
    return m.source == "tour" || m.source == "tourney"
}

fun liveGames(
    logged: List<LoggedMatch>,
    handTours: List<Pair<String, Map<String, Any?>>> = emptyList(),
    dotsGames: List<DbGame> = emptyList(),
): List<GameDef> {
    if (logged.isEmpty() && handTours.isEmpty() && dotsGames.isEmpty()) return GAMES
    val byGame = logged.groupBy { it.game }
    return GAMES.map { g ->
        if (g.key == "handc") {
            val champs = handTours.mapNotNull { (_, doc) -> Tourney.completedChampion(doc) }
            if (champs.isEmpty()) return@map g
            val merged = g.v.toMutableMap()
            champs.forEach { c -> merged[c] = (merged[c] ?: 0) + 1 }
            return@map GameDef(g.key, g.name, g.unit, g.total + champs.size, g.noun, g.cup, g.slot, merged, g.school, g.onTab)
        }
        val extra = byGame[g.key].orEmpty().filter { isOrganisedContest(it) }
        val dotsDone = if (g.key == "dots") {
            dotsGames.filter { it.status == "done" && it.players.size >= 3 && it.winners().isNotEmpty() }
        } else emptyList()
        if (extra.isEmpty() && dotsDone.isEmpty()) return@map g
        // pen fight and digit war are counted in titles and seasons, which a single logged match is not
        if (g.key in setOf("pfl", "digit")) return@map g
        val merged = g.v.toMutableMap()
        var deltaTotal = 0
        if (dotsDone.isNotEmpty()) {
            dotsDone.forEach { d ->
                d.winners().filter { it in ORDER }.forEach { w -> merged[w] = (merged[w] ?: 0) + 1 }
                deltaTotal += 1
            }
        }
        when (g.key) {
            "ludo" -> {
                extra.forEach { m ->
                    val pts = if (m.order.isNotEmpty()) ludoPointsForOrder(m.order) else m.scores
                    pts.forEach { (p, s) -> merged[p] = (merged[p] ?: 0) + s }
                    deltaTotal += 1
                }
            }
            "pool" -> {
                extra.forEach { m ->
                    m.scores.forEach { (p, s) ->
                        merged[p] = (merged[p] ?: 0) + s
                        deltaTotal += s
                    }
                }
            }
            else -> {
                extra.forEach { m ->
                    if (m.winner.isNotBlank()) {
                        val winners = m.winner.split("&", ",").map { it.trim() }.filter { it in ORDER }
                        winners.forEach { w -> merged[w] = (merged[w] ?: 0) + 1 }
                        deltaTotal += 1
                    } else if (m.scores.isNotEmpty()) {
                        m.scores.forEach { (p, s) ->
                            merged[p] = (merged[p] ?: 0) + s
                            deltaTotal += s
                        }
                    }
                }
            }
        }
        GameDef(g.key, g.name, g.unit, g.total + deltaTotal, g.noun, g.cup, g.slot, merged, g.school)
    }
}

fun livePool(logged: List<LoggedMatch>): List<Sess> {
    val extra = logged.filter { it.game == "pool" && isOrganisedContest(it) }.sortedBy { it.at }
    if (extra.isEmpty()) return POOL
    return POOL + extra.map { m ->
        Sess(m.date, ORDER.map { p -> m.scores[p] })
    }
}

fun liveLudo(base: Ludo, logged: List<LoggedMatch>): Ludo {
    val extra = logged.filter { it.game == "ludo" && it.order.size >= 2 && isOrganisedContest(it) }.sortedBy { it.at }
    if (extra.isEmpty()) return base
    val md = base.md.toMutableList()
    val res = base.res.mapValues { it.value.toMutableList() }.toMutableMap()
    val cum = base.cum.mapValues { it.value.toMutableList() }.toMutableMap()

    extra.forEachIndexed { idx, m ->
        val pts = ludoPointsForOrder(m.order)
        val totals = STAND.associateWith { p -> (cum[p]?.lastOrNull() ?: 0) + (pts[p] ?: 0) }
        val overall = STAND.sortedByDescending { totals[it] ?: 0 }
        STAND.forEach { p ->
            val rank = m.order.indexOf(p).let { if (it >= 0) it + 1 else 4 }
            res.getOrPut(p) { mutableListOf() }.add(rank)
            cum.getOrPut(p) { mutableListOf() }.add(totals[p] ?: 0)
        }
        val num = base.md.size + idx + 1
        md.add(
            Md(
                t = m.title.ifBlank { "Matchday $num" },
                x = m.notes.ifBlank { "Logged via ${m.source}." },
                whenS = m.whenLabel.ifBlank { m.date },
                order = m.order,
                overall = overall,
            ),
        )
    }
    return Ludo(md, res, cum)
}
