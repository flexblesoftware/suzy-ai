package com.suzy.ai.service

import android.Manifest
import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.suzy.ai.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

object FloatingOrbBridge {
    private val _isServiceRunning = MutableStateFlow(false)
    val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

    private val _isBubbleVisible = MutableStateFlow(false)
    val isBubbleVisible: StateFlow<Boolean> = _isBubbleVisible.asStateFlow()

    @Volatile var personaName: String = "Suzy"
    @Volatile var statusText: String = "Standby • Tap to talk"
    @Volatile var liveCaption: String = ""
    @Volatile var isCallActive: Boolean = false
    @Volatile var isMuted: Boolean = false
    @Volatile var isSpeaking: Boolean = false
    @Volatile var isListening: Boolean = false

    @Volatile var onToggleLiveCallRequested: (() -> Unit)? = null
    @Volatile var onToggleMuteRequested: (() -> Unit)? = null
    @Volatile var onQuickVoiceCommandReceived: ((String) -> Unit)? = null
    @Volatile var onStateUpdatedListener: (() -> Unit)? = null

    fun markServiceRunning(running: Boolean) {
        _isServiceRunning.value = running
        if (!running) _isBubbleVisible.value = false
    }

    fun markBubbleVisible(visible: Boolean) {
        _isBubbleVisible.value = visible
    }

    fun updateLiveStatus(
        persona: String,
        status: String,
        caption: String,
        callActive: Boolean,
        muted: Boolean,
        speaking: Boolean,
        listening: Boolean
    ) {
        personaName = persona
        statusText = status
        liveCaption = caption
        isCallActive = callActive
        isMuted = muted
        isSpeaking = speaking
        isListening = listening
        onStateUpdatedListener?.invoke()
    }
}

class FloatingOrbOverlayService : Service() {

    companion object {
        private const val CHANNEL_ID = "suzy_always_alive_channel"
        private const val NOTIF_ID = 4215
        const val ACTION_START = "com.suzy.ai.ACTION_FLOATING_ORB_START"
        const val ACTION_SHOW_BUBBLE = "com.suzy.ai.ACTION_FLOATING_ORB_SHOW"
        const val ACTION_HIDE_BUBBLE = "com.suzy.ai.ACTION_FLOATING_ORB_HIDE"
        const val ACTION_STOP_SERVICE = "com.suzy.ai.ACTION_FLOATING_ORB_STOP"

        fun canDrawOverlay(context: Context): Boolean {
            return Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)
        }

        fun startKeepAlive(context: Context, showBubbleNow: Boolean = true) {
            val intent = Intent(context, FloatingOrbOverlayService::class.java).apply {
                action = if (showBubbleNow) ACTION_SHOW_BUBBLE else ACTION_START
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Exception) {
                try { context.startService(intent) } catch (_: Exception) {}
            }
        }

        fun hideBubbleKeepAlive(context: Context) {
            if (!FloatingOrbBridge.isServiceRunning.value) return
            try {
                val intent = Intent(context, FloatingOrbOverlayService::class.java).apply {
                    action = ACTION_HIDE_BUBBLE
                }
                context.startService(intent)
            } catch (_: Exception) {
            }
        }

        fun stopService(context: Context) {
            try {
                val intent = Intent(context, FloatingOrbOverlayService::class.java).apply {
                    action = ACTION_STOP_SERVICE
                }
                context.startService(intent)
            } catch (_: Exception) {
            }
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private var bubbleView: MiniOrbBubbleView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null

    private var panelView: LinearLayout? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var panelTitleView: TextView? = null
    private var panelStatusView: TextView? = null
    private var panelCallBtn: TextView? = null
    private var panelMicBtn: TextView? = null
    private var isPanelExpanded = false

    private var quickSpeechRecognizer: SpeechRecognizer? = null
    private var isQuickListening = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        FloatingOrbBridge.markServiceRunning(true)
        FloatingOrbBridge.onStateUpdatedListener = {
            mainHandler.post { refreshVisualState() }
        }
        acquireSafeWakeLock()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundSafely()
        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                stopQuickVoiceRecognizer()
                removePanel()
                removeBubble()
                releaseWakeLock()
                FloatingOrbBridge.markServiceRunning(false)
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_HIDE_BUBBLE -> {
                removePanel()
                removeBubble()
                updateNotificationText()
            }
            ACTION_START -> {
                // Keep service alive in background without forcing bubble while user is inside Suzy app
                updateNotificationText()
            }
            else -> {
                if (canDrawOverlay(this)) {
                    ensureBubbleAttached()
                }
                refreshVisualState()
            }
        }
        return START_STICKY
    }

    private fun startForegroundSafely() {
        createNotificationChannel()
        val notif = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                try {
                    // ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE = 0x40000000
                    startForeground(NOTIF_ID, notif, 0x40000000)
                } catch (_: Exception) {
                    startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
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
                    "Suzy Always-Alive Background Assistant",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Keeps Suzy AI alive over other apps with Floating Mini-ORB & background voice control"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(ch)
            }
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val piFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val openPending = PendingIntent.getActivity(this, 101, openIntent, piFlags)

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val title = if (FloatingOrbBridge.isCallActive) {
            "${FloatingOrbBridge.personaName} Live Call Active"
        } else {
            "${FloatingOrbBridge.personaName} Active in Background"
        }
        val body = FloatingOrbBridge.statusText.ifBlank { "Tap to return or use Floating ORB" }
        return builder
            .setContentTitle(title)
            .setContentText(body)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(openPending)
            .setOngoing(true)
            .build()
    }

    private fun updateNotificationText() {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            nm.notify(NOTIF_ID, buildNotification())
        } catch (_: Exception) {
        }
    }

    private fun acquireSafeWakeLock() {
        try {
            if (wakeLock?.isHeld == true) return
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SuzyAI::BackgroundAliveLock").apply {
                setReferenceCounted(false)
                acquire(60 * 60 * 1000L) // 1 hour renewable safe lock
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {
        } finally {
            wakeLock = null
        }
    }

    private fun overlayWindowType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    private fun ensureBubbleAttached() {
        if (bubbleView != null || !canDrawOverlay(this)) return
        val wm = windowManager ?: return
        try {
            val sizePx = dp(58)
            val dm = resources.displayMetrics
            val params = WindowManager.LayoutParams(
                sizePx,
                sizePx,
                overlayWindowType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = dm.widthPixels - sizePx - dp(10)
                y = (dm.heightPixels * 0.42f).toInt()
            }

            val view = MiniOrbBubbleView(this)
            var initialX = 0
            var initialY = 0
            var touchStartX = 0f
            var touchStartY = 0f
            var moved = false

            view.setOnTouchListener { _, ev ->
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = params.x
                        initialY = params.y
                        touchStartX = ev.rawX
                        touchStartY = ev.rawY
                        moved = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (ev.rawX - touchStartX).toInt()
                        val dy = (ev.rawY - touchStartY).toInt()
                        if (abs(dx) > 10 || abs(dy) > 10) {
                            moved = true
                            params.x = (initialX + dx).coerceIn(0, dm.widthPixels - sizePx)
                            params.y = (initialY + dy).coerceIn(dp(28), dm.heightPixels - sizePx - dp(40))
                            try { wm.updateViewLayout(view, params) } catch (_: Exception) {}
                            if (isPanelExpanded) repositionPanel()
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!moved) {
                            toggleExpandedPanel()
                        } else {
                            // Snap smoothly to nearest left/right screen edge
                            val mid = dm.widthPixels / 2
                            params.x = if (params.x + sizePx / 2 < mid) dp(8) else (dm.widthPixels - sizePx - dp(8))
                            try { wm.updateViewLayout(view, params) } catch (_: Exception) {}
                            if (isPanelExpanded) repositionPanel()
                        }
                        true
                    }
                    else -> false
                }
            }

            wm.addView(view, params)
            bubbleView = view
            bubbleParams = params
            FloatingOrbBridge.markBubbleVisible(true)
        } catch (_: Exception) {
        }
    }

    private fun toggleExpandedPanel() {
        if (isPanelExpanded) {
            removePanel()
        } else {
            showExpandedPanel()
        }
    }

    private fun showExpandedPanel() {
        if (panelView != null || !canDrawOverlay(this)) return
        val wm = windowManager ?: return
        val dm = resources.displayMetrics
        val panelWidth = (dm.widthPixels * 0.84f).toInt().coerceAtMost(dp(330))

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.argb(240, 14, 17, 36), Color.argb(242, 24, 14, 48))
            ).apply {
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.argb(210, 34, 211, 238))
            }
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val titleTv = TextView(this).apply {
            text = "${FloatingOrbBridge.personaName.uppercase()} • LIVE OVERLAY"
            setTextColor(Color.rgb(34, 211, 238))
            textSize = 12f
            paint.isFakeBoldText = true
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        panelTitleView = titleTv

        val closeTv = TextView(this).apply {
            text = "✕"
            setTextColor(Color.rgb(203, 213, 225))
            textSize = 15f
            setPadding(dp(8), dp(2), dp(4), dp(2))
            setOnClickListener { removePanel() }
        }
        headerRow.addView(titleTv)
        headerRow.addView(closeTv)
        root.addView(headerRow)

        val statusTv = TextView(this).apply {
            text = FloatingOrbBridge.liveCaption.ifBlank { FloatingOrbBridge.statusText }
            setTextColor(Color.WHITE)
            textSize = 12f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(5), 0, dp(10))
        }
        panelStatusView = statusTv
        root.addView(statusTv)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        fun makePillButton(label: String, bgColor: Int, textColor: Int, onClick: () -> Unit): TextView {
            return TextView(this).apply {
                text = label
                setTextColor(textColor)
                textSize = 10f
                paint.isFakeBoldText = true
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(8), dp(8), dp(8))
                background = GradientDrawable().apply {
                    setColor(bgColor)
                    cornerRadius = dp(12).toFloat()
                }
                val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(6)
                }
                layoutParams = lp
                setOnClickListener { onClick() }
            }
        }

        val callBtn = makePillButton(
            label = if (FloatingOrbBridge.isCallActive) "END CALL" else "LIVE CALL",
            bgColor = if (FloatingOrbBridge.isCallActive) Color.rgb(220, 38, 38) else Color.rgb(168, 85, 247),
            textColor = Color.WHITE
        ) {
            val cb = FloatingOrbBridge.onToggleLiveCallRequested
            if (cb != null) {
                cb.invoke()
            } else {
                openSuzyMainActivity()
            }
            refreshVisualState()
        }
        panelCallBtn = callBtn

        val micBtn = makePillButton(
            label = if (FloatingOrbBridge.isCallActive) {
                if (FloatingOrbBridge.isMuted) "UNMUTE" else "MUTE"
            } else if (isQuickListening) "STOP MIC" else "VOICE CMD",
            bgColor = Color.rgb(34, 211, 238),
            textColor = Color.BLACK
        ) {
            if (FloatingOrbBridge.isCallActive) {
                FloatingOrbBridge.onToggleMuteRequested?.invoke()
                refreshVisualState()
            } else {
                if (isQuickListening) {
                    stopQuickVoiceRecognizer()
                } else {
                    startQuickOverlayVoiceCommand()
                }
            }
        }
        panelMicBtn = micBtn

        val appBtn = makePillButton(
            label = "OPEN APP",
            bgColor = Color.rgb(51, 65, 85),
            textColor = Color.WHITE
        ) {
            removePanel()
            openSuzyMainActivity()
        }

        val hideBtn = makePillButton(
            label = "HIDE",
            bgColor = Color.rgb(30, 41, 59),
            textColor = Color.rgb(248, 113, 113)
        ) {
            removePanel()
            removeBubble()
        }
        (hideBtn.layoutParams as LinearLayout.LayoutParams).marginEnd = 0

        btnRow.addView(callBtn)
        btnRow.addView(micBtn)
        btnRow.addView(appBtn)
        btnRow.addView(hideBtn)
        root.addView(btnRow)

        val bY = bubbleParams?.y ?: (dm.heightPixels / 3)
        val panelY = (bY - dp(128)).coerceIn(dp(44), dm.heightPixels - dp(180))
        val params = WindowManager.LayoutParams(
            panelWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = panelY
        }

        try {
            wm.addView(root, params)
            panelView = root
            panelParams = params
            isPanelExpanded = true
            refreshVisualState()
        } catch (_: Exception) {
        }
    }

    private fun repositionPanel() {
        val wm = windowManager ?: return
        val pv = panelView ?: return
        val pp = panelParams ?: return
        val dm = resources.displayMetrics
        val bY = bubbleParams?.y ?: (dm.heightPixels / 3)
        pp.y = (bY - dp(128)).coerceIn(dp(44), dm.heightPixels - dp(180))
        try { wm.updateViewLayout(pv, pp) } catch (_: Exception) {}
    }

    private fun startQuickOverlayVoiceCommand() {
        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            Toast.makeText(this, "Please grant Microphone permission in Suzy AI", Toast.LENGTH_SHORT).show()
            openSuzyMainActivity()
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, "Voice recognition unavailable — opening Suzy Live", Toast.LENGTH_SHORT).show()
            FloatingOrbBridge.onToggleLiveCallRequested?.invoke()
            return
        }
        stopQuickVoiceRecognizer()
        CallAnnouncerService.stopGuard(this)
        isQuickListening = true
        panelStatusView?.text = "Listening... speak any multi-step command!"
        panelMicBtn?.text = "LISTENING..."
        bubbleView?.invalidate()

        mainHandler.postDelayed({
            if (!isQuickListening) return@postDelayed
            try {
                val sr = SpeechRecognizer.createSpeechRecognizer(this)
                quickSpeechRecognizer = sr
                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        panelStatusView?.text = "Mic ON — Speak now (e.g. YouTube par song search karo)"
                    }
                    override fun onBeginningOfSpeech() {
                        panelStatusView?.text = "Hearing command..."
                    }
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {
                        panelStatusView?.text = "Running command..."
                    }
                    override fun onError(error: Int) {
                        isQuickListening = false
                        stopQuickVoiceRecognizer()
                        panelStatusView?.text = "Tap VOICE CMD again to speak"
                        refreshVisualState()
                    }
                    override fun onResults(results: Bundle?) {
                        val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
                        isQuickListening = false
                        stopQuickVoiceRecognizer()
                        if (spoken.isNotBlank()) {
                            panelStatusView?.text = "Executing: $spoken"
                            FloatingOrbBridge.onQuickVoiceCommandReceived?.invoke(spoken)
                        }
                        refreshVisualState()
                    }
                    override fun onPartialResults(partialResults: Bundle?) {
                        val p = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                        if (p.isNotBlank()) panelStatusView?.text = "Hearing: $p"
                    }
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
                }
                sr.startListening(intent)
            } catch (_: Exception) {
                isQuickListening = false
                refreshVisualState()
            }
        }, 200L)
    }

    private fun stopQuickVoiceRecognizer() {
        isQuickListening = false
        val sr = quickSpeechRecognizer
        quickSpeechRecognizer = null
        mainHandler.post {
            try { sr?.stopListening() } catch (_: Exception) {}
            try { sr?.cancel() } catch (_: Exception) {}
            try { sr?.destroy() } catch (_: Exception) {}
        }
    }

    private fun openSuzyMainActivity() {
        try {
            val i = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            startActivity(i)
        } catch (_: Exception) {
        }
    }

    private fun refreshVisualState() {
        updateNotificationText()
        bubbleView?.invalidate()
        if (!isPanelExpanded) return

        val stateBadge = when {
            isQuickListening -> "VOICE CMD"
            FloatingOrbBridge.isSpeaking -> "SPEAKING"
            FloatingOrbBridge.isCallActive && FloatingOrbBridge.isMuted -> "MUTED"
            FloatingOrbBridge.isCallActive -> "LIVE LISTENING"
            else -> "ALWAYS ALIVE"
        }
        panelTitleView?.text = "${FloatingOrbBridge.personaName.uppercase()} • $stateBadge"
        if (!isQuickListening) {
            panelStatusView?.text = FloatingOrbBridge.liveCaption.ifBlank { FloatingOrbBridge.statusText }
        }
        panelCallBtn?.apply {
            text = if (FloatingOrbBridge.isCallActive) "END CALL" else "LIVE CALL"
            (background as? GradientDrawable)?.setColor(
                if (FloatingOrbBridge.isCallActive) Color.rgb(220, 38, 38) else Color.rgb(168, 85, 247)
            )
        }
        panelMicBtn?.text = when {
            FloatingOrbBridge.isCallActive && FloatingOrbBridge.isMuted -> "UNMUTE"
            FloatingOrbBridge.isCallActive -> "MUTE"
            isQuickListening -> "STOP MIC"
            else -> "VOICE CMD"
        }
    }

    private fun removePanel() {
        isPanelExpanded = false
        try {
            panelView?.let { windowManager?.removeView(it) }
        } catch (_: Exception) {
        }
        panelView = null
        panelParams = null
        panelTitleView = null
        panelStatusView = null
        panelCallBtn = null
        panelMicBtn = null
    }

    private fun removeBubble() {
        try {
            bubbleView?.stopAnim()
            bubbleView?.let { windowManager?.removeView(it) }
        } catch (_: Exception) {
        }
        bubbleView = null
        bubbleParams = null
        FloatingOrbBridge.markBubbleVisible(false)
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
        FloatingOrbBridge.onStateUpdatedListener = null
        stopQuickVoiceRecognizer()
        removePanel()
        removeBubble()
        releaseWakeLock()
        FloatingOrbBridge.markServiceRunning(false)
        super.onDestroy()
    }

    private class MiniOrbBubbleView(context: Context) : View(context) {
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
        private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        private var angle = 0f
        private val animator = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = 3200L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                angle = it.animatedValue as Float
                invalidate()
            }
        }

        init {
            animator.start()
        }

        fun stopAnim() {
            animator.cancel()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val r = (minOf(width, height) / 2f) - 4f
            if (r <= 4f) return

            // Dark translucent glass disc
            bgPaint.color = Color.argb(232, 12, 15, 32)
            canvas.drawCircle(cx, cy, r, bgPaint)

            // Dynamic state ring colors
            val colors = when {
                FloatingOrbBridge.isCallActive && FloatingOrbBridge.isMuted -> intArrayOf(
                    Color.rgb(239, 68, 68), Color.rgb(248, 113, 113), Color.rgb(239, 68, 68)
                )
                FloatingOrbBridge.isSpeaking -> intArrayOf(
                    Color.rgb(236, 72, 153), Color.rgb(168, 85, 247), Color.rgb(34, 211, 238), Color.rgb(236, 72, 153)
                )
                FloatingOrbBridge.isCallActive -> intArrayOf(
                    Color.rgb(52, 211, 153), Color.rgb(34, 211, 238), Color.rgb(52, 211, 153)
                )
                else -> intArrayOf(
                    Color.rgb(168, 85, 247), Color.rgb(34, 211, 238), Color.rgb(236, 72, 153), Color.rgb(168, 85, 247)
                )
            }

            canvas.save()
            canvas.rotate(angle, cx, cy)
            ringPaint.strokeWidth = resources.displayMetrics.density * 3.2f
            ringPaint.shader = SweepGradient(cx, cy, colors, null)
            canvas.drawCircle(cx, cy, r - ringPaint.strokeWidth / 2f, ringPaint)
            canvas.restore()

            // Glowing inner orb core
            corePaint.shader = LinearGradient(
                cx - r * 0.4f, cy - r * 0.4f, cx + r * 0.4f, cy + r * 0.4f,
                colors[0], colors[1], Shader.TileMode.CLAMP
            )
            corePaint.alpha = 110
            canvas.drawCircle(cx, cy, r * 0.62f, corePaint)

            // Initial letter or LIVE badge
            textPaint.textSize = r * 0.68f
            val letter = FloatingOrbBridge.personaName.firstOrNull()?.uppercaseChar()?.toString() ?: "S"
            val textY = cy - ((textPaint.descent() + textPaint.ascent()) / 2f)
            canvas.drawText(letter, cx, textY, textPaint)
        }
    }
}
