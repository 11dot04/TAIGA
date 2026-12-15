package app.taiga

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import androidx.compose.runtime.Composable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat

/** A game being played right now, as the phone that is logging it last described it. */
data class LiveSession(
    val id: String,
    val game: String,
    val title: String,
    val by: String,
    val frames: Map<String, Int>,
    val ballsLeft: Map<String, Int>,
    val frameNo: Int,
    val state: String,
    val startedAt: Long,
    val updatedAt: Long,
) {
    /** Live means the logger is still there: an hour and a half of silence counts as over. */
    fun liveAt(now: Long): Boolean = state == "live" && now - updatedAt < 90 * 60_000L
}

/** "ARYR 4 · NIKK 3 · ARYK 1", most frames first. */
fun liveTally(s: LiveSession): String {
    val rows = s.frames.entries.filter { it.value > 0 }.sortedByDescending { it.value }
    return if (rows.isEmpty()) "STARTING" else rows.joinToString(" · ") { "${it.key} ${it.value}" }
}

/** Which live game this phone is following with a notification, if any. */
object LiveFollow {
    var id by mutableStateOf<String?>(null)
}

/** A slim pill under the status bar while someone else is logging a game. Tap to follow or stop following. */
@Composable
fun BoxScope.LiveStrip(s: LiveSession, following: Boolean, onToggle: () -> Unit) {
    Box(
        Modifier
            .align(Alignment.TopCenter)
            .statusBarsPadding()
            .padding(top = 10.dp, start = 14.dp, end = 14.dp),
    ) {
        Row(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(Black.copy(alpha = 0.9f))
                .border(1.dp, Orange, RoundedCornerShape(50))
                .pointerInput(s.id, following) { detectTapGestures { onToggle() } }
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(Orange))
            Spacer(Modifier.width(8.dp))
            BasicText(
                "LIVE · F${s.frameNo} · ${liveTally(s)}",
                Modifier.weight(1f, fill = false),
                style = sans(800, 10.sp, Paper, tracking = 0.6.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(10.dp))
            BasicText(
                if (following) "FOLLOWING" else "FOLLOW",
                style = sans(800, 10.sp, if (following) Paper.copy(alpha = 0.6f) else Orange, tracking = 0.8.sp),
                maxLines = 1,
            )
        }
    }
}

/**
 * Keeps one live notification up to date with the tally of a game someone else is logging, for people who
 * play in a browser. On Android 16 and later the system can promote it to a Live Update (status chip and
 * top of the shade); on older versions it is an ordinary ongoing notification.
 */
class LiveFollowService : Service() {
    companion object {
        private const val CHANNEL = "taiga_live"
        private const val ONGOING_ID = 4301
        private const val FINAL_ID = 4302
        private const val ACTION_STOP = "app.taiga.LIVE_STOP"
        private const val EXTRA_ID = "id"

        fun start(ctx: Context, id: String) {
            ContextCompat.startForegroundService(ctx, Intent(ctx, LiveFollowService::class.java).putExtra(EXTRA_ID, id))
        }

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, LiveFollowService::class.java).setAction(ACTION_STOP))
        }
    }

    private var stopListening: (() -> Unit)? = null
    private var missing = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdown()
            return START_NOT_STICKY
        }
        val id = intent?.getStringExtra(EXTRA_ID)
        if (id == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        createChannel()
        val first = build(null)
        if (Build.VERSION.SDK_INT >= 34) startForeground(ONGOING_ID, first, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(ONGOING_ID, first)
        LiveFollow.id = id
        stopListening?.invoke()
        stopListening = Cloud.listenLiveDoc(id) { s -> onSession(s) }
        return START_NOT_STICKY
    }

    private fun onSession(s: LiveSession?) {
        val nm = getSystemService(NotificationManager::class.java)
        if (s == null) {
            if (++missing >= 3) shutdown()
            return
        }
        if (s.state == "ended") {
            // leave the final tally behind as an ordinary notification
            nm.notify(FINAL_ID, finalNotification(s))
            shutdown()
            return
        }
        if (!s.liveAt(System.currentTimeMillis())) {
            shutdown()
            return
        }
        nm.notify(ONGOING_ID, build(s))
    }

    private fun shutdown() {
        stopListening?.invoke()
        stopListening = null
        LiveFollow.id = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** Android ends data-sync services after a few hours; stop cleanly when it says so. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        shutdown()
    }

    override fun onDestroy() {
        stopListening?.invoke()
        LiveFollow.id = null
        super.onDestroy()
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Live games", NotificationManager.IMPORTANCE_LOW))
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this, 0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun build(s: LiveSession?): Notification {
        val tally = if (s == null) "Connecting" else liveTally(s)
        val balls = s?.ballsLeft?.entries?.sortedByDescending { it.value }?.joinToString(" · ") { "${it.key} ${it.value}" }.orEmpty()
        val body = if (balls.isNotEmpty()) "$tally\nBalls left: $balls" else tally
        val stopPi = PendingIntent.getService(
            this, 1, Intent(this, LiveFollowService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val b = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_live)
            .setContentTitle(if (s == null) "Live game" else "${s.title} · Frame ${s.frameNo}")
            .setContentText(tally)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp())
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_live), "Stop", stopPi).build())
        if (Build.VERSION.SDK_INT >= 36) {
            // the status chip: the frame score in a few characters, e.g. 4-3-1
            val chip = s?.frames?.values?.filter { it > 0 }?.sortedDescending()?.joinToString("-").orEmpty()
            if (chip.isNotEmpty() && chip.length <= 7) b.setShortCriticalText(chip)
            b.extras.putBoolean("android.requestPromotedOngoing", true)
        }
        return b.build()
    }

    private fun finalNotification(s: LiveSession): Notification =
        Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_live)
            .setContentTitle("${s.title} · finished")
            .setContentText(liveTally(s))
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .build()
}
