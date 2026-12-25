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

    @Test
    fun fullPowerShotSettlesReasonablyQuickly() {
        val balls = listOf(Pool3D.Ball(0, -0.60, 0.0))
        val res = Pool3D.simulate(
            balls,
            Pool3D.ShotInput(aimYaw = 0.25, elevationDeg = 0.0, tipX = 0.0, tipY = 0.0, power = 1.0),
        )
        // At 5 substeps/frame @ 300 Hz, 1 frame = 16.67 ms -> 600 frames = 10 s
        val simulatedSeconds = (res.frames.size * 5.0) / 300.0
        assertTrue("100% power shot ran too long (${simulatedSeconds}s) — needs more friction", simulatedSeconds < 9.5)
    }

    @Test
    fun rollingBallRotatesQuaternion() {
        val balls = listOf(Pool3D.Ball(0, -0.40, 0.0))
        val res = Pool3D.simulate(
            balls,
            Pool3D.ShotInput(aimYaw = 0.0, elevationDeg = 0.0, tipX = 0.0, tipY = 0.0, power = 0.35),
        )
        val cueFinal = res.finalBalls.first { it.id == 0 }
        val qMag = kotlin.math.sqrt(cueFinal.qx * cueFinal.qx + cueFinal.qy * cueFinal.qy + cueFinal.qz * cueFinal.qz + cueFinal.qw * cueFinal.qw)
        assertEquals("Quaternion must stay normalized", 1.0, qMag, 0.001)
        assertTrue("Expected forward rolling rotation around Y axis (qy=${cueFinal.qy})", kotlin.math.abs(cueFinal.qy) > 0.2)
    }

    @Test
    fun eightBallScratchGivesOpponentBallInHand() {
        val state = Pool3DRules.startMatch(Pool3DRules.GameMode.EIGHT_BALL, listOf("ARYR", "ARYK"))
        val fakeResult = Pool3D.ShotResult(
            frames = emptyList(),
            finalBalls = listOf(Pool3D.Ball(0, -Pool3D.HALF_W, -Pool3D.HALF_H, status = Pool3D.BallStatus.POCKETED), Pool3D.Ball(1, 0.3, 0.0)),
            events = listOf(Pool3D.ShotEvent.Pocketed(0, 0), Pool3D.ShotEvent.Foul("SCRATCH")),
            maxCueHeight = Pool3D.BALL_R,
            clearedIds = emptySet(),
            firstHitId = 1,
        )
        val (next, balls) = Pool3DRules.evaluateShot(state, fakeResult)
        assertEquals("ARYK", next.currentPlayer)
        assertTrue(next.ballInHand)
        assertTrue("Break scratch must place ball-in-hand behind head string", next.kitchenOnly)
        assertEquals(Pool3D.BallStatus.ON_TABLE, balls.first { it.id == 0 }.status)
    }

    @Test
    fun eightBallGroupAssignmentAndKeepTurn() {
        val state = Pool3DRules.startMatch(Pool3DRules.GameMode.EIGHT_BALL, listOf("ARYR", "ARYK")).copy(isBreak = false)
        val fakeResult = Pool3D.ShotResult(
            frames = emptyList(),
            finalBalls = listOf(
                Pool3D.Ball(0, 0.0, 0.0),
                Pool3D.Ball(2, 0.0, 0.0, status = Pool3D.BallStatus.POCKETED),
                Pool3D.Ball(10, 0.4, 0.2),
            ),
            events = listOf(Pool3D.ShotEvent.BallHit(2), Pool3D.ShotEvent.Pocketed(2, 2)),
            maxCueHeight = Pool3D.BALL_R,
            clearedIds = emptySet(),
            firstHitId = 2,
        )
        val (next, _) = Pool3DRules.evaluateShot(state, fakeResult)
        assertEquals(Pool3DRules.Group.SOLIDS, next.groups["ARYR"])
        assertEquals(Pool3DRules.Group.STRIPES, next.groups["ARYK"])
        assertEquals("ARYR", next.currentPlayer)
        assertEquals(false, next.ballInHand)
    }

    @Test
    fun eightBallEarlyPotLoses() {
        val state = Pool3DRules.startMatch(Pool3DRules.GameMode.EIGHT_BALL, listOf("ARYR", "ARYK")).copy(isBreak = false)
        val fakeResult = Pool3D.ShotResult(
            frames = emptyList(),
            finalBalls = listOf(Pool3D.Ball(0, 0.0, 0.0), Pool3D.Ball(8, 0.0, 0.0, status = Pool3D.BallStatus.POCKETED), Pool3D.Ball(1, 0.3, 0.0)),
            events = listOf(Pool3D.ShotEvent.BallHit(8), Pool3D.ShotEvent.Pocketed(8, 5)),
            maxCueHeight = Pool3D.BALL_R,
            clearedIds = emptySet(),
            firstHitId = 8,
        )
        val (next, _) = Pool3DRules.evaluateShot(state, fakeResult)
        assertEquals("ARYK", next.winner)
    }

    @Test
    fun cutthroatLastPlayerStandingWins() {
        val state = Pool3DRules.startMatch(Pool3DRules.GameMode.CUTTHROAT, listOf("ARYR", "ARYK", "NIKK")).copy(isBreak = false)
        val fakeResult = Pool3D.ShotResult(
            frames = emptyList(),
            finalBalls = listOf(
                Pool3D.Ball(0, 0.0, 0.0),
                Pool3D.Ball(7, 0.4, 0.0), // only NIKK/ARYK group 6-10 alive
            ),
            events = listOf(Pool3D.ShotEvent.BallHit(1), Pool3D.ShotEvent.Pocketed(1, 0)),
            maxCueHeight = Pool3D.BALL_R,
            clearedIds = emptySet(),
            firstHitId = 1,
        )
        val (next, _) = Pool3DRules.evaluateShot(state, fakeResult)
        assertEquals("ARYK", next.winner)
    }

    @Test
    fun onlineSerializationRoundTripAndReplayMatch() {
        val game = newOnlinePool3DGame(Pool3DRules.GameMode.EIGHT_BALL, listOf("ARYR", "ARYK"), nowMs = 123456L)
        val shot = Pool3D.ShotInput(aimYaw = 0.03, elevationDeg = 12.0, tipX = 0.12, tipY = -0.20, power = 0.68)
        val res = Pool3D.simulate(game.balls, shot)
        val (nextMatch, nextBalls) = Pool3DRules.evaluateShot(game.match, res)
        val saved = applyOnlineShot(game, "ARYR", game.balls, shot, res, nextMatch, nextBalls, nowMs = 123999L)

        val rawMap = pool3dOnlineToMap(saved)
        val restored = pool3dOnlineFrom(saved.id, rawMap) ?: error("Round-trip decode returned null")

        assertEquals(saved.id, restored.id)
        assertEquals(saved.match.currentPlayer, restored.match.currentPlayer)
        assertEquals(saved.match.shotCount, restored.match.shotCount)
        assertEquals(saved.match.ballInHand, restored.match.ballInHand)
        assertEquals(saved.balls.size, restored.balls.size)

        // Verify opponent device deterministically replays the exact same final ball positions & quaternions
        val ls = restored.lastShot ?: error("lastShot missing after round-trip")
        val replayed = Pool3D.simulate(ls.preBalls, ls.toShotInput())
        assertEquals(res.finalBalls.size, replayed.finalBalls.size)
        for (i in res.finalBalls.indices) {
            assertEquals(res.finalBalls[i].x, replayed.finalBalls[i].x, 1e-12)
            assertEquals(res.finalBalls[i].y, replayed.finalBalls[i].y, 1e-12)
            assertEquals(res.finalBalls[i].z, replayed.finalBalls[i].z, 1e-12)
            assertEquals(res.finalBalls[i].qw, replayed.finalBalls[i].qw, 1e-12)
            assertEquals(res.finalBalls[i].status, replayed.finalBalls[i].status)
        }
    }

    @Test
    fun eightBallRackFollowsCenterAndCornerRules() {
        for (seed in 1L..12L) {
            val rack = Pool3D.buildEightBallRack(seed)
            assertEquals(16, rack.size) // cue + 15 object balls
            val objIds = rack.drop(1).map { it.id }
            assertEquals(15, objIds.toSet().size)
            assertEquals("8-ball must sit in center slot (row 2 col 1)", 8, objIds[4])
            val c1 = objIds[10]
            val c2 = objIds[14]
            val oneSolidOneStripe = (c1 in 1..7 && c2 in 9..15) || (c1 in 9..15 && c2 in 1..7)
            assertTrue("Back corners must be 1 solid & 1 stripe, got $c1 and $c2", oneSolidOneStripe)
        }
    }

    @Test
    fun cutthroatDividesBallsEquallyFor2To5Players() {
        val m2 = Pool3DRules.startMatch(Pool3DRules.GameMode.CUTTHROAT, listOf("A", "B"))
        assertEquals(7, m2.assignedBalls["A"]?.size)
        assertEquals(7, m2.assignedBalls["B"]?.size)
        assertEquals(listOf(15), m2.discardedBalls)
        assertEquals(15, Pool3DRules.startingBallsFor(m2, 1L).size) // cue + 14

        val m3 = Pool3DRules.startMatch(Pool3DRules.GameMode.CUTTHROAT, listOf("A", "B", "C"))
        assertEquals(5, m3.assignedBalls["A"]?.size)
        assertTrue(m3.discardedBalls.isEmpty())

        val m4 = Pool3DRules.startMatch(Pool3DRules.GameMode.CUTTHROAT, listOf("A", "B", "C", "D"))
        assertEquals(3, m4.assignedBalls["A"]?.size)
        assertEquals(listOf(13, 14, 15), m4.discardedBalls)
        assertEquals(13, Pool3DRules.startingBallsFor(m4, 1L).size) // cue + 12

        val m5 = Pool3DRules.startMatch(Pool3DRules.GameMode.CUTTHROAT, listOf("A", "B", "C", "D", "E"))
        assertEquals(3, m5.assignedBalls["E"]?.size)
        assertTrue(m5.discardedBalls.isEmpty())
    }
}
