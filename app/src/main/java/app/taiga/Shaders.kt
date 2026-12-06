package app.taiga

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Reeded glass: the picture seen through a sheet of vertical ribs, each rib a small cylindrical lens.
 * [k] is how much of the picture each rib shows: 1 is clear glass (no change), near 0 is heavily
 * ribbed and smeared. [offset] slides the picture sideways behind the ribs, in pixels.
 *
 * AGSL needs Android 13. Below that, or if the shader fails to compile, the modifier does nothing and
 * the picture is simply shown clear. Nothing else in the app depends on it.
 */
private const val REEDED = """
uniform shader img;
uniform float2 size;
uniform float count;
uniform float k;
uniform float off;
half4 main(float2 p) {
    float w = size.x / count;
    float cell = floor(p.x / w);
    float lens = (fract(p.x / w) - 0.5) * 2.0;
    float x = (cell + 0.5) * w + lens * w * 0.5 * k + off;
    return img.eval(float2(clamp(x, 0.0, size.x - 1.0), p.y));
}
"""

@Composable
fun Modifier.reeded(ribs: Float = 24f, k: () -> Float, offset: () -> Float = { 0f }): Modifier =
    if (Build.VERSION.SDK_INT >= 33) reededApi33(ribs, k, offset) else this

@RequiresApi(33)
@Composable
private fun Modifier.reededApi33(ribs: Float, k: () -> Float, offset: () -> Float): Modifier {
    val shader = remember { runCatching { RuntimeShader(REEDED) }.getOrNull() } ?: return this
    return graphicsLayer {
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("count", ribs)
        shader.setFloatUniform("k", k().coerceIn(0.02f, 1f))
        shader.setFloatUniform("off", offset())
        renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "img").asComposeRenderEffect()
    }
}
