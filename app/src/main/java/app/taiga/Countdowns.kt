package app.taiga

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** A countdown target: built-in anniversary, an upcoming Plan, or a user-added custom event. */
data class CountdownEvent(
    val id: String,
    val title: String,
    val date: LocalDate,
    val kind: String, // "anniv", "plan", "custom"
)

/**
 * Shared countdown state used by both the Home widget and the Countdown hero background.
 * Priority: pinned event (if still valid) -> soonest upcoming Plan -> 10th Anniversary (04 Apr 2027).
 */
object CountdownState {
    private const val PREF_EVENTS = "countdown_events"
    private const val PREF_PINNED = "countdown_pinned"

    var customEvents by mutableStateOf<List<CountdownEvent>>(emptyList())
    var livePlans by mutableStateOf<List<Plan>>(emptyList())
    var pinnedId by mutableStateOf<String?>(null)
    private var loaded = false

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val prefs = ctx.getSharedPreferences("taiga", Context.MODE_PRIVATE)
        pinnedId = prefs.getString(PREF_PINNED, null)
        val raw = prefs.getString(PREF_EVENTS, "[]") ?: "[]"
        customEvents = runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.getJSONObject(i)
                val d = runCatching { LocalDate.parse(o.getString("date")) }.getOrNull() ?: return@mapNotNull null
                CountdownEvent(o.getString("id"), o.getString("title"), d, "custom")
            }
        }.getOrDefault(emptyList())
    }

    private fun save(ctx: Context) {
        val arr = JSONArray()
        customEvents.forEach { e ->
            arr.put(JSONObject().put("id", e.id).put("title", e.title).put("date", e.date.toString()))
        }
        ctx.getSharedPreferences("taiga", Context.MODE_PRIVATE).edit()
            .putString(PREF_EVENTS, arr.toString())
            .apply {
                if (pinnedId != null) putString(PREF_PINNED, pinnedId) else remove(PREF_PINNED)
            }
            .apply()
    }

    fun addCustom(ctx: Context, title: String, date: LocalDate) {
        load(ctx)
        val id = "custom_${System.currentTimeMillis()}"
        customEvents = customEvents + CountdownEvent(id, title.trim().take(28), date, "custom")
        pinnedId = id
        save(ctx)
    }

    fun removeCustom(ctx: Context, id: String) {
        load(ctx)
        customEvents = customEvents.filterNot { it.id == id }
        if (pinnedId == id) pinnedId = null
        save(ctx)
    }

    fun pin(ctx: Context, id: String?) {
        load(ctx)
        pinnedId = id
        save(ctx)
    }

    fun annivEvent(today: LocalDate = LocalDate.now()): CountdownEvent {
        val ten = LocalDate.of(2027, 4, 4)
        val date = if (!today.isAfter(ten)) ten else LocalDate.of(today.year + 1, 4, 4)
        return CountdownEvent("anniv", if (date.year == 2027) "10th anniversary" else "Anniversary", date, "anniv")
    }

    fun allOptions(): List<CountdownEvent> {
        val today = LocalDate.now()
        val planEvents = livePlans.mapNotNull { p ->
            if (p.d.isBlank()) return@mapNotNull null
            val d = runCatching { LocalDate.parse(p.d) }.getOrNull() ?: return@mapNotNull null
            if (d.isBefore(today)) null else CountdownEvent("plan_${p.id}", p.t, d, "plan")
        }
        val upcomingCustom = customEvents.filter { !it.date.isBefore(today) }
        return (planEvents + upcomingCustom + annivEvent(today)).sortedBy { it.date }
    }

    fun activeTarget(): CountdownEvent {
        val today = LocalDate.now()
        val opts = allOptions()
        pinnedId?.let { id -> opts.firstOrNull { it.id == id }?.let { return it } }
        opts.firstOrNull { it.kind == "plan" }?.let { return it }
        return annivEvent(today)
    }
}

/** Editor overlay for switching the active countdown target or adding/removing custom events. */
@Composable
fun CountdownSheet(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val bg = SheetBg
    val fg = SheetInk
    val hair = fg.copy(alpha = 0.2f)
    var title by remember { mutableStateOf("") }
    var dateText by remember { mutableStateOf(LocalDate.now().plusDays(14).toString()) }
    var err by remember { mutableStateOf<String?>(null) }

    val options = CountdownState.allOptions()
    val active = CountdownState.activeTarget()
    val today = LocalDate.now()

    Box(Modifier.fillMaxSize().background(bg).pointerInput(Unit) { detectTapGestures { } }) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 22.dp).padding(bottom = 100.dp),
        ) {
            BasicText("COUNTDOWN", style = geo(700, 10.sp, Orange, tracking = 1.4.sp))
            Spacer(Modifier.height(6.dp))
            BasicText("Events", style = sans(900, 46.sp, fg, tracking = (-2).sp, line = 44.sp))
            Spacer(Modifier.height(8.dp))
            BasicText(
                "Pick which date shows on the Home widget and Countdown background. Upcoming plans appear automatically.",
                style = sans(400, 13.5.sp, fg.copy(alpha = 0.7f), line = 19.sp),
            )
            Spacer(Modifier.height(20.dp))

            BasicText("AUTO / DEFAULT", style = geo(700, 9.sp, fg.copy(alpha = 0.5f), tracking = 1.sp))
            Spacer(Modifier.height(6.dp))
            options.forEach { ev ->
                val selected = ev.id == active.id
                val d = ChronoUnit.DAYS.between(today, ev.date).coerceAtLeast(0L)
                Spacer(Modifier.fillMaxWidth().height(1.dp).background(hair))
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (selected) Orange.copy(alpha = 0.14f) else bg)
                        .pointerInput(ev.id) {
                            detectTapGestures {
                                haptic.performHapticFeedback(Hx.tick)
                                CountdownState.pin(ctx, ev.id)
                            }
                        }
                        .padding(vertical = 12.dp, horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        BasicText(
                            "${ev.kind.uppercase()} · ${ev.date}",
                            style = geo(700, 8.sp, if (selected) Orange else fg.copy(alpha = 0.5f), tracking = 0.8.sp),
                        )
                        BasicText(ev.title, style = sans(700, 16.sp, fg, tracking = (-0.2).sp))
                    }
                    Row(verticalAlignment = Alignment.Bottom) {
                        BasicText("$d", Modifier.alignByBaseline(), style = sansNum(800, 22.sp, if (selected) Orange else fg))
                        Spacer(Modifier.width(4.dp))
                        BasicText(if (d == 1L) "DAY" else "DAYS", Modifier.alignByBaseline(), style = geo(600, 8.sp, fg.copy(alpha = 0.55f)))
                    }
                    if (ev.kind == "custom") {
                        Spacer(Modifier.width(12.dp))
                        BasicText(
                            "×",
                            Modifier.pointerInput(ev.id) {
                                detectTapGestures {
                                    haptic.performHapticFeedback(Hx.tick)
                                    CountdownState.removeCustom(ctx, ev.id)
                                }
                            }.padding(horizontal = 6.dp, vertical = 4.dp),
                            style = sans(700, 18.sp, fg.copy(alpha = 0.6f)),
                        )
                    }
                }
            }
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(hair))
            Spacer(Modifier.height(26.dp))

            BasicText("ADD EVENT", style = geo(700, 9.sp, Orange, tracking = 1.2.sp))
            Spacer(Modifier.height(10.dp))
            BasicTextField(
                value = title,
                onValueChange = { if (it.length <= 28) { title = it; err = null } },
                singleLine = true,
                textStyle = sans(600, 16.sp, fg),
                cursorBrush = SolidColor(Orange),
                modifier = Modifier.fillMaxWidth().border(1.dp, hair).padding(horizontal = 12.dp, vertical = 12.dp),
                decorationBox = { inner ->
                    if (title.isEmpty()) BasicText("Event title (e.g. Goa trip)", style = sans(400, 15.sp, fg.copy(alpha = 0.4f)))
                    inner()
                },
            )
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(
                    value = dateText,
                    onValueChange = { if (it.length <= 10) { dateText = it; err = null } },
                    singleLine = true,
                    textStyle = sansNum(600, 15.sp, fg, tracking = 0.4.sp),
                    cursorBrush = SolidColor(Orange),
                    modifier = Modifier.weight(1f).border(1.dp, hair).padding(horizontal = 12.dp, vertical = 12.dp),
                    decorationBox = { inner ->
                        if (dateText.isEmpty()) BasicText("YYYY-MM-DD", style = sansNum(400, 15.sp, fg.copy(alpha = 0.4f)))
                        inner()
                    },
                )
                Box(
                    Modifier.background(Orange)
                        .pointerInput(title, dateText) {
                            detectTapGestures {
                                val t = title.trim()
                                val d = runCatching { LocalDate.parse(dateText.trim()) }.getOrNull()
                                when {
                                    t.isEmpty() -> err = "Enter a short title."
                                    d == null -> err = "Use YYYY-MM-DD format."
                                    d.isBefore(today) -> err = "Pick today or a future date."
                                    else -> {
                                        CountdownState.addCustom(ctx, t, d)
                                        title = ""
                                        err = null
                                        haptic.performHapticFeedback(Hx.open)
                                    }
                                }
                            }
                        }
                        .padding(horizontal = 18.dp, vertical = 13.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText("ADD", style = geo(700, 10.sp, OnAccent, tracking = 1.sp))
                }
            }
            err?.let {
                Spacer(Modifier.height(8.dp))
                BasicText(it, style = sans(500, 12.sp, Orange))
            }
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}
