package app.taiga

import java.time.Instant
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reference events are public astronomical facts; the tolerances are what the low-precision method can honestly promise. */
class HeavensTest {
    private fun ms(iso: String) = Instant.parse(iso).toEpochMilli()
    private val D = Math.PI / 180

    private fun separation(a: Pair<Double, Double>, b: Pair<Double, Double>): Double =
        acos((sin(a.second * D) * sin(b.second * D) + cos(a.second * D) * cos(b.second * D) * cos((a.first - b.first) * D)).coerceIn(-1.0, 1.0)) / D

    @Test fun sunAtJ2000() {
        val (ra, dec) = Heavens.equatorial(Body.SUN, ms("2000-01-01T12:00:00Z"))
        assertEquals(281.3, ra, 0.1)
        assertEquals(-23.03, dec, 0.1)
    }

    @Test fun jupiterSaturnConjunction2020() {
        val t = ms("2020-12-21T18:20:00Z")
        val arcmin = separation(Heavens.equatorial(Body.JUPITER, t), Heavens.equatorial(Body.SATURN, t)) * 60
        assertTrue("separation was $arcmin arcmin", arcmin < 10.0) // true value is about 6'
    }

    @Test fun venusAndMercuryGreatestElongation() {
        val v = ms("2020-03-24T12:00:00Z")
        assertEquals(46.1, separation(Heavens.equatorial(Body.VENUS, v), Heavens.equatorial(Body.SUN, v)), 0.5)
        val m = ms("2020-11-10T12:00:00Z")
        assertEquals(19.1, separation(Heavens.equatorial(Body.MERCURY, m), Heavens.equatorial(Body.SUN, m)), 0.5)
    }

    @Test fun moonMatchesPublishedPosition() { // Meeus, Astronomical Algorithms, example 47.a
        val (ra, dec) = Heavens.equatorial(Body.MOON, ms("1992-04-12T00:00:00Z"))
        assertEquals(134.688, ra, 0.3)
        assertEquals(13.768, dec, 0.3)
    }

    @Test fun newAndFullMoons() {
        assertTrue(Heavens.moonPhase(ms("2000-01-06T18:14:00Z")).illumination < 0.01)
        assertTrue(Heavens.moonPhase(ms("2000-01-21T04:40:00Z")).illumination > 0.99)
        assertTrue(Heavens.moonPhase(ms("2020-12-14T16:17:00Z")).illumination < 0.01)
        assertTrue(Heavens.moonPhase(ms("2020-12-30T03:28:00Z")).illumination > 0.99)
        assertTrue(Heavens.moonPhase(ms("2020-12-20T00:00:00Z")).waxing)
    }

    @Test fun polarisSitsNearLatitudeAndDueNorth() {
        val s = Heavens.at(ms("2026-12-22T20:00:00Z"), 22.57, 88.36)
        val p = s.stars.first { it.name == "Polaris" }.h
        assertEquals(22.57, p.alt, 1.0)
        assertTrue(p.az < 3.0 || p.az > 357.0)
    }

    @Test fun sunIsUpAtLocalNoonAndDownAtMidnight() {
        // Kolkata is UTC+5:30: 12:00 local is 06:30 UTC; 00:00 local is 18:30 UTC the day before
        assertTrue(Heavens.at(ms("2026-12-22T06:30:00Z"), 22.57, 88.36).bodies.getValue(Body.SUN).alt > 30.0)
        assertTrue(Heavens.at(ms("2026-12-21T18:30:00Z"), 22.57, 88.36).bodies.getValue(Body.SUN).alt < -30.0)
    }

    @Test fun azimuthAndAltitudeStayInRange() {
        for (h in 0 until 24) {
            val s = Heavens.at(ms("2026-12-22T00:00:00Z") + h * 3_600_000L, 22.57, 88.36)
            for (x in s.bodies.values + s.stars.map { it.h }) {
                assertTrue(abs(x.alt) <= 90.0)
                assertTrue(x.az in 0.0..360.0)
            }
        }
    }

    @Test fun orreryEarthSitsOppositeTheSun() {
        val t = ms("2024-03-20T03:06:00Z")
        val o = Heavens.system(t)
        val earth = o.worlds.first { it.name == "Earth" }
        // At the March equinox the Sun is at ecliptic longitude 0, so Earth seen from the Sun is at 180.
        assertEquals(180.0, earth.lon, 0.5)
    }

    @Test fun orreryEarthDistanceFollowsTheSeasons() {
        val jan = Heavens.system(ms("2024-01-03T00:00:00Z")).worlds.first { it.name == "Earth" }.au
        val jul = Heavens.system(ms("2024-07-05T00:00:00Z")).worlds.first { it.name == "Earth" }.au
        assertEquals(0.9833, jan, 0.002)
        assertEquals(1.0167, jul, 0.002)
    }

    @Test fun orreryPlanetsStayInsideTheirOrbits() {
        val ranges = mapOf("Mercury" to (0.30 to 0.47), "Venus" to (0.71 to 0.73), "Earth" to (0.98 to 1.02),
            "Mars" to (1.37 to 1.67), "Jupiter" to (4.9 to 5.5), "Saturn" to (9.0 to 10.1))
        var t = ms("2000-01-01T00:00:00Z")
        repeat(120) {
            Heavens.system(t).worlds.forEach { w ->
                val (lo, hi) = ranges.getValue(w.name)
                assertTrue("${w.name} at ${w.au} AU", w.au in lo..hi)
                assertTrue(w.lon in 0.0..360.0)
            }
            t += 70L * 86_400_000L
        }
    }

    @Test fun orreryJupiterReturnsAfterOneOrbit() {
        // Its period is 4332.59 days. It does not move at a steady rate (it is nearest the Sun and fastest near perihelion),
        // so a full orbit is the honest check, not a single year.
        val t0 = ms("2010-01-01T00:00:00Z")
        val a = Heavens.system(t0).worlds.first { it.name == "Jupiter" }.lon
        val b = Heavens.system(t0 + (4332.59 * 86_400_000L).toLong()).worlds.first { it.name == "Jupiter" }.lon
        val gap = abs(((b - a + 540) % 360) - 180)
        assertTrue("off by $gap", gap < 1.0)
    }

    @Test fun nextPhaseLandsOnPublishedMoons() {
        // Published times (UTC); the Moon method is good to about half an hour.
        val newMoon = Heavens.nextPhase(ms("2020-12-01T00:00:00Z"), 0.0)
        val full = Heavens.nextPhase(ms("2020-12-20T00:00:00Z"), 180.0)
        assertEquals(ms("2020-12-14T16:17:00Z").toDouble(), newMoon.toDouble(), 90 * 60_000.0)
        assertEquals(ms("2020-12-30T03:28:00Z").toDouble(), full.toDouble(), 90 * 60_000.0)
    }

    @Test fun nextPhaseIsAlwaysAheadAndWithinAMonth() {
        var t = ms("2024-01-01T00:00:00Z")
        repeat(40) {
            for (e in listOf(0.0, 90.0, 180.0, 270.0)) {
                val n = Heavens.nextPhase(t, e)
                assertTrue(n > t && n - t < 30L * 86_400_000L)
                val got = Heavens.moonPhase(n).elongation
                assertTrue("e=$e got $got", abs(((got - e + 540) % 360) - 180) < 0.5)
            }
            t += 11L * 86_400_000L
        }
    }
}
