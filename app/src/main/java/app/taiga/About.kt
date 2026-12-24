package app.taiga

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * About TAIGA. The one place the hairline grid is used: a pale sheet ruled into cells, small tracked
 * type set into them, bracketed letters naming the columns of an index. Nothing else in the app is
 * this quiet, which is why it only lives here.
 */

private val HAIR get() = Black.copy(alpha = 0.2f)

@Composable
private fun Tiny(text: String, modifier: Modifier = Modifier, strong: Boolean = false) {
    BasicText(text, modifier, style = sans(if (strong) 800 else 500, 11.sp, Black, tracking = 0.6.sp, line = 14.sp))
}

@Composable
private fun GridRow(min: Dp, vararg cells: Pair<Float, @Composable BoxScope.() -> Unit>) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = min)) {
        cells.forEachIndexed { n, (wt, content) ->
            Box(
                Modifier.weight(wt).fillMaxHeight()
                    .drawBehind {
                        val s = 1.dp.toPx()
                        drawRect(HAIR, Offset(0f, size.height - s), Size(size.width, s))
                        if (n < cells.size - 1) drawRect(HAIR, Offset(size.width - s, 0f), Size(s, size.height))
                    }
                    .padding(10.dp),
                content = content,
            )
        }
    }
}

@Composable
private fun IndexLine(left: String, right: String) {
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        BasicText(left, Modifier.weight(1f), style = sans(800, 12.sp, Black, tracking = 0.2.sp, line = 15.sp))
        Tiny(right)
    }
}

@Composable
private fun Prose(text: String) {
    BasicText(text, style = sans(400, 13.sp, Black.copy(alpha = 0.85f), tracking = (-0.1).sp, line = 18.sp))
}

@Composable
fun AboutScreen(onTour: () -> Unit = {}, onNews: () -> Unit = {}, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(260)) }
    Box(
        Modifier.fillMaxSize().background(Paper)
            .graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 24.dp.toPx() }
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(top = 18.dp, bottom = 110.dp)) {
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(HAIR))
            GridRow(
                96.dp,
                1f to { Tiny("(A)") },
                2f to { Tiny("A COMPANION FOR FOUR PEOPLE.\nFILED SINCE 2017.", strong = true) },
            )
            GridRow(
                210.dp,
                1f to { BasicText("TAIGA", Modifier.align(Alignment.BottomStart), style = sans(300, 76.sp, Black, tracking = (-3.5).sp), softWrap = false) },
            )
            GridRow(
                110.dp,
                1f to { Tiny("(B)") },
                2f to { Column { PLAYERS.reversed().forEachIndexed { n, p -> IndexLine(p, "A${n + 1}") } } },
            )
            GridRow(
                110.dp,
                1f to { Tiny("(C)") },
                2f to {
                    Prose(
                        "TAIGA has been four people since 2017: ARYR, ARYK, NIKK and AYUR. " +
                            "The name stands for the Absurdly Irrelevant Gentlemen’s Association.",
                    )
                },
            )
            GridRow(
                110.dp,
                1f to { Tiny("(D)") },
                2f to {
                    Prose(
                        "The record so far is six seasons of pen-fighting on school desks, three titles each for NIKK and ARYR, " +
                            "and fifteen matchdays of Ludo, which ARYR won by a single point. " +
                            "Cutthroat Pool Season 1 ran from 8 Nov and has now closed; the full record sits under Games.",
                    )
                },
            )
            GridRow(
                110.dp,
                1f to { Tiny("(E)") },
                2f to {
                    Prose(
                        "This app keeps the rest: the plans for the next night, who is free on which day, " +
                            "twenty group icons and the stories from each game. ARYR built it in December 2026.",
                    )
                },
            )
            GridRow(
                64.dp,
                1f to { Tiny("(F)") },
                2f to {
                    Column(Modifier.fillMaxWidth().pointerInput(Unit) { detectTapGestures { Updater.next(ctx) } }) {
                        Tiny("VERSION ${Updater.versionName(ctx)}")
                        Spacer(Modifier.height(6.dp))
                        BasicText(updateLine(Updater.state), style = sans(800, 12.sp, Black, tracking = 0.2.sp, line = 15.sp))
                    }
                },
            )
            GridRow(
                320.dp,
                1f to { Tiny("(G)") },
                2f to {
                    Column {
                        Tiny("EVERY SCREEN", strong = true)
                        Spacer(Modifier.height(8.dp))
                        IndexLine("HOME", "STORIES, THE FOUR, PLAY")
                        IndexLine("GAMES", "EACH GAME, ITS LOG")
                        IndexLine("DOTS & BOXES", "GAMES, ASYNC 4 × 4")
                        IndexLine("DAILY WORD", "GAMES, 5-LETTER DAILY")
                        IndexLine("POOL 3D", "GAMES, 3D PHYSICS TABLE")
                        IndexLine("HAND CRICKET", "GAMES, OR PLAY ON HOME")
                        IndexLine("PLANS", "FREE DAYS, PITCHES, VOTES")
                        IndexLine("TICKETS", "PLANS, NEXT UP")
                        IndexLine("MUSEUM", "EVERYTHING ELSE")
                        IndexLine("THE POUR", "MUSEUM, ROOM 1")
                        IndexLine("THEMES", "MUSEUM, ROOM 2")
                        IndexLine("WALKIE", "MUSEUM, ROOM 3")
                        IndexLine("NOW PLAYING", "MUSEUM, ROOM 4")
                        IndexLine("SCRIBBLES", "MUSEUM, ARCHIVE")
                        IndexLine("THE SHELF", "MUSEUM, FILES")
                        IndexLine("HEAD TO HEAD", "MUSEUM, COMPARISONS")
                        IndexLine("THE CHAIN", "MUSEUM, KEEPSAKE")
                        IndexLine("THE PLAYLIST", "MUSEUM, 17 TRACKS")
                        IndexLine("FOR REAL", "MUSEUM, 23 OCT")
                        IndexLine("PROFILES", "TAP A FACE, SWIPE ON")
                    }
                },
            )
            GridRow(
                64.dp,
                1f to { Tiny("(H)") },
                2f to {
                    Column {
                        BasicText("TAKE THE TOUR AGAIN", Modifier.press("tour") { onTour() }, style = sans(800, 12.sp, Black, tracking = 0.2.sp, line = 15.sp))
                        Spacer(Modifier.height(10.dp))
                        BasicText("WHAT’S NEW", Modifier.press("news") { onNews() }, style = sans(800, 12.sp, Black, tracking = 0.2.sp, line = 15.sp))
                    }
                },
            )
            GridRow(
                64.dp,
                1f to { Tiny("TAIGA HOME", Modifier.align(Alignment.BottomStart), strong = true) },
                1f to { Tiny("DEC 2026", Modifier.align(Alignment.BottomEnd)) },
            )
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}
