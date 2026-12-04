package app.taiga

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

val LocalArt = staticCompositionLocalOf<Art> { error("Art not provided") }

private val TABS = listOf("Home", "Games", "Plans", "Archive")

@Composable
fun App(sil: Sil, art: Art) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("taiga", Context.MODE_PRIVATE) }
    var tab by remember { mutableStateOf(0) }
    var story by remember { mutableStateOf<String?>(null) }
    var profile by remember { mutableStateOf<String?>(null) }
    var who by remember { mutableStateOf(prefs.getString("who", null)) }
    var picking by remember { mutableStateOf(false) }
    var game by remember { mutableStateOf<String?>(null) }
    var forReal by remember { mutableStateOf(false) }
    var seen by remember { mutableStateOf(prefs.getStringSet("seen", emptySet()) ?: emptySet()) }

    CompositionLocalProvider(LocalArt provides art) {
    Box(Modifier.fillMaxSize().background(Black)) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                when (tab) {
                    0 -> HomeScreen(
                        sil = sil,
                        seen = seen,
                        onProfile = { profile = it },
                        onStory = { id ->
                            seen = seen + id
                            prefs.edit().putStringSet("seen", seen).apply()
                            story = id
                        },
                        onWho = { picking = true },
                    )
                    1 -> GamesScreen(who, art, active = game == null, onOpen = { game = it }, onWho = { picking = true })
                    2 -> PlansScreen(who, active = !forReal, onWho = { picking = true }, onForReal = { forReal = true })
                    3 -> ArchiveScreen(active = game == null && !forReal, onGame = { game = it }, onForReal = { forReal = true })
                    else -> Soon(TABS[tab])
                }
            }
            NavBar(tab) { tab = it }
        }

        story?.let { id -> StoryViewer(STORIES.first { it.id == id }) { story = null } }
        game?.let { k -> GameDetail(k, who, art) { game = null } }
        if (forReal) ForRealScreen(onBack = { forReal = false }, onPlans = { forReal = false; tab = 2 })
        profile?.let { n -> ProfileScreen(n, art) { profile = null } }
        if (picking) WhoDialog(
            current = who,
            onPick = { n ->
                who = n
                prefs.edit().putString("who", n).apply()
                picking = false
            },
            onDismiss = { picking = false },
        )
    }
    }
}

@Composable
private fun NavBar(selected: Int, onSelect: (Int) -> Unit) {
    val pos by animateFloatAsState(selected.toFloat(), label = "nav")
    Column(Modifier.fillMaxWidth().background(Black).navigationBarsPadding()) {
        Canvas(Modifier.fillMaxWidth().height(2.dp)) {
            drawRect(Paper.copy(alpha = 0.15f))
            val w = size.width / TABS.size
            drawRect(Orange, Offset(pos * w, 0f), Size(w, size.height))
        }
        Row(Modifier.fillMaxWidth().height(56.dp)) {
            TABS.forEachIndexed { i, t ->
                Box(
                    Modifier.weight(1f).fillMaxSize().pointerInput(i) { detectTapGestures { onSelect(i) } },
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(t, style = sans(if (i == selected) 700 else 500, 14.sp, if (i == selected) Paper else Paper.copy(alpha = 0.5f)))
                }
            }
        }
    }
}

@Composable
private fun Soon(name: String) {
    Box(Modifier.fillMaxSize().statusBarsPadding().padding(24.dp)) {
        Column(Modifier.align(Alignment.BottomStart)) {
            BasicText(name.uppercase(), style = sans(800, 44.sp, Paper, tracking = (-1.6).sp))
            Spacer(Modifier.height(8.dp))
            BasicText("Not built yet. Home comes first.", style = sans(400, 14.sp, Paper.copy(alpha = 0.6f)))
        }
    }
}

@Composable
private fun WhoDialog(current: String?, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().background(Black).padding(24.dp)) {
            BasicText("WHO ARE YOU?", style = sans(600, 12.sp, Orange, tracking = 1.4.sp))
            Spacer(Modifier.height(14.dp))
            PLAYERS.reversed().forEach { n ->
                BasicText(
                    n,
                    Modifier.fillMaxWidth().pointerInput(n) { detectTapGestures { onPick(n) } }.padding(vertical = 12.dp),
                    style = sans(if (n == current) 800 else 300, 34.sp, Paper, tracking = (-1).sp),
                )
            }
        }
    }
}
