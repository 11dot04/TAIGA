package app.taiga

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Museum archive of past daily scribble sheets. Shows only days that actually have drawings on them.
 */
@Composable
fun ScribbleArchiveScreen(verified: Boolean, onOpenToday: () -> Unit, onBack: () -> Unit) {
    BackHandler {
        onBack()
    }
    var sheets by remember { mutableStateOf<List<Pair<String, List<Stroke4>>>>(emptyList()) }
    var picked by remember { mutableStateOf<Pair<String, List<Stroke4>>?>(null) }

    DisposableEffect(verified) {
        val stop = if (verified) Cloud.listenAllSketches { sheets = it } else null
        onDispose { stop?.invoke() }
    }

    val bg = SheetBg
    val ink = SheetInk
    val hair = ink.copy(alpha = 0.22f)

    Box(Modifier.fillMaxSize().background(bg).pointerInput(Unit) { detectTapGestures { } }) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 112.dp),
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 22.dp)) {
                BasicText("MUSEUM / ARCHIVE", style = geo(700, 10.sp, Orange, tracking = 1.4.sp))
                Spacer(Modifier.height(6.dp))
                BasicText("SCRIBBLES", style = sans(900, 52.sp, ink, tracking = (-2.2).sp, line = 48.sp))
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(
                        when {
                            !verified -> "Claim your name to see the archived sheets."
                            sheets.isEmpty() -> "No drawn sheets filed yet."
                            else -> "${sheets.size} ${if (sheets.size == 1) "sheet" else "sheets"} with drawings."
                        },
                        Modifier.weight(1f),
                        style = sans(500, 14.sp, ink.copy(alpha = 0.72f)),
                    )
                    Spacer(Modifier.width(12.dp))
                    Box(
                        Modifier
                            .border(1.dp, ink)
                            .pointerInput(Unit) { detectTapGestures { onOpenToday() } }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        ArrowLabel("TODAY", Dir.E, geo(700, 9.sp, ink, tracking = 1.sp), ink, 14.dp)
                    }
                }
            }

            if (sheets.isNotEmpty()) {
                val rows = sheets.chunked(2)
                Column(Modifier.fillMaxWidth().background(hair).padding(vertical = 1.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    rows.forEach { pair ->
                        Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                            pair.forEach { (day, strokes) ->
                                val authors = strokes.map { it.by }.distinct()
                                Column(
                                    Modifier
                                        .weight(1f)
                                        .background(bg)
                                        .pointerInput(day) { detectTapGestures { picked = day to strokes } }
                                        .padding(12.dp),
                                ) {
                                    SketchCanvas(
                                        strokes = strokes,
                                        modifier = Modifier.fillMaxWidth().aspectRatio(1f).background(BrandBlack).border(1.dp, hair),
                                        dotSize = 10f,
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        BasicText(day, Modifier.weight(1f), style = sansNum(800, 12.sp, ink, tracking = (-0.2).sp))
                                        BasicText("${strokes.size}", style = sansNum(500, 11.sp, ink.copy(alpha = 0.5f)))
                                    }
                                    Spacer(Modifier.height(3.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        authors.forEach { n ->
                                            BasicText(n, style = geo(700, 8.sp, inkOf(n).let { if (bg == BrandPaper && n == "NIKK") BrandBlack else it }, tracking = 0.5.sp))
                                        }
                                    }
                                }
                            }
                            if (pair.size == 1) {
                                Box(Modifier.weight(1f).fillMaxSize().background(bg))
                            }
                        }
                    }
                }
            }
        }

        // Full-screen sheet inspection overlay
        picked?.let { (day, strokes) ->
            BackHandler { picked = null }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(BrandBlack.copy(alpha = 0.94f))
                    .pointerInput(Unit) { detectTapGestures { picked = null } },
                contentAlignment = Alignment.Center,
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        BasicText(day, Modifier.weight(1f), style = sansNum(900, 26.sp, BrandPaper, tracking = (-0.8).sp))
                        BasicText("CLOSE", style = geo(700, 10.sp, Orange, tracking = 1.sp))
                    }
                    Spacer(Modifier.height(14.dp))
                    SketchCanvas(
                        strokes = strokes,
                        modifier = Modifier.fillMaxWidth().aspectRatio(1f).background(BrandBlack).border(1.dp, BrandPaper.copy(alpha = 0.25f)),
                        dotSize = 10f,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        strokes.map { it.by }.distinct().forEach { n ->
                            BasicText(n, style = sans(800, 11.sp, inkOf(n), tracking = 0.6.sp))
                        }
                    }
                }
            }
        }

        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}

@Composable
private fun SketchCanvas(strokes: List<Stroke4>, modifier: Modifier, dotSize: Float) {
    Canvas(modifier.clipToBounds()) {
        val k = size.width / 1000f
        strokes.forEach { s ->
            val ink = inkOf(s.by)
            val dots = dotsOf(s.points)
            var i = 0
            while (i + 1 < dots.size) {
                drawCircle(ink, dotSize * k, Offset(dots[i] * k, dots[i + 1] * k))
                i += 2
            }
        }
    }
}
