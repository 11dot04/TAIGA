package app.taiga

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Compact frosted-glass widgets sitting over the Home hero background (blurring the live Contours,
 * F1 Day Lap, India Map, Countdown, or Dot Grid directly behind them).
 */
@Composable
fun HomeHeroWidgets(
    haze: HazeState,
    who: String?,
    places: Map<String, Place>,
    nowPlaying: Map<String, NowPlaying>,
    walkie: Map<String, VoiceDrop>,
    onWalkie: () -> Unit,
    onVinyl: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ink = StageInk
    val glassBg = StageBg.copy(alpha = 0.42f)
    val glassBorder = ink.copy(alpha = 0.22f)
    val style = remember { HazeBlurStyle { blurRadius(18.dp) } }
    val shape = RoundedCornerShape(14.dp)
    val haptic = LocalHapticFeedback.current

    // Pick your own town first, or any friend's synced town
    val weatherPair = remember(who, places) {
        who?.let { places[it]?.let { p -> it to p } } ?: places.entries.firstOrNull()?.let { it.key to it.value }
    }
    var sky by remember(weatherPair?.second?.town) { mutableStateOf<Sky?>(null) }
    LaunchedEffect(weatherPair?.second) {
        val pl = weatherPair?.second ?: return@LaunchedEffect
        sky = withContext(Dispatchers.IO) { Weather.now(pl) }
    }

    val spinning = nowPlaying.values.filter { it.playing }.maxByOrNull { it.at }
    val latestDrop = walkie.values.maxByOrNull { it.at }

    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        // Weather glass widget
        Column(
            Modifier
                .weight(1f)
                .height(68.dp)
                .clip(shape)
                .hazeBlur(input = HazeInput.Backdrop(haze), style = style)
                .background(glassBg)
                .border(1.dp, glassBorder, shape)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                PlusMark(8.dp, Orange)
                Spacer(Modifier.width(6.dp))
                BasicText(
                    (weatherPair?.second?.town ?: "WEATHER").uppercase(),
                    Modifier.weight(1f),
                    style = geo(700, 8.sp, ink.copy(alpha = 0.7f), tracking = 0.8.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.Bottom) {
                BasicText(
                    sky?.let { "${it.temp}°" } ?: "—",
                    style = sansNum(800, 24.sp, ink, tracking = (-1).sp, line = 24.sp),
                )
                Spacer(Modifier.width(8.dp))
                BasicText(
                    sky?.word ?: (weatherPair?.first ?: "NO TOWN"),
                    style = geo(600, 8.sp, ink.copy(alpha = 0.65f), tracking = 0.8.sp),
                    maxLines = 1,
                )
            }
        }

        // Now Playing / Walkie glass widget
        Column(
            Modifier
                .weight(1f)
                .height(68.dp)
                .clip(shape)
                .hazeBlur(input = HazeInput.Backdrop(haze), style = style)
                .background(glassBg)
                .border(1.dp, glassBorder, shape)
                .pointerInput(spinning != null) {
                    detectTapGestures {
                        haptic.performHapticFeedback(Hx.tick)
                        if (spinning != null) onVinyl() else onWalkie()
                    }
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RingMark(9.dp, Orange, filledCentre = spinning != null)
                Spacer(Modifier.width(6.dp))
                BasicText(
                    if (spinning != null) "${spinning.by} / SPINNING" else "WALKIE",
                    Modifier.weight(1f),
                    style = geo(700, 8.sp, ink.copy(alpha = 0.7f), tracking = 0.8.sp),
                    maxLines = 1,
                )
            }
            if (spinning != null) {
                BasicText(
                    spinning.title,
                    style = sans(700, 14.sp, ink, tracking = (-0.2).sp, line = 16.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else if (latestDrop != null) {
                val mins = ((System.currentTimeMillis() - latestDrop.at) / 60_000L).coerceAtLeast(0L)
                val age = when { mins < 2 -> "NOW"; mins < 60 -> "${mins}M AGO"; mins < 1440 -> "${mins / 60}H AGO"; else -> "${mins / 1440}D AGO" }
                BasicText(
                    "${latestDrop.by} / $age",
                    style = sansNum(700, 14.sp, ink, tracking = (-0.2).sp),
                    maxLines = 1,
                )
            } else {
                BasicText(
                    "Drop a voice note",
                    style = sans(500, 13.sp, ink.copy(alpha = 0.6f)),
                    maxLines = 1,
                )
            }
        }
    }
}
