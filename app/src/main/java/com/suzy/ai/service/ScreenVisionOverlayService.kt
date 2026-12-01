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
        private val wideAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
        private val midGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
        private val coreRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
        private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(215, 10, 14, 32)
        }
        private val badgeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.argb(180, 34, 211, 238)
            strokeWidth = 2f
        }
        private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(34, 211, 238)
            textSize = 26f
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }

        // Seamless vertical neon wave palette (repeats cleanly from top to bottom)
        private val neonWaveColors = intArrayOf(
            Color.rgb(34, 211, 238),   // Neon Cyan
            Color.rgb(59, 130, 246),   // Electric Blue
            Color.rgb(168, 85, 247),   // Neon Purple
            Color.rgb(236, 72, 153),   // Neon Pink
            Color.rgb(52, 211, 153),   // Emerald Neon
            Color.rgb(34, 211, 238)    // Seamless wrap back to Cyan
        )

        private var cachedHeight = 0f
        private var verticalShader: LinearGradient? = null
        private val shaderMatrix = Matrix()
        private var flowFraction = 0f
        private var pulseAlpha = 1.0f

        private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2400L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                flowFraction = it.animatedValue as Float
                val rad = flowFraction * 2.0 * Math.PI
                pulseAlpha = (0.84f + 0.16f * Math.sin(rad).toFloat()).coerceIn(0.75f, 1.0f)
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
            val wideStroke = 20f * density
            val midStroke = 8f * density
            val coreStroke = 3.2f * density
            val cornerRadius = 28f * density

            // Rebuild vertical shader only when view height changes
            val cycleSpan = h * 1.5f
            if (verticalShader == null || cachedHeight != h) {
                cachedHeight = h
                verticalShader = LinearGradient(
                    0f, 0f,
                    0f, cycleSpan,
                    neonWaveColors,
                    null,
                    Shader.TileMode.REPEAT
                )
            }

            // Translate gradient strictly DOWNWARDS (top -> bottom) with ZERO rotation
            val shiftY = flowFraction * cycleSpan
            shaderMatrix.reset()
            shaderMatrix.setTranslate(0f, shiftY)
            verticalShader?.setLocalMatrix(shaderMatrix)

            // 1. Soft outer neon aura along all 4 screen edges
            wideAuraPaint.shader = verticalShader
            wideAuraPaint.strokeWidth = wideStroke
            wideAuraPaint.alpha = (58 * pulseAlpha).toInt()
            val wideRect = RectF(wideStroke / 2f, wideStroke / 2f, w - wideStroke / 2f, h - wideStroke / 2f)
            canvas.drawRoundRect(wideRect, cornerRadius, cornerRadius, wideAuraPaint)

            // 2. Medium luminous neon glow along all 4 screen edges
            midGlowPaint.shader = verticalShader
            midGlowPaint.strokeWidth = midStroke
            midGlowPaint.alpha = (135 * pulseAlpha).toInt()
            val midRect = RectF(midStroke / 2f, midStroke / 2f, w - midStroke / 2f, h - midStroke / 2f)
            canvas.drawRoundRect(midRect, cornerRadius, cornerRadius, midGlowPaint)

            // 3. Sharp bright inner neon rim locked to all 4 screen edges
            coreRimPaint.shader = verticalShader
            coreRimPaint.strokeWidth = coreStroke
            coreRimPaint.alpha = (250 * pulseAlpha).toInt()
            val coreRect = RectF(coreStroke / 2f, coreStroke / 2f, w - coreStroke / 2f, h - coreStroke / 2f)
            canvas.drawRoundRect(coreRect, cornerRadius, cornerRadius, coreRimPaint)

            // Compact top-center indicator pill
            val pillW = 196f * density
            val pillH = 22f * density
            val topY = 34f * density
            val pillRect = RectF((w - pillW) / 2f, topY, (w + pillW) / 2f, topY + pillH)
            canvas.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, badgeBgPaint)
            canvas.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, badgeStrokePaint)
            badgeTextPaint.textSize = 10f * density
            canvas.drawText("SUZY VISION • WATCHING SCREEN", w / 2f, topY + pillH * 0.68f, badgeTextPaint)
        }
    }
}
