package app.taiga

import java.time.DayOfWeek
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityAlmanacTest {
    private fun match(id: Long, game: String, date: String) = LoggedMatch(
        id = id,
        game = game,
        date = date,
        source = "manual",
        at = id,
    )

    @Test
    fun multipleSessionsOnOneDateBecomeOneActiveNight() {
        val report = analyzeActivity(
            listOf(
                match(1, "pool", "2026-12-21"),
                match(2, "ludo", "2026-12-21"),
                match(3, "race1", "2026-12-22"),
            ),
            LocalDate.parse("2026-12-24"),
        )

        assertEquals(3, report.sessions)
        assertEquals(2, report.activeNights)
        assertEquals(2, report.recentNights.last().sessions)
        assertEquals(listOf("Cutthroat Pool", "Ludo"), report.recentNights.last().games.sorted())
    }

    @Test
    fun invalidUndatedFutureAndOutOfWindowRecordsAreIgnored() {
        val report = analyzeActivity(
            listOf(
                match(1, "pool", "2026-01-01"),
                match(2, "pool", ""),
                match(3, "pool", "not-a-date"),
                match(4, "pool", "2026-12-25"),
                match(5, "pool", "2025-12-31"),
            ),
            LocalDate.parse("2026-12-24"),
        )

        assertEquals(1, report.sessions)
        assertEquals(1, report.activeNights)
        assertEquals(LocalDate.parse("2026-01-01"), report.recentNights.single().date)
    }

    @Test
    fun weekdayCountsCountNightsRatherThanSessions() {
        val report = analyzeActivity(
            listOf(
                match(1, "pool", "2026-12-21"),
                match(2, "ludo", "2026-12-21"),
                match(3, "pool", "2026-12-22"),
            ),
            LocalDate.parse("2026-12-24"),
        )

        assertEquals(1, report.weekdayNights[DayOfWeek.MONDAY])
        assertEquals(1, report.weekdayNights[DayOfWeek.TUESDAY])
        assertEquals(0, report.weekdayNights[DayOfWeek.WEDNESDAY])
    }

    @Test
    fun monthlySeriesAlwaysContainsTwelveMonthsAndCountsSessions() {
        val report = analyzeActivity(
            listOf(
                match(1, "pool", "2026-11-08"),
                match(2, "pool", "2026-11-09"),
                match(3, "ludo", "2026-11-09"),
                match(4, "pool", "2026-12-21"),
            ),
            LocalDate.parse("2026-12-24"),
        )

        assertEquals(12, report.months.size)
        assertEquals(2, report.activeMonths)
        assertEquals(3, report.months.first { it.month.toString() == "2026-11" }.sessions)
        assertEquals(2, report.months.first { it.month.toString() == "2026-11" }.nights)
    }

    @Test
    fun gameMixCountsEachSessionAndUsesDisplayNames() {
        val report = analyzeActivity(
            listOf(
                match(1, "pool", "2026-12-21"),
                match(2, "pool", "2026-12-22"),
                match(3, "ludo", "2026-12-22"),
            ),
            LocalDate.parse("2026-12-24"),
        )

        assertEquals("Cutthroat Pool", report.games.first().gameName)
        assertEquals(2, report.games.first().sessions)
        assertEquals("Ludo", report.games.last().gameName)
    }

    @Test
    fun emptyHistoryProducesAnEmptyTwelveMonthReport() {
        val report = analyzeActivity(emptyList(), LocalDate.parse("2026-12-24"))

        assertEquals(0, report.sessions)
        assertEquals(0, report.activeNights)
        assertEquals(0, report.activeMonths)
        assertEquals(12, report.months.size)
        assertTrue(report.recentNights.isEmpty())
        assertTrue(report.games.isEmpty())
    }
}
