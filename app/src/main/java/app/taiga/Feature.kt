package app.taiga

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

sealed interface Seg {
    class Txt(val s: String, val color: Color? = null) : Seg
    class Img(val bmp: Bitmap?) : Seg
}

private const val CAPH = 0.727f

/**
 * A poster headline with pictures set into the lines, centred, sized so the widest line fills the
 * measure. Text is measured once at 100 px, the whole stack is scaled to fit, then drawn at an
 * exact baseline pitch (see [TightStack]).
 */
@Composable
fun InlineStack(lines: List<List<Seg>>, availPx: Float, ink: Color, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val d = LocalDensity.current
    val imgW = 1.45f
    val imgH = 0.735f
    val marg = 0.09f
    val pitch = 0.9f
    fun style(px: Float, c: Color) = sans(800, with(d) { px.toSp() }, c, tracking = with(d) { (-0.05f * px).toSp() })
    fun lineWidth(l: List<Seg>, px: Float, widthOf: (Seg.Txt) -> Float): Float =
        l.sumOf {
            when (it) {
                is Seg.Txt -> widthOf(it).toDouble()
                is Seg.Img -> ((imgW + 2f * marg) * px).toDouble()
            }
        }.toFloat()

    val base = 100f
    val widest = remember(lines) {
        lines.maxOf { l -> lineWidth(l, base) { t -> measurer.measure(t.s, style(base, ink), softWrap = false, maxLines = 1).size.width.toFloat() } }
    }
    val fs = base * availPx / widest * 0.985f
    val laid = remember(lines, fs) {
        lines.map { l -> l.map { s -> if (s is Seg.Txt) measurer.measure(s.s, style(fs, s.color ?: ink), softWrap = false, maxLines = 1) else null } }
    }
    val asc = fs * 0.12f
    val heightPx = asc + fs * CAPH + fs * pitch * (lines.size - 1) + fs * 0.1f
    Canvas(modifier.fillMaxWidth().height(with(d) { heightPx.toDp() })) {
        lines.forEachIndexed { i, l ->
            val total = lineWidth(l, fs) { t -> laid[i][l.indexOf(t)]!!.size.width.toFloat() }
            var x = (size.width - total) / 2f
            val baseline = asc + fs * CAPH + i * fs * pitch
            l.forEachIndexed { j, s ->
                when (s) {
                    is Seg.Txt -> {
                        val lay = laid[i][j]!!
                        drawText(lay, topLeft = Offset(x, baseline - lay.firstBaseline))
                        x += lay.size.width
                    }
                    is Seg.Img -> {
                        x += marg * fs
                        val w = imgW * fs
                        val h = imgH * fs
                        val top = baseline - h
                        val b = s.bmp
                        if (b == null) drawRect(ink.copy(alpha = 0.12f), Offset(x, top), Size(w, h))
                        else {
                            val dstAspect = w / h
                            val srcAspect = b.width.toFloat() / b.height
                            val sw = if (srcAspect > dstAspect) (b.height * dstAspect).toInt() else b.width
                            val sh = if (srcAspect > dstAspect) b.height else (b.width / dstAspect).toInt()
                            drawImage(
                                b.asImageBitmap(),
                                srcOffset = IntOffset((b.width - sw) / 2, (b.height - sh) / 2), srcSize = IntSize(sw, sh),
                                dstOffset = IntOffset(x.toInt(), top.toInt()), dstSize = IntSize(w.toInt(), h.toInt()),
                            )
                        }
                        x += w + marg * fs
                    }
                }
            }
        }
    }
}

/** The way into the 23 October page from Home: its headline, with three of the photos set in. */
@Composable
fun ForRealFeature(onOpen: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val c1 = assetBitmap("pool/c1.jpg")
    val c2 = assetBitmap("pool/c2.jpg")
    val c3 = assetBitmap("pool/c3.jpg")
    Column(
        Modifier.fillMaxWidth().background(Paper).padding(horizontal = 18.dp).padding(top = 44.dp, bottom = 26.dp)
            .pointerInput(Unit) { detectTapGestures { haptic.performHapticFeedback(Hx.open); onOpen() } },
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val availPx = with(LocalDensity.current) { maxWidth.toPx() }
            InlineStack(
                listOf(
                    listOf(Seg.Img(c1), Seg.Txt("That time")),
                    listOf(Seg.Txt("we played"), Seg.Img(c2)),
                    listOf(Seg.Txt("pool"), Seg.Img(c3), Seg.Txt("for")),
                    listOf(Seg.Txt("real", Orange)),
                ),
                availPx, Black,
            )
        }
        Spacer(Modifier.height(26.dp))
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(Black))
        Row(Modifier.fillMaxWidth().padding(top = 9.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("23 OCTOBER", "ARYR 2, ARYK 0", "OPEN ↘").forEach {
                BasicText(it, style = sans(700, 12.sp, Black))
            }
        }
    }
}
