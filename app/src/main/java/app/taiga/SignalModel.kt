package app.taiga

/**
 * A self-contained Bayesian exercise. Likelihoods are scenario-model inputs, not real-world
 * empirical frequencies. The UI discloses the conditional-independence assumption.
 */
internal data class SignalHypothesis(val name: String, val description: String)
internal data class SignalClue(val observation: String, val likelihoods: List<Double>)
internal data class SignalCase(
    val shortName: String,
    val title: String,
    val brief: String,
    val category: String,
    val hypotheses: List<SignalHypothesis>,
    val priors: List<Double>,
    val clues: List<SignalClue>,
    val truthIndex: Int,
    val resolution: String,
)

internal val SIGNAL_CASES = listOf(
    SignalCase(
        shortName = "QUIET FREQUENCY",
        title = "The quiet frequency",
        category = "SIGNAL ANALYSIS",
        brief = "At 02:14 UTC, a remote observatory loses its radio carrier. Three explanations survive. The logs remain; the cause does not.",
        hypotheses = listOf(
            SignalHypothesis("Receiver fault", "A local hardware or firmware failure."),
            SignalHypothesis("Atmospheric interference", "A propagation event disrupted the carrier."),
            SignalHypothesis("Human intervention", "Someone altered the signal path."),
        ),
        priors = listOf(0.45, 0.35, 0.20),
        clues = listOf(
            SignalClue("The backup recorder shows a stable power rail throughout the outage.", listOf(0.08, 0.85, 0.45)),
            SignalClue("An independent receiver loses the same carrier at the same second.", listOf(0.08, 0.78, 0.18)),
            SignalClue("The cabinet seal is intact and no access event was recorded.", listOf(0.92, 0.92, 0.04)),
        ),
        truthIndex = 1,
        resolution = "The carrier was disrupted outside the receiver. The stable power rail weakens the local-fault theory; the independent receiver makes a shared propagation event more plausible; the intact seal weakens the intervention theory.",
    ),
    SignalCase(
        shortName = "EMPTY ARCHIVE",
        title = "The empty archive",
        category = "SYSTEMS FORENSICS",
        brief = "A sealed archive appears empty after a scheduled transfer. The inventory is intact, but the index points somewhere unexpected.",
        hypotheses = listOf(
            SignalHypothesis("Indexing failure", "The records exist but the catalogue cannot find them."),
            SignalHypothesis("Manual removal", "An operator physically removed the archive."),
            SignalHypothesis("Transfer mismatch", "The archive landed in a different partition."),
        ),
        priors = listOf(0.40, 0.25, 0.35),
        clues = listOf(
            SignalClue("The checksum ledger accounts for every expected data block.", listOf(0.65, 0.15, 0.92)),
            SignalClue("The physical seal is untouched and no access event exists.", listOf(0.90, 0.08, 0.80)),
            SignalClue("The destination index references an older partition identifier.", listOf(0.85, 0.20, 0.95)),
        ),
        truthIndex = 2,
        resolution = "The data was transferred, not removed. The old partition identifier explains why the destination appears empty while the checksum ledger still accounts for the blocks.",
    ),
    SignalCase(
        shortName = "NIGHT TRAIN",
        title = "The night train",
        category = "SIGNAL CORRELATION",
        brief = "A moving train vanishes from a tracking feed for eleven minutes. It never stops. Three independent explanations compete.",
        hypotheses = listOf(
            SignalHypothesis("Trackside sensor fault", "The local sensor stopped reporting the train."),
            SignalHypothesis("Communications dead zone", "The train crossed an area with no usable carrier."),
            SignalHypothesis("Route diversion", "The train left its authorised path."),
        ),
        priors = listOf(0.40, 0.35, 0.25),
        clues = listOf(
            SignalClue("The train's onboard positioning log records uninterrupted movement.", listOf(0.55, 0.85, 0.75)),
            SignalClue("Two nearby trains lose the same carrier during the same interval.", listOf(0.08, 0.90, 0.03)),
            SignalClue("Route authority and switch logs show no diversion.", listOf(0.90, 0.90, 0.04)),
        ),
        truthIndex = 1,
        resolution = "The shared carrier loss across nearby trains points to a communications dead zone. The route records independently weaken the diversion explanation.",
    ),
)

/** P(H | E) is proportional to P(H) × P(E | H). */
internal fun bayesianUpdate(prior: List<Double>, likelihoods: List<Double>): List<Double> {
    require(prior.isNotEmpty() && prior.size == likelihoods.size) { "Probability vectors must have equal non-zero length." }
    require(prior.all { it.isFinite() && it in 0.0..1.0 }) { "Priors must be finite probabilities." }
    require(likelihoods.all { it.isFinite() && it in 0.0..1.0 }) { "Likelihoods must be finite probabilities." }

    val priorMass = prior.sum()
    require(priorMass > 0.0 && priorMass.isFinite()) { "Prior mass must be positive and finite." }
    val weighted = prior.mapIndexed { index, p -> (p / priorMass) * likelihoods[index] }
    val evidenceMass = weighted.sum()
    require(evidenceMass > 0.0 && evidenceMass.isFinite()) { "Evidence has zero probability under every hypothesis." }
    return weighted.map { it / evidenceMass }
}

internal fun signalPosterior(case: SignalCase, revealedClues: Int): List<Double> {
    require(case.hypotheses.size >= 2)
    require(case.priors.size == case.hypotheses.size)
    require(case.clues.all { it.likelihoods.size == case.hypotheses.size })

    return case.clues.take(revealedClues.coerceIn(0, case.clues.size))
        .fold(bayesianUpdate(case.priors, List(case.priors.size) { 1.0 })) { posterior, clue ->
            bayesianUpdate(posterior, clue.likelihoods)
        }
}

/** Multiclass Brier loss: the chosen theory receives confidence; remaining weight is shared. */
internal fun signalBrierScore(selectedIndex: Int, confidence: Double, actualIndex: Int, hypothesisCount: Int): Double {
    require(hypothesisCount >= 2)
    require(selectedIndex in 0 until hypothesisCount && actualIndex in 0 until hypothesisCount)
    require(confidence.isFinite() && confidence in 0.0..1.0)
    val remainder = (1.0 - confidence) / (hypothesisCount - 1)
    return (0 until hypothesisCount).sumOf { index ->
        val forecast = if (index == selectedIndex) confidence else remainder
        val outcome = if (index == actualIndex) 1.0 else 0.0
        (forecast - outcome) * (forecast - outcome)
    }
}
