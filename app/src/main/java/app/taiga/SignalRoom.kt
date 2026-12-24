package app.taiga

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
fun SignalRoomScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)

    var caseIndex by remember { mutableIntStateOf(0) }
    var revealedCount by remember(caseIndex) { mutableIntStateOf(0) }
    var selectedHypothesis by remember(caseIndex) { mutableIntStateOf(-1) }
    var confidence by remember(caseIndex) { mutableFloatStateOf(0.70f) }
    var submitted by remember(caseIndex) { mutableStateOf(false) }

    val case = SIGNAL_CASES[caseIndex]
    val posterior = remember(caseIndex, revealedCount) { signalPosterior(case, revealedCount) }
    val bg = SheetBg
    val ink = SheetInk
    val hair = ink.copy(alpha = 0.20f)
    val complete = revealedCount == case.clues.size

    Box(Modifier.fillMaxSize().background(bg)) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 20.dp)
                .padding(bottom = 110.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                BasicText("TAIGA  /  INTELLIGENCE", style = geo(700, 9.sp, Orange, tracking = 1.5.sp))
                BasicText("FIELD NOTE 001", style = geo(600, 8.sp, ink.copy(alpha = 0.50f), tracking = 1.sp))
            }

            Spacer(Modifier.height(18.dp))
            BasicText("THE", style = sans(900, 47.sp, ink, tracking = (-2.5).sp, line = 43.sp))
            BasicText("SIGNAL ROOM", style = sans(900, 43.sp, ink, tracking = (-2.2).sp, line = 40.sp))
            Spacer(Modifier.height(10.dp))
            BasicText(
                "Three explanations. A finite evidence record. One forecast you must own.",
                style = sans(500, 14.sp, ink.copy(alpha = 0.72f), line = 19.sp),
            )

            Spacer(Modifier.height(22.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                SIGNAL_CASES.forEachIndexed { index, item ->
                    val active = index == caseIndex
                    Column(
                        Modifier.weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (active) Orange else ink.copy(alpha = 0.045f))
                            .border(1.dp, if (active) Orange else hair, RoundedCornerShape(9.dp))
                            .press("signal-case-$index") { caseIndex = index },
                    ) {
                        BasicText("0${index + 1}", Modifier.padding(start = 10.dp, top = 9.dp), style = geo(700, 8.sp, if (active) OnAccent else Orange, tracking = 1.sp))
                        BasicText(item.shortName, Modifier.padding(horizontal = 10.dp, vertical = 7.dp), style = geo(700, 8.sp, if (active) OnAccent else ink, tracking = 0.55.sp), maxLines = 2)
                    }
                }
            }

            Spacer(Modifier.height(22.dp))
            BasicText("CASE 0${caseIndex + 1}  /  ${case.category}", style = geo(700, 9.sp, Orange, tracking = 1.3.sp))
            Spacer(Modifier.height(7.dp))
            BasicText(case.title, style = sans(900, 31.sp, ink, tracking = (-1.2).sp, line = 32.sp))
            Spacer(Modifier.height(8.dp))
            BasicText(case.brief, style = sans(400, 13.sp, ink.copy(alpha = 0.78f), line = 19.sp))

            Spacer(Modifier.height(22.dp))
            Column(Modifier.fillMaxWidth().border(1.dp, hair, RoundedCornerShape(12.dp)).padding(14.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    BasicText("POSTERIOR PROBABILITY", style = geo(700, 9.sp, ink, tracking = 1.05.sp))
                    BasicText("${revealedCount}/${case.clues.size} EVIDENCE", style = geo(600, 8.sp, Orange, tracking = 0.8.sp))
                }
                Spacer(Modifier.height(14.dp))
                case.hypotheses.forEachIndexed { index, hypothesis ->
                    val value = posterior[index]
                    val prior = case.priors[index]
                    val delta = ((value - prior) * 100.0).roundToInt()
                    val leader = index == posterior.indices.maxByOrNull { posterior[it] }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                        BasicText(hypothesis.name.uppercase(), Modifier.weight(1f), style = geo(700, 8.5.sp, ink, tracking = 0.4.sp), maxLines = 1)
                        BasicText("${(value * 100.0).roundToInt()}%", style = sansNum(800, 17.sp, if (leader) Orange else ink))
                    }
                    Spacer(Modifier.height(2.dp))
                    Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(ink.copy(alpha = 0.08f))) {
                        Box(
                            Modifier.fillMaxWidth(value.toFloat()).fillMaxHeight()
                                .clip(CircleShape).background(if (leader) Orange else ink.copy(alpha = 0.52f)),
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    BasicText(
                        if (revealedCount == 0) "PRIOR  ·  ${(prior * 100.0).roundToInt()}%"
                        else "CHANGE  ·  ${if (delta > 0) "+" else ""}$delta percentage points",
                        style = geo(500, 7.5.sp, ink.copy(alpha = 0.48f), tracking = 0.6.sp),
                    )
                    if (index != case.hypotheses.lastIndex) Spacer(Modifier.height(11.dp))
                }
            }

            Spacer(Modifier.height(12.dp))
            BasicText("MODEL NOTE  /  CLUES ARE TREATED AS CONDITIONALLY INDEPENDENT.", style = geo(600, 7.5.sp, ink.copy(alpha = 0.48f), tracking = 0.55.sp))

            Spacer(Modifier.height(24.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                BasicText("EVIDENCE LEDGER", style = geo(700, 10.sp, ink, tracking = 1.2.sp))
                BasicText("${revealedCount} OF ${case.clues.size} OPEN", style = geo(600, 8.sp, Orange, tracking = 0.8.sp))
            }
            Spacer(Modifier.height(9.dp))
            case.clues.forEachIndexed { index, clue ->
                val opened = index < revealedCount
                val next = index == revealedCount
                Column(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp)
                        .border(1.dp, if (opened) hair else if (next) Orange.copy(alpha = 0.85f) else hair.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                        .padding(13.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        BasicText("RECORD  0${index + 1}", style = geo(700, 8.sp, if (opened || next) Orange else ink.copy(alpha = 0.45f), tracking = 1.sp))
                        BasicText(if (opened) "DISCLOSED" else if (next) "READY" else "SEALED", style = geo(600, 7.5.sp, ink.copy(alpha = 0.48f), tracking = 0.7.sp))
                    }
                    Spacer(Modifier.height(7.dp))
                    if (opened) {
                        BasicText(clue.observation, style = sans(500, 13.sp, ink, line = 18.sp))
                        Spacer(Modifier.height(6.dp))
                        BasicText(
                            "MODEL INPUT  ·  P(RECORD | HYPOTHESIS)",
                            style = geo(600, 7.sp, ink.copy(alpha = 0.48f), tracking = 0.45.sp),
                        )
                        BasicText(
                            case.hypotheses.mapIndexed { hypothesisIndex, hypothesis ->
                                "${hypothesis.name}: ${(clue.likelihoods[hypothesisIndex] * 100.0).roundToInt()}%"
                            }.joinToString("  /  "),
                            style = sans(500, 9.sp, ink.copy(alpha = 0.62f), line = 13.sp),
                        )
                    } else if (next) {
                        BasicText("The next observation is sealed. Open it and let the model update.", style = sans(400, 11.sp, ink.copy(alpha = 0.58f), line = 16.sp))
                        Spacer(Modifier.height(9.dp))
                        BasicText(
                            "DISCLOSE RECORD 0${index + 1}  →",
                            Modifier.press("signal-reveal-$index") { revealedCount = (revealedCount + 1).coerceAtMost(case.clues.size) },
                            style = geo(700, 9.sp, Orange, tracking = 0.9.sp),
                        )
                    } else {
                        BasicText("Unlock the previous record first.", style = sans(400, 11.sp, ink.copy(alpha = 0.38f)))
                    }
                }
            }

            if (complete) {
                Spacer(Modifier.height(20.dp))
                BasicText("YOUR FORECAST", style = geo(700, 10.sp, Orange, tracking = 1.2.sp))
                Spacer(Modifier.height(6.dp))
                BasicText(
                    "Choose the explanation you believe, then state how confident you are. The remaining probability is divided between the other theories.",
                    style = sans(400, 13.sp, ink.copy(alpha = 0.72f), line = 18.sp),
                )
                Spacer(Modifier.height(12.dp))
                case.hypotheses.forEachIndexed { index, hypothesis ->
                    val chosen = selectedHypothesis == index
                    Column(
                        Modifier.fillMaxWidth().padding(bottom = 7.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (chosen) Orange.copy(alpha = 0.10f) else Color.Transparent)
                            .border(1.dp, if (chosen) Orange else hair, RoundedCornerShape(9.dp))
                            .press("signal-hypothesis-$index") { if (!submitted) selectedHypothesis = index }
                            .padding(12.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            BasicText(hypothesis.name.uppercase(), Modifier.weight(1f), style = geo(700, 9.sp, ink, tracking = 0.55.sp))
                            BasicText(if (chosen) "SELECTED" else "SELECT", style = geo(600, 7.5.sp, if (chosen) Orange else ink.copy(alpha = 0.45f), tracking = 0.7.sp))
                        }
                        Spacer(Modifier.height(4.dp))
                        BasicText(hypothesis.description, style = sans(400, 11.sp, ink.copy(alpha = 0.66f), line = 15.sp))
                    }
                }

                if (!submitted) {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            BasicText("YOUR CONFIDENCE", style = geo(700, 8.sp, ink, tracking = 0.9.sp))
                            BasicText("How much probability goes to your choice?", style = sans(400, 10.sp, ink.copy(alpha = 0.55f)))
                        }
                        BasicText("${(confidence * 100f).roundToInt()}%", style = sansNum(800, 27.sp, Orange, tracking = (-1).sp))
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BasicText(
                            "−",
                            Modifier.border(1.dp, hair, RoundedCornerShape(7.dp))
                                .press("signal-confidence-down") { confidence = (confidence - 0.05f).coerceAtLeast(0.50f) }
                                .padding(horizontal = 17.dp, vertical = 8.dp),
                            style = sans(700, 18.sp, ink),
                        )
                        Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(ink.copy(alpha = 0.10f))) {
                            Box(Modifier.fillMaxWidth(((confidence - 0.5f) / 0.45f).coerceIn(0f, 1f)).fillMaxHeight().background(Orange))
                        }
                        BasicText(
                            "+",
                            Modifier.border(1.dp, hair, RoundedCornerShape(7.dp))
                                .press("signal-confidence-up") { confidence = (confidence + 0.05f).coerceAtMost(0.95f) }
                                .padding(horizontal = 17.dp, vertical = 8.dp),
                            style = sans(700, 18.sp, ink),
                        )
                    }
                    Spacer(Modifier.height(13.dp))
                    val canSubmit = selectedHypothesis >= 0
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .background(if (canSubmit) Orange else ink.copy(alpha = 0.10f))
                            .press("signal-submit") { if (canSubmit) submitted = true }
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            if (canSubmit) "LOCK FORECAST  →" else "SELECT A THEORY TO CONTINUE",
                            style = geo(700, 10.sp, if (canSubmit) OnAccent else ink.copy(alpha = 0.45f), tracking = 1.sp),
                        )
                    }
                } else {
                    val loss = signalBrierScore(selectedHypothesis, confidence.toDouble(), case.truthIndex, case.hypotheses.size)
                    val quality = (100.0 * (1.0 - loss / 2.0)).roundToInt()
                    Spacer(Modifier.height(12.dp))
                    Column(Modifier.fillMaxWidth().background(ink.copy(alpha = 0.045f)).border(1.dp, hair, RoundedCornerShape(10.dp)).padding(14.dp)) {
                        BasicText("OUTCOME / CONFIDENCE REVIEW", style = geo(700, 8.sp, Orange, tracking = 1.1.sp))
                        Spacer(Modifier.height(7.dp))
                        BasicText(case.hypotheses[case.truthIndex].name.uppercase(), style = sans(900, 23.sp, ink, tracking = (-0.8).sp, line = 24.sp))
                        Spacer(Modifier.height(7.dp))
                        BasicText(case.resolution, style = sans(400, 12.sp, ink.copy(alpha = 0.76f), line = 17.sp))
                        val modelPick = posterior.indices.maxByOrNull { posterior[it] } ?: 0
                        Spacer(Modifier.height(10.dp))
                        BasicText(
                            "MODEL POSTERIOR  ·  ${case.hypotheses[modelPick].name.uppercase()}  ${(posterior[modelPick] * 100.0).roundToInt()}%",
                            style = geo(700, 8.sp, ink, tracking = 0.5.sp),
                        )
                        Spacer(Modifier.height(15.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                            Column {
                                BasicText("YOUR FORECAST", style = geo(600, 7.5.sp, ink.copy(alpha = 0.48f), tracking = 0.8.sp))
                                BasicText("${case.hypotheses[selectedHypothesis].name} · ${(confidence * 100f).roundToInt()}%", style = sans(700, 12.sp, ink))
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                BasicText("BRIER LOSS", style = geo(600, 7.5.sp, ink.copy(alpha = 0.48f), tracking = 0.8.sp))
                                BasicText(String.format(java.util.Locale.US, "%.3f", loss), style = sansNum(800, 20.sp, Orange))
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        BasicText("SINGLE-CASE QUALITY INDEX  ·  $quality / 100", style = geo(700, 8.sp, ink, tracking = 0.65.sp))
                        Spacer(Modifier.height(5.dp))
                        BasicText(
                            "Lower Brier loss is better. One case cannot establish calibration; a meaningful record needs many forecasts.",
                            style = sans(400, 10.sp, ink.copy(alpha = 0.55f), line = 14.sp),
                        )
                        Spacer(Modifier.height(15.dp))
                        BasicText(
                            "NEXT CASE  →",
                            Modifier.press("signal-next") { caseIndex = (caseIndex + 1) % SIGNAL_CASES.size },
                            style = geo(700, 9.sp, Orange, tracking = 1.sp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(36.dp))
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}
