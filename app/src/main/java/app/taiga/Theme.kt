package app.taiga

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import org.json.JSONObject

/*
 * Swiss / editorial palette and theme state.
 *
 * Black, Paper, Orange and Grey remain the names used across every screen, backed by live Compose
 * state so switching your theme (or previewing a friend's) updates the whole app immediately without
 * rewriting every caller.
 */

val BrandBlack = Color(0xFF000000)
val BrandPaper = Color(0xFFF3F3EF)
val BrandOrange = Color(0xFFFF3D00)
val BrandGrey = Color(0xFF5C5C58)

private const val INK_THRESHOLD = 0.179f

/** Readable ink colour (dark or light) for any background fill. */
fun inkFor(bg: Color, dark: Color = Black, light: Color = Paper): Color =
    if (bg.luminance() > INK_THRESHOLD) dark else light

/** Formats a Compose Color as uppercase `#RRGGBB`. */
fun Color.hex6(): String = String.format("#%06X", toArgb() and 0xFFFFFF)

/** Parses `#RRGGBB` or `RRGGBB` into an ARGB Int, or null if malformed. */
fun parseHexColor(raw: String): Int? {
    val clean = raw.trim().removePrefix("#")
    if (clean.length != 6) return null
    val rgb = clean.toLongOrNull(16) ?: return null
    return (0xFF000000L or rgb).toInt()
}

data class TaigaPalette(
    val black: Color,
    val paper: Color,
    val accent: Color,
    val grey: Color,
) {
    val onAccent: Color
        get() {
            val dark = if (black.luminance() < paper.luminance()) black else paper
            val light = if (black.luminance() < paper.luminance()) paper else black
            return if (accent.luminance() > INK_THRESHOLD) dark else light
        }
}

enum class ThemePreset(
    val id: String,
    val label: String,
    val city: String,
    val palette: TaigaPalette,
) {
    TAIGA("taiga", "TAIGA", "Original", TaigaPalette(BrandBlack, BrandPaper, BrandOrange, BrandGrey)),
    ZURICH("zurich", "ZÜRICH", "Signal Grid", TaigaPalette(Color(0xFF0D0D0D), Color(0xFFF4F1EA), Color(0xFFD61F1F), Color(0xFF6B6860))),
    OXBLOOD("oxblood", "OXBLOOD", "Dark Poster", TaigaPalette(Color(0xFF140808), Color(0xFFF0ECE6), Color(0xFFB81818), Color(0xFF635552))),
    KLEIN("klein", "KLEIN", "Ultramarine", TaigaPalette(Color(0xFF05070F), Color(0xFFF2F3F7), Color(0xFF1F3AFF), Color(0xFF565B6B))),
    ALPINE("alpine", "ALPINE", "Emerald", TaigaPalette(Color(0xFF07110E), Color(0xFFF2F4F2), Color(0xFF006B4F), Color(0xFF54635E))),
    NOIR("noir", "NOIR", "Monochrome", TaigaPalette(Color(0xFF000000), Color(0xFFF3F3EF), Color(0xFFE0E0DA), Color(0xFF5A5A56)));

    companion object {
        fun of(id: String?): ThemePreset = entries.firstOrNull { it.id == id } ?: TAIGA
    }
}

enum class HomeBg(val id: String, val label: String, val note: String) {
    CONTOURS("contours", "CONTOURS", "Topo peaks scaled by wins"),
    LAP("lap", "DAY LAP", "F1 circuit showing today elapsed"),
    INDIA("india", "MAP", "India plot of our weather towns"),
    COUNTDOWN("countdown", "10 YEARS", "Countdown to 2027"),
    GRID("grid", "DOT GRID", "Halftone poster grid");

    companion object {
        fun of(id: String?): HomeBg = entries.firstOrNull { it.id == id } ?: CONTOURS
    }
}

enum class ThemePolarity(val id: String, val label: String) {
    SPLIT("split", "SPLIT"),
    PAPER("paper", "PAPER"),
    BLACK("black", "INK");

    companion object {
        fun of(id: String?): ThemePolarity = entries.firstOrNull { it.id == id } ?: SPLIT
    }
}

enum class TextureLevel(val id: String, val label: String, val strength: Float) {
    CLEAN("clean", "CLEAN", 0.35f),
    PRINT("print", "PRINT", 1.0f),
    HEAVY("heavy", "HEAVY", 1.55f);

    companion object {
        fun of(id: String?): TextureLevel = entries.firstOrNull { it.id == id } ?: PRINT
    }
}

data class ThemeChoice(
    val preset: String = ThemePreset.TAIGA.id,
    val accent: Int? = null,
    val polarity: String = ThemePolarity.SPLIT.id,
    val texture: String = TextureLevel.PRINT.id,
    val homeBg: String = HomeBg.CONTOURS.id,
    val homeWidgets: Boolean = true,
    val gridMarks: Boolean = true,
    val reducedMotion: Boolean = false,
    val at: Long = 0L,
) {
    fun resolvedPreset(): ThemePreset = ThemePreset.of(preset)
    fun resolvedPolarity(): ThemePolarity = ThemePolarity.of(polarity)
    fun resolvedTexture(): TextureLevel = TextureLevel.of(texture)
    fun resolvedHomeBg(): HomeBg = HomeBg.of(homeBg)

    fun resolvedPalette(): TaigaPalette {
        val base = resolvedPreset().palette
        val acc = accent?.let { Color(it) } ?: base.accent
        return when (resolvedPolarity()) {
            ThemePolarity.SPLIT -> base.copy(accent = acc)
            ThemePolarity.PAPER -> base.copy(
                paper = Color(0xFFF7F5F0),
                black = Color(0xFF10100F),
                accent = acc,
            )
            ThemePolarity.BLACK -> base.copy(
                black = Color(0xFF000000),
                paper = Color(0xFFEDEDEA),
                accent = acc,
            )
        }
    }

    fun summary(): String = buildString {
        append(resolvedPreset().label)
        if (accent != null) append(" / ").append(Color(accent).hex6())
        append(" / ").append(resolvedPolarity().label)
    }

    fun encode(): String = JSONObject()
        .put("preset", preset)
        .apply { if (accent != null) put("accent", accent) }
        .put("polarity", polarity)
        .put("texture", texture)
        .put("homeBg", homeBg)
        .put("homeWidgets", homeWidgets)
        .put("gridMarks", gridMarks)
        .put("reducedMotion", reducedMotion)
        .put("at", at)
        .toString()

    companion object {
        fun decode(raw: String?): ThemeChoice? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val o = JSONObject(raw)
                ThemeChoice(
                    preset = o.optString("preset", ThemePreset.TAIGA.id),
                    accent = if (o.has("accent") && !o.isNull("accent")) o.getInt("accent") else null,
                    polarity = o.optString("polarity", ThemePolarity.SPLIT.id),
                    texture = o.optString("texture", TextureLevel.PRINT.id),
                    homeBg = o.optString("homeBg", HomeBg.CONTOURS.id),
                    homeWidgets = o.optBoolean("homeWidgets", true),
                    gridMarks = o.optBoolean("gridMarks", true),
                    reducedMotion = o.optBoolean("reducedMotion", false),
                    at = o.optLong("at", 0L),
                )
            }.getOrNull()
        }
    }
}

/** Spot inks offered in the Studio picker alongside freeform hex entry. */
val SPOT_INKS = listOf(
    Color(0xFFFF3D00), // TAIGA vermilion
    Color(0xFFD61F1F), // Zürich signal red
    Color(0xFFB81818), // Oxblood crimson
    Color(0xFF1F3AFF), // Klein ultramarine
    Color(0xFF006B4F), // Alpine emerald
    Color(0xFFE08B00), // Marigold ochre
    Color(0xFFE6006B), // Riso fluorescent pink
    Color(0xFF2B5B84), // Steel blueprint
    Color(0xFF8C7CFF), // Dust lavender
    Color(0xFFE0E0DA), // Bone grey
)

/** Live theme state for the active window. */
object ThemeState {
    private const val PREF_KEY = "theme_choice"

    var own by mutableStateOf(ThemeChoice())
    var preview by mutableStateOf<Pair<String, ThemeChoice>?>(null)
    var plateSwitchSeq by mutableIntStateOf(0)

    val active: ThemeChoice get() = preview?.second ?: own
    val palette: TaigaPalette get() = active.resolvedPalette()
    val gridMarks: Boolean get() = active.gridMarks
    val textureStrength: Float get() = active.resolvedTexture().strength
    val reducedMotion: Boolean get() = active.reducedMotion

    fun load(ctx: Context) {
        val raw = ctx.getSharedPreferences("taiga", Context.MODE_PRIVATE).getString(PREF_KEY, null)
        ThemeChoice.decode(raw)?.let { own = it }
    }

    fun applyOwn(ctx: Context, next: ThemeChoice, flash: Boolean = true) {
        val stamped = next.copy(at = System.currentTimeMillis())
        own = stamped
        preview = null
        ctx.getSharedPreferences("taiga", Context.MODE_PRIVATE).edit().putString(PREF_KEY, stamped.encode()).apply()
        if (flash && !stamped.reducedMotion) plateSwitchSeq++
    }

    fun startPreview(name: String, choice: ThemeChoice) {
        preview = name to choice
        if (!active.reducedMotion) plateSwitchSeq++
    }

    fun clearPreview() {
        if (preview != null) {
            preview = null
            if (!own.reducedMotion) plateSwitchSeq++
        }
    }
}

val LocalThemes = staticCompositionLocalOf<Map<String, ThemeChoice>> { emptyMap() }

// Live palette properties used across all existing screens.
val Black: Color get() = ThemeState.palette.black
val Paper: Color get() = ThemeState.palette.paper
val Orange: Color get() = ThemeState.palette.accent
val Grey: Color get() = ThemeState.palette.grey
val OnAccent: Color get() = ThemeState.palette.onAccent

/** Surface for reading/index tabs (Museum, Games, Theme Studio, WeatherBand). */
val SheetBg: Color
    get() = when (ThemeState.active.resolvedPolarity()) {
        ThemePolarity.BLACK -> Black
        else -> Paper
    }
val SheetInk: Color
    get() = when (ThemeState.active.resolvedPolarity()) {
        ThemePolarity.BLACK -> Paper
        else -> Black
    }

/** Surface for stage/hero screens (Home, Profile body). */
val StageBg: Color
    get() = when (ThemeState.active.resolvedPolarity()) {
        ThemePolarity.PAPER -> Paper
        else -> Black
    }
val StageInk: Color
    get() = when (ThemeState.active.resolvedPolarity()) {
        ThemePolarity.PAPER -> Black
        else -> Paper
    }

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

fun sansNum(weight: Int, size: TextUnit, color: Color = Paper, tracking: TextUnit = 0.sp, line: TextUnit = TextUnit.Unspecified) =
    sans(weight, size, color, tracking, line).copy(fontFeatureSettings = "tnum")

fun serifItalic(size: TextUnit, color: Color = Paper, tracking: TextUnit = 0.sp, line: TextUnit = TextUnit.Unspecified) =
    TextStyle(fontFamily = Serif, fontWeight = FontWeight.Normal, fontStyle = FontStyle.Italic, fontSize = size, color = color, letterSpacing = tracking, lineHeight = line)

fun smooth(a: Float, b: Float, x: Float): Float {
    val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

val Tight = (-0.03).em

fun geo(weight: Int, size: TextUnit, color: Color = Paper, tracking: TextUnit = 0.sp, line: TextUnit = TextUnit.Unspecified) =
    TextStyle(fontFamily = Geo, fontWeight = FontWeight(weight), fontSize = size, color = color, letterSpacing = tracking, lineHeight = line)
