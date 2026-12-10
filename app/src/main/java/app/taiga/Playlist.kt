package app.taiga

import android.content.Intent
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sin

/*
 * The playlist screen. One bitmap, the Spotify Wrapped Party chain, set moving: the aurora behind it
 * and the chain itself flow slowly, as if the picture were wet. The warp is an AGSL shader, so it needs
 * Android 13; below that the picture only drifts. If the shader fails to compile it is simply left off.
 */

private val Lav = Color(0xFFA897FF)
private val Night = Color(0xFF05040B)
private const val PLAYLIST_URL = "https://open.spotify.com/playlist/04ofZMIhJJX1taWZIAPOaF"

private const val LIQUID = """
uniform shader img;
uniform float2 size;
uniform float t;
half4 main(float2 p) {
    float2 uv = p / size;
    float2 d = float2(
        sin(uv.y * 5.0 + t * 0.7) + 0.5 * sin(uv.y * 11.0 - t * 0.45),
        cos(uv.x * 4.0 + t * 0.6) + 0.5 * cos(uv.x * 9.0 + t * 0.5)
    );
    float2 q = clamp(p + d * size.x * 0.014, float2(0.0), size - 1.0);
    half4 c = img.eval(q);
    half r = img.eval(clamp(q + float2(3.0, 0.0), float2(0.0), size - 1.0)).r;
    half b = img.eval(clamp(q - float2(3.0, 0.0), float2(0.0), size - 1.0)).b;
    return half4(r, c.g, b, 1.0);
}
"""

@Composable
private fun Modifier.liquid(time: () -> Float): Modifier =
    if (Build.VERSION.SDK_INT >= 33) liquidApi33(time)
    else graphicsLayer {
        val t = time()
        scaleX = 1.06f; scaleY = 1.06f
        translationX = sin(t * 0.4f) * 14f
        translationY = sin(t * 0.3f + 1f) * 10f
    }

@RequiresApi(33)
@Composable
private fun Modifier.liquidApi33(time: () -> Float): Modifier {
    val shader = remember { runCatching { RuntimeShader(LIQUID) }.getOrNull() } ?: return this
    return graphicsLayer {
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("t", time())
        renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "img").asComposeRenderEffect()
    }
}

@Composable
fun PlaylistScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    StatusIcons(dark = false)
    val ctx = LocalContext.current
    val bmp = assetBitmap("playlist/chain.webp")
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) androidx.compose.runtime.withFrameNanos { t = (it / 1_000_000L) / 1000f }
    }
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(320)) }

    Box(
        Modifier.fillMaxSize().background(Night)
            .graphicsLayer { alpha = a.value }
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 110.dp)) {
            Box(Modifier.fillMaxWidth().aspectRatio(1080f / 1240f)) {
                if (bmp != null) {
                    Image(
                        bmp.asImageBitmap(), "The group chain",
                        Modifier.fillMaxSize().liquid { t },
                        contentScale = ContentScale.FillWidth,
                    )
                }
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(120.dp)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Night))),
                )
                BasicText(
                    "TAIGA PLAYLIST", Modifier.statusBarsPadding().padding(start = 18.dp, top = 18.dp),
                    style = sans(800, 12.sp, Lav, tracking = 1.4.sp),
                )
            }
            Column(Modifier.padding(horizontal = 18.dp)) {
                BasicText("Our Group Chain", style = sans(800, 40.sp, Lav, tracking = (-1.8).sp, line = 38.sp))
                Spacer(Modifier.height(16.dp))
                Spacer(Modifier.fillMaxWidth().height(1.dp).background(Lav.copy(alpha = 0.35f)))
                Spacer(Modifier.height(12.dp))
                LabelRow("LIST:", "Certified Noise", Lav, strong = true)
                Spacer(Modifier.height(8.dp))
                LabelRow("SIZE:", "17 tracks on 6 Dec", Lav)
                Spacer(Modifier.height(8.dp))
                LabelRow("MADE:", "Spotify Wrapped Party, 5 Dec 2026", Lav)
                Spacer(Modifier.height(22.dp))
                BasicText(
                    "Spotify built the chain from the group’s listening. It carries four charms: a melting clock, a chequered flag, an infinity loop and a split heart.",
                    style = sans(400, 14.5.sp, Lav.copy(alpha = 0.9f), tracking = (-0.1).sp, line = 19.sp),
                )
                Spacer(Modifier.height(28.dp))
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
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}
