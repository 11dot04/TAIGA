package app.taiga

import java.time.Instant
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlobeTest {
    private fun ms(iso: String) = Instant.parse(iso).toEpochMilli()

    @Test fun theViewCentreProjectsToTheMiddle() {
        val v = GlobeView(22.57, 88.36, 40.0)
        val d = Globe.project(22.57, 88.36, v)
        assertEquals(0.0, d.x, 1e-9); assertEquals(0.0, d.y, 1e-9); assertTrue(d.near)
    }

    @Test fun theFarSideIsNotNear() {
        assertTrue(!Globe.project(-22.57, 88.36 - 180, GlobeView(22.57, 88.36)).near)
    }

    @Test fun northIsUpAndEastIsRight() {
        val v = GlobeView(0.0, 0.0)
        assertTrue(Globe.project(10.0, 0.0, v).y > 0.1)
        assertTrue(Globe.project(0.0, 10.0, v).x > 0.1)
    }

    @Test fun projectThenUnprojectGivesTheSamePlace() {
        for (heading in listOf(0.0, 33.0, 180.0, 290.0)) for (c in listOf(GlobeView(0.0, 0.0, heading), GlobeView(51.5, -0.1, heading), GlobeView(-33.9, 151.2, heading))) {
            for ((lat, lon) in listOf(10.0 to 5.0, 48.0 to 2.0, -30.0 to 150.0, 60.0 to -20.0)) {
                val d = Globe.project(lat, lon, c)
                if (!d.near) continue
                val back = Globe.unproject(d.x, d.y, c)
                assertNotNull(back)
                assertEquals(lat, back!!.first, 1e-6); assertEquals(lon, back.second, 1e-6)
            }
        }
    }

    @Test fun outsideTheDiscIsNothing() { assertNull(Globe.unproject(0.9, 0.9, GlobeView(0.0, 0.0))) }

    @Test fun draggingRightShowsTheWestAndDraggingDownShowsTheNorth() {
        val v = GlobeView(20.0, 30.0)
        assertTrue(Globe.drag(v, 0.1, 0.0).lon < 30.0)
        assertTrue(Globe.drag(v, 0.0, -0.1).lat > 20.0)
        assertTrue(Globe.drag(v, 0.0, 5.0).lat <= 85.0)
    }

    @Test fun distancesMatchKnownCityPairs() {
        assertEquals(343.5, Globe.distanceKm(51.5074, -0.1278, 48.8566, 2.3522), 3.0)       // London to Paris
        assertEquals(3936.0, Globe.distanceKm(40.7128, -74.0060, 34.0522, -118.2437), 15.0)  // New York to Los Angeles
        assertEquals(0.0, Globe.distanceKm(22.0, 88.0, 22.0, 88.0), 1e-9)
    }

    @Test fun bearingsPointTheRightWay() {
        assertEquals(0.0, Globe.bearing(0.0, 0.0, 10.0, 0.0), 1e-6)
        assertEquals(90.0, Globe.bearing(0.0, 0.0, 0.0, 10.0), 1e-6)
        assertEquals(180.0, Globe.bearing(10.0, 0.0, 0.0, 0.0), 1e-6)
    }

    @Test fun halfwayIsHalfTheDistance() {
        val (la, lo) = Globe.between(51.5074, -0.1278, 40.7128, -74.0060, 0.5)
        val a = Globe.distanceKm(51.5074, -0.1278, la, lo); val b = Globe.distanceKm(la, lo, 40.7128, -74.0060)
        assertEquals(a, b, 1.0)
        assertEquals(Globe.distanceKm(51.5074, -0.1278, 40.7128, -74.0060) / 2, a, 1.0)
    }

    @Test fun terminatorIsNinetyDegreesFromTheSubsolarPoint() {
        val sl = 23.4; val so = 77.0
        Globe.terminator(sl, so, 90).forEach { (la, lo) ->
            assertEquals(90.0, Globe.distanceKm(sl, so, la, lo) / Globe.EARTH_KM * 180 / Math.PI, 1e-6)
            assertEquals(0.0, Globe.sunAltitude(la, lo, sl, so), 1e-6)
        }
        assertEquals(90.0, Globe.sunAltitude(sl, so, sl, so), 1e-9)
    }

    @Test fun theSunIsOverheadAtTheTropicOnTheJuneSolstice() {
        val (lat, lon) = Heavens.subpoint(Body.SUN, ms("2024-06-20T20:51:00Z"))
        assertEquals(23.44, lat, 0.1)
        // 20:51 UTC: 20:51 is 8.85 hours past noon in Greenwich, so the Sun is 132.8 degrees west, give or take the equation of time
        assertEquals(-132.8, lon, 3.0)
    }

    @Test fun theSunIsOverTheEquatorAtTheMarchEquinoxAndNearGreenwichAtNoonUtc() {
        val (lat, lon) = Heavens.subpoint(Body.SUN, ms("2024-03-20T12:00:00Z"))
        assertEquals(0.0, lat, 1.0)
        assertTrue("lon $lon", abs(lon) < 3.0)
    }

    @Test fun kolkataHasDaylightAtLocalNoonAndDarkAtMidnight() {
        val noon = Heavens.subpoint(Body.SUN, ms("2024-03-20T06:30:00Z"))   // noon in India
        val night = Heavens.subpoint(Body.SUN, ms("2024-03-20T18:30:00Z"))
        assertTrue(Globe.sunAltitude(22.57, 88.36, noon.first, noon.second) > 50.0)
        assertTrue(Globe.sunAltitude(22.57, 88.36, night.first, night.second) < -50.0)
    }
}
