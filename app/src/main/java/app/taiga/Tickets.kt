package app.taiga

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.Image
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.TextStyle as DateStyle
import java.util.Locale
import kotlin.math.roundToInt

private fun serif(size: Float, color: Color) = TextStyle(fontFamily = SerifRoman, fontWeight = FontWeight.Light, fontSize = size.sp, color = color, letterSpacing = (-0.6).sp)

private val photoCache = android.util.LruCache<String, ImageBitmap>(12)

/** Fetches a picture from its link once and keeps it for the session. Null until it arrives. */
@Composable
private fun rememberRemote(url: String?): ImageBitmap? = produceState<ImageBitmap?>(url?.let { photoCache.get(it) }, url) {
    if (url == null || value != null) return@produceState
    value = withContext(Dispatchers.IO) {
        runCatching { java.net.URL(url).openStream().use { BitmapFactory.decodeStream(it) }?.asImageBitmap() }.getOrNull()
    }?.also { photoCache.put(url, it) }
}.value

/** A made-up barcode, running down the strip, that is the same every time for the same plan. */
@Composable
private fun Bars(seed: Long, modifier: Modifier) {
    Canvas(modifier) {
        var y = 0f
        var i = 0
        while (y < size.height) {
            val w = (1.2f + ((seed * 31 + i * 7919) % 5).toInt().coerceAtLeast(0) * 1.1f).dp.toPx() * 0.7f
            if (i % 2 == 0) drawRect(Black, Offset(0f, y), Size(size.width, w))
            y += w
            i++
        }
    }
}

/**
 * The hangouts as tickets: the ones still to come at the top, the ones already gone as used
 * tickets below. Drag the stub of a ticket to the left to tear it off: that is saying you are in.
 */
@Composable
fun TicketsScreen(who: String?, verified: Boolean, onBack: () -> Unit, onForReal: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val cloud = remember { Cloud.available(ctx) }
    val repo: PlanRepo? = remember(cloud, verified, who) {
        if (cloud && !verified) null else if (cloud) CloudRepo(who ?: "") else LocalRepo(ctx, who ?: "_")
    }
    var plans by remember { mutableStateOf(emptyList<Plan>()) }
    DisposableEffect(repo) {
        val stop = repo?.listen({ plans = it }, { })
        onDispose { stop?.invoke() }
    }
    val sorted = plans.sortedWith(compareBy({ it.d.isEmpty() }, { it.d }, { it.id }))
    Box(Modifier.fillMaxSize().background(Black).pointerInput(Unit) { detectTapGestures { } }) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(top = 28.dp, bottom = 120.dp)) {
            Column(Modifier.padding(horizontal = 18.dp)) {
                BasicText("TAIGA HANGOUT", style = sans(800, 11.sp, Orange, tracking = 1.4.sp))
                BasicText("Tickets", style = sans(800, 54.sp, Paper, tracking = (-2.4).sp, line = 54.sp))
            }
            Spacer(Modifier.height(22.dp))
            if (sorted.isEmpty()) {
                BasicText(
                    "Nothing booked. Pitch something on Plans and it turns up here.",
                    Modifier.padding(horizontal = 18.dp), style = sans(400, 15.sp, Paper.copy(alpha = 0.7f), line = 21.sp),
                )
            }
            sorted.forEach { p ->
                Ticket(p, who, used = false, onTear = { if (who != null) repo?.vote(p.id, "in") })
                Spacer(Modifier.height(14.dp))
            }
            Spacer(Modifier.height(16.dp))
            BasicText("USED", Modifier.padding(horizontal = 18.dp, vertical = 8.dp), style = sans(800, 11.sp, Orange, tracking = 1.4.sp))
            Ticket(
                Plan(-1L, "Pool, COD & WWE", "2026-10-23", ORDER.take(2).associateWith { "in" }),
                who, used = true, onTear = {}, label = "FOR REAL", onOpen = onForReal,
            )
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}

/** A torn edge: the ticket outline with one side cut in small teeth. */
private class Torn(private val right: Boolean) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val tooth = with(density) { 7.dp.toPx() }
        val amp = with(density) { 2.5.dp.toPx() }
        val n = (size.height / tooth).toInt().coerceAtLeast(2)
        val step = size.height / n
        val path = Path()
        if (right) {
            path.moveTo(0f, 0f)
            path.lineTo(size.width - amp, 0f)
            for (i in 1..n) path.lineTo(size.width - if (i % 2 == 0) amp else 0f, step * i)
            path.lineTo(0f, size.height)
        } else {
            path.moveTo(amp, 0f)
            path.lineTo(size.width, 0f)
            path.lineTo(size.width, size.height)
            for (i in n downTo 0) path.lineTo(if (i % 2 == 0) amp else 0f, step * i)
        }
        path.close()
        return Outline.Generic(path)
    }
}

/**
 * Landscape, like a museum ticket: date on the left in serif with the small print under it, a window
 * in the middle, a barcode stub at the right edge behind a row of perforations. Drag the stub off to the
 * right to say you are in. Once it is torn off, or the ticket is used, the stub sits loose beside it.
 */
@Composable
private fun Ticket(p: Plan, who: String?, used: Boolean, onTear: () -> Unit, label: String = "ADMIT FOUR", onOpen: (() -> Unit)? = null) {
    val date = runCatching { LocalDate.parse(p.d) }.getOrNull()
    val mine = who?.let { p.votes[it] }
    val ins = ORDER.filter { p.votes[it] == "in" }
    val tear = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val ink = Black
    val stock = if (used) Color(0xFFDCD9CF) else Paper
    val torn = used || mine == "in"
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(150.dp)
            .then(if (onOpen != null) Modifier.pointerInput(Unit) { detectTapGestures { onOpen() } } else Modifier),
    ) {
        Row(Modifier.weight(1f).fillMaxHeight().clip(if (torn) Torn(true) else RectangleShape).background(stock)) {
            Column(Modifier.weight(1f).fillMaxHeight().padding(start = 14.dp, top = 14.dp, bottom = 12.dp, end = 8.dp)) {
                BasicText(
                    if (date == null) "To be agreed" else "${date.dayOfMonth} ${date.month.getDisplayName(DateStyle.FULL, Locale.UK)}",
                    style = serif(30f, ink), maxLines = 1,
                )
                BasicText(
                    if (date == null) "Any day that works" else date.dayOfWeek.getDisplayName(DateStyle.FULL, Locale.UK),
                    style = serif(21f, ink),
                )
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column {
                        BasicText("Entrance", style = sans(500, 7.sp, ink.copy(alpha = 0.6f)))
                        BasicText(label.lowercase().replaceFirstChar { it.uppercase() }, style = sans(600, 10.sp, ink, line = 12.sp))
                    }
                    Column {
                        BasicText("Price", style = sans(500, 7.sp, ink.copy(alpha = 0.6f)))
                        BasicText("Free", style = sans(600, 10.sp, ink, line = 12.sp))
                    }
                }
                Spacer(Modifier.height(6.dp))
                BasicText(
                    if (used) "Used. Nobody gets in twice." else "Valid for one evening, for the four of us only.",
                    style = sans(400, 7.sp, ink.copy(alpha = 0.6f), line = 9.sp),
                )
            }
            // The window: the photo for the plan when the photo job has found one, a block of colour until then
            val photo = rememberRemote(p.photo?.url)
            val onPhoto = photo != null
            val uri = LocalUriHandler.current
            val textInk = if (onPhoto || used) Paper else Black
            Box(Modifier.width(136.dp).fillMaxHeight().padding(top = 10.dp, bottom = 10.dp, end = 12.dp)) {
                Box(Modifier.fillMaxSize().background(if (used) Black else Orange).clipToBounds()) {
                    if (photo != null) {
                        Image(photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.7f))))
                    }
                    Box(Modifier.fillMaxSize().padding(10.dp)) {
                        BasicText("TAIGA\nHANGOUT", style = sans(700, 8.sp, textInk, tracking = 1.sp, line = 10.sp))
                        Column(Modifier.align(Alignment.BottomStart)) {
                            BasicText(
                                if (ins.isEmpty()) "Nobody in yet" else ins.joinToString(" "),
                                style = sans(700, 9.sp, if (used) Orange else if (onPhoto) Paper else Black, tracking = 0.6.sp),
                            )
                            BasicText(p.t, style = serif(21f, textInk).copy(lineHeight = 21.sp), maxLines = 3)
                        }
                        if (used) {
                            BasicText(
                                "USED",
                                Modifier.align(Alignment.TopEnd).rotate(-8f).border(1.5.dp, Orange).padding(horizontal = 5.dp, vertical = 1.dp),
                                style = sans(900, 10.sp, Orange, tracking = 1.5.sp),
                            )
                        }
                    }
                    p.photo?.let { ph ->
                        if (onPhoto) BasicText(
                            "${ph.by} / Unsplash",
                            Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 4.dp)
                                .pointerInput(ph.link) { detectTapGestures { runCatching { uri.openUri(ph.link) } } },
                            style = sans(500, 6.sp, Paper.copy(alpha = 0.85f)), maxLines = 1,
                        )
                    }
                }
            }
        }
        // The stub: perforated from the ticket, drag it to the right to tear it off
        Box(
            Modifier.width(52.dp).fillMaxHeight()
                .graphicsLayer { translationX = tear.value }
                .then(if (torn) Modifier.offset(x = 6.dp, y = 9.dp).rotate(3.5f) else Modifier)
                .clip(if (torn) Torn(false) else RectangleShape)
                .background(stock)
                .drawBehind {
                    if (!torn) {
                        // the perforation, and a bite out of the ticket at each end of it
                        drawLine(
                            Black.copy(alpha = 0.35f), Offset(0f, 10.dp.toPx()), Offset(0f, size.height - 10.dp.toPx()),
                            strokeWidth = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())),
                        )
                        drawCircle(Black, 6.dp.toPx(), Offset(0f, 0f))
                        drawCircle(Black, 6.dp.toPx(), Offset(0f, size.height))
                    }
                }
                .pointerInput(p.id, mine, used) {
                    if (used || mine == "in") return@pointerInput
                    detectHorizontalDragGestures(
                        onDragEnd = { scope.launch { if (tear.value > 120f) onTear(); tear.animateTo(0f) } },
                        onHorizontalDrag = { _, d -> scope.launch { tear.snapTo((tear.value + d).coerceIn(0f, 320f)) } },
                    )
                }
                .padding(start = 10.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
        ) {
            Bars(p.id, Modifier.align(Alignment.CenterStart).width(20.dp).fillMaxHeight())
            Column(Modifier.align(Alignment.CenterEnd), horizontalAlignment = Alignment.CenterHorizontally) {
                BasicText(
                    if (used) "USED" else if (mine == "in") "IN" else "TEAR",
                    Modifier.rotate(90f), style = sans(800, 7.sp, ink, tracking = 1.2.sp), maxLines = 1, softWrap = false,
                )
            }
        }
    }
}
