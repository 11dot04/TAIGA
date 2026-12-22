package app.taiga

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.offset
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Decodes an asset off the main thread. GIFs give their first frame. */
@Composable
fun assetBitmap(path: String, sample: Int = 1): Bitmap? {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val o = BitmapFactory.Options().apply { inSampleSize = sample }
                ctx.assets.open(path).use { BitmapFactory.decodeStream(it, null, o) }
            }.getOrNull()
        }
    }
    return bmp
}

private val SHELF = listOf(
    Triple("The 23 October hangout", "Pool, COD, WWE", "forreal"),
    Triple("Ludo, Season 01", "15 matchdays", "ludo"),
    Triple("One night, four games", "29 Nov", "race1"),
    Triple("Cutthroat Pool", "From 8 Nov", "pool"),
    Triple("Bingo", "7 Nov", "bingo"),
    Triple("Rock, Paper, Scissors", "10 Nov", "rps"),
    Triple("Real Cricket", "3 results", "cricket"),
    Triple("Duel series, Call of Duty", "11 fixtures", "duel"),
    Triple("Pen-fighting, six seasons", "", "pfl"),
    Triple("Hand cricket", "", "handc"),
    Triple("Thumb-fighting", "", "digit"),
)

/** The covers: every group icon, in four pieces, with the detail view on top. */
@Composable
fun CoversRoom(onBack: () -> Unit, onGame: (String) -> Unit) {
    var open by remember { mutableIntStateOf(-1) }
    BackHandler(enabled = open < 0, onBack = onBack)
    Box(Modifier.fillMaxSize().background(Black).pointerInput(Unit) { detectTapGestures { } }) {
        Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 110.dp)) {
            Poster(listOf("SINCE", "TWENTY—", "SEVEN—", "TEEN"), Paper, setOf(1, 3))
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 26.dp), verticalAlignment = Alignment.Bottom) {
                BasicText("EVERY COVER, FILED.", Modifier.weight(1f), style = sans(700, 15.sp, Paper, tracking = (-0.3).sp, line = 19.sp))
                BasicText("TGA", style = sans(800, 15.sp, Paper, tracking = (-0.3).sp))
            }
            Modules { open = it }
        }
        if (open < 0) BackPill(onBack, Modifier.align(Alignment.BottomStart))
        if (open >= 0) CoverDetail(open, { open = it }, onGame)
    }
}

/** Everything filed so far, game by game. */
@Composable
fun ShelfRoom(onBack: () -> Unit, onGame: (String) -> Unit, onForReal: () -> Unit) {
    BackHandler(onBack = onBack)
    Box(Modifier.fillMaxSize().background(Black).pointerInput(Unit) { detectTapGestures { } }) {
        Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(top = 24.dp, bottom = 120.dp, start = 18.dp, end = 18.dp)) {
            Head("The", "shelf", Paper, no = "1.0")
            Spacer(Modifier.height(16.dp))
            SHELF.forEach { (a, b, k) ->
                Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.25f)))
                Row(
                    Modifier.fillMaxWidth().pointerInput(k) { detectTapGestures { if (k == "forreal") onForReal() else onGame(k) } }.padding(vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (k in GLYPHS) {
                        Glyph(k, 28.dp, Paper)
                        Spacer(Modifier.width(14.dp))
                    }
                    BasicText(a, Modifier.weight(1f), style = sans(800, 18.sp, Paper, tracking = (-0.4).sp))
                    BasicText(b.ifEmpty { "Not filed" }, style = sans(500, 13.sp, Paper.copy(alpha = 0.6f)))
                }
            }
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}

private fun ix(id: String) = COVERS.indexOfFirst { it.id == id }

/** The three covers that mark the group's age: Since 2017, Nine Years Strong, 10 Years On. */
private val MILE = listOf("9158839f", "262c16ef", "d6f2a6de")
private val MARKS = listOf("cf552336", "4e770d2f", "736739dc")

/**
 * The covers, as four unlike pieces under one palette, the way the orange poster wall is a set of
 * different ideas and not one grid: huge overlapping numerals for the milestones, a plain captioned
 * grid for the pairs, a running index for the editions, and a dark strip for the marks.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Modules(onOpen: (Int) -> Unit) {
    val rewind = remember { COVERS.indices.filter { COVERS[it].g == "Rewind" } }
    val editions = remember { COVERS.indices.filter { COVERS[it].g == "Editions" && COVERS[it].id !in MILE } }
    val g = 4.dp
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        // 1.0 Milestones: Vignelli-style numerals, black over paper on orange, bleeding off the edges.
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.Bottom) {
            Box(Modifier.weight(1f)) { Head("The", "milestones", Paper, no = "1.0") }
            BasicText("${COVERS.size} COVERS IN ALL", style = sans(800, 11.sp, Paper, tracking = 1.sp))
        }
        Spacer(Modifier.height(18.dp))
        BoxWithConstraints(Modifier.fillMaxWidth().background(Orange).clipToBounds()) {
            val w = maxWidth
            val fs = with(LocalDensity.current) { (w * 0.78f).toSp() }
            Box(Modifier.fillMaxWidth().height(w * 0.9f)) {
                BasicText(
                    "9", Modifier.align(Alignment.BottomStart).offset(x = -(w * 0.04f)),
                    style = sans(900, fs, Black, tracking = (-fs.value * 0.06f).sp, line = fs * 0.8f), softWrap = false,
                )
                BasicText(
                    "10", Modifier.align(Alignment.TopEnd).offset(x = w * 0.07f, y = -(w * 0.08f)),
                    style = sans(900, fs, Paper, tracking = (-fs.value * 0.08f).sp, line = fs * 0.8f), softWrap = false,
                )
                BasicText(
                    "SINCE 2017\nNINE YEARS STRONG\n10 YEARS ON", Modifier.align(Alignment.TopStart).padding(18.dp),
                    style = sans(800, 11.sp, Paper, tracking = 0.8.sp, line = 14.sp),
                )
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)) {
            val u = (maxWidth - g * 2) / 3
            Row(horizontalArrangement = Arrangement.spacedBy(g)) {
                MILE.forEach { id ->
                    val i = ix(id)
                    Column(Modifier.width(u)) {
                        CoverTile(i, u, false, onOpen)
                        Spacer(Modifier.height(6.dp))
                        BasicText(COVERS[i].t, style = sans(700, 11.sp, Paper, tracking = (-0.1).sp, line = 13.sp))
                    }
                }
            }
        }

        // 2.0 Rewind: the six pairs, one cover each, with the pair named under it.
        Spacer(Modifier.height(30.dp))
        Column(Modifier.padding(horizontal = 18.dp)) {
            Head("The", "rewind", Paper, no = "2.0")
            Spacer(Modifier.height(16.dp))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val u = (maxWidth - g * 2) / 3
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    rewind.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(g)) {
                            row.forEach { i ->
                                Column(Modifier.width(u)) {
                                    CoverTile(i, u, false, onOpen)
                                    Spacer(Modifier.height(6.dp))
                                    BasicText(COVERS[i].t, style = sans(800, 12.sp, Paper, tracking = (-0.2).sp, line = 14.sp))
                                    BasicText(COVERS[i].s, style = sans(400, 11.sp, Paper.copy(alpha = 0.6f), line = 14.sp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3.0 Editions: a running index in large type, each title with its number, every one a link.
        Spacer(Modifier.height(36.dp))
        Column(Modifier.padding(horizontal = 18.dp)) {
            Head("The", "editions", Paper, no = "3.0")
            Spacer(Modifier.height(16.dp))
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.25f)))
            Spacer(Modifier.height(14.dp))
            FlowRow(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                editions.forEachIndexed { n, i ->
                    Row(
                        Modifier.pointerInput(i) { detectTapGestures { onOpen(i) } }.padding(end = 14.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        BasicText(COVERS[i].t, style = sans(if (n % 2 == 0) 800 else 300, 26.sp, Paper, tracking = (-0.9).sp, line = 30.sp))
                        BasicText("${n + 1}", Modifier.padding(start = 2.dp, top = 3.dp), style = sans(800, 10.sp, Orange))
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.25f)))
        }

        // 4.0 Marks: the small ones, on a dark strip.
        Spacer(Modifier.height(36.dp))
        Column(Modifier.fillMaxWidth().background(Black).padding(horizontal = 18.dp, vertical = 30.dp)) {
            Head("The", "marks", Paper, no = "4.0")
            Spacer(Modifier.height(18.dp))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val u = (maxWidth - g * 2) / 3
                Row(horizontalArrangement = Arrangement.spacedBy(g)) {
                    MARKS.forEach { id ->
                        val i = ix(id)
                        Column(Modifier.width(u)) {
                            Box(Modifier.border(1.dp, Paper.copy(alpha = 0.4f))) { CoverTile(i, u, false, onOpen) }
                            Spacer(Modifier.height(6.dp))
                            BasicText(COVERS[i].t, style = sans(700, 11.sp, Paper, line = 13.sp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CoverTile(i: Int, size: Dp, big: Boolean, onOpen: (Int) -> Unit) {
    val cv = COVERS[i]
    val bmp = if (big) assetBitmap("icons/${cv.id}.${if (cv.gif) "gif" else "jpg"}", 2) else assetBitmap("icons/${cv.id}_s.jpg")
    Box(
        Modifier.size(size).background(Color(cv.bg)).clipToBounds()
            .pointerInput(i) { detectTapGestures { onOpen(i) } },
    ) { if (bmp != null) Image(bmp.asImageBitmap(), cv.t, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
}

/** A single cover, full width, with its details in the label column. Arrows step through the set. */
@Composable
private fun CoverDetail(start: Int, setOpen: (Int) -> Unit, onGame: (String) -> Unit) {
    BackHandler { setOpen(-1) }
    val haptic = LocalHapticFeedback.current
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(240)) }
    val i = start
    val reed = remember { Animatable(0.12f) }
    LaunchedEffect(i) { reed.snapTo(0.12f); reed.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) }
    val cv = COVERS[i]
    val bmp = assetBitmap("icons/${cv.id}.${if (cv.gif) "gif" else "jpg"}")
    Box(
        Modifier.fillMaxSize().background(Black)
            .graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 28.dp.toPx() }
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 110.dp)) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f).background(Color(cv.bg)).clipToBounds()) {
                if (bmp != null) Image(
                    bmp.asImageBitmap(), cv.t,
                    Modifier.fillMaxSize().then(if (reed.value < 0.999f) Modifier.reeded(22f, { reed.value }) else Modifier),
                    contentScale = ContentScale.Crop,
                )
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    "${(i + 1).toString().padStart(2, '0')} — ${COVERS.size}", Modifier.weight(1f),
                    style = sans(800, 12.sp, Paper, tracking = 1.sp),
                )
                listOf("←" to -1, "→" to 1).forEach { (l, d) ->
                    Box(
                        Modifier.padding(start = 8.dp).border(1.5.dp, Paper)
                            .pointerInput(d, i) { detectTapGestures { haptic.performHapticFeedback(Hx.tick); setOpen((i + d + COVERS.size) % COVERS.size) } }
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                    ) { Arrow(if (d < 0) Dir.W else Dir.E, 28.dp, Paper) }
                }
            }
            Column(Modifier.padding(horizontal = 18.dp)) {
                BasicText(cv.t, style = sans(800, 40.sp, Paper, tracking = (-1.8).sp, line = 37.sp))
                Spacer(Modifier.height(18.dp))
                Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.3f)))
                Spacer(Modifier.height(12.dp))
                LabelRow("SET:", cv.g, Paper)
                if (cv.s.isNotEmpty()) { Spacer(Modifier.height(8.dp)); LabelRow("VER:", cv.s, Paper) }
                if (i == 0) { Spacer(Modifier.height(8.dp)); LabelRow("NOW:", "Wearing this one", Paper, strong = true) }
                if (cv.gif) { Spacer(Modifier.height(8.dp)); LabelRow("FMT:", "Moving; the still is shown here", Paper) }
                if (cv.id == "736739dc") {
                    Spacer(Modifier.height(26.dp))
                    PullQuote(Quote(listOf("“Bhagwa " to false, "dp" to true, "”" to false), "ARYK", "Cover note · 30 Oct"), ink = Paper, rule = Orange, size = 28)
                }
                if (cv.id == "e876d792") {
                    Spacer(Modifier.height(22.dp))
                    Box(Modifier.border(1.5.dp, Paper).pointerInput(Unit) { detectTapGestures { onGame("pfl") } }.padding(horizontal = 16.dp, vertical = 11.dp)) {
                        ArrowLabel("THEIR LEAGUE RECORD", Dir.NE, sans(700, 12.sp, Paper, tracking = 0.8.sp), Paper)
                    }
                }
            }
        }
        BackPill({ setOpen(-1) }, Modifier.align(Alignment.BottomStart))
    }
}
