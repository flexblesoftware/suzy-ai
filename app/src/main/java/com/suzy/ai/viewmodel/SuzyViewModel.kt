package com.suzy.ai.viewmodel

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.StatFs
import android.os.Environment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.suzy.ai.audio.AudioBlockReason
import com.suzy.ai.audio.AudioEngine
import com.suzy.ai.audio.EchoGuardHelper
import android.os.SystemClock
import com.suzy.ai.audio.ExternalMicCoexistenceGuard
import com.suzy.ai.brain.JarvisMacroEngine
import com.suzy.ai.brain.AgentStepTrace
import com.suzy.ai.brain.OmniCommandRouter
import com.suzy.ai.brain.PendingConfirmationRequest
import com.suzy.ai.brain.SuzyAgentEngine
import com.suzy.ai.brain.SuzyEmotionEngine
import com.suzy.ai.brain.SuzyPersonalityEngine
import com.suzy.ai.brain.UserEmotion
import com.suzy.ai.network.WebSearchClient
import com.suzy.ai.util.LocationHelper
import com.suzy.ai.data.AutomationRuleItem
import com.suzy.ai.data.ChatMessageItem
import com.suzy.ai.data.FavouriteContactItem
import com.suzy.ai.data.FinanceEntryItem
import com.suzy.ai.data.HabitEntryItem
import com.suzy.ai.data.MemoryItem
import com.suzy.ai.data.MoodOption
import com.suzy.ai.data.NoteVaultItem
import com.suzy.ai.data.OmniVaultRepository
import com.suzy.ai.data.PersonaProfile
import com.suzy.ai.data.PlannerTaskItem
import com.suzy.ai.data.SavedTranscript
import com.suzy.ai.data.SecurityAuditItem
import com.suzy.ai.data.SettingsRepository
import com.suzy.ai.data.SuzyCatalog
import com.suzy.ai.data.SuzySettings
import com.suzy.ai.network.OpenAiCompatChatClient
import com.suzy.ai.network.GeminiLiveClient
import com.suzy.ai.service.AnnouncedEventRecord
import com.suzy.ai.service.AnnouncerStateBridge
import com.suzy.ai.service.CallAnnouncerService
import com.suzy.ai.service.CallServiceBridge
import com.suzy.ai.service.FloatingOrbBridge
import com.suzy.ai.service.FloatingOrbOverlayService
import com.suzy.ai.service.ScreenCaptureBridge
import com.suzy.ai.service.ScreenCaptureService
import com.suzy.ai.service.ScreenVisionBridge
import com.suzy.ai.service.ScreenVisionOverlayService
import com.suzy.ai.service.SuzyAccessibilityService
import com.suzy.ai.tools.SuzyTools
import com.suzy.ai.util.AppPermissionsStatus
import com.suzy.ai.util.PermissionHelper
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.sqrt

enum class SuzyState {
    IDLE,
    CONNECTING,
    RECONNECTING,
    LISTENING,
    THINKING,
    SPEAKING,
    ERROR
}

data class SuzyUiState(
    val state: SuzyState = SuzyState.IDLE,
    val statusText: String = "Say \"Hey Suzy\" or Tap Start Call",
    val liveCaption: String = "",
    val userLiveTranscript: String = "",
    val lastCaption: String = "",
    val amplitude: Float = 0f,
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = true,
    val isFlashlightOn: Boolean = false,
    val callDurationSec: Long = 0L,
    val batteryPercent: Int = 0,
    val isCharging: Boolean = false,
    val pingMs: Int? = null,
    val isPinging: Boolean = false,
    val timerRemainingSec: Long = 0L,
    val isTimerRunning: Boolean = false,
    val isGuardRunning: Boolean = false,
    val isWakeWordListening: Boolean = false,
    val audioBlockReason: AudioBlockReason = AudioBlockReason.NONE,
    val lastAnnouncedEvent: AnnouncedEventRecord? = null,
    val permissions: AppPermissionsStatus = AppPermissionsStatus(),
    val toolFeedback: String = "",
    val isChatSending: Boolean = false,
    val streamingChatText: String = "",
    val lastAgentTrace: List<AgentStepTrace> = emptyList(),
    val pendingConfirmation: PendingConfirmationRequest? = null,
    val isAgentWorkflowActive: Boolean = false,
    val isScreenVisionActive: Boolean = false,
    val isCameraVisionActive: Boolean = false,
    val isRealMediaProjectionActive: Boolean = false,
    val latestScreenSummary: String = "",
    val pendingNavigationRoute: String? = null,
    val isExternalMicYielded: Boolean = false,
    val externalMicReason: String = "",
    val detectedEmotion: UserEmotion = UserEmotion.NEUTRAL,
    val emotionHintLabel: String = "",
    val reconnectAttempt: Int = 0,
    val audioRouteLabel: String = "Speaker",
    val isEchoShieldActive: Boolean = true,
    val isUserVoiceDetected: Boolean = false,
    val micSourceLabel: String = "HD Voice",
    val isFloatingOrbActive: Boolean = false,
    val hasOverlayPermission: Boolean = false
)

class SuzyViewModel(application: Application) : AndroidViewModel(application), SensorEventListener {

    private val appContext = application.applicationContext
    private val repo = SettingsRepository(appContext)
    private val omniRepo = OmniVaultRepository(appContext)
    private val audioEngine = AudioEngine(appContext, viewModelScope)
    private val suzyTools = SuzyTools(appContext)
    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    val settings: StateFlow<SuzySettings> = repo.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = SuzySettings()
    )

    val memories: StateFlow<List<MemoryItem>> = repo.memoriesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val customPersonas: StateFlow<List<PersonaProfile>> = repo.customPersonasFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val transcripts: StateFlow<List<SavedTranscript>> = repo.transcriptsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val chatMessages: StateFlow<List<ChatMessageItem>> = omniRepo.chatMessagesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val tasks: StateFlow<List<PlannerTaskItem>> = omniRepo.tasksFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val financeEntries: StateFlow<List<FinanceEntryItem>> = omniRepo.financeFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val habits: StateFlow<List<HabitEntryItem>> = omniRepo.habitsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val notes: StateFlow<List<NoteVaultItem>> = omniRepo.notesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val rules: StateFlow<List<AutomationRuleItem>> = omniRepo.rulesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val securityLogs: StateFlow<List<SecurityAuditItem>> = omniRepo.securityAuditFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val parkingNote: StateFlow<String> = omniRepo.parkingNoteFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = ""
    )

    val favouriteContacts: StateFlow<List<FavouriteContactItem>> = omniRepo.favouriteContactsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val medicalId: StateFlow<String> = omniRepo.medicalIdFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = ""
    )

    @Volatile
    private var isRecordingVoiceprint: Boolean = false
    @Volatile
    private var isChatDictating: Boolean = false
    @Volatile
    private var isUserManuallyMuted: Boolean = false
    @Volatile
    private var isAppInForeground: Boolean = true

    fun hasMicrophonePermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }
    private var lastUiAmpUpdateMs: Long = 0L

    private val externalMicGuard = ExternalMicCoexistenceGuard(appContext, viewModelScope) { yielded, reason ->
        _uiState.update { it.copy(isExternalMicYielded = yielded, externalMicReason = reason) }
        if (yielded) {
            if (!isSessionActive() && !isRecordingVoiceprint) {
                CallAnnouncerService.stopGuard(appContext)
                _uiState.update { it.copy(isWakeWordListening = false, statusText = reason) }
            }
        } else {
            // ONLY resume wake-word mic when Suzy is in foreground, permission is granted, and no other mic flow is active
            if (hasMicrophonePermission() && settings.value.backgroundGuardEnabled && settings.value.wakeWordEnabled && isAppInForeground && !isRecordingVoiceprint && !isChatDictating && !isSessionActive()) {
                CallAnnouncerService.startGuard(appContext)
                refreshGuardAndPermissions()
                _uiState.update {
                    if (!isSessionActive()) it.copy(statusText = "Say \"${settings.value.customWakePhrase}\" or Tap Start Call") else it
                }
            }
        }
    }

    private val _uiState = MutableStateFlow(SuzyUiState())
    val uiState: StateFlow<SuzyUiState> = _uiState.asStateFlow()

    @Volatile
    private var sessionGeneration: Long = 0L

    @Volatile
    private var liveClient: GeminiLiveClient? = null

    @Volatile
    private var pendingWakeGreetingPrompt: String? = null

    private var timerJob: Job? = null
    private var countdownJob: Job? = null
    private var speechCommandJob: Job? = null
    private var chatRequestJob: Job? = null
    private var agentWorkflowJob: Job? = null
    private var liveScreenVisionJob: Job? = null
    private var reconnectJob: Job? = null
    private var thinkingWatchdogJob: Job? = null
    private var turnDrainJob: Job? = null
    @Volatile private var awaitingAiReplyForTurn: Boolean = false
    @Volatile private var receivedAudioInCurrentTurn: Boolean = false
    @Volatile private var suppressedDuplicateTurnActive: Boolean = false
    @Volatile private var toolCalledInCurrentTurn: Boolean = false
    @Volatile private var lastAiSpokenOutput: String = ""
    @Volatile private var lastAiPlaybackFinishedAtMs: Long = 0L
    @Volatile private var lastNameMentionedAtMs: Long = 0L
    @Volatile private var latestCameraFrameB64: String? = null
    @Volatile private var lastVideoFrameHash: Int = 0
    @Volatile private var lastVideoFrameSentAtMs: Long = 0L
    @Volatile private var lastStartSessionMs: Long = 0L
    @Volatile private var reconnectAttempts: Int = 0
    @Volatile private var lastAvgVoiceEnergy: Float = 0f
    @Volatile private var currentEmotionSignal = SuzyEmotionEngine.buildSignal(UserEmotion.NEUTRAL)
    private var sessionStartMillis: Long = 0L
    private val sessionTurnLines = mutableListOf<String>()
    private val userSpeechBuffer = StringBuilder()
    private var lastExecutedVoiceUtterance: String = ""
    private var lastShakeTimestampMs: Long = 0L
    private var wasFaceDown: Boolean = false

    init {
        CallServiceBridge.onToggleMuteRequested = { toggleMute() }
        ScreenCaptureBridge.onFreshScreenFrame = { jpegB64 ->
            if (_uiState.value.state == SuzyState.LISTENING && !audioEngine.isEchoGateActive() && _uiState.value.isScreenVisionActive && !_uiState.value.isCameraVisionActive) {
                sendVideoFrameThrottled(jpegB64)
            }
        }
        ScreenCaptureBridge.onScreenShareStoppedBySystem = {
            liveScreenVisionJob?.cancel()
            liveScreenVisionJob = null
            ScreenVisionOverlayService.stopOverlay(appContext)
            _uiState.update {
                it.copy(
                    isScreenVisionActive = false,
                    isRealMediaProjectionActive = false,
                    toolFeedback = "Screen Share stopped"
                )
            }
        }
        CallServiceBridge.onStopCallRequested = { stopSession() }

        FloatingOrbBridge.onToggleLiveCallRequested = {
            if (isSessionActive()) stopSession() else startSession()
        }
        FloatingOrbBridge.onToggleMuteRequested = { toggleMute() }
        FloatingOrbBridge.onQuickVoiceCommandReceived = { spoken ->
            executeOmniCommand(spoken, speakResponse = !isSessionActive())
        }

        viewModelScope.launch {
            uiState.collect { st ->
                FloatingOrbBridge.updateLiveStatus(
                    persona = settings.value.activePersonaName,
                    status = st.statusText,
                    caption = st.liveCaption.ifBlank { st.lastCaption },
                    callActive = st.state == SuzyState.CONNECTING || st.state == SuzyState.RECONNECTING ||
                        st.state == SuzyState.LISTENING || st.state == SuzyState.THINKING || st.state == SuzyState.SPEAKING,
                    muted = st.isMuted,
                    speaking = st.state == SuzyState.SPEAKING,
                    listening = st.state == SuzyState.LISTENING
                )
            }
        }

        AnnouncerStateBridge.onAudioShieldStateChanged = { reason ->
            _uiState.update {
                it.copy(
                    audioBlockReason = reason,
                    isWakeWordListening = AnnouncerStateBridge.isWakeWordListening
                )
            }
        }

        AnnouncerStateBridge.onPhoneCallIncomingDuringLiveSession = { caller ->
            if (isSessionActive() && !_uiState.value.isMuted) {
                audioEngine.isMuted = true
                _uiState.update { it.copy(isMuted = true, statusText = "Incoming phone call: $caller (Mic paused)") }
            }
            refreshGuardAndPermissions()
        }

        AnnouncerStateBridge.onPhoneCallOffhookSuspendLiveSession = {
            if (isSessionActive()) {
                stopSessionInternal(statusOverride = "Paused during phone call (Privacy Shield)")
            }
            refreshGuardAndPermissions()
        }

        AnnouncerStateBridge.onInjectPromptIntoActiveLiveSession = { prompt ->
            val client = liveClient
            if (isSessionActive() && client != null && AnnouncerStateBridge.audioBlockReason != AudioBlockReason.PHONE_CALL_ACTIVE) {
                armTurnForAiReply()
                audioEngine.flushPlayback()
                client.sendReactionPrompt(prompt)
                refreshGuardAndPermissions()
                true
            } else {
                false
            }
        }

        AnnouncerStateBridge.onWakeWordDetected = { trailingQuery ->
            if (!isSessionActive() && AnnouncerStateBridge.audioBlockReason == AudioBlockReason.NONE) {
                val activeName = settings.value.activePersonaName
                if (trailingQuery.isNotBlank()) {
                    executeOmniCommand(trailingQuery, speakResponse = false)
                }
                val wakePrompt = if (trailingQuery.isNotBlank()) {
                    "User ne abhi wake word bol kar tumhe bulaya aur kaha: '$trailingQuery'. Apne natural Hinglish style mein turant jawab do!"
                } else {
                    "User ne abhi '${settings.value.customWakePhrase}' bol kar tumhe awaz di hai! Pyaar se turant 1 chhoti cute line mein bolo 'Haan bolo ${settings.value.ownerNickname}, main sun rahi hoon!'"
                }
                startSession(initialWakePrompt = wakePrompt)
            }
            refreshGuardAndPermissions()
        }

        externalMicGuard.enabled = settings.value.externalMicCoexistenceEnabled
        externalMicGuard.start()
        registerHardwareSensors()
        refreshDeviceTelemetry()
        refreshGuardAndPermissions()
    }

    private fun registerHardwareSensors() {
        try {
            sensorManager?.getDefaultSensor(Sensor.TYPE_PROXIMITY)?.let { prox ->
                sensorManager.registerListener(this, prox, SensorManager.SENSOR_DELAY_NORMAL)
            }
            sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { acc ->
                sensorManager.registerListener(this, acc, SensorManager.SENSOR_DELAY_UI)
            }
        } catch (_: Exception) {
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        val ev = event ?: return
        val s = settings.value

        if (ev.sensor.type == Sensor.TYPE_PROXIMITY && s.proximityEarRoutingEnabled && isSessionActive()) {
            val distance = ev.values[0]
            val nearEar = distance < ev.sensor.maximumRange && distance < 4f
            if (nearEar && _uiState.value.isSpeakerOn) {
                audioEngine.setSpeakerphone(false)
                _uiState.update { it.copy(isSpeakerOn = false) }
            } else if (!nearEar && !_uiState.value.isSpeakerOn) {
                audioEngine.setSpeakerphone(true)
                _uiState.update { it.copy(isSpeakerOn = true) }
            }
        } else if (ev.sensor.type == Sensor.TYPE_ACCELEROMETER) {
            val x = ev.values[0]
            val y = ev.values[1]
            val z = ev.values[2]

            // Flip face-down to mute during active call
            if (s.flipToMuteEnabled && isSessionActive()) {
                val isFaceDownNow = z < -8.2f
                if (isFaceDownNow && !wasFaceDown && !_uiState.value.isMuted) {
                    toggleMute()
                }
                wasFaceDown = isFaceDownNow
            }

            // Double-shake to toggle live call
            if (s.shakeToCallEnabled) {
                val gForce = sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH
                val now = System.currentTimeMillis()
                if (gForce > 2.65f && (now - lastShakeTimestampMs) > 2200L) {
                    lastShakeTimestampMs = now
                    if (isSessionActive()) stopSession() else startSession()
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    fun consumeNavigationRoute() {
        _uiState.update { it.copy(pendingNavigationRoute = null) }
    }

    fun onScreenSharePermissionResult(resultCode: Int, data: android.content.Intent?) {
        if (resultCode == android.app.Activity.RESULT_OK && data != null) {
            ScreenCaptureService.startCapture(appContext, resultCode, data)
            ScreenVisionOverlayService.startOverlay(appContext)
            _uiState.update {
                it.copy(
                    isScreenVisionActive = true,
                    isRealMediaProjectionActive = true,
                    toolFeedback = if (isSessionActive()) "Live Screen Share ON • Gemini sees your screen!" else "Screen Share ON • Tap START CALL to talk live"
                )
            }
            if (isSessionActive()) {
                startLiveCallScreenVisionLoop()
            }
        } else {
            if (SuzyAccessibilityService.isConnected()) {
                toggleScreenVision(true)
            } else {
                _uiState.update { it.copy(toolFeedback = "Screen Share permission cancelled") }
            }
        }
    }

    fun stopRealScreenShare() {
        liveScreenVisionJob?.cancel()
        liveScreenVisionJob = null
        ScreenCaptureService.stopCapture(appContext)
        ScreenVisionOverlayService.stopOverlay(appContext)
        _uiState.update {
            it.copy(
                isScreenVisionActive = false,
                isRealMediaProjectionActive = false,
                toolFeedback = "Screen Vision OFF"
            )
        }
    }

    fun toggleScreenVision(enable: Boolean? = null) {
        val target = enable ?: !_uiState.value.isScreenVisionActive
        if (!target) {
            stopRealScreenShare()
            return
        }
        _uiState.update { it.copy(isScreenVisionActive = true) }
        ScreenVisionOverlayService.startOverlay(appContext)
        val dump = SuzyAccessibilityService.dumpVisibleScreenContext()
        _uiState.update {
            it.copy(
                latestScreenSummary = dump,
                toolFeedback = "Screen Vision ON • 4-Sided Neon Glow Active"
            )
        }
        if (isSessionActive()) {
            startLiveCallScreenVisionLoop()
        }
    }

    fun onCameraVisionActiveChanged(active: Boolean) {
        _uiState.update {
            it.copy(
                isCameraVisionActive = active,
                toolFeedback = if (active) {
                    if (isSessionActive()) "Live Camera ON • Streaming to ${settings.value.activePersonaName}" else "Camera ON • Tap START LIVE CALL"
                } else {
                    "Live Camera OFF"
                }
            )
        }
        if (!active) {
            latestCameraFrameB64 = null
        }
    }

    private fun sendVideoFrameThrottled(jpegBase64: String, force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        val h = jpegBase64.hashCode()
        if (!force && (now - lastVideoFrameSentAtMs < 1150L || h == lastVideoFrameHash)) return
        lastVideoFrameHash = h
        lastVideoFrameSentAtMs = now
        liveClient?.sendImageFrame(jpegBase64)
    }

    fun onCameraFrameCaptured(jpegBase64: String) {
        latestCameraFrameB64 = jpegBase64
        if (_uiState.value.state == SuzyState.LISTENING && !audioEngine.isEchoGateActive() && _uiState.value.isCameraVisionActive) {
            sendVideoFrameThrottled(jpegBase64)
        }
    }

    fun askAboutCameraFrameNow(jpegBase64: String) {
        latestCameraFrameB64 = jpegBase64
        if (isSessionActive()) {
            armTurnForAiReply()
            audioEngine.flushPlayback()
            liveClient?.sendImageWithPrompt(
                jpegBase64 = jpegBase64,
                prompt = "Look carefully at what my live camera is showing right now and tell me clearly and naturally in Hinglish what you see!"
            )
        } else {
            sendChatMessage(
                text = "Mere camera mein jo dikh raha hai use dhyaan se dekho aur batao kya hai.",
                imageBase64 = jpegBase64,
                attachmentLabel = "Live Camera Frame"
            )
            _uiState.update { it.copy(pendingNavigationRoute = "tab_chat") }
        }
    }

    fun analyzeCurrentScreenNow(askInChat: Boolean = true) {
        if (!_uiState.value.isScreenVisionActive) {
            toggleScreenVision(true)
        }
        viewModelScope.launch {
            val screenDump = SuzyAccessibilityService.dumpVisibleScreenContext()
            val jpegB64 = ScreenCaptureBridge.latestScreenJpegBase64
                ?: SuzyAccessibilityService.captureScreenJpegBase64()
            _uiState.update { it.copy(latestScreenSummary = screenDump) }
            if (isSessionActive()) {
                armTurnForAiReply()
                audioEngine.flushPlayback()
                if (!jpegB64.isNullOrBlank()) {
                    liveClient?.sendImageWithPrompt(
                        jpegBase64 = jpegB64,
                        prompt = "Look directly at my mobile screen right now and answer quickly & naturally in Hinglish about what is shown on the screen!"
                    )
                } else {
                    liveClient?.sendReactionPrompt(
                        "User ne abhi apni screen dekhne ko kaha hai. Screen par yeh elements dikh rahe hain:\n$screenDump\nTurant screen ko analyze karke clear aur fast jawab do!"
                    )
                }
            } else if (askInChat) {
                sendChatMessage(
                    text = "Meri mobile screen par abhi kya dikh raha hai? Dhyaan se dekhkar batao.\n$screenDump",
                    imageBase64 = jpegB64,
                    attachmentLabel = if (jpegB64 != null) "Live Screen Capture" else "Live Screen UI Context"
                )
            }
        }
    }

    private fun startLiveCallScreenVisionLoop() {
        liveScreenVisionJob?.cancel()
        liveScreenVisionJob = viewModelScope.launch {
            while (isActive && _uiState.value.isScreenVisionActive && isSessionActive()) {
                if (!_uiState.value.isCameraVisionActive && _uiState.value.state == SuzyState.LISTENING && !audioEngine.isEchoGateActive()) {
                    val mpFrame = ScreenCaptureBridge.latestScreenJpegBase64
                    if (ScreenCaptureBridge.isScreenSharing.value && !mpFrame.isNullOrBlank()) {
                        val ageMs = SystemClock.elapsedRealtime() - ScreenCaptureBridge.lastFrameTimestampMs
                        if (ageMs >= 1300L) {
                            sendVideoFrameThrottled(mpFrame)
                        }
                    } else {
                        val jpegB64 = SuzyAccessibilityService.captureScreenJpegBase64()
                        if (!jpegB64.isNullOrBlank()) {
                            sendVideoFrameThrottled(jpegB64)
                        }
                    }
                }
                delay(1250L)
            }
        }
    }

    fun approvePendingConfirmation() {
        val pending = _uiState.value.pendingConfirmation ?: return
        _uiState.update { it.copy(pendingConfirmation = null) }
        executeOmniCommand(pending.rawCommandToExecute, speakResponse = true, bypassConfirmation = true)
    }

    fun dismissPendingConfirmation() {
        val pending = _uiState.value.pendingConfirmation ?: return
        _uiState.update {
            it.copy(
                pendingConfirmation = null,
                toolFeedback = "Cancelled: ${pending.title}"
            )
        }
    }

    fun cancelActiveAgentWorkflow() {
        agentWorkflowJob?.cancel()
        agentWorkflowJob = null
        _uiState.update {
            it.copy(
                isAgentWorkflowActive = false,
                toolFeedback = "Agent workflow cancelled by user"
            )
        }
    }

    fun executeOmniCommand(
        rawCommand: String,
        speakResponse: Boolean = true,
        bypassConfirmation: Boolean = false
    ): String {
        val trimmedLower = rawCommand.trim().lowercase(Locale.US)
        val existingPending = _uiState.value.pendingConfirmation
        if (existingPending != null && !bypassConfirmation) {
            if (trimmedLower in setOf("confirm", "haan", "yes", "approve", "ok", "haan confirm karo", "confirm karo", "delete karo")) {
                approvePendingConfirmation()
                return "Confirmed: ${existingPending.title}"
            }
            if (trimmedLower in setOf("cancel", "nahi", "no", "stop", "cancel karo", "mat karo")) {
                dismissPendingConfirmation()
                return "Cancelled: ${existingPending.title}"
            }
        }

        val (macroTitle, steps) = JarvisMacroEngine.expandToExecutableSteps(rawCommand, rules.value)
        if (steps.isEmpty()) return ""

        val previewLabel = if (macroTitle != null) {
            "Jarvis Protocol: $macroTitle (${steps.size} actions)"
        } else if (steps.size > 1) {
            "Jarvis Multi-Command (${steps.size} actions)"
        } else {
            steps.first()
        }

        agentWorkflowJob?.cancel()
        agentWorkflowJob = viewModelScope.launch {
            _uiState.update { it.copy(isAgentWorkflowActive = steps.size > 1) }
            var workingSettings = settings.value
            var settingsModified = false
            var triggerBrief = false
            var navRoute: String? = null
            val completedSummaries = mutableListOf<String>()

            steps.forEachIndexed { idx, step ->
                if (steps.size > 1) {
                    _uiState.update {
                        it.copy(toolFeedback = "Agent Step ${idx + 1}/${steps.size}: $step")
                    }
                }

                val outcome = OmniCommandRouter.processCommandChain(
                    context = appContext,
                    rawInput = step,
                    currentSettings = workingSettings,
                    isOwnerVerified = !workingSettings.ownerModeStrict || workingSettings.ownerVoiceEnrolled,
                    tools = suzyTools,
                    bypassConfirmation = bypassConfirmation
                )

                if (outcome.handled) {
                    completedSummaries.add(outcome.summary)

                    outcome.securityBlockedReason?.let { reason ->
                        omniRepo.logSecurityEvent(step, "BLOCKED", reason)
                    }

                    outcome.updatedSettings?.let { newSet ->
                        workingSettings = newSet
                        settingsModified = true
                    }

                    outcome.addMemoryPair?.let { (cat, fact) ->
                        repo.addMemory(cat, fact, pinned = true)
                    }

                    outcome.addTaskTitle?.let { title ->
                        omniRepo.addTask(title)
                    }

                    outcome.addFinanceEntry?.let { (kind, title, amt) ->
                        omniRepo.addFinanceEntry(kind, title, title, amt)
                    }

                    outcome.addShoppingItem?.let { item ->
                        omniRepo.addNoteItem("SHOPPING", item, "Added by command")
                    }

                    outcome.saveParkingText?.let { spot ->
                        omniRepo.saveParkingSpot(spot)
                    }

                    outcome.startTimerMinutes?.let { mins ->
                        startCountdownTimer(mins)
                    }

                    outcome.toggleTorch?.let { _ ->
                        _uiState.update { it.copy(isFlashlightOn = suzyTools.isTorchOn) }
                    }

                    if (outcome.triggerStealthLock && isSessionActive()) {
                        stopSessionInternal("Stealth Panic Lock Active")
                    }

                    outcome.toggleScreenVision?.let { vEnable ->
                        toggleScreenVision(vEnable)
                    }

                    if (outcome.analyzeScreenNow) {
                        val dump = SuzyAccessibilityService.dumpVisibleScreenContext()
                        _uiState.update { it.copy(latestScreenSummary = dump) }
                        if (isSessionActive()) {
                            val jpeg = SuzyAccessibilityService.captureScreenJpegBase64()
                            if (!jpeg.isNullOrBlank()) liveClient?.sendImageFrame(jpeg)
                        }
                    }

                    if (outcome.triggerBossBriefing) {
                        triggerBrief = true
                    }

                    outcome.navigateToRoute?.let { navRoute = it }

                    outcome.pendingConfirmation?.let { req ->
                        _uiState.update {
                            it.copy(
                                pendingConfirmation = req,
                                toolFeedback = outcome.summary,
                                isAgentWorkflowActive = false
                            )
                        }
                        if (speakResponse) {
                            speakTextInGeminiVoice(req.description)
                        }
                        return@launch
                    }

                    outcome.installAndOpenAppName?.let { targetApp ->
                        _uiState.update { it.copy(isAgentWorkflowActive = true) }
                        val installResult = suzyTools.installWaitAndOpenApp(targetApp) { progressMsg ->
                            _uiState.update { it.copy(toolFeedback = progressMsg) }
                        }
                        completedSummaries.removeLastOrNull()
                        completedSummaries.add(installResult)
                    }

                    // Give Android Quick Settings / Accessibility breathing room between UI toggles
                    if (idx < steps.lastIndex && JarvisMacroEngine.requiresAccessibilityCooldown(step)) {
                        delay(1650L)
                    } else if (idx < steps.lastIndex && steps.size > 1) {
                        delay(420L)
                    }
                }
            }

            if (settingsModified) {
                repo.saveSettings(workingSettings)
                hotReloadIfActive(workingSettings)
            }

            val finalSummary = if (completedSummaries.isEmpty()) "" else {
                val prefix = if (macroTitle != null) "$macroTitle: " else ""
                prefix + completedSummaries.joinToString(" • ")
            }

            _uiState.update { it.copy(isAgentWorkflowActive = false) }
            if (finalSummary.isNotBlank()) {
                _uiState.update {
                    it.copy(
                        toolFeedback = finalSummary,
                        pendingNavigationRoute = navRoute ?: it.pendingNavigationRoute
                    )
                }
                refreshDeviceTelemetry()

                if (triggerBrief) {
                    val brief = buildLiveBossBriefingText()
                    _uiState.update { it.copy(toolFeedback = brief) }
                    if (speakResponse) speakTextInGeminiVoice(brief)
                } else if (speakResponse) {
                    speakTextInGeminiVoice("Done ${workingSettings.ownerNickname}! $finalSummary")
                }
            }
        }
        return previewLabel
    }

    private fun buildLiveBossBriefingText(): String {
        val s = settings.value
        val bat = suzyTools.getBatteryTelemetry()
        val pendingTasks = tasks.value.count { !it.completed }
        val totalExpense = financeEntries.value.filter { it.kind == "EXPENSE" }.sumOf { it.amountInr }.toInt()
        val stat = StatFs(Environment.getDataDirectory().path)
        val freeGb = String.format(Locale.US, "%.1f", stat.availableBytes / (1024.0 * 1024.0 * 1024.0))
        return "Good day ${s.ownerNickname}! Battery ${bat.percent}% hai, $pendingTasks tasks pending hain, aaj ka expense ₹$totalExpense hai, aur phone mein $freeGb GB storage khaali hai."
    }

    fun sendChatMessage(text: String, imageBase64: String? = null, attachmentLabel: String = "") {
        val cleanText = text.trim()
        if (cleanText.isBlank() && imageBase64 == null) return

        val currentSet = settings.value
        val executedSummary = executeOmniCommand(cleanText, speakResponse = false)

        chatRequestJob?.cancel()
        chatRequestJob = viewModelScope.launch {
            omniRepo.appendChatMessage(
                role = "user",
                personaName = currentSet.ownerName,
                text = cleanText,
                attachmentLabel = attachmentLabel,
                commandExecuted = executedSummary
            )
            _uiState.update { it.copy(isChatSending = true, streamingChatText = "") }

            val recentSnippet = chatMessages.value.takeLast(3).joinToString(" ") { it.text }
            val emotionSig = SuzyEmotionEngine.analyzeContext(cleanText, recentSnippet)
            currentEmotionSignal = emotionSig
            _uiState.update { it.copy(detectedEmotion = emotionSig.emotion, emotionHintLabel = if (emotionSig.emotion == UserEmotion.NEUTRAL) "" else emotionSig.emotion.displayLabel) }
            val enriched = buildEnrichedSettings(currentSet, isLiveVoiceCall = false)
            val agentOutcome = SuzyAgentEngine.runAutonomousAgentTurn(
                context = appContext,
                settings = currentSet,
                systemInstruction = enriched.systemPrompt,
                history = chatMessages.value,
                userMessage = cleanText,
                imageBase64 = imageBase64,
                preExecutedCommandSummary = executedSummary,
                tools = suzyTools,
                onExecuteDeviceCommand = { cmd -> executeOmniCommand(cmd, speakResponse = false) },
                onSaveMemory = { cat, fact -> viewModelScope.launch { repo.addMemory(cat, fact, pinned = false) } },
                onToken = { tok ->
                    _uiState.update { cur -> cur.copy(streamingChatText = cur.streamingChatText + tok) }
                }
            )

            val traceSummary = agentOutcome.traces.joinToString(" • ") { "${it.toolName} (${it.status})" }
            _uiState.update {
                it.copy(
                    isChatSending = false,
                    streamingChatText = "",
                    lastAgentTrace = agentOutcome.traces
                )
            }

            if (agentOutcome.errorMessage == null && agentOutcome.finalReply.isNotBlank()) {
                omniRepo.appendChatMessage(
                    role = "model",
                    personaName = currentSet.activePersonaName,
                    text = agentOutcome.finalReply,
                    commandExecuted = traceSummary.ifBlank { executedSummary }
                )
            } else {
                val fallback = if (traceSummary.isNotBlank()) {
                    "Done ${currentSet.ownerNickname}! Executed: $traceSummary"
                } else {
                    "Chat provider setup needed: ${agentOutcome.errorMessage ?: "Please add your Groq or OpenRouter key in Settings > 1. Chat AI Providers Studio."}"
                }
                omniRepo.appendChatMessage(
                    role = "model",
                    personaName = currentSet.activePersonaName,
                    text = fallback,
                    commandExecuted = traceSummary
                )
            }
        }
    }

    private fun armTurnForAiReply() {
        awaitingAiReplyForTurn = true
        receivedAudioInCurrentTurn = false
        suppressedDuplicateTurnActive = false
        toolCalledInCurrentTurn = false
    }

    fun speakTextInGeminiVoice(textToSpeak: String) {
        if (isSessionActive()) return
        val personaName = settings.value.activePersonaName
        CallAnnouncerService.triggerGeminiVoiceAlert(
            context = appContext,
            category = "GEMINI VOICE",
            title = personaName,
            prompt = "Tum $personaName ho. Yeh message apne natural Hinglish persona andaaz mein padh kar sunao: \"$textToSpeak\""
        )
    }


    fun stopChatGeneration() {
        chatRequestJob?.cancel()
        chatRequestJob = null
        val partial = _uiState.value.streamingChatText.trim()
        _uiState.update { it.copy(isChatSending = false, streamingChatText = "") }
        if (partial.isNotBlank()) {
            viewModelScope.launch {
                omniRepo.appendChatMessage(
                    role = "model",
                    personaName = settings.value.activePersonaName,
                    text = "$partial [stopped]"
                )
            }
        }
    }

    fun regenerateLastChatReply() {
        val lastUser = chatMessages.value.lastOrNull { it.role == "user" } ?: return
        sendChatMessage(lastUser.text, null, "")
    }

    fun clearChatHistory() {
        viewModelScope.launch { omniRepo.clearChatHistory() }
    }

    fun clearCallTranscripts() {
        viewModelScope.launch { repo.clearTranscripts() }
    }

    fun addPlannerTask(title: String) {
        viewModelScope.launch { omniRepo.addTask(title) }
    }

    fun togglePlannerTask(id: String) {
        viewModelScope.launch { omniRepo.toggleTask(id) }
    }

    fun addFinanceEntry(kind: String, title: String, personOrCat: String, amount: Double) {
        viewModelScope.launch { omniRepo.addFinanceEntry(kind, title, personOrCat, amount) }
    }

    fun toggleFinanceSettled(id: String) {
        viewModelScope.launch { omniRepo.toggleFinanceSettled(id) }
    }

    fun toggleHabit(id: String) {
        viewModelScope.launch { omniRepo.toggleHabit(id) }
    }

    fun addHabit(name: String) {
        viewModelScope.launch { omniRepo.addHabit(name) }
    }

    fun addNoteItem(kind: String, title: String, body: String) {
        viewModelScope.launch { omniRepo.addNoteItem(kind, title, body) }
    }

    fun toggleNoteChecked(id: String) {
        viewModelScope.launch { omniRepo.toggleNoteChecked(id) }
    }

    fun deleteNoteItem(id: String) {
        viewModelScope.launch { omniRepo.deleteNoteItem(id) }
    }

    fun addAutomationRule(kind: String, trigger: String, summary: String, target: String) {
        viewModelScope.launch { omniRepo.addAutomationRule(kind, trigger, summary, target) }
    }

    fun saveParkingSpot(spot: String) {
        viewModelScope.launch { omniRepo.saveParkingSpot(spot) }
    }

    fun addFavouriteContact(name: String, relation: String, phone: String, isEmergency: Boolean) {
        viewModelScope.launch { omniRepo.addFavouriteContact(name, relation, phone, isEmergency) }
    }

    fun deleteFavouriteContact(id: String) {
        viewModelScope.launch { omniRepo.deleteFavouriteContact(id) }
    }

    fun saveMedicalId(info: String) {
        viewModelScope.launch { omniRepo.saveMedicalId(info) }
    }

    fun prepareMicForVoiceprintRecording(recording: Boolean) {
        isRecordingVoiceprint = recording
        externalMicGuard.isSuzyActivelyRecording = recording || isChatDictating || isSessionActive()
        if (recording) {
            CallAnnouncerService.stopGuard(appContext)
            _uiState.update { it.copy(isWakeWordListening = false) }
        } else if (isAppInForeground && hasMicrophonePermission() && settings.value.backgroundGuardEnabled && settings.value.wakeWordEnabled && !isChatDictating && !externalMicGuard.isYieldedToExternalApp) {
            CallAnnouncerService.startGuard(appContext)
            refreshGuardAndPermissions()
        }
    }

    fun setChatDictationActive(active: Boolean) {
        isChatDictating = active
        externalMicGuard.isSuzyActivelyRecording = active || isRecordingVoiceprint || isSessionActive()
        if (active) {
            // Release ALL Suzy audio focus & background mic listeners BEFORE Android native SpeechRecognizer starts!
            // Never call requestAudioFocus() or play ToneGenerator here — that blocks Google SpeechRecognizer!
            CallAnnouncerService.stopGuard(appContext)
            if (isSessionActive() && !audioEngine.isMuted) {
                audioEngine.isMuted = true
                _uiState.update { it.copy(isMuted = true) }
            }
            audioEngine.abandonAudioFocus()
            _uiState.update { it.copy(isWakeWordListening = false) }
        } else {
            if (isAppInForeground && hasMicrophonePermission() && settings.value.backgroundGuardEnabled && settings.value.wakeWordEnabled && !isRecordingVoiceprint && !isSessionActive() && !externalMicGuard.isYieldedToExternalApp) {
                viewModelScope.launch {
                    delay(350L)
                    if (!isChatDictating && !isSessionActive() && isAppInForeground && hasMicrophonePermission()) {
                        CallAnnouncerService.startGuard(appContext)
                        refreshGuardAndPermissions()
                    }
                }
            }
        }
    }

    fun playMicSound(isMicOn: Boolean) {
        audioEngine.playMicToggleSound(isMicOn)
    }

    fun yieldMicManuallyForExternalAi(seconds: Int = 30) {
        externalMicGuard.triggerManualYield(seconds, "Mic Released for Gemini / Claude (${seconds}s)")
    }

    fun onAppMovedToBackground() {
        isAppInForeground = false
        externalMicGuard.isSuzyInForeground = false
        val s = settings.value
        val canOverlay = FloatingOrbOverlayService.canDrawOverlay(appContext)

        // ALWAYS-ALIVE BACKGROUND ENGINE:
        // Never kill Suzy when user switches to YouTube, WhatsApp, Play Store, or Home!
        if (s.backgroundKeepAliveEnabled || isSessionActive()) {
            val showBubble = s.floatingOrbEnabled && canOverlay
            FloatingOrbOverlayService.startKeepAlive(appContext, showBubbleNow = showBubble)
        }
        // CRITICAL MIC COEXISTENCE FIX:
        // Release background wake-word microphone whenever user leaves Suzy for Gemini, ChatGPT, WhatsApp, etc.
        // Floating Mini-ORB stays 100% alive over other apps for 1-tap voice commands without blocking other apps' mics!
        if (!isSessionActive()) {
            CallAnnouncerService.stopGuard(appContext)
            audioEngine.abandonAudioFocus()
        }
        _uiState.update {
            it.copy(
                hasOverlayPermission = canOverlay,
                isFloatingOrbActive = FloatingOrbBridge.isBubbleVisible.value || (s.floatingOrbEnabled && canOverlay)
            )
        }
    }

    fun onAppReturnedToForeground() {
        isAppInForeground = true
        externalMicGuard.isSuzyInForeground = true
        externalMicGuard.clearYieldNow()
        val s = settings.value
        val canOverlay = FloatingOrbOverlayService.canDrawOverlay(appContext)

        // Keep background keep-alive foreground service ready, hide floating bubble inside Suzy's own screen
        if (s.backgroundKeepAliveEnabled) {
            if (FloatingOrbBridge.isServiceRunning.value) {
                FloatingOrbOverlayService.hideBubbleKeepAlive(appContext)
            } else {
                FloatingOrbOverlayService.startKeepAlive(appContext, showBubbleNow = false)
            }
        }
        if (!isSessionActive() && !isRecordingVoiceprint && !isChatDictating) {
            _uiState.update { it.copy(isExternalMicYielded = false, externalMicReason = "") }
            if (hasMicrophonePermission() && s.backgroundGuardEnabled && s.wakeWordEnabled) {
                CallAnnouncerService.startGuard(appContext)
            } else if (!hasMicrophonePermission()) {
                CallAnnouncerService.stopGuard(appContext)
                _uiState.update { it.copy(isWakeWordListening = false) }
            }
        }
        _uiState.update {
            it.copy(
                hasOverlayPermission = canOverlay,
                isFloatingOrbActive = s.floatingOrbEnabled && canOverlay
            )
        }
    }

    fun toggleFloatingOrbOverlay(forceShowNow: Boolean = false) {
        val canOverlay = FloatingOrbOverlayService.canDrawOverlay(appContext)
        if (!canOverlay) {
            _uiState.update {
                it.copy(
                    hasOverlayPermission = false,
                    isFloatingOrbActive = false,
                    toolFeedback = "Grant 'Display over other apps' permission for Floating ORB"
                )
            }
            return
        }
        val nextEnabled = if (forceShowNow) true else !settings.value.floatingOrbEnabled
        viewModelScope.launch {
            repo.saveSettings(settings.value.copy(floatingOrbEnabled = nextEnabled, backgroundKeepAliveEnabled = true))
        }
        if (nextEnabled) {
            FloatingOrbOverlayService.startKeepAlive(appContext, showBubbleNow = true)
            _uiState.update {
                it.copy(
                    hasOverlayPermission = true,
                    isFloatingOrbActive = true,
                    toolFeedback = "Floating Mini-ORB ON • Always alive over other apps!"
                )
            }
        } else {
            FloatingOrbOverlayService.hideBubbleKeepAlive(appContext)
            _uiState.update {
                it.copy(
                    hasOverlayPermission = true,
                    isFloatingOrbActive = false,
                    toolFeedback = "Floating Mini-ORB hidden (Background service still ready)"
                )
            }
        }
    }

    fun logSecurityEventManual(command: String, status: String, reason: String) {
        viewModelScope.launch {
            omniRepo.logSecurityEvent(command, status, reason)
        }
    }

    fun refreshGuardAndPermissions() {
        val perms = PermissionHelper.checkAll(appContext)
        _uiState.update {
            it.copy(
                permissions = perms,
                isGuardRunning = AnnouncerStateBridge.isGuardRunning,
                isWakeWordListening = AnnouncerStateBridge.isWakeWordListening,
                audioBlockReason = AnnouncerStateBridge.audioBlockReason,
                lastAnnouncedEvent = AnnouncerStateBridge.lastAnnouncement,
                hasOverlayPermission = FloatingOrbOverlayService.canDrawOverlay(appContext),
                isFloatingOrbActive = settings.value.floatingOrbEnabled && FloatingOrbOverlayService.canDrawOverlay(appContext)
            )
        }
    }

    fun syncBackgroundGuard(enabled: Boolean) {
        externalMicGuard.enabled = settings.value.externalMicCoexistenceEnabled
        val hasMic = hasMicrophonePermission()
        val allowMic = hasMic && enabled && settings.value.wakeWordEnabled &&
            isAppInForeground &&
            !externalMicGuard.isYieldedToExternalApp && !isRecordingVoiceprint && !isChatDictating && !isSessionActive()
        if (allowMic) {
            CallAnnouncerService.startGuard(appContext)
        } else {
            CallAnnouncerService.stopGuard(appContext)
        }
        viewModelScope.launch {
            delay(300L)
            refreshGuardAndPermissions()
        }
    }

    fun refreshDeviceTelemetry() {
        val bat = suzyTools.getBatteryTelemetry()
        _uiState.update {
            it.copy(
                batteryPercent = bat.percent,
                isCharging = bat.isCharging,
                isFlashlightOn = suzyTools.isTorchOn
            )
        }
    }

    fun testServerPing() {
        viewModelScope.launch {
            _uiState.update { it.copy(isPinging = true) }
            val ms = suzyTools.measureGeminiPingMs()
            _uiState.update {
                it.copy(
                    isPinging = false,
                    pingMs = if (ms > 0) ms else null,
                    toolFeedback = if (ms > 0) "Gemini Live Server Ping: ${ms}ms (Ultra-Fast)" else "Ping timeout — please check your internet connection"
                )
            }
        }
    }

    fun startCountdownTimer(minutes: Int) {
        countdownJob?.cancel()
        val total = (minutes * 60L).coerceAtLeast(10L)
        _uiState.update { it.copy(timerRemainingSec = total, isTimerRunning = true) }
        countdownJob = viewModelScope.launch {
            var rem = total
            while (isActive && rem > 0L) {
                delay(1000L)
                rem--
                _uiState.update { it.copy(timerRemainingSec = rem) }
            }
            if (rem == 0L) {
                _uiState.update {
                    it.copy(
                        isTimerRunning = false,
                        toolFeedback = "$minutes min timer complete!"
                    )
                }
                audioEngine.playUiChime(true)
                val personaName = settings.value.activePersonaName
                CallAnnouncerService.triggerGeminiVoiceAlert(
                    context = appContext,
                    category = "TIMER ALERT",
                    title = "$minutes min Timer Complete",
                    prompt = "Tum $personaName ho. User ka $minutes minute ka timer abhi poora ho gaya hai! Apne natural Hinglish persona style mein pyar se batao ki timer khatam ho gaya hai (1 chhoti line mein)."
                )
            }
        }
    }

    fun cancelCountdownTimer() {
        countdownJob?.cancel()
        countdownJob = null
        _uiState.update { it.copy(timerRemainingSec = 0L, isTimerRunning = false) }
    }

    private fun startCallTimer() {
        timerJob?.cancel()
        if (sessionStartMillis == 0L) {
            sessionStartMillis = System.currentTimeMillis()
        }
        timerJob = viewModelScope.launch {
            while (isActive) {
                val sec = ((System.currentTimeMillis() - sessionStartMillis) / 1000L).coerceAtLeast(0L)
                _uiState.update { it.copy(callDurationSec = sec) }
                delay(1000L)
            }
        }
    }

    private fun stopCallTimer() {
        timerJob?.cancel()
        timerJob = null
        sessionStartMillis = 0L
        _uiState.update { it.copy(callDurationSec = 0L) }
    }

    private fun buildCrossSessionEpisodes(isGuestMode: Boolean): List<String> {
        if (isGuestMode) return emptyList()
        val episodes = mutableListOf<String>()
        transcripts.value.take(3).reversed().forEach { tx ->
            val snippet = tx.dialogue.lines().takeLast(4).joinToString(" | ").take(320)
            if (snippet.isNotBlank()) {
                episodes.add("[Past Voice Call ${tx.dateTime}]: $snippet")
            }
        }
        chatMessages.value.takeLast(6).forEach { msg ->
            val who = if (msg.role == "user") settings.value.ownerName else msg.personaName
            episodes.add("[Chat ${msg.timestamp}] $who: ${msg.text.take(180)}")
        }
        return episodes
    }

    private fun buildEnrichedSettings(
        base: SuzySettings,
        isLiveVoiceCall: Boolean = true,
        reconnectLines: List<String> = emptyList()
    ): SuzySettings {
        val dynamicTemp = (0.55f + (base.expressiveness * 0.55f)).coerceIn(0.45f, 1.15f)
        val activeSessionLines = if (reconnectLines.isNotEmpty()) reconnectLines else sessionTurnLines.takeLast(16)
        val composedPrompt = SuzyPersonalityEngine.buildSystemInstruction(
            settings = base,
            memories = memories.value,
            emotionSignal = currentEmotionSignal,
            isLiveVoiceCall = isLiveVoiceCall,
            reconnectContextLines = activeSessionLines,
            recentEpisodes = buildCrossSessionEpisodes(base.guestModeActive)
        )
        return base.copy(
            systemPrompt = composedPrompt,
            temperature = if (base.activePersonaName.equals("Suzy", true)) dynamicTemp else base.temperature
        )
    }

    private fun persistCurrentTranscriptIfAny() {
        if (sessionTurnLines.isEmpty()) return
        val linesSnapshot = sessionTurnLines.toList()
        sessionTurnLines.clear()

        val elapsedSec = if (sessionStartMillis > 0L) {
            ((System.currentTimeMillis() - sessionStartMillis) / 1000L).coerceAtLeast(1L)
        } else 1L
        val mins = elapsedSec / 60L
        val secs = elapsedSec % 60L
        val durationStr = if (mins > 0) "${mins}m ${secs}s" else "${secs}s"
        val dateStr = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())
        val personaName = settings.value.activePersonaName

        val item = SavedTranscript(
            id = UUID.randomUUID().toString(),
            personaName = personaName,
            dateTime = dateStr,
            durationLabel = durationStr,
            dialogue = linesSnapshot.joinToString("\n")
        )
        viewModelScope.launch {
            repo.saveTranscript(item)
            if (linesSnapshot.size >= 2 && !settings.value.guestModeActive) {
                val digest = linesSnapshot.takeLast(4).joinToString(" | ").take(260)
                repo.addMemory("Session Log", "[$dateStr] $digest", pinned = false)
            }
            val xpGain = (elapsedSec / 10L).toInt().coerceIn(5, 80)
            repo.saveSettings(settings.value.copy(bondXp = settings.value.bondXp + xpGain))
        }
    }

    private fun createClientForGeneration(gen: Long, targetSettings: SuzySettings): GeminiLiveClient {
        return GeminiLiveClient(
            onConnected = {
                if (gen != sessionGeneration) return@GeminiLiveClient
                reconnectAttempts = 0
                reconnectJob?.cancel()
                val activeName = targetSettings.activePersonaName
                externalMicGuard.isSuzyActivelyRecording = true
                AnnouncerStateBridge.isLiveCallSessionActive = true
                CallAnnouncerService.stopGuard(appContext)
                startCallTimer()
                if (_uiState.value.isScreenVisionActive) {
                    startLiveCallScreenVisionLoop()
                }
                audioEngine.clearMicMuteAndResume()
                lastAiPlaybackFinishedAtMs = 0L
                awaitingAiReplyForTurn = false
                receivedAudioInCurrentTurn = false
                suppressedDuplicateTurnActive = false
                audioEngine.configureVoiceCommunicationRouting(_uiState.value.isSpeakerOn)
                audioEngine.playUiChime(true)
                audioEngine.startPlayback()
                viewModelScope.launch {
                    delay(220L) // Safe hardware mic + chime settle window
                    if (gen != sessionGeneration) return@launch
                    audioEngine.startRecording(
                        allowHeadsetBargeIn = { targetSettings.bargeInEnabled },
                        onAudioChunk = { pcm ->
                            val st = _uiState.value.state
                            val allowSend = (st == SuzyState.LISTENING || st == SuzyState.THINKING) && !audioEngine.isEchoGateActive()
                            if (gen == sessionGeneration && !_uiState.value.isMuted && allowSend) {
                                liveClient?.sendPcmAudio(pcm)
                            }
                        },
                        onAmplitude = { amp ->
                            if (gen == sessionGeneration) {
                                val now = System.currentTimeMillis()
                                if (now - lastUiAmpUpdateMs >= 42L) {
                                    lastUiAmpUpdateMs = now
                                    _uiState.update { cur ->
                                        if (cur.state == SuzyState.LISTENING) cur.copy(amplitude = amp) else cur
                                    }
                                }
                            }
                        },
                        onError = { micErr ->
                            if (gen == sessionGeneration) {
                                _uiState.update {
                                    it.copy(
                                        isMuted = true,
                                        statusText = "Mic Issue: $micErr",
                                        amplitude = 0f
                                    )
                                }
                            }
                        },
                        onUserSpeechStart = { avgEnergy ->
                            if (gen != sessionGeneration) return@startRecording
                            lastAvgVoiceEnergy = avgEnergy
                            armTurnForAiReply()
                            val freshVisual = if (_uiState.value.isCameraVisionActive) latestCameraFrameB64
                                else if (_uiState.value.isScreenVisionActive) ScreenCaptureBridge.latestScreenJpegBase64
                                else null
                            if (!freshVisual.isNullOrBlank()) {
                                sendVideoFrameThrottled(freshVisual, force = true)
                            }
                            thinkingWatchdogJob?.cancel()
                            turnDrainJob?.cancel()
                            if (_uiState.value.state == SuzyState.SPEAKING && targetSettings.bargeInEnabled) {
                                audioEngine.flushPlayback()
                                _uiState.update {
                                    it.copy(state = SuzyState.LISTENING, statusText = "$activeName is listening...", amplitude = avgEnergy)
                                }
                            } else if (_uiState.value.state == SuzyState.THINKING) {
                                _uiState.update {
                                    it.copy(state = SuzyState.LISTENING, statusText = "$activeName is listening...")
                                }
                            }
                        },
                        onUserSpeechPause = { avgEnergy ->
                            if (gen != sessionGeneration) return@startRecording
                            lastAvgVoiceEnergy = avgEnergy
                            if (_uiState.value.state == SuzyState.LISTENING && !_uiState.value.isMuted) {
                                _uiState.update {
                                    it.copy(state = SuzyState.THINKING, statusText = "$activeName is thinking...", amplitude = 0.08f)
                                }
                                thinkingWatchdogJob?.cancel()
                                thinkingWatchdogJob = viewModelScope.launch {
                                    delay(3500L)
                                    if (gen == sessionGeneration && _uiState.value.state == SuzyState.THINKING) {
                                        _uiState.update {
                                            it.copy(state = SuzyState.LISTENING, statusText = "$activeName is listening...", amplitude = 0.04f)
                                        }
                                    }
                                }
                            }
                        },
                        onUserSpeechTurnEnded = {
                            // Continuous PCM streaming lets Gemini Live Server VAD detect end-of-turn cleanly without cutting long speech!
                        },
                        onUserVoiceActivityChanged = { active ->
                            if (gen == sessionGeneration) {
                                _uiState.update { it.copy(isUserVoiceDetected = active) }
                            }
                        },
                        onAudioRouteChanged = { route ->
                            if (gen == sessionGeneration) {
                                _uiState.update { it.copy(audioRouteLabel = route) }
                            }
                        },
                        onMicSourceChanged = { label ->
                            if (gen == sessionGeneration) {
                                _uiState.update { it.copy(micSourceLabel = label) }
                            }
                        }
                    )
                }
                _uiState.update {
                    it.copy(
                        state = SuzyState.LISTENING,
                        statusText = "$activeName is listening...",
                        isWakeWordListening = false,
                        reconnectAttempt = 0,
                        audioRouteLabel = audioEngine.currentAudioRouteLabel(),
                        isEchoShieldActive = true
                    )
                }
                CallServiceBridge.updateNotification(
                    appContext,
                    activeName,
                    "$activeName is listening...",
                    _uiState.value.isMuted
                )

                val wakeGreeting = pendingWakeGreetingPrompt
                pendingWakeGreetingPrompt = null
                if (!wakeGreeting.isNullOrBlank()) {
                    viewModelScope.launch {
                        delay(220L)
                        if (gen == sessionGeneration) {
                            armTurnForAiReply()
                            liveClient?.sendReactionPrompt(wakeGreeting)
                        }
                    }
                }
            },
            onAudioOutput = { pcm ->
                if (gen != sessionGeneration) return@GeminiLiveClient
                if (targetSettings.respondOnlyOnNameEnabled && !toolCalledInCurrentTurn) {
                    val userSpokenNow = userSpeechBuffer.toString().trim()
                    val nameRecentlySaid = (SystemClock.elapsedRealtime() - lastNameMentionedAtMs) <= 15_000L
                    val nameInCurrent = isCompanionNameMentioned(userSpokenNow, targetSettings.activePersonaName)
                    if (!nameRecentlySaid && !nameInCurrent && !awaitingAiReplyForTurn) {
                        return@GeminiLiveClient
                    }
                }
                awaitingAiReplyForTurn = true

                thinkingWatchdogJob?.cancel()
                turnDrainJob?.cancel()
                receivedAudioInCurrentTurn = true

                // Enqueue non-blocking PCM FIRST so echo gate slams shut immediately without blocking OkHttp
                val enteringSpeaking = _uiState.value.state != SuzyState.SPEAKING
                audioEngine.playPcmChunk(pcm) { amp ->
                    if (gen == sessionGeneration) {
                        val now = System.currentTimeMillis()
                        if (now - lastUiAmpUpdateMs >= 45L) {
                            lastUiAmpUpdateMs = now
                            _uiState.update { it.copy(amplitude = amp) }
                        }
                    }
                }
                if (enteringSpeaking) {
                    val activeName = targetSettings.activePersonaName
                    _uiState.update {
                        it.copy(
                            state = SuzyState.SPEAKING,
                            statusText = "$activeName is speaking...",
                            audioRouteLabel = audioEngine.currentAudioRouteLabel()
                        )
                    }
                }
            },
            onTextOutput = { text ->
                if (gen != sessionGeneration) return@GeminiLiveClient
                val nextCaption = (_uiState.value.liveCaption + text).takeLast(2400)
                _uiState.update { cur ->
                    cur.copy(liveCaption = nextCaption, lastCaption = nextCaption)
                }
            },
            onUserSpeechOutput = { spokenChunk ->
                if (gen != sessionGeneration) return@GeminiLiveClient
                // Ignore any residual self-echo transcription while playback/echo-gate is active
                if (audioEngine.isEchoGateActive() && audioEngine.isUsingBuiltInSpeaker()) return@GeminiLiveClient
                val candidate = (userSpeechBuffer.toString() + spokenChunk).trim()
                val elapsedSinceAi = SystemClock.elapsedRealtime() - lastAiPlaybackFinishedAtMs
                if (EchoGuardHelper.isLikelySelfEchoTranscript(candidate, lastAiSpokenOutput, elapsedSinceAi)) {
                    return@GeminiLiveClient
                }
                if (isCompanionNameMentioned(candidate, targetSettings.activePersonaName)) {
                    lastNameMentionedAtMs = SystemClock.elapsedRealtime()
                }
                armTurnForAiReply()
                userSpeechBuffer.append(spokenChunk)
                val liveUserText = userSpeechBuffer.toString().trim().takeLast(2400)
                _uiState.update { it.copy(userLiveTranscript = liveUserText) }
            },
            onToolCall = { callId: String, name: String, args: JSONObject ->
                if (gen != sessionGeneration) return@GeminiLiveClient
                toolCalledInCurrentTurn = true
                if (name.equals("save_long_term_memory", ignoreCase = true)) {
                    val cat = args.optString("category", "Event").ifBlank { "Event" }
                    val fact = args.optString("fact").trim()
                    if (fact.isNotBlank()) {
                        viewModelScope.launch { repo.addMemory(cat, fact, pinned = false) }
                        _uiState.update { it.copy(toolFeedback = "Memory saved ($cat)") }
                        armTurnForAiReply()
                        liveClient?.sendToolResponse(callId, name, "Saved to permanent long-term memory: $fact")
                    } else {
                        armTurnForAiReply()
                        liveClient?.sendToolResponse(callId, name, "Empty fact ignored")
                    }
                    return@GeminiLiveClient
                }
                if (name.equals("web_search", ignoreCase = true)) {
                    val q = args.optString("query").trim()
                    _uiState.update { it.copy(toolFeedback = "Agent searching web: $q") }
                    viewModelScope.launch {
                        val s = settings.value
                        val res = WebSearchClient.search(q, s.webSearchProvider, s.webSearchApiKey)
                        val toolOut = res.fold(
                            onSuccess = { r ->
                                if (r.results.isEmpty()) "No web results found for $q"
                                else r.results.take(3).joinToString(" | ") { "${it.title}: ${it.snippet}" }
                            },
                            onFailure = { "Web search error: ${it.message}" }
                        )
                        _uiState.update { it.copy(toolFeedback = "Web Search complete") }
                        if (gen == sessionGeneration) { armTurnForAiReply(); liveClient?.sendToolResponse(callId, name, toolOut) }
                    }
                    return@GeminiLiveClient
                }
                if (name.equals("watch_screen", ignoreCase = true) || name.equals("analyze_screen", ignoreCase = true)) {
                    val keepWatching = args.optBoolean("enable_continuous", true)
                    viewModelScope.launch {
                        toggleScreenVision(keepWatching)
                        val dump = SuzyAccessibilityService.dumpVisibleScreenContext()
                        val jpeg = SuzyAccessibilityService.captureScreenJpegBase64()
                        if (!jpeg.isNullOrBlank() && gen == sessionGeneration) {
                            liveClient?.sendImageFrame(jpeg)
                        }
                        if (gen == sessionGeneration) {
                            armTurnForAiReply(); liveClient?.sendToolResponse(callId, name, "Screen Vision Active.\n$dump")
                        }
                    }
                    return@GeminiLiveClient
                }
                if (name.equals("tap_on_screen", ignoreCase = true)) {
                    val target = args.optString("target_text").trim()
                    val res = suzyTools.performAccessibilityAction("click_text", target)
                    _uiState.update { it.copy(toolFeedback = res) }
                    armTurnForAiReply(); liveClient?.sendToolResponse(callId, name, res)
                    return@GeminiLiveClient
                }
                if (name.equals("get_current_location", ignoreCase = true)) {
                    _uiState.update { it.copy(toolFeedback = "Agent checking location...") }
                    viewModelScope.launch {
                        val res = LocationHelper.fetchCurrentLocation(appContext)
                        val toolOut = res.fold(
                            onSuccess = { snap -> "${snap.addressLine} (accuracy ±${snap.accuracyMeters.toInt()}m)" },
                            onFailure = { "Location unavailable: ${it.message}" }
                        )
                        _uiState.update { it.copy(toolFeedback = toolOut) }
                        if (gen == sessionGeneration) { armTurnForAiReply(); liveClient?.sendToolResponse(callId, name, toolOut) }
                    }
                    return@GeminiLiveClient
                }
                val result = if (name.equals("execute_omni_command", ignoreCase = true) || name.equals("execute_jarvis_macro_chain", ignoreCase = true)) {
                    val cmd = args.optString("command_chain").ifBlank { args.optString("command") }.ifBlank { args.optString("query") }
                    executeOmniCommand(cmd, speakResponse = false).ifBlank { "Command processed: $cmd" }
                } else {
                    val directRes = suzyTools.executeTool(name, args)
                    if (directRes != "Executed $name") {
                        directRes
                    } else {
                        val queryArg = args.optString("query").ifBlank { args.optString("command") }
                        executeOmniCommand(queryArg, speakResponse = false).ifBlank { directRes }
                    }
                }
                refreshDeviceTelemetry()
                _uiState.update { it.copy(toolFeedback = result) }
                armTurnForAiReply(); liveClient?.sendToolResponse(callId, name, result)
            },
            onInterrupted = {
                if (gen != sessionGeneration) return@GeminiLiveClient
                // Ignore server false-interrupts while on speakerphone during active playback
                if (audioEngine.isUsingBuiltInSpeaker() && (audioEngine.isEchoGateActive() || audioEngine.isPlaybackActiveNow())) return@GeminiLiveClient
                turnDrainJob?.cancel()
                receivedAudioInCurrentTurn = false
                suppressedDuplicateTurnActive = false
                val activeName = targetSettings.activePersonaName
                if (targetSettings.bargeInEnabled) {
                    audioEngine.flushPlayback()
                    audioEngine.resetVadState()
                }
                _uiState.update {
                    it.copy(state = SuzyState.LISTENING, statusText = "$activeName is listening...", amplitude = 0.1f)
                }
            },
            onTurnComplete = {
                if (gen != sessionGeneration) return@GeminiLiveClient
                thinkingWatchdogJob?.cancel()
                val spokenByUser = userSpeechBuffer.toString().trim()
                userSpeechBuffer.clear()
                lastExecutedVoiceUtterance = ""
                val activeName = targetSettings.activePersonaName
                val ts = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
                if (spokenByUser.isNotBlank()) {
                    sessionTurnLines.add("[$ts] ${targetSettings.ownerName}: $spokenByUser")
                    val lSpoken = spokenByUser.lowercase(Locale.US)
                    val shouldAutoRemember = spokenByUser.length >= 18 && (
                        lSpoken.contains("yaad rakh") || lSpoken.contains("remember") ||
                        lSpoken.contains("mera naam") || lSpoken.contains("my name is") ||
                        lSpoken.contains("mujhe pasand") || lSpoken.contains("i like ") ||
                        (lSpoken.contains("main ") && lSpoken.contains(" hoon")) ||
                        lSpoken.contains("mera ") || lSpoken.contains("meri ")
                    )
                    if (shouldAutoRemember) {
                        viewModelScope.launch {
                            repo.addMemory("Long-Term Voice", spokenByUser.take(260), pinned = false)
                        }
                    }
                    // LIVE VOICE SAFETY NET: If user gave a clear YouTube / Multi-Task / Device command
                    // and Gemini replied verbally WITHOUT calling the function tool, execute it locally now!
                    if (!spokenByUser.equals(lastExecutedVoiceUtterance, ignoreCase = true) &&
                        OmniCommandRouter.isLikelyActionableVoiceCommand(spokenByUser)
                    ) {
                        lastExecutedVoiceUtterance = spokenByUser
                        executeOmniCommand(spokenByUser, speakResponse = false)
                    }
                    val sig = SuzyEmotionEngine.analyzeContext(
                        latestUtterance = spokenByUser,
                        recentHistorySnippet = sessionTurnLines.takeLast(4).joinToString(" "),
                        avgVoiceEnergy = lastAvgVoiceEnergy
                    )
                    currentEmotionSignal = sig
                    _uiState.update {
                        it.copy(
                            detectedEmotion = sig.emotion,
                            emotionHintLabel = if (sig.emotion == UserEmotion.NEUTRAL) "" else sig.emotion.displayLabel
                        )
                    }
                }
                val caption = _uiState.value.liveCaption.trim()
                if (caption.isNotBlank()) {
                    lastAiSpokenOutput = caption
                    sessionTurnLines.add("[$ts] $activeName: $caption")
                }
                // Wait for AudioTrack playback buffer + room echo tail to finish draining
                // before switching back to LISTENING and reopening the microphone uplink!
                val hadAudio = receivedAudioInCurrentTurn
                if (hadAudio || suppressedDuplicateTurnActive) {
                    awaitingAiReplyForTurn = false
                }
                receivedAudioInCurrentTurn = false
                suppressedDuplicateTurnActive = false
                turnDrainJob?.cancel()
                turnDrainJob = viewModelScope.launch {
                    val drainWaitMs = audioEngine.remainingEchoGateMs()
                    if (drainWaitMs > 0L) {
                        delay(drainWaitMs)
                    }
                    if (gen != sessionGeneration) return@launch
                    if (audioEngine.isPlaybackActiveNow()) return@launch
                    lastAiPlaybackFinishedAtMs = SystemClock.elapsedRealtime()
                    audioEngine.resetVadState()
                    _uiState.update {
                        it.copy(
                            state = SuzyState.LISTENING,
                            statusText = "$activeName is listening...",
                            lastCaption = if (caption.isNotBlank()) caption else it.lastCaption,
                            liveCaption = "",
                            amplitude = 0.04f,
                            audioRouteLabel = audioEngine.currentAudioRouteLabel()
                        )
                    }
                }
            },
            onError = { err ->
                if (gen != sessionGeneration) return@GeminiLiveClient
                thinkingWatchdogJob?.cancel()
                reconnectJob?.cancel()
                externalMicGuard.isSuzyActivelyRecording = false
                AnnouncerStateBridge.isLiveCallSessionActive = false
                audioEngine.releaseAll()
                persistCurrentTranscriptIfAny()
                liveScreenVisionJob?.cancel()
                liveScreenVisionJob = null
                stopCallTimer()
                CallServiceBridge.stopService(appContext)
                CallAnnouncerService.syncWakeWordState(appContext)
                _uiState.update {
                    it.copy(state = SuzyState.ERROR, statusText = "Error: $err", amplitude = 0f, reconnectAttempt = 0)
                }
            },
            onNetworkDrop = { dropReason ->
                if (gen != sessionGeneration) return@GeminiLiveClient
                thinkingWatchdogJob?.cancel()
                scheduleGracefulReconnect(dropReason)
            },
            onClosed = {
                if (gen != sessionGeneration) return@GeminiLiveClient
                externalMicGuard.isSuzyActivelyRecording = false
                AnnouncerStateBridge.isLiveCallSessionActive = false
                audioEngine.releaseAll()
                persistCurrentTranscriptIfAny()
                liveScreenVisionJob?.cancel()
        liveScreenVisionJob = null
        stopCallTimer()
                CallServiceBridge.stopService(appContext)
                CallAnnouncerService.syncWakeWordState(appContext)
                _uiState.update { cur ->
                    if (cur.state != SuzyState.ERROR) {
                        cur.copy(
                            state = SuzyState.IDLE,
                            statusText = "Say \"${settings.value.customWakePhrase}\" or Tap Start Call",
                            amplitude = 0f
                        )
                    } else cur
                }
            }
        )
    }

    private fun isSessionActive(): Boolean {
        val st = _uiState.value.state
        return st == SuzyState.CONNECTING || st == SuzyState.RECONNECTING || st == SuzyState.LISTENING || st == SuzyState.THINKING || st == SuzyState.SPEAKING
    }

    private fun scheduleGracefulReconnect(reason: String) {
        if (reconnectAttempts >= 3) {
            stopSessionInternal(statusOverride = "Connection lost ($reason). Tap Start Call to resume.")
            return
        }
        reconnectAttempts++
        val attempt = reconnectAttempts
        val delayMs = when (attempt) {
            1 -> 1500L
            2 -> 3000L
            else -> 5000L
        }
        liveClient?.disconnect()
        liveClient = null
        audioEngine.flushPlayback()
        _uiState.update {
            it.copy(
                state = SuzyState.RECONNECTING,
                statusText = "Reconnecting call ($attempt/3)...",
                amplitude = 0f,
                reconnectAttempt = attempt
            )
        }
        reconnectJob?.cancel()
        reconnectJob = viewModelScope.launch {
            delay(delayMs)
            if (_uiState.value.state != SuzyState.RECONNECTING) return@launch
            val base = settings.value
            val activeKey = base.apiKey.ifBlank { base.backupApiKey }
            if (activeKey.isBlank()) {
                stopSessionInternal(statusOverride = "API key missing")
                return@launch
            }
            val gen = ++sessionGeneration
            val contextSnapshot = sessionTurnLines.takeLast(8)
            val enriched = buildEnrichedSettings(
                base = base.copy(apiKey = activeKey),
                isLiveVoiceCall = true,
                reconnectLines = contextSnapshot
            )
            val client = createClientForGeneration(gen, enriched)
            liveClient = client
            client.connect(enriched)
        }
    }

    fun startSession(customSettings: SuzySettings? = null, initialWakePrompt: String? = null) {
        val nowMs = SystemClock.elapsedRealtime()
        if (customSettings == null && initialWakePrompt == null && _uiState.value.state == SuzyState.CONNECTING && (nowMs - lastStartSessionMs) < 1200L) {
            return
        }
        lastStartSessionMs = nowMs
        if (AnnouncerStateBridge.audioBlockReason == AudioBlockReason.PHONE_CALL_ACTIVE) {
            _uiState.update {
                it.copy(statusText = "Phone call active — Call Privacy Shield ON")
            }
            return
        }

        if (!hasMicrophonePermission()) {
            _uiState.update {
                it.copy(
                    state = SuzyState.ERROR,
                    statusText = "Microphone permission required — please allow RECORD_AUDIO"
                )
            }
            return
        }
        isUserManuallyMuted = false

        val baseSettings = customSettings ?: settings.value
        val activeKey = baseSettings.apiKey.ifBlank { baseSettings.backupApiKey }
        if (activeKey.isBlank()) {
            _uiState.update {
                it.copy(state = SuzyState.ERROR, statusText = "Please configure your Gemini Live API key in Settings first")
            }
            return
        }
        val gen = ++sessionGeneration
        activeCallVoiceName = baseSettings.voiceName
        activeCallModelId = baseSettings.modelId
        activeCallApiKey = activeKey
        pendingWakeGreetingPrompt = initialWakePrompt
        lastNameMentionedAtMs = if (!initialWakePrompt.isNullOrBlank()) SystemClock.elapsedRealtime() else 0L
        externalMicGuard.isSuzyActivelyRecording = true
        AnnouncerStateBridge.isLiveCallSessionActive = true
        CallAnnouncerService.stopGuard(appContext)

        liveClient?.disconnect()
        audioEngine.flushPlayback()

        val enrichedSettings = buildEnrichedSettings(baseSettings.copy(apiKey = activeKey))
        _uiState.update {
            it.copy(
                state = SuzyState.CONNECTING,
                statusText = "Connecting to ${baseSettings.activePersonaName}...",
                liveCaption = "",
                userLiveTranscript = "",
                lastCaption = "",
                isMuted = false,
                isWakeWordListening = false
            )
        }
        CallServiceBridge.startService(
            appContext,
            baseSettings.activePersonaName,
            "Connecting live voice...",
            _uiState.value.isMuted
        )
        val client = createClientForGeneration(gen, enrichedSettings)
        liveClient = client
        client.connect(enrichedSettings)
    }

    fun stopSession() {
        stopSessionInternal(
            statusOverride = "Say \"${settings.value.customWakePhrase}\" or Tap Start Call"
        )
    }

    private fun stopSessionInternal(statusOverride: String) {
        ++sessionGeneration
        reconnectAttempts = 0
        reconnectJob?.cancel()
        reconnectJob = null
        thinkingWatchdogJob?.cancel()
        thinkingWatchdogJob = null
        turnDrainJob?.cancel()
        turnDrainJob = null
        awaitingAiReplyForTurn = false
        receivedAudioInCurrentTurn = false
        suppressedDuplicateTurnActive = false
        lastAiPlaybackFinishedAtMs = 0L
        pendingWakeGreetingPrompt = null
        externalMicGuard.isSuzyActivelyRecording = false
        AnnouncerStateBridge.isLiveCallSessionActive = false
        audioEngine.playUiChime(false)
        liveClient?.disconnect()
        liveClient = null
        audioEngine.releaseAll()
        persistCurrentTranscriptIfAny()
        liveScreenVisionJob?.cancel()
        liveScreenVisionJob = null
        stopCallTimer()
        CallServiceBridge.stopService(appContext)
        CallAnnouncerService.syncWakeWordState(appContext)
        viewModelScope.launch {
            delay(350L)
            refreshGuardAndPermissions()
        }
        _uiState.update {
            it.copy(
                state = SuzyState.IDLE,
                statusText = statusOverride,
                amplitude = 0f,
                reconnectAttempt = 0,
                isUserVoiceDetected = false
            )
        }
    }

    @Volatile
    private var activeCallVoiceName: String = ""
    @Volatile
    private var activeCallModelId: String = ""
    @Volatile
    private var activeCallApiKey: String = ""

    private fun hotReloadIfActive(updatedSettings: SuzySettings) {
        if (isSessionActive()) {
            val newKey = updatedSettings.apiKey.ifBlank { updatedSettings.backupApiKey }
            val needsReconnect = updatedSettings.voiceName != activeCallVoiceName ||
                updatedSettings.modelId != activeCallModelId ||
                newKey != activeCallApiKey
            if (needsReconnect) {
                startSession(updatedSettings)
            }
        } else {
            CallAnnouncerService.syncWakeWordState(appContext)
            _uiState.update {
                it.copy(statusText = "${updatedSettings.activePersonaName} (${updatedSettings.voiceName}) ready")
            }
        }
    }

    fun selectPersona(persona: PersonaProfile) {
        val updated = settings.value.copy(
            activePersonaName = persona.name,
            voiceName = persona.voiceName,
            systemPrompt = persona.systemPrompt,
            temperature = persona.temperature
        )
        viewModelScope.launch {
            repo.saveSettings(updated)
            hotReloadIfActive(updated)
        }
    }

    fun createCustomPersona(
        name: String,
        role: String,
        voiceName: String,
        accentHex: Long,
        prompt: String,
        gender: String = "Female"
    ) {
        viewModelScope.launch {
            val created = repo.saveCustomPersona(name, role, voiceName, accentHex, prompt, gender)
            if (created != null) {
                val updated = settings.value.copy(
                    activePersonaName = created.name,
                    voiceName = created.voiceName,
                    systemPrompt = created.systemPrompt,
                    temperature = created.temperature
                )
                repo.saveSettings(updated)
                hotReloadIfActive(updated)
            }
        }
    }

    fun deleteCustomPersona(id: String) {
        viewModelScope.launch { repo.deleteCustomPersona(id) }
    }

    fun selectMood(mood: MoodOption) {
        val updated = settings.value.copy(activeMoodId = mood.id)
        viewModelScope.launch {
            repo.saveSettings(updated)
            if (isSessionActive()) {
                armTurnForAiReply()
                liveClient?.sendReactionPrompt(
                    "Apna mood turant '${mood.label}' par shift karo: ${mood.instruction} Isi mood mein 1 chhoti line bolo."
                )
            }
        }
    }

    fun selectVoice(voiceName: String) {
        val updated = settings.value.copy(voiceName = voiceName)
        viewModelScope.launch {
            repo.saveSettings(updated)
            hotReloadIfActive(updated)
        }
    }

    fun toggleRespondOnlyOnName() {
        val updated = settings.value.copy(respondOnlyOnNameEnabled = !settings.value.respondOnlyOnNameEnabled)
        viewModelScope.launch {
            repo.saveSettings(updated)
            hotReloadIfActive(updated)
        }
    }

    private fun isCompanionNameMentioned(text: String, personaName: String): Boolean {
        val l = text.lowercase(Locale.US)
        val p = personaName.trim().lowercase(Locale.US)
        if (p.isNotBlank() && l.contains(p)) return true
        if (p == "suzy" || p.isBlank()) {
            return l.contains("suzy") || l.contains("suji") || l.contains("sooji") ||
                l.contains("susie") || l.contains("सूजी") || l.contains("सुजी") || l.contains("सुज़ी")
        }
        return false
    }

    fun toggleCaptions() {
        val updated = settings.value.copy(captionsEnabled = !settings.value.captionsEnabled)
        viewModelScope.launch { repo.saveSettings(updated) }
    }

    fun toggleWakeWord(enabled: Boolean) {
        val updated = settings.value.copy(wakeWordEnabled = enabled)
        viewModelScope.launch {
            repo.saveSettings(updated)
            if (enabled) syncBackgroundGuard(true) else CallAnnouncerService.syncWakeWordState(appContext)
        }
    }

    fun toggleMediaShield(enabled: Boolean) {
        val updated = settings.value.copy(mediaShieldEnabled = enabled)
        viewModelScope.launch {
            repo.saveSettings(updated)
            CallAnnouncerService.syncWakeWordState(appContext)
        }
    }

    fun toggleCallPrivacyShield(enabled: Boolean) {
        val updated = settings.value.copy(callPrivacyShieldEnabled = enabled)
        viewModelScope.launch {
            repo.saveSettings(updated)
            CallAnnouncerService.syncWakeWordState(appContext)
        }
    }

    fun toggleCallAnnouncer(enabled: Boolean) {
        val updated = settings.value.copy(callAnnouncerEnabled = enabled)
        viewModelScope.launch {
            repo.saveSettings(updated)
            if (enabled) syncBackgroundGuard(true)
        }
    }

    fun toggleNotificationReader(enabled: Boolean) {
        val updated = settings.value.copy(notificationReaderEnabled = enabled)
        viewModelScope.launch {
            repo.saveSettings(updated)
            if (enabled) syncBackgroundGuard(true)
        }
    }

    fun triggerTestCallAnnouncement() {
        CallAnnouncerService.triggerTestCallAnnouncement(appContext)
    }

    fun triggerTestNotificationAnnouncement() {
        CallAnnouncerService.triggerTestNotificationAnnouncement(appContext)
    }

    fun addMemory(category: String, content: String) {
        viewModelScope.launch {
            repo.addMemory(category, content)
            if (isSessionActive()) {
                armTurnForAiReply()
                liveClient?.sendReactionPrompt(
                    "Yeh nayi baat hamesha ke liye yaad kar lo ($category): $content. Bas pyaar se chhota sa 'Haan yaad rakhungi' bolo."
                )
            }
        }
    }

    fun updateMemory(id: String, category: String, content: String) {
        viewModelScope.launch { repo.updateMemory(id, category, content) }
    }

    fun clearAllMemories() {
        viewModelScope.launch { repo.clearAllMemories() }
    }

    fun deleteMemory(id: String) {
        viewModelScope.launch { repo.deleteMemory(id) }
    }

    fun deleteFinanceEntry(id: String) {
        viewModelScope.launch { omniRepo.deleteFinanceEntry(id) }
    }

    fun deleteAutomationRule(id: String) {
        viewModelScope.launch { omniRepo.deleteAutomationRule(id) }
    }

    fun toggleAutomationRule(id: String) {
        viewModelScope.launch { omniRepo.toggleAutomationRule(id) }
    }

    fun deletePlannerTask(id: String) {
        viewModelScope.launch { omniRepo.deleteTask(id) }
    }

    fun togglePinMemory(id: String) {
        viewModelScope.launch { repo.togglePinMemory(id) }
    }

    fun toggleMute() {
        if (!hasMicrophonePermission()) {
            _uiState.update { it.copy(statusText = "Grant Microphone permission first") }
            return
        }
        val next = !_uiState.value.isMuted
        isUserManuallyMuted = next
        if (next) {
            audioEngine.isMuted = true
            audioEngine.resetVadState()
        } else {
            audioEngine.clearMicMuteAndResume()
            audioEngine.flushPlayback(immediateReopen = true)
            // If AudioRecord had stopped due to an earlier hardware hiccup, recover live call seamlessly
            if (isSessionActive() && !audioEngine.isRecording) {
                startSession()
                return
            }
        }
        // Play ascending sound when mic turns ON (!next), descending sound when mic turns OFF (next)
        audioEngine.playMicToggleSound(!next)
        val activeName = settings.value.activePersonaName
        val newStatus = if (next) "Mic OFF (Muted) — Tap Mic to Turn ON" else "$activeName is listening..."
        _uiState.update {
            it.copy(
                state = if (!next && it.state == SuzyState.SPEAKING) SuzyState.LISTENING else it.state,
                isMuted = next,
                isUserVoiceDetected = if (next) false else it.isUserVoiceDetected,
                amplitude = if (next) 0f else it.amplitude,
                statusText = newStatus
            )
        }
        CallServiceBridge.updateNotification(appContext, activeName, newStatus, next)
    }

    fun toggleSpeaker() {
        val next = !_uiState.value.isSpeakerOn
        audioEngine.configureVoiceCommunicationRouting(next)
        _uiState.update {
            it.copy(
                isSpeakerOn = next,
                audioRouteLabel = audioEngine.currentAudioRouteLabel()
            )
        }
    }

    fun toggleFlashlightManual() {
        val next = !suzyTools.isTorchOn
        val res = suzyTools.toggleFlashlight(next)
        _uiState.update { it.copy(isFlashlightOn = suzyTools.isTorchOn, toolFeedback = res) }
    }

    fun sendQuickReaction(prompt: String) {
        lastNameMentionedAtMs = SystemClock.elapsedRealtime()
        armTurnForAiReply()
        audioEngine.flushPlayback()
        liveClient?.sendReactionPrompt(prompt)
    }

    fun interruptSuzy() {
        turnDrainJob?.cancel()
        thinkingWatchdogJob?.cancel()
        awaitingAiReplyForTurn = false
        receivedAudioInCurrentTurn = false
        suppressedDuplicateTurnActive = false
        lastAiPlaybackFinishedAtMs = 0L
        audioEngine.flushPlayback(immediateReopen = true)
        audioEngine.clearMicMuteAndResume()
        _uiState.update {
            it.copy(
                state = SuzyState.LISTENING,
                statusText = "${settings.value.activePersonaName} is listening...",
                amplitude = 0.05f
            )
        }
    }

    fun updateSettings(updated: SuzySettings) {
        val resolved = updated.copy(
            systemPrompt = SuzyCatalog.resolveHardcodedPrompt(updated.activePersonaName, updated.systemPrompt)
        )
        viewModelScope.launch {
            repo.saveSettings(resolved)
            syncBackgroundGuard(resolved.backgroundGuardEnabled)
            hotReloadIfActive(resolved)
        }
    }

    override fun onCleared() {
        super.onCleared()
        externalMicGuard.stop()
        try { sensorManager?.unregisterListener(this) } catch (_: Exception) {}
        CallServiceBridge.onToggleMuteRequested = null
        CallServiceBridge.onStopCallRequested = null
        FloatingOrbBridge.onToggleLiveCallRequested = null
        FloatingOrbBridge.onToggleMuteRequested = null
        FloatingOrbBridge.onQuickVoiceCommandReceived = null
        ScreenCaptureBridge.onFreshScreenFrame = null
        ScreenCaptureBridge.onScreenShareStoppedBySystem = null
        AnnouncerStateBridge.onPhoneCallIncomingDuringLiveSession = null
        AnnouncerStateBridge.onPhoneCallOffhookSuspendLiveSession = null
        AnnouncerStateBridge.onAudioShieldStateChanged = null
        AnnouncerStateBridge.onInjectPromptIntoActiveLiveSession = null
        AnnouncerStateBridge.onWakeWordDetected = null
        AnnouncerStateBridge.isLiveCallSessionActive = false
        stopSession()
    }
}
