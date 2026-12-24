package app.taiga

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.pow
import kotlin.math.roundToInt

data class RivalryEvent(
    val label: String,
    val source: String,
    /** Result from the first selected member's perspective: win=1, draw=0.5, loss=0. */
    val scoreA: Float,
)

data class RivalryCurves(
    val performanceA: List<Float>,
    val performanceB: List<Float>,
    val ratingA: List<Float>,
    val ratingB: List<Float>,
)

/** Builds cumulative match points and a zero-sum pairwise Elo trace from recorded outcomes. */
fun rivalryCurves(
    outcomes: List<Float>,
    initialRating: Float = 1500f,
    kFactor: Float = 32f,
): RivalryCurves {
    require(initialRating.isFinite() && initialRating > 0f) { "Initial rating must be finite and positive." }
    require(kFactor.isFinite() && kFactor >= 0f) { "K-factor must be finite and non-negative." }
    require(outcomes.all { it.isFinite() && it in 0f..1f }) { "Every result must be a win, draw, or loss score." }

    val performanceA = mutableListOf(0f)
    val performanceB = mutableListOf(0f)
    val ratingA = mutableListOf(initialRating)
    val ratingB = mutableListOf(initialRating)
    var a = initialRating.toDouble()
    var b = initialRating.toDouble()

    outcomes.forEach { scoreA ->
        performanceA += performanceA.last() + scoreA
        performanceB += performanceB.last() + (1f - scoreA)

        val expectedA = 1.0 / (1.0 + 10.0.pow((b - a) / 400.0))
        val delta = kFactor.toDouble() * (scoreA.toDouble() - expectedA)
        a += delta
        b -= delta
        ratingA += a.toFloat()
        ratingB += b.toFloat()
    }

    return RivalryCurves(performanceA, performanceB, ratingA, ratingB)
}

@Composable
fun RivalryCharts(a: String, b: String, events: List<RivalryEvent>) {
    val curves = remember(a, b, events) { rivalryCurves(events.map { it.scoreA }) }
    Column(Modifier.fillMaxWidth().padding(bottom = 34.dp)) {
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.25f)))
        Spacer(Modifier.height(18.dp))
        Label("Rivalry lab", Orange)
        Spacer(Modifier.height(6.dp))
        BasicText(
            "${events.size} recorded encounters",
            style = sans(400, 13.sp, Paper.copy(alpha = 0.65f), tracking = 0.1.sp),
        )
        if (events.isEmpty()) {
            Spacer(Modifier.height(14.dp))
            BasicText(
                "No comparable results are recorded for this pair yet.",
                style = sans(400, 14.sp, Paper.copy(alpha = 0.78f), line = 20.sp),
            )
        } else {
            Spacer(Modifier.height(22.dp))
            TrendBlock(
                title = "HISTORICAL PERFORMANCE",
                subtitle = "Cumulative head-to-head points",
                a = a,
                b = b,
                valuesA = curves.performanceA,
                valuesB = curves.performanceB,
                latestA = "${displayNumber(curves.performanceA.last())} PTS",
                latestB = "${displayNumber(curves.performanceB.last())} PTS",
                firstLabel = "0",
                lastLabel = events.last().label,
            )
            Spacer(Modifier.height(26.dp))
            TrendBlock(
                title = "RATING MOMENTUM",
                subtitle = "Pairwise Elo · starts at 1,500 · K = 32",
                a = a,
                b = b,
                valuesA = curves.ratingA,
                valuesB = curves.ratingB,
                latestA = curves.ratingA.last().roundToInt().toString(),
                latestB = curves.ratingB.last().roundToInt().toString(),
                firstLabel = "1,500",
                lastLabel = events.last().label,
            )
            Spacer(Modifier.height(14.dp))
            BasicText(
                "The x-axis follows encounter order: Ludo archive, Pool sessions, Pen-fighting S6, then other dated logged results. Some legacy records lack a shared calendar timestamp, so this is an event sequence rather than a fabricated cross-game date line. Elo is derived from these pairwise outcomes; it is not a stored TAIGA member rating.",
                style = sans(400, 11.sp, Paper.copy(alpha = 0.55f), line = 16.sp),
            )
        }
    }
}

@Composable
private fun TrendBlock(
    title: String,
    subtitle: String,
    a: String,
    b: String,
    valuesA: List<Float>,
    valuesB: List<Float>,
    latestA: String,
    latestB: String,
    firstLabel: String,
    lastLabel: String,
) {
    Label(title, Paper.copy(alpha = 0.62f))
    Spacer(Modifier.height(5.dp))
    BasicText(subtitle, style = sans(400, 13.sp, Paper.copy(alpha = 0.82f)))
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        LegendLine(a, Orange, latestA)
        LegendLine(b, Paper.copy(alpha = 0.78f), latestB)
    }
    Spacer(Modifier.height(4.dp))
    RivalryLinePlot(valuesA, valuesB)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        BasicText(firstLabel, style = geo(600, 8.sp, Dim, tracking = 0.5.sp))
        BasicText(lastLabel, style = geo(600, 8.sp, Dim, tracking = 0.5.sp), maxLines = 1)
    }
}

@Composable
private fun LegendLine(name: String, color: Color, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.width(13.dp).height(3.dp).background(color))
        BasicText(name, style = sans(700, 10.sp, color, tracking = 0.3.sp))
        BasicText(value, style = sans(400, 10.sp, color.copy(alpha = 0.72f)))
    }
}

@Composable
private fun RivalryLinePlot(valuesA: List<Float>, valuesB: List<Float>) {
    Canvas(Modifier.fillMaxWidth().height(160.dp)) {
        if (valuesA.isEmpty() || valuesA.size != valuesB.size) return@Canvas
        val all = valuesA + valuesB
        val minValue = all.minOrNull() ?: 0f
        val maxValue = all.maxOrNull() ?: 1f
        val spread = (maxValue - minValue).coerceAtLeast(1f)
        val low = minValue - spread * 0.10f
        val high = maxValue + spread * 0.10f
        val left = 5.dp.toPx()
        val right = 5.dp.toPx()
        val top = 10.dp.toPx()
        val bottom = 10.dp.toPx()
        val plotWidth = (size.width - left - right).coerceAtLeast(1f)
        val plotHeight = (size.height - top - bottom).coerceAtLeast(1f)
        fun x(index: Int): Float = left + plotWidth * index / (valuesA.lastIndex.coerceAtLeast(1))
        fun y(value: Float): Float = top + (high - value) / (high - low) * plotHeight

        for (i in 0..3) {
            val yy = top + plotHeight * i / 3f
            drawLine(Dim.copy(alpha = 0.42f), Offset(left, yy), Offset(size.width - right, yy), 1.dp.toPx())
        }

        fun drawSeries(values: List<Float>, color: Color, strokeWidth: Float) {
            val path = Path()
            values.forEachIndexed { index, value ->
                val point = Offset(x(index), y(value))
                if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
            }
            drawPath(path, color, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
            val last = Offset(x(values.lastIndex), y(values.last()))
            drawCircle(color, 4.dp.toPx(), last)
        }

        drawSeries(valuesB, Paper.copy(alpha = 0.78f), 2.5.dp.toPx())
        drawSeries(valuesA, Orange, 3.dp.toPx())
    }
}

private fun displayNumber(value: Float): String =
    if (kotlin.math.abs(value - value.roundToInt()) < 0.05f) value.roundToInt().toString()
    else String.format(java.util.Locale.US, "%.1f", value)
