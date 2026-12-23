package app.taiga

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun Press(text: String, filled: Boolean, onClick: () -> Unit) {
    val onAcc = OnAccent
    val bg = if (filled) onAcc else Color.Transparent
    val fg = if (filled) Orange else onAcc
    Box(
        Modifier
            .height(44.dp)
            .background(bg)
            .border(1.dp, onAcc)
            .pointerInput(text, onClick) { detectTapGestures { onClick() } }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { BasicText(text, style = sans(800, 11.sp, fg, tracking = 0.9.sp)) }
}

/**
 * The weather as an excuse to talk. Now the accented band directly under the standard Plans header.
 */
@Composable
fun WeatherBand(who: String?, verified: Boolean, onWho: () -> Unit, onPlan: () -> Unit, onSketch: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val onAcc = OnAccent
    var places by remember { mutableStateOf(emptyMap<String, Place>()) }
    var skies by remember { mutableStateOf(emptyMap<String, Sky>()) }
    var town by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    DisposableEffect(verified) {
        val stop = if (verified) Cloud.listenPlaces { places = it } else null
        onDispose { stop?.invoke() }
    }
    LaunchedEffect(places) {
        skies = withContext(Dispatchers.IO) { places.mapNotNull { (n, p) -> Weather.now(p)?.let { n to it } }.toMap() }
        if (places.isNotEmpty()) Widgets.refresh(ctx)
    }
    val me = who ?: ""
    val mine = places[me]
    val piled = ORDER.filter { places[it]?.up == today() }

    fun setTown() {
        if (town.isBlank()) return
        note = "Looking…"
        val wanted = town
        scope.launch {
            val found = withContext(Dispatchers.IO) { Weather.find(wanted) }
            if (found == null) note = "No town by that name." else {
                Cloud.setPlace(me, found.copy(up = mine?.up ?: ""))
                town = ""
                note = ""
                editing = false
            }
        }
    }

    Column(Modifier.fillMaxWidth().background(Orange).padding(horizontal = 18.dp, vertical = 28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlusMark(10.dp, onAcc)
            BasicText("OUTSIDE, RIGHT NOW", style = geo(700, 10.sp, onAcc, tracking = 1.4.sp))
        }
        Spacer(Modifier.height(10.dp))
        BasicText(
            if (verified) weatherLine(skies).replace("bc", "b*", ignoreCase = true) else "Claim your name to see who is freezing.",
            style = sans(800, 28.sp, onAcc, tracking = (-1).sp, line = 31.sp),
        )
        Spacer(Modifier.height(18.dp))
        ORDER.forEach { n ->
            val p = places[n]
            val s = skies[n]
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(onAcc.copy(alpha = 0.25f)))
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                FriendMark(n, 10.dp, onAcc.copy(alpha = 0.85f))
                Spacer(Modifier.width(8.dp))
                BasicText(n, Modifier.width(50.dp), style = sans(800, 11.sp, onAcc, tracking = 0.6.sp))
                BasicText(p?.town ?: "no town yet", Modifier.weight(1f), style = sans(500, 14.sp, onAcc))
                if (s != null) BasicText(s.word, Modifier.padding(end = 12.dp), style = sans(700, 10.sp, onAcc.copy(alpha = 0.78f), tracking = 0.8.sp))
                BasicText(s?.let { "${it.temp}°" } ?: "—", style = sansNum(300, 30.sp, onAcc, tracking = (-1).sp))
            }
        }
        if (!verified) {
            Spacer(Modifier.height(12.dp))
            Press("WHO ARE YOU?", true, onWho)
        } else {
            if (mine == null || editing) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    BasicTextField(
                        value = town,
                        onValueChange = { if (it.length <= 40) town = it },
                        singleLine = true,
                        textStyle = sans(500, 18.sp, onAcc),
                        cursorBrush = SolidColor(onAcc),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { setTown() }),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            Column {
                                Box(Modifier.padding(vertical = 8.dp)) {
                                    if (town.isEmpty()) BasicText("Your town", style = sans(500, 18.sp, onAcc.copy(alpha = 0.5f)))
                                    inner()
                                }
                                Spacer(Modifier.fillMaxWidth().height(2.dp).background(onAcc))
                            }
                        },
                    )
                    Spacer(Modifier.width(12.dp))
                    Press("SET", true) { setTown() }
                }
                if (note.isNotEmpty()) BasicText(note, Modifier.padding(top = 8.dp), style = sans(500, 12.sp, onAcc))
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (mine != null && me !in piled) {
                    Press("HAAN B*", true) { Cloud.setPlace(me, mine.copy(up = today())) }
                    Spacer(Modifier.width(8.dp))
                }
                Press("SCRIBBLE", false, onSketch)
                Spacer(Modifier.weight(1f))
                if (mine != null) BasicText(
                    if (editing) "KEEP TOWN" else "CHANGE TOWN",
                    Modifier.pointerInput(Unit) { detectTapGestures { editing = !editing } }.padding(8.dp),
                    style = sans(700, 10.sp, onAcc.copy(alpha = 0.78f), tracking = 0.8.sp),
                )
            }
            if (piled.isNotEmpty()) BasicText(
                "In on it: " + piled.joinToString(", "),
                Modifier.padding(top = 10.dp), style = sans(500, 13.sp, onAcc),
            )
            if (piled.size >= 2) {
                Spacer(Modifier.height(12.dp))
                Press("AAJ RAAT KA PLAN RAKHA JAYE?", true, onPlan)
            }
        }
    }
}
