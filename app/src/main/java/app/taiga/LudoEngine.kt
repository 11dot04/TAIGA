package app.taiga

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.Base64

/** Immutable rules for the first TAIGA pass-and-play Ludo ruleset. */
data class LudoRules(
    val id: String,
    val turnOrder: List<String>,
    val startIndexByPlayer: Map<String, Int>,
    val safeTrackIndices: Set<Int>,
    val trackSize: Int = 52,
    /** Shared cells one token walks: all but the cell just before its own start, which is where its home lane turns off. */
    val lapSize: Int = trackSize - 1,
    val homeLaneSize: Int = 6,
    val tokenCount: Int = 4,
    val consecutiveSixesToForfeit: Int = 3,
) {
    companion object {
        /**
         * Path indices 0, 13, 26, 39 are ARYR, NIKK, ARYK, AYUR starts. Stars are
         * eight cells after each start: 8, 21, 34, 47. Start and star cells are safe.
         * Same-colour tokens may stack. Opponents may share safe cells; landing on one
         * opponent on an unsafe cell captures it, while landing on an unsafe enemy stack
         * is illegal. Tokens may pass over a stack; safe cells never capture or block.
         * The six home-lane cells are private; the sixth is the finish. A six grants a
         * bonus roll, including when no token can move. Capture also grants one bonus
         * roll; getting both in one move still grants only one. Three sixes forfeit.
         */
        val STANDARD = LudoRules(
            id = "taiga-standard-v1",
            turnOrder = listOf("ARYR", "NIKK", "ARYK", "AYUR"),
            startIndexByPlayer = mapOf("ARYR" to 0, "NIKK" to 13, "ARYK" to 26, "AYUR" to 39),
            safeTrackIndices = setOf(0, 8, 13, 21, 26, 34, 39, 47),
        )

        /** The same board and rules for fewer than four seated players, in the usual turn order. Their ruleset id says who plays. */
        fun forPlayers(ids: List<String>): LudoRules {
            val seated = STANDARD.turnOrder.filter { it in ids }
            return if (seated.size >= STANDARD.turnOrder.size || seated.size < 2) STANDARD
            else STANDARD.copy(id = STANDARD.id + ":" + seated.joinToString("."), turnOrder = seated)
        }

        /** The rules a state was started under. */
        fun byId(id: String): LudoRules =
            if (id.startsWith(STANDARD.id + ":")) forPlayers(id.substringAfter(':').split('.')) else STANDARD
    }
}

sealed interface TokenPosition {
    data object Yard : TokenPosition
    /** Progress 0 is the player's start cell; progress 50 is the last shared cell, the one beside the home lane. */
    data class Track(val progress: Int) : TokenPosition
    /** Progress 1..5; the sixth step changes the token to [Finished]. */
    data class Home(val progress: Int) : TokenPosition
    data object Finished : TokenPosition
}

data class LudoToken(val id: String, val position: TokenPosition = TokenPosition.Yard)
data class LudoPlayer(val id: String, val tokens: List<LudoToken>)

enum class LudoPhase { AWAIT_ROLL, AWAIT_MOVE, COMPLETE }

data class LudoState(
    val schemaVersion: Int = LudoState.CURRENT_SCHEMA,
    val rulesetId: String = LudoRules.STANDARD.id,
    val players: List<LudoPlayer>,
    val currentPlayerId: String,
    val phase: LudoPhase = LudoPhase.AWAIT_ROLL,
    val die: Int? = null,
    val consecutiveSixes: Int = 0,
    val placements: List<String> = emptyList(),
    val revision: Long = 0,
    val lastCommandId: String = "",
) {
    companion object { const val CURRENT_SCHEMA = 1 }
    fun player(id: String) = players.firstOrNull { it.id == id }
}

sealed interface LudoCommand {
    val playerId: String
    val commandId: String
    val expectedRevision: Long

    data class Roll(
        override val playerId: String,
        val value: Int,
        override val commandId: String,
        override val expectedRevision: Long,
    ) : LudoCommand

    data class MoveToken(
        override val playerId: String,
        val tokenId: String,
        override val commandId: String,
        override val expectedRevision: Long,
    ) : LudoCommand
}

sealed interface LudoEvent {
    data class DieRolled(val playerId: String, val value: Int) : LudoEvent
    data class TokenEntered(val playerId: String, val tokenId: String) : LudoEvent
    data class TokenMoved(val playerId: String, val tokenId: String, val from: TokenPosition, val to: TokenPosition) : LudoEvent
    data class TokenCaptured(val byPlayerId: String, val tokenId: String, val ownerId: String) : LudoEvent
    data class TokenFinished(val playerId: String, val tokenId: String) : LudoEvent
    data class PlayerPlaced(val playerId: String, val place: Int) : LudoEvent
    data class TurnPassed(val fromPlayerId: String, val toPlayerId: String, val reason: String) : LudoEvent
    data class NoLegalMove(val playerId: String, val die: Int) : LudoEvent
    data class SixesForfeit(val playerId: String) : LudoEvent
    data class GameCompleted(val placements: List<String>) : LudoEvent
}

enum class LudoRejection {
    INVALID_STATE, INVALID_COMMAND, DUPLICATE_COMMAND, STALE_STATE, WRONG_PLAYER,
    WRONG_PHASE, INVALID_DIE, ILLEGAL_MOVE,
}

sealed interface LudoTransition {
    data class Accepted(val state: LudoState, val events: List<LudoEvent>) : LudoTransition
    data class Rejected(val reason: LudoRejection) : LudoTransition
}

object LudoEngine {
    fun newGame(rules: LudoRules = LudoRules.STANDARD): LudoState = LudoState(
        rulesetId = rules.id,
        players = rules.turnOrder.map { id -> LudoPlayer(id, (1..rules.tokenCount).map { LudoToken("$id-$it") }) },
        currentPlayerId = rules.turnOrder.first(),
    )

    fun legalMoves(state: LudoState, rules: LudoRules = LudoRules.byId(state.rulesetId)): Set<String> {
        if (state.phase != LudoPhase.AWAIT_MOVE || state.die == null) return emptySet()
        val player = state.player(state.currentPlayerId) ?: return emptySet()
        return player.tokens.filter { token -> destination(player.id, token.position, state.die, rules) != null }
            .filter { token -> !blockedByEnemyStack(state, player.id, token.position, state.die, rules) }
            .map { it.id }.toSet()
    }

    fun apply(state: LudoState, command: LudoCommand, rules: LudoRules = LudoRules.byId(state.rulesetId)): LudoTransition {
        if (!isValid(state, rules)) return LudoTransition.Rejected(LudoRejection.INVALID_STATE)
        if (command.commandId.isBlank() || command.expectedRevision < 0) return LudoTransition.Rejected(LudoRejection.INVALID_COMMAND)
        if (command.commandId == state.lastCommandId) return LudoTransition.Rejected(LudoRejection.DUPLICATE_COMMAND)
        if (command.expectedRevision != state.revision) return LudoTransition.Rejected(LudoRejection.STALE_STATE)
        if (command.playerId != state.currentPlayerId) return LudoTransition.Rejected(LudoRejection.WRONG_PLAYER)
        if (state.phase == LudoPhase.COMPLETE) return LudoTransition.Rejected(LudoRejection.WRONG_PHASE)

        return when (command) {
            is LudoCommand.Roll -> roll(state, command, rules)
            is LudoCommand.MoveToken -> move(state, command, rules)
        }
    }

    fun isValid(state: LudoState, rules: LudoRules = LudoRules.byId(state.rulesetId)): Boolean {
        if (state.schemaVersion != LudoState.CURRENT_SCHEMA || state.rulesetId != rules.id) return false
        if (state.revision < 0 || state.consecutiveSixes !in 0 until rules.consecutiveSixesToForfeit) return false
        if (state.currentPlayerId !in rules.turnOrder) return false
        if (state.players.map { it.id }.toSet() != rules.turnOrder.toSet() || state.players.size != rules.turnOrder.size) return false
        if (state.players.any { p -> p.tokens.size != rules.tokenCount || p.tokens.map { it.id }.toSet() != (1..rules.tokenCount).map { "${p.id}-$it" }.toSet() }) return false
        if (state.players.any { p -> p.tokens.any { token ->
                when (val pos = token.position) {
                    TokenPosition.Yard, TokenPosition.Finished -> false
                    is TokenPosition.Track -> pos.progress !in 0 until rules.lapSize
                    is TokenPosition.Home -> pos.progress !in 1 until rules.homeLaneSize
                }
            } }) return false
        if (state.placements.distinct().size != state.placements.size || state.placements.any { it !in rules.turnOrder }) return false
        if (state.placements.any { id -> state.player(id)?.tokens?.all { it.position == TokenPosition.Finished } != true }) return false
        if (state.players.any { p -> p.id !in state.placements && p.tokens.all { it.position == TokenPosition.Finished } }) return false
        if (state.phase == LudoPhase.COMPLETE) return state.placements.size == rules.turnOrder.size && state.die == null
        if (state.placements.size == rules.turnOrder.size || state.currentPlayerId in state.placements) return false
        return when (state.phase) {
            LudoPhase.AWAIT_ROLL -> state.die == null && state.consecutiveSixes < rules.consecutiveSixesToForfeit
            LudoPhase.AWAIT_MOVE -> state.die?.let { it in 1..6 } == true &&
                state.consecutiveSixes < rules.consecutiveSixesToForfeit && legalMovesUnchecked(state, rules).isNotEmpty()
            LudoPhase.COMPLETE -> false
        }
    }

    private fun legalMovesUnchecked(state: LudoState, rules: LudoRules): Set<String> {
        val player = state.player(state.currentPlayerId) ?: return emptySet()
        val die = state.die ?: return emptySet()
        return player.tokens.filter { destination(player.id, it.position, die, rules) != null }
            .filterNot { blockedByEnemyStack(state, player.id, it.position, die, rules) }.map { it.id }.toSet()
    }

    private fun roll(state: LudoState, command: LudoCommand.Roll, rules: LudoRules): LudoTransition {
        if (state.phase != LudoPhase.AWAIT_ROLL) return LudoTransition.Rejected(LudoRejection.WRONG_PHASE)
        if (command.value !in 1..6) return LudoTransition.Rejected(LudoRejection.INVALID_DIE)
        val events = mutableListOf<LudoEvent>(LudoEvent.DieRolled(command.playerId, command.value))
        val sixes = if (command.value == 6) state.consecutiveSixes + 1 else 0
        if (sixes >= rules.consecutiveSixesToForfeit) {
            val next = nextPlayer(state.currentPlayerId, state.placements, rules)
            events += LudoEvent.SixesForfeit(command.playerId)
            events += LudoEvent.TurnPassed(command.playerId, next, "three sixes")
            return accepted(state.copy(currentPlayerId = next, phase = LudoPhase.AWAIT_ROLL, die = null, consecutiveSixes = 0,
                revision = state.revision + 1, lastCommandId = command.commandId), events)
        }
        val rolled = state.copy(phase = LudoPhase.AWAIT_MOVE, die = command.value, consecutiveSixes = sixes,
            revision = state.revision + 1, lastCommandId = command.commandId)
        if (legalMovesUnchecked(rolled, rules).isNotEmpty()) return accepted(rolled, events)
        events += LudoEvent.NoLegalMove(command.playerId, command.value)
        if (command.value == 6) return accepted(rolled.copy(phase = LudoPhase.AWAIT_ROLL, die = null), events)
        val next = nextPlayer(state.currentPlayerId, state.placements, rules)
        events += LudoEvent.TurnPassed(command.playerId, next, "no legal move")
        return accepted(rolled.copy(currentPlayerId = next, phase = LudoPhase.AWAIT_ROLL, die = null, consecutiveSixes = 0), events)
    }

    private fun move(state: LudoState, command: LudoCommand.MoveToken, rules: LudoRules): LudoTransition {
        if (state.phase != LudoPhase.AWAIT_MOVE) return LudoTransition.Rejected(LudoRejection.WRONG_PHASE)
        val player = state.player(command.playerId) ?: return LudoTransition.Rejected(LudoRejection.WRONG_PLAYER)
        if (command.tokenId !in legalMoves(state, rules)) return LudoTransition.Rejected(LudoRejection.ILLEGAL_MOVE)
        val token = player.tokens.first { it.id == command.tokenId }
        val die = state.die!!
        val to = destination(player.id, token.position, die, rules)!!
        var players = state.players.map { p -> if (p.id == player.id) p.copy(tokens = p.tokens.map { if (it.id == token.id) it.copy(position = to) else it }) else p }
        val events = mutableListOf<LudoEvent>()
        if (token.position == TokenPosition.Yard) events += LudoEvent.TokenEntered(player.id, token.id)
        events += LudoEvent.TokenMoved(player.id, token.id, token.position, to)
        if (to == TokenPosition.Finished) events += LudoEvent.TokenFinished(player.id, token.id)

        var captured = false
        val trackIndex = (to as? TokenPosition.Track)?.let { (rules.startIndexByPlayer.getValue(player.id) + it.progress) % rules.trackSize }
        if (trackIndex != null && trackIndex !in rules.safeTrackIndices) {
            val victim = players.asSequence().filter { it.id != player.id }.flatMap { p -> p.tokens.asSequence().filter { t ->
                val pos = t.position as? TokenPosition.Track
                pos != null && (rules.startIndexByPlayer.getValue(p.id) + pos.progress) % rules.trackSize == trackIndex
            }.map { p.id to it } }.toList()
            if (victim.size == 1) {
                val (owner, target) = victim.single()
                players = players.map { p -> if (p.id == owner) p.copy(tokens = p.tokens.map { if (it.id == target.id) it.copy(position = TokenPosition.Yard) else it }) else p }
                events += LudoEvent.TokenCaptured(player.id, target.id, owner)
                captured = true
            }
        }

        var placements = state.placements
        if (players.first { it.id == player.id }.tokens.all { it.position == TokenPosition.Finished }) {
            placements = placements + player.id
            events += LudoEvent.PlayerPlaced(player.id, placements.size)
        }
        if (placements.size == rules.turnOrder.size) {
            events += LudoEvent.GameCompleted(placements)
            return accepted(state.copy(players = players, placements = placements, phase = LudoPhase.COMPLETE, die = null,
                consecutiveSixes = 0, revision = state.revision + 1, lastCommandId = command.commandId), events)
        }
        val getsBonus = player.id !in placements && (die == 6 || captured || to == TokenPosition.Finished)
        if (getsBonus) return accepted(state.copy(players = players, phase = LudoPhase.AWAIT_ROLL, die = null,
            revision = state.revision + 1, lastCommandId = command.commandId), events)
        val next = nextPlayer(player.id, placements, rules)
        events += LudoEvent.TurnPassed(player.id, next, if (player.id in placements) "player placed" else "turn complete")
        return accepted(state.copy(players = players, currentPlayerId = next, phase = LudoPhase.AWAIT_ROLL, die = null,
            consecutiveSixes = 0, placements = placements, revision = state.revision + 1, lastCommandId = command.commandId), events)
    }

    private fun destination(playerId: String, position: TokenPosition, die: Int, rules: LudoRules): TokenPosition? = when (position) {
        TokenPosition.Yard -> if (die == 6) TokenPosition.Track(0) else null
        TokenPosition.Finished -> null
        is TokenPosition.Track -> {
            val progress = position.progress + die
            when {
                progress < rules.lapSize -> TokenPosition.Track(progress)
                progress < rules.lapSize + rules.homeLaneSize - 1 -> TokenPosition.Home(progress - rules.lapSize + 1)
                progress == rules.lapSize + rules.homeLaneSize - 1 -> TokenPosition.Finished
                else -> null
            }
        }
        is TokenPosition.Home -> {
            val progress = position.progress + die
            when {
                progress < rules.homeLaneSize -> TokenPosition.Home(progress)
                progress == rules.homeLaneSize -> TokenPosition.Finished
                else -> null
            }
        }
    }

    private fun blockedByEnemyStack(state: LudoState, playerId: String, position: TokenPosition, die: Int, rules: LudoRules): Boolean {
        val target = destination(playerId, position, die, rules) as? TokenPosition.Track ?: return false
        val index = (rules.startIndexByPlayer.getValue(playerId) + target.progress) % rules.trackSize
        if (index in rules.safeTrackIndices) return false
        val enemies = state.players.filter { it.id != playerId }.sumOf { p -> p.tokens.count { t ->
            val track = t.position as? TokenPosition.Track
            track != null && (rules.startIndexByPlayer.getValue(p.id) + track.progress) % rules.trackSize == index
        } }
        return enemies > 1
    }

    private fun nextPlayer(current: String, placements: List<String>, rules: LudoRules): String {
        val start = rules.turnOrder.indexOf(current)
        for (step in 1..rules.turnOrder.size) {
            val candidate = rules.turnOrder[(start + step) % rules.turnOrder.size]
            if (candidate !in placements) return candidate
        }
        return current
    }

    private fun accepted(state: LudoState, events: List<LudoEvent>) = LudoTransition.Accepted(state, events)
}

/** Canonical 15×15 board geometry. Movement rules refer to indices, never pixel positions. */
object BoardLayout {
    data class Cell(val row: Int, val col: Int)

    /**
     * The 52 shared cells, in order from ARYR's start. Each step is one cell along an arm or a diagonal step
     * round a corner of the centre; none is in the centre 3x3, which belongs to the home lanes. Starts fall
     * on (6,1), (1,8), (8,13), (13,6) and the stars on (2,6), (6,12), (12,8), (8,2), as on a printed board.
     */
    val track: List<Cell> = listOf(
        Cell(6,1),Cell(6,2),Cell(6,3),Cell(6,4),Cell(6,5),Cell(5,6),Cell(4,6),Cell(3,6),Cell(2,6),Cell(1,6),Cell(0,6),Cell(0,7),Cell(0,8),
        Cell(1,8),Cell(2,8),Cell(3,8),Cell(4,8),Cell(5,8),Cell(6,9),Cell(6,10),Cell(6,11),Cell(6,12),Cell(6,13),Cell(6,14),Cell(7,14),Cell(8,14),
        Cell(8,13),Cell(8,12),Cell(8,11),Cell(8,10),Cell(8,9),Cell(9,8),Cell(10,8),Cell(11,8),Cell(12,8),Cell(13,8),Cell(14,8),Cell(14,7),Cell(14,6),
        Cell(13,6),Cell(12,6),Cell(11,6),Cell(10,6),Cell(9,6),Cell(8,5),Cell(8,4),Cell(8,3),Cell(8,2),Cell(8,1),Cell(8,0),Cell(7,0),Cell(6,0),
    )

    fun homeLane(playerId: String, rules: LudoRules = LudoRules.STANDARD): List<Cell> {
        val index = rules.startIndexByPlayer[playerId] ?: return emptyList()
        val base = (1..6).map { Cell(7, it) }
        return base.map { cell ->
            var row = cell.row
            var col = cell.col
            repeat(index / 13) { val old = row; row = col; col = 14 - old }
            Cell(row, col)
        }
    }

    fun yardCells(playerId: String, rules: LudoRules = LudoRules.STANDARD): List<Cell> {
        val start = rules.startIndexByPlayer[playerId] ?: return emptyList()
        val base = listOf(Cell(1,1), Cell(1,4), Cell(4,1), Cell(4,4))
        return base.map { cell ->
            var row = cell.row; var col = cell.col
            repeat(start / 13) { val old = row; row = col; col = 14 - old }
            Cell(row, col)
        }
    }
}

/** Versioned, bounded binary snapshot encoded as Base64 for SharedPreferences. */
object LudoStateCodec {
    private const val MAGIC = 0x544C5544
    private const val MAX_BYTES = 16_384

    fun encode(state: LudoState): String {
        require(LudoEngine.isValid(state))
        val bytes = ByteArrayOutputStream().use { buffer ->
            DataOutputStream(buffer).use { out ->
                out.writeInt(MAGIC); out.writeInt(state.schemaVersion); out.writeUTF(state.rulesetId)
                out.writeInt(state.players.size)
                state.players.forEach { p ->
                    out.writeUTF(p.id); out.writeInt(p.tokens.size)
                    p.tokens.forEach { t ->
                        out.writeUTF(t.id)
                        when (val pos = t.position) {
                            TokenPosition.Yard -> out.writeByte(0)
                            is TokenPosition.Track -> { out.writeByte(1); out.writeInt(pos.progress) }
                            is TokenPosition.Home -> { out.writeByte(2); out.writeInt(pos.progress) }
                            TokenPosition.Finished -> out.writeByte(3)
                        }
                    }
                }
                out.writeUTF(state.currentPlayerId); out.writeInt(state.phase.ordinal); out.writeInt(state.die ?: 0)
                out.writeInt(state.consecutiveSixes); out.writeInt(state.placements.size); state.placements.forEach(out::writeUTF)
                out.writeLong(state.revision); out.writeUTF(state.lastCommandId)
            }
            buffer.toByteArray()
        }
        return Base64.getEncoder().encodeToString(bytes)
    }

    fun decode(encoded: String): LudoState? = runCatching {
        require(encoded.length <= MAX_BYTES * 2)
        val bytes = Base64.getDecoder().decode(encoded)
        require(bytes.size <= MAX_BYTES)
        val state = DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            require(input.readInt() == MAGIC)
            val schema = input.readInt(); val ruleset = input.readUTF()
            val playerCount = input.readInt().also { require(it in 1..4) }
            val players = (0 until playerCount).map {
                val id = input.readUTF(); val count = input.readInt().also { n -> require(n in 1..4) }
                LudoPlayer(id, (0 until count).map {
                    val tokenId = input.readUTF()
                    val position = when (input.readUnsignedByte()) {
                        0 -> TokenPosition.Yard
                        1 -> TokenPosition.Track(input.readInt())
                        2 -> TokenPosition.Home(input.readInt())
                        3 -> TokenPosition.Finished
                        else -> error("unknown token position")
                    }
                    LudoToken(tokenId, position)
                })
            }
            val current = input.readUTF(); val phase = LudoPhase.entries.getOrNull(input.readInt()) ?: error("unknown phase")
            val die = input.readInt().let { if (it == 0) null else it }
            val sixes = input.readInt(); val placementsCount = input.readInt().also { require(it in 0..4) }
            val placements = (0 until placementsCount).map { input.readUTF() }
            val revision = input.readLong(); val command = input.readUTF()
            require(input.available() == 0)
            LudoState(schema, ruleset, players, current, phase, die, sixes, placements, revision, command)
        }
        require(LudoEngine.isValid(state))
        state
    }.getOrNull()
}
