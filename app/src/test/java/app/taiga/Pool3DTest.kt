package app.taiga

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class Pool3DTest {
    @Test
    fun railFrozenCueForcesElevatedPitchAndUpperHit() {
        val balls = Pool3D.presetBalls(Pool3D.Preset.RAIL)
        // Aiming directly across the table (+X) while frozen against the left rail (-HALF_W)
        val c = Pool3D.cueConstraint(balls, aimYaw = 0.0)
        assertEquals("RAIL", c.reason)
        assertTrue("Expected forced elevation > 20°, got ${c.minElevationDeg}", c.minElevationDeg > 20.0)
        assertTrue("Expected lower hemisphere blocked (minTipY > 0), got ${c.minTipY}", c.minTipY > 0.0)
    }

    @Test
    fun elevatedShotJumpsAndClearsBlockingBall() {
        val balls = Pool3D.presetBalls(Pool3D.Preset.JUMP)
        val res = Pool3D.simulate(
            balls,
            Pool3D.ShotInput(aimYaw = 0.0, elevationDeg = 46.0, tipX = 0.0, tipY = 0.05, power = 0.72),
        )
        assertTrue(
            "Expected cue ball to jump over blocker height (maxCueZ=${res.maxCueHeight})",
            res.maxCueHeight > Pool3D.BALL_R * 2.8,
        )
        assertTrue(
            "Expected ball #7 to be cleared in the air; cleared=${res.clearedIds}",
            7 in res.clearedIds,
        )
    }

    @Test
    fun steepShotNearRailCanHopOffTable() {
        val balls = listOf(Pool3D.Ball(0, Pool3D.HALF_W - 0.30, 0.0))
        val res = Pool3D.simulate(
            balls,
            Pool3D.ShotInput(aimYaw = 0.0, elevationDeg = 52.0, tipX = 0.0, tipY = 0.0, power = 0.96),
        )
        val cueFinal = res.finalBalls.first { it.id == 0 }
        assertEquals("Expected cue ball to clear the rail and leave the table", Pool3D.BallStatus.OFF_TABLE, cueFinal.status)
        assertTrue(res.events.any { it is Pool3D.ShotEvent.OffTable && it.ballId == 0 })
    }

    @Test
    fun flatLowStrikeProducesDrawBackspin() {
        val balls = listOf(
            Pool3D.Ball(0, -0.35, 0.0),
            Pool3D.Ball(1, 0.0, 0.0),
        )
        val res = Pool3D.simulate(
            balls,
            Pool3D.ShotInput(aimYaw = 0.0, elevationDeg = 0.0, tipX = 0.0, tipY = -0.68, power = 0.24),
        )
        val cueFinal = res.finalBalls.first { it.id == 0 }
        val objFinal = res.finalBalls.first { it.id == 1 }
        assertTrue("Object ball should travel forward past x=0.25 (was ${objFinal.x}, events=${res.events})", objFinal.x > 0.25)
        assertTrue("Cue ball should draw back left of collision point (was ${cueFinal.x})", cueFinal.x < -0.05)
    }

    @Test
    fun simulationIsDeterministic() {
        val balls = Pool3D.presetBalls(Pool3D.Preset.RACK)
        val shot = Pool3D.ShotInput(aimYaw = 0.015, elevationDeg = 4.0, tipX = 0.15, tipY = 0.25, power = 0.85)
        val a = Pool3D.simulate(balls, shot)
        val b = Pool3D.simulate(balls, shot)
        assertEquals(a.finalBalls.size, b.finalBalls.size)
        for (i in a.finalBalls.indices) {
            assertEquals(a.finalBalls[i].x, b.finalBalls[i].x, 0.0)
            assertEquals(a.finalBalls[i].y, b.finalBalls[i].y, 0.0)
            assertEquals(a.finalBalls[i].z, b.finalBalls[i].z, 0.0)
            assertEquals(a.finalBalls[i].status, b.finalBalls[i].status)
        }
    }

    @Test
    fun openTableShotHasNoRailRestriction() {
        val balls = listOf(Pool3D.Ball(0, 0.0, 0.0), Pool3D.Ball(1, 0.5, 0.0))
        // Aiming +X puts ball #1 ahead of the cue, leaving the shaft behind open
        val c = Pool3D.cueConstraint(balls, aimYaw = 0.0)
        assertEquals(0.0, c.minElevationDeg, 0.001)
        assertEquals(-0.75, c.minTipY, 0.001)
    }

    @Test
    fun blockingBallBehindCueForcesClearancePitch() {
        val balls = listOf(Pool3D.Ball(0, 0.0, 0.0), Pool3D.Ball(1, 0.5, 0.0))
        // Aiming PI (-X) puts ball #1 directly under the cue shaft behind the cue ball
        val c = Pool3D.cueConstraint(balls, aimYaw = PI)
        assertEquals("BALL", c.reason)
        assertTrue("Expected slight pitch over ball #1, got ${c.minElevationDeg}", c.minElevationDeg > 3.0)
    }

    @Test
    fun flyPresetClearsEightAndLeavesTable() {
        val balls = Pool3D.presetBalls(Pool3D.Preset.FLY)
        val res = Pool3D.simulate(
            balls,
            Pool3D.ShotInput(aimYaw = 0.0, elevationDeg = 52.0, tipX = 0.0, tipY = 0.0, power = 0.96),
        )
        val cueFinal = res.finalBalls.first { it.id == 0 }
        assertTrue("Expected #8 cleared on FLY preset (cleared=${res.clearedIds}, maxCueZ=${res.maxCueHeight})", 8 in res.clearedIds)
        assertEquals("Expected cue ball to fly off table on FLY preset (events=${res.events})", Pool3D.BallStatus.OFF_TABLE, cueFinal.status)
    }

    @Test
    fun centerHitRailBounceDoesNotSwerve() {
        // Shoot diagonally with zero spin into the top rail (y = -HALF_H) well left of the side pocket
        val balls = listOf(Pool3D.Ball(0, -0.65, -0.10))
        val res = Pool3D.simulate(
            balls,
            Pool3D.ShotInput(aimYaw = -0.95, elevationDeg = 0.0, tipX = 0.0, tipY = 0.0, power = 0.35),
        )
        val cuePath = res.frames.map { f -> f.first { it.id == 0 } }
        val bounceIdx = cuePath.indices.minByOrNull { cuePath[it].y } ?: error("No frames")
        val p1 = cuePath.getOrNull(bounceIdx + 3) ?: error("Too short after bounce (size=${cuePath.size}, bounce=$bounceIdx)")
        val p2 = cuePath.getOrNull(bounceIdx + 12) ?: error("Too short after bounce")
        val p3 = cuePath.getOrNull(bounceIdx + 24) ?: error("Too short after bounce")
        val a1 = kotlin.math.atan2((p2.y - p1.y).toDouble(), (p2.x - p1.x).toDouble())
        val a2 = kotlin.math.atan2((p3.y - p2.y).toDouble(), (p3.x - p2.x).toDouble())
        var diff = kotlin.math.abs(a2 - a1)
        if (diff > PI) diff = 2 * PI - diff
        val diffDeg = Math.toDegrees(diff)
        assertTrue("Center-hit rail bounce swerved too much: $diffDeg deg", diffDeg < 4.5)
    }
}
