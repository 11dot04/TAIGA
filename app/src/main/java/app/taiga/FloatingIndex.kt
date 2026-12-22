@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
package app.taiga

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.*
import kotlin.coroutines.cancellation.CancellationException

/**
 * The navigation. At rest, a small pill naming where you are: tap it and it grows into a contents
 * page, or slide along it to step through sections. The section's name travels between the two.
 */
@Composable
fun FloatingIndex(tabs: List<String>, selected: Int, lift: Dp, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var back by remember { mutableFloatStateOf(0f) }
    val haptic = LocalHapticFeedback.current
    val current by rememberUpdatedState(selected)
    val select by rememberUpdatedState(onSelect)
    PredictiveBackHandler(open) { events ->
        try { events.collect { back = it.progress }; open = false }
        catch (e: CancellationException) { back = 0f; throw e }
    }
    SharedTransitionLayout(Modifier.fillMaxSize()) {
        AnimatedContent(open, label = "index") { isOpen ->
            @Composable
            fun Modifier.shared(key: String) =
                sharedBounds(rememberSharedContentState(key), this@AnimatedContent)
            Box(Modifier.fillMaxSize()) {
                if (!isOpen) Row(
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp + lift)
                        .shared("shell")
                        .clip(RoundedCornerShape(50)).background(Orange)
                        // a black ring keeps it apart from the orange blocks it floats over
                        .border(3.dp, Black, RoundedCornerShape(50))
                        .animateContentSize()
                        .pointerInput(Unit) { detectTapGestures { back = 0f; open = true; haptic.performHapticFeedback(Hx.tick) } }
                        .pointerInput(tabs) {
                            var run = 0f
                            detectHorizontalDragGestures(onDragStart = { run = 0f }) { change, dx ->
                                change.consume()
                                run += dx
                                if (kotlin.math.abs(run) > 48.dp.toPx()) {
                                    val next = (current + if (run > 0) 1 else -1).coerceIn(tabs.indices)
                                    if (next != current) { select(next); haptic.performHapticFeedback(Hx.tick) }
                                    run = 0f
                                }
                            }
                        }
                        .padding(horizontal = 24.dp, vertical = 17.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(tabs[selected], Modifier.shared("tab$selected"), style = sans(900, 16.sp, Black, tracking = (-0.3).sp))
                    Spacer(Modifier.width(16.dp))
                    tabs.indices.forEach { i ->
                        val w by animateDpAsState(if (i == selected) 18.dp else 4.dp, label = "tick")
                        Box(Modifier.padding(start = 3.dp).size(w, 4.dp).background(Black))
                    }
                } else Column(
                    Modifier.fillMaxSize()
                        .graphicsLayer { val s = 1f - back * 0.1f; scaleX = s; scaleY = s }
                        .shared("shell")
                        .clip(RoundedCornerShape((back * 40).dp)).background(Black)
                        .pointerInput(Unit) { detectTapGestures { open = false } }
                        .systemBarsPadding().padding(horizontal = 18.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    tabs.forEachIndexed { i, name ->
                        val here = i == selected
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.25f)))
                        Row(
                            Modifier.fillMaxWidth()
                                .background(if (here) Orange else Black)
                                .pointerInput(i) { detectTapGestures { select(i); open = false; haptic.performHapticFeedback(Hx.open) } }
                                .padding(vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicText(name, Modifier.shared("tab$i"), style = sans(if (here) 900 else 300, 48.sp, if (here) Black else Paper, tracking = (-3).sp))
                            Spacer(Modifier.weight(1f))
                            TallHindi(listOf("घर", "खेल", "योजना", "संग्रहालय")[i], if (here) Black else Orange, 30.sp, Modifier.padding(end = 8.dp))
                        }
                    }
                }
            }
        }
    }
}
