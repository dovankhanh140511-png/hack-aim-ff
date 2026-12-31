package com.kindmops.ffaim

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.view.View
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.hypot

class OverlayService : Service() {

    companion object {
        @Volatile var projectionResultCode = 0
        @Volatile var projectionData: Intent? = null
    }

    private lateinit var prefs: SharedPreferences
    private lateinit var windowManager: WindowManager
    private var overlayView: OverlayView? = null
    private lateinit var detector: Detector
    private val engine = AimEngine()
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var lastFrame: android.graphics.Bitmap? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = getSharedPreferences("cfg", MODE_PRIVATE)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        detector = if (prefs.getBoolean("stub", true)) {
            val dm = resources.displayMetrics
            StubDetector(dm.widthPixels, dm.heightPixels)
        } else {
            ScreenDetector(this)
        }
        setupOverlay()
        startForegroundWithType()
        startProjection()
        startLoop()
    }

    private fun startForegroundWithType() {
        val notif = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(1, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(1, notif)
        }
    }

    private fun buildNotification(): Notification {
        val ch = NotificationChannel("ffaim", "Service Bridge", NotificationManager.IMPORTANCE_LOW)
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(ch)
        return NotificationCompat.Builder(this, "ffaim")
            .setContentTitle("Service Bridge")
            .setContentText("Running")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .build()
    }

    private fun setupOverlay() {
        val dm = resources.displayMetrics
        val params = WindowManager.LayoutParams(
            dm.widthPixels, dm.heightPixels,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        overlayView = OverlayView(this).also { windowManager.addView(it, params) }
    }

    private fun startProjection() {
        val data = projectionData ?: return
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = mpm.getMediaProjection(projectionResultCode, data)
        projection!!.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopSelf() }
        }, null)

        val dm = resources.displayMetrics
        imageReader = ImageReader.newInstance(dm.widthPixels, dm.heightPixels, PixelFormat.RGBA_8888, 2)
        imageReader!!.setOnImageAvailableListener({ reader ->
            val img = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                val plane = img.planes[0]
                val buffer = plane.buffer
                val rowStride = plane.rowStride
                val pixelStride = plane.pixelStride
                val rowPadding = rowStride - pixelStride * img.width

                val bmpW = img.width + rowPadding / pixelStride
                val bmp = android.graphics.Bitmap.createBitmap(bmpW, img.height, android.graphics.Bitmap.Config.ARGB_8888)
                bmp.copyPixelsFromBuffer(buffer)

                val frame = if (rowPadding == 0) bmp
                else android.graphics.Bitmap.createBitmap(bmp, 0, 0, img.width, img.height).also { bmp.recycle() }

                lastFrame?.recycle()
                lastFrame = frame
            } finally {
                img.close()
            }
        }, null)

        virtualDisplay = projection!!.createVirtualDisplay(
            "ffaim", dm.widthPixels, dm.heightPixels, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader!!.surface, null, null
        )
    }

    private fun startLoop() {
        scope.launch {
            while (isActive) {
                val frame = lastFrame
                if (frame != null) runCatching { tick(frame) }
                delay(60)
            }
        }
    }

    private fun tick(frame: android.graphics.Bitmap) {
        engine.nudgeStrength = prefs.getFloat("nudge", 0.15f)
        engine.smoothing = prefs.getFloat("smooth", 0.35f)
        engine.headOffsetY = prefs.getFloat("headY", 0f)
        engine.maxRange = prefs.getFloat("range", 240f)

        val dets = detector.detect(frame)
        val cx = frame.width / 2f
        val cy = frame.height / 2f

        val best = dets.map { d ->
            val hx = d.x + d.w / 2f
            val hy = d.y + d.h / 2f
            AimEngine.Target(hx, hy, d.confidence) to hypot(hx - cx, hy - cy)
        }.filter { it.second <= engine.maxRange }
         .minByOrNull { it.second }?.first

        val delta = engine.tick(cx, cy, best)
        if (delta != null && prefs.getBoolean("enabled", true)) {
            TouchAccessibilityService.instance?.nudge(delta.first, delta.second)
        }

        overlayView?.post {
            overlayView?.targets = dets
            overlayView?.activeTarget = best
            overlayView?.invalidate()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        overlayView?.let { runCatching { windowManager.removeView(it) } }
        virtualDisplay?.release()
        imageReader?.close()
        projection?.stop()
        detector.close()
        super.onDestroy()
    }
}

class OverlayView(context: Context) : View(context) {
    var targets: List<Detector.Detection> = emptyList()
    var activeTarget: AimEngine.Target? = null

    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 3f; color = Color.GREEN
    }
    private val crossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL; color = Color.RED
    }

    override fun onDraw(canvas: Canvas) {
        alpha = if (targets.isEmpty()) 0f else 1f
        val cx = width / 2f
        val cy = height / 2f
        canvas.drawCircle(cx, cy, 5f, crossPaint)
        for (t in targets) canvas.drawRect(t.x, t.y, t.x + t.w, t.y + t.h, boxPaint)
        activeTarget?.let { canvas.drawCircle(it.x, it.y, 8f, crossPaint) }
    }
}