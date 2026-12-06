package app.taiga

import android.content.Context
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import kotlin.math.roundToInt

val Stone = Color(0xFFB9B9B2)
val Dim = Color(0xFF6D6D67)

/** Section heading. mode 0: light sans + orange serif accent. mode 1: serif lead-in + heavy caps. */
@Composable
fun Head(a: String, b: String, ink: Color, mode: Int = 0, size: TextUnit = 38.sp, no: String? = null) {
    val t = buildAnnotatedString {
        if (mode == 0) {
            withStyle(SpanStyle(fontFamily = Sans, fontWeight = FontWeight(300))) { append("$a ") }
            withStyle(SpanStyle(fontFamily = Serif, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Normal, color = if (ink == Black) Black else Orange)) { append(b) }
        } else {
            withStyle(SpanStyle(fontFamily = Serif, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Normal)) { append("$a ") }
            withStyle(SpanStyle(fontFamily = Sans, fontWeight = FontWeight(800))) { append(b.uppercase()) }
        }
    }
    if (no == null) BasicText(t, style = sans(400, size, ink, tracking = (-1).sp, line = size * 1.0f))
    else Column {
        // section number, as on the Rue Paris slides: a small figure above the heading
        BasicText(no, style = sans(600, 11.sp, ink.copy(alpha = 0.6f), tracking = 1.2.sp))
        Spacer(Modifier.height(8.dp))
        BasicText(t, style = sans(400, size, ink, tracking = (-1).sp, line = size * 1.0f))
    }
}

@Composable
fun Sec(bg: Color, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(bg).padding(horizontal = 18.dp, vertical = 34.dp), content = content)
}

@Composable
fun Label(text: String, color: Color, modifier: Modifier = Modifier) {
    BasicText(text.uppercase(), modifier, style = sans(700, 11.sp, color, tracking = 1.2.sp))
}

/** 0 → target, springing, the first time it is composed. */
@Composable
fun rememberGrow(target: Float): Float {
    var go by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { go = true }
    val f by animateFloatAsState(if (go) target else 0f, spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessLow), label = "grow")
    return f
}

/** A 40×60 trophy path, centred in the draw area. */
fun DrawScope.cup(path: Path, color: Color, outline: Boolean) {
    val sc = minOf(size.width / 40f, size.height / 60f)
    translate((size.width - 40f * sc) / 2f, 0f) {
        scale(sc, sc, pivot = Offset.Zero) {
            if (outline) drawPath(path, color, style = Stroke(1.2f)) else drawPath(path, color)
        }
    }
}

/** Lines over steps. [yFrac] maps a value to 0 (top) … 1 (bottom). One series is highlighted. */
@Composable
fun LineChart(
    series: List<List<Float>>,
    hi: Int,
    upto: Int,
    yFrac: (Float) -> Float,
    ticks: List<Pair<Float, String>>,
    modifier: Modifier = Modifier,
    height: Int = 230,
) {
    val tm = rememberTextMeasurer()
    val lab = TextStyle(fontFamily = Sans, fontWeight = FontWeight(800), fontSize = 11.sp, color = Dim)
    androidx.compose.foundation.Canvas(modifier.fillMaxWidth().height(height.dp)) {
        val left = 30.dp.toPx()
        val right = 12.dp.toPx()
        val pad = 16.dp.toPx()
        val h = size.height - pad * 2
        val n = series[0].size
        fun x(i: Int) = left + i * (size.width - left - right) / maxOf(1, n - 1)
        fun y(v: Float) = pad + yFrac(v) * h
        ticks.forEach { (v, t) ->
            val yy = y(v)
            val r = tm.measure(t, lab)
            drawText(r, topLeft = Offset(0f, yy - r.size.height / 2f))
            drawRect(Color(0xFF2B2B27), Offset(left - 4.dp.toPx(), yy), Size(size.width - left + 4.dp.toPx(), 1.dp.toPx()))
        }
        val order = series.indices.sortedBy { if (it == hi) 1 else 0 }
        order.forEach { k ->
            val s = series[k]
            val p = Path()
            p.moveTo(x(0), y(s[0]))
            for (i in 1..upto.coerceAtMost(n - 1)) {
                val mx = (x(i - 1) + x(i)) / 2f
                p.cubicTo(mx, y(s[i - 1]), mx, y(s[i]), x(i), y(s[i]))
            }
            drawPath(
                p, if (k == hi) Orange else Dim,
                style = Stroke(if (k == hi) 6.dp.toPx() else 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
        val u = upto.coerceAtMost(n - 1)
        drawRect(Paper, Offset(x(u) - 0.75.dp.toPx(), 6.dp.toPx()), Size(1.5.dp.toPx(), size.height - 12.dp.toPx()), alpha = 0.5f)
        drawCircle(Orange, 8.dp.toPx(), Offset(x(u), y(series[hi][u])))
    }
}

@Composable
fun Scrubber(value: Int, max: Int, onChange: (Int) -> Unit) {
    val cur by rememberUpdatedState(onChange)
    Canvas(
        Modifier.fillMaxWidth().height(40.dp)
            .pointerInput(max) { detectTapGestures { o -> cur((o.x / size.width * max).roundToInt().coerceIn(0, max)) } }
            .pointerInput(max) {
                detectHorizontalDragGestures { c, _ ->
                    c.consume()
                    cur((c.position.x / size.width * max).roundToInt().coerceIn(0, max))
                }
            },
    ) {
        val pad = 10.dp.toPx()
        val w = size.width - pad * 2
        val cy = size.height / 2f
        drawLine(Color(0xFF2B2B27), Offset(pad, cy), Offset(pad + w, cy), 4.dp.toPx(), StrokeCap.Round)
        val px = pad + w * value / max.coerceAtLeast(1)
        drawLine(Orange, Offset(pad, cy), Offset(px, cy), 4.dp.toPx(), StrokeCap.Round)
        for (i in 0..max) drawCircle(Dim, 2.dp.toPx(), Offset(pad + w * i / max.coerceAtLeast(1), cy))
        drawCircle(Paper, 10.dp.toPx(), Offset(px, cy))
    }
}

// ───────── data ─────────

class Sess(val d: String, val v: List<Int?>)

val POOL = listOf(
    Sess("2026-11-08", listOf(9, 2, 2, null)),
    Sess("2026-11-09", listOf(4, 3, 1, null)),
    Sess("2026-11-10", listOf(3, 3, 0, null)),
    Sess("2026-11-10", listOf(5, 0, 1, null)),
    Sess("2026-11-20", listOf(5, 3, 3, null)),
    Sess("2026-11-29", listOf(2, 1, 2, 0)),
    Sess("2026-11-29", listOf(5, 3, 7, null)),
    Sess("2026-11-30", listOf(6, 2, 7, null)),
)

private val MONTHS = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")
fun dayLabel(d: String) = "${d.substring(8).trimStart('0')} ${MONTHS[d.substring(5, 7).toInt() - 1]}"

val STAND = listOf("ARYR", "NIKK", "ARYK", "AYUR")

class Md(val t: String, val x: String, val whenS: String, val order: List<String>, val overall: List<String>)
class Ludo(val md: List<Md>, val res: Map<String, List<Int>>, val cum: Map<String, List<Int>>)

fun loadLudo(ctx: Context): Ludo {
    val j = JSONObject(ctx.assets.open("ludo.json").bufferedReader().use { it.readText() })
    val md = j.getJSONArray("md")
    fun strs(a: org.json.JSONArray) = (0 until a.length()).map { a.getString(it) }
    fun ints(a: org.json.JSONArray) = (0 until a.length()).map { a.getInt(it) }
    val mds = (0 until md.length()).map {
        val o = md.getJSONObject(it)
        Md(o.getString("t"), o.getString("x"), o.getString("when"), strs(o.getJSONArray("order")), strs(o.getJSONArray("overall")))
    }
    fun table(k: String): Map<String, List<Int>> {
        val o = j.getJSONObject(k)
        return STAND.associateWith { ints(o.getJSONArray(it)) }
    }
    return Ludo(mds, table("res"), table("cum"))
}
