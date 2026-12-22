package app.taiga

import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.ScrollState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * The Museum: the tab for everything that is not the day-to-day. Each room is a band, and the bands
 * run paper, black, orange in the order the rest of the app does. Orange text is never set on the orange band.
 */

private class Room(val key: String, val title: String, val line: String)

private val ROOMS = listOf(
    Room("pour", "The Pour", "All four of us, in dots. Tilt it, shake it, hold it."),
    Room("walkie", "Walkie", "Quick Settings voice drops. Six seconds, no chat."),
    Room("vinyl", "Now playing", "What is spinning on the other three phones."),
    Room("covers", "The covers", "Twenty group icons, grouped by what they mark."),
    Room("shelf", "The shelf", "Everything filed so far, game by game."),
    Room("h2h", "Head to head", "Any two of the four, across the games."),
    Room("chain", "The chain", "Our Group Chain, a keepsake from the Wrapped Party."),
    Room("playlist", "The playlist", "Certified Noise, 17 tracks."),
    Room("forreal", "For Real", "The 23 October hangout: pool, COD and WWE."),
    Room("about", "About TAIGA", "Four people, since 2017."),
)

@Composable
fun MuseumScreen(active: Boolean, onOpen: (String) -> Unit) {
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().background(Paper).statusBarsPadding().verticalScroll(scroll)) {
        Poster(listOf("THE", "MUSEUM"), Black, setOf(1))
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 26.dp), verticalAlignment = Alignment.Bottom) {
            BasicText("EVERYTHING ELSE, IN ${ROOMS.size} ROOMS.", Modifier.weight(1f), style = sans(700, 15.sp, Black, tracking = (-0.3).sp, line = 19.sp))
            BasicText("TGA", style = sans(800, 15.sp, Black, tracking = (-0.3).sp))
        }
        // one wide cell, then pairs, then one wide cell to close; the gaps are the ruled lines
        Column(Modifier.fillMaxWidth().background(Grey).padding(vertical = 1.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Cell(0, Modifier.fillMaxWidth().height(260.dp), scroll, onOpen)
            for (i in 1 until ROOMS.lastIndex step 2) {
                Row(Modifier.fillMaxWidth().height(220.dp), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                    Cell(i, Modifier.weight(1f).fillMaxHeight(), scroll, onOpen)
                    Cell(i + 1, Modifier.weight(1f).fillMaxHeight(), scroll, onOpen)
                }
            }
            Cell(ROOMS.lastIndex, Modifier.fillMaxWidth().height(220.dp), scroll, onOpen)
        }
        Spacer(Modifier.height(96.dp))
    }
}

/** What is printed huge in each room, and the colour of its wall. */
private val FIGURES = listOf("4", "◉", "◎", "20", "§", "v", "∞", "17", "8", "’17")
private val WALLS = listOf(Orange, Black, Orange, Paper, Black, Paper, Orange, Black, Paper, Orange)

@Composable
private fun Cell(i: Int, modifier: Modifier, scroll: ScrollState, onOpen: (String) -> Unit) {
    val r = ROOMS[i]
    val haptic = LocalHapticFeedback.current
    val ctx = LocalContext.current
    var down by remember { mutableStateOf(false) }
    val grow by animateFloatAsState(if (down) 1.18f else 1f, spring(dampingRatio = 0.6f), label = "figure")
    val bg = WALLS[i]
    val ink = if (bg == Black) Paper else Black
    Box(
        modifier.clipToBounds().background(bg).pointerInput(r.key) {
            detectTapGestures(onPress = { down = true; tryAwaitRelease(); down = false }) {
                haptic.performHapticFeedback(Hx.open); Fresh.mark(ctx, r.key); onOpen(r.key)
            }
        },
    ) {
        // the figure runs off the corner and drifts a little slower than the page
        BasicText(
            FIGURES[i],
            Modifier.align(Alignment.BottomEnd).wrapContentSize(unbounded = true).graphicsLayer {
                scaleX = grow; scaleY = grow
                translationX = 24.dp.toPx()
                translationY = 56.dp.toPx() - scroll.value * 0.05f
            },
            style = sans(900, 210.sp, if (bg == Black) Orange else Black.copy(alpha = if (bg == Paper) 1f else 0.9f), tracking = (-12).sp),
            softWrap = false,
        )
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText("${i + 1}.0", Modifier.weight(1f), style = sans(600, 11.sp, ink, tracking = 1.2.sp))
                if (r.key == "chain") NewTag("chain", onOrange = bg == Orange)
                Spacer(Modifier.width(8.dp))
                Arrow(Dir.NE, 20.dp, ink)
            }
            Spacer(Modifier.height(10.dp))
            // a patch of wall behind the words keeps them clear of the figure
            BasicText(r.title, Modifier.background(bg), style = sans(900, 30.sp, ink, tracking = (-1.2).sp, line = 30.sp))
            if (i == 0) BasicText(r.line, Modifier.padding(top = 8.dp).fillMaxWidth(0.6f), style = sans(500, 14.sp, ink, line = 19.sp))
        }
    }
}
