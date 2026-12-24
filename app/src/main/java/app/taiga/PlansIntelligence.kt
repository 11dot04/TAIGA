package app.taiga

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

data class AvailabilityRecommendation(
    val date: LocalDate,
    val freeMembers: List<String>,
    val submittedMembers: List<String>,
    val unsubmittedMembers: List<String>,
    val submittedButNotFree: List<String>,
)

data class QuietGameRecommendation(
    val gameKey: String,
    val gameName: String,
    val lastPlayed: LocalDate,
    val totalDatedSessions: Int,
    val sessionsLast30Days: Int,
    val daysSinceLastLog: Int,
)

/**
 * Finds the strongest marked overlap in the next [horizonDays]. A missing free-days document is
 * treated as unknown, not unavailable; submitted-but-unselected dates remain distinct.
 */
fun recommendAvailabilityDate(
    allFree: Map<String, Set<String>>,
    start: LocalDate,
    horizonDays: Int = 14,
): AvailabilityRecommendation? {
    require(horizonDays in 1..60) { "Availability horizon must be between 1 and 60 days." }
    val submitted = ORDER.filter { it in allFree }
    if (submitted.isEmpty()) return null

    return (0 until horizonDays).map { offset ->
        val date = start.plusDays(offset.toLong())
        val key = date.toString()
        val free = submitted.filter { key in allFree[it].orEmpty() }
        AvailabilityRecommendation(
            date = date,
            freeMembers = free,
            submittedMembers = submitted,
            unsubmittedMembers = ORDER.filterNot { it in submitted },
            submittedButNotFree = submitted.filterNot { it in free },
        )
    }.sortedWith(
        compareByDescending<AvailabilityRecommendation> { it.freeMembers.size }
            .thenByDescending { it.submittedMembers.size }
            .thenBy { it.date },
    ).firstOrNull()
}

/** Suggests the game with the oldest valid dated log; undated and built-in archive rows are not guessed. */
fun recommendQuietGame(matches: List<LoggedMatch>, today: LocalDate): QuietGameRecommendation? {
    val dated = matches.mapNotNull { match ->
        if (match.game !in GAME_META) return@mapNotNull null
        val date = runCatching { LocalDate.parse(match.date) }.getOrNull() ?: return@mapNotNull null
        if (date.isAfter(today)) return@mapNotNull null
        match.game to date
    }
    return dated.groupBy { it.first }.mapNotNull { (key, rows) ->
        val name = GAME_META[key]?.name ?: return@mapNotNull null
        val dates = rows.map { it.second }
        val last = dates.maxOrNull() ?: return@mapNotNull null
        QuietGameRecommendation(
            gameKey = key,
            gameName = name,
            lastPlayed = last,
            totalDatedSessions = rows.size,
            sessionsLast30Days = dates.count { !it.isBefore(today.minusDays(30)) },
            daysSinceLastLog = ChronoUnit.DAYS.between(last, today).toInt().coerceAtLeast(0),
        )
    }.sortedWith(
        compareBy<QuietGameRecommendation> { it.lastPlayed }
            .thenByDescending { it.totalDatedSessions }
            .thenBy { it.gameName },
    ).firstOrNull()
}

@Composable
fun PlansIntelligencePanel(
    allFree: Map<String, Set<String>>,
    matches: List<LoggedMatch>,
    sharedAvailability: Boolean,
    onUseDate: (String) -> Unit,
    onPitchGame: (String) -> Unit,
) {
    val today = LocalDate.now()
    val availability = remember(allFree, sharedAvailability, today) {
        if (sharedAvailability) recommendAvailabilityDate(allFree, today) else null
    }
    val quietGame = remember(matches, today) { recommendQuietGame(matches, today) }

    Column(Modifier.fillMaxWidth().background(Black).padding(horizontal = 18.dp, vertical = 30.dp)) {
        Label("PLANS INTELLIGENCE", Orange)
        Spacer(Modifier.height(7.dp))
        Head("Make", "the night", Paper)
        Spacer(Modifier.height(20.dp))

        Label("BEST GROUP OVERLAP", Paper.copy(alpha = 0.62f))
        Spacer(Modifier.height(7.dp))
        when {
            !sharedAvailability -> BasicText(
                "Group-wide date recommendations appear when shared mode is connected and this phone has claimed a member identity. Local mode only knows this phone’s free days.",
                style = sans(400, 13.sp, Paper.copy(alpha = 0.68f), line = 19.sp),
            )
            availability == null -> BasicText(
                "No availability sheets have been submitted yet. Mark the days that work in the calendar above.",
                style = sans(400, 13.sp, Paper.copy(alpha = 0.68f), line = 19.sp),
            )
            availability.freeMembers.isEmpty() -> BasicText(
                "No day is currently marked free in the next fourteen days. The group can update its calendars above; this recommendation recalculates from the shared marks.",
                style = sans(400, 13.sp, Paper.copy(alpha = 0.68f), line = 19.sp),
            )
            else -> {
                val date = availability.date
                val dateLabel = "${date.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, Locale.UK)} ${date.dayOfMonth} ${date.month.getDisplayName(java.time.format.TextStyle.FULL, Locale.UK)}"
                BasicText(dateLabel, style = sans(800, 27.sp, Paper, tracking = (-0.8).sp, line = 30.sp))
                Spacer(Modifier.height(5.dp))
                BasicText(
                    "${availability.freeMembers.size} of 4 marked free · schedules received from ${availability.submittedMembers.size} of 4",
                    style = sans(500, 12.sp, Paper.copy(alpha = 0.68f)),
                )
                Spacer(Modifier.height(8.dp))
                BasicText(
                    "FREE: ${availability.freeMembers.joinToString(" · ")}" +
                        (if (availability.submittedButNotFree.isNotEmpty()) "\nNOT MARKED FREE: ${availability.submittedButNotFree.joinToString(" · ")}" else "") +
                        (if (availability.unsubmittedMembers.isNotEmpty()) "\nNO SCHEDULE YET: ${availability.unsubmittedMembers.joinToString(" · ")}" else ""),
                    style = sans(600, 11.sp, Orange, line = 16.sp, tracking = 0.35.sp),
                )
                Spacer(Modifier.height(12.dp))
                IntelligenceAction("USE THIS DATE", Orange, Black) { onUseDate(date.toString()) }
            }
        }

        Spacer(Modifier.height(25.dp))
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.2f)))
        Spacer(Modifier.height(18.dp))
        Label("A GAME WORTH BRINGING BACK", Paper.copy(alpha = 0.62f))
        Spacer(Modifier.height(7.dp))
        if (quietGame == null) {
            BasicText(
                "There are not enough dated match-log entries to identify a quiet game yet.",
                style = sans(400, 13.sp, Paper.copy(alpha = 0.68f), line = 19.sp),
            )
        } else {
            BasicText(quietGame.gameName, style = sans(800, 30.sp, Paper, tracking = (-1).sp, line = 32.sp))
            Spacer(Modifier.height(5.dp))
            BasicText(
                "Last dated entry ${quietGame.daysSinceLastLog} ${if (quietGame.daysSinceLastLog == 1) "day" else "days"} ago · ${quietGame.totalDatedSessions} dated entries · ${quietGame.sessionsLast30Days} in the last 30 days",
                style = sans(400, 12.sp, Paper.copy(alpha = 0.68f), line = 17.sp),
            )
            Spacer(Modifier.height(12.dp))
            IntelligenceAction("PITCH A ${quietGame.gameName.uppercase(Locale.US)} NIGHT", Paper, Black) {
                onPitchGame(quietGame.gameName)
            }
        }
        Spacer(Modifier.height(11.dp))
        BasicText(
            "Suggestions use saved availability and dated match-log entries only. They cannot see unlogged games or treat an unsubmitted calendar as unavailable.",
            style = sans(400, 10.sp, Paper.copy(alpha = 0.45f), line = 15.sp),
        )
    }
}

@Composable
private fun IntelligenceAction(label: String, background: Color, ink: Color, onClick: () -> Unit) {
    Box(
        Modifier.border(1.dp, background)
            .background(background.copy(alpha = if (background == Orange) 1f else 0.0f))
            .pointerInput(label) { detectTapGestures { onClick() } }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(label, style = geo(700, 10.sp, ink, tracking = 0.7.sp))
    }
}
