package app.taiga

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** What the updater is doing, in a few words. */
fun updateLine(s: UpdateState): String = when (s) {
    is UpdateState.Idle -> "CHECK FOR UPDATE"
    is UpdateState.Checking -> "CHECKING…"
    is UpdateState.Current -> "UP TO DATE"
    is UpdateState.Available -> "GET ${s.release.name}"
    is UpdateState.Downloading -> "DOWNLOADING ${(s.progress * 100).toInt()}%"
    is UpdateState.Ready -> "INSTALL ${s.release.name}"
    is UpdateState.Failed -> "FAILED. TRY AGAIN"
}

private fun offered(s: UpdateState): Release? = when (s) {
    is UpdateState.Available -> s.release
    is UpdateState.Downloading -> s.release
    is UpdateState.Ready -> s.release
    is UpdateState.Failed -> s.release
    else -> null
}

fun updateBandShowing(): Boolean = !Updater.dismissed && offered(Updater.state) != null

/** An orange band above the tab bar, only while there is a newer build to take. */
@Composable
fun UpdateBand() {
    val s = Updater.state
    if (!updateBandShowing()) return
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    Row(Modifier.fillMaxWidth().background(Orange).navigationBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier.weight(1f)
                .pointerInput(Unit) {
                    detectTapGestures {
                        haptic.performHapticFeedback(Hx.tick)
                        Updater.next(ctx)
                    }
                }
                .padding(horizontal = 18.dp, vertical = 12.dp),
        ) {
            BasicText("NEW VERSION", style = sans(700, 10.sp, Black, tracking = 1.4.sp))
            BasicText(updateLine(s), style = sans(800, 18.sp, Black, tracking = (-0.3).sp))
        }
        BasicText(
            "LATER",
            Modifier.pointerInput(Unit) { detectTapGestures { Updater.dismissed = true } }.padding(horizontal = 18.dp, vertical = 20.dp),
            style = sans(700, 11.sp, Black, tracking = 1.2.sp),
        )
    }
}
