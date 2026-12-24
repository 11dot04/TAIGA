package app.taiga

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemberPlansIntelligenceTest {
    private fun scored(id: Long, game: String, date: String, scores: Map<String, Int>, source: String = "manual") =
        LoggedMatch(id = id, game = game, date = date, scores = scores, source = source, at = id)

    @Test
    fun memberResultRateAwardsHalfPointForDraws() {
        val rows = listOf(
            scored(1, "pool", "2026-12-01", mapOf("ARYR" to 5, "NIKK" to 2)),
            scored(2, "pool", "2026-12-02", mapOf("ARYR" to 3, "NIKK" to 3)),
            scored(3, "pool", "2026-12-03", mapOf("ARYR" to 1, "NIKK" to 4)),
        )
        val report = analyzeMember("ARYR", rows)
        assertEquals(3, report.appearances)
        assertEquals(3, report.decisiveResults)
        assertEquals(1, report.wins)
        assertEquals(1, report.draws)
        assertEquals(1, report.losses)
        assertEquals(0.5f, report.resultRate!!, 0.0001f)
    }

    @Test
    fun strongestGameRequiresAtLeastTwoDecisiveResults() {
        val rows = listOf(
            scored(1, "pool", "2026-12-01", mapOf("ARYR" to 5, "NIKK" to 2)),
            scored(2, "pool", "2026-12-02", mapOf("ARYR" to 3, "NIKK" to 1)),
            scored(3, "bingo", "2026-12-03", mapOf("ARYR" to 1, "NIKK" to 4)),
        )
        val report = analyzeMember("ARYR", rows)
        assertEquals("pool", report.strongestGame?.gameKey)
    }

    @Test
    fun recentFormUsesOnlyValidDatedResultsAndKeepsChronologicalOrder() {
        val rows = listOf(
            scored(1, "pool", "", mapOf("ARYR" to 5, "NIKK" to 2)),
            scored(2, "pool", "2026-12-03", mapOf("ARYR" to 5, "NIKK" to 2)),
            scored(3, "pool", "2026-12-01", mapOf("ARYR" to 1, "NIKK" to 4)),
        )
        val recent = analyzeMember("ARYR", rows).recentDatedForm
        assertEquals(2, recent.size)
        assertEquals(LocalDate.parse("2026-12-01"), recent.first().date)
        assertEquals(MemberOutcome.LOSS, recent.first().outcome)
    }

    @Test
    fun emptyMemberHistoryHasNoInventedStrength() {
        val report = analyzeMember("AYUR", emptyList())
        assertEquals(0, report.appearances)
        assertNull(report.resultRate)
        assertNull(report.strongestGame)
        assertTrue(report.games.isEmpty())
    }

    @Test
    fun availabilityChoosesMostMarkedFreeAndPreservesUnknownMembers() {
        val recommendation = recommendAvailabilityDate(
            mapOf(
                "ARYR" to setOf("2026-12-25", "2026-12-26"),
                "NIKK" to setOf("2026-12-25"),
                "ARYK" to emptySet(),
            ),
            LocalDate.parse("2026-12-25"),
            horizonDays = 3,
        )!!
        assertEquals(LocalDate.parse("2026-12-25"), recommendation.date)
        assertEquals(listOf("ARYR", "NIKK"), recommendation.freeMembers)
        assertEquals(listOf("ARYR", "ARYK", "NIKK"), recommendation.submittedMembers)
        assertEquals(listOf("AYUR"), recommendation.unsubmittedMembers)
    }

    @Test
    fun availabilityDoesNotTreatMissingSchedulesAsUnavailable() {
        val recommendation = recommendAvailabilityDate(emptyMap(), LocalDate.parse("2026-12-25"))
        assertNull(recommendation)
    }

    @Test
    fun quietGameUsesOldestDatedGameAndIgnoresBuiltInOrFutureRows() {
        val rows = listOf(
            scored(1, "pool", "2026-12-20", mapOf("ARYR" to 4, "NIKK" to 2)),
            scored(2, "ludo", "2026-11-01", mapOf("ARYR" to 4, "NIKK" to 2)),
            scored(3, "bingo", "2027-01-01", mapOf("ARYR" to 4, "NIKK" to 2)),
            scored(4, "cricket", "", mapOf("ARYR" to 1, "NIKK" to 3), source = RECORD),
        )
        val recommendation = recommendQuietGame(rows, LocalDate.parse("2026-12-24"))!!
        assertEquals("ludo", recommendation.gameKey)
        assertEquals(53, recommendation.daysSinceLastLog)
    }

    @Test
    fun quietGameReturnsNullWithoutDatedEntries() {
        assertNull(recommendQuietGame(listOf(scored(1, "pool", "", mapOf("ARYR" to 2))), LocalDate.parse("2026-12-24")))
    }
}
