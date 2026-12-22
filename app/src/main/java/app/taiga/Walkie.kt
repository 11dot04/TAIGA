package app.taiga

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** One short voice drop stored in Firestore as base64 AAC. */
data class VoiceDrop(val by: String, val audio: String, val ms: Int, val at: Long)

private const val WALKIE_MAX_MS = 6_000L
private const val PREF_HEARD_AT = "walkie_heard_at"

private fun buzz(ctx: Context, double: Boolean = false) {
    runCatching {
        val v = if (Build.VERSION.SDK_INT >= 31) {
            ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Vibrator::class.java)
        } ?: return
        val eff = if (double) {
            VibrationEffect.createWaveform(longArrayOf(0, 35, 55, 45), -1)
        } else {
            VibrationEffect.createOneShot(32, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        v.vibrate(eff)
    }
}

object WalkiePlayer {
    @Volatile var playingBy: String? = null
    private var player: MediaPlayer? = null

    fun play(ctx: Context, drop: VoiceDrop, onDone: () -> Unit = {}) {
        stop()
        playingBy = drop.by
        runCatching {
            val bytes = Base64.decode(drop.audio, Base64.DEFAULT)
            val tmp = File(ctx.cacheDir, "walkie_play_${drop.by}.m4a")
            tmp.writeBytes(bytes)
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                setDataSource(tmp.absolutePath)
                setOnCompletionListener {
                    stop()
                    onDone()
                }
                setOnErrorListener { _, _, _ ->
                    stop()
                    onDone()
                    true
                }
                prepare()
                start()
            }
            player = mp
        }.onFailure {
            stop()
            onDone()
        }
    }

    fun stop() {
        playingBy = null
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
    }
}

/**
 * Short-lived microphone foreground service triggered from the Quick Settings tile or WalkieScreen.
 * Records up to 6 seconds of mono AAC at 16 kbps (~12 KB) and writes it straight to Firestore.
 */
class WalkieService : Service() {
    companion object {
        private const val CHANNEL = "taiga_walkie"
        private const val NOTIF_ID = 4401
        private const val ACTION_START = "app.taiga.WALKIE_START"
        private const val ACTION_STOP = "app.taiga.WALKIE_STOP"

        @Volatile var recording: Boolean = false
        @Volatile var startedAt: Long = 0L

        fun startRecording(ctx: Context) {
            ContextCompat.startForegroundService(ctx, Intent(ctx, WalkieService::class.java).setAction(ACTION_START))
        }

        fun stopRecording(ctx: Context) {
            if (recording) ctx.startService(Intent(ctx, WalkieService::class.java).setAction(ACTION_STOP))
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var recorder: MediaRecorder? = null
    private var outFile: File? = null
    private val autoStop = Runnable { finishAndSend() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> finishAndSend()
            ACTION_START -> beginRecording()
        }
        return START_NOT_STICKY
    }

    private fun beginRecording() {
        if (recording) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            stopSelf()
            return
        }
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Walkie-Talkie", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
            )
        }
        val notif = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_walkie)
            .setContentTitle("TAIGA Walkie")
            .setContentText("Recording voice drop")
            .setOngoing(true)
            .build()
        val fgsType = if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        ServiceCompat.startForeground(this, NOTIF_ID, notif, fgsType)

        val file = File(cacheDir, "walkie_rec.m4a")
        outFile = file
        val mr = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else @Suppress("DEPRECATION") MediaRecorder()
        runCatching {
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioChannels(1)
            mr.setAudioSamplingRate(16_000)
            mr.setAudioEncodingBitRate(16_000)
            mr.setOutputFile(file.absolutePath)
            mr.prepare()
            mr.start()
            recorder = mr
            recording = true
            startedAt = System.currentTimeMillis()
            buzz(this, double = false)
            TileService.requestListeningState(this, ComponentName(this, WalkieTileService::class.java))
            handler.postDelayed(autoStop, WALKIE_MAX_MS)
        }.onFailure {
            runCatching { mr.release() }
            recording = false
            stopSelf()
        }
    }

    private fun finishAndSend() {
        handler.removeCallbacks(autoStop)
        val dur = (System.currentTimeMillis() - startedAt).coerceIn(300L, WALKIE_MAX_MS).toInt()
        val mr = recorder
        recorder = null
        recording = false
        runCatching { mr?.stop() }
        runCatching { mr?.release() }
        buzz(this, double = true)

        val file = outFile
        val me = getSharedPreferences("taiga", Context.MODE_PRIVATE).getString("who", null)
        if (file != null && file.exists() && file.length() in 128..58_000 && !me.isNullOrBlank()) {
            val b64 = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
            Cloud.setWalkie(me, b64, dur) {
                TileService.requestListeningState(this, ComponentName(this, WalkieTileService::class.java))
            }
        } else {
            TileService.requestListeningState(this, ComponentName(this, WalkieTileService::class.java))
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(autoStop)
        runCatching { recorder?.release() }
        recorder = null
        recording = false
        super.onDestroy()
    }
}

/**
 * Quick Settings tile: tap to hear the latest unheard voice drop right from the shade,
 * or tap again to record and send a 6-second drop without opening the app.
 */
class WalkieTileService : TileService() {
    private var latestOther: VoiceDrop? = null

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        if (WalkieService.recording) {
            tile.state = Tile.STATE_ACTIVE
            tile.label = "Recording…"
            if (Build.VERSION.SDK_INT >= 29) tile.subtitle = "Tap to send"
            tile.updateTile()
            return
        }
        val playing = WalkiePlayer.playingBy
        if (playing != null) {
            tile.state = Tile.STATE_ACTIVE
            tile.label = "Playing $playing"
            if (Build.VERSION.SDK_INT >= 29) tile.subtitle = "TAIGA Walkie"
            tile.updateTile()
            return
        }
        val prefs = getSharedPreferences("taiga", Context.MODE_PRIVATE)
        val me = prefs.getString("who", null)
        val heardAt = prefs.getLong(PREF_HEARD_AT, 0L)
        thread {
            val drop = runCatching {
                Tasks.await(Cloud.walkieTask(), 4, TimeUnit.SECONDS).documents
                    .mapNotNull { d -> d.data?.let { Cloud.walkieFrom(d.id, it) } }
                    .filter { it.by != me }
                    .maxByOrNull { it.at }
            }.getOrNull()
            latestOther = drop
            Handler(Looper.getMainLooper()).post {
                val t = qsTile ?: return@post
                val unheard = drop != null && drop.at > heardAt
                t.state = if (unheard) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                t.label = if (unheard) "${drop!!.by} · ${(drop.ms / 1000).coerceAtLeast(1)}s" else "TAIGA Walkie"
                if (Build.VERSION.SDK_INT >= 29) {
                    t.subtitle = if (unheard) "Tap to hear" else "Tap to drop"
                }
                t.updateTile()
            }
        }
    }

    override fun onClick() {
        super.onClick()
        if (WalkieService.recording) {
            WalkieService.stopRecording(this)
            refreshTile()
            return
        }
        if (WalkiePlayer.playingBy != null) {
            WalkiePlayer.stop()
            refreshTile()
            return
        }
        val prefs = getSharedPreferences("taiga", Context.MODE_PRIVATE)
        val heardAt = prefs.getLong(PREF_HEARD_AT, 0L)
        val drop = latestOther
        if (drop != null && drop.at > heardAt) {
            prefs.edit().putLong(PREF_HEARD_AT, drop.at).apply()
            buzz(this, double = false)
            WalkiePlayer.play(this, drop) { refreshTile() }
            refreshTile()
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            val intent = Intent(this, MainActivity::class.java)
                .putExtra("open", "walkie")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (Build.VERSION.SDK_INT >= 34) {
                val pi = PendingIntent.getActivity(this, 44, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                startActivityAndCollapse(pi)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
            return
        }
        WalkieService.startRecording(this)
        refreshTile()
    }
}

@Composable
fun WalkieScreen(who: String?, verified: Boolean, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val prefs = remember { ctx.getSharedPreferences("taiga", Context.MODE_PRIVATE) }
    var drops by remember { mutableStateOf<Map<String, VoiceDrop>>(emptyMap()) }
    var hasMic by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    var playing by remember { mutableStateOf<String?>(WalkiePlayer.playingBy) }
    var holding by remember { mutableStateOf(false) }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var tileNote by remember { mutableStateOf("") }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasMic = granted
    }

    DisposableEffect(verified) {
        val stop = if (verified) Cloud.listenWalkie { drops = it } else null
        onDispose { stop?.invoke() }
    }
    LaunchedEffect(holding) {
        if (!holding) { elapsedMs = 0L; return@LaunchedEffect }
        val start = System.currentTimeMillis()
        while (holding && WalkieService.recording) {
            elapsedMs = (System.currentTimeMillis() - start).coerceAtMost(WALKIE_MAX_MS)
            delay(50)
        }
        holding = false
        elapsedMs = 0L
    }

    Box(Modifier.fillMaxSize().background(Black).pointerInput(Unit) { detectTapGestures { } }) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .statusBarsPadding().padding(start = 18.dp, end = 18.dp, top = 24.dp, bottom = 120.dp),
        ) {
            Head("Quick", "walkie", Paper, 1)
            Spacer(Modifier.height(6.dp))
            BasicText(
                "Pull down Quick Settings, tap once to hear a drop, tap again to leave one. Six seconds max.",
                style = sans(400, 14.sp, Paper.copy(alpha = 0.7f), line = 19.sp),
            )
            Spacer(Modifier.height(22.dp))

            if (!hasMic) {
                Box(
                    Modifier.fillMaxWidth().background(Orange)
                        .pointerInput(Unit) { detectTapGestures { micLauncher.launch(Manifest.permission.RECORD_AUDIO) } }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    BasicText("ALLOW MICROPHONE", style = sans(800, 12.sp, Black, tracking = 1.sp))
                }
                Spacer(Modifier.height(14.dp))
            } else if (verified) {
                Box(
                    Modifier.fillMaxWidth().height(92.dp)
                        .background(if (holding) Orange else Black)
                        .border(1.5.dp, if (holding) Orange else Paper)
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown()
                                haptic.performHapticFeedback(Hx.tick)
                                holding = true
                                WalkieService.startRecording(ctx)
                                waitForUpOrCancellation()
                                holding = false
                                WalkieService.stopRecording(ctx)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    val sec = String.format(Locale.US, "%.1fs", elapsedMs / 1000f)
                    BasicText(
                        if (holding) "RECORDING · $sec" else "HOLD TO DROP",
                        style = sans(900, 22.sp, if (holding) Black else Paper, tracking = (-0.5).sp),
                    )
                }
                Spacer(Modifier.height(14.dp))
            }

            if (Build.VERSION.SDK_INT >= 33) {
                Box(
                    Modifier.border(1.dp, Paper.copy(alpha = 0.35f))
                        .pointerInput(Unit) {
                            detectTapGestures {
                                val sbm = ctx.getSystemService(StatusBarManager::class.java)
                                sbm?.requestAddTileService(
                                    ComponentName(ctx, WalkieTileService::class.java),
                                    "TAIGA Walkie",
                                    Icon.createWithResource(ctx, R.drawable.ic_walkie),
                                    ctx.mainExecutor,
                                ) { res ->
                                    tileNote = when (res) {
                                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "Added to Quick Settings."
                                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "Already in Quick Settings."
                                        else -> ""
                                    }
                                }
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                ) {
                    BasicText("ADD QUICK SETTINGS TILE", style = sans(700, 11.sp, Acid, tracking = 1.sp))
                }
                if (tileNote.isNotEmpty()) {
                    BasicText(tileNote, Modifier.padding(top = 8.dp), style = sans(500, 12.sp, Paper.copy(alpha = 0.65f)))
                }
            }

            Spacer(Modifier.height(26.dp))
            BasicText("LATEST DROPS", style = sans(800, 11.sp, Orange, tracking = 1.4.sp))
            Spacer(Modifier.height(10.dp))
            ORDER.forEach { n ->
                val d = drops[n]
                val isPlaying = playing == n
                Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.2f)))
                Row(
                    Modifier.fillMaxWidth()
                        .pointerInput(d, isPlaying) {
                            detectTapGestures {
                                if (d == null) return@detectTapGestures
                                haptic.performHapticFeedback(Hx.tick)
                                if (isPlaying) {
                                    WalkiePlayer.stop()
                                    playing = null
                                } else {
                                    if (n != who) prefs.edit().putLong(PREF_HEARD_AT, d.at).apply()
                                    playing = n
                                    WalkiePlayer.play(ctx, d) { playing = null }
                                }
                            }
                        }
                        .padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(n, Modifier.width(64.dp), style = sans(800, 13.sp, inkOf(n), tracking = 0.6.sp))
                    BasicText(
                        when {
                            d == null -> "quiet"
                            isPlaying -> "playing…"
                            else -> "${(d.ms / 1000).coerceAtLeast(1)}s · ${relTime(d.at)}"
                        },
                        Modifier.weight(1f),
                        style = sans(500, 15.sp, if (d == null) Paper.copy(alpha = 0.35f) else Paper),
                    )
                    if (d != null) {
                        BasicText(if (isPlaying) "STOP" else "PLAY", style = sans(800, 11.sp, if (isPlaying) Orange else Paper.copy(alpha = 0.7f), tracking = 1.sp))
                    }
                }
            }
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}

internal fun relTime(at: Long): String {
    val m = ((System.currentTimeMillis() - at) / 60_000L).coerceAtLeast(0L)
    return when {
        m < 1 -> "just now"
        m < 60 -> "${m}m ago"
        m < 1440 -> "${m / 60}h ago"
        else -> "${m / 1440}d ago"
    }
}
