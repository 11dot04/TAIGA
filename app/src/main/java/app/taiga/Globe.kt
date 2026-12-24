package app.taiga

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The geometry behind a spinning globe: no Android types, no drawing, so it runs in plain JVM tests.
 * Latitude and longitude are degrees (north and east positive). The sphere has radius 1.
 */

/** Where the camera hangs: the point on Earth it looks straight down at, and the compass heading that points up the screen. */
data class GlobeView(val lat: Double, val lon: Double, val heading: Double = 0.0)

/** A point on the unit disc of the screen (x right, y up, both -1..1) and whether it is on the near side of the Earth. */
data class Disc(val x: Double, val y: Double, val near: Boolean)

object Globe {
    private const val D = PI / 180.0
    const val EARTH_KM = 6371.0088

    /** Orthographic projection of a place onto the disc of the globe seen from [v]. */
    fun project(lat: Double, lon: Double, v: GlobeView): Disc {
        val la = lat * D; val dl = (lon - v.lon) * D; val l0 = v.lat * D
        val x0 = cos(la) * sin(dl)
        val y0 = cos(l0) * sin(la) - sin(l0) * cos(la) * cos(dl)
        val z = sin(l0) * sin(la) + cos(l0) * cos(la) * cos(dl)
        val h = v.heading * D
        // turning the globe by the heading rotates the disc the other way
        return Disc(x0 * cos(h) - y0 * sin(h), x0 * sin(h) + y0 * cos(h), z > 0.0)
    }

    /** The place under a point of the disc (inverse of [project]), or null if the point is outside the globe. */
    fun unproject(x: Double, y: Double, v: GlobeView): Pair<Double, Double>? {
        val rho2 = x * x + y * y
        if (rho2 > 1.0) return null
        val h = v.heading * D
        val x0 = x * cos(h) + y * sin(h)
        val y0 = -x * sin(h) + y * cos(h)
        val z = sqrt(1.0 - rho2)
        val l0 = v.lat * D
        val lat = asin((z * sin(l0) + y0 * cos(l0)).coerceIn(-1.0, 1.0))
        val lon = v.lon * D + atan2(x0, z * cos(l0) - y0 * sin(l0))
        return lat / D to normLon(lon / D)
    }

    /** Drag the globe: a finger moving by ([dx], [dy]) in disc units turns the surface under it. */
    fun drag(v: GlobeView, dx: Double, dy: Double): GlobeView {
        val from = unproject(0.0, 0.0, v) ?: return v
        val h = v.heading * D
        // screen motion in the compass frame
        val east = dx * cos(h) + dy * sin(h)
        val north = -dx * sin(h) + dy * cos(h)
        val lat = (from.first - north * 57.29578).coerceIn(-85.0, 85.0)
        val lon = normLon(from.second - east * 57.29578 / max(0.1, cos(v.lat * D)))
        return v.copy(lat = lat, lon = lon)
    }

    fun normLon(l: Double): Double { var x = (l + 180.0) % 360.0; if (x < 0) x += 360.0; return x - 180.0 }

    /** Great-circle distance in kilometres (haversine). */
    fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val a = sin((lat2 - lat1) * D / 2).let { it * it } + cos(lat1 * D) * cos(lat2 * D) * sin((lon2 - lon1) * D / 2).let { it * it }
        return 2 * EARTH_KM * asin(min(1.0, sqrt(a)))
    }

    /** Initial compass bearing from the first place to the second, 0..360. */
    fun bearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dl = (lon2 - lon1) * D
        val y = sin(dl) * cos(lat2 * D)
        val x = cos(lat1 * D) * sin(lat2 * D) - sin(lat1 * D) * cos(lat2 * D) * cos(dl)
        return (atan2(y, x) / D + 360.0) % 360.0
    }

    /** The place a fraction [f] (0..1) of the way along the great circle between two places. */
    fun between(lat1: Double, lon1: Double, lat2: Double, lon2: Double, f: Double): Pair<Double, Double> {
        val d = distanceKm(lat1, lon1, lat2, lon2) / EARTH_KM
        if (d < 1e-9) return lat1 to lon1
        val a = sin((1 - f) * d) / sin(d); val b = sin(f * d) / sin(d)
        val x = a * cos(lat1 * D) * cos(lon1 * D) + b * cos(lat2 * D) * cos(lon2 * D)
        val y = a * cos(lat1 * D) * sin(lon1 * D) + b * cos(lat2 * D) * sin(lon2 * D)
        val z = a * sin(lat1 * D) + b * sin(lat2 * D)
        return atan2(z, sqrt(x * x + y * y)) / D to atan2(y, x) / D
    }

    /** How high the Sun stands at a place, given the point where it is overhead: 90 at the subsolar point, negative at night. */
    fun sunAltitude(lat: Double, lon: Double, subLat: Double, subLon: Double): Double {
        val dot = sin(lat * D) * sin(subLat * D) + cos(lat * D) * cos(subLat * D) * cos((lon - subLon) * D)
        return asin(dot.coerceIn(-1.0, 1.0)) / D
    }

    /** The day/night line as [n] places, all 90 degrees from the subsolar point. */
    fun terminator(subLat: Double, subLon: Double, n: Int = 180): List<Pair<Double, Double>> {
        val s = subLat * D
        return List(n) { i ->
            val t = 2 * PI * i / n
            // a circle of angular radius 90 degrees around the subsolar point
            val lat = asin((cos(t) * cos(s)).coerceIn(-1.0, 1.0))
            val lon = subLon * D + atan2(sin(t), -cos(t) * sin(s))
            lat / D to normLon(lon / D)
        }
    }
}
