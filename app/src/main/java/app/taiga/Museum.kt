package app.taiga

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
    val haptic = LocalHapticFeedback.current
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().background(Paper).statusBarsPadding().verticalScroll(rememberScrollState())) {
        Poster(listOf("THE", "MUSEUM"), Black, setOf(1))
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 26.dp), verticalAlignment = Alignment.Bottom) {
            BasicText("EVERYTHING ELSE, IN ${ROOMS.size} ROOMS.", Modifier.weight(1f), style = sans(700, 15.sp, Black, tracking = (-0.3).sp, line = 19.sp))
            BasicText("TGA", style = sans(800, 15.sp, Black, tracking = (-0.3).sp))
        }
        ROOMS.forEachIndexed { i, r ->
            val bg = when (i % 3) { 0 -> Paper; 1 -> Black; else -> Orange }
            val ink: Color = if (bg == Paper || bg == Orange) Black else Paper
            Column(
                Modifier.fillMaxWidth().background(bg)
                    .pointerInput(r.key) { detectTapGestures { haptic.performHapticFeedback(Hx.open); Fresh.mark(ctx, r.key); onOpen(r.key) } }
                    .padding(horizontal = 18.dp, vertical = 26.dp),
            ) {
                if (bg == Paper) {
                    Spacer(Modifier.fillMaxWidth().height(1.dp).background(Black.copy(alpha = 0.25f)))
                    Spacer(Modifier.height(18.dp))
                }
                Row(verticalAlignment = Alignment.Top) {
                    BasicText("${i + 1}.0", Modifier.weight(1f), style = sans(600, 11.sp, ink.copy(alpha = 0.6f), tracking = 1.2.sp))
                    Arrow(Dir.NE, 26.dp, if (bg == Black) Orange else ink)
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(r.title, style = sans(800, 40.sp, ink, tracking = (-1.8).sp, line = 38.sp))
                    if (r.key == "chain") { Spacer(Modifier.width(10.dp)); NewTag("chain", onOrange = bg == Orange) }
                }
                Spacer(Modifier.height(10.dp))
                BasicText(r.line, style = sans(400, 14.sp, ink.copy(alpha = 0.78f), tracking = (-0.1).sp, line = 19.sp))
            }
        }
        Spacer(Modifier.height(30.dp))
    }
}
