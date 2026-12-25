package app.taiga

/**
 * Pure-Kotlin Firestore model and deterministic shot-replay serialization for Pool 3D async matches.
 * Zero Android/Firebase imports so round-trip serialization and cross-device determinism are unit-tested.
 */
data class Pool3DShotRecord(
    val by: String,
    val shotNumber: Int,
    val aimYaw: Double,
    val elevationDeg: Double,
    val tipX: Double,
    val tipY: Double,
    val power: Double,
    val preBalls: List<Pool3D.Ball>,
) {
    fun toShotInput(): Pool3D.ShotInput = Pool3D.ShotInput(
        aimYaw = aimYaw,
        elevationDeg = elevationDeg,
        tipX = tipX,
        tipY = tipY,
        power = power,
    )
}

data class Pool3DOnlineGame(
    val id: String,
    val match: Pool3DRules.MatchState,
    val balls: List<Pool3D.Ball>,
    val lastShot: Pool3DShotRecord? = null,
    val updatedAt: Long = 0L,
)

fun newOnlinePool3DGame(
    mode: Pool3DRules.GameMode,
    players: List<String>,
    nowMs: Long = System.currentTimeMillis(),
): Pool3DOnlineGame {
    val m = Pool3DRules.startMatch(mode, players)
    return Pool3DOnlineGame(
        id = "p3d_$nowMs",
        match = m,
        balls = Pool3DRules.startingBallsFor(m, nowMs),
        lastShot = null,
        updatedAt = nowMs,
    )
}

fun applyOnlineShot(
    game: Pool3DOnlineGame,
    shooter: String,
    preBalls: List<Pool3D.Ball>,
    shot: Pool3D.ShotInput,
    result: Pool3D.ShotResult,
    nextMatch: Pool3DRules.MatchState,
    nextBalls: List<Pool3D.Ball>,
    nowMs: Long = System.currentTimeMillis(),
): Pool3DOnlineGame = game.copy(
    match = nextMatch,
    balls = nextBalls,
    lastShot = Pool3DShotRecord(
        by = shooter,
        shotNumber = nextMatch.shotCount,
        aimYaw = shot.aimYaw,
        elevationDeg = shot.elevationDeg,
        tipX = shot.tipX,
        tipY = shot.tipY,
        power = shot.power,
        preBalls = preBalls,
    ),
    updatedAt = nowMs,
)

private fun ballToMap(b: Pool3D.Ball): Map<String, Any> = mapOf(
    "id" to b.id,
    "x" to b.x,
    "y" to b.y,
    "z" to b.z,
    "qx" to b.qx,
    "qy" to b.qy,
    "qz" to b.qz,
    "qw" to b.qw,
    "st" to b.status.name,
)

private fun ballFromMap(raw: Any?): Pool3D.Ball? {
    val m = raw as? Map<*, *> ?: return null
    val id = (m["id"] as? Number)?.toInt() ?: return null
    val x = (m["x"] as? Number)?.toDouble() ?: return null
    val y = (m["y"] as? Number)?.toDouble() ?: return null
    val z = (m["z"] as? Number)?.toDouble() ?: Pool3D.BALL_R
    val qx = (m["qx"] as? Number)?.toDouble() ?: 0.0
    val qy = (m["qy"] as? Number)?.toDouble() ?: 0.0
    val qz = (m["qz"] as? Number)?.toDouble() ?: 0.0
    val qw = (m["qw"] as? Number)?.toDouble() ?: 1.0
    val stName = m["st"]?.toString() ?: Pool3D.BallStatus.ON_TABLE.name
    val status = runCatching { Pool3D.BallStatus.valueOf(stName) }.getOrDefault(Pool3D.BallStatus.ON_TABLE)
    return Pool3D.Ball(id = id, x = x, y = y, z = z, qx = qx, qy = qy, qz = qz, qw = qw, status = status)
}

fun pool3dOnlineToMap(g: Pool3DOnlineGame): Map<String, Any> {
    val m = linkedMapOf<String, Any>(
        "mode" to g.match.mode.name,
        "players" to g.match.players,
        "turnIdx" to g.match.turnIdx,
        "groups" to g.match.groups.mapValues { it.value.name },
        "assignedBalls" to g.match.assignedBalls,
        "discardedBalls" to g.match.discardedBalls,
        "isBreak" to g.match.isBreak,
        "ballInHand" to g.match.ballInHand,
        "kitchenOnly" to g.match.kitchenOnly,
        "winner" to (g.match.winner ?: ""),
        "lastCall" to g.match.lastCall,
        "lastFoul" to g.match.lastFoul,
        "shotCount" to g.match.shotCount,
        "updatedAt" to g.updatedAt,
        "balls" to g.balls.map { ballToMap(it) },
    )
    g.lastShot?.let { s ->
        m["lastShot"] = mapOf(
            "by" to s.by,
            "shotNumber" to s.shotNumber,
            "aimYaw" to s.aimYaw,
            "elevationDeg" to s.elevationDeg,
            "tipX" to s.tipX,
            "tipY" to s.tipY,
            "power" to s.power,
            "preBalls" to s.preBalls.map { ballToMap(it) },
        )
    }
    return m
}

fun pool3dOnlineFrom(id: String, d: Map<String, Any?>): Pool3DOnlineGame? {
    val modeName = d["mode"]?.toString() ?: Pool3DRules.GameMode.EIGHT_BALL.name
    val mode = runCatching { Pool3DRules.GameMode.valueOf(modeName) }.getOrDefault(Pool3DRules.GameMode.EIGHT_BALL)
    val players = (d["players"] as? List<*>)?.map { it.toString() }?.filter { it in ORDER }.orEmpty()
    if (players.size < 2) return null

    val rawGroups = (d["groups"] as? Map<*, *>).orEmpty()
    val groups = players.associateWith { p ->
        val gName = rawGroups[p]?.toString() ?: Pool3DRules.Group.OPEN.name
        runCatching { Pool3DRules.Group.valueOf(gName) }.getOrDefault(Pool3DRules.Group.OPEN)
    }

    val rawAssigned = (d["assignedBalls"] as? Map<*, *>).orEmpty()
    val assignedBalls = rawAssigned.entries.mapNotNull { (k, v) ->
        val key = k?.toString() ?: return@mapNotNull null
        val list = (v as? List<*>)?.mapNotNull { (it as? Number)?.toInt() }.orEmpty()
        if (list.isEmpty()) null else key to list
    }.toMap()
    val discardedBalls = (d["discardedBalls"] as? List<*>)?.mapNotNull { (it as? Number)?.toInt() }.orEmpty()

    val balls = (d["balls"] as? List<*>)?.mapNotNull { ballFromMap(it) }.orEmpty()
        .ifEmpty { Pool3D.buildEightBallRack() }

    val lastShot = (d["lastShot"] as? Map<*, *>)?.let { sm ->
        val pre = (sm["preBalls"] as? List<*>)?.mapNotNull { ballFromMap(it) }.orEmpty()
        if (pre.isEmpty()) return@let null
        Pool3DShotRecord(
            by = sm["by"]?.toString() ?: "",
            shotNumber = (sm["shotNumber"] as? Number)?.toInt() ?: 0,
            aimYaw = (sm["aimYaw"] as? Number)?.toDouble() ?: 0.0,
            elevationDeg = (sm["elevationDeg"] as? Number)?.toDouble() ?: 0.0,
            tipX = (sm["tipX"] as? Number)?.toDouble() ?: 0.0,
            tipY = (sm["tipY"] as? Number)?.toDouble() ?: 0.0,
            power = (sm["power"] as? Number)?.toDouble() ?: 0.5,
            preBalls = pre,
        )
    }

    val winner = d["winner"]?.toString()?.takeIf { it.isNotBlank() }
    val match = Pool3DRules.MatchState(
        mode = mode,
        players = players,
        turnIdx = ((d["turnIdx"] as? Number)?.toInt() ?: 0).coerceIn(0, players.lastIndex),
        groups = groups,
        assignedBalls = assignedBalls,
        discardedBalls = discardedBalls,
        isBreak = d["isBreak"] as? Boolean ?: false,
        ballInHand = d["ballInHand"] as? Boolean ?: false,
        kitchenOnly = d["kitchenOnly"] as? Boolean ?: false,
        winner = winner,
        lastCall = d["lastCall"]?.toString() ?: "",
        lastFoul = d["lastFoul"] as? Boolean ?: false,
        shotCount = (d["shotCount"] as? Number)?.toInt() ?: 0,
    )
    return Pool3DOnlineGame(
        id = id,
        match = match,
        balls = balls,
        lastShot = lastShot,
        updatedAt = (d["updatedAt"] as? Number)?.toLong() ?: 0L,
    )
}
