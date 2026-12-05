package app.taiga

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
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
    Triple("Cutthroat Pool", "8–30 Nov", "pool"),
    Triple("Bingo", "7 Nov", "bingo"),
    Triple("Rock, Paper, Scissors", "10 Nov", "rps"),
    Triple("Real Cricket", "3 results", "cricket"),
    Triple("Pen-fighting, six seasons", "", "pfl"),
    Triple("Hand cricket", "", "handc"),
    Triple("Thumb-fighting", "", "digit"),
)

@Composable
fun ArchiveScreen(active: Boolean, onGame: (String) -> Unit, onForReal: () -> Unit) {
    StatusIcons(dark = active)
    var open by remember { mutableIntStateOf(-1) }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(Paper).statusBarsPadding().verticalScroll(rememberScrollState())) {
        Poster(listOf("SINCE", "TWENTY—", "SEVEN—", "TEEN"), Black, setOf(1, 3))
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 26.dp), verticalAlignment = Alignment.Bottom) {
            BasicText("EVERY COVER, AND EVERYTHING FILED SO FAR.", Modifier.weight(1f), style = sans(700, 15.sp, Black, tracking = (-0.3).sp, line = 19.sp))
            BasicText("TGA", style = sans(800, 15.sp, Black, tracking = (-0.3).sp))
        }
        Covers { open = it }
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 34.dp)) {
            Head("The", "shelf", Black)
            Spacer(Modifier.height(16.dp))
            SHELF.forEach { (a, b, k) ->
                Spacer(Modifier.fillMaxWidth().height(1.dp).background(Black.copy(alpha = 0.25f)))
                Row(
                    Modifier.fillMaxWidth().pointerInput(k) { detectTapGestures { if (k == "forreal") onForReal() else onGame(k) } }.padding(vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (k in GLYPHS) {
                        Glyph(k, 28.dp, Black)
                        Spacer(Modifier.width(14.dp))
                    }
                    BasicText(a, Modifier.weight(1f), style = sans(800, 18.sp, Black, tracking = (-0.4).sp))
                    BasicText(b.ifEmpty { "Not filed" }, style = sans(500, 13.sp, Black.copy(alpha = 0.6f)))
                }
            }
            Spacer(Modifier.height(30.dp))
        }
    }
    if (open >= 0) CoverDetail(open, { open = it }, onGame)
    }
}

/** One row-block of the mosaic: [kind] 0 = big tile left, 1 = big tile right, 2 = a row of three. */
private class MosaicBlock(val kind: Int, val ids: List<Int>)

private fun mosaicBlocks(n: Int): List<MosaicBlock> {
    val out = ArrayList<MosaicBlock>()
    var i = 0
    var k = 0
    while (i < n) {
        val left = n - i
        val kind = if (left < 3) 2 else k % 3
        val take = minOf(3, left)
        out.add(MosaicBlock(kind, (i until i + take).toList()))
        i += take
        k++
    }
    return out
}

/**
 * The covers as a mosaic, after the orange poster wall: one gutter everywhere, and a rhythm of one
 * big tile (two units square) beside two small ones, flipping sides, then a plain row of three.
 * The newest cover always opens the wall as the first big tile.
 */
@Composable
private fun Covers(onOpen: (Int) -> Unit) {
    val rows = remember { mosaicBlocks(COVERS.size) }
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.Bottom) {
            Box(Modifier.weight(1f)) { Head("The", "covers", Black) }
            BasicText("${COVERS.size} — NEWEST FIRST", style = sans(800, 11.sp, Black, tracking = 1.sp))
        }
        Spacer(Modifier.height(18.dp))
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
            val g = 4.dp
            val u = (maxWidth - g * 2) / 3
            val big = u * 2 + g
            Column(verticalArrangement = Arrangement.spacedBy(g)) {
                rows.forEach { b ->
                    when {
                        b.ids.size == 3 && b.kind < 2 -> {
                            val bigTile: @Composable () -> Unit = { CoverTile(b.ids[0], big, true, onOpen) }
                            val stack: @Composable () -> Unit = {
                                Column(verticalArrangement = Arrangement.spacedBy(g)) {
                                    CoverTile(b.ids[1], u, false, onOpen)
                                    CoverTile(b.ids[2], u, false, onOpen)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(g)) {
                                if (b.kind == 0) { bigTile(); stack() } else { stack(); bigTile() }
                            }
                        }
                        else -> Row(horizontalArrangement = Arrangement.spacedBy(g)) {
                            b.ids.forEach { CoverTile(it, u, false, onOpen) }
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
    val cv = COVERS[i]
    val bmp = assetBitmap("icons/${cv.id}.${if (cv.gif) "gif" else "jpg"}")
    Box(
        Modifier.fillMaxSize().background(Paper)
            .graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 28.dp.toPx() }
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 110.dp)) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f).background(Color(cv.bg)).clipToBounds()) {
                if (bmp != null) Image(bmp.asImageBitmap(), cv.t, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    "${(i + 1).toString().padStart(2, '0')} — ${COVERS.size}", Modifier.weight(1f),
                    style = sans(800, 12.sp, Black, tracking = 1.sp),
                )
                listOf("←" to -1, "→" to 1).forEach { (l, d) ->
                    Box(
                        Modifier.padding(start = 8.dp).border(1.5.dp, Black)
                            .pointerInput(d, i) { detectTapGestures { haptic.performHapticFeedback(Hx.tick); setOpen((i + d + COVERS.size) % COVERS.size) } }
                            .padding(horizontal = 18.dp, vertical = 8.dp),
                    ) { BasicText(l, style = sans(700, 16.sp, Black)) }
                }
            }
            Column(Modifier.padding(horizontal = 18.dp)) {
                BasicText(cv.t, style = sans(800, 40.sp, Black, tracking = (-1.8).sp, line = 37.sp))
                Spacer(Modifier.height(18.dp))
                Spacer(Modifier.fillMaxWidth().height(1.dp).background(Black.copy(alpha = 0.3f)))
                Spacer(Modifier.height(12.dp))
                LabelRow("SET:", cv.g, Black)
                if (cv.s.isNotEmpty()) { Spacer(Modifier.height(8.dp)); LabelRow("VER:", cv.s, Black) }
                if (i == 0) { Spacer(Modifier.height(8.dp)); LabelRow("NOW:", "Wearing this one", Black, strong = true) }
                if (cv.gif) { Spacer(Modifier.height(8.dp)); LabelRow("FMT:", "Moving; the still is shown here", Black) }
                if (cv.id == "736739dc") {
                    Spacer(Modifier.height(26.dp))
                    PullQuote(Quote(listOf("“Bhagwa " to false, "dp" to true, "”" to false), "Saffron display picture.", "ARYK", "Cover note · 30 Oct"), ink = Black, rule = Orange, size = 28)
                }
                if (cv.id == "e876d792") {
                    Spacer(Modifier.height(22.dp))
                    Box(Modifier.border(1.5.dp, Black).pointerInput(Unit) { detectTapGestures { onGame("pfl") } }.padding(horizontal = 16.dp, vertical = 11.dp)) {
                        BasicText("THEIR LEAGUE RECORD ↗", style = sans(700, 12.sp, Black, tracking = 0.8.sp))
                    }
                }
            }
        }
        BackPill({ setOpen(-1) }, Modifier.align(Alignment.BottomStart))
    }
}
