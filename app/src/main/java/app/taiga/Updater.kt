package app.taiga

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
 * The built-in updater. The newest GitHub release in the releases repo holds one APK named taiga-<build>.apk, where
 * <build> is the CI run number, which is also the app's versionCode. A higher number than ours
 * means there is something to install. Releases are made by pushing a v* tag.
 */

// The code lives in a private repo. Release APKs are published to this public one by CI.
private const val LATEST = "https://api.github.com/repos/theaary198/taiga-releases/releases/latest"
private val APK_NAME = Regex("""taiga-(\d+)\.apk""")

data class Release(val build: Long, val name: String, val url: String, val size: Long)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object Current : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val progress: Float) : UpdateState
    data class Ready(val release: Release, val file: File) : UpdateState
    data class Failed(val release: Release?) : UpdateState
}

object Updater {
    var state by mutableStateOf<UpdateState>(UpdateState.Idle)
        private set

    /** "Later" hides the band until the app is next started. */
    var dismissed by mutableStateOf(false)

    private val scope = MainScope()

    fun versionName(ctx: Context): String =
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"

    private fun versionCode(ctx: Context): Long =
        PackageInfoCompat.getLongVersionCode(ctx.packageManager.getPackageInfo(ctx.packageName, 0))

    /** [quiet] is the check at launch: with no network it says nothing. */
    fun check(context: Context, quiet: Boolean = false) {
        val ctx = context.applicationContext
        val s = state
        if (s is UpdateState.Checking || s is UpdateState.Downloading || s is UpdateState.Ready) return
        state = UpdateState.Checking
        scope.launch {
            state = try {
                val release = withContext(Dispatchers.IO) { latest() }
                if (release != null && release.build > versionCode(ctx)) {
                    UpdateState.Available(release)
                } else {
                    // nothing newer, so any downloaded TAIGA APK has been installed or is stale
                    withContext(Dispatchers.IO) {
                        dir(ctx).listFiles()?.filter { APK_NAME.matches(it.name) || it.name.startsWith("taiga-") && it.name.endsWith(".apk.part") && !it.name.startsWith("taiga-games-") }?.forEach { it.delete() }
                    }
                    UpdateState.Current
                }
            } catch (e: Exception) {
                if (quiet) UpdateState.Idle else UpdateState.Failed(null)
            }
        }
    }

    /** The one button: check, download or install, whichever comes next. */
    fun next(context: Context) {
        dismissed = false
        when (val s = state) {
            is UpdateState.Available -> download(context, s.release)
            is UpdateState.Ready -> install(context, s.file)
            is UpdateState.Failed -> s.release?.let { download(context, it) } ?: check(context)
            is UpdateState.Idle, UpdateState.Current -> check(context)
            is UpdateState.Checking, is UpdateState.Downloading -> Unit
        }
    }

    private fun download(context: Context, release: Release) {
        val ctx = context.applicationContext
        state = UpdateState.Downloading(release, 0f)
        scope.launch {
            try {
                val file = withContext(Dispatchers.IO) { fetch(ctx, release) }
                state = UpdateState.Ready(release, file)
                install(context, file)
            } catch (e: Exception) {
                state = UpdateState.Failed(release)
            }
        }
    }

    /** Android asks once to let TAIGA install apps; after allowing it, tap Install again. */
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
        } catch (e: Exception) {
            state = UpdateState.Failed((state as? UpdateState.Ready)?.release)
        }
    }

    private fun dir(ctx: Context) = File(ctx.cacheDir, "updates")

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
        setRequestProperty("User-Agent", "TAIGA-app")
    }

    private fun latest(): Release? {
        val c = open(LATEST)
        try {
            if (c.responseCode == 404) return null // no release yet
            require(c.responseCode == 200) { "HTTP ${c.responseCode}" }
            val json = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            val assets = json.getJSONArray("assets")
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                val build = APK_NAME.matchEntire(a.getString("name"))?.groupValues?.get(1)?.toLong() ?: continue
                return Release(build, json.getString("tag_name").removePrefix("v"), a.getString("browser_download_url"), a.getLong("size"))
            }
            return null
        } finally {
            c.disconnect()
        }
    }

    private suspend fun fetch(ctx: Context, release: Release): File {
        val dir = dir(ctx).apply { mkdirs() }
        val apk = File(dir, "taiga-${release.build}.apk")
        if (apk.length() == release.size) return apk
        dir.listFiles()?.filterNot { it.name.startsWith("taiga-games-") }?.forEach { it.delete() }
        val part = File(dir, "${apk.name}.part")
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
                            withContext(Dispatchers.Main) { state = UpdateState.Downloading(release, pct / 100f) }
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
