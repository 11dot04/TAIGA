package app.taiga

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

class LudoWatcherService : Service() {

    companion object {
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA = "data"
        const val EXTRA_WHO = "who"
        const val ACTION_STOP = "app.taiga.STOP_LUDO_WATCHER"

        private const val CHANNEL_ID = "taiga_ludo_watcher"
        private const val NOTIF_ID = 4102
        private const val SCAN_INTERVAL_MS = 3000L
        private const val MISSES_TO_REARM = 2

        @Volatile
        var isRunning: Boolean = false
            private set
    }

    private val handler = Handler(Looper.getMainLooper())
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var wm: WindowManager? = null
    private var overlayView: View? = null
    private var statusLabel: TextView? = null

    private var who: String = "ARYR"
    private var capW = 720
    private var capH = 1280
    private var scanning = false

    // One results screen is logged once. The watcher re-arms only after the screen has gone.
    private var armed = true
    private var misses = 0

    private val scanLoop = object : Runnable {
        override fun run() {
            if (!isRunning) return
            captureAndOcr()
            handler.postDelayed(this, SCAN_INTERVAL_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_DATA)
        }
        who = intent?.getStringExtra(EXTRA_WHO) ?: "ARYR"

        if (resultCode != Activity.RESULT_OK || data == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        createNotificationChannel()
        val notif = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIF_ID, notif)
        }

        isRunning = true
        if (!setupProjection(resultCode, data)) {
            stopSelf()
            return START_NOT_STICKY
        }
        showOverlay()
        handler.postDelayed(scanLoop, 1500L)
        return START_NOT_STICKY
    }

    private fun setupProjection(resultCode: Int, data: Intent): Boolean {
        val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val mp = mgr.getMediaProjection(resultCode, data) ?: return false
        projection = mp

        mp.registerCallback(
            object : MediaProjection.Callback() {
                override fun onStop() {
                    handler.post { stopSelf() }
                }
            },
            handler,
        )

        val metrics = DisplayMetrics()
        val windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(metrics)
        // Downscale by 2 for fast on-device OCR
        capW = (metrics.widthPixels / 2).coerceAtLeast(360)
        capH = (metrics.heightPixels / 2).coerceAtLeast(640)

        imageReader = ImageReader.newInstance(capW, capH, PixelFormat.RGBA_8888, 2)
        virtualDisplay = mp.createVirtualDisplay(
            "TaigaLudoWatcher",
            capW,
            capH,
            metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader!!.surface,
            null,
            handler,
        )
        return virtualDisplay != null
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showOverlay() {
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0E0E0E"))
                setStroke(dp(1), Color.parseColor("#FF3D00"))
                cornerRadius = dp(24).toFloat()
            }
        }

        val dot = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply { rightMargin = dp(8) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#FF3D00"))
            }
        }

        val label = TextView(this).apply {
            text = "TAIGA · LUDO"
            setTextColor(Color.parseColor("#F3F3EF"))
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, dp(10), 0)
        }
        statusLabel = label

        val scanBtn = TextView(this).apply {
            text = "SCAN"
            setTextColor(Color.parseColor("#0E0E0E"))
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(4), dp(8), dp(4))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF3D00"))
                cornerRadius = dp(12).toFloat()
            }
            setOnClickListener { captureAndOcr(force = true) }
        }

        val stopBtn = TextView(this).apply {
            text = "✕"
            setTextColor(Color.parseColor("#B9B9B2"))
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10), dp(4), dp(2), dp(4))
            setOnClickListener { stopSelf() }
        }

        root.addView(dot)
        root.addView(label)
        root.addView(scanBtn)
        root.addView(stopBtn)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(90)
        }

        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        root.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    touchX = ev.rawX
                    touchY = ev.rawY
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (ev.rawX - touchX).toInt()
                    params.y = startY + (ev.rawY - touchY).toInt()
                    wm?.updateViewLayout(root, params)
                    true
                }
                else -> false
            }
        }

        overlayView = root
        wm?.addView(root, params)
    }

    private fun captureAndOcr(force: Boolean = false) {
        if (scanning) return
        val reader = imageReader ?: return
        // TAIGA's own pages carry names and ranks too: never read them
        if (AppVisibility.visible) {
            if (force) statusLabel?.text = "OPEN LUDO KING FIRST"
            if (force) handler.postDelayed({ statusLabel?.text = "TAIGA · LUDO" }, 2000L)
            return
        }

        val image = reader.acquireLatestImage() ?: return
        scanning = true
        var bmp: Bitmap? = null
        try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * capW
            val raw = Bitmap.createBitmap(capW + rowPadding / pixelStride, capH, Bitmap.Config.ARGB_8888)
            raw.copyPixelsFromBuffer(buffer)
            bmp = Bitmap.createBitmap(raw, 0, 0, capW, capH)
            if (raw != bmp) raw.recycle()
        } catch (_: Throwable) {
            scanning = false
            image.close()
            return
        }
        image.close()

        val bitmap = bmp ?: run {
            scanning = false
            return
        }

        val input = InputImage.fromBitmap(bitmap, 0)
        recognizer.process(input)
            .addOnSuccessListener { visionText ->
                val res = LudoOcrParser.parse(applicationContext, visionText)
                if (res != null) {
                    misses = 0
                    val ts = System.currentTimeMillis()
                    if (armed) {
                        armed = false
                        val match = LoggedMatch(
                            id = ts,
                            game = "ludo",
                            scores = ludoPointsForOrder(res.order),
                            order = res.order,
                            winner = res.order.first(),
                            notes = "Auto-logged via Ludo Watcher.",
                            events = res.events,
                            source = "ludo_king",
                            by = who,
                        )
                        QuickMatchLogger.log(applicationContext, who, match)
                        statusLabel?.text = "LOGGED ${res.order.first()}"
                    } else if (force) {
                        statusLabel?.text = "ALREADY LOGGED"
                        handler.postDelayed({ statusLabel?.text = "TAIGA · LUDO" }, 2000L)
                    }
                } else {
                    if (++misses >= MISSES_TO_REARM) {
                        armed = true
                        if (statusLabel?.text?.startsWith("LOGGED") == true) statusLabel?.text = "TAIGA · LUDO"
                    }
                    if (force) {
                        statusLabel?.text = "NO RESULT SCREEN"
                        handler.postDelayed({ statusLabel?.text = "TAIGA · LUDO" }, 2000L)
                    }
                }
            }
            .addOnCompleteListener {
                bitmap.recycle()
                scanning = false
            }
    }

    private fun createNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = NotificationChannel(CHANNEL_ID, "TAIGA Ludo Watcher", NotificationManager.IMPORTANCE_LOW)
        nm.createNotificationChannel(ch)
    }

    private fun buildNotification(): Notification {
        val stopIntent = Intent(this, LudoWatcherService::class.java).apply { action = ACTION_STOP }
        val stopPi = PendingIntent.getService(
            this,
            0,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("TAIGA · Watching Ludo King")
            .setContentText("Scanning results screens on-device")
            .setSmallIcon(R.mipmap.ic_launcher)
            .addAction(0, "Stop", stopPi)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        isRunning = false
        handler.removeCallbacksAndMessages(null)
        overlayView?.let { runCatching { wm?.removeView(it) } }
        overlayView = null
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
        projection?.stop()
        projection = null
        runCatching { recognizer.close() }
        super.onDestroy()
    }
}
