package app.taiga

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/*
 * Broadcast notice and in-app installer for the companion TAIGA Games app (app.taiga.games).
 * Reads the latest public GitHub release in two017/TAIGA-Games (taiga-games-<build>.apk).
 * Reuses TAIGA's existing REQUEST_INSTALL_PACKAGES permission and ${applicationId}.updates FileProvider.
 */

private const val GAMES_PACKAGE = "app.taiga.games"
private const val GAMES_LATEST = "https://api.github.com/repos/two017/TAIGA-Games/releases/latest"
private val GAMES_APK_NAME = Regex("""taiga-games-(\d+)\.apk""")

sealed interface GamesInstallState {
    data object Idle : GamesInstallState
    data object Checking : GamesInstallState
    data object InstalledCurrent : GamesInstallState
    data class Available(val release: Release, val isUpdate: Boolean) : GamesInstallState
    data class Downloading(val release: Release, val progress: Float) : GamesInstallState
    data class Ready(val release: Release, val file: File) : GamesInstallState
    data class Failed(val release: Release?) : GamesInstallState
}

object GamesInstaller {
    var state by mutableStateOf<GamesInstallState>(GamesInstallState.Idle)
        private set

    var dismissed by mutableStateOf(false)

    private val scope = MainScope()

    private fun installedVersionCode(ctx: Context): Long? = try {
        val info = if (Build.VERSION.SDK_INT >= 33) {
            ctx.packageManager.getPackageInfo(GAMES_PACKAGE, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            ctx.packageManager.getPackageInfo(GAMES_PACKAGE, 0)
        }
        PackageInfoCompat.getLongVersionCode(info)
    } catch (_: Exception) {
        null
    }

    fun check(context: Context) {
        val ctx = context.applicationContext
        val s = state
        if (s is GamesInstallState.Checking || s is GamesInstallState.Downloading || s is GamesInstallState.Ready) return
        val prefs = ctx.getSharedPreferences("taiga_games_promo", Context.MODE_PRIVATE)
        state = GamesInstallState.Checking
        scope.launch {
            state = try {
                val release = withContext(Dispatchers.IO) { latest() }
                val installed = installedVersionCode(ctx)
                if (release == null) {
                    GamesInstallState.Idle
                } else if (installed != null && installed >= release.build) {
                    withContext(Dispatchers.IO) {
                        dir(ctx).listFiles()?.filter { it.name.startsWith("taiga-games-") }?.forEach { it.delete() }
                    }
                    GamesInstallState.InstalledCurrent
                } else {
                    val dismissedBuild = prefs.getLong("dismissed_build", -1L)
                    if (dismissedBuild == release.build) dismissed = true
                    GamesInstallState.Available(release, isUpdate = installed != null)
                }
            } catch (_: Exception) {
                GamesInstallState.Idle
            }
        }
    }

    fun dismiss(context: Context) {
        dismissed = true
        val rel = offered(state) ?: return
        context.applicationContext
            .getSharedPreferences("taiga_games_promo", Context.MODE_PRIVATE)
            .edit()
            .putLong("dismissed_build", rel.build)
            .apply()
    }

    fun next(context: Context) {
        dismissed = false
        when (val s = state) {
            is GamesInstallState.Available -> download(context, s.release)
            is GamesInstallState.Ready -> install(context, s.file)
            is GamesInstallState.Failed -> s.release?.let { download(context, it) } ?: check(context)
            is GamesInstallState.InstalledCurrent -> {
                context.packageManager.getLaunchIntentForPackage(GAMES_PACKAGE)?.let {
                    context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            is GamesInstallState.Idle -> check(context)
            is GamesInstallState.Checking, is GamesInstallState.Downloading -> Unit
        }
    }

    private fun download(context: Context, release: Release) {
        val ctx = context.applicationContext
        state = GamesInstallState.Downloading(release, 0f)
        scope.launch {
            try {
                val file = withContext(Dispatchers.IO) { fetch(ctx, release) }
                state = GamesInstallState.Ready(release, file)
                install(context, file)
            } catch (_: Exception) {
                state = GamesInstallState.Failed(release)
            }
        }
    }

    private fun install(context: Context, file: File) {
        try {
            val intent = if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            } else {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            state = GamesInstallState.Failed((state as? GamesInstallState.Ready)?.release)
        }
    }

    private fun dir(ctx: Context) = File(ctx.cacheDir, "updates")

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
        setRequestProperty("User-Agent", "TAIGA-app")
    }

    private fun latest(): Release? {
        val c = open(GAMES_LATEST)
        try {
            if (c.responseCode == 404) return null
            require(c.responseCode == 200) { "HTTP ${c.responseCode}" }
            val json = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            val assets = json.getJSONArray("assets")
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                val build = GAMES_APK_NAME.matchEntire(a.getString("name"))?.groupValues?.get(1)?.toLong() ?: continue
                return Release(
                    build = build,
                    name = json.getString("tag_name").removePrefix("v"),
                    url = a.getString("browser_download_url"),
                    size = a.getLong("size"),
                )
            }
            return null
        } finally {
            c.disconnect()
        }
    }

    private suspend fun fetch(ctx: Context, release: Release): File {
        val targetDir = dir(ctx).apply { mkdirs() }
        val apk = File(targetDir, "taiga-games-${release.build}.apk")
        if (apk.length() == release.size) return apk
        val part = File(targetDir, "${apk.name}.part")
        if (part.exists()) part.delete()
        val c = open(release.url)
        try {
            require(c.responseCode == 200) { "HTTP ${c.responseCode}" }
            c.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var shown = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val pct = (done * 100 / release.size.coerceAtLeast(1)).toInt()
                        if (pct != shown) {
                            shown = pct
                            withContext(Dispatchers.Main) {
                                state = GamesInstallState.Downloading(release, pct / 100f)
                            }
                        }
                    }
                }
            }
        } finally {
            c.disconnect()
        }
        require(part.length() == release.size && part.renameTo(apk)) { "incomplete download" }
        return apk
    }
}

private fun offered(s: GamesInstallState): Release? = when (s) {
    is GamesInstallState.Available -> s.release
    is GamesInstallState.Downloading -> s.release
    is GamesInstallState.Ready -> s.release
    is GamesInstallState.Failed -> s.release
    else -> null
}

private fun gamesLine(s: GamesInstallState): String = when (s) {
    is GamesInstallState.Available -> if (s.isUpdate) "UPDATE TAIGA GAMES ${s.release.name}" else "GET TAIGA GAMES ${s.release.name}"
    is GamesInstallState.Downloading -> "DOWNLOADING ${(s.progress * 100).toInt()}%"
    is GamesInstallState.Ready -> "INSTALL TAIGA GAMES ${s.release.name}"
    is GamesInstallState.Failed -> "FAILED. TAP TO RETRY"
    else -> "TAIGA GAMES"
}

fun gamesPromoBandShowing(): Boolean = !GamesInstaller.dismissed && offered(GamesInstaller.state) != null

/** Notice band announcing the standalone TAIGA Games app with direct one-tap download & install. */
@Composable
fun GamesPromoBand() {
    val s = GamesInstaller.state
    if (!gamesPromoBandShowing() || updateBandShowing()) return
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    Row(
        Modifier
            .fillMaxWidth()
            .background(Paper)
            .navigationBarsPadding(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier
                .weight(1f)
                .pointerInput(Unit) {
                    detectTapGestures {
                        haptic.performHapticFeedback(Hx.tick)
                        GamesInstaller.next(ctx)
                    }
                }
                .padding(horizontal = 18.dp, vertical = 12.dp),
        ) {
            BasicText("NEW COMPANION APP", style = sans(700, 10.sp, Orange, tracking = 1.4.sp))
            BasicText(gamesLine(s), style = sans(800, 17.sp, Black, tracking = (-0.3).sp))
            BasicText("Pool 3D, Snooker, Ludo, Hand Cricket, Dots & Marble Race.", style = sans(500, 11.sp, Black.copy(alpha = 0.72f)))
        }
        BasicText(
            "LATER",
            Modifier
                .pointerInput(Unit) { detectTapGestures { GamesInstaller.dismiss(ctx) } }
                .padding(horizontal = 18.dp, vertical = 20.dp),
            style = sans(700, 11.sp, Black, tracking = 1.2.sp),
        )
    }
}
