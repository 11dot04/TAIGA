package app.taiga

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

private fun serif(size: Float, color: Color) = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal, fontSize = size.sp, color = color, letterSpacing = (-0.5).sp)

/** A made-up barcode that is the same every time for the same plan. */
@Composable
private fun Bars(seed: Long, modifier: Modifier) {
    Canvas(modifier) {
        var x = 0f
        var i = 0
        while (x < size.width) {
            val w = 1.5f + ((seed * 31 + i * 7919) % 5).toInt().coerceAtLeast(0) * 1.4f
            if (i % 2 == 0) drawRect(Black, Offset(x, 0f), Size(w.dp.toPx() * 0.6f, size.height))
            x += w.dp.toPx() * 0.6f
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
                Spacer(Modifier.height(18.dp))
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

@Composable
private fun Ticket(p: Plan, who: String?, used: Boolean, onTear: () -> Unit, label: String = "ADMIT FOUR", onOpen: (() -> Unit)? = null) {
    val date = runCatching { LocalDate.parse(p.d) }.getOrNull()
    val mine = who?.let { p.votes[it] }
    val ins = ORDER.filter { p.votes[it] == "in" }
    val tear = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val ink = Black
    Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp).graphicsLayer { alpha = if (used) 0.8f else 1f }) {
        Column(
            Modifier.fillMaxWidth().background(Paper)
                .then(if (onOpen != null) Modifier.pointerInput(Unit) { detectTapGestures { onOpen() } } else Modifier),
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    BasicText("TAIGA HANGOUT", style = sans(800, 10.sp, ink, tracking = 1.4.sp))
                    BasicText(label, style = sans(700, 10.sp, ink.copy(alpha = 0.6f), tracking = 1.2.sp))
                }
                Spacer(Modifier.height(14.dp))
                BasicText(
                    if (date == null) "Date to be agreed" else "${date.dayOfMonth} ${date.month.getDisplayName(DateStyle.FULL, Locale.UK)}",
                    style = serif(40f, ink),
                )
                BasicText(
                    if (date == null) "ANY DAY THAT WORKS" else "${date.dayOfWeek.getDisplayName(DateStyle.FULL, Locale.UK).uppercase()} ${date.year}",
                    style = sans(700, 11.sp, ink.copy(alpha = 0.6f), tracking = 1.4.sp),
                )
                Spacer(Modifier.height(14.dp))
                BasicText(p.t, style = sans(800, 26.sp, ink, tracking = (-0.9).sp, line = 28.sp))
            }
            Box(Modifier.fillMaxWidth().height(96.dp).background(if (used) Black else Orange).padding(16.dp)) {
                BasicText(
                    if (ins.isEmpty()) "NOBODY IN YET" else ins.joinToString(" "),
                    Modifier.align(Alignment.BottomStart),
                    style = sans(800, 30.sp, if (used) Paper else Black, tracking = (-1.2).sp),
                )
            }
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                BasicText(
                    if (used) "Entry free. Already used." else "Entry free. Bring yourself. Not valid for anyone outside the four.",
                    style = sans(400, 11.sp, ink.copy(alpha = 0.6f), line = 15.sp),
                )
            }
            // The stub: drag it left to tear it off
            Row(Modifier.fillMaxWidth().height(1.dp)) {
                Canvas(Modifier.fillMaxWidth().height(1.dp)) {
                    drawLine(ink.copy(alpha = 0.5f), Offset(0f, 0f), Offset(size.width, 0f), 1.5f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
                }
            }
            Box(
                Modifier.fillMaxWidth().height(64.dp)
                    .graphicsLayer { translationX = tear.value; alpha = if (mine == "in" && !used) 0.35f else 1f }
                    .pointerInput(p.id, mine, used) {
                        if (used || mine == "in") return@pointerInput
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                scope.launch {
                                    if (tear.value < -220f) { onTear() }
                                    tear.animateTo(0f)
                                }
                            },
                            onHorizontalDrag = { _, d -> scope.launch { tear.snapTo((tear.value + d).coerceIn(-420f, 0f)) } },
                        )
                    }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Bars(p.id, Modifier.weight(1f).height(40.dp))
                    Spacer(Modifier.width(14.dp))
                    BasicText(
                        if (used) "USED" else if (mine == "in") "TORN\nYOU’RE IN" else "DRAG LEFT\nTO SAY I’M IN",
                        style = sans(800, 10.sp, ink, tracking = 1.sp, line = 13.sp),
                    )
                }
            }
        }
        if (used) {
            BasicText(
                "USED",
                Modifier.align(Alignment.Center).rotate(-12f).border(3.dp, Orange).padding(horizontal = 14.dp, vertical = 4.dp),
                style = sans(900, 34.sp, Orange, tracking = 4.sp),
            )
        }
    }
}
