package app.taiga

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

val Black = Color(0xFF0E0E0E)
val Paper = Color(0xFFF3F3EF)
val Orange = Color(0xFFFF3D00)
val Grey = Color(0xFF5C5C58)

private fun inter(w: Int) = Font(
    R.font.inter_tight,
    weight = FontWeight(w),
    variationSettings = FontVariation.Settings(FontVariation.weight(w)),
)

/** Inter Tight, every weight we use. Within one phrase only the weight changes, never the size. */
val Sans = FontFamily(listOf(300, 400, 500, 600, 700, 800, 900).map { inter(it) })

/** Fraunces italic: an accent, used sparingly. */
val Serif = FontFamily(Font(R.font.fraunces_italic, FontWeight.Normal, FontStyle.Italic))

/** Fraunces upright, light and high contrast: the dates and titles on the tickets. */
val SerifRoman = FontFamily(
    Font(
        R.font.fraunces,
        weight = FontWeight.Light,
        variationSettings = FontVariation.Settings(FontVariation.weight(300), FontVariation.Setting("opsz", 72f)),
    ),
    Font(
        R.font.fraunces,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400), FontVariation.Setting("opsz", 72f)),
    ),
)

private fun monte(w: Int) = Font(
    R.font.montserrat,
    weight = FontWeight(w),
    variationSettings = FontVariation.Settings(FontVariation.weight(w)),
)

/** Montserrat: labels and small details only. Headers stay in the grotesque (Inter Tight). */
val Geo = FontFamily(listOf(300, 400, 500, 600, 700).map { monte(it) })

val Script = FontFamily(Font(R.font.mr_dafoe))

fun sans(weight: Int, size: TextUnit, color: Color = Paper, tracking: TextUnit = 0.sp, line: TextUnit = TextUnit.Unspecified) =
    TextStyle(fontFamily = Sans, fontWeight = FontWeight(weight), fontSize = size, color = color, letterSpacing = tracking, lineHeight = line)

fun smooth(a: Float, b: Float, x: Float): Float {
    val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

val Tight = (-0.03).em

fun geo(weight: Int, size: TextUnit, color: Color = Paper, tracking: TextUnit = 0.sp, line: TextUnit = TextUnit.Unspecified) =
    TextStyle(fontFamily = Geo, fontWeight = FontWeight(weight), fontSize = size, color = color, letterSpacing = tracking, lineHeight = line)
