package app.taiga

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Pure-Kotlin match rules engine for Pool 3D (zero Android imports).
 * Supports 2-player 8-Ball and 3-player Cutthroat with fouls, ball-in-hand,
 * break-kitchen placement, group assignment, and win/loss detection.
 */
object Pool3DRules {
    enum class GameMode(val label: String, val playerCount: Int, val minPlayers: Int = playerCount, val maxPlayers: Int = playerCount) {
        EIGHT_BALL("8-BALL", 2, 2, 2),
        CUTTHROAT("CUTTHROAT", 3, 2, 5),
    }

    enum class Group(val label: String) {
        OPEN("OPEN"),
        SOLIDS("SOLIDS"),
        STRIPES("STRIPES"),
        LOW("1–5"),
        MID("6–10"),
        HIGH("11–15"),
    }

    data class MatchState(
        val mode: GameMode,
        val players: List<String>,
        val turnIdx: Int = 0,
        val groups: Map<String, Group> = emptyMap(),
        val assignedBalls: Map<String, List<Int>> = emptyMap(),
        val discardedBalls: List<Int> = emptyList(),
        val isBreak: Boolean = true,
        val ballInHand: Boolean = false,
        val kitchenOnly: Boolean = false,
        val foulStreak: Map<String, Int> = emptyMap(),
        val winner: String? = null,
        val lastCall: String = "BREAK SHOT",
        val lastFoul: Boolean = false,
        val shotCount: Int = 0,
    ) {
        val currentPlayer: String get() = players.getOrElse(turnIdx % players.size) { players.first() }
    }

    fun startMatch(mode: GameMode, players: List<String>): MatchState {
        val clean = players.take(mode.maxPlayers).let {
            if (it.size >= mode.minPlayers) it
            else if (mode == GameMode.CUTTHROAT) listOf("ARYR", "ARYK", "NIKK")
            else listOf("ARYR", "ARYK")
        }
        val assigned = LinkedHashMap<String, List<Int>>()
        val discarded = mutableListOf<Int>()
        val initGroups = when (mode) {
            GameMode.EIGHT_BALL -> clean.associateWith { Group.OPEN }
            GameMode.CUTTHROAT -> {
                val perPlayer = 15 / clean.size
                val usedCount = perPlayer * clean.size
                clean.forEachIndexed { idx, p ->
                    val start = idx * perPlayer + 1
                    assigned[p] = (start until start + perPlayer).toList()
                }
                for (b in (usedCount + 1)..15) discarded.add(b)
                clean.mapIndexed { idx, p ->
                    p to when (idx) {
                        0 -> Group.LOW
                        1 -> Group.MID
                        else -> Group.HIGH
                    }
                }.toMap()
            }
        }
        val discardNote = if (discarded.isNotEmpty()) " (DISC. #${discarded.joinToString(",")})" else ""
        return MatchState(
            mode = mode,
            players = clean,
            turnIdx = 0,
            groups = initGroups,
            assignedBalls = assigned,
            discardedBalls = discarded,
            isBreak = true,
            ballInHand = false,
            kitchenOnly = false,
            lastCall = "${clean.first()} TO BREAK$discardNote",
        )
    }

    /** Returns the starting rack for a match, omitting any discarded Cutthroat balls. */
    fun startingBallsFor(match: MatchState, seed: Long = System.nanoTime()): List<Pool3D.Ball> {
        val rack = Pool3D.buildEightBallRack(seed)
        if (match.mode != GameMode.CUTTHROAT || match.discardedBalls.isEmpty()) return rack
        val drop = match.discardedBalls.toSet()
        return rack.filterNot { it.id in drop }
    }

    fun ballIdsForPlayer(state: MatchState, player: String): Set<Int> {
        val explicit = state.assignedBalls[player]
        if (!explicit.isNullOrEmpty()) return explicit.toSet()
        return ballIdsForGroup(state.groups[player] ?: Group.OPEN)
    }

    fun labelForPlayer(state: MatchState, player: String): String {
        val explicit = state.assignedBalls[player]
        if (!explicit.isNullOrEmpty()) {
            return if (explicit.size == 1) "#${explicit.first()}" else "${explicit.first()}–${explicit.last()}"
        }
        return (state.groups[player] ?: Group.OPEN).label
    }

    fun ballIdsForGroup(group: Group): Set<Int> = when (group) {
        Group.SOLIDS -> (1..7).toSet()
        Group.STRIPES -> (9..15).toSet()
        Group.LOW -> (1..5).toSet()
        Group.MID -> (6..10).toSet()
        Group.HIGH -> (11..15).toSet()
        Group.OPEN -> ((1..7) + (9..15)).toSet()
    }

    fun remainingBalls(balls: List<Pool3D.Ball>, group: Group): Int {
        val ids = ballIdsForGroup(group)
        return balls.count { it.id in ids && it.status == Pool3D.BallStatus.ON_TABLE }
    }

    fun remainingForPlayer(state: MatchState, balls: List<Pool3D.Ball>, player: String): Int {
        val ids = ballIdsForPlayer(state, player)
        return balls.count { it.id in ids && it.status == Pool3D.BallStatus.ON_TABLE }
    }

    fun groupLabel(state: MatchState, player: String): String = labelForPlayer(state, player)

    fun isValidCuePlacement(
        balls: List<Pool3D.Ball>,
        x: Double,
        y: Double,
        kitchenOnly: Boolean,
    ): Boolean {
        val xLim = Pool3D.HALF_W - Pool3D.BALL_R - 0.004
        val yLim = Pool3D.HALF_H - Pool3D.BALL_R - 0.004
        if (abs(x) > xLim || abs(y) > yLim) return false
        if (kitchenOnly && x > -Pool3D.HALF_W * 0.50) return false
        return balls.none {
            it.id != 0 && it.status == Pool3D.BallStatus.ON_TABLE && hypot(it.x - x, it.y - y) < Pool3D.BALL_R * 2.08
        }
    }

    fun findLegalCueSpot(balls: List<Pool3D.Ball>, kitchenOnly: Boolean): Pair<Double, Double> {
        val candidates = buildList {
            add(-Pool3D.HALF_W * 0.50 to 0.0)
            for (dy in listOf(0.14, -0.14, 0.28, -0.28, 0.40, -0.40)) {
                add(-Pool3D.HALF_W * 0.50 to dy)
            }
            for (dx in listOf(-Pool3D.HALF_W * 0.68, -Pool3D.HALF_W * 0.32, 0.0, Pool3D.HALF_W * 0.32)) {
                if (kitchenOnly && dx > -Pool3D.HALF_W * 0.50) continue
                for (dy in listOf(0.0, 0.18, -0.18, 0.34, -0.34)) {
                    add(dx to dy)
                }
            }
        }
        return candidates.firstOrNull { (x, y) -> isValidCuePlacement(balls, x, y, kitchenOnly) }
            ?: (-Pool3D.HALF_W * 0.50 to 0.0)
    }

    /** Evaluates a completed shot against match rules and returns the updated state + final balls. */
    fun evaluateShot(
        state: MatchState,
        result: Pool3D.ShotResult,
    ): Pair<MatchState, List<Pool3D.Ball>> {
        if (state.winner != null) return state to result.finalBalls
        return when (state.mode) {
            GameMode.EIGHT_BALL -> evalEightBall(state, result)
            GameMode.CUTTHROAT -> evalCutthroat(state, result)
        }
    }

    private fun evalEightBall(
        state: MatchState,
        result: Pool3D.ShotResult,
    ): Pair<MatchState, List<Pool3D.Ball>> {
        val shooter = state.currentPlayer
        val oppIdx = (state.turnIdx + 1) % state.players.size
        val opp = state.players[oppIdx]
        val finalBalls = result.finalBalls

        val pocketed = result.events.filterIsInstance<Pool3D.ShotEvent.Pocketed>().map { it.ballId }.distinct()
        val offTable = result.events.filterIsInstance<Pool3D.ShotEvent.OffTable>().map { it.ballId }.distinct()
        val scratch = 0 in pocketed || 0 in offTable
        val eightPotted = 8 in pocketed
        val eightOff = 8 in offTable

        var groups = state.groups
        val myGroup = groups[shooter] ?: Group.OPEN
        val myRemainingBefore = if (myGroup == Group.OPEN) 7 else remainingBalls(
            finalBalls.map { if (it.id in pocketed || it.id in offTable) it.copy(status = Pool3D.BallStatus.ON_TABLE) else it },
            myGroup,
        )
        val shootingForEight = myGroup != Group.OPEN && myRemainingBefore == 0

        // Check foul conditions
        var foulReason: String? = null
        if (scratch) foulReason = if (0 in offTable) "CUE OFF TABLE" else "SCRATCH"
        else if (offTable.any { it != 0 && it != 8 }) foulReason = "BALL OFF TABLE"
        else if (result.firstHitId == null) foulReason = "NO BALL HIT"
        else if (!state.isBreak) {
            val first = result.firstHitId
            if (myGroup == Group.OPEN) {
                if (first == 8) foulReason = "HIT 8 FIRST"
            } else if (shootingForEight) {
                if (first != 8) foulReason = "MISS 8-BALL"
            } else if (first !in ballIdsForGroup(myGroup)) {
                foulReason = "WRONG BALL FIRST"
            }
        }

        // Instant 8-ball outcomes
        if (eightOff) {
            return state.copy(
                winner = opp,
                lastCall = "8 OFF TABLE · $opp WINS",
                lastFoul = true,
                isBreak = false,
                ballInHand = false,
                shotCount = state.shotCount + 1,
            ) to respotCueIfGone(finalBalls, kitchenOnly = false)
        }
        if (eightPotted) {
            val legalWin = shootingForEight && foulReason == null && !state.isBreak
            val winner = if (legalWin) shooter else opp
            val call = when {
                legalWin -> "$shooter POTS 8 · WINS"
                foulReason != null -> "FOUL ON 8 · $opp WINS"
                else -> "EARLY 8 · $opp WINS"
            }
            return state.copy(
                winner = winner,
                lastCall = call,
                lastFoul = !legalWin,
                isBreak = false,
                ballInHand = false,
                shotCount = state.shotCount + 1,
            ) to respotCueIfGone(finalBalls, kitchenOnly = false)
        }

        // Assign groups on first legal object pot after the break (or on a non-break open pot)
        var assignedNote: String? = null
        val objPotted = pocketed.filter { it in 1..15 && it != 8 }
        if (myGroup == Group.OPEN && foulReason == null && objPotted.isNotEmpty() && !state.isBreak) {
            val firstPot = objPotted.first()
            val shooterGroup = if (firstPot in 1..7) Group.SOLIDS else Group.STRIPES
            val oppGroup = if (shooterGroup == Group.SOLIDS) Group.STRIPES else Group.SOLIDS
            groups = mapOf(shooter to shooterGroup, opp to oppGroup)
            assignedNote = "$shooter → ${shooterGroup.label}"
        }

        val updatedMyGroup = groups[shooter] ?: Group.OPEN
        val keptTurn = foulReason == null && objPotted.any {
            if (updatedMyGroup == Group.OPEN) true else it in ballIdsForGroup(updatedMyGroup)
        }

        val nextTurn = if (keptTurn) state.turnIdx else oppIdx
        val nextPlayer = state.players[nextTurn]
        val kitchen = scratch && state.isBreak
        val nextBalls = respotCueIfGone(finalBalls, kitchenOnly = kitchen)

        val hopMm = ((result.maxCueHeight - Pool3D.BALL_R) * 1000.0).toInt()
        val notes = buildList {
            if (hopMm >= 12) add("HOP ${hopMm}MM")
            if (result.clearedIds.isNotEmpty()) add("CLEARED #${result.clearedIds.sorted().joinToString(",")}")
            when {
                foulReason != null -> add("$foulReason · BALL IN HAND ($nextPlayer)")
                assignedNote != null -> add(assignedNote)
                keptTurn -> add("$shooter CONTINUES")
                else -> add("$nextPlayer TO SHOOT")
            }
        }

        return state.copy(
            turnIdx = nextTurn,
            groups = groups,
            isBreak = false,
            ballInHand = foulReason != null,
            kitchenOnly = kitchen,
            lastCall = notes.joinToString(" · "),
            lastFoul = foulReason != null,
            shotCount = state.shotCount + 1,
        ) to nextBalls
    }

    private fun evalCutthroat(
        state: MatchState,
        result: Pool3D.ShotResult,
    ): Pair<MatchState, List<Pool3D.Ball>> {
        val shooter = state.currentPlayer
        val finalBalls = result.finalBalls
        val pocketed = result.events.filterIsInstance<Pool3D.ShotEvent.Pocketed>().map { it.ballId }.distinct()
        val offTable = result.events.filterIsInstance<Pool3D.ShotEvent.OffTable>().map { it.ballId }.distinct()
        val scratch = 0 in pocketed || 0 in offTable

        var foulReason: String? = null
        if (scratch) foulReason = if (0 in offTable) "CUE OFF TABLE" else "SCRATCH"
        else if (offTable.any { it != 0 }) foulReason = "BALL OFF TABLE"
        else if (result.firstHitId == null) foulReason = "NO BALL HIT"

        val objPotted = pocketed.filter { it in 1..15 }
        val alive = state.players.filter { p ->
            remainingForPlayer(state, finalBalls, p) > 0
        }

        if (alive.size == 1) {
            val w = alive.first()
            return state.copy(
                winner = w,
                lastCall = "$w STANDS ALONE · WINS",
                lastFoul = false,
                isBreak = false,
                ballInHand = false,
                shotCount = state.shotCount + 1,
            ) to respotCueIfGone(finalBalls, kitchenOnly = false)
        }

        val keptTurn = foulReason == null && objPotted.isNotEmpty()
        var nextTurn = state.turnIdx
        if (!keptTurn || state.players[nextTurn] !in alive) {
            for (step in 1..state.players.size) {
                val cand = (state.turnIdx + step) % state.players.size
                if (state.players[cand] in alive) {
                    nextTurn = cand
                    break
                }
            }
        }
        val nextPlayer = state.players[nextTurn]
        val kitchen = scratch && state.isBreak
        val hopMm = ((result.maxCueHeight - Pool3D.BALL_R) * 1000.0).toInt()
        val notes = buildList {
            if (hopMm >= 12) add("HOP ${hopMm}MM")
            if (result.clearedIds.isNotEmpty()) add("CLEARED #${result.clearedIds.sorted().joinToString(",")}")
            when {
                foulReason != null -> add("$foulReason · BALL IN HAND ($nextPlayer)")
                keptTurn -> add("$shooter CONTINUES")
                else -> add("$nextPlayer TO SHOOT")
            }
        }

        return state.copy(
            turnIdx = nextTurn,
            isBreak = false,
            ballInHand = foulReason != null,
            kitchenOnly = kitchen,
            lastCall = notes.joinToString(" · "),
            lastFoul = foulReason != null,
            shotCount = state.shotCount + 1,
        ) to respotCueIfGone(finalBalls, kitchenOnly = kitchen)
    }

    private fun respotCueIfGone(balls: List<Pool3D.Ball>, kitchenOnly: Boolean): List<Pool3D.Ball> {
        val cue = balls.firstOrNull { it.id == 0 } ?: return balls
        if (cue.status == Pool3D.BallStatus.ON_TABLE) return balls
        val (sx, sy) = findLegalCueSpot(balls, kitchenOnly)
        return balls.map { if (it.id == 0) Pool3D.Ball(0, sx, sy) else it }
    }
}
