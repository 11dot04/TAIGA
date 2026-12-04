package app.taiga

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/** A back control at the bottom, in thumb reach. The system back gesture works too. */
@Composable
fun BackPill(onBack: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .navigationBarsPadding()
            .padding(start = 18.dp, bottom = 18.dp)
            .clip(RoundedCornerShape(50))
            .background(Paper)
            .pointerInput(Unit) { detectTapGestures { onBack() } }
            .padding(horizontal = 20.dp, vertical = 13.dp),
    ) {
        BasicText("← BACK", style = sans(700, 12.sp, Black, tracking = 1.4.sp))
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
