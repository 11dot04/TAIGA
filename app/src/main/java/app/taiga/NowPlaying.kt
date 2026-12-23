package app.taiga

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.widget.RemoteViews
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.delay
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class NowPlaying(
    val by: String,
    val title: String,
    val artist: String,
    val app: String,
    val color: Int,
    val playing: Boolean,
    val at: Long,
    val posMs: Long = 0L,
    val durMs: Long = 0L,
    val posAt: Long = 0L,
) {
    fun spinning(now: Long = System.currentTimeMillis()): Boolean = playing && now - at < 25 * 60_000L

    fun livePosMs(now: Long = System.currentTimeMillis()): Long {
        if (durMs <= 0L) return 0L
        val elapsed = if (playing && posAt > 0L) (now - posAt).coerceAtLeast(0L) else 0L
        return (posMs + elapsed).coerceIn(0L, durMs)
    }
}

private fun formatMs(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    val m = total / 60L
    val s = (total % 60L).toString().padStart(2, '0')
    return "$m:$s"
}

private const val PREF_SHARE_MUSIC = "share_music"

/**
 * Passively observes system MediaSessions so whatever music is spinning syncs to Firestore
 * without ever opening TAIGA.
 */
class TaigaMediaListener : NotificationListenerService() {
    private var manager: MediaSessionManager? = null
    private val tracked = mutableMapOf<MediaController, MediaController.Callback>()
    private var lastKey: String = ""

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        rebind(list.orEmpty())
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        val msm = getSystemService(MediaSessionManager::class.java) ?: return
        manager = msm
        val cn = ComponentName(this, TaigaMediaListener::class.java)
        runCatching {
            msm.addOnActiveSessionsChangedListener(sessionsListener, cn)
            rebind(msm.getActiveSessions(cn))
        }
    }

    override fun onListenerDisconnected() {
        runCatching { manager?.removeOnActiveSessionsChangedListener(sessionsListener) }
        clearCallbacks()
        super.onListenerDisconnected()
    }

    private fun clearCallbacks() {
        tracked.forEach { (c, cb) -> runCatching { c.unregisterCallback(cb) } }
        tracked.clear()
    }

    private fun rebind(controllers: List<MediaController>) {
        clearCallbacks()
        controllers.forEach { c ->
            val cb = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) = inspect(c)
                override fun onMetadataChanged(metadata: MediaMetadata?) = inspect(c)
            }
            runCatching {
                c.registerCallback(cb)
                tracked[c] = cb
            }
        }
        controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }?.let(::inspect)
    }

    private fun inspect(c: MediaController) {
        val prefs = getSharedPreferences("taiga", Context.MODE_PRIVATE)
        if (!prefs.getBoolean(PREF_SHARE_MUSIC, true)) return
        val me = prefs.getString("who", null) ?: return
        if (FirebaseAuth.getInstance().currentUser == null) return

        val meta = c.metadata ?: return
        val title = meta.getString(MediaMetadata.METADATA_KEY_TITLE)?.trim().orEmpty()
        if (title.isEmpty()) return
        val artist = (meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST))?.trim().orEmpty()
        val playing = c.playbackState?.state == PlaybackState.STATE_PLAYING
        val posMs = c.playbackState?.position?.coerceAtLeast(0L) ?: 0L
        val durMs = meta.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0L)
        val bucket = posMs / 5000L
        val key = "$title|$artist|$playing|$bucket"
        if (key == lastKey) return
        lastKey = key

        val art = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
        val accent = art?.let(::pickAccent) ?: inkOf(me).toArgb()
        val appLabel = friendlyApp(c.packageName)
        Cloud.setNowPlaying(me, title, artist, appLabel, accent, playing, posMs = posMs, durMs = durMs, posAt = System.currentTimeMillis())
        Widgets.refresh(applicationContext)
    }

    private fun friendlyApp(pkg: String): String = when {
        "spotify" in pkg -> "Spotify"
        "youtube.music" in pkg -> "YT Music"
        "apple.android.music" in pkg -> "Apple Music"
        "soundcloud" in pkg -> "SoundCloud"
        "jio.media" in pkg -> "JioSaavn"
        else -> runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault("Music")
    }

    private fun pickAccent(bmp: Bitmap): Int {
        val small = Bitmap.createScaledBitmap(bmp, 8, 8, true)
        var best = 0xFFFF3D00.toInt()
        var bestScore = -1f
        val hsv = FloatArray(3)
        for (y in 0 until 8) for (x in 0 until 8) {
            val px = small.getPixel(x, y)
            android.graphics.Color.colorToHSV(px, hsv)
            val score = hsv[1] * 0.7f + hsv[2] * 0.3f
            if (hsv[2] > 0.25f && score > bestScore) { bestScore = score; best = px }
        }
        if (small !== bmp) small.recycle()
        return best
    }
}

/** Renders the editorial vinyl disc graphic for the home-screen widget. */
fun vinylBitmap(accent: Int, spinning: Boolean, px: Int = 240): Bitmap {
    val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val cx = px / 2f
    val cy = px / 2f
    val r = px * 0.44f
    val p = Paint(Paint.ANTI_ALIAS_FLAG)

    // Outer disc
    p.color = 0xFF141414.toInt()
    c.drawCircle(cx, cy, r, p)

    // Concentric grooves
    p.style = Paint.Style.STROKE
    p.strokeWidth = px * 0.008f
    p.color = 0x33F3F3EF
    listOf(0.88f, 0.76f, 0.64f, 0.52f).forEach { f -> c.drawCircle(cx, cy, r * f, p) }

    // Center label tinted with album art accent
    p.style = Paint.Style.FILL
    p.color = accent
    c.drawCircle(cx, cy, r * 0.34f, p)

    // Spindle hole
    p.color = 0xFF000000.toInt()
    c.drawCircle(cx, cy, r * 0.09f, p)

    // Active needle indicator when someone is spinning right now
    if (spinning) {
        p.color = 0xFFFF3D00.toInt()
        p.strokeWidth = px * 0.025f
        p.strokeCap = Paint.Cap.ROUND
        c.drawLine(px * 0.86f, px * 0.14f, cx + r * 0.42f, cy + r * 0.18f, p)
    }
    return bmp
}

private fun trackSearchIntent(title: String, artist: String): Intent {
    val q = URLEncoder.encode("$title $artist".trim(), "UTF-8")
    return Intent(Intent.ACTION_VIEW, Uri.parse("https://open.spotify.com/search/$q"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

class NowPlayingWidget : TaigaWidget() {
    override fun views(ctx: Context, compact: Boolean): RemoteViews {
        val docs = Tasks.await(Cloud.nowPlayingTask(), 5, TimeUnit.SECONDS).documents
            .mapNotNull { d -> d.data?.let { Cloud.nowPlayingFrom(d.id, it) } }
        val now = System.currentTimeMillis()
        val active = docs.filter { it.spinning(now) }.maxByOrNull { it.at }
            ?: docs.maxByOrNull { it.at }

        val v = RemoteViews(ctx.packageName, if (compact) R.layout.widget_nowplaying_small else R.layout.widget_nowplaying)
        if (active == null) {
            v.setImageViewBitmap(R.id.disc, vinylBitmap(0xFF5C5C58.toInt(), false))
            v.setTextViewText(R.id.who, "TAIGA VINYL")
            v.setTextViewText(R.id.track, "Quiet right now")
            if (!compact) v.setTextViewText(R.id.artist, "Tap to turn on sharing")
            v.setOnClickPendingIntent(R.id.root, open(ctx, "vinyl", 3))
        } else {
            val spin = active.spinning(now)
            v.setImageViewBitmap(R.id.disc, vinylBitmap(active.color, spin))
            v.setTextViewText(R.id.who, if (spin) "${active.by} · SPINNING" else "${active.by} · ${relTime(active.at).uppercase()}")
            v.setTextViewText(R.id.track, active.title)
            if (!compact) v.setTextViewText(R.id.artist, listOf(active.artist, active.app).filter { it.isNotEmpty() }.joinToString(" · "))
            val playPi = PendingIntent.getActivity(
                ctx, 31, trackSearchIntent(active.title, active.artist),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            v.setOnClickPendingIntent(R.id.disc, playPi)
            v.setOnClickPendingIntent(R.id.root, open(ctx, "vinyl", 3))
        }
        return v
    }
}

@Composable
fun NowPlayingScreen(who: String?, verified: Boolean, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val prefs = remember { ctx.getSharedPreferences("taiga", Context.MODE_PRIVATE) }
    var tracks by remember { mutableStateOf<Map<String, NowPlaying>>(emptyMap()) }
    var shareOn by remember { mutableStateOf(prefs.getBoolean(PREF_SHARE_MUSIC, true)) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var countdown by remember { mutableIntStateOf(0) } // 3 -> 2 -> 1 -> 0
    val listenerOn = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)

    LaunchedEffect(Unit) {
        while (true) {
            delay(500L)
            nowMs = System.currentTimeMillis()
        }
    }
    LaunchedEffect(countdown) {
        if (countdown > 0) {
            haptic.performHapticFeedback(Hx.tick)
            delay(1000L)
            if (countdown == 1) haptic.performHapticFeedback(Hx.open)
            countdown -= 1
        }
    }

    DisposableEffect(verified) {
        val stop = if (verified) Cloud.listenNowPlaying {
            tracks = it
            Widgets.refresh(ctx)
        } else null
        onDispose { stop?.invoke() }
    }

    Box(Modifier.fillMaxSize().background(Black).pointerInput(Unit) { detectTapGestures { } }) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .statusBarsPadding().padding(start = 18.dp, end = 18.dp, top = 24.dp, bottom = 120.dp),
        ) {
            Head("Now", "playing", Paper, 1)
            Spacer(Modifier.height(6.dp))
            BasicText(
                "Whatever is spinning on Spotify, YT Music or local players shows up here with live progress. No Premium needed.",
                style = sans(400, 14.sp, Paper.copy(alpha = 0.7f), line = 19.sp),
            )
            Spacer(Modifier.height(20.dp))

            if (!listenerOn) {
                Box(
                    Modifier.fillMaxWidth().background(Orange)
                        .pointerInput(Unit) {
                            detectTapGestures {
                                runCatching { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    BasicText("ENABLE NOTIFICATION ACCESS", style = sans(800, 12.sp, OnAccent, tracking = 1.sp))
                }
                Spacer(Modifier.height(14.dp))
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.border(1.dp, if (shareOn) Orange else Paper.copy(alpha = 0.35f))
                            .pointerInput(shareOn) {
                                detectTapGestures {
                                    shareOn = !shareOn
                                    prefs.edit().putBoolean(PREF_SHARE_MUSIC, shareOn).apply()
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        BasicText(
                            if (shareOn) "SHARING · ON" else "SHARING · PAUSED",
                            style = geo(700, 10.sp, if (shareOn) Orange else Paper.copy(alpha = 0.6f), tracking = 1.sp),
                        )
                    }
                    Box(
                        Modifier.background(if (countdown > 0) Orange else Color.Transparent)
                            .border(1.dp, Orange)
                            .pointerInput(countdown) {
                                detectTapGestures {
                                    if (countdown == 0) countdown = 3
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        BasicText(
                            if (countdown > 0) "PLAY IN $countdown" else "COUNT IN",
                            style = geo(700, 10.sp, if (countdown > 0) OnAccent else Orange, tracking = 1.sp),
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
            }

            Spacer(Modifier.height(16.dp))
            ORDER.forEach { n ->
                val np = tracks[n]
                val spin = np?.spinning(nowMs) == true
                Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.2f)))
                Column(
                    Modifier.fillMaxWidth()
                        .pointerInput(np) {
                            detectTapGestures {
                                if (np != null) runCatching { ctx.startActivity(trackSearchIntent(np.title, np.artist)) }
                            }
                        }
                        .padding(vertical = 14.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Canvas(Modifier.size(42.dp)) {
                            drawCircle(Color(0xFF181818), size.minDimension / 2f)
                            drawCircle(Paper.copy(alpha = 0.2f), size.minDimension * 0.38f, style = Stroke(1.dp.toPx()))
                            drawCircle(if (np != null) Color(np.color) else Grey, size.minDimension * 0.18f)
                            if (spin) drawCircle(Orange, 3.dp.toPx(), Offset(size.width - 5.dp.toPx(), 5.dp.toPx()))
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            BasicText(
                                if (np == null) n else if (spin) "$n · SPINNING" else "$n · ${relTime(np.at).uppercase()}",
                                style = geo(700, 9.5.sp, inkOf(n), tracking = 1.sp),
                            )
                            BasicText(
                                np?.title ?: "nothing yet",
                                style = sans(700, 17.sp, if (np == null) Paper.copy(alpha = 0.35f) else Paper, tracking = (-0.3).sp),
                            )
                            if (np != null && np.artist.isNotEmpty()) {
                                BasicText(
                                    listOf(np.artist, np.app).filter { it.isNotEmpty() }.joinToString(" · "),
                                    style = sans(400, 13.sp, Paper.copy(alpha = 0.65f)),
                                )
                            }
                        }
                        if (np != null) Arrow(Dir.NE, 18.dp, Paper.copy(alpha = 0.7f))
                    }
                    if (np != null && np.durMs > 0L) {
                        val pos = np.livePosMs(nowMs)
                        val frac = (pos.toFloat() / np.durMs.toFloat()).coerceIn(0f, 1f)
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth().padding(start = 56.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(Modifier.weight(1f).height(3.dp).background(Paper.copy(alpha = 0.16f))) {
                                Box(Modifier.fillMaxWidth(frac).height(3.dp).background(if (spin) Orange else Paper.copy(alpha = 0.55f)))
                            }
                            BasicText(
                                "${formatMs(pos)} / ${formatMs(np.durMs)}",
                                style = sansNum(600, 10.sp, Paper.copy(alpha = 0.65f), tracking = 0.2.sp),
                            )
                        }
                    }
                }
            }
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}
