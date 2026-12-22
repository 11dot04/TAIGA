package app.taiga

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * The Museum: the tab for everything that is not the day-to-day. Laid out as a strict Swiss grid
 * with hairline rules, live theme walls, cropped index numerals, and concise subtitles per room.
 */

private class Room(val key: String, val title: String, val line: String, val figure: String)

private val ROOMS = listOf(
    Room("pour", "The Pour", "All four of us, in dots. Tilt it, shake it, hold it.", "4"),
    Room("themes", "Themes", "Presets, spot inks and the others’ looks.", "+"),
    Room("walkie", "Walkie", "Six-second voice drops from Quick Settings.", "◉"),
    Room("vinyl", "Now playing", "What is spinning on the other three phones.", "◎"),
    Room("covers", "The covers", "Twenty group icons by era.", "20"),
    Room("shelf", "The shelf", "Everything filed, game by game.", "§"),
    Room("h2h", "Head to head", "Any two of the four across games.", "v"),
    Room("chain", "The chain", "Wrapped Party keepsake.", "∞"),
    Room("playlist", "The playlist", "Certified Noise, 17 tracks.", "17"),
    Room("forreal", "For Real", "23 October: pool, COD and WWE.", "8"),
    Room("about", "About TAIGA", "Four people, since 2017.", "’17"),
)

private fun wallColor(i: Int): Color = when (i % 6) {
    0 -> Orange
    1 -> Black
    2 -> Paper
    3 -> Orange
    4 -> Paper
    else -> Black
}

@Composable
fun MuseumScreen(active: Boolean, onOpen: (String) -> Unit) {
    val scroll = rememberScrollState()
    val hair = Black.copy(alpha = 0.22f)
    Column(Modifier.fillMaxSize().background(Paper).statusBarsPadding().verticalScroll(scroll)) {
        Box(Modifier.fillMaxWidth()) {
            DotMatrixField(
                Modifier.matchParentSize(),
                color = Black,
                alpha = 0.11f,
                spacing = 22.dp,
                dotRadius = 1.2.dp,
                withCross = false,
            )
            Column(Modifier.fillMaxWidth()) {
                Poster(listOf("THE", "MUSEUM"), Black, setOf(1))
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 18.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        "EVERYTHING ELSE, IN ${ROOMS.size} ROOMS.",
                        Modifier.weight(1f),
                        style = sans(700, 14.sp, Black, tracking = (-0.2).sp, line = 18.sp),
                    )
                    RegCross(16.dp, Orange, interactive = true)
                    Spacer(Modifier.width(10.dp))
                    BasicText("TGA", style = sans(800, 14.sp, Black, tracking = (-0.2).sp))
                }
                Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(1.dp).background(hair))
                SwissMetaRow(
                    listOf(
                        "INDEX" to "01 — ${ROOMS.size.toString().padStart(2, '0')}",
                        "EDITION" to ThemeState.active.resolvedPreset().label,
                        "ARCHIVE" to "SINCE 2017",
                    ),
                    ink = Black,
                    ruleColor = hair,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                )
            }
        }
        // 1 wide hero cell, then 5 balanced pairs (11 rooms total), divided by 1dp Swiss rules
        Column(Modifier.fillMaxWidth().background(hair).padding(vertical = 1.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Cell(0, Modifier.fillMaxWidth().height(250.dp), scroll, onOpen, wide = true)
            for (i in 1 until ROOMS.size step 2) {
                if (i + 1 < ROOMS.size) {
                    Row(Modifier.fillMaxWidth().height(216.dp), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                        Cell(i, Modifier.weight(1f).fillMaxHeight(), scroll, onOpen)
                        Cell(i + 1, Modifier.weight(1f).fillMaxHeight(), scroll, onOpen)
                    }
                } else {
                    Cell(i, Modifier.fillMaxWidth().height(216.dp), scroll, onOpen, wide = true)
                }
            }
        }
        Spacer(Modifier.height(96.dp))
    }
}

@Composable
private fun Cell(i: Int, modifier: Modifier, scroll: ScrollState, onOpen: (String) -> Unit, wide: Boolean = false) {
    val r = ROOMS[i]
    val haptic = LocalHapticFeedback.current
    val ctx = LocalContext.current
    var down by remember { mutableStateOf(false) }
    val grow by animateFloatAsState(
        targetValue = if (down) 1.14f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "figure",
    )
    val bg = wallColor(i)
    val ink = inkFor(bg)
    val figureColor = when {
        bg == Black -> Orange.copy(alpha = 0.92f)
        bg == Orange -> ink.copy(alpha = 0.18f)
        else -> Black.copy(alpha = 0.1f)
    }
    Box(
        modifier.clipToBounds().background(bg).pointerInput(r.key) {
            detectTapGestures(onPress = { down = true; tryAwaitRelease(); down = false }) {
                haptic.performHapticFeedback(Hx.open)
                Fresh.mark(ctx, r.key)
                onOpen(r.key)
            }
        },
    ) {
        if (bg == Black || wide) {
            DotMatrixField(
                Modifier.matchParentSize(),
                color = ink,
                alpha = if (bg == Black) 0.16f else 0.1f,
                spacing = 20.dp,
                dotRadius = 1.2.dp,
            )
        }
        // Cropped oversized index glyph anchored cleanly below the title band
        BasicText(
            r.figure,
            Modifier.align(Alignment.BottomEnd).wrapContentSize(unbounded = true).graphicsLayer {
                scaleX = grow; scaleY = grow
                translationX = 18.dp.toPx()
                translationY = 42.dp.toPx() - scroll.value * 0.04f
            },
            style = sans(900, if (wide) 196.sp else 164.sp, figureColor, tracking = (-10).sp),
            softWrap = false,
        )
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    (i + 1).toString().padStart(2, '0'),
                    Modifier.weight(1f),
                    style = sansNum(700, 11.sp, ink.copy(alpha = 0.72f), tracking = 1.sp),
                )
                if (r.key == "chain") NewTag("chain", onOrange = bg == Orange)
                if (r.key == "themes") {
                    BasicText("NEW", style = geo(700, 8.sp, ink, tracking = 0.8.sp))
                }
                Spacer(Modifier.width(8.dp))
                Arrow(Dir.NE, 18.dp, ink)
            }
            Spacer(Modifier.height(10.dp))
            BasicText(
                r.title,
                style = sans(800, if (wide) 34.sp else 26.sp, ink, tracking = (-1.1).sp, line = if (wide) 34.sp else 26.sp),
            )
            Spacer(Modifier.height(6.dp))
            BasicText(
                r.line,
                Modifier.fillMaxWidth(if (wide) 0.62f else 0.88f),
                style = sans(400, 12.sp, ink.copy(alpha = 0.78f), line = 16.sp),
                maxLines = 2,
            )
            if (r.key == "themes") {
                Spacer(Modifier.weight(1f))
                val pal = ThemeState.palette
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Box(Modifier.width(18.dp).height(10.dp).background(pal.accent))
                    Box(Modifier.width(12.dp).height(10.dp).background(pal.paper))
                    Box(Modifier.width(12.dp).height(10.dp).background(ink.copy(alpha = 0.35f)))
                }
            }
        }
    }
}
