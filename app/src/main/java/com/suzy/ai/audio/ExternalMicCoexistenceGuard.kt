package com.suzy.ai.audio

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.suzy.ai.service.AnnouncerStateBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class ExternalMicCoexistenceGuard(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onExternalMicStateChanged: (isYielded: Boolean, activeAppLabel: String) -> Unit
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    var isYieldedToExternalApp: Boolean = false
        private set

    @Volatile
    var activeExternalReason: String = ""
        private set

    @Volatile
    var isSuzyActivelyRecording: Boolean = false

    @Volatile
    var isSuzyInForeground: Boolean = true

    @Volatile
    private var cooldownUntilMs: Long = 0L

    @Volatile
    var enabled: Boolean = true

    private var monitorJob: Job? = null

    private val externalVoicePackages = setOf(
        "com.google.android.apps.bard",
        "com.anthropic.claude",
        "com.openai.chatgpt",
        "com.microsoft.copilot",
        "ai.perplexity.app.android",
        "com.whatsapp",
        "com.whatsapp.w4b",
        "org.telegram.messenger",
        "com.android.soundrecorder",
        "com.sec.android.app.voicenote",
        "com.oneplus.soundrecorder",
        "com.miui.voicerecorder"
    )

    private val recordingCallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>?) {
                if (!enabled) return
                val count = configs?.size ?: 0
                val suzyUsingMic = isSuzyActivelyRecording || AnnouncerStateBridge.isWakeWordListening
                // Only yield if a SECOND app grabs the mic concurrently, or Suzy is in background and another app records
                val externalConflict = if (suzyUsingMic) count > 1 else (!isSuzyInForeground && count > 0)
                if (externalConflict) {
                    cooldownUntilMs = System.currentTimeMillis() + 8_000L
                    setYieldState(true, "Mic Yielded to External App")
                }
            }
        }
    } else null

    fun start() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && recordingCallback != null) {
            try {
                audioManager?.registerAudioRecordingCallback(recordingCallback, mainHandler)
            } catch (_: Exception) {
            }
        }
        monitorJob?.cancel()
        monitorJob = scope.launch {
            while (isActive) {
                evaluateCoexistence()
                delay(1500L)
            }
        }
    }

    fun stop() {
        monitorJob?.cancel()
        monitorJob = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && recordingCallback != null) {
            try {
                audioManager?.unregisterAudioRecordingCallback(recordingCallback)
            } catch (_: Exception) {
            }
        }
    }

    fun triggerManualYield(seconds: Int = 20, label: String = "Manual Mic Yield") {
        cooldownUntilMs = System.currentTimeMillis() + (seconds * 1000L)
        setYieldState(true, label)
    }

    fun clearYieldNow() {
        cooldownUntilMs = 0L
        if (isYieldedToExternalApp) {
            setYieldState(false, "")
        }
    }

    private fun evaluateCoexistence() {
        if (!enabled) {
            if (isYieldedToExternalApp) setYieldState(false, "")
            return
        }

        val now = System.currentTimeMillis()

        // Never self-trip while Suzy is actively in foreground and no second app is recording
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val count = try {
                audioManager?.activeRecordingConfigurations?.size ?: 0
            } catch (_: Exception) { 0 }
            val suzyUsingMic = isSuzyActivelyRecording || AnnouncerStateBridge.isWakeWordListening
            val externalConflict = if (suzyUsingMic) count > 1 else (!isSuzyInForeground && count > 0)
            if (externalConflict) {
                cooldownUntilMs = now + 8_000L
                setYieldState(true, "External App Mic Active")
                return
            }
        }

        // Only inspect external foreground apps when Suzy itself is NOT in foreground
        if (!isSuzyInForeground) {
            val fgPkg = detectRecentForegroundEventPackage()
            if (fgPkg != null && fgPkg != context.packageName && externalVoicePackages.contains(fgPkg)) {
                cooldownUntilMs = now + 5_000L
                val niceName = when {
                    fgPkg.contains("bard") -> "Google Gemini"
                    fgPkg.contains("claude") -> "Claude AI"
                    fgPkg.contains("chatgpt") -> "ChatGPT"
                    fgPkg.contains("whatsapp") -> "WhatsApp"
                    else -> "Voice App"
                }
                setYieldState(true, "Mic Yielded to $niceName")
                return
            }
        }

        if (now < cooldownUntilMs) {
            if (!isYieldedToExternalApp) {
                setYieldState(true, "Mic Cooldown for External AI")
            }
            return
        }

        if (isYieldedToExternalApp) {
            setYieldState(false, "")
        }
    }

    private fun detectRecentForegroundEventPackage(): String? {
        return try {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
            val end = System.currentTimeMillis()
            val events = usm.queryEvents(end - 5_000L, end)
            val event = UsageEvents.Event()
            var latestPkg: String? = null
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                    latestPkg = event.packageName
                }
            }
            latestPkg
        } catch (_: Exception) {
            null
        }
    }

    private fun setYieldState(yielded: Boolean, reason: String) {
        if (isYieldedToExternalApp != yielded || activeExternalReason != reason) {
            isYieldedToExternalApp = yielded
            activeExternalReason = reason
            onExternalMicStateChanged(yielded, reason)
        }
    }
}
