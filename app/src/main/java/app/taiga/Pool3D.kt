package app.taiga

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin 3D rigid-body billiard physics engine (zero Android imports).
 *
 * Units: meters, seconds, radians.
 * Coordinate system: table center is (0, 0), slate surface is z = 0.
 *   x in [-HALF_W, +HALF_W]   (2.24 m playing length)
 *   y in [-HALF_H, +HALF_H]   (1.12 m playing width)
 *   z >= BALL_R when resting on the slate; z > BALL_R when airborne.
 */
object Pool3D {
    // Compact bar-box pool proportions (2:1 aspect, ~13.8 ball diameters wide — legible & punchy)
    const val HALF_W = 0.88
    const val HALF_H = 0.44
    const val BALL_R = 0.032            // chunky pool ball relative to table width
    const val RAIL_H = 0.041            // K66 cushion nose height above slate
    const val POCKET_R = 0.068          // corner/side capture radius
    const val RAIL_TOP_Z = 0.062        // outer wood rail height for cue clearance
    const val GRAVITY = 9.81
    const val DT = 1.0 / 300.0          // fixed 300 Hz substep for determinism & zero tunneling
    const val MAX_STEPS = 3600          // up to 12 s safety ceiling per shot

    // Physical coefficients (tuned for real club/bar worsted cloth & K66 cushions)
    const val MU_SLIDE = 0.24           // cloth sliding friction
    const val MU_ROLL = 0.038           // cloth rolling resistance (stops 100% power in ~5–6 s)
    const val MU_SPIN_Z = 0.018         // vertical-axis pivot drag
    const val MU_BALL = 0.055           // ball-to-ball tangent throw friction
    const val E_BALL = 0.94             // ball-to-ball restitution
    const val E_RAIL = 0.74             // cushion restitution
    const val E_SLATE = 0.45            // slate/cloth vertical restitution (realistic jump rebound)
    const val RAIL_TANGENT_KEEP = 0.965 // subtle cloth/rubber drag parallel to cushion

    val POCKETS = listOf(
        -HALF_W to -HALF_H,
        0.0 to -HALF_H - 0.008,
        HALF_W to -HALF_H,
        -HALF_W to HALF_H,
        0.0 to HALF_H + 0.008,
        HALF_W to HALF_H,
    )

    enum class BallStatus { ON_TABLE, POCKETED, OFF_TABLE }

    data class Ball(
        val id: Int,                    // 0 = cue ball, 1..15 = object balls
        val x: Double,
        val y: Double,
        val z: Double = BALL_R,
        val vx: Double = 0.0,
        val vy: Double = 0.0,
        val vz: Double = 0.0,
        val wx: Double = 0.0,
        val wy: Double = 0.0,
        val wz: Double = 0.0,
        val qx: Double = 0.0,
        val qy: Double = 0.0,
        val qz: Double = 0.0,
        val qw: Double = 1.0,
        val status: BallStatus = BallStatus.ON_TABLE,
    )

    data class ShotInput(
        val aimYaw: Double,             // radians, 0 = +X, PI/2 = +Y
        val elevationDeg: Double,       // 0..75 deg cue butt pitch above horizontal
        val tipX: Double = 0.0,         // -0.75..0.75 fraction of R (right = +)
        val tipY: Double = 0.0,         // -0.75..0.75 fraction of R (top = +, bottom = -)
        val power: Double = 0.6,        // 0..1
    )

    data class CueConstraint(
        val minElevationDeg: Double,    // forced minimum pitch to clear rail or blocking ball
        val minTipY: Double,            // forced minimum tip height fraction when jacked up
        val reason: String?,            // "RAIL", "BALL", or null
    )

    data class BallSnap(
        val id: Int,
        val x: Float,
        val y: Float,
        val z: Float,
        val status: BallStatus,
        val qx: Float = 0f,
        val qy: Float = 0f,
        val qz: Float = 0f,
        val qw: Float = 1f,
    )

    sealed class ShotEvent {
        data class BallHit(val otherId: Int) : ShotEvent()
        data class RailHit(val ballId: Int) : ShotEvent()
        data class Pocketed(val ballId: Int, val pocketIdx: Int) : ShotEvent()
        data class OffTable(val ballId: Int) : ShotEvent()
        data class ClearedBall(val overId: Int) : ShotEvent()
        data class Jumped(val maxHeightMm: Int) : ShotEvent()
        data class Foul(val reason: String) : ShotEvent()
    }

    data class ShotResult(
        val frames: List<List<BallSnap>>,
        val finalBalls: List<Ball>,
        val events: List<ShotEvent>,
        val maxCueHeight: Double,
        val clearedIds: Set<Int>,
        val firstHitId: Int?,
    )

    // ───────── Setup presets ─────────

    enum class Preset(val id: String, val label: String, val hint: String) {
        RACK("rack", "RACK", "Full 15-ball randomized rack"),
        JUMP("jump", "JUMP", "Elevate 38–50° to clear the blocker"),
        RAIL("rail", "RAIL", "Frozen to cushion — forced upper hit"),
        FLY("fly", "FLY", "Steep jump near the rail to hop off table");
    }

    fun presetBalls(preset: Preset): List<Ball> = when (preset) {
        Preset.RACK -> buildEightBallRack()
        Preset.JUMP -> listOf(
            Ball(0, -0.48, 0.0),
            Ball(7, -0.22, 0.0),   // blocking ball close ahead
            Ball(12, 0.30, 0.0),   // target ball behind blocker
            Ball(3, 0.58, -0.15),
        )
        Preset.RAIL -> listOf(
            // Cue ball frozen against the left rail (x = -HALF_W + BALL_R)
            Ball(0, -HALF_W + BALL_R + 0.002, 0.04),
            Ball(4, 0.26, 0.04),
            Ball(9, 0.58, -0.14),
            Ball(14, 0.58, 0.18),
        )
        Preset.FLY -> listOf(
            Ball(0, 0.24, 0.0),
            Ball(8, 0.56, 0.0),
            Ball(2, -0.32, 0.18),
        )
    }

    /**
     * Builds a regulation 15-ball triangle:
     * - 8-ball is always in the exact center (row 2, col 1; slot 4)
     * - One solid (1..7) on one back corner vertex and one stripe (9..15) on the other (slots 10 & 14)
     * - Remaining 12 balls shuffled randomly with [seed]
     */
    fun buildEightBallRack(seed: Long = System.nanoTime()): List<Ball> {
        val rng = kotlin.random.Random(seed)
        val solids = (1..7).shuffled(rng).toMutableList()
        val stripes = (9..15).shuffled(rng).toMutableList()

        val cornerSolid = solids.removeAt(0)
        val cornerStripe = stripes.removeAt(0)
        val swapCorners = rng.nextBoolean()

        val pool = (solids + stripes).shuffled(rng).toMutableList()
        val order = IntArray(15)
        order[4] = 8 // center of row 2
        order[10] = if (swapCorners) cornerStripe else cornerSolid
        order[14] = if (swapCorners) cornerSolid else cornerStripe
        for (idx in 0 until 15) {
            if (idx == 4 || idx == 10 || idx == 14) continue
            order[idx] = pool.removeAt(0)
        }

        val out = mutableListOf(Ball(0, -HALF_W * 0.50, 0.0))
        val apexX = HALF_W * 0.36
        val sp = BALL_R * 2.02
        val rowStep = sp * sqrt(3.0) / 2.0
        var slot = 0
        for (row in 0 until 5) {
            for (col in 0..row) {
                val x = apexX + row * rowStep
                val y = (col - row * 0.5) * sp
                out.add(Ball(order[slot++], x, y))
            }
        }
        return out
    }

    fun buildCutthroatRack(seed: Long = System.nanoTime()): List<Ball> = buildEightBallRack(seed)

    // ───────── Cue obstruction solver (rail & blocking balls) ─────────

    /**
     * Ray-casts the cue shaft backwards from the cue ball along aimYaw to find the lowest
     * pitch angle that avoids clipping the outer rail or any blocking object ball.
     */
    fun cueConstraint(balls: List<Ball>, aimYaw: Double): CueConstraint {
        val cue = balls.firstOrNull { it.id == 0 && it.status == BallStatus.ON_TABLE }
            ?: return CueConstraint(0.0, -0.75, null)
        // Shaft extends backwards from cue ball
        val bx = -cos(aimYaw)
        val by = -sin(aimYaw)
        var minElevRad = 0.0
        var reason: String? = null

        // Check rail intersection behind cue ball
        val tx = when {
            bx > 1e-6 -> (HALF_W - cue.x) / bx
            bx < -1e-6 -> (-HALF_W - cue.x) / bx
            else -> Double.POSITIVE_INFINITY
        }
        val ty = when {
            by > 1e-6 -> (HALF_H - cue.y) / by
            by < -1e-6 -> (-HALF_H - cue.y) / by
            else -> Double.POSITIVE_INFINITY
        }
        val dRail = min(tx, ty)
        if (dRail in 0.001..0.85) {
            // Distance from cue center to rail edge along shaft; cue butt rests above RAIL_TOP_Z
            val elev = atan2((RAIL_TOP_Z - BALL_R).coerceAtLeast(0.0), dRail)
            if (elev > minElevRad) {
                minElevRad = elev
                reason = "RAIL"
            }
        }

        // Check blocking balls sitting behind the cue ball along the shaft
        balls.forEach { other ->
            if (other.id == 0 || other.status != BallStatus.ON_TABLE) return@forEach
            val dx = other.x - cue.x
            val dy = other.y - cue.y
            val proj = dx * bx + dy * by
            if (proj <= BALL_R || proj > 0.70) return@forEach
            val perp = abs(dx * (-by) + dy * bx)
            if (perp < BALL_R * 1.55) {
                // Shaft must clear the top of the obstructing ball
                val clearDist = (proj - BALL_R * 0.4).coerceAtLeast(0.02)
                val elev = atan2(BALL_R * 1.45, clearDist)
                if (elev > minElevRad) {
                    minElevRad = elev
                    reason = "BALL"
                }
            }
        }

        val minDeg = Math.toDegrees(minElevRad).coerceIn(0.0, 62.0)
        // When forced steeply upward (e.g. frozen to rail), the lower half of the ball becomes unreachable.
        val minTipY = if (minDeg > 10.0) {
            ((minDeg - 10.0) / 50.0 * 0.55).coerceIn(0.0, 0.52)
        } else {
            -0.75
        }
        return CueConstraint(minDeg, minTipY, reason)
    }

    // ───────── Deterministic 3D simulation ─────────

    fun simulate(initial: List<Ball>, rawShot: ShotInput, frameStride: Int = 5): ShotResult {
        val state = initial.map { it.copy() }.toMutableList()
        val cue = state.firstOrNull { it.id == 0 && it.status == BallStatus.ON_TABLE }
            ?: return ShotResult(listOf(snap(state)), state, emptyList(), BALL_R, emptySet(), null)

        val constraint = cueConstraint(state, rawShot.aimYaw)
        val elevDeg = rawShot.elevationDeg.coerceIn(constraint.minElevationDeg, 75.0)
        val tipY = rawShot.tipY.coerceIn(constraint.minTipY, 0.75)
        val tipX = rawShot.tipX.coerceIn(-0.75, 0.75)
        val power = rawShot.power.coerceIn(0.05, 1.0)

        val phi = rawShot.aimYaw
        val theta = Math.toRadians(elevDeg)
        val speed = 0.45 + power * 4.35 // 0.45 .. 4.80 m/s

        // Forward direction along cue stick (points downward when elevated)
        val fx = cos(theta) * cos(phi)
        val fy = cos(theta) * sin(phi)
        val fz = -sin(theta)

        // Cue local right (f x up) & up vectors in right-handed Z-up coordinates
        val rx = sin(phi)
        val ry = -cos(phi)
        val rz = 0.0
        val ux = sin(theta) * cos(phi)
        val uy = sin(theta) * sin(phi)
        val uz = cos(theta)

        // Tip contact offset from ball center
        val ox = tipX * BALL_R
        val oy = tipY * BALL_R
        val off2 = ox * ox + oy * oy
        val backLen = sqrt((BALL_R * BALL_R - off2).coerceAtLeast(0.0))
        val px = rx * ox + ux * oy - fx * backLen
        val py = ry * ox + uy * oy - fy * backLen
        val pz = rz * ox + uz * oy - fz * backLen

        // Slightly attenuate linear velocity for extreme off-center english
        val offRatio = sqrt(off2) / BALL_R
        val linScale = 1.0 - 0.14 * offRatio * offRatio
        val vx0 = fx * speed * linScale
        val vy0 = fy * speed * linScale
        val vz0 = fz * speed * linScale

        // Solid-sphere angular impulse: w = (r x J) / (0.4 * R^2)
        val invI = 1.0 / (0.4 * BALL_R * BALL_R)
        val jx = fx * speed
        val jy = fy * speed
        val jz = fz * speed
        val wx0 = (py * jz - pz * jy) * invI
        val wy0 = (pz * jx - px * jz) * invI
        val wz0 = (px * jy - py * jx) * invI

        val cueIdx = state.indexOfFirst { it.id == 0 }
        state[cueIdx] = cue.copy(vx = vx0, vy = vy0, vz = vz0, wx = wx0, wy = wy0, wz = wz0)

        val frames = mutableListOf<List<BallSnap>>()
        val events = mutableListOf<ShotEvent>()
        val clearedIds = mutableSetOf<Int>()
        var firstHitId: Int? = null
        var maxCueZ = BALL_R

        frames.add(snap(state))

        for (step in 1..MAX_STEPS) {
            var anyMoving = false

            // 1. Integrate positions, gravity, and slate/air forces
            for (i in state.indices) {
                var b = state[i]
                if (b.status != BallStatus.ON_TABLE) continue

                var vx = b.vx
                var vy = b.vy
                var vz = b.vz
                var wx = b.wx
                var wy = b.wy
                var wz = b.wz

                // Immediate rebound off slate for downward cue strikes / impacts
                if (b.z <= BALL_R + 1e-4 && vz < -0.18) {
                    vz = -vz * E_SLATE
                }
                val onSlate = b.z <= BALL_R + 1e-4 && vz <= 0.05

                if (onSlate) {
                    // Velocity of the ball's contact point against the slate: v + w x (0, 0, -R)
                    val cx = vx - wy * BALL_R
                    val cy = vy + wx * BALL_R
                    val slip = hypot(cx, cy)
                    if (slip > 0.025) {
                        // Sliding friction decelerates contact slip and generates follow/draw/swerve!
                        val dec = MU_SLIDE * GRAVITY * DT
                        val k = min(dec, slip) / slip
                        val ax = -cx * k
                        val ay = -cy * k
                        vx += ax
                        vy += ay
                        // Torque from slate friction changes spin: dw = (0,0,-R) x F / (0.4 R^2)
                        val spinK = 2.5 / BALL_R
                        wx += ay * spinK
                        wy += -ax * spinK
                    } else {
                        // Rolling friction
                        val vMag = hypot(vx, vy)
                        if (vMag > 0.008) {
                            val dec = MU_ROLL * GRAVITY * DT
                            val f = ((vMag - dec).coerceAtLeast(0.0)) / vMag
                            vx *= f
                            vy *= f
                            wx = -vy / BALL_R
                            wy = vx / BALL_R
                        } else {
                            vx = 0.0; vy = 0.0; wx = 0.0; wy = 0.0
                        }
                    }
                    // Vertical-axis spin decay (english drag)
                    val spinDec = MU_SPIN_Z * GRAVITY / BALL_R * DT
                    wz = when {
                        wz > spinDec -> wz - spinDec
                        wz < -spinDec -> wz + spinDec
                        else -> 0.0
                    }
                    vz = 0.0
                } else {
                    // Airborne: only gravity acts
                    vz -= GRAVITY * DT
                }

                var x = b.x + vx * DT
                var y = b.y + vy * DT
                var z = b.z + vz * DT

                // Slate impact / jump rebound!
                if (z < BALL_R) {
                    z = BALL_R
                    if (vz < -0.18) {
                        // Real jump bounce off slate
                        vz = -vz * E_SLATE
                    } else {
                        vz = 0.0
                    }
                }

                if (b.id == 0 && z > maxCueZ) maxCueZ = z

                // 2. Check pocket capture (only if not high-jumping over the pocket)
                var status = b.status
                if (z < RAIL_H + BALL_R * 0.55) {
                    val pIdx = POCKETS.indexOfFirst { (px0, py0) -> hypot(x - px0, y - py0) < POCKET_R }
                    if (pIdx >= 0) {
                        status = BallStatus.POCKETED
                        events.add(ShotEvent.Pocketed(b.id, pIdx))
                        if (b.id == 0) events.add(ShotEvent.Foul("SCRATCH"))
                    }
                }

                // 3. Cushion bounce OR fly off the table when airborne above the rail!
                if (status == BallStatus.ON_TABLE) {
                    val xLimit = HALF_W - BALL_R
                    val yLimit = HALF_H - BALL_R
                    val clearsRail = z > RAIL_H + BALL_R * 0.35

                    if (abs(x) > HALF_W + BALL_R * 1.4 || abs(y) > HALF_H + BALL_R * 1.4) {
                        status = BallStatus.OFF_TABLE
                        events.add(ShotEvent.OffTable(b.id))
                        events.add(ShotEvent.Foul(if (b.id == 0) "CUE OFF TABLE" else "BALL #${b.id} OFF TABLE"))
                    } else {
                        if (x < -xLimit || x > xLimit) {
                            if (clearsRail) {
                                // Airborne ball clears the cushion — keep flying outward!
                            } else {
                                val oldVx = vx
                                x = x.coerceIn(-xLimit, xLimit)
                                vx = -oldVx * E_RAIL
                                val dvx = vx - oldVx
                                // Cushion nose contacts above center (z = RAIL_H - BALL_R), flipping forward roll
                                val noseZ = (RAIL_H - BALL_R).coerceAtLeast(0.0)
                                wy += (noseZ * dvx) / (0.4 * BALL_R * BALL_R)
                                val targetWy = vx / BALL_R
                                wy = wy * 0.45 + targetWy * 0.55
                                // Side english shifts angle parallel to the rail; subtle rubber drag damps tangent speed
                                val railSign = if (x > 0) 1.0 else -1.0
                                vy = vy * RAIL_TANGENT_KEEP - wz * BALL_R * 0.28 * railSign
                                wz *= 0.58
                                events.add(ShotEvent.RailHit(b.id))
                            }
                        }
                        if (y < -yLimit || y > yLimit) {
                            if (clearsRail) {
                                // Airborne ball clears the cushion — keep flying outward!
                            } else {
                                val oldVy = vy
                                y = y.coerceIn(-yLimit, yLimit)
                                vy = -oldVy * E_RAIL
                                val dvy = vy - oldVy
                                // Cushion nose contacts above center (z = RAIL_H - BALL_R), flipping forward roll
                                val noseZ = (RAIL_H - BALL_R).coerceAtLeast(0.0)
                                wx += -(noseZ * dvy) / (0.4 * BALL_R * BALL_R)
                                val targetWx = -vy / BALL_R
                                wx = wx * 0.45 + targetWx * 0.55
                                val railSign = if (y > 0) 1.0 else -1.0
                                vx = vx * RAIL_TANGENT_KEEP + wz * BALL_R * 0.28 * railSign
                                wz *= 0.58
                                events.add(ShotEvent.RailHit(b.id))
                            }
                        }
                    }
                }

                // Integrate 3D orientation quaternion from world angular velocity: dq = 0.5 * (0, w) * q * dt
                var qx = b.qx
                var qy = b.qy
                var qz = b.qz
                var qw = b.qw
                if (wx != 0.0 || wy != 0.0 || wz != 0.0) {
                    val halfDt = 0.5 * DT
                    val dqx = (wx * qw + wy * qz - wz * qy) * halfDt
                    val dqy = (-wx * qz + wy * qw + wz * qx) * halfDt
                    val dqz = (wx * qy - wy * qx + wz * qw) * halfDt
                    val dqw = (-wx * qx - wy * qy - wz * qz) * halfDt
                    val nqx = qx + dqx
                    val nqy = qy + dqy
                    val nqz = qz + dqz
                    val nqw = qw + dqw
                    val qLen = sqrt(nqx * nqx + nqy * nqy + nqz * nqz + nqw * nqw)
                    if (qLen > 1e-9) {
                        qx = nqx / qLen
                        qy = nqy / qLen
                        qz = nqz / qLen
                        qw = nqw / qLen
                    }
                }

                if (status == BallStatus.ON_TABLE && (hypot(vx, vy) > 0.015 || abs(vz) > 0.02 || z > BALL_R + 0.002 || abs(wz) > 0.25)) {
                    anyMoving = true
                }
                state[i] = b.copy(
                    x = x, y = y, z = z,
                    vx = vx, vy = vy, vz = vz,
                    wx = wx, wy = wy, wz = wz,
                    qx = qx, qy = qy, qz = qz, qw = qw,
                    status = status,
                )
            }

            // 4. Ball-to-ball 3D collisions + jump-clearance detection
            val curCue = state.firstOrNull { it.id == 0 && it.status == BallStatus.ON_TABLE }
            for (i in 0 until state.size) {
                var a = state[i]
                if (a.status != BallStatus.ON_TABLE) continue
                for (j in i + 1 until state.size) {
                    var b = state[j]
                    if (b.status != BallStatus.ON_TABLE) continue

                    val dx = b.x - a.x
                    val dy = b.y - a.y
                    val dz = b.z - a.z
                    val dXY = hypot(dx, dy)
                    val d3 = sqrt(dx * dx + dy * dy + dz * dz)

                    // Record clean jump clearance when the airborne cue ball sails over an object ball
                    if (a.id == 0 && curCue != null && dXY < BALL_R * 1.4 && (a.z - b.z) > BALL_R * 1.9 && b.id !in clearedIds) {
                        clearedIds.add(b.id)
                        events.add(ShotEvent.ClearedBall(b.id))
                    }

                    val minD = BALL_R * 2.0
                    if (d3 < minD && d3 > 1e-6) {
                        val nx = dx / d3
                        val ny = dy / d3
                        val nz = dz / d3

                        // Separate overlapping spheres
                        val overlap = (minD - d3) * 0.5
                        a = a.copy(x = a.x - nx * overlap, y = a.y - ny * overlap, z = max(BALL_R, a.z - nz * overlap))
                        b = b.copy(x = b.x + nx * overlap, y = b.y + ny * overlap, z = max(BALL_R, b.z + nz * overlap))

                        // Relative velocity along 3D normal
                        val rvx = b.vx - a.vx
                        val rvy = b.vy - a.vy
                        val rvz = b.vz - a.vz
                        val vn = rvx * nx + rvy * ny + rvz * nz

                        if (vn < 0.0) {
                            val jImpulse = -(1.0 + E_BALL) * vn * 0.5
                            val ix = nx * jImpulse
                            val iy = ny * jImpulse
                            val iz = nz * jImpulse
                            a = a.copy(vx = a.vx - ix, vy = a.vy - iy, vz = a.vz - iz)
                            b = b.copy(vx = b.vx + ix, vy = b.vy + iy, vz = b.vz + iz)

                            // Tangent throw friction (simplified gearing/spin transfer)
                            val tvx = rvx - vn * nx
                            val tvy = rvy - vn * ny
                            val tvz = rvz - vn * nz
                            val tMag = sqrt(tvx * tvx + tvy * tvy + tvz * tvz)
                            if (tMag > 1e-4) {
                                val jt = min(MU_BALL * abs(jImpulse), tMag * 0.20)
                                val tx = (tvx / tMag) * jt
                                val ty = (tvy / tMag) * jt
                                val tz = (tvz / tMag) * jt
                                a = a.copy(vx = a.vx + tx, vy = a.vy + ty, vz = a.vz + tz, wz = a.wz * 0.90)
                                b = b.copy(vx = b.vx - tx, vy = b.vy - ty, vz = b.vz - tz, wz = b.wz * 0.90)
                            }

                            if (a.id == 0 || b.id == 0) {
                                val other = if (a.id == 0) b.id else a.id
                                if (firstHitId == null) firstHitId = other
                                events.add(ShotEvent.BallHit(other))
                            }
                            anyMoving = true
                        }
                        state[i] = a
                        state[j] = b
                    }
                }
            }

            if (step % frameStride == 0 || !anyMoving) {
                frames.add(snap(state))
            }
            if (!anyMoving && step > 10) break
        }

        // Report notable jump height if the cue ball clearly lifted off the slate
        if (maxCueZ > BALL_R * 1.45) {
            val hopMm = ((maxCueZ - BALL_R) * 1000.0).toInt()
            events.add(0, ShotEvent.Jumped(hopMm))
        }
        if (firstHitId == null) {
            events.add(ShotEvent.Foul("NO BALL HIT"))
        }

        return ShotResult(frames, state, events, maxCueZ, clearedIds, firstHitId)
    }

    private fun snap(balls: List<Ball>): List<BallSnap> =
        balls.map {
            BallSnap(
                id = it.id,
                x = it.x.toFloat(),
                y = it.y.toFloat(),
                z = it.z.toFloat(),
                status = it.status,
                qx = it.qx.toFloat(),
                qy = it.qy.toFloat(),
                qz = it.qz.toFloat(),
                qw = it.qw.toFloat(),
            )
        }
}
