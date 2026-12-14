package app.taiga

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat

@Composable
fun LudoWatcherDialog(
    who: String?,
    onNeedWho: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    var running by remember { mutableStateOf(LudoWatcherService.isRunning) }
    var status by remember {
        mutableStateOf(
            if (LudoWatcherService.isRunning) "Watcher is active over Ludo King."
            else "Starts a floating pill over Ludo King and reads the results screen with on-device OCR.",
        )
    }
    val aliases = remember {
        mutableStateMapOf<String, String>().apply {
            putAll(AliasStore.getAliases(ctx, "ludo_king"))
        }
    }

    val captureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK && res.data != null) {
            val svc = Intent(ctx, LudoWatcherService::class.java).apply {
                putExtra(LudoWatcherService.EXTRA_RESULT_CODE, res.resultCode)
                putExtra(LudoWatcherService.EXTRA_DATA, res.data)
                putExtra(LudoWatcherService.EXTRA_WHO, who ?: "ARYR")
            }
            ContextCompat.startForegroundService(ctx, svc)
            running = true
            status = "Watcher started! Switch to Ludo King."
        } else {
            status = "Screen capture permission was cancelled."
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        val mgr = ctx.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        captureLauncher.launch(mgr.createScreenCaptureIntent())
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        AutoStatusIcons()
        Column(
            Modifier
                .fillMaxSize()
                .background(Black)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 20.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                BasicText("LUDO KING WATCHER", style = sans(700, 12.sp, Orange, tracking = 1.4.sp))
                BasicText(
                    "CLOSE ✕",
                    Modifier.pointerInput(Unit) { detectTapGestures { onDismiss() } }.padding(start = 24.dp, bottom = 8.dp),
                    style = sans(700, 12.sp, Paper.copy(alpha = 0.6f), tracking = 1.2.sp),
                )
            }

            Spacer(Modifier.height(18.dp))
            BasicText(status, style = sans(400, 14.sp, Paper.copy(alpha = 0.8f), line = 20.sp))

            Spacer(Modifier.height(22.dp))
            Label("Ludo King in-game names", Orange)
            Spacer(Modifier.height(6.dp))
            BasicText(
                "Enter each friend's Ludo King username so OCR maps the podium order accurately.",
                style = sans(400, 12.sp, Paper.copy(alpha = 0.6f), line = 17.sp),
            )
            Spacer(Modifier.height(10.dp))
            STAND.forEach { p ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(p, Modifier.width(58.dp), style = sans(800, 13.sp, Paper))
                    BasicTextField(
                        value = aliases[p] ?: p,
                        onValueChange = {
                            aliases[p] = it
                            AliasStore.saveAliases(ctx, "ludo_king", aliases)
                        },
                        singleLine = true,
                        textStyle = sans(500, 14.sp, Paper),
                        cursorBrush = SolidColor(Orange),
                        modifier = Modifier
                            .weight(1f)
                            .border(1.dp, Paper.copy(alpha = 0.3f))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }

            Spacer(Modifier.height(32.dp))

            Box(
                Modifier
                    .fillMaxWidth()
                    .background(if (running) Paper else Orange)
                    .pointerInput(running, who) {
                        detectTapGestures {
                            if (running) {
                                ctx.stopService(Intent(ctx, LudoWatcherService::class.java))
                                running = false
                                status = "Watcher stopped."
                                return@detectTapGestures
                            }
                            if (who == null && Cloud.available(ctx)) {
                                onNeedWho()
                                return@detectTapGestures
                            }
                            if (!Settings.canDrawOverlays(ctx)) {
                                val intent = Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${ctx.packageName}"),
                                )
                                ctx.startActivity(intent)
                                status = "Grant 'Display over other apps', then tap START WATCHER again."
                                return@detectTapGestures
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                            ) {
                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                val mgr = ctx.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                                captureLauncher.launch(mgr.createScreenCaptureIntent())
                            }
                        }
                    }
                    .padding(vertical = 15.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    if (running) "STOP WATCHER" else "START WATCHER",
                    style = sans(800, 13.sp, Black, tracking = 1.2.sp),
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
