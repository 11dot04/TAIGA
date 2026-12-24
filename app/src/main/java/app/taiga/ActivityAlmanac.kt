package app.taiga

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

data class AlmanacMonth(
    val month: YearMonth,
    val sessions: Int,
    val nights: Int,
)

data class AlmanacGameCount(
    val gameKey: String,
    val gameName: String,
    val sessions: Int,
)

data class AlmanacNight(
    val date: LocalDate,
    val sessions: Int,
    val games: List<String>,
)

data class ActivityAlmanac(
    val sessions: Int,
    val activeNights: Int,
    val activeMonths: Int,
    val months: List<AlmanacMonth>,
    val weekdayNights: Map<DayOfWeek, Int>,
    val games: List<AlmanacGameCount>,
    val recentNights: List<AlmanacNight>,
    val windowStart: LocalDate,
    val windowEnd: LocalDate,
)

/**
 * The pool archive has genuine ISO dates. The old Ludo archive does not, so it is intentionally
 * omitted. All other dated, logged matches are included; built-in RECORD rows are not duplicated.
 */
fun almanacArchive(context: Context, matches: List<LoggedMatch>): List<LoggedMatch> {
    val poolHistory = record(context, "pool", matches)
    val otherLogged = matches.filter { it.game != "pool" && it.source != RECORD }
    return (poolHistory + otherLogged)
        .filter { it.game in GAME_META }
        .distinctBy { it.game to it.id }
}

/** Pure, deterministic aggregation over records with real dates in the rolling 12-month window. */
fun analyzeActivity(matches: List<LoggedMatch>, today: LocalDate): ActivityAlmanac {
    val firstMonth = YearMonth.from(today).minusMonths(11)
    val start = firstMonth.atDay(1)
    val uniqueMatches = matches.distinctBy { it.game to it.id }
    val dated = uniqueMatches.mapNotNull { match ->
        val date = runCatching { LocalDate.parse(match.date) }.getOrNull() ?: return@mapNotNull null
        if (date.isBefore(start) || date.isAfter(today)) return@mapNotNull null
        date to match
    }
    val byDate = dated.groupBy({ it.first }, { it.second })

    val months = (0..11).map { offset ->
        val month = firstMonth.plusMonths(offset.toLong())
        val rows = dated.filter { YearMonth.from(it.first) == month }
        AlmanacMonth(
            month = month,
            sessions = rows.size,
            nights = rows.map { it.first }.distinct().size,
        )
    }

    val weekdays = DayOfWeek.values().associateWith { day ->
        byDate.keys.count { it.dayOfWeek == day }
    }
    val gameCounts = dated.groupingBy { it.second.game }.eachCount()
        .map { (key, count) ->
            AlmanacGameCount(key, GAME_META[key]?.name ?: key.uppercase(Locale.US), count)
        }
        .sortedWith(compareByDescending<AlmanacGameCount> { it.sessions }.thenBy { it.gameName })

    val recent = byDate.entries.sortedByDescending { it.key }.take(8).map { (date, rows) ->
        AlmanacNight(
            date = date,
            sessions = rows.size,
            games = rows.map { GAME_META[it.game]?.name ?: it.game.uppercase(Locale.US) }.distinct().sorted(),
        )
    }

    return ActivityAlmanac(
        sessions = dated.size,
        activeNights = byDate.size,
        activeMonths = months.count { it.nights > 0 },
        months = months,
        weekdayNights = weekdays,
        games = gameCounts,
        recentNights = recent,
        windowStart = start,
        windowEnd = today,
    )
}

@Composable
fun ActivityAlmanacScreen(matches: List<LoggedMatch>, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val today = LocalDate.now()
    val report = remember(matches, today) { analyzeActivity(almanacArchive(context, matches), today) }
    val scroll = rememberScrollState()

    Box(Modifier.fillMaxSize().background(Black)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 22.dp),
        ) {
            Head("THE", "ALMANAC", Paper, mode = 1, size = 42.sp)
            Spacer(Modifier.height(8.dp))
            BasicText(
                "WHEN THE FOUR OF US ACTUALLY PLAYED",
                style = sans(700, 10.sp, Orange, tracking = 1.3.sp),
            )
            Spacer(Modifier.height(22.dp))

            if (report.activeNights == 0) {
                BasicText(
                    "NO DATED NIGHTS IN THIS WINDOW YET.",
                    style = sans(800, 18.sp, Paper, tracking = (-0.3).sp, line = 24.sp),
                )
                Spacer(Modifier.height(8.dp))
                BasicText(
                    "The Almanac only counts records with a valid date. Older undated history stays out of the calendar.",
                    style = sans(400, 13.sp, Paper.copy(alpha = 0.65f), line = 19.sp),
                )
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AlmanacMetric("${report.sessions}", "SESSIONS", Modifier.weight(1f))
                    AlmanacMetric("${report.activeNights}", "ACTIVE NIGHTS", Modifier.weight(1f))
                    AlmanacMetric("${report.activeMonths}/12", "MONTHS ACTIVE", Modifier.weight(1f))
                }

                Spacer(Modifier.height(30.dp))
                Label("The year in nights", Paper)
                Spacer(Modifier.height(12.dp))
                val maxMonth = report.months.maxOfOrNull { it.nights } ?: 0
                report.months.forEach { month ->
                    AlmanacBar(
                        label = month.month.month.getDisplayName(TextStyle.SHORT, Locale.US).uppercase(Locale.US),
                        detail = "${month.nights} NIGHTS · ${month.sessions} SESSIONS",
                        value = month.nights,
                        maximum = maxMonth,
                    )
                    Spacer(Modifier.height(10.dp))
                }

                Spacer(Modifier.height(22.dp))
                Label("When the table fills", Paper)
                Spacer(Modifier.height(12.dp))
                val maxWeekday = report.weekdayNights.values.maxOrNull() ?: 0
                DayOfWeek.values().forEach { day ->
                    AlmanacBar(
                        label = day.getDisplayName(TextStyle.SHORT, Locale.US).uppercase(Locale.US),
                        detail = "${report.weekdayNights[day] ?: 0} NIGHTS",
                        value = report.weekdayNights[day] ?: 0,
                        maximum = maxWeekday,
                    )
                    Spacer(Modifier.height(9.dp))
                }

                Spacer(Modifier.height(22.dp))
                Label("What we played", Paper)
                Spacer(Modifier.height(12.dp))
                val maxGame = report.games.maxOfOrNull { it.sessions } ?: 0
                report.games.take(6).forEach { game ->
                    AlmanacBar(game.gameName.uppercase(Locale.US), "${game.sessions} SESSIONS", game.sessions, maxGame)
                    Spacer(Modifier.height(10.dp))
                }

                Spacer(Modifier.height(22.dp))
                Label("Recent nights", Paper)
                Spacer(Modifier.height(10.dp))
                report.recentNights.forEach { night ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                        BasicText(
                            "${night.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US).uppercase(Locale.US)}  ·  ${night.date.dayOfMonth} ${night.date.month.getDisplayName(TextStyle.SHORT, Locale.US).uppercase(Locale.US)} ${night.date.year}",
                            style = sans(800, 12.sp, Orange, tracking = 0.5.sp),
                        )
                        Spacer(Modifier.height(4.dp))
                        BasicText(
                            "${night.sessions} ${if (night.sessions == 1) "SESSION" else "SESSIONS"}  ·  ${night.games.joinToString(" / ").uppercase(Locale.US)}",
                            style = sans(400, 12.sp, Paper.copy(alpha = 0.7f), line = 17.sp),
                        )
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.16f)))
                }
            }

            Spacer(Modifier.height(18.dp))
            BasicText(
                "ROLLING 12 MONTHS · ${report.windowStart} TO ${report.windowEnd}. ONE DATE COUNTS AS ONE NIGHT, EVEN WHEN SEVERAL SESSIONS WERE LOGGED.",
                style = sans(500, 9.sp, Paper.copy(alpha = 0.45f), tracking = 0.6.sp, line = 14.sp),
            )
            Spacer(Modifier.height(100.dp))
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart), tag = "almanac")
    }
}

@Composable
private fun AlmanacMetric(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier.border(1.dp, Paper.copy(alpha = 0.22f)).padding(10.dp)) {
        BasicText(value, style = sans(800, 23.sp, Paper, tracking = (-1).sp))
        Spacer(Modifier.height(4.dp))
        BasicText(label, style = sans(700, 8.sp, Orange, tracking = 0.6.sp), maxLines = 1)
    }
}

@Composable
private fun AlmanacBar(label: String, detail: String, value: Int, maximum: Int) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        BasicText(label, Modifier.width(54.dp), style = sans(700, 10.sp, Paper.copy(alpha = 0.78f), tracking = 0.3.sp), maxLines = 1)
        Box(
            Modifier.weight(1f).height(8.dp).background(Paper.copy(alpha = 0.12f)),
        ) {
            if (value > 0 && maximum > 0) {
                Box(
                    Modifier.fillMaxWidth((value.toFloat() / maximum).coerceIn(0f, 1f))
                        .fillMaxHeight().background(Orange),
                )
            }
        }
        BasicText(
            detail,
            Modifier.width(112.dp).padding(start = 8.dp),
            style = sans(600, 8.sp, Paper.copy(alpha = 0.6f), tracking = 0.2.sp),
            maxLines = 1,
        )
    }
}
