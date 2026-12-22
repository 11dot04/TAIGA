package app.taiga

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sin

/*
 * Two screens that used to be one. The chain is the Spotify Wrapped Party keepsake: the card Spotify made
 * from the group's listening, shown whole and untouched. The playlist is "Certified Noise", which is a
 * different thing and lives on Spotify.
 */

private val Lav = Color(0xFFA897FF)
private val Night = Color(0xFF000000)
private const val PLAYLIST_URL = "https://open.spotify.com/playlist/04ofZMIhJJX1taWZIAPOaF"

/** The Wrapped Party card, whole. It carries its own title, tagline and link, so nothing is laid over it. */
@Composable
fun ChainScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val bmp = assetBitmap("playlist/chain-card.webp")
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) androidx.compose.runtime.withFrameNanos { t = (it / 1_000_000L) / 1000f }
    }
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(320)) }
    Box(
        Modifier.fillMaxSize()
            // the card's own top and bottom colours, so the bands above and below it are not seen
            .background(Brush.verticalGradient(listOf(Color(0xFF202020), Color(0xFF2D2636))))
            .graphicsLayer { alpha = a.value }
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        if (bmp != null) {
            Image(
                bmp.asImageBitmap(), "Our Group Chain, a keepsake from the Spotify Wrapped Party",
                Modifier.fillMaxSize().graphicsLayer { translationY = sin(t * 0.5f) * 5f },
                contentScale = ContentScale.Fit,
            )
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}

@Composable
fun PlaylistScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(320)) }
    Box(
        Modifier.fillMaxSize().background(Night)
            .graphicsLayer { alpha = a.value }
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(start = 18.dp, end = 18.dp, top = 22.dp, bottom = 130.dp)) {
            BasicText("TAIGA PLAYLIST", style = sans(800, 12.sp, Lav, tracking = 1.4.sp))
            Spacer(Modifier.height(56.dp))
            BasicText("17", style = sans(900, 150.sp, Lav, tracking = (-8).sp, line = 130.sp))
            BasicText("tracks", style = sans(300, 26.sp, Lav, tracking = (-0.8).sp))
            Spacer(Modifier.height(36.dp))
            BasicText("Certified Noise", style = sans(800, 40.sp, Lav, tracking = (-1.8).sp, line = 40.sp))
            Spacer(Modifier.height(16.dp))
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(Lav.copy(alpha = 0.35f)))
            Spacer(Modifier.height(12.dp))
            LabelRow("LIST:", "Certified Noise", Lav, strong = true)
            Spacer(Modifier.height(8.dp))
            LabelRow("SIZE:", "17 tracks on 6 Dec", Lav)
            Spacer(Modifier.height(32.dp))
            Box(
                Modifier.border(1.5.dp, Lav)
                    .pointerInput(Unit) {
                        detectTapGestures {
                            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PLAYLIST_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }
                    }
                    .padding(horizontal = 18.dp, vertical = 13.dp),
            ) {
                ArrowLabel("OPEN IN SPOTIFY", Dir.NE, sans(800, 12.sp, Lav, tracking = 1.2.sp), Lav)
            }
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}
