package com.suzy.ai.service

import android.animation.ValueAnimator
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.RoundedCorner
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.min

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

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateOverlayLayoutForCurrentDisplay()
    }

    private fun getPhysicalScreenSize(wm: WindowManager): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.maximumWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels to dm.heightPixels
        }
    }

    private fun buildFullScreenLayoutParams(wm: WindowManager): WindowManager.LayoutParams {
        val (fullW, fullH) = getPhysicalScreenSize(wm)
        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR

        val params = WindowManager.LayoutParams(
            if (fullW > 0) fullW else WindowManager.LayoutParams.MATCH_PARENT,
            if (fullH > 0) fullH else WindowManager.LayoutParams.MATCH_PARENT,
            layoutType,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }

        // Extend into display notch, punch-hole, status bar, and gesture navigation bar on ALL Android phones
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            params.fitInsetsTypes = 0
            params.isFitInsetsIgnoringVisibility = true
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        return params
    }

    private fun showOverlayView() {
        if (neonBorderView != null) {
            updateOverlayLayoutForCurrentDisplay()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            return
        }
        try {
            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            windowManager = wm
            val view = NeonEdgeGlowView(this)
            val params = buildFullScreenLayoutParams(wm)
            wm.addView(view, params)
            neonBorderView = view
        } catch (_: Exception) {
        }
    }

    private fun updateOverlayLayoutForCurrentDisplay() {
        val wm = windowManager ?: return
        val view = neonBorderView ?: return
        try {
            wm.updateViewLayout(view, buildFullScreenLayoutParams(wm))
            view.refreshCornerRadii()
            view.invalidate()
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

        private val layerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }

        // Smooth top-to-bottom flowing liquid neon spectrum
        private val neonWaveColors = intArrayOf(
            Color.rgb(34, 211, 238),   // Neon Cyan
            Color.rgb(59, 130, 246),   // Electric Blue
            Color.rgb(168, 85, 247),   // Neon Purple
            Color.rgb(236, 72, 153),   // Hot Pink
            Color.rgb(52, 211, 153),   // Emerald Neon
            Color.rgb(34, 211, 238)    // Seamless wrap
        )

        private var cachedW = 0f
        private var cachedH = 0f
        private var verticalShader: LinearGradient? = null
        private val shaderMatrix = Matrix()
        private val edgePath = Path()
        private val screenRect = RectF()

        // Hardware display corner radii [TL, TR, BR, BL] — auto-detected per device on Android 12+
        private var cornerRadii = FloatArray(8)
        private var hasHardwareCorners = false

        private var flowFraction = 0f
        private var pulseAlpha = 1.0f

        private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2600L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                flowFraction = it.animatedValue as Float
                val rad = flowFraction * 2.0 * Math.PI
                pulseAlpha = (0.88f + 0.12f * Math.sin(rad).toFloat()).coerceIn(0.80f, 1.0f)
                invalidate()
            }
        }

        init {
            setLayerType(LAYER_TYPE_HARDWARE, null)
            animator.start()
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            requestApplyInsets()
            refreshCornerRadii()
        }

        override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
            applyHardwareCornersFromInsets(insets)
            rebuildEdgePath(width.toFloat(), height.toFloat())
            return super.onApplyWindowInsets(insets)
        }

        fun refreshCornerRadii() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                rootWindowInsets?.let { applyHardwareCornersFromInsets(it) }
            }
            rebuildEdgePath(width.toFloat(), height.toFloat())
        }

        private fun applyHardwareCornersFromInsets(insets: WindowInsets) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val tl = insets.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius?.toFloat()
                val tr = insets.getRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT)?.radius?.toFloat()
                val br = insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT)?.radius?.toFloat()
                val bl = insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius?.toFloat()
                if (tl != null && tr != null && br != null && bl != null) {
                    cornerRadii = floatArrayOf(tl, tl, tr, tr, br, br, bl, bl)
                    hasHardwareCorners = true
                }
            }
        }

        private fun rebuildEdgePath(w: Float, h: Float) {
            if (w <= 0f || h <= 0f) return
            if (!hasHardwareCorners) {
                val density = resources.displayMetrics.density
                val adaptiveR = (min(w, h) * 0.085f).coerceIn(18f * density, 38f * density)
                cornerRadii = floatArrayOf(
                    adaptiveR, adaptiveR,
                    adaptiveR, adaptiveR,
                    adaptiveR, adaptiveR,
                    adaptiveR, adaptiveR
                )
            }
            screenRect.set(0f, 0f, w, h)
            edgePath.reset()
            edgePath.addRoundRect(screenRect, cornerRadii, Path.Direction.CW)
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
            val cycleSpan = h * 1.4f

            if (verticalShader == null || cachedW != w || cachedH != h) {
                cachedW = w
                cachedH = h
                verticalShader = LinearGradient(
                    0f, 0f,
                    0f, cycleSpan,
                    neonWaveColors,
                    null,
                    Shader.TileMode.REPEAT
                )
                rebuildEdgePath(w, h)
            }

            // Smooth vertical flow TOP -> BOTTOM (Zero rotation)
            val shiftY = flowFraction * cycleSpan
            shaderMatrix.reset()
            shaderMatrix.setTranslate(0f, shiftY)
            verticalShader?.setLocalMatrix(shaderMatrix)
            layerPaint.shader = verticalShader

            // Clip to physical screen boundary so every stroke feathers cleanly INWARD from the exact bezel
            val saveCount = canvas.save()
            canvas.clipPath(edgePath)

            // 5 graduated concentric strokes create a rich, seamless full-screen neon bezel glow
            // (Since the stroke is centered on the 0..w/0..h edge and clipped, visible inward width is stroke/2)
            val strokeDp = floatArrayOf(34f, 22f, 13f, 7.5f, 4.2f)
            val alphaValues = intArrayOf(36, 68, 118, 185, 250)

            for (i in strokeDp.indices) {
                layerPaint.strokeWidth = strokeDp[i] * density
                layerPaint.alpha = (alphaValues[i] * pulseAlpha).toInt().coerceIn(0, 255)
                canvas.drawPath(edgePath, layerPaint)
            }

            canvas.restoreToCount(saveCount)
        }
    }
}
