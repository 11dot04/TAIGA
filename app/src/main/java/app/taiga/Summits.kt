package app.taiga

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Home hero background dispatcher: renders whichever background the user picked in Theme Studio.
 * Contours keep only the inline accent-coloured elevation numbers (no name or win tags).
 */
@Composable
fun Summits(
    wins: Map<String, Int>,
    modifier: Modifier = Modifier,
    places: Map<String, Place> = emptyMap(),
    onPick: (String, Offset) -> Unit = { _, _ -> },
) {
    val bg = StageBg
    val accent = Orange
    val mode = ThemeState.active.resolvedHomeBg()
    val backed = modifier.background(bg)
    when (mode) {
        HomeBg.CONTOURS -> {
            val spots = listOf(Offset(0.27f, 0.25f), Offset(0.73f, 0.33f), Offset(0.28f, 0.44f), Offset(0.72f, 0.52f))
            val most = (wins.values.maxOrNull() ?: 0).coerceAtLeast(1)
            val peaks = remember(wins) { ORDER.mapIndexed { i, n -> spots[i] to (0.3f + 0.7f * (wins[n] ?: 0) / most) } }
            BoxWithConstraints(backed) {
                Contours(
                    seed = 2017,
                    modifier = Modifier.fillMaxSize().drawWithContent {
                        drawContent()
                        drawRect(Brush.verticalGradient(0.66f to Color.Transparent, 0.86f to bg))
                    },
                    peaks = peaks,
                    accent = accent,
                    bg = bg,
                )
            }
        }
        HomeBg.LAP -> DayLapBackground(backed, bg, StageInk, accent)
        HomeBg.INDIA -> IndiaMapBackground(places, backed, bg, StageInk, accent)
        HomeBg.COUNTDOWN -> CountdownBackground(backed, bg, StageInk, accent)
        HomeBg.GRID -> GridHeroBackground(backed, StageInk, accent)
    }
}
