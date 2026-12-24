package app.taiga

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.random.Random

/*
 * How strong is each player, and how sure can we be? Pure maths, no Android types, so it runs in plain JVM tests.
 *
 * Every contest is a set of players with a place each (lower is better; equal places are a tie). A contest between k
 * players counts as k(k-1)/2 pairwise results. Strengths come from the Bradley-Terry model, P(a beats b) = s_a / (s_a + s_b),
 * fitted by the MM algorithm (Hunter, 2004) with one weak pseudo-game against an average player so nobody's strength runs off
 * to zero or infinity after an unbroken run. Ties count as half a win each.
 *
 * Uncertainty is honest about how little data four friends produce: contests are resampled with replacement (a four-way
 * race gives six correlated pairs, so the contest, not the pair, is the unit). "Skill or luck" is a permutation test: shuffle
 * the places inside each contest, refit, and ask how often chance alone spreads the players as far apart as they really are.
 */

class Contest(val places: Map<String, Double>)

class SkillFit(
    val names: List<String>,
    /** Natural-log strength, centred so the players average zero. */
    val strength: Map<String, Double>,
    /** 5th and 95th percentile of each log strength across resampled histories. */
    val low: Map<String, Double>,
    val high: Map<String, Double>,
    /** Share of resampled histories in which each player came out strongest. */
    val strongest: Map<String, Double>,
    /** Chance that luck alone spreads the players at least this far apart. Small means skill. */
    val luckP: Double,
    val contests: Int,
    val pairs: Int,
    internal val samples: List<Map<String, Double>>,
) {
    /** Probability that [a] beats [b] in one meeting, from the fitted strengths. */
    fun beats(a: String, b: String): Double = Skill.beats(strength.getValue(a), strength.getValue(b))

    /** The same probability at the 5th and 95th percentile across resampled histories. */
    fun beatsRange(a: String, b: String): Pair<Double, Double> {
        if (samples.isEmpty()) return 0.5 to 0.5
        val p = samples.map { Skill.beats(it.getValue(a), it.getValue(b)) }.sorted()
        return Skill.percentile(p, 0.05) to Skill.percentile(p, 0.95)
    }
}

object Skill {
    fun beats(la: Double, lb: Double): Double = 1.0 / (1.0 + exp(lb - la))

    internal fun percentile(sorted: List<Double>, q: Double): Double {
        if (sorted.isEmpty()) return 0.0
        val x = q * (sorted.size - 1)
        val i = x.toInt()
        val f = x - i
        return if (i + 1 < sorted.size) sorted[i] * (1 - f) + sorted[i + 1] * f else sorted[i]
    }

    /** Wins matrix: w[i][j] = results where i beat j, ties as 0.5 each way. */
    private fun tally(contests: List<Contest>, index: Map<String, Int>): Array<DoubleArray> {
        val n = index.size
        val w = Array(n) { DoubleArray(n) }
        for (c in contests) {
            val ps = c.places.entries.filter { it.key in index }
            for (x in ps.indices) for (y in x + 1 until ps.size) {
                val i = index.getValue(ps[x].key); val j = index.getValue(ps[y].key)
                val d = ps[x].value - ps[y].value
                when {
                    d < 0 -> w[i][j] += 1.0
                    d > 0 -> w[j][i] += 1.0
                    else -> { w[i][j] += 0.5; w[j][i] += 0.5 }
                }
            }
        }
        return w
    }

    /** Fit log strengths (centred on zero) for [names]. */
    fun fit(contests: List<Contest>, names: List<String>, prior: Double = 1.0): Map<String, Double> {
        val index = names.withIndex().associate { it.value to it.index }
        return fitMatrix(tally(contests, index), names, prior)
    }

    private fun fitMatrix(w: Array<DoubleArray>, names: List<String>, prior: Double): Map<String, Double> {
        val n = names.size
        val p = DoubleArray(n) { 1.0 }
        for (iter in 0 until 2000) {
            var move = 0.0
            val next = DoubleArray(n)
            for (i in 0 until n) {
                var wins = prior / 2
                var denom = prior / (p[i] + 1.0)
                for (j in 0 until n) if (j != i) {
                    wins += w[i][j]
                    val games = w[i][j] + w[j][i]
                    if (games > 0) denom += games / (p[i] + p[j])
                }
                next[i] = wins / denom
            }
            // keep the geometric mean at one
            val g = exp(next.sumOf { ln(it) } / n)
            for (i in 0 until n) { next[i] /= g; move = maxOf(move, abs(ln(next[i]) - ln(p[i]))); p[i] = next[i] }
            if (move < 1e-12) break
        }
        return names.withIndex().associate { it.value to ln(p[it.index]) }
    }

    private fun spread(m: Map<String, Double>) = (m.values.maxOrNull() ?: 0.0) - (m.values.minOrNull() ?: 0.0)

    fun analyse(contests: List<Contest>, names: List<String>, seed: Int = 7, boots: Int = 400, perms: Int = 1000): SkillFit {
        val index = names.withIndex().associate { it.value to it.index }
        val usable = contests.filter { c -> c.places.keys.count { it in index } >= 2 }
        val base = fit(usable, names)
        val pairs = tally(usable, index).sumOf { row -> row.sum() }.let { Math.round(it).toInt() }
        if (usable.isEmpty()) {
            val zero = names.associateWith { 0.0 }
            return SkillFit(names, zero, zero, zero, names.associateWith { 1.0 / names.size }, 1.0, 0, 0, emptyList())
        }
        val rnd = Random(seed)
        val samples = ArrayList<Map<String, Double>>(boots)
        repeat(boots) { samples.add(fit(List(usable.size) { usable[rnd.nextInt(usable.size)] }, names)) }
        val low = HashMap<String, Double>(); val high = HashMap<String, Double>(); val best = HashMap<String, Double>()
        for (nm in names) {
            val s = samples.map { it.getValue(nm) }.sorted()
            low[nm] = percentile(s, 0.05); high[nm] = percentile(s, 0.95)
        }
        samples.forEach { m -> best.merge(m.maxByOrNull { it.value }!!.key, 1.0 / boots) { a, b -> a + b } }
        names.forEach { best.putIfAbsent(it, 0.0) }

        // luck: shuffle the places among the players of each contest
        val observed = spread(base)
        var atLeast = 0
        val prnd = Random(seed + 1)
        repeat(perms) {
            val shuffled = usable.map { c ->
                val keys = c.places.keys.toList()
                val vals = c.places.values.toMutableList().also { it.shuffle(prnd) }
                Contest(keys.zip(vals).toMap())
            }
            if (spread(fit(shuffled, names)) >= observed - 1e-12) atLeast++
        }
        val luckP = (atLeast + 1.0) / (perms + 1.0)
        return SkillFit(names, base, low, high, best, luckP, usable.size, pairs, samples)
    }
}
