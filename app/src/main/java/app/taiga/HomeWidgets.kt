package app.taiga

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

enum class HomeWidgetId(val id: String, val label: String) {
    WEATHER("weather", "WEATHER"),
    AUDIO("audio", "AUDIO"),
    STATUS("status", "STATUS"),
    COUNTDOWN("countdown", "10Y");

    companion object {
        fun of(id: String): HomeWidgetId? = entries.firstOrNull { it.id == id }
    }
}

enum class WidgetSize(val id: String, val cols: Int, val heightDp: Int) {
    S("s", cols = 2, heightDp = 62),
    M("m", cols = 2, heightDp = 82),
    SQ("sq", cols = 2, heightDp = 0), // true 1:1 square matched to widgetW
    L("l", cols = 4, heightDp = 72);

    fun next(): WidgetSize = when (this) {
        S -> M
        M -> SQ
        SQ -> L
        L -> S
    }

    companion object {
        fun of(id: String?): WidgetSize = entries.firstOrNull { it.id == id } ?: M
    }
}

data class WidgetPlacement(
    val id: HomeWidgetId,
    val enabled: Boolean,
    val col: Int,       // 0..3 snapped Swiss column
    val yFrac: Float,   // 0..1 inside hero widget zone
    val size: WidgetSize,
)

/** Local layout store for draggable, resizable Home hero widgets. */
object HomeWidgetState {
    private const val PREF_KEY = "home_widgets_layout"

    val DEFAULTS = listOf(
        WidgetPlacement(HomeWidgetId.WEATHER, enabled = true, col = 0, yFrac = 0.86f, size = WidgetSize.S),
        WidgetPlacement(HomeWidgetId.AUDIO, enabled = true, col = 2, yFrac = 0.86f, size = WidgetSize.S),
        WidgetPlacement(HomeWidgetId.STATUS, enabled = false, col = 0, yFrac = 0.56f, size = WidgetSize.L),
        WidgetPlacement(HomeWidgetId.COUNTDOWN, enabled = false, col = 0, yFrac = 0.28f, size = WidgetSize.S),
    )

    var items by mutableStateOf(DEFAULTS)
    var editing by mutableStateOf(false)
    private var loaded = false

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val raw = ctx.getSharedPreferences("taiga", Context.MODE_PRIVATE).getString(PREF_KEY, null) ?: return
        val decoded = runCatching {
            val arr = JSONArray(raw)
            val byId = LinkedHashMap<HomeWidgetId, WidgetPlacement>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val wid = HomeWidgetId.of(o.optString("id")) ?: continue
                byId[wid] = WidgetPlacement(
                    id = wid,
                    enabled = o.optBoolean("enabled", false),
                    col = o.optInt("col", 0).coerceIn(0, 3),
                    yFrac = o.optDouble("y", 0.85).toFloat().coerceIn(0f, 1f),
                    size = WidgetSize.of(o.optString("size")),
                )
            }
            DEFAULTS.map { byId[it.id] ?: it }
        }.getOrNull()
        if (decoded != null) items = decoded
    }

    private fun persist(ctx: Context, next: List<WidgetPlacement>) {
        items = next
        val arr = JSONArray()
        next.forEach { w ->
            arr.put(
                JSONObject()
                    .put("id", w.id.id)
                    .put("enabled", w.enabled)
                    .put("col", w.col)
                    .put("y", w.yFrac.toDouble())
                    .put("size", w.size.id),
            )
        }
        ctx.getSharedPreferences("taiga", Context.MODE_PRIVATE).edit().putString(PREF_KEY, arr.toString()).apply()
    }

    fun toggle(ctx: Context, id: HomeWidgetId) {
        load(ctx)
        persist(ctx, items.map { if (it.id == id) it.copy(enabled = !it.enabled) else it })
    }

    fun cycleSize(ctx: Context, id: HomeWidgetId) {
        load(ctx)
        persist(
            ctx,
            items.map {
                if (it.id != id) it
                else {
                    val ns = it.size.next()
                    val maxCol = (4 - ns.cols).coerceAtLeast(0)
                    it.copy(size = ns, col = it.col.coerceAtMost(maxCol))
                }
            },
        )
    }

    fun move(ctx: Context, id: HomeWidgetId, col: Int, yFrac: Float) {
        load(ctx)
        persist(
            ctx,
            items.map {
                if (it.id != id) it
                else {
                    val maxCol = (4 - it.size.cols).coerceAtLeast(0)
                    it.copy(col = col.coerceIn(0, maxCol), yFrac = yFrac.coerceIn(0f, 1f))
                }
            },
        )
    }

    fun reset(ctx: Context) {
        persist(ctx, DEFAULTS)
    }
}

/**
 * Draggable, resizable frosted-glass widgets sitting over the live Home hero background.
 * Long-press any widget to enter Edit Home Layout mode (4-column Swiss grid snap + S/M/L size toggle).
 */
@Composable
fun HomeHeroWidgets(
    haze: HazeState,
    who: String?,
    places: Map<String, Place>,
    nowPlaying: Map<String, NowPlaying>,
    walkie: Map<String, VoiceDrop>,
    statuses: Map<String, Pair<String, Long>>,
    visible: Boolean,
    onWalkie: () -> Unit,
    onVinyl: () -> Unit,
    onCountdown: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(Unit) {
        HomeWidgetState.load(ctx)
        CountdownState.load(ctx)
    }

    val editMode = HomeWidgetState.editing
    val shownAlpha by animateFloatAsState(if (visible || editMode) 1f else 0f, tween(180), label = "hw_vis")

    val ink = StageInk
    // Lighter translucent tint over real Haze blur so the background contours/map/circuit shine through.
    val glassBg = ink.copy(alpha = 0.085f)
    val glassBorder = ink.copy(alpha = if (editMode) 0.55f else 0.24f)
    val style = remember { HazeBlurStyle { blurRadius(26.dp) } }
    val shape = RoundedCornerShape(14.dp)

    // Pick your own town first, or any friend's synced town
    val weatherPair = remember(who, places) {
        who?.let { places[it]?.let { p -> it to p } } ?: places.entries.firstOrNull()?.let { it.key to it.value }
    }
    var sky by remember(weatherPair?.second?.town) { mutableStateOf<Sky?>(null) }
    LaunchedEffect(weatherPair?.second) {
        val pl = weatherPair?.second ?: return@LaunchedEffect
        sky = withContext(Dispatchers.IO) { Weather.now(pl) }
    }

    val spinning = nowPlaying.values.filter { it.playing }.maxByOrNull { it.at }
    val latestDrop = walkie.values.maxByOrNull { it.at }
    val latestStatus = statuses.entries.filter { it.value.first.isNotBlank() }.maxByOrNull { it.value.second }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .graphicsLayer { alpha = shownAlpha },
    ) {
        val gapDp = 10.dp
        val padXDp = 18.dp
        val usableW = (maxWidth - padXDp * 2).coerceAtLeast(120.dp)
        val colStepW = (usableW + gapDp) / 4f
        val topPx = with(density) { 88.dp.toPx() }
        val maxH = maxHeight

        // 4-column Swiss snap guides visible only while editing layout
        if (editMode) {
            Canvas(Modifier.fillMaxSize()) {
                val padX = padXDp.toPx()
                val step = colStepW.toPx()
                val gap = gapDp.toPx()
                val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                for (c in 0 until 4) {
                    val x0 = padX + c * step
                    drawLine(ink.copy(alpha = 0.22f), Offset(x0, topPx), Offset(x0, size.height), 1f, pathEffect = dash)
                    val x1 = x0 + (step - gap)
                    drawLine(ink.copy(alpha = 0.14f), Offset(x1, topPx), Offset(x1, size.height), 1f, pathEffect = dash)
                }
            }
        }

        val enabled = HomeWidgetState.items.filter { it.enabled }
        enabled.forEach { w ->
            val maxCol = (4 - w.size.cols).coerceAtLeast(0)
            val safeCol = w.col.coerceIn(0, maxCol)
            val widgetW = colStepW * w.size.cols - gapDp
            val widgetH = if (w.size == WidgetSize.SQ) widgetW else w.size.heightDp.dp
            val zoneH = (maxH - 88.dp - widgetH).coerceAtLeast(1.dp)

            var dragging by remember(w.id) { mutableStateOf(false) }
            var dragX by remember(w.id) { mutableFloatStateOf(0f) }
            var dragY by remember(w.id) { mutableFloatStateOf(0f) }

            val baseXPx = with(density) { (padXDp + colStepW * safeCol).toPx() }
            val baseYPx = topPx + with(density) { zoneH.toPx() } * w.yFrac.coerceIn(0f, 1f)
            val zoneHPx = with(density) { zoneH.toPx() }.coerceAtLeast(1f)
            val stepPx = with(density) { colStepW.toPx() }.coerceAtLeast(1f)
            val padXPx = with(density) { padXDp.toPx() }

            Box(
                Modifier
                    .offset {
                        IntOffset(
                            (baseXPx + if (dragging) dragX else 0f).roundToInt(),
                            (baseYPx + if (dragging) dragY else 0f).roundToInt(),
                        )
                    }
                    .width(widgetW)
                    .height(widgetH)
                    .clip(shape)
                    .hazeBlur(input = HazeInput.Backdrop(haze), style = style)
                    .background(glassBg)
                    .border(if (editMode) 1.5.dp else 1.dp, if (dragging) Orange else glassBorder, shape)
                    .pointerInput(w.id, editMode, visible, spinning != null) {
                        if (!visible && !editMode) return@pointerInput
                        detectTapGestures(
                            onLongPress = {
                                haptic.performHapticFeedback(Hx.open)
                                HomeWidgetState.editing = !editMode
                            },
                            onTap = {
                                haptic.performHapticFeedback(Hx.tick)
                                if (editMode) {
                                    HomeWidgetState.cycleSize(ctx, w.id)
                                } else when (w.id) {
                                    HomeWidgetId.AUDIO -> if (spinning != null) onVinyl() else onWalkie()
                                    HomeWidgetId.STATUS -> onWalkie()
                                    HomeWidgetId.COUNTDOWN -> onCountdown()
                                    else -> Unit
                                }
                            },
                        )
                    }
                    .then(
                        if (editMode) {
                            Modifier.pointerInput(w.id, safeCol, w.yFrac, zoneHPx, stepPx) {
                                detectDragGestures(
                                    onDragStart = {
                                        dragging = true
                                        dragX = 0f
                                        dragY = 0f
                                    },
                                    onDragEnd = {
                                        val finalX = baseXPx + dragX
                                        val finalY = baseYPx + dragY
                                        val snappedCol = ((finalX - padXPx) / stepPx).roundToInt().coerceIn(0, maxCol)
                                        val newYFrac = ((finalY - topPx) / zoneHPx).coerceIn(0f, 1f)
                                        dragging = false
                                        dragX = 0f
                                        dragY = 0f
                                        haptic.performHapticFeedback(Hx.tick)
                                        HomeWidgetState.move(ctx, w.id, snappedCol, newYFrac)
                                    },
                                    onDragCancel = {
                                        dragging = false
                                        dragX = 0f
                                        dragY = 0f
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragX += dragAmount.x
                                        dragY += dragAmount.y
                                    },
                                )
                            }
                        } else Modifier,
                    )
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                when (w.id) {
                    HomeWidgetId.WEATHER -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            PlusMark(8.dp, Orange)
                            Spacer(Modifier.width(6.dp))
                            BasicText(
                                (weatherPair?.second?.town ?: "WEATHER").uppercase(),
                                Modifier.weight(1f),
                                style = geo(700, 8.sp, ink.copy(alpha = 0.78f), tracking = 0.8.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(verticalAlignment = Alignment.Bottom) {
                            BasicText(
                                sky?.let { "${it.temp}°" } ?: "—",
                                Modifier.alignByBaseline(),
                                style = sansNum(800, 22.sp, ink, tracking = (-1).sp, line = 22.sp),
                            )
                            Spacer(Modifier.width(8.dp))
                            BasicText(
                                sky?.word ?: (weatherPair?.first ?: "NO TOWN"),
                                Modifier.alignByBaseline(),
                                style = geo(600, 8.sp, ink.copy(alpha = 0.68f), tracking = 0.7.sp),
                                maxLines = 1,
                            )
                        }
                    }

                    HomeWidgetId.AUDIO -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            RingMark(8.dp, Orange, filledCentre = spinning != null)
                            Spacer(Modifier.width(6.dp))
                            BasicText(
                                if (spinning != null) "${spinning.by} / SPINNING" else "WALKIE",
                                Modifier.weight(1f),
                                style = geo(700, 8.sp, ink.copy(alpha = 0.78f), tracking = 0.8.sp),
                                maxLines = 1,
                            )
                        }
                        when {
                            spinning != null -> BasicText(
                                spinning.title,
                                style = sans(700, 14.sp, ink, tracking = (-0.2).sp, line = 16.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            latestDrop != null -> {
                                val mins = ((System.currentTimeMillis() - latestDrop.at) / 60_000L).coerceAtLeast(0L)
                                val age = when { mins < 2 -> "NOW"; mins < 60 -> "${mins}M"; mins < 1440 -> "${mins / 60}H"; else -> "${mins / 1440}D" }
                                BasicText("${latestDrop.by} · $age AGO", style = sansNum(700, 14.sp, ink), maxLines = 1)
                            }
                            else -> BasicText("Drop a voice note", style = sans(500, 13.sp, ink.copy(alpha = 0.68f)), maxLines = 1)
                        }
                    }

                    HomeWidgetId.STATUS -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            PlusMark(8.dp, Orange)
                            Spacer(Modifier.width(6.dp))
                            BasicText(
                                latestStatus?.let { "${it.key} / STATUS" } ?: "STATUS",
                                Modifier.weight(1f),
                                style = geo(700, 8.sp, ink.copy(alpha = 0.78f), tracking = 0.8.sp),
                                maxLines = 1,
                            )
                        }
                        BasicText(
                            latestStatus?.value?.first ?: "Nothing posted yet.",
                            style = sans(600, 14.sp, ink, tracking = (-0.2).sp, line = 17.sp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    HomeWidgetId.COUNTDOWN -> {
                        val ev = CountdownState.activeTarget()
                        val d = ChronoUnit.DAYS.between(LocalDate.now(), ev.date).coerceAtLeast(0L)
                        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                            BasicText(
                                ev.title.uppercase(),
                                style = geo(700, 8.sp, Orange, tracking = 0.7.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row {
                                BasicText(
                                    "$d",
                                    Modifier.alignByBaseline(),
                                    style = sansNum(800, 22.sp, ink, tracking = (-1).sp, line = 22.sp),
                                )
                                Spacer(Modifier.width(6.dp))
                                BasicText(
                                    if (d == 1L) "DAY" else "DAYS",
                                    Modifier.alignByBaseline(),
                                    style = geo(600, 8.sp, ink.copy(alpha = 0.68f), tracking = 0.8.sp),
                                )
                            }
                        }
                    }
                }
                if (editMode) {
                    BasicText(
                        w.size.id.uppercase(),
                        Modifier.align(Alignment.TopEnd),
                        style = geo(700, 8.sp, Orange, tracking = 0.8.sp),
                    )
                }
            }
        }
    }
}

/** Top edit toolbar rendered above Home's chrome while rearranging or resizing widgets. */
@Composable
fun HomeWidgetEditBar(haze: HazeState, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val ink = StageInk
    val style = remember { HazeBlurStyle { blurRadius(26.dp) } }
    Row(
        modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .clip(RoundedCornerShape(10.dp))
            .hazeBlur(input = HazeInput.Backdrop(haze), style = style)
            .background(StageBg.copy(alpha = 0.82f))
            .border(1.dp, ink.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        HomeWidgetState.items.forEach { w ->
            Box(
                Modifier
                    .background(if (w.enabled) Orange else Color.Transparent)
                    .border(1.dp, if (w.enabled) Orange else ink.copy(alpha = 0.3f))
                    .pointerInput(w.id) {
                        detectTapGestures {
                            haptic.performHapticFeedback(Hx.tick)
                            HomeWidgetState.toggle(ctx, w.id)
                        }
                    }
                    .padding(horizontal = 7.dp, vertical = 5.dp),
            ) {
                BasicText(
                    w.id.label,
                    style = geo(700, 7.5.sp, if (w.enabled) OnAccent else ink.copy(alpha = 0.78f), tracking = 0.5.sp),
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.weight(1f))
        BasicText(
            "RESET",
            Modifier
                .pointerInput(Unit) {
                    detectTapGestures {
                        haptic.performHapticFeedback(Hx.tick)
                        HomeWidgetState.reset(ctx)
                    }
                }
                .padding(horizontal = 5.dp, vertical = 5.dp),
            style = geo(700, 7.5.sp, ink.copy(alpha = 0.7f), tracking = 0.5.sp),
        )
        Box(
            Modifier
                .background(ink)
                .pointerInput(Unit) {
                    detectTapGestures {
                        haptic.performHapticFeedback(Hx.open)
                        HomeWidgetState.editing = false
                    }
                }
                .padding(horizontal = 9.dp, vertical = 5.dp),
        ) {
            BasicText("DONE", style = geo(700, 7.5.sp, StageBg, tracking = 0.8.sp))
        }
    }
}
