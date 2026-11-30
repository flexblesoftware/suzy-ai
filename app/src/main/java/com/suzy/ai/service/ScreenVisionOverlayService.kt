package com.suzy.ai.service

import android.animation.ValueAnimator
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object ScreenVisionBridge {
    private val _isWatchingScreen = MutableStateFlow(false)
    val isWatchingScreen: StateFlow<Boolean> = _isWatchingScreen.asStateFlow()

    private val _lastScreenSummary = MutableStateFlow("")
    val lastScreenSummary: StateFlow<String> = _lastScreenSummary.asStateFlow()

    fun setWatching(active: Boolean) {
        _isWatchingScreen.value = active
    }

    fun updateScreenSummary(summary: String) {
        _lastScreenSummary.value = summary
    }
}

class ScreenVisionOverlayService : Service() {

    companion object {
        private const val ACTION_START = "com.suzy.ai.ACTION_START_VISION_OVERLAY"
        private const val ACTION_STOP = "com.suzy.ai.ACTION_STOP_VISION_OVERLAY"

        fun startOverlay(context: Context) {
            ScreenVisionBridge.setWatching(true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
                return
            }
            try {
                val intent = Intent(context, ScreenVisionOverlayService::class.java).apply {
                    action = ACTION_START
                }
                context.startService(intent)
            } catch (_: Exception) {
            }
        }

        fun stopOverlay(context: Context) {
            ScreenVisionBridge.setWatching(false)
            try {
                val intent = Intent(context, ScreenVisionOverlayService::class.java).apply {
                    action = ACTION_STOP
                }
                context.startService(intent)
            } catch (_: Exception) {
            }
        }
    }

    private var windowManager: WindowManager? = null
    private var neonBorderView: NeonEdgeGlowView? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                removeOverlayView()
                stopSelf()
            }
            else -> {
                showOverlayView()
            }
        }
        return START_NOT_STICKY
    }

    private fun showOverlayView() {
        if (neonBorderView != null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            return
        }
        try {
            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            windowManager = wm
            val view = NeonEdgeGlowView(this)
            val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                layoutType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
            }
            wm.addView(view, params)
            neonBorderView = view
        } catch (_: Exception) {
        }
    }

    private fun removeOverlayView() {
        try {
            neonBorderView?.stopAnim()
            neonBorderView?.let { windowManager?.removeView(it) }
        } catch (_: Exception) {
        }
        neonBorderView = null
    }

    override fun onDestroy() {
        removeOverlayView()
        super.onDestroy()
    }

    private class NeonEdgeGlowView(context: Context) : View(context) {
        private val outerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
        private val coreLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
        private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(210, 12, 16, 36)
        }
        private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(34, 211, 238)
            textSize = 26f
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }

        private val neonColors = intArrayOf(
            Color.rgb(34, 211, 238),   // Neon Cyan
            Color.rgb(168, 85, 247),   // Neon Purple
            Color.rgb(236, 72, 153),   // Neon Pink
            Color.rgb(52, 211, 153),   // Emerald Neon
            Color.rgb(245, 158, 11),   // Solar Gold
            Color.rgb(34, 211, 238)    // Wrap Cyan
        )

        private val shaderMatrix = Matrix()
        private var currentDegrees = 0f
        private var pulseAlpha = 1.0f

        private val animator = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = 3200L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                currentDegrees = it.animatedValue as Float
                val rad = Math.toRadians((currentDegrees * 2f).toDouble())
                pulseAlpha = (0.78f + 0.22f * Math.sin(rad).toFloat()).coerceIn(0.65f, 1.0f)
                invalidate()
            }
        }

        init {
            setLayerType(LAYER_TYPE_HARDWARE, null)
            animator.start()
        }

        fun stopAnim() {
            animator.cancel()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            val density = resources.displayMetrics.density
            val outerStroke = 14f * density
            val coreStroke = 3.5f * density
            val cornerRadius = 26f * density

            val gradient = LinearGradient(0f, 0f, w, h, neonColors, null, Shader.TileMode.MIRROR)
            shaderMatrix.reset()
            shaderMatrix.setRotate(currentDegrees, w / 2f, h / 2f)
            gradient.setLocalMatrix(shaderMatrix)

            outerGlowPaint.shader = gradient
            outerGlowPaint.strokeWidth = outerStroke
            outerGlowPaint.alpha = (95 * pulseAlpha).toInt()

            coreLinePaint.shader = gradient
            coreLinePaint.strokeWidth = coreStroke
            coreLinePaint.alpha = (245 * pulseAlpha).toInt()

            val outerRect = RectF(outerStroke / 2f, outerStroke / 2f, w - outerStroke / 2f, h - outerStroke / 2f)
            canvas.drawRoundRect(outerRect, cornerRadius, cornerRadius, outerGlowPaint)

            val coreRect = RectF(coreStroke / 2f, coreStroke / 2f, w - coreStroke / 2f, h - coreStroke / 2f)
            canvas.drawRoundRect(coreRect, cornerRadius, cornerRadius, coreLinePaint)

            // Subtle floating pill at top-center
            val pillW = 190f * density
            val pillH = 22f * density
            val topY = 34f * density
            val pillRect = RectF((w - pillW) / 2f, topY, (w + pillW) / 2f, topY + pillH)
            canvas.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, badgeBgPaint)
            badgeTextPaint.textSize = 10f * density
            canvas.drawText("SUZY VISION • WATCHING SCREEN", w / 2f, topY + pillH * 0.68f, badgeTextPaint)
        }
    }
}
