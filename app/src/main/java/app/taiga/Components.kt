package app.taiga

import android.app.Activity
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/**
 * Back: a hard-edged paper block like the rest of the app's buttons, with the arrow drawn so it
 * sits on the label's centre line. It flips to orange while pressed.
 */
@Composable
fun BackPill(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    var down by remember { mutableStateOf(false) }
    val sc by animateFloatAsState(if (down) 0.95f else 1f, spring(stiffness = Spring.StiffnessMedium), label = "back")
    Box(modifier.navigationBarsPadding().padding(start = 18.dp, bottom = 18.dp)) {
        Row(
            Modifier
                .graphicsLayer { scaleX = sc; scaleY = sc; transformOrigin = TransformOrigin(0f, 0.5f) }
                .background(if (down) Orange else Paper)
                .pointerInput(Unit) {
                    detectTapGestures(onPress = { down = true; tryAwaitRelease(); down = false }) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onBack()
                    }
                }
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LeftArrow(20.dp, Black)
            Spacer(Modifier.width(12.dp))
            BasicText(
                "BACK",
                style = sans(800, 12.sp, Black, tracking = 1.6.sp).copy(
                    lineHeight = 12.sp,
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
                ),
            )
        }
    }
}

/** Dark status-bar icons (for light backgrounds) while this is composed with dark = true. */
@Composable
fun StatusIcons(dark: Boolean) {
    val view = LocalView.current
    DisposableEffect(dark) {
        var ctx = view.context
        while (ctx is android.content.ContextWrapper && ctx !is Activity) ctx = ctx.baseContext
        val window = (ctx as? Activity)?.window
        if (window != null) WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = dark
        onDispose {
            if (window != null) WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = false
        }
    }
}
