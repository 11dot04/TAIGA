package app.taiga

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.util.Locale

enum class MemberOutcome { WIN, DRAW, LOSS }

data class MemberFormResult(
    val gameName: String,
    val date: LocalDate,
    val outcome: MemberOutcome,
)

data class MemberGameMetric(
    val gameKey: String,
    val gameName: String,
    val appearances: Int,
    val decisiveResults: Int,
    val wins: Int,
    val draws: Int,
    val losses: Int,
    val resultRate: Float?,
)

data class MemberIntelligence(
    val appearances: Int,
    val decisiveResults: Int,
    val wins: Int,
    val draws: Int,
    val losses: Int,
    val gamesTracked: Int,
    val resultRate: Float?,
    val strongestGame: MemberGameMetric?,
    val games: List<MemberGameMetric>,
    /** Last five decisive results that have a real ISO date; undated archive rows are excluded. */
    val recentDatedForm: List<MemberFormResult>,
)

/**
 * The member dossier combines the built-in Ludo/Pool archives with directly logged matches from
 * other games. It deliberately does not synthesize participation in games whose old records do
 * not identify every participant.
 */
fun memberArchive(context: Context, matches: List<LoggedMatch>): List<LoggedMatch> {
    val builtInAndLogged = listOf("ludo", "pool").flatMap { game -> record(context, game, matches) }
    val otherLogged = matches.filter { it.game !in setOf("ludo", "pool") && it.source != RECORD }
    return (builtInAndLogged + otherLogged)
        .filter { it.game in GAME_META }
        .distinctBy { it.game to it.id }
}

private fun memberParticipants(match: LoggedMatch): Set<String> {
    val winners = match.winner.split('&', ',').map { it.trim() }
    return (match.scores.keys + match.order + winners).filter { it in ORDER }.toSet()
}

private fun memberOutcome(name: String, match: LoggedMatch): MemberOutcome? {
    val winners = winnersOf(match).toSet()
    if (winners.isEmpty()) return null
    return when {
        name !in winners -> MemberOutcome.LOSS
        winners.size > 1 -> MemberOutcome.DRAW
        else -> MemberOutcome.WIN
    }
}

private fun resultRate(wins: Int, draws: Int, losses: Int): Float? {
    val total = wins + draws + losses
    return if (total == 0) null else (wins + draws * 0.5f) / total
}

/** Pure analysis over existing match records; safe to unit-test without Android or Firebase. */
fun analyzeMember(name: String, history: List<LoggedMatch>): MemberIntelligence {
    require(name in ORDER) { "Unknown TAIGA member: $name" }
    val entries = history.filter { name in memberParticipants(it) }
    val outcomes = entries.mapNotNull { match -> memberOutcome(name, match)?.let { match to it } }
    val wins = outcomes.count { it.second == MemberOutcome.WIN }
    val draws = outcomes.count { it.second == MemberOutcome.DRAW }
    val losses = outcomes.count { it.second == MemberOutcome.LOSS }

    val games = entries.groupBy { it.game }.map { (key, rows) ->
        val gameOutcomes = rows.mapNotNull { memberOutcome(name, it) }
        val gameWins = gameOutcomes.count { it == MemberOutcome.WIN }
        val gameDraws = gameOutcomes.count { it == MemberOutcome.DRAW }
        val gameLosses = gameOutcomes.count { it == MemberOutcome.LOSS }
        MemberGameMetric(
            gameKey = key,
            gameName = GAME_META[key]?.name ?: key.uppercase(Locale.US),
            appearances = rows.size,
            decisiveResults = gameOutcomes.size,
            wins = gameWins,
            draws = gameDraws,
            losses = gameLosses,
            resultRate = resultRate(gameWins, gameDraws, gameLosses),
        )
    }.sortedWith(compareByDescending<MemberGameMetric> { it.appearances }.thenBy { it.gameName })

    val strongest = games.filter { it.decisiveResults >= 2 && it.resultRate != null }
        .maxWithOrNull(compareBy<MemberGameMetric> { it.resultRate ?: -1f }
            .thenBy { it.decisiveResults }
            .thenBy { it.appearances })

    val recent = outcomes.mapNotNull { (match, outcome) ->
        val date = runCatching { LocalDate.parse(match.date) }.getOrNull() ?: return@mapNotNull null
        MemberFormResult(GAME_META[match.game]?.name ?: match.game.uppercase(Locale.US), date, outcome)
    }.sortedBy { it.date }.takeLast(5)

    val decisive = outcomes.size
    return MemberIntelligence(
        appearances = entries.size,
        decisiveResults = decisive,
        wins = wins,
        draws = draws,
        losses = losses,
        gamesTracked = entries.map { it.game }.distinct().size,
        resultRate = resultRate(wins, draws, losses),
        strongestGame = strongest,
        games = games,
        recentDatedForm = recent,
    )
}

@Composable
fun MemberIntelligencePanel(report: MemberIntelligence) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
        if (report.appearances == 0) {
            BasicText(
                "There is not enough attributed match history to build this dossier yet.",
                style = sans(400, 14.sp, Paper.copy(alpha = 0.7f), line = 20.sp),
            )
        } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            IntelligenceMetric("ENTRIES", report.appearances.toString(), Modifier.weight(1f))
            IntelligenceMetric("RESULT RATE", report.resultRate?.let { percent(it) } ?: "—", Modifier.weight(1f))
            IntelligenceMetric("GAMES", report.gamesTracked.toString(), Modifier.weight(1f))
        }
        Spacer(Modifier.height(18.dp))

        report.strongestGame?.let { best ->
            Label("STRONGEST RECORDED DISCIPLINE", Orange)
            Spacer(Modifier.height(5.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                BasicText(best.gameName, Modifier.weight(1f), style = sans(800, 24.sp, Paper, tracking = (-0.7).sp))
                BasicText(percent(best.resultRate ?: 0f), style = sans(300, 38.sp, Orange, tracking = (-1.5).sp))
            }
            BasicText(
                "${best.wins} wins · ${best.draws} draws · ${best.losses} losses · ${best.decisiveResults} decisive results",
                style = sans(400, 12.sp, Paper.copy(alpha = 0.62f)),
            )
            Spacer(Modifier.height(18.dp))
        }

        Label("BY GAME", Paper.copy(alpha = 0.62f))
        Spacer(Modifier.height(7.dp))
        report.games.forEach { game ->
            Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        BasicText(game.gameName.uppercase(Locale.US), style = sans(700, 12.sp, Paper, tracking = 0.6.sp))
                        BasicText(
                            "${game.appearances} appearances · ${game.decisiveResults} results",
                            style = sans(400, 11.sp, Paper.copy(alpha = 0.55f)),
                        )
                    }
                    BasicText(game.resultRate?.let { percent(it) } ?: "NO RESULT", style = geo(700, 10.sp, if (game.resultRate != null) Orange else Dim, tracking = 0.6.sp))
                }
                if (game.resultRate != null) {
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.fillMaxWidth().height(4.dp).background(Paper.copy(alpha = 0.14f))) {
                        Box(Modifier.fillMaxWidth(game.resultRate.coerceIn(0f, 1f)).height(4.dp).background(Orange))
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Label("RECENT DATED FORM", Paper.copy(alpha = 0.62f))
        Spacer(Modifier.height(8.dp))
        if (report.recentDatedForm.isEmpty()) {
            BasicText("The archive has no dated decisive results for a recent-form trace yet.", style = sans(400, 12.sp, Paper.copy(alpha = 0.55f), line = 17.sp))
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                report.recentDatedForm.forEach { item ->
                    val letter = when (item.outcome) {
                        MemberOutcome.WIN -> "W"
                        MemberOutcome.DRAW -> "D"
                        MemberOutcome.LOSS -> "L"
                    }
                    val ink = when (item.outcome) {
                        MemberOutcome.WIN -> Black
                        MemberOutcome.DRAW -> Black
                        MemberOutcome.LOSS -> Paper
                    }
                    val fill = when (item.outcome) {
                        MemberOutcome.WIN -> Orange
                        MemberOutcome.DRAW -> Paper.copy(alpha = 0.72f)
                        MemberOutcome.LOSS -> Paper.copy(alpha = 0.12f)
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.fillMaxWidth().height(34.dp).background(fill), contentAlignment = Alignment.Center) {
                            BasicText(letter, style = sans(800, 13.sp, ink))
                        }
                        Spacer(Modifier.height(4.dp))
                        BasicText(
                            "${item.date.dayOfMonth} ${item.date.month.getDisplayName(java.time.format.TextStyle.SHORT, Locale.UK)}",
                            style = geo(600, 8.sp, Paper.copy(alpha = 0.6f)),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        BasicText(
            "Result rate is normalized across recorded outcomes: win = 1, draw = 0.5, loss = 0. Raw scores remain game-specific. Recent form includes only records with a valid date.",
            style = sans(400, 10.sp, Paper.copy(alpha = 0.46f), line = 15.sp),
        )
        }
    }
}

@Composable
private fun IntelligenceMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.background(Paper).padding(horizontal = 9.dp, vertical = 11.dp)) {
        BasicText(label, style = geo(700, 8.sp, Black.copy(alpha = 0.62f), tracking = 0.55.sp), maxLines = 1)
        Spacer(Modifier.height(4.dp))
        BasicText(value, style = sans(800, 24.sp, Black, tracking = (-0.8).sp))
    }
}

private fun percent(value: Float): String = "${(value * 100f).toInt()}%"
