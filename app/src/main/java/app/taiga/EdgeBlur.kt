package app.taiga

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur

/**
 * Progressive blur at the top and bottom edges of the window: sharp where the content is clear of the edge,
 * more blurred the nearer it gets to the status bar and the navigation bar.
 * The blur reads what is drawn under it, so [state] has to be the one used by Modifier.hazeSource on that content.
 */
@Composable
fun BoxScope.EdgeBlur(state: HazeState, topExtra: Dp = 22.dp, bottomExtra: Dp = 14.dp) {
    val topStyle = remember {
        HazeBlurStyle {
            blurRadius(18.dp)
            progressive(HazeProgressive.verticalGradient(startIntensity = 1f, endIntensity = 0f))
        }
    }
    val bottomStyle = remember {
        HazeBlurStyle {
            blurRadius(18.dp)
            progressive(HazeProgressive.verticalGradient(startIntensity = 0f, endIntensity = 1f))
        }
    }
    Box(
        Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .windowInsetsTopHeight(WindowInsets.statusBars.add(WindowInsets(top = topExtra)))
            .hazeBlur(input = HazeInput.Backdrop(state), style = topStyle),
    )
    Box(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .windowInsetsBottomHeight(WindowInsets.navigationBars.add(WindowInsets(bottom = bottomExtra)))
            .hazeBlur(input = HazeInput.Backdrop(state), style = bottomStyle),
    )
}

/** The same fade at the bottom edge of the tab content, where it slides under the tab bar. */
@Composable
fun BoxScope.TabBottomBlur(state: HazeState, height: Dp = 30.dp) {
    val style = remember {
        HazeBlurStyle {
            blurRadius(16.dp)
            progressive(HazeProgressive.verticalGradient(startIntensity = 0f, endIntensity = 1f))
        }
    }
    Box(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .height(height)
            .hazeBlur(input = HazeInput.Backdrop(state), style = style),
    )
}
