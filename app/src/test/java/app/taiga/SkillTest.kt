package app.taiga

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillTest {
    private val names = listOf("A", "B", "C", "D")

    /** Plackett-Luce draw: the next place goes to a player with chance proportional to strength. */
    private fun race(truth: Map<String, Double>, rnd: Random, who: List<String> = names): Contest {
        val left = who.toMutableList(); val places = HashMap<String, Double>()
        var place = 1.0
        while (left.isNotEmpty()) {
            val w = left.map { exp(truth.getValue(it)) }
            var x = rnd.nextDouble() * w.sum(); var k = 0
            while (k < left.size - 1 && x >= w[k]) { x -= w[k]; k++ }
            places[left.removeAt(k)] = place++
        }
        return Contest(places)
    }

    private fun centred(m: Map<String, Double>): Map<String, Double> { val g = m.values.average(); return m.mapValues { it.value - g } }

    @Test fun recoversKnownStrengths() {
        val truth = centred(mapOf("A" to 1.0, "B" to 0.3, "C" to -0.3, "D" to -1.0))
        val rnd = Random(11)
        val fit = Skill.fit(List(600) { race(truth, rnd) }, names, prior = 0.5)
        names.forEach { assertEquals("$it", truth.getValue(it), fit.getValue(it), 0.2) }
    }

    @Test fun equalPlayersGetEqualStrength() {
        val cs = List(20) { i -> Contest(if (i % 2 == 0) mapOf("A" to 1.0, "B" to 2.0) else mapOf("A" to 2.0, "B" to 1.0)) }
        val f = Skill.fit(cs, listOf("A", "B"))
        assertEquals(f.getValue("A"), f.getValue("B"), 1e-6)
        assertEquals(0.5, Skill.beats(f.getValue("A"), f.getValue("B")), 1e-6)
    }

    @Test fun anUnbrokenRunStaysFiniteAndLeansHard() {
        val cs = List(10) { Contest(mapOf("A" to 1.0, "B" to 2.0)) }
        val f = Skill.fit(cs, listOf("A", "B"))
        assertTrue(abs(f.getValue("A")) < 10 && abs(f.getValue("B")) < 10)
        val p = Skill.beats(f.getValue("A"), f.getValue("B"))
        assertTrue("p=$p", p > 0.8 && p < 1.0)
    }

    @Test fun tiesCountAsHalfAWin() {
        val cs = List(8) { Contest(mapOf("A" to 1.0, "B" to 1.0)) }
        val f = Skill.fit(cs, listOf("A", "B"))
        assertEquals(f.getValue("A"), f.getValue("B"), 1e-6)
    }

    @Test fun probabilitiesAreComplementary() {
        val rnd = Random(3)
        val a = Skill.analyse(List(30) { race(mapOf("A" to 0.5, "B" to 0.0, "C" to 0.0, "D" to -0.5), rnd) }, names, boots = 50, perms = 50)
        assertEquals(1.0, a.beats("A", "D") + a.beats("D", "A"), 1e-9)
        val (lo, hi) = a.beatsRange("A", "D")
        assertTrue(lo <= hi && lo > 0.0 && hi < 1.0)
        assertEquals(1.0, a.strongest.values.sum(), 1e-9)
    }

    @Test fun skilledPlayersAreNotLuck() {
        val truth = centred(mapOf("A" to 1.2, "B" to 0.4, "C" to -0.4, "D" to -1.2))
        val rnd = Random(5)
        val a = Skill.analyse(List(40) { race(truth, rnd) }, names, perms = 600)
        assertTrue("p=${a.luckP}", a.luckP < 0.01)
        assertEquals("A", a.strongest.maxByOrNull { it.value }!!.key)
        assertTrue(a.strongest.getValue("A") > 0.8)
    }

    @Test fun pureChanceIsNotCalledSkill() {
        // Under chance the p-value is spread evenly between 0 and 1: its average sits near one half and it rarely falls below 0.05.
        val flat = names.associateWith { 0.0 }
        val ps = (0 until 20).map { k ->
            val rnd = Random(100 + k)
            Skill.analyse(List(30) { race(flat, rnd) }, names, seed = k, boots = 20, perms = 300).luckP
        }
        val mean = ps.average()
        assertTrue("mean p=$mean", mean in 0.3..0.7)
        assertTrue("small ps=${ps.count { it < 0.05 }}", ps.count { it < 0.05 } <= 3)
    }

    @Test fun intervalsCoverTheTruthWithEnoughData() {
        val truth = centred(mapOf("A" to 0.9, "B" to 0.2, "C" to -0.3, "D" to -0.8))
        val rnd = Random(21)
        val a = Skill.analyse(List(300) { race(truth, rnd) }, names, boots = 200, perms = 20)
        names.forEach { assertTrue("$it ${a.low[it]} ${a.high[it]} truth ${truth[it]}", truth.getValue(it) in (a.low.getValue(it) - 0.1)..(a.high.getValue(it) + 0.1)) }
    }

    @Test fun noDataGivesNoOpinion() {
        val a = Skill.analyse(emptyList(), names)
        assertEquals(1.0, a.luckP, 0.0)
        assertEquals(0.5, a.beats("A", "B"), 1e-12)
        assertEquals(0, a.contests)
    }

    @Test fun sameSeedSameAnswer() {
        val rnd = Random(9)
        val cs = List(25) { race(mapOf("A" to 0.6, "B" to 0.1, "C" to -0.2, "D" to -0.5), rnd) }
        val x = Skill.analyse(cs, names, boots = 60, perms = 100); val y = Skill.analyse(cs, names, boots = 60, perms = 100)
        assertEquals(x.luckP, y.luckP, 0.0)
        names.forEach { assertEquals(x.low.getValue(it), y.low.getValue(it), 0.0) }
    }

    @Test fun playersOutsideTheListAreIgnored() {
        val cs = listOf(Contest(mapOf("A" to 1.0, "Z" to 2.0)), Contest(mapOf("A" to 1.0, "B" to 2.0)))
        val a = Skill.analyse(cs, names, boots = 10, perms = 10)
        assertEquals(1, a.contests)
    }
}
