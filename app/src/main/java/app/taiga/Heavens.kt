package app.taiga

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/*
 * Where the Sun, Moon, planets and bright stars were (or will be) for a time and a place.
 * Pure maths, no network and no Android types, so it runs in plain JVM tests.
 * Planet and Sun elements: P. Schlyter, "How to compute planetary positions" (low precision, a few arcminutes).
 * The Moon carries its main perturbations and parallax (about 0.3 degrees). Stars are precessed from J2000.
 * No refraction, aberration or light time. Not a substitute for a full ephemeris.
 */

enum class Body(val label: String) { SUN("Sun"), MOON("Moon"), MERCURY("Mercury"), VENUS("Venus"), MARS("Mars"), JUPITER("Jupiter"), SATURN("Saturn") }

/** Altitude above the horizon and azimuth from north through east, both in degrees. */
data class Horizon(val alt: Double, val az: Double) { val up get() = alt > 0.0 }

data class StarAt(val name: String, val mag: Double, val h: Horizon)

data class MoonPhase(val illumination: Double, val waxing: Boolean, val elongation: Double)

data class SkyAt(
    val bodies: Map<Body, Horizon>,
    val stars: List<StarAt>,
    val moon: MoonPhase,
    /** Sun altitude: above 0 is day, below -18 is full night. */
    val sunAlt: Double,
)

/** A world seen from above: heliocentric ecliptic longitude in degrees and distance from the Sun in AU. */
data class Orb(val name: String, val lon: Double, val au: Double)

data class Orrery(val worlds: List<Orb>, val moonLon: Double)

object Heavens {
    private const val D = PI / 180.0
    private fun rev(x: Double): Double { val r = x % 360.0; return if (r < 0) r + 360.0 else r }
    private fun jd(utcMillis: Long) = utcMillis / 86_400_000.0 + 2_440_587.5

    private class El(val n: Double, val i: Double, val w: Double, val a: Double, val e: Double, val m: Double)
    private class Pos(val x: Double, val y: Double, val z: Double, val r: Double, val lon: Double)
    private class Eq(val ra: Double, val dec: Double)

    private fun sunEl(d: Double) = El(0.0, 0.0, 282.9404 + 4.70935e-5 * d, 1.0, 0.016709 - 1.151e-9 * d, 356.0470 + 0.9856002585 * d)
    private fun planetEl(b: Body, d: Double): El = when (b) {
        Body.MERCURY -> El(48.3313 + 3.24587e-5 * d, 7.0047 + 5e-8 * d, 29.1241 + 1.01444e-5 * d, 0.387098, 0.205635 + 5.59e-10 * d, 168.6562 + 4.0923344368 * d)
        Body.VENUS -> El(76.6799 + 2.4659e-5 * d, 3.3946 + 2.75e-8 * d, 54.8910 + 1.38374e-5 * d, 0.723330, 0.006773 - 1.302e-9 * d, 48.0052 + 1.6021302244 * d)
        Body.MARS -> El(49.5574 + 2.11081e-5 * d, 1.8497 - 1.78e-8 * d, 286.5016 + 2.92961e-5 * d, 1.523688, 0.093405 + 2.516e-9 * d, 18.6021 + 0.5240207766 * d)
        Body.JUPITER -> El(100.4542 + 2.76854e-5 * d, 1.3030 - 1.557e-7 * d, 273.8777 + 1.64505e-5 * d, 5.20256, 0.048498 + 4.469e-9 * d, 19.8950 + 0.0830853001 * d)
        Body.SATURN -> El(113.6634 + 2.3898e-5 * d, 2.4886 - 1.081e-7 * d, 339.3939 + 2.97661e-5 * d, 9.55475, 0.055546 - 9.499e-9 * d, 316.9670 + 0.0334442282 * d)
        else -> error("not a planet: $b")
    }
    private fun moonEl(d: Double) = El(125.1228 - 0.0529538083 * d, 5.1454, 318.0634 + 0.1643573223 * d, 60.2666, 0.0549, 115.3654 + 13.0649929509 * d)

    private fun orbit(el: El): Pos {
        val mr = el.m * D
        var ea = mr + el.e * sin(mr) * (1 + el.e * cos(mr))
        repeat(30) {
            val dd = (ea - el.e * sin(ea) - mr) / (1 - el.e * cos(ea))
            ea -= dd
            if (abs(dd) < 1e-9) return@repeat
        }
        val xv = el.a * (cos(ea) - el.e)
        val yv = el.a * sqrt(1 - el.e * el.e) * sin(ea)
        val u = atan2(yv, xv) + el.w * D
        val r = hypot(xv, yv)
        val n = el.n * D
        val i = el.i * D
        val x = r * (cos(n) * cos(u) - sin(n) * sin(u) * cos(i))
        val y = r * (sin(n) * cos(u) + cos(n) * sin(u) * cos(i))
        val z = r * sin(u) * sin(i)
        return Pos(x, y, z, r, atan2(y, x) / D)
    }

    private fun toEq(x: Double, y: Double, z: Double, d: Double): Eq {
        val ep = (23.4393 - 3.563e-7 * d) * D
        val ye = y * cos(ep) - z * sin(ep)
        val ze = y * sin(ep) + z * cos(ep)
        return Eq(rev(atan2(ye, x) / D), atan2(ze, hypot(x, ye)) / D)
    }

    private class MoonGeo(val eq: Eq, val lon: Double, val r: Double)

    private fun moonGeo(d: Double): MoonGeo {
        val m = moonEl(d)
        val s = sunEl(d)
        val ms = s.m
        val mm = m.m
        val lm = m.n + m.w + mm
        val ls = s.w + ms
        val dm = lm - ls
        val f = lm - m.n
        fun sn(x: Double) = sin(x * D)
        fun cs(x: Double) = cos(x * D)
        val o = orbit(m)
        var lon = o.lon
        var lat = asin(o.z / o.r) / D
        var r = o.r
        lon += -1.274 * sn(mm - 2 * dm) + 0.658 * sn(2 * dm) - 0.186 * sn(ms) - 0.059 * sn(2 * mm - 2 * dm) - 0.057 * sn(mm - 2 * dm + ms) +
            0.053 * sn(mm + 2 * dm) + 0.046 * sn(2 * dm - ms) + 0.041 * sn(mm - ms) - 0.035 * sn(dm) - 0.031 * sn(mm + ms) -
            0.015 * sn(2 * f - 2 * dm) + 0.011 * sn(mm - 4 * dm)
        lat += -0.173 * sn(f - 2 * dm) - 0.055 * sn(mm - f - 2 * dm) - 0.046 * sn(mm + f - 2 * dm) + 0.033 * sn(f + 2 * dm) + 0.017 * sn(2 * mm + f)
        r += -0.58 * cs(mm - 2 * dm) - 0.46 * cs(2 * dm)
        return MoonGeo(toEq(r * cs(lat) * cs(lon), r * cs(lat) * sn(lon), r * sn(lat), d), lon, r)
    }

    private fun siderealDeg(jd: Double, lonEast: Double) = rev(280.46061837 + 360.98564736629 * (jd - 2451545.0) + lonEast)

    private fun horizon(ra: Double, dec: Double, lst: Double, lat: Double): Horizon {
        val h = (lst - ra) * D
        val p = lat * D
        val dd = dec * D
        val sa = sin(p) * sin(dd) + cos(p) * cos(dd) * cos(h)
        val alt = asin(max(-1.0, min(1.0, sa)))
        val ca = ((sin(dd) - sa * sin(p)) / (cos(alt) * cos(p))).coerceIn(-1.0, 1.0)
        var az = acos(ca)
        if (sin(h) > 0) az = 2 * PI - az
        return Horizon(alt / D, az / D)
    }

    private fun precess(ra: Double, dec: Double, years: Double): Eq {
        val r = ra * D
        val t = tan(dec * D)
        return Eq(rev(ra + (3.075 + 1.336 * sin(r) * t) * 15.0 / 3600.0 * years), dec + 20.04 * cos(r) / 3600.0 * years)
    }

    /** Ecliptic longitude gap between Moon and Sun, the base of the phase. */
    fun moonPhase(utcMillis: Long): MoonPhase {
        val d = jd(utcMillis) - 2451543.5
        val sun = orbit(sunEl(d)).lon
        val e = rev(moonGeo(d).lon - sun)
        return MoonPhase((1 - cos(e * D)) / 2, e < 180.0, e)
    }

    /** Where every body is, for an observer at [lat], [lonEast] (degrees) at the instant [utcMillis]. */
    fun at(utcMillis: Long, lat: Double, lonEast: Double): SkyAt {
        val j = jd(utcMillis)
        val d = j - 2451543.5
        val lst = siderealDeg(j, lonEast)
        val sun = orbit(sunEl(d))
        val out = LinkedHashMap<Body, Horizon>()
        out[Body.SUN] = toEq(sun.x, sun.y, sun.z, d).let { horizon(it.ra, it.dec, lst, lat) }
        val mg = moonGeo(d)
        val mh = horizon(mg.eq.ra, mg.eq.dec, lst, lat)
        out[Body.MOON] = mh.copy(alt = mh.alt - asin(cos(mh.alt * D) / mg.r) / D) // parallax
        for (b in listOf(Body.MERCURY, Body.VENUS, Body.MARS, Body.JUPITER, Body.SATURN)) {
            val p = orbit(planetEl(b, d))
            val eq = toEq(p.x + sun.x, p.y + sun.y, p.z, d)
            out[b] = horizon(eq.ra, eq.dec, lst, lat)
        }
        val yrs = (j - 2451545.0) / 365.25
        val stars = STARS.map { s ->
            val p = precess(s.ra * 15.0, s.dec, yrs)
            StarAt(s.name, s.mag, horizon(p.ra, p.dec, lst, lat))
        }
        val sunAlt = out.getValue(Body.SUN).alt
        return SkyAt(out, stars, moonPhase(utcMillis), sunAlt)
    }

        /**
     * The next moment after [fromMillis] when the Moon is [elongation] degrees ahead of the Sun
     * (0 new, 90 first quarter, 180 full, 270 last quarter). Found by stepping six hours, then bisecting to a minute.
     */
    fun nextPhase(fromMillis: Long, elongation: Double): Long {
        fun gap(t: Long) = rev(moonPhase(t).elongation - elongation)   // 0 just after the moment, climbing to 360
        val step = 6 * 3_600_000L
        var a = fromMillis
        var b = a + step
        // The gap drops from near 360 to near 0 when the moment passes.
        while (!(gap(a) > 180.0 && gap(b) < 180.0)) { a = b; b += step }
        while (b - a > 60_000L) {
            val m = (a + b) / 2
            if (gap(m) > 180.0) a = m else b = m
        }
        return b
    }

    /**
     * The point on Earth that has [b] straight overhead: latitude and east longitude in degrees (-180..180).
     * For the Sun this is the centre of daylight; the day/night line is 90 degrees from it.
     */
    fun subpoint(b: Body, utcMillis: Long): Pair<Double, Double> {
        val (ra, dec) = equatorial(b, utcMillis)
        val lon = rev(ra - siderealDeg(jd(utcMillis), 0.0) + 180.0) - 180.0
        return dec to lon
    }

    /** Looking down on the ecliptic from the north: Earth and the planets as seen from the Sun, plus the Moon's longitude around Earth. */
    fun system(utcMillis: Long): Orrery {
        val d = jd(utcMillis) - 2451543.5
        val sun = orbit(sunEl(d))
        val worlds = ArrayList<Orb>(6)
        for (b in listOf(Body.MERCURY, Body.VENUS)) orbit(planetEl(b, d)).let { worlds.add(Orb(b.label, rev(it.lon), it.r)) }
        worlds.add(Orb("Earth", rev(sun.lon + 180.0), sun.r))
        for (b in listOf(Body.MARS, Body.JUPITER, Body.SATURN)) orbit(planetEl(b, d)).let { worlds.add(Orb(b.label, rev(it.lon), it.r)) }
        return Orrery(worlds, rev(moonGeo(d).lon))
    }

    /** Equatorial positions without the observer, for tests: RA and Dec in degrees, geocentric. */
    internal fun equatorial(b: Body, utcMillis: Long): Pair<Double, Double> {
        val d = jd(utcMillis) - 2451543.5
        val sun = orbit(sunEl(d))
        val eq = when (b) {
            Body.SUN -> toEq(sun.x, sun.y, sun.z, d)
            Body.MOON -> moonGeo(d).eq
            else -> orbit(planetEl(b, d)).let { toEq(it.x + sun.x, it.y + sun.y, it.z, d) }
        }
        return eq.ra to eq.dec
    }

    private class Star(val name: String, val ra: Double, val dec: Double, val mag: Double)

    // name, RA hours (J2000), Dec degrees, magnitude
    private val STARS = listOf(
        Star("Sirius", 6.752, -16.716, -1.46), Star("Canopus", 6.399, -52.696, -0.74), Star("Arcturus", 14.261, 19.182, -0.05),
        Star("Rigil Kent", 14.660, -60.835, -0.01), Star("Vega", 18.616, 38.784, 0.03), Star("Capella", 5.278, 45.998, 0.08),
        Star("Rigel", 5.242, -8.202, 0.13), Star("Procyon", 7.655, 5.225, 0.34), Star("Achernar", 1.629, -57.237, 0.46),
        Star("Betelgeuse", 5.919, 7.407, 0.5), Star("Hadar", 14.064, -60.373, 0.61), Star("Altair", 19.846, 8.868, 0.76),
        Star("Acrux", 12.443, -63.099, 0.76), Star("Aldebaran", 4.599, 16.509, 0.85), Star("Spica", 13.420, -11.161, 0.97),
        Star("Antares", 16.490, -26.432, 1.09), Star("Pollux", 7.755, 28.026, 1.14), Star("Fomalhaut", 22.961, -29.622, 1.16),
        Star("Deneb", 20.690, 45.280, 1.25), Star("Regulus", 10.140, 11.967, 1.35), Star("Castor", 7.577, 31.888, 1.58),
        Star("Bellatrix", 5.419, 6.350, 1.64), Star("Elnath", 5.438, 28.608, 1.65), Star("Alnilam", 5.604, -1.202, 1.69),
        Star("Alnitak", 5.679, -1.943, 1.74), Star("Alioth", 12.900, 55.960, 1.76), Star("Dubhe", 11.062, 61.751, 1.79),
        Star("Mirfak", 3.405, 49.861, 1.79), Star("Alkaid", 13.792, 49.313, 1.86), Star("Menkalinan", 5.992, 44.948, 1.9),
        Star("Alphard", 9.460, -8.659, 1.98), Star("Polaris", 2.530, 89.264, 1.98), Star("Hamal", 2.120, 23.463, 2.0),
        Star("Saiph", 5.796, -9.670, 2.06), Star("Alpheratz", 0.140, 29.091, 2.06), Star("Mirach", 1.162, 35.621, 2.06),
        Star("Kochab", 14.845, 74.156, 2.08), Star("Denebola", 11.818, 14.572, 2.14), Star("Mintaka", 5.533, -0.299, 2.23),
        Star("Schedar", 0.675, 56.537, 2.23), Star("Mizar", 13.399, 54.925, 2.23), Star("Eltanin", 17.943, 51.489, 2.23),
    )
}
