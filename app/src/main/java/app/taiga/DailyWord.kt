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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import java.time.LocalDate

data class DailyWordEntry(
    val by: String,
    val rows: List<String>, // spoiler-free strings of G (exact), Y (present), B (miss)
    val solved: Boolean,
    val tries: Int,
    val at: Long,
)

private val DAILY_WORDS = listOf(
    "BREAK", "CHALK", "FRAME", "SCORE", "TABLE", "MATCH", "CROWN", "BOARD", "CHAIN", "STAMP",
    "PAPER", "PRINT", "PLATE", "BLACK", "WHITE", "GREEN", "CRISP", "DRAFT", "TITLE", "TRACK",
    "VINYL", "SOUND", "VOICE", "NIGHT", "CLOUD", "STORM", "LIGHT", "SHADE", "GLASS", "STONE",
    "BRICK", "FIELD", "COURT", "PITCH", "FINAL", "SQUAD", "CHASE", "GUARD", "SWING", "DRIVE",
    "SPEED", "RALLY", "LAPSE", "PHASE", "LEVEL", "ROUND", "POINT", "TIMER", "CLOCK", "WATCH",
    "CHART", "GRAPH", "INDEX", "SHEET", "NOTES", "QUOTE", "STORY", "PRESS", "ISSUE", "COVER",
    "SPINE", "CROSS", "GRIDS", "PIXEL", "BLURS", "LAYER", "SHAPE", "ANGLE", "CURVE", "PLANE",
    "SLOPE", "RIDGE", "PEAKS", "CLIFF", "TRAIL", "ROUTE", "NORTH", "SOUTH", "COAST", "RIVER",
    "OCEAN", "BEACH", "TRAIN", "METRO", "DRIVE", "WINGS", "CABIN", "HOTEL", "DINER", "FEAST",
    "TOAST", "SPICE", "CURRY", "MANGO", "LEMON", "CHILI", "SUGAR", "CREAM", "WATER", "JUICE",
    "MUSIC", "TEMPO", "CHORD", "VERSE", "LYRIC", "STAGE", "ALBUM", "RADIO", "TAPES", "DANCE",
    "FOCUS", "CRAFT", "BUILD", "THING", "WORLD", "EARTH", "SPACE", "ORBIT", "SOLAR", "LUNAR",
    "QUIET", "BRAVE", "SWIFT", "SHARP", "CLEAR", "FRESH", "CLEAN", "PRIME", "EXTRA", "SOLID",
    "TRUST", "HONOR", "PRIDE", "GRACE", "SMILE", "LAUGH", "PARTY", "CHEER", "TOWER", "BENCH",
    "WHEEL", "BRAKE", "SPARK", "FLAME", "SMOKE", "FROST", "STEEL", "BRASS", "FIBER", "CLOTH",
)

private fun wordOfDay(day: LocalDate = LocalDate.now()): String {
    val idx = ((day.toEpochDay() * 37L + 11L).mod(DAILY_WORDS.size.toLong())).toInt()
    return DAILY_WORDS[idx]
}

/** Wordle-style evaluation handling duplicate letters cleanly: G = exact, Y = present, B = absent. */
private fun evaluateGuess(guess: String, target: String): String {
    val res = CharArray(5) { 'B' }
    val pool = target.toCharArray()
    for (i in 0 until 5) {
        if (guess[i] == target[i]) {
            res[i] = 'G'
            pool[i] = '*'
        }
    }
    for (i in 0 until 5) {
        if (res[i] == 'G') continue
        val j = pool.indexOf(guess[i])
        if (j >= 0) {
            res[i] = 'Y'
            pool[j] = '*'
        }
    }
    return String(res)
}

/**
 * Daily 5-letter word game shared by all four friends. Progress persists locally; spoiler-free
 * G/Y/B patterns sync to Firestore so everyone compares runs without leaking letters.
 */
@Composable
fun DailyWordScreen(who: String?, verified: Boolean, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val prefs = remember { ctx.getSharedPreferences("taiga", Context.MODE_PRIVATE) }
    val day = remember { LocalDate.now() }
    val dayKey = remember { day.toString() }
    val target = remember(day) { wordOfDay(day) }

    var guesses by remember(dayKey) {
        mutableStateOf(
            runCatching {
                val savedDay = prefs.getString("dw_day", "")
                if (savedDay != dayKey) emptyList()
                else {
                    val arr = JSONArray(prefs.getString("dw_guesses", "[]"))
                    (0 until arr.length()).map { arr.getString(it) }
                }
            }.getOrDefault(emptyList()),
        )
    }
    var draft by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    var board by remember { mutableStateOf<Map<String, DailyWordEntry>>(emptyMap()) }

    DisposableEffect(verified, dayKey) {
        val stop = if (verified) Cloud.listenDailyWord(dayKey) { board = it } else null
        onDispose { stop?.invoke() }
    }

    val evals = remember(guesses, target) { guesses.map { evaluateGuess(it, target) } }
    val solved = evals.any { it == "GGGGG" }
    val over = solved || guesses.size >= 6

    val keyRank = remember(guesses, evals) {
        val map = mutableMapOf<Char, Char>()
        fun rank(c: Char) = when (c) { 'G' -> 3; 'Y' -> 2; 'B' -> 1; else -> 0 }
        guesses.forEachIndexed { r, g ->
            val ev = evals[r]
            g.forEachIndexed { c, ch ->
                val prev = map[ch] ?: ' '
                if (rank(ev[c]) > rank(prev)) map[ch] = ev[c]
            }
        }
        map
    }

    fun submit() {
        if (over) return
        if (draft.length != 5) {
            note = "Need 5 letters."
            haptic.performHapticFeedback(Hx.deny)
            return
        }
        val next = guesses + draft
        val nextEvals = next.map { evaluateGuess(it, target) }
        val isSolved = nextEvals.any { it == "GGGGG" }
        guesses = next
        draft = ""
        note = when {
            isSolved -> "Solved in ${next.size}/6."
            next.size >= 6 -> "Word was $target."
            else -> null
        }
        haptic.performHapticFeedback(if (isSolved) Hx.open else Hx.tick)
        val arr = JSONArray()
        next.forEach { arr.put(it) }
        prefs.edit().putString("dw_day", dayKey).putString("dw_guesses", arr.toString()).apply()
        if (verified && who != null) {
            Cloud.saveDailyWord(dayKey, who, nextEvals, isSolved)
        }
    }

    val bg = SheetBg
    val fg = SheetInk
    val hair = fg.copy(alpha = 0.22f)

    Box(Modifier.fillMaxSize().background(bg).pointerInput(Unit) { detectTapGestures { } }) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 20.dp).padding(bottom = 110.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                BasicText("DAILY WORD", style = geo(700, 10.sp, Orange, tracking = 1.4.sp))
                BasicText(dayKey, style = sansNum(600, 10.sp, fg.copy(alpha = 0.55f), tracking = 0.4.sp))
            }
            Spacer(Modifier.height(6.dp))
            BasicText(
                note ?: if (solved) "Solved in ${guesses.size}/6." else if (over) "Word was $target." else "Six tries. Same word for all four.",
                style = sans(500, 14.sp, if (solved) Orange else fg.copy(alpha = 0.72f)),
            )
            Spacer(Modifier.height(16.dp))

            // 6x5 tile grid
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (r in 0 until 6) {
                    val word = when {
                        r < guesses.size -> guesses[r]
                        r == guesses.size && !over -> draft
                        else -> ""
                    }
                    val ev = evals.getOrNull(r)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (c in 0 until 5) {
                            val ch = word.getOrNull(c)?.toString() ?: ""
                            val state = ev?.getOrNull(c)
                            val tileBg = when (state) {
                                'G' -> Orange
                                'Y' -> fg
                                'B' -> fg.copy(alpha = 0.14f)
                                else -> Color.Transparent
                            }
                            val tileFg = when (state) {
                                'G' -> OnAccent
                                'Y' -> bg
                                'B' -> fg.copy(alpha = 0.55f)
                                else -> fg
                            }
                            val tileBorder = when {
                                state != null -> Color.Transparent
                                ch.isNotEmpty() -> fg.copy(alpha = 0.65f)
                                else -> hair
                            }
                            Box(
                                Modifier.weight(1f).aspectRatio(1f)
                                    .background(tileBg)
                                    .border(1.5.dp, tileBorder),
                                contentAlignment = Alignment.Center,
                            ) {
                                BasicText(ch, style = sans(900, 22.sp, tileFg))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))

            // Swiss on-screen keyboard
            val rows = listOf("QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM")
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                rows.forEachIndexed { ri, letters ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (ri == 2) {
                            Box(
                                Modifier.weight(1.45f).height(44.dp)
                                    .background(Orange)
                                    .pointerInput(draft, over) { detectTapGestures { submit() } },
                                contentAlignment = Alignment.Center,
                            ) {
                                BasicText("GO", style = geo(700, 10.sp, OnAccent, tracking = 0.8.sp))
                            }
                        }
                        letters.forEach { ch ->
                            val st = keyRank[ch]
                            val kBg = when (st) {
                                'G' -> Orange
                                'Y' -> fg
                                'B' -> fg.copy(alpha = 0.10f)
                                else -> bg
                            }
                            val kFg = when (st) {
                                'G' -> OnAccent
                                'Y' -> bg
                                'B' -> fg.copy(alpha = 0.35f)
                                else -> fg
                            }
                            Box(
                                Modifier.weight(1f).height(44.dp)
                                    .background(kBg)
                                    .border(1.dp, if (st == null) hair else Color.Transparent)
                                    .pointerInput(ch, draft, over) {
                                        if (over) return@pointerInput
                                        detectTapGestures {
                                            if (draft.length < 5) {
                                                draft += ch
                                                note = null
                                                haptic.performHapticFeedback(Hx.tick)
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                BasicText(ch.toString(), style = sans(800, 14.sp, kFg))
                            }
                        }
                        if (ri == 2) {
                            Box(
                                Modifier.weight(1.45f).height(44.dp)
                                    .border(1.dp, hair)
                                    .pointerInput(draft, over) {
                                        if (over) return@pointerInput
                                        detectTapGestures {
                                            if (draft.isNotEmpty()) {
                                                draft = draft.dropLast(1)
                                                note = null
                                                haptic.performHapticFeedback(Hx.tick)
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                BasicText("⌫", style = sans(700, 15.sp, fg))
                            }
                        }
                    }
                }
            }

            // Legend
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(10.dp).background(Orange))
                    BasicText("EXACT", style = geo(600, 8.sp, fg.copy(alpha = 0.6f), tracking = 0.6.sp))
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(10.dp).background(fg))
                    BasicText("IN WORD", style = geo(600, 8.sp, fg.copy(alpha = 0.6f), tracking = 0.6.sp))
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(10.dp).background(fg.copy(alpha = 0.14f)))
                    BasicText("MISS", style = geo(600, 8.sp, fg.copy(alpha = 0.6f), tracking = 0.6.sp))
                }
            }

            // Spoiler-free scoreboard
            Spacer(Modifier.height(24.dp))
            BasicText("TODAY’S BOARD", style = geo(700, 9.sp, Orange, tracking = 1.2.sp))
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ORDER.forEach { n ->
                    val entry = board[n]
                    Column(
                        Modifier.weight(1f).border(1.dp, hair).padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        BasicText(n, style = geo(700, 8.5.sp, fg, tracking = 0.5.sp))
                        Spacer(Modifier.height(3.dp))
                        BasicText(
                            when {
                                entry == null -> "—"
                                entry.solved -> "${entry.tries}/6"
                                entry.tries >= 6 -> "X/6"
                                else -> "${entry.tries}…"
                            },
                            style = sansNum(800, 15.sp, if (entry?.solved == true) Orange else fg.copy(alpha = if (entry == null) 0.35f else 0.85f)),
                        )
                        if (entry != null && entry.rows.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                entry.rows.forEach { row ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        row.forEach { c ->
                                            val col = when (c) {
                                                'G' -> Orange
                                                'Y' -> fg
                                                else -> fg.copy(alpha = 0.16f)
                                            }
                                            Box(Modifier.size(7.dp).background(col))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}
