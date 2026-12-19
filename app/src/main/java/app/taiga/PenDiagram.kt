package app.taiga

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val FRAME_COUNT = 48

private val HOUSE_RULES = listOf(
    "No tampering with a pen’s internal ballast.",
    "A heavy pen that flies off a thin one has lost. No protests.",
    "In a standard round, nobody changes pens unless one leaks or snaps.",
)

/**
 * Sticky scroll-driven exploded pen showcase.
 * Zero 3D engine overhead: scrubs 48 pre-rendered transparent WebP frames from
 * assets/pen_frames/pen_00.webp .. pen_47.webp as the user scrolls, pinning the
 * pen in view while the rules reveal beneath it before settling at the bottom.
 */
@Composable
fun PenDiagram(
    modifier: Modifier = Modifier,
    ink: Color = Black,
    rules: List<String> = HOUSE_RULES,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val screenHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx() }

    // Load pre-rendered frames asynchronously on IO dispatcher
    var frames by remember { mutableStateOf<List<ImageBitmap>>(emptyList()) }
    LaunchedEffect(context) {
        frames = withContext(Dispatchers.IO) { loadPenFrames(context) }
    }

    val runwayHeight = 1120.dp
    val stickyHeight = 360.dp
    val runwayHeightPx = with(density) { runwayHeight.toPx() }
    val stickyHeightPx = with(density) { stickyHeight.toPx() }
    val pinTopPx = screenHeightPx * 0.16f

    var stickyOffsetPx by remember { mutableFloatStateOf(0f) }
    var progress by remember { mutableFloatStateOf(0f) }

    Box(
        modifier
            .fillMaxWidth()
            .height(runwayHeight)
            .onGloballyPositioned { coords ->
                val topY = coords.positionInWindow().y
                val maxTravel = (runwayHeightPx - stickyHeightPx).coerceAtLeast(1f)
                val offset = (pinTopPx - topY).coerceIn(0f, maxTravel)
                stickyOffsetPx = offset
                progress = (offset / maxTravel).coerceIn(0f, 1f)
            },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .height(stickyHeight)
                .graphicsLayer { translationY = stickyOffsetPx },
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(760f / 500f),
                contentAlignment = Alignment.Center,
            ) {
                if (frames.isNotEmpty()) {
                    val idx = (progress * (frames.size - 1)).roundToInt().coerceIn(0, frames.lastIndex)
                    Image(
                        bitmap = frames[idx],
                        contentDescription = "Exploded view of a ballpoint pen",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Fallback2DPenCanvas(e = progress, ink = ink)
                }
            }

            Spacer(Modifier.height(10.dp))

            // Active rule reveal tied to scroll progress
            if (rules.isNotEmpty()) {
                val ruleIdx = ((progress * rules.size).toInt()).coerceIn(0, rules.lastIndex)
                val segSize = 1f / rules.size
                val localT = ((progress - ruleIdx * segSize) / segSize).coerceIn(0f, 1f)
                val alpha = when {
                    localT < 0.15f -> localT / 0.15f
                    localT > 0.85f && ruleIdx < rules.lastIndex -> (1f - localT) / 0.15f
                    else -> 1f
                }.coerceIn(0.25f, 1f)

                Spacer(Modifier.fillMaxWidth().height(1.dp).background(ink.copy(alpha = 0.22f)))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                        .graphicsLayer { this.alpha = alpha },
                    verticalAlignment = Alignment.Top,
                ) {
                    BasicText(
                        "${ruleIdx + 1}",
                        Modifier.width(36.dp),
                        style = sans(800, 26.sp, Orange, tracking = (-0.8).sp),
                    )
                    BasicText(
                        rules[ruleIdx],
                        Modifier.weight(1f),
                        style = sans(400, 15.sp, ink.copy(alpha = 0.84f), line = 22.sp),
                    )
                }
            }
        }
    }
}

private fun loadPenFrames(context: Context): List<ImageBitmap> {
    val result = ArrayList<ImageBitmap>(FRAME_COUNT)
    val opts = BitmapFactory.Options().apply { inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888 }
    for (i in 0 until FRAME_COUNT) {
        val path = "pen_frames/pen_%02d.webp".format(i)
        val bmp = runCatching {
            context.assets.open(path).use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)?.asImageBitmap()
            }
        }.getOrNull() ?: break
        result.add(bmp)
    }
    return result
}

@Composable
private fun Fallback2DPenCanvas(e: Float, ink: Color) {
    val measurer = rememberTextMeasurer()
    val labelStyle = sans(800, 9.sp, ink, tracking = 1.sp)
    val parts = remember {
        listOf(
            Triple("CLICKER", 118f to 14f, 6f),
            Triple("BARREL", 132f to 80f, 34f),
            Triple("SPRING", 146f to 40f, 130f),
            Triple("REFILL", 172f to 85f, 186f),
            Triple("CONE AND TIP", 212f to 60f, 287f),
        )
    }

    Canvas(Modifier.fillMaxSize()) {
        val s = size.width / 380f
        val cy = 115f
        val th = 15f
        fun px(x: Float) = x * s
        fun at(idx: Int): Float {
            val (_, span, x1) = parts[idx]
            return span.first + (x1 - span.first) * e
        }

        drawLine(
            ink.copy(alpha = 0.35f * e),
            Offset(0f, px(cy)),
            Offset(size.width, px(cy)),
            strokeWidth = 1f * s,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f * s, 5f * s)),
        )

        val barrelX = at(1)
        drawRoundRect(Paper, Offset(px(barrelX), px(cy - th)), Size(px(80f), px(2 * th)), CornerRadius(px(6f)))
        drawRoundRect(ink, Offset(px(barrelX), px(cy - th)), Size(px(80f), px(2 * th)), CornerRadius(px(6f)), style = Stroke(2f * s))

        val btnX = at(0)
        drawRoundRect(Orange, Offset(px(btnX), px(cy - 8f)), Size(px(14f), px(16f)), CornerRadius(px(4f)))
        drawRoundRect(ink, Offset(px(btnX), px(cy - 8f)), Size(px(14f), px(16f)), CornerRadius(px(4f)), style = Stroke(2f * s))

        val sprX = at(2)
        val spring = Path().apply {
            moveTo(px(sprX), px(cy))
            for (i in 1..8) lineTo(px(sprX + 40f * i / 8f), px(cy + if (i % 2 == 1) -9f else 9f))
            lineTo(px(sprX + 40f), px(cy))
        }
        drawPath(spring, ink, style = Stroke(1.6f * s))

        val rfX = at(3)
        drawRect(Orange, Offset(px(rfX), px(cy - 3f)), Size(px(85f), px(6f)))
        drawRect(ink, Offset(px(rfX), px(cy - 3f)), Size(px(85f), px(6f)), style = Stroke(1.4f * s))

        val cnX = at(4)
        val cone = Path().apply {
            moveTo(px(cnX), px(cy - th))
            lineTo(px(cnX + 52f), px(cy - 4f))
            lineTo(px(cnX + 60f), px(cy))
            lineTo(px(cnX + 52f), px(cy + 4f))
            lineTo(px(cnX), px(cy + th))
            close()
        }
        drawPath(cone, Paper)
        drawPath(cone, ink, style = Stroke(2f * s))

        parts.forEachIndexed { i, (label, span, _) ->
            val mid = at(i) + span.second / 2f
            val up = i % 2 == 0
            val a = e * e
            val y0 = if (up) cy - th - 4f else cy + th + 4f
            val y1 = if (up) 52f else 174f
            drawLine(ink.copy(alpha = 0.6f * a), Offset(px(mid), px(y0)), Offset(px(mid), px(y1)), strokeWidth = 1f * s)
            val t = measurer.measure(label, labelStyle.copy(color = ink.copy(alpha = a)))
            val tx = (px(mid) - t.size.width / 2f).coerceIn(0f, size.width - t.size.width)
            drawText(t, topLeft = Offset(tx, if (up) px(y1) - t.size.height - 2f else px(y1) + 2f))
        }
    }
}
