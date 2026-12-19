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
 * The shape of a hand cricket tournament, with no screens in it: a round robin of 1 v 1 games across the four,
 * then two best-of-three series, the final (first v second) and the third-place series (third v fourth).
 * A tied game does not count in a series and is played again.
 */
object Tourney {
    const val STAGE_LEAGUE = "L"

    fun game(stage: String, round: Int, a: String, b: String): Map<String, Any> = mapOf(
        "stage" to stage, "round" to round.toLong(), "a" to a, "b" to b, "room" to "", "w" to "", "ra" to 0L, "rb" to 0L,
    )

    /** Three rounds, two games each, so each player meets the other three once and is never idle in a round. */
    fun league(p: List<String>): Map<String, Map<String, Any>> {
        val rounds = listOf(
            listOf(p[0] to p[3], p[1] to p[2]),
            listOf(p[0] to p[2], p[3] to p[1]),
            listOf(p[0] to p[1], p[2] to p[3]),
        )
        return rounds.flatMapIndexed { r, ms -> ms.mapIndexed { i, (a, b) -> "L${r + 1}${i + 1}" to game(STAGE_LEAGUE, r + 1, a, b) } }.toMap()
    }

    private fun num(v: Any?) = (v as? Number)?.toInt() ?: 0

    fun parse(m: Map<String, Any?>?): List<TGame> = (m ?: emptyMap()).mapNotNull { (k, v) ->
        val g = v as? Map<*, *> ?: return@mapNotNull null
        TGame(
            k, g["stage"] as? String ?: "", num(g["round"]), g["a"] as? String ?: "", g["b"] as? String ?: "",
            g["room"] as? String ?: "", g["w"] as? String ?: "", num(g["ra"]), num(g["rb"]),
        )
    }.sortedWith(compareBy({ order(it.stage) }, { it.round }, { it.key }))

    private fun order(stage: String) = when (stage) { "L" -> 0; "F" -> 1; else -> 2 }

    /** Two points for a win, one each for a tie; then the difference in runs, then runs scored, then the order of the names. */
    fun table(games: List<TGame>, players: List<String>): List<TRow> {
        val done = games.filter { it.stage == STAGE_LEAGUE && it.done }
        return players.map { n ->
            val mine = done.filter { it.a == n || it.b == n }
            val won = mine.count { it.w == n }
            val tied = mine.count { it.w == "tie" }
            val runs = mine.sumOf { if (it.a == n) it.ra else it.rb }
            val against = mine.sumOf { if (it.a == n) it.rb else it.ra }
            TRow(n, mine.size, won, mine.size - won - tied, tied, won * 2 + tied, runs - against, runs)
        }.sortedWith(compareByDescending<TRow> { it.pts }.thenByDescending { it.diff }.thenByDescending { it.runs }.thenBy { players.indexOf(it.name) })
    }

    /** A league game can be played once both players have finished their earlier games. A series game, once added, can. */
    fun playable(g: TGame, all: List<TGame>): Boolean {
        if (g.done) return false
        if (g.stage != STAGE_LEAGUE) return true
        return all.none { it.stage == STAGE_LEAGUE && it.round < g.round && !it.done && (it.a == g.a || it.b == g.a || it.a == g.b || it.b == g.b) }
    }

    /** The games that should exist now but do not: the series once the league is over, and the next game of a series that is level. */
    fun advance(games: List<TGame>, players: List<String>): Map<String, Map<String, Any>> {
        val league = games.filter { it.stage == STAGE_LEAGUE }
        if (league.isEmpty() || league.any { !it.done }) return emptyMap()
        val t = table(games, players).map { it.name }
        val out = linkedMapOf<String, Map<String, Any>>()
        for ((stage, x, y) in listOf(Triple("F", t[0], t[1]), Triple("T", t[2], t[3]))) {
            val s = games.filter { it.stage == stage }.sortedBy { it.round }
            val n = s.size + 1
            val next = if (n % 2 == 1) game(stage, n, x, y) else game(stage, n, y, x)
            if (s.isEmpty()) out["$stage$n"] = next
            else if (s.all { it.done } && s.count { it.w == x } < 2 && s.count { it.w == y } < 2) out["$stage$n"] = next
        }
        return out
    }

    /** Wins in a series as (first-named, second-named), counting games that were not tied. */
    fun series(games: List<TGame>, stage: String): Triple<String, String, Pair<Int, Int>>? {
        val s = games.filter { it.stage == stage }.sortedBy { it.round }
        val first = s.firstOrNull() ?: return null
        return Triple(first.a, first.b, s.count { it.w == first.a } to s.count { it.w == first.b })
    }

    fun seriesWinner(games: List<TGame>, stage: String): String? {
        val (a, b, w) = series(games, stage) ?: return null
        return when { w.first >= 2 -> a; w.second >= 2 -> b; else -> null }
    }

    fun champion(games: List<TGame>) = seriesWinner(games, "F")

    fun finished(games: List<TGame>) = seriesWinner(games, "F") != null && seriesWinner(games, "T") != null
}
