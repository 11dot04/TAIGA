package app.taiga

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
    Column(Modifier.fillMaxSize().background(Paper).statusBarsPadding().verticalScroll(rememberScrollState())) {
        Poster(listOf("SINCE", "TWENTY—", "SEVEN—", "TEEN"), Black, setOf(1, 3))
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 26.dp), verticalAlignment = Alignment.Bottom) {
            BasicText("EVERY COVER, AND EVERYTHING FILED SO FAR.", Modifier.weight(1f), style = sans(700, 15.sp, Black, tracking = (-0.3).sp, line = 19.sp))
            BasicText("TGA", style = sans(800, 15.sp, Black, tracking = (-0.3).sp))
        }
        Covers(onGame)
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
}

@Composable
private fun Covers(onGame: (String) -> Unit) {
    val pager = rememberPagerState { COVERS.size }
    val strip = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val cur = pager.currentPage
    LaunchedEffect(cur) { strip.animateScrollToItem((cur - 1).coerceAtLeast(0)) }
    val c = COVERS[cur]
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Column(Modifier.padding(horizontal = 18.dp)) { Head("The", "covers", Black) }
        Spacer(Modifier.height(18.dp))
        HorizontalPager(pager, Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 18.dp), pageSpacing = 12.dp) { i ->
            val offset = (pager.currentPage - i) + pager.currentPageOffsetFraction
            val bmp = assetBitmap("icons/${COVERS[i].id}.${if (COVERS[i].gif) "gif" else "jpg"}")
            Box(
                Modifier.fillMaxWidth().aspectRatio(1f)
                    .graphicsLayer {
                        // a page lifting away: it tilts about its far edge and fades a little
                        val t = offset.coerceIn(-1f, 1f)
                        transformOrigin = TransformOrigin(if (t > 0) 1f else 0f, 0.5f)
                        rotationY = -t * 24f
                        cameraDistance = 14f * density
                        alpha = 1f - 0.35f * abs(t)
                    }
                    .background(Color(COVERS[i].bg))
                    .clipToBounds(),
            ) {
                if (bmp != null) Image(bmp.asImageBitmap(), COVERS[i].t, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText("${(cur + 1).toString().padStart(2, '0')} — ${COVERS.size}", Modifier.weight(1f), style = sans(800, 12.sp, Black, tracking = 1.sp))
            listOf("←" to -1, "→" to 1).forEach { (l, d) ->
                Box(
                    Modifier.padding(start = 8.dp).border(1.5.dp, Black)
                        .pointerInput(d) { detectTapGestures { scope.launch { pager.animateScrollToPage((cur + d + COVERS.size) % COVERS.size) } } }
                        .padding(horizontal = 18.dp, vertical = 8.dp),
                ) { BasicText(l, style = sans(700, 16.sp, Black)) }
            }
        }
        Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
            BasicText(c.t, style = sans(800, 30.sp, Black, tracking = (-1.3).sp, line = 26.sp))
            BasicText(listOfNotNull(c.g, c.s.ifEmpty { null }, if (cur == 0) "Now wearing" else null).joinToString(" / "), Modifier.padding(top = 4.dp), style = sans(500, 13.sp, Black.copy(alpha = 0.6f)))
            if (c.id == "736739dc") {
                Spacer(Modifier.height(18.dp))
                PullQuote(Quote(listOf("“Bhagwa " to false, "dp" to true, "”" to false), "Saffron display picture.", "ARYK", "Cover note · 30 Oct"), ink = Black, rule = Orange, size = 26)
            }
            if (c.id == "e876d792") {
                Spacer(Modifier.height(14.dp))
                Box(Modifier.border(1.5.dp, Black).pointerInput(Unit) { detectTapGestures { onGame("pfl") } }.padding(horizontal = 16.dp, vertical = 11.dp)) {
                    BasicText("THEIR LEAGUE RECORD ↗", style = sans(700, 12.sp, Black, tracking = 0.8.sp))
                }
            }
        }
        LazyRow(state = strip, contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(COVERS) { i, cv ->
                val t = assetBitmap("icons/${cv.id}_s.jpg")
                Box(
                    Modifier.size(64.dp).background(Color(cv.bg))
                        .then(if (i == cur) Modifier.border(2.5.dp, Orange) else Modifier)
                        .pointerInput(i) { detectTapGestures { scope.launch { pager.animateScrollToPage(i) } } },
                ) { if (t != null) Image(t.asImageBitmap(), cv.t, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
        }
    }
}
