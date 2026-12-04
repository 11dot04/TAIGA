package app.taiga

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.random.Random

/**
 * A profile: the halftone portrait assembles itself out of scattered dots when it opens (tap the
 * portrait to run it again), then the trophy cabinet, the signature pen and the numbers.
 */
@Composable
fun ProfileScreen(name: String, art: Art, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val p = PROFILES.getValue(name)
    Column(
        Modifier
            .fillMaxSize()
            .background(Black)
            .pointerInput(Unit) { detectTapGestures { } }
            .verticalScroll(rememberScrollState()),
    ) {
        Hero(name, p, art, onBack)
        Cabinet(p)
        PenSection(p.pen)
        Numbers(p)
        Spacer(Modifier.height(40.dp).navigationBarsPadding())
    }
}

@Composable
private fun Hero(name: String, p: Profile, art: Art, onBack: () -> Unit) {
    val dots = art.portraits.getValue(name)
    val n = dots.size / 3
    // Where each dot starts (scattered) and when it sets off
    val scatter = remember(name) {
        val r = Random(name.hashCode())
        FloatArray(n * 3).also { s ->
            for (i in 0 until n) {
                val a = r.nextFloat() * 6.2832f
                val d = 70f + r.nextFloat() * 230f
                s[i * 3] = kotlin.math.cos(a) * d
                s[i * 3 + 1] = kotlin.math.sin(a) * d
                // dots near the middle of the face set off first
                val dx = dots[i * 3] - Art.PW / 2
                val dy = dots[i * 3 + 1] - Art.PH * 0.4f
                val dist = kotlin.math.sqrt(dx * dx + dy * dy) / 300f
                s[i * 3 + 2] = (dist * 0.35f + r.nextFloat() * 0.15f).coerceIn(0f, 0.5f)
            }
        }
    }
    var replay by remember { mutableIntStateOf(0) }
    val t = remember { Animatable(0f) }
    LaunchedEffect(name, replay) {
        t.snapTo(0f)
        t.animateTo(1f, tween(1700, easing = LinearEasing))
    }

    BoxWithConstraints(
        Modifier.fillMaxWidth().background(p.hero).pointerInput(Unit) { detectTapGestures { replay += 1 } },
    ) {
        val h = maxWidth * (Art.PH / Art.PW)
        Canvas(Modifier.fillMaxWidth().height(h)) {
            val k = size.width / Art.PW
            val tt = t.value
            for (i in 0 until n) {
                val u = ((tt - scatter[i * 3 + 2]) / 0.5f).coerceIn(0f, 1f)
                val e = 1f - (1f - u) * (1f - u) * (1f - u)
                val x = (dots[i * 3] + scatter[i * 3] * (1f - e)) * k
                val y = (dots[i * 3 + 1] + scatter[i * 3 + 1] * (1f - e)) * k
                val r = dots[i * 3 + 2] * k * (0.4f + 0.6f * e)
                drawCircle(Black.copy(alpha = e), r, Offset(x, y))
            }
        }
        BasicText(
            "← BACK",
            Modifier.statusBarsPadding().padding(18.dp).pointerInput(Unit) { detectTapGestures { onBack() } },
            style = sans(700, 12.sp, Black, tracking = 1.4.sp),
        )
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 18.dp, vertical = 16.dp)) {
            BasicText(name, style = sans(800, 72.sp, Black, tracking = (-3).sp, line = 68.sp))
            Spacer(Modifier.height(6.dp))
            BasicText(p.title.uppercase(), style = sans(600, 12.sp, Black, tracking = 1.4.sp))
        }
    }
}

@Composable
private fun SectionTitle(light: String, bold: String, serifLead: Boolean = false) {
    Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.Bottom) {
        if (serifLead) {
            BasicText(light, style = androidx.compose.ui.text.TextStyle(fontFamily = Serif, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, fontSize = 30.sp, color = Paper))
        } else {
            BasicText(light, style = sans(300, 30.sp, Paper, tracking = (-0.9).sp))
        }
        Spacer(Modifier.width(8.dp))
        BasicText(bold, style = sans(800, 30.sp, Paper, tracking = (-0.9).sp))
    }
}

@Composable
private fun Cabinet(p: Profile) {
    val total = p.shelves.sumOf { it.seasons.size }
    Column(Modifier.padding(top = 40.dp)) {
        SectionTitle("The", "CABINET", serifLead = true)
        Spacer(Modifier.height(6.dp))
        BasicText(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight(800))) { append("$total") }
                append(if (total == 1) " title" else " titles")
            },
            Modifier.padding(horizontal = 18.dp),
            style = sans(300, 15.sp, Paper.copy(alpha = 0.7f)),
        )
        Spacer(Modifier.height(22.dp))
        p.shelves.forEach { ShelfRow(it) }
    }
}

@Composable
private fun ShelfRow(s: Shelf) {
    val art = LocalArt.current
    val cup = art.cups[s.cup]
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.25f)))
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            BasicText(s.game.uppercase(), style = sans(700, 13.sp, Paper, tracking = 0.8.sp))
            if (s.seasons.isNotEmpty()) BasicText("×${s.seasons.size}", style = sans(800, 13.sp, Orange))
        }
        Spacer(Modifier.height(14.dp))
        if (s.seasons.isEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(24.dp, 36.dp)) {
                    scale(size.width / 40f, pivot = Offset.Zero) { drawPath(cup, Paper.copy(alpha = 0.3f), style = Stroke(1.4f)) }
                }
                Spacer(Modifier.width(14.dp))
                BasicText("Still to win.", style = sans(400, 13.sp, Paper.copy(alpha = 0.55f)))
            }
        } else {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                s.seasons.forEach { season ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Canvas(Modifier.size(40.dp, 60.dp)) {
                            scale(size.width / 40f, pivot = Offset.Zero) { drawPath(cup, Paper) }
                        }
                        Spacer(Modifier.height(8.dp))
                        BasicText(season, style = geo(500, 10.sp, Paper.copy(alpha = 0.7f), tracking = 0.8.sp))
                    }
                }
            }
        }
        Spacer(Modifier.height(22.dp))
    }
}

@Composable
private fun PenSection(pen: PenInfo) {
    Column(Modifier.padding(top = 28.dp)) {
        SectionTitle("Signature", "PEN")
        Spacer(Modifier.height(14.dp))
        Row(Modifier.padding(horizontal = 18.dp)) {
            BasicText(pen.brand.uppercase() + " ", style = sans(300, 22.sp, Paper, tracking = (-0.6).sp))
            BasicText(pen.model.uppercase(), style = sans(800, 22.sp, Paper, tracking = (-0.6).sp))
        }
        Spacer(Modifier.height(10.dp))
        BasicText(pen.note, Modifier.padding(horizontal = 18.dp), style = sans(400, 15.sp, Paper.copy(alpha = 0.8f), line = 21.sp))
        if (pen.others.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            BasicText("ALSO IN THE CASE", Modifier.padding(horizontal = 18.dp), style = sans(600, 11.sp, Orange, tracking = 1.4.sp))
            pen.others.forEach { (a, b) ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 9.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    BasicText(a, style = sans(700, 14.sp, Paper))
                    BasicText(b, Modifier.padding(start = 20.dp), style = sans(300, 14.sp, Paper.copy(alpha = 0.7f)))
                }
            }
        }
    }
}

@Composable
private fun Numbers(p: Profile) {
    Column(Modifier.padding(top = 36.dp)) {
        SectionTitle("By the", "NUMBERS")
        Spacer(Modifier.height(14.dp))
        NumRow("Ludo, Season 01", "Points over fifteen matchdays", p.ludoPoints)
        NumRow("Cutthroat Pool", "Frames won, 8 to 30 November", p.poolFrames)
    }
}

@Composable
private fun NumRow(title: String, note: String, value: Int) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.25f)))
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BasicText(title.uppercase(), style = sans(700, 13.sp, Paper, tracking = 0.8.sp))
                Spacer(Modifier.height(4.dp))
                BasicText(note, style = sans(400, 13.sp, Paper.copy(alpha = 0.65f), line = 17.sp))
            }
            BasicText("$value", style = sans(300, 52.sp, Paper, tracking = (-2).sp))
        }
    }
}
