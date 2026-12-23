package app.taiga

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Refined 2×2 Swiss Pulse board on Home: each friend's print mark (+, *, ×, ◎), full city & live
 * temperature, one-line status note, spinning track, or latest Walkie drop.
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
    val hair = ink.copy(alpha = 0.2f)
    var editing by remember { mutableStateOf(false) }
    var draft by remember(who, statuses) { mutableStateOf(who?.let { statuses[it]?.first } ?: "") }
    var skies by remember { mutableStateOf<Map<String, Sky>>(emptyMap()) }

    LaunchedEffect(places) {
        if (places.isNotEmpty()) {
            skies = withContext(Dispatchers.IO) { places.mapNotNull { (n, p) -> Weather.now(p)?.let { n to it } }.toMap() }
        }
    }

    fun saveStatus() {
        val me = who ?: return
        editing = false
        if (verified) Cloud.setStatus(me, draft)
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 26.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText("RIGHT", style = sans(300, 20.sp, ink, tracking = (-0.4).sp))
            BasicText("NOW", style = sans(800, 20.sp, ink, tracking = (-0.4).sp))
            Spacer(Modifier.width(8.dp))
            BasicText("/ 04", style = sansNum(400, 12.sp, ink.copy(alpha = 0.45f)))
            Spacer(Modifier.weight(1f))
            if (verified && who != null) {
                Row(
                    Modifier.pointerInput(Unit) {
                        detectTapGestures { haptic.performHapticFeedback(Hx.tick); editing = !editing }
                    }.padding(vertical = 4.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    if (!editing) PlusMark(8.dp, Orange) else CrossMark(8.dp, Orange)
                    BasicText(if (editing) "CANCEL" else "STATUS", style = geo(700, 9.sp, Orange, tracking = 1.sp))
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        if (editing && who != null) {
            Row(
                Modifier.fillMaxWidth().border(1.dp, Orange).padding(horizontal = 12.dp, vertical = 10.dp),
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
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier.background(Orange).pointerInput(draft) {
                        detectTapGestures { haptic.performHapticFeedback(Hx.open); saveStatus() }
                    }.padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    BasicText("POST", style = geo(700, 9.sp, OnAccent, tracking = 1.sp))
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        // Refined 2×2 Swiss board with CropCorners on your own card
        Column(Modifier.fillMaxWidth().border(1.dp, hair)) {
            ORDER.chunked(2).forEachIndexed { rowIdx, pair ->
                if (rowIdx > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(hair))
                Row(Modifier.fillMaxWidth()) {
                    pair.forEachIndexed { colIdx, name ->
                        if (colIdx > 0) Box(Modifier.width(1.dp).height(116.dp).background(hair))
                        val friendTheme = if (name == who) ThemeState.own else (themes[name] ?: defaultMemberTheme(name))
                        val accent = friendTheme.resolvedPalette().accent
                        val st = statuses[name]?.first?.takeIf { it.isNotBlank() }
                        val np = nowPlaying[name]
                        val drop = walkie[name]
                        val town = places[name]?.town?.takeIf { it.isNotBlank() }
                        val sky = skies[name]
                        val isMe = name == who

                        Box(
                            Modifier
                                .weight(1f)
                                .height(116.dp)
                                .pointerInput(name, drop != null, np != null) {
                                    detectTapGestures {
                                        haptic.performHapticFeedback(Hx.tick)
                                        when {
                                            drop != null && System.currentTimeMillis() - drop.at < 24 * 3600_000L -> onWalkie()
                                            np?.playing == true -> onVinyl()
                                            isMe && verified -> editing = true
                                        }
                                    }
                                },
                        ) {
                            if (isMe) {
                                CropCorners(accent, length = 7.dp, stroke = 1.5.dp, modifier = Modifier.fillMaxSize().padding(3.dp))
                            }
                            Column(
                                Modifier.fillMaxSize().padding(11.dp),
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        FriendMark(name, 10.dp, accent)
                                        Spacer(Modifier.width(6.dp))
                                        BasicText(name, Modifier.weight(1f), style = sans(800, 12.sp, ink, tracking = (-0.2).sp))
                                        if (sky != null) {
                                            BasicText("${sky.temp}°", style = sansNum(700, 11.sp, ink.copy(alpha = 0.78f)))
                                        }
                                    }
                                    if (town != null) {
                                        BasicText(
                                            town.uppercase(),
                                            style = geo(600, 7.5.sp, ink.copy(alpha = 0.48f), tracking = 0.6.sp),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                BasicText(
                                    st ?: if (isMe && verified) "Tap to set status" else "No status yet",
                                    style = if (st != null) sans(600, 12.5.sp, ink, line = 15.sp)
                                    else serifItalic(12.5.sp, ink.copy(alpha = 0.45f), line = 15.sp),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    when {
                                        np?.playing == true -> {
                                            RingMark(8.dp, accent, filledCentre = true)
                                            BasicText(
                                                np.title,
                                                Modifier.weight(1f),
                                                style = geo(600, 7.5.sp, accent, tracking = 0.4.sp),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        drop != null -> {
                                            RingMark(8.dp, ink.copy(alpha = 0.6f), filledCentre = false)
                                            BasicText(
                                                "DROP / ${ageShort(drop.at)}",
                                                Modifier.weight(1f),
                                                style = geo(600, 7.5.sp, ink.copy(alpha = 0.68f), tracking = 0.5.sp),
                                                maxLines = 1,
                                            )
                                        }
                                        sky != null -> {
                                            BasicText(
                                                sky.word,
                                                style = geo(600, 7.5.sp, ink.copy(alpha = 0.42f), tracking = 0.6.sp),
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(hair))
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
