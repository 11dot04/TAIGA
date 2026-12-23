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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Low-pressure 4-column Swiss Pulse strip on Home: everyone's accent bar, town, current track,
 * latest Walkie voice drop, and a one-line status mode you can update in a single tap.
 */
@Composable
fun HomePulse(
    who: String?,
    verified: Boolean,
    places: Map<String, Place>,
    walkie: Map<String, VoiceDrop>,
    nowPlaying: Map<String, NowPlaying>,
    statuses: Map<String, Pair<String, Long>>,
    onWalkie: () -> Unit,
    onVinyl: () -> Unit,
) {
    val themes = LocalThemes.current
    val haptic = LocalHapticFeedback.current
    val ink = StageInk
    val hair = ink.copy(alpha = 0.18f)
    var editing by remember { mutableStateOf(false) }
    var draft by remember(who, statuses) { mutableStateOf(who?.let { statuses[it]?.first } ?: "") }

    fun saveStatus() {
        val me = who ?: return
        editing = false
        if (verified) Cloud.setStatus(me, draft)
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText("RIGHT", style = sans(300, 18.sp, ink, tracking = (-0.3).sp))
            BasicText("NOW", style = sans(800, 18.sp, ink, tracking = (-0.3).sp))
            Spacer(Modifier.weight(1f))
            if (verified && who != null) {
                BasicText(
                    if (editing) "CANCEL" else "SET STATUS",
                    Modifier.pointerInput(Unit) {
                        detectTapGestures {
                            haptic.performHapticFeedback(Hx.tick)
                            editing = !editing
                        }
                    }.padding(vertical = 4.dp, horizontal = 6.dp),
                    style = geo(700, 9.sp, Orange, tracking = 1.sp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))

        if (editing && who != null) {
            Row(
                Modifier.fillMaxWidth().border(1.dp, Orange).padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = draft,
                    onValueChange = { if (it.length <= 60) draft = it },
                    singleLine = true,
                    textStyle = sans(600, 13.sp, ink),
                    cursorBrush = SolidColor(Orange),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { saveStatus() }),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        Box {
                            if (draft.isEmpty()) BasicText("Free after 10, cramming till Fri…", style = sans(400, 13.sp, ink.copy(alpha = 0.4f)))
                            inner()
                        }
                    },
                )
                Spacer(Modifier.width(8.dp))
                BasicText(
                    "POST",
                    Modifier.background(Orange).pointerInput(draft) {
                        detectTapGestures { haptic.performHapticFeedback(Hx.open); saveStatus() }
                    }.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = geo(700, 9.sp, OnAccent, tracking = 1.sp),
                )
            }
            Spacer(Modifier.height(10.dp))
        }

        // 2 × 2 Swiss grid so every friend has room for town, track, walkie & status without cramping
        Column(Modifier.fillMaxWidth().border(1.dp, hair)) {
            ORDER.chunked(2).forEachIndexed { rowIdx, pair ->
                if (rowIdx > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(hair))
                Row(Modifier.fillMaxWidth()) {
                    pair.forEachIndexed { colIdx, name ->
                        if (colIdx > 0) Box(Modifier.width(1.dp).height(108.dp).background(hair))
                        val friendTheme = if (name == who) ThemeState.own else (themes[name] ?: defaultMemberTheme(name))
                        val accent = friendTheme.resolvedPalette().accent
                        val st = statuses[name]?.first?.takeIf { it.isNotBlank() }
                        val np = nowPlaying[name]
                        val drop = walkie[name]
                        val town = places[name]?.town?.takeIf { it.isNotBlank() }

                        Column(
                            Modifier
                                .weight(1f)
                                .height(108.dp)
                                .pointerInput(name, drop != null, np != null) {
                                    detectTapGestures {
                                        haptic.performHapticFeedback(Hx.tick)
                                        when {
                                            drop != null && System.currentTimeMillis() - drop.at < 24 * 3600_000L -> onWalkie()
                                            np?.playing == true -> onVinyl()
                                            name == who && verified -> editing = true
                                        }
                                    }
                                }
                                .padding(10.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(width = 14.dp, height = 6.dp).background(accent))
                                Spacer(Modifier.width(6.dp))
                                BasicText(name, Modifier.weight(1f), style = sans(800, 12.sp, ink, tracking = (-0.2).sp))
                                if (town != null) {
                                    BasicText(town.take(8).uppercase(), style = geo(600, 7.sp, ink.copy(alpha = 0.5f), tracking = 0.6.sp), maxLines = 1)
                                }
                            }
                            BasicText(
                                st ?: "Quiet right now",
                                style = sans(if (st != null) 600 else 400, 12.sp, ink.copy(alpha = if (st != null) 0.92f else 0.42f), line = 15.sp),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (np?.playing == true) {
                                    BasicText(
                                        "◎ ${np.title}",
                                        Modifier.weight(1f),
                                        style = geo(600, 8.sp, accent, tracking = 0.4.sp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                } else if (drop != null) {
                                    BasicText(
                                        "◉ ${ageShort(drop.at)}",
                                        Modifier.weight(1f),
                                        style = geo(600, 8.sp, ink.copy(alpha = 0.68f), tracking = 0.5.sp),
                                        maxLines = 1,
                                    )
                                } else {
                                    BasicText("—", Modifier.weight(1f), style = geo(600, 8.sp, ink.copy(alpha = 0.3f)))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun ageShort(at: Long): String {
    val mins = ((System.currentTimeMillis() - at) / 60_000L).coerceAtLeast(0L)
    return when {
        mins < 2 -> "NOW"
        mins < 60 -> "${mins}M"
        mins < 1440 -> "${mins / 60}H"
        else -> "${mins / 1440}D"
    }
}
