package app.taiga

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Box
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
fun InlineStack(
    lines: List<List<Seg>>, availPx: Float, ink: Color, modifier: Modifier = Modifier,
    caps: Boolean = false, underline: Color? = null,
) {
    val measurer = rememberTextMeasurer()
    val d = LocalDensity.current
    // Caps run tighter than lower case (no descenders to clear): the lines nearly touch, as on the
    // Rue Paris slide, and the pictures become wide strips exactly one cap-height tall.
    val imgW = if (caps) 2.1f else 1.45f
    val imgH = if (caps) CAPH else 0.735f
    val marg = if (caps) 0.07f else 0.09f
    val pitch = if (caps) 0.8f else 0.9f
    val track = if (caps) -0.035f else -0.05f
    fun style(px: Float, c: Color) = sans(800, with(d) { px.toSp() }, c, tracking = with(d) { (track * px).toSp() })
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
    val asc = if (caps) 0f else fs * 0.12f
    val heightPx = asc + fs * CAPH + fs * pitch * (lines.size - 1) + fs * (if (underline != null) 0.2f else if (caps) 0f else 0.1f)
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
        if (underline != null) {
            // a pen stroke under the last line: starts low on the left, rises, with one small dip
            val i = lines.size - 1
            val total = lineWidth(lines[i], fs) { t -> laid[i][lines[i].indexOf(t)]!!.size.width.toFloat() }
            val x0 = (size.width - total) / 2f - fs * 0.04f
            val x1 = x0 + total + fs * 0.08f
            val y = asc + fs * CAPH + i * fs * pitch + fs * 0.1f
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(x0, y + fs * 0.03f)
                cubicTo(x0 + (x1 - x0) * 0.3f, y - fs * 0.02f, x0 + (x1 - x0) * 0.6f, y + fs * 0.05f, x1, y - fs * 0.03f)
            }
            drawPath(path, underline, style = androidx.compose.ui.graphics.drawscope.Stroke(fs * 0.035f, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        }
    }
}

/** Small caps set vertically up the edge of a slide, reading top to bottom. */
@Composable
private fun SideText(text: String, color: Color, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val lay = remember(text, color) { measurer.measure(text, sans(700, 8.sp, color, tracking = 1.sp), softWrap = false, maxLines = 1) }
    Canvas(modifier.width(12.dp)) {
        rotate(90f, Offset(size.width / 2f, size.height / 2f)) {
            drawText(lay, topLeft = Offset((size.width - lay.size.width) / 2f, (size.height - lay.size.height) / 2f))
        }
    }
}

/**
 * The way into the 23 October page from Home, set like a slide from the Rue Paris guidelines:
 * three tiny caps labels across the top, the headline in tight caps with photos as strips between
 * the words, one word underlined with a pen stroke, and a numbered caption at the foot.
 */
@Composable
fun ForRealFeature(onOpen: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val c1 = assetBitmap("pool/c1.jpg")
    val c2 = assetBitmap("pool/c2.jpg")
    val c3 = assetBitmap("pool/c3.jpg")
    Box(
        Modifier.fillMaxWidth().background(Paper)
            .pointerInput(Unit) { detectTapGestures { haptic.performHapticFeedback(Hx.open); onOpen() } },
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 32.dp).padding(top = 22.dp, bottom = 24.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("TAIGA", "FOR REAL", "2026").forEach { BasicText(it, style = sans(600, 9.sp, Black, tracking = 0.8.sp)) }
            }
            Spacer(Modifier.height(54.dp))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val availPx = with(LocalDensity.current) { maxWidth.toPx() }
                InlineStack(
                    listOf(
                        listOf(Seg.Img(c1), Seg.Txt("THAT TIME")),
                        listOf(Seg.Txt("WE PLAYED"), Seg.Img(c2)),
                        listOf(Seg.Txt("POOL"), Seg.Img(c3), Seg.Txt("FOR")),
                        listOf(Seg.Txt("REAL", Orange)),
                    ),
                    availPx, Black, caps = true, underline = Orange,
                )
            }
            Spacer(Modifier.height(60.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                BasicText("2.2", style = sans(300, 24.sp, Black, tracking = (-0.5).sp))
                Spacer(Modifier.width(16.dp))
                BasicText("The 23 October hangout", Modifier.weight(1f), style = sans(500, 24.sp, Black, tracking = (-0.8).sp, line = 24.sp))
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                BasicText("POOL ARYR 2–0 · COD ARYK 5–4 · WWE ARYR 1–0", Modifier.weight(1f), style = sans(600, 9.sp, Black.copy(alpha = 0.6f), tracking = 0.6.sp, line = 12.sp))
                BasicText("OPEN ↘", Modifier.padding(start = 12.dp), style = sans(800, 11.sp, Black, tracking = 0.8.sp))
            }
        }
        SideText("THE ABSURDLY IRRELEVANT GENTLEMEN’S ASSN. — SINCE 2017", Black.copy(alpha = 0.55f), Modifier.align(Alignment.CenterEnd).padding(end = 10.dp).fillMaxHeight(0.8f))
    }
}
