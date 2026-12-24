package app.taiga

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RivalryChartsTest {
    @Test
    fun emptyHistoryKeepsBaselineForBothCurves() {
        val curves = rivalryCurves(emptyList())
        assertEquals(listOf(0f), curves.performanceA)
        assertEquals(listOf(0f), curves.performanceB)
        assertEquals(listOf(1500f), curves.ratingA)
        assertEquals(listOf(1500f), curves.ratingB)
    }

    @Test
    fun cumulativePerformanceAwardsWinsLossesAndHalfPointsForDraws() {
        val curves = rivalryCurves(listOf(1f, 0f, 0.5f))
        assertEquals(listOf(0f, 1f, 1f, 1.5f), curves.performanceA)
        assertEquals(listOf(0f, 0f, 1f, 1.5f), curves.performanceB)
    }

    @Test
    fun winnerGainsAndLoserLosesEloAfterAnEvenMatch() {
        val curves = rivalryCurves(listOf(1f))
        assertEquals(1516f, curves.ratingA.last(), 0.001f)
        assertEquals(1484f, curves.ratingB.last(), 0.001f)
    }

    @Test
    fun drawAtEqualRatingsDoesNotMoveEitherRating() {
        val curves = rivalryCurves(listOf(0.5f))
        assertEquals(1500f, curves.ratingA.last(), 0.001f)
        assertEquals(1500f, curves.ratingB.last(), 0.001f)
    }

    @Test
    fun pairwiseEloRemainsZeroSumAcrossTheHistory() {
        val curves = rivalryCurves(listOf(1f, 1f, 0f, 0.5f, 0f, 1f))
        curves.ratingA.indices.forEach { index ->
            assertEquals(3000f, curves.ratingA[index] + curves.ratingB[index], 0.01f)
        }
        assertTrue(curves.ratingA.last() > 1500f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidOutcomeIsRejected() {
        rivalryCurves(listOf(1.2f))
    }
}
