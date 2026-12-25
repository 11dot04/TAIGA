package app.taiga

/** One game of the tournament: who plays whom, the room it is played in, and how it ended. */
data class TGame(
    val key: String, val stage: String, val round: Int, val a: String, val b: String,
    val room: String, val w: String, val ra: Int, val rb: Int,
) {
    val done get() = w.isNotBlank()
}

data class TRow(val name: String, val played: Int, val won: Int, val lost: Int, val tied: Int, val pts: Int, val diff: Int, val runs: Int)

/**
 * What the host picks before the league starts.
 * [meet] is how many times each pair plays in the league (1 or 2), [win] and [tie] the points for those results,
 * [po] the playoff system (final, semis, ipl, none) and [bo] the length of each playoff series (1 or 3).
 */
data class TCfg(
    val meet: Int = 1,
    val win: Int = 2,
    val tie: Int = 1,
    val po: String = "final",
    val bo: Int = 3,
    val overs: Int = 0,     // 0 = until out, else 1..10 overs
    val wickets: Int = 1,   // 1..5 wickets per innings
) {
    val need get() = bo / 2 + 1

    fun toMap(): Map<String, Any> = mapOf(
        "meet" to meet.toLong(),
        "win" to win.toLong(),
        "tie" to tie.toLong(),
        "po" to po,
        "bo" to bo.toLong(),
        "overs" to overs.toLong(),
        "wickets" to wickets.toLong(),
    )

    companion object {
        fun parse(m: Map<String, Any?>?): TCfg {
            val d = TCfg()
            fun n(k: String, def: Int) = (m?.get(k) as? Number)?.toInt() ?: def
            return TCfg(
                meet = n("meet", d.meet).coerceIn(1, 2),
                win = n("win", d.win).coerceIn(1, 5),
                tie = n("tie", d.tie).coerceIn(0, 3),
                po = (m?.get("po") as? String)?.takeIf { it in listOf("final", "semis", "ipl", "none") } ?: d.po,
                bo = if (n("bo", d.bo) >= 3) 3 else 1,
                overs = n("overs", d.overs).coerceIn(0, 10),
                wickets = n("wickets", d.wickets).coerceIn(1, 5),
            )
        }
    }
}

/** A playoff tie: who plays it, as seeds (#1) or the winner (W:F) or loser (L:Q1) of another tie. */
data class TieDef(val id: String, val title: String, val a: String, val b: String)

/**
 * The shape of a hand cricket tournament, with no screens in it: a round robin of 1 v 1 games across 3 or 4 players,
 * then the playoff system the host chose. A tied game does not count in a series and is played again.
 */
object Tourney {
    const val STAGE_LEAGUE = "L"
    val stageOrder = listOf("L", "Q1", "E", "S1", "S2", "Q2", "T", "F")

    fun game(stage: String, round: Int, a: String, b: String): Map<String, Any> = mapOf(
        "stage" to stage, "round" to round.toLong(), "a" to a, "b" to b, "room" to "", "w" to "", "ra" to 0L, "rb" to 0L,
    )

    /** Round-robin schedule supporting 3 or 4 players. A second meeting repeats them with sides swapped. */
    fun league(p: List<String>, meet: Int = 1): Map<String, Map<String, Any>> {
        val rounds = if (p.size == 3) {
            listOf(
                listOf(p[0] to p[1]),
                listOf(p[1] to p[2]),
                listOf(p[0] to p[2]),
            )
        } else {
            listOf(
                listOf(p[0] to p[3], p[1] to p[2]),
                listOf(p[0] to p[2], p[3] to p[1]),
                listOf(p[0] to p[1], p[2] to p[3]),
            )
        }
        val all = if (meet >= 2) rounds + rounds.map { r -> r.map { (a, b) -> b to a } } else rounds
        return all.flatMapIndexed { r, ms -> ms.mapIndexed { i, (a, b) -> "L${r + 1}${i + 1}" to game(STAGE_LEAGUE, r + 1, a, b) } }.toMap()
    }

    fun ties(po: String, playerCount: Int = 4): List<TieDef> = if (playerCount == 3) {
        when (po) {
            "final" -> listOf(TieDef("F", "FINAL", "#1", "#2"))
            "semis", "ipl" -> listOf(TieDef("E", "ELIMINATOR", "#2", "#3"), TieDef("F", "FINAL", "#1", "W:E"))
            else -> emptyList()
        }
    } else {
        when (po) {
            "final" -> listOf(TieDef("F", "FINAL", "#1", "#2"), TieDef("T", "THIRD PLACE", "#3", "#4"))
            "semis" -> listOf(TieDef("S1", "SEMI-FINAL 1", "#1", "#4"), TieDef("S2", "SEMI-FINAL 2", "#2", "#3"), TieDef("F", "FINAL", "W:S1", "W:S2"))
            "ipl" -> listOf(
                TieDef("Q1", "QUALIFIER 1", "#1", "#2"), TieDef("E", "ELIMINATOR", "#3", "#4"),
                TieDef("Q2", "QUALIFIER 2", "L:Q1", "W:E"), TieDef("F", "FINAL", "W:Q1", "W:Q2"),
            )
            else -> emptyList()
        }
    }

    fun title(stage: String, round: Int, cfg: TCfg): String {
        if (stage == STAGE_LEAGUE) return "LEAGUE · ROUND $round"
        val t = (ties("final") + ties("semis") + ties("ipl")).firstOrNull { it.id == stage }?.title ?: stage
        return if (cfg.bo > 1) "$t · BEST OF ${cfg.bo}" else t
    }

    private fun num(v: Any?) = (v as? Number)?.toInt() ?: 0

    fun parse(m: Map<String, Any?>?): List<TGame> = (m ?: emptyMap()).mapNotNull { (k, v) ->
        val g = v as? Map<*, *> ?: return@mapNotNull null
        TGame(
            k, g["stage"] as? String ?: "", num(g["round"]), g["a"] as? String ?: "", g["b"] as? String ?: "",
            g["room"] as? String ?: "", g["w"] as? String ?: "", num(g["ra"]), num(g["rb"]),
        )
    }.sortedWith(compareBy({ stageOrder.indexOf(it.stage) }, { it.round }, { it.key }))

    /** Points for a win and for a tie, then the difference in runs, then runs scored, then the order of the names. */
    fun table(games: List<TGame>, players: List<String>, cfg: TCfg = TCfg()): List<TRow> {
        val done = games.filter { it.stage == STAGE_LEAGUE && it.done }
        return players.map { n ->
            val mine = done.filter { it.a == n || it.b == n }
            val won = mine.count { it.w == n }
            val tied = mine.count { it.w == "tie" }
            val runs = mine.sumOf { if (it.a == n) it.ra else it.rb }
            val against = mine.sumOf { if (it.a == n) it.rb else it.ra }
            TRow(n, mine.size, won, mine.size - won - tied, tied, won * cfg.win + tied * cfg.tie, runs - against, runs)
        }.sortedWith(compareByDescending<TRow> { it.pts }.thenByDescending { it.diff }.thenByDescending { it.runs }.thenBy { players.indexOf(it.name) })
    }

    /** A league game can be played once both players have finished their earlier games. A playoff game, once added, can. */
    fun playable(g: TGame, all: List<TGame>): Boolean {
        if (g.done) return false
        if (g.stage != STAGE_LEAGUE) return true
        return all.none { it.stage == STAGE_LEAGUE && it.round < g.round && !it.done && (it.a == g.a || it.b == g.a || it.a == g.b || it.b == g.b) }
    }

    private fun leagueOver(games: List<TGame>) = games.any { it.stage == STAGE_LEAGUE } && games.filter { it.stage == STAGE_LEAGUE }.all { it.done }

    private fun wins(games: List<TGame>, stage: String): Triple<TGame, Int, Int>? {
        val s = games.filter { it.stage == stage }.sortedBy { it.round }
        val first = s.firstOrNull() ?: return null
        return Triple(first, s.count { it.w == first.a }, s.count { it.w == first.b })
    }

    /** Who has won a playoff tie, or null while it is open. */
    fun tieWinner(games: List<TGame>, stage: String, cfg: TCfg): String? {
        val (first, wa, wb) = wins(games, stage) ?: return null
        return when { wa >= cfg.need -> first.a; wb >= cfg.need -> first.b; else -> null }
    }

    fun tieLoser(games: List<TGame>, stage: String, cfg: TCfg): String? {
        val w = tieWinner(games, stage, cfg) ?: return null
        val first = wins(games, stage)?.first ?: return null
        return if (w == first.a) first.b else first.a
    }

    private fun resolve(src: String, games: List<TGame>, table: List<TRow>, cfg: TCfg): String? = when {
        src.startsWith("#") -> table.getOrNull(src.drop(1).toInt() - 1)?.name
        src.startsWith("W:") -> tieWinner(games, src.drop(2), cfg)
        src.startsWith("L:") -> tieLoser(games, src.drop(2), cfg)
        else -> null
    }

    /** The games that should exist now but do not: each playoff tie once its two sides are known, and the next game of a series still level. */
    fun advance(games: List<TGame>, players: List<String>, cfg: TCfg = TCfg()): Map<String, Map<String, Any>> {
        if (!leagueOver(games)) return emptyMap()
        val t = table(games, players, cfg)
        val out = linkedMapOf<String, Map<String, Any>>()
        for (d in ties(cfg.po, players.size)) {
            val x = resolve(d.a, games, t, cfg) ?: continue
            val y = resolve(d.b, games, t, cfg) ?: continue
            val s = games.filter { it.stage == d.id }.sortedBy { it.round }
            val n = s.size + 1
            val next = if (n % 2 == 1) game(d.id, n, x, y) else game(d.id, n, y, x)
            val open = s.isEmpty() || (s.all { it.done } && tieWinner(games, d.id, cfg) == null)
            if (open) out["${d.id}_$n"] = next
        }
        return out
    }

    fun champion(games: List<TGame>, players: List<String>, cfg: TCfg): String? =
        if (cfg.po == "none") (if (leagueOver(games)) table(games, players, cfg).firstOrNull()?.name else null) else tieWinner(games, "F", cfg)

    fun finished(games: List<TGame>, players: List<String>, cfg: TCfg): Boolean =
        champion(games, players, cfg) != null && (cfg.po != "final" || players.size < 4 || tieWinner(games, "T", cfg) != null)

    /**
     * Returns the champion of a finished tournament document that satisfies the majority rule (>= 3 members).
     * Prefers the explicitly saved `champion` field and falls back to computing it from `games` and `cfg`.
     */
    fun completedChampion(doc: Map<String, Any?>): String? {
        if (doc["status"] != "done") return null
        val players = (doc["players"] as? List<*>)?.map { it.toString() }?.filter { it in ORDER }.orEmpty().ifEmpty { ORDER }
        if (players.size < 3) return null
        val saved = doc["champion"] as? String
        if (saved != null && saved in ORDER) return saved
        val games = parse(doc["games"] as? Map<String, Any?>)
        val cfg = TCfg.parse(doc["cfg"] as? Map<String, Any?>)
        return champion(games, players, cfg)?.takeIf { it in ORDER }
    }
}
