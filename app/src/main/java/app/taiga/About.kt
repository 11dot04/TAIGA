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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * About TAIGA. The one place the hairline grid is used: a pale sheet ruled into cells, small tracked
 * type set into them, bracketed letters naming the columns of an index. Nothing else in the app is
 * this quiet, which is why it only lives here.
 */

private val HAIR = Black.copy(alpha = 0.2f)

@Composable
private fun Tiny(text: String, modifier: Modifier = Modifier, strong: Boolean = false) {
    BasicText(text, modifier, style = sans(if (strong) 800 else 500, 11.sp, Black, tracking = 0.6.sp, line = 14.sp))
}

@Composable
private fun GridRow(h: Dp, vararg cells: Pair<Float, @Composable BoxScope.() -> Unit>) {
    Row(Modifier.fillMaxWidth().height(h)) {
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

private val FILED = listOf(
    "LUDO, SEASON 01",
    "PEN-FIGHTING LEAGUE, SIX SEASONS",
    "CUTTHROAT POOL",
    "BINGO",
    "ROCK, PAPER, SCISSORS",
    "REAL CRICKET",
    "HAND CRICKET",
    "THUMB-FIGHTING",
)

@Composable
fun AboutScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    StatusIcons(dark = true)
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
                (PLAYERS.size * 19 + 26).dp,
                1f to { Tiny("(B)") },
                2f to {
                    Column {
                        PLAYERS.reversed().forEachIndexed { n, p -> IndexLine(p, "A${n + 1}") }
                    }
                },
            )
            GridRow(
                (FILED.size * 19 + 26).dp,
                1f to { Tiny("(C)") },
                2f to {
                    Column {
                        FILED.forEachIndexed { n, t -> IndexLine(t, "B${n + 1}") }
                    }
                },
            )
            GridRow(
                120.dp,
                1f to { Column(Modifier.align(Alignment.BottomStart)) {
                    BasicText("20", style = sans(300, 44.sp, Black, tracking = (-1.6).sp, line = 44.sp))
                    Tiny("COVERS")
                } },
                1f to { Column(Modifier.align(Alignment.BottomStart)) {
                    BasicText("6", style = sans(300, 44.sp, Black, tracking = (-1.6).sp, line = 44.sp))
                    Tiny("PEN-FIGHTING\nSEASONS")
                } },
                1f to { Column(Modifier.align(Alignment.BottomStart)) {
                    BasicText("15", style = sans(300, 44.sp, Black, tracking = (-1.6).sp, line = 44.sp))
                    Tiny("LUDO\nMATCHDAYS")
                } },
            )
            GridRow(
                72.dp,
                1f to { Tiny("BUILT BY ARYR FOR THE GROUP.", Modifier.align(Alignment.BottomStart)) },
            )
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}
