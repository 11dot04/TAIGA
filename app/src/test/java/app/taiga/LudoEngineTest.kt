package app.taiga

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LudoEngineTest {
    private val order = LudoRules.STANDARD.turnOrder
    private fun accepted(x: LudoTransition): LudoTransition.Accepted = x as LudoTransition.Accepted
    private fun rejected(x: LudoTransition, reason: LudoRejection) = assertEquals(reason, (x as LudoTransition.Rejected).reason)
    private fun roll(s: LudoState, value: Int, id: String = "r${s.revision}") = accepted(
        LudoEngine.apply(s, LudoCommand.Roll(s.currentPlayerId, value, id, s.revision)),
    )
    private fun move(s: LudoState, token: String, id: String = "m${s.revision}") = accepted(
        LudoEngine.apply(s, LudoCommand.MoveToken(s.currentPlayerId, token, id, s.revision)),
    )
    private fun state(
        positions: Map<String, TokenPosition> = emptyMap(),
        placements: List<String> = emptyList(),
        current: String = order.first(),
        phase: LudoPhase = LudoPhase.AWAIT_ROLL,
        die: Int? = null,
        sixes: Int = 0,
        revision: Long = 4,
    ): LudoState {
        val players = LudoEngine.newGame().players.map { p ->
            val tokens = p.tokens.mapIndexed { i, t ->
                val pos = if (p.id in placements) TokenPosition.Finished else positions["${p.id}-${i + 1}"] ?: TokenPosition.Yard
                t.copy(position = pos)
            }
            p.copy(tokens = tokens)
        }
        return LudoState(players = players, currentPlayerId = current, phase = phase, die = die,
            consecutiveSixes = sixes, placements = placements, revision = revision)
    }

    @Test fun initialStateHasFourStablePlayersAndSixteenYardTokens() {
        val s = LudoEngine.newGame()
        assertEquals(order, s.players.map { it.id })
        assertEquals(16, s.players.sumOf { it.tokens.size })
        assertTrue(s.players.flatMap { it.tokens }.all { it.position == TokenPosition.Yard })
        assertTrue(LudoEngine.isValid(s))

        val customRules = LudoRules.STANDARD.copy(id = "test-rules")
        val customState = LudoEngine.newGame(customRules)
        assertEquals("test-rules", customState.rulesetId)
        assertTrue(LudoEngine.isValid(customState, customRules))
    }

    @Test fun sixEntersYardTokenAndGrantsAnotherRoll() {
        val s = roll(LudoEngine.newGame(), 6).state
        assertEquals(setOf("ARYR-1", "ARYR-2", "ARYR-3", "ARYR-4"), LudoEngine.legalMoves(s))
        val moved = move(s, "ARYR-2").state
        assertEquals(TokenPosition.Track(0), moved.player("ARYR")!!.tokens[1].position)
        assertEquals("ARYR", moved.currentPlayerId)
        assertEquals(LudoPhase.AWAIT_ROLL, moved.phase)
    }

    @Test fun ordinaryMovementAndIllegalMovesAreValidated() {
        val s = state(mapOf("ARYR-1" to TokenPosition.Track(0)), phase = LudoPhase.AWAIT_MOVE, die = 3)
        assertEquals(setOf("ARYR-1"), LudoEngine.legalMoves(s))
        val moved = move(s, "ARYR-1").state
        assertEquals(TokenPosition.Track(3), moved.player("ARYR")!!.tokens.first().position)
        rejected(LudoEngine.apply(s, LudoCommand.MoveToken("ARYR", "ARYR-2", "bad", s.revision)), LudoRejection.ILLEGAL_MOVE)
    }

    @Test fun exactHomeEntryAndOvershoot() {
        val atGate = state(mapOf("ARYR-1" to TokenPosition.Track(50)), phase = LudoPhase.AWAIT_MOVE, die = 1)
        val home = move(atGate, "ARYR-1").state
        assertEquals(TokenPosition.Home(1), home.player("ARYR")!!.tokens.first().position)
        val exact = roll(state(mapOf("ARYR-1" to TokenPosition.Home(1))), 5).state
        assertTrue("ARYR-1" in LudoEngine.legalMoves(exact))
        assertEquals(TokenPosition.Finished, move(exact, "ARYR-1").state.player("ARYR")!!.tokens.first().position)
        val overshoot = state(mapOf(
            "ARYR-1" to TokenPosition.Home(4),
            "ARYR-2" to TokenPosition.Track(0),
        ), phase = LudoPhase.AWAIT_MOVE, die = 3)
        assertEquals(setOf("ARYR-2"), LudoEngine.legalMoves(overshoot))
        val passed = LudoEngine.apply(overshoot, LudoCommand.MoveToken("ARYR", "ARYR-1", "overshoot", overshoot.revision))
        rejected(passed, LudoRejection.ILLEGAL_MOVE)
    }

    @Test fun capturesOnUnsafeCellsAndCaptureGrantsBonus() {
        val s = state(mapOf("ARYR-1" to TokenPosition.Track(0), "NIKK-1" to TokenPosition.Track(40)), phase = LudoPhase.AWAIT_MOVE, die = 1)
        val result = move(s, "ARYR-1")
        assertEquals(TokenPosition.Yard, result.state.player("NIKK")!!.tokens.first().position)
        assertEquals("ARYR", result.state.currentPlayerId)
        assertTrue(result.events.any { it is LudoEvent.TokenCaptured })
    }

    @Test fun safeSquaresDoNotCapture() {
        val s = state(mapOf("ARYR-1" to TokenPosition.Track(7), "NIKK-1" to TokenPosition.Track(47)), phase = LudoPhase.AWAIT_MOVE, die = 1)
        val result = move(s, "ARYR-1")
        assertEquals(TokenPosition.Track(47), result.state.player("NIKK")!!.tokens.first().position)
        assertFalse(result.events.any { it is LudoEvent.TokenCaptured })
    }

    @Test fun nonSixPassesTurnAndNoLegalMoveIsHandled() {
        val s = roll(LudoEngine.newGame(), 2)
        assertEquals("NIKK", s.state.currentPlayerId)
        assertTrue(s.events.any { it is LudoEvent.NoLegalMove })
        val inPlay = roll(state(mapOf("ARYR-1" to TokenPosition.Track(0))), 2).state
        assertEquals("ARYR", inPlay.currentPlayerId)
        assertEquals(TokenPosition.Track(2), move(inPlay, "ARYR-1").state.player("ARYR")!!.tokens.first().position)
    }

    @Test fun sixWithNoLegalMovePassesTurn() {
        val positions = (1..4).associate { "ARYR-$it" to TokenPosition.Home(1) }
        val result = roll(state(positions), 6)
        assertEquals("NIKK", result.state.currentPlayerId)
        assertEquals(LudoPhase.AWAIT_ROLL, result.state.phase)
        assertEquals(0, result.state.consecutiveSixes)
        assertTrue(result.events.any { it is LudoEvent.NoLegalMove })
        assertTrue(result.events.any { it is LudoEvent.TurnPassed })
    }

    @Test fun capturesOneTokenFromUnsafeEnemyStack() {
        val s = state(
            mapOf(
                "ARYR-1" to TokenPosition.Track(0),
                "NIKK-1" to TokenPosition.Track(40),
                "NIKK-2" to TokenPosition.Track(40),
            ),
            phase = LudoPhase.AWAIT_MOVE,
            die = 1,
        )
        assertTrue("Landing on unsafe enemy stack should be legal", "ARYR-1" in LudoEngine.legalMoves(s))
        val result = move(s, "ARYR-1")
        val nikkPositions = result.state.player("NIKK")!!.tokens.take(2).map { it.position }
        assertEquals("Exactly one enemy token should be sent back to Yard", 1, nikkPositions.count { it == TokenPosition.Yard })
        assertEquals("ARYR", result.state.currentPlayerId)
        assertTrue(result.events.any { it is LudoEvent.TokenCaptured })
    }

    @Test fun threeConsecutiveSixesForfeitWithoutMovingThirdRoll() {
        var s = LudoEngine.newGame()
        repeat(2) { i ->
            s = roll(s, 6, "six$i").state
            s = move(s, "ARYR-${i + 1}", "enter$i").state
        }
        val before = s
        val third = roll(s, 6, "third")
        assertEquals("NIKK", third.state.currentPlayerId)
        assertEquals(TokenPosition.Yard, third.state.player("ARYR")!!.tokens[2].position)
        assertEquals(0, third.state.consecutiveSixes)
        assertTrue(third.events.any { it is LudoEvent.SixesForfeit })
        assertEquals(before.player("ARYR")!!.tokens[2].position, TokenPosition.Yard)
    }

    @Test fun turnRotationSkipsPlacedPlayers() {
        val s = state(placements = listOf("NIKK"), current = "ARYR", phase = LudoPhase.AWAIT_MOVE, die = 2,
            positions = mapOf("ARYR-1" to TokenPosition.Track(0)))
        assertEquals("ARYK", move(s, "ARYR-1").state.currentPlayerId)
    }

    @Test fun finalTokenCompletesPlayerAndFourthPlacementCompletesGame() {
        val s = state(placements = listOf("NIKK", "ARYK", "AYUR"), current = "ARYR",
            positions = mapOf(
                "ARYR-1" to TokenPosition.Track(50),
                "ARYR-2" to TokenPosition.Finished,
                "ARYR-3" to TokenPosition.Finished,
                "ARYR-4" to TokenPosition.Finished,
            ), phase = LudoPhase.AWAIT_MOVE, die = 6)
        val result = move(s, "ARYR-1")
        assertEquals(LudoPhase.COMPLETE, result.state.phase)
        assertEquals(listOf("NIKK", "ARYK", "AYUR", "ARYR"), result.state.placements)
        assertTrue(result.events.any { it is LudoEvent.GameCompleted })
        assertTrue(LudoEngine.isValid(result.state))
    }

    @Test fun rejectsWrongPlayerPhaseBadDieDuplicateAndStaleRevision() {
        val initial = LudoEngine.newGame()
        rejected(LudoEngine.apply(initial, LudoCommand.Roll("NIKK", 1, "wrong", 0)), LudoRejection.WRONG_PLAYER)
        rejected(LudoEngine.apply(initial, LudoCommand.Roll("ARYR", 0, "zero", 0)), LudoRejection.INVALID_DIE)
        val rolled = roll(initial, 6, "first")
        rejected(LudoEngine.apply(rolled.state, LudoCommand.Roll("ARYR", 6, "again", rolled.state.revision)), LudoRejection.WRONG_PHASE)
        rejected(LudoEngine.apply(rolled.state, LudoCommand.MoveToken("ARYR", "ARYR-1", "first", rolled.state.revision)), LudoRejection.DUPLICATE_COMMAND)
        rejected(LudoEngine.apply(rolled.state, LudoCommand.MoveToken("ARYR", "ARYR-1", "stale", 0)), LudoRejection.STALE_STATE)
    }

    @Test fun stateCodecRoundTripsAndRejectsCorruptOrIncompatibleData() {
        val state = move(roll(LudoEngine.newGame(), 6).state, "ARYR-1").state
        val encoded = LudoStateCodec.encode(state)
        assertEquals(state, LudoStateCodec.decode(encoded))
        assertNull(LudoStateCodec.decode("not-base64!"))
        val incompatible = state.copy(schemaVersion = 99)
        assertFalse(LudoEngine.isValid(incompatible))
        assertNotNull(LudoStateCodec.decode(encoded))
    }
}
