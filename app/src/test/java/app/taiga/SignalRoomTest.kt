package app.taiga

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalRoomTest {
    @Test
    fun bayesianUpdateNormalizesAndFavorsMoreLikelyEvidence() {
        val posterior = bayesianUpdate(listOf(0.5, 0.5), listOf(0.9, 0.1))
        assertEquals(1.0, posterior.sum(), 1e-12)
        assertEquals(0.9, posterior[0], 1e-12)
        assertEquals(0.1, posterior[1], 1e-12)
    }

    @Test
    fun unrevealedCaseRetainsItsPrior() {
        val case = SIGNAL_CASES.first()
        val posterior = signalPosterior(case, 0)
        case.priors.forEachIndexed { index, prior -> assertEquals(prior, posterior[index], 1e-12) }
    }

    @Test
    fun sequentialEvidenceMovesProbabilityAndRemainsNormalized() {
        val case = SIGNAL_CASES.first()
        val prior = signalPosterior(case, 0)
        val afterOne = signalPosterior(case, 1)
        val afterAll = signalPosterior(case, case.clues.size)
        assertTrue(afterOne[1] > prior[1])
        assertTrue(afterAll[1] > afterOne[1])
        assertEquals(1.0, afterAll.sum(), 1e-12)
    }

    @Test
    fun sequentialUpdatesEqualOneCombinedLikelihoodProduct() {
        val case = SIGNAL_CASES.first()
        val combined = case.hypotheses.indices.map { h ->
            case.clues.fold(1.0) { product, clue -> product * clue.likelihoods[h] }
        }
        val direct = bayesianUpdate(case.priors, combined)
        val sequential = signalPosterior(case, case.clues.size)
        direct.forEachIndexed { index, value -> assertEquals(value, sequential[index], 1e-12) }
    }

    @Test
    fun perfectForecastHasZeroBrierLoss() {
        assertEquals(0.0, signalBrierScore(1, 1.0, 1, 3), 0.0)
    }

    @Test
    fun confidentWrongForecastIsPenalizedMoreThanCautiousWrongForecast() {
        val confident = signalBrierScore(0, 0.95, 1, 3)
        val cautious = signalBrierScore(0, 0.55, 1, 3)
        assertTrue(confident > cautious)
        assertTrue(confident <= 2.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun zeroProbabilityEvidenceIsRejected() {
        bayesianUpdate(listOf(0.5, 0.5), listOf(0.0, 0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun malformedLikelihoodIsRejected() {
        bayesianUpdate(listOf(0.5, 0.5), listOf(0.8, Double.NaN))
    }
}
