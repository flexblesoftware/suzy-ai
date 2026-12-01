package com.suzy.ai.service

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import android.util.Base64
import android.util.DisplayMetrics
import android.view.WindowManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream

object ScreenCaptureBridge {
    private val _isScreenSharing = MutableStateFlow(false)
    val isScreenSharing: StateFlow<Boolean> = _isScreenSharing.asStateFlow()

    @Volatile
    var latestScreenJpegBase64: String? = null
        private set

    @Volatile
    var lastFrameTimestampMs: Long = 0L
        private set

    @Volatile
    var onFreshScreenFrame: ((String) -> Unit)? = null

    @Volatile
    var onScreenShareStoppedBySystem: (() -> Unit)? = null

    fun setSharing(active: Boolean) {
        _isScreenSharing.value = active
        if (!active) {
            latestScreenJpegBase64 = null
            lastFrameTimestampMs = 0L
        }
    }

    fun publishFrame(jpegB64: String) {
        latestScreenJpegBase64 = jpegB64
        lastFrameTimestampMs = SystemClock.elapsedRealtime()
        onFreshScreenFrame?.invoke(jpegB64)
    }

    fun notifyStoppedBySystem() {
        setSharing(false)
        onScreenShareStoppedBySystem?.invoke()
    }
}

class ScreenCaptureService : Service() {

    companion object {
        private const val CHANNEL_ID = "suzy_screen_share_channel"
        private const val NOTIF_ID = 4109
        const val ACTION_START_CAPTURE = "com.suzy.ai.ACTION_START_SCREEN_CAPTURE"
        const val ACTION_STOP_CAPTURE = "com.suzy.ai.ACTION_STOP_SCREEN_CAPTURE"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"

        fun startCapture(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                action = ACTION_START_CAPTURE
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Exception) {
            }
        }

        fun stopCapture(context: Context) {
            ScreenCaptureBridge.setSharing(false)
            try {
                val intent = Intent(context, ScreenCaptureService::class.java).apply {
                    action = ACTION_STOP_CAPTURE
                }
                context.startService(intent)
            } catch (_: Exception) {
            }
        }
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null

    @Volatile
    private var lastEncodeTimeMs: Long = 0L

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            releaseProjection()
            ScreenCaptureBridge.notifyStoppedBySystem()
            stopSelf()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_CAPTURE -> {
                releaseProjection()
                ScreenCaptureBridge.setSharing(false)
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START_CAPTURE -> {
                startForegroundWithProjectionType()
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                @Suppress("DEPRECATION")
                val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                if (resultCode == Activity.RESULT_OK && data != null) {
                    beginMediaProjection(resultCode, data)
                } else {
                    ScreenCaptureBridge.setSharing(false)
                    stopForegroundCompat()
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundWithProjectionType() {
        createNotificationChannel()
        val notif = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIF_ID,
                    notif,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                )
            } else {
                startForeground(NOTIF_ID, notif)
            }
        } catch (_: Exception) {
            try {
                startForeground(NOTIF_ID, notif)
            } catch (_: Exception) {
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "Suzy Live Screen Vision",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Streams live screen frames to Gemini Live while Screen Vision is ON"
                }
                nm.createNotificationChannel(ch)
            }
        }
    }

    private fun buildNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("Suzy Live Screen Share Active")
            .setContentText("Gemini Live can see your screen in real time")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .build()
    }

    private fun beginMediaProjection(resultCode: Int, data: Intent) {
        releaseProjection()
        try {
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val mp = mpm.getMediaProjection(resultCode, data) ?: run {
                ScreenCaptureBridge.setSharing(false)
                stopSelf()
                return
            }
            mediaProjection = mp

            val thread = HandlerThread("SuzyScreenCaptureThread").apply { start() }
            captureThread = thread
            val handler = Handler(thread.looper)
            captureHandler = handler

            mp.registerCallback(projectionCallback, handler)

            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val (physW, physH, densityDpi) = getDisplaySpecs(wm)

            val maxDim = 768
            val scale = minOf(
                maxDim.toFloat() / physW.coerceAtLeast(1),
                maxDim.toFloat() / physH.coerceAtLeast(1),
                1.0f
            )
            val capW = ((physW * scale).toInt() and 0xFFFFFFFE.toInt()).coerceAtLeast(320)
            val capH = ((physH * scale).toInt() and 0xFFFFFFFE.toInt()).coerceAtLeast(320)

            val reader = ImageReader.newInstance(capW, capH, PixelFormat.RGBA_8888, 2)
            imageReader = reader
            lastEncodeTimeMs = 0L

            reader.setOnImageAvailableListener({ r ->
                val img = try { r.acquireLatestImage() } catch (_: Exception) { null } ?: return@setOnImageAvailableListener
                try {
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastEncodeTimeMs < 880L) {
                        return@setOnImageAvailableListener
                    }
                    val planes = img.planes
                    if (planes.isEmpty()) return@setOnImageAvailableListener
                    val buffer = planes[0].buffer
                    val pixelStride = planes[0].pixelStride
                    val rowStride = planes[0].rowStride
                    val rowPadding = rowStride - pixelStride * capW
                    val paddedWidth = capW + (if (pixelStride > 0) rowPadding / pixelStride else 0)

                    val rawBmp = Bitmap.createBitmap(paddedWidth, capH, Bitmap.Config.ARGB_8888)
                    rawBmp.copyPixelsFromBuffer(buffer)
                    val cleanBmp = if (paddedWidth != capW) {
                        Bitmap.createBitmap(rawBmp, 0, 0, capW, capH).also { rawBmp.recycle() }
                    } else {
                        rawBmp
                    }

                    val baos = ByteArrayOutputStream()
                    cleanBmp.compress(Bitmap.CompressFormat.JPEG, 72, baos)
                    cleanBmp.recycle()

                    val jpegB64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                    lastEncodeTimeMs = now
                    ScreenCaptureBridge.publishFrame(jpegB64)
                } catch (_: Exception) {
                } finally {
                    try { img.close() } catch (_: Exception) {}
                }
            }, handler)

            virtualDisplay = mp.createVirtualDisplay(
                "SuzyGeminiLiveScreen",
                capW,
                capH,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                handler
            )
            ScreenCaptureBridge.setSharing(true)
        } catch (_: Exception) {
            releaseProjection()
            ScreenCaptureBridge.setSharing(false)
            stopSelf()
        }
    }

    private fun getDisplaySpecs(wm: WindowManager): Triple<Int, Int, Int> {
        val densityDpi = resources.displayMetrics.densityDpi.coerceAtLeast(160)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.maximumWindowMetrics.bounds
            Triple(bounds.width(), bounds.height(), densityDpi)
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            Triple(dm.widthPixels, dm.heightPixels, dm.densityDpi.coerceAtLeast(160))
        }
    }

    private fun releaseProjection() {
        try { virtualDisplay?.release() } catch (_: Exception) {}
        virtualDisplay = null
        try { imageReader?.setOnImageAvailableListener(null, null) } catch (_: Exception) {}
        try { imageReader?.close() } catch (_: Exception) {}
        imageReader = null
        try { mediaProjection?.unregisterCallback(projectionCallback) } catch (_: Exception) {}
        try { mediaProjection?.stop() } catch (_: Exception) {}
        mediaProjection = null
        try { captureThread?.quitSafely() } catch (_: Exception) {}
        captureThread = null
        captureHandler = null
    }

    private fun stopForegroundCompat() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        releaseProjection()
        ScreenCaptureBridge.setSharing(false)
        super.onDestroy()
    }
}
