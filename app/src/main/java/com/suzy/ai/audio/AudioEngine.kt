package com.suzy.ai.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlin.math.sqrt

class AudioEngine(
    private val context: Context,
    private val scope: CoroutineScope
) {
    companion object {
        const val SAMPLE_RATE_IN = 16000
        const val SAMPLE_RATE_OUT = 24000
        private const val HAL_OUTPUT_LATENCY_MS = 180L
        private const val PRE_ROLL_FRAME_COUNT = 10 // 10 x 40ms = 400ms pre-roll (zero first-word clipping)
    }

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    var isMuted: Boolean = false

    @Volatile
    var isRecording: Boolean = false
        private set

    @Volatile
    var isHardwareAecActive: Boolean = false
        private set

    @Volatile
    var isHardwareNsActive: Boolean = false
        private set

    @Volatile
    var isHardwareAgcActive: Boolean = false
        private set

    @Volatile
    var activeMicSourceLabel: String = "HD Voice"
        private set

    @Volatile
    private var preferSpeakerphone: Boolean = true

    @Volatile
    private var focusPausedBySystem: Boolean = false

    @Volatile
    private var activeRecordSessionId: Int = AudioManager.AUDIO_SESSION_ID_GENERATE

    @Volatile
    private var bluetoothScoStarted: Boolean = false

    // Monotonic playback drain & echo-tail tracking
    @Volatile
    private var playbackDrainEndTimeMs: Long = 0L

    @Volatile
    private var chimeSuppressUntilMs: Long = 0L

    @Volatile
    private var currentPlaybackRms: Float = 0f

    @Volatile
    private var vadResetRequested: Boolean = false

    @Volatile
    private var playbackEpoch: Long = 0L

    private val queuedPlaybackBytes = AtomicLong(0L)
    private var playbackChannel: Channel<Pair<Long, ByteArray>>? = null
    private var playbackJob: Job? = null
    @Volatile
    private var playbackAmpCallback: ((Float) -> Unit)? = null
    @Volatile
    private var routeChangedCallback: ((String) -> Unit)? = null

    private var recordJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var automaticGainControl: AutomaticGainControl? = null

    private var audioTrack: AudioTrack? = null
    private val playbackLock = Any()

    private var focusRequest: AudioFocusRequest? = null
    private var hasAudioFocus: Boolean = false
    private var deviceCallbackRegistered: Boolean = false

    private val audioDeviceCallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                if (isRecording || audioTrack != null) {
                    configureVoiceCommunicationRouting(preferSpeakerphone)
                    routeChangedCallback?.invoke(currentAudioRouteLabel())
                }
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                if (isRecording || audioTrack != null) {
                    configureVoiceCommunicationRouting(preferSpeakerphone)
                    routeChangedCallback?.invoke(currentAudioRouteLabel())
                }
            }
        }
    } else null

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                focusPausedBySystem = true
            }
            AudioManager.AUDIOFOCUS_GAIN,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                focusPausedBySystem = false
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                // Never silently deadlock the mic on transient OEM focus glitches;
                // real phone calls are handled by CallPrivacyShield.
                focusPausedBySystem = false
            }
        }
    }

    private fun registerRouteWatcherIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !deviceCallbackRegistered && audioDeviceCallback != null) {
            try {
                audioManager?.registerAudioDeviceCallback(audioDeviceCallback, mainHandler)
                deviceCallbackRegistered = true
            } catch (_: Exception) {
            }
        }
    }

    private fun unregisterRouteWatcher() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && deviceCallbackRegistered && audioDeviceCallback != null) {
            try {
                audioManager?.unregisterAudioDeviceCallback(audioDeviceCallback)
            } catch (_: Exception) {
            } finally {
                deviceCallbackRegistered = false
            }
        }
    }

    fun hasRecordPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isBluetoothHeadsetConnected(): Boolean {
        val am = audioManager ?: return false
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                outputs.any { dev ->
                    dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
                }
            } else {
                @Suppress("DEPRECATION")
                am.isBluetoothScoOn || am.isBluetoothA2dpOn
            }
        } catch (_: Exception) {
            false
        }
    }

    fun isExternalHeadsetConnected(): Boolean {
        val am = audioManager ?: return false
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                outputs.any { dev ->
                    dev.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                        dev.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                        dev.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                        dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
                }
            } else {
                @Suppress("DEPRECATION")
                am.isWiredHeadsetOn || am.isBluetoothScoOn || am.isBluetoothA2dpOn
            }
        } catch (_: Exception) {
            false
        }
    }

    fun isUsingBuiltInSpeaker(): Boolean {
        if (isExternalHeadsetConnected()) return false
        val am = audioManager ?: return preferSpeakerphone
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val commDev = am.communicationDevice
                if (commDev != null) {
                    commDev.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                } else {
                    preferSpeakerphone
                }
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn
            }
        } catch (_: Exception) {
            preferSpeakerphone
        }
    }

    fun currentAudioRouteLabel(): String {
        if (isBluetoothHeadsetConnected()) return "Bluetooth"
        if (isExternalHeadsetConnected()) return "Headset"
        return if (isUsingBuiltInSpeaker()) "Speaker" else "Earpiece"
    }

    private fun effectivePlaybackEndMs(now: Long): Long {
        val pendingBytes = queuedPlaybackBytes.get().toInt().coerceAtLeast(0)
        val queueEnd = if (pendingBytes > 0) {
            val pendingMs = EchoGuardHelper.computePcmDurationMs(pendingBytes, SAMPLE_RATE_OUT)
            now + HAL_OUTPUT_LATENCY_MS + pendingMs
        } else {
            0L
        }
        return max(playbackDrainEndTimeMs, queueEnd)
    }

    fun isPlaybackActiveNow(): Boolean {
        val now = SystemClock.elapsedRealtime()
        return queuedPlaybackBytes.get() > 0L || (playbackDrainEndTimeMs > 0L && now < playbackDrainEndTimeMs)
    }

    fun echoTailGuardMs(): Long {
        return EchoGuardHelper.computeEchoTailGuardMs(
            isBuiltInSpeaker = isUsingBuiltInSpeaker(),
            isExternalHeadset = isExternalHeadsetConnected(),
            hasHardwareAec = isHardwareAecActive
        )
    }

    fun isEchoGateActive(): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (now < chimeSuppressUntilMs) return true
        val effectiveEnd = effectivePlaybackEndMs(now)
        if (effectiveEnd <= 0L) return false
        return now < (effectiveEnd + echoTailGuardMs())
    }

    fun remainingEchoGateMs(): Long {
        val now = SystemClock.elapsedRealtime()
        val effectiveEnd = effectivePlaybackEndMs(now)
        val playbackGateUntil = if (effectiveEnd > 0L) (effectiveEnd + echoTailGuardMs()) else 0L
        val gateUntil = max(playbackGateUntil, chimeSuppressUntilMs)
        return (gateUntil - now).coerceAtLeast(0L)
    }

    fun clearMicMuteAndResume() {
        isMuted = false
        focusPausedBySystem = false
        vadResetRequested = true
    }

    fun resetVadState() {
        vadResetRequested = true
    }

    fun requestAudioFocus(): Boolean {
        val am = audioManager ?: return false
        if (hasAudioFocus) return true
        return try {
            val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attrs)
                    .setAcceptsDelayedFocusGain(false)
                    .setWillPauseWhenDucked(false)
                    .setOnAudioFocusChangeListener(focusChangeListener)
                    .build()
                focusRequest = req
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    focusChangeListener,
                    AudioManager.STREAM_VOICE_CALL,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                )
            }
            hasAudioFocus = (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
            hasAudioFocus
        } catch (_: Exception) {
            false
        }
    }

    fun abandonAudioFocus() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { am.abandonAudioFocusRequest(it) }
                focusRequest = null
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(focusChangeListener)
            }
        } catch (_: Exception) {
        } finally {
            hasAudioFocus = false
            focusPausedBySystem = false
        }
    }

    fun configureVoiceCommunicationRouting(speakerEnabled: Boolean) {
        preferSpeakerphone = speakerEnabled
        val am = audioManager ?: return
        try {
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            val btConnected = isBluetoothHeadsetConnected()
            val headsetConnected = isExternalHeadsetConnected()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val available = am.availableCommunicationDevices
                val chosen = if (headsetConnected) {
                    available.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLE_HEADSET }
                        ?: available.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
                        ?: available.firstOrNull { it.type == AudioDeviceInfo.TYPE_USB_HEADSET }
                        ?: available.firstOrNull { it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET }
                } else {
                    val targetType = if (speakerEnabled) {
                        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    } else {
                        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                    }
                    available.firstOrNull { it.type == targetType }
                }

                if (chosen != null) {
                    am.setCommunicationDevice(chosen)
                } else if (!speakerEnabled && !headsetConnected) {
                    am.clearCommunicationDevice()
                }
            }

            // Ensure Bluetooth SCO voice uplink is active on Android < 12 and OEM devices that require it
            if (btConnected && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                try {
                    @Suppress("DEPRECATION")
                    if (!bluetoothScoStarted) {
                        am.startBluetoothSco()
                        am.isBluetoothScoOn = true
                        bluetoothScoStarted = true
                    }
                } catch (_: Exception) {
                }
            } else if (!btConnected && bluetoothScoStarted) {
                stopBluetoothScoSafely()
            }

            if (headsetConnected) {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = false
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = speakerEnabled
            }
        } catch (_: Exception) {
        }
    }

    private fun stopBluetoothScoSafely() {
        val am = audioManager ?: return
        try {
            @Suppress("DEPRECATION")
            am.isBluetoothScoOn = false
            @Suppress("DEPRECATION")
            am.stopBluetoothSco()
        } catch (_: Exception) {
        } finally {
            bluetoothScoStarted = false
        }
    }

    fun setSpeakerphone(enabled: Boolean) {
        configureVoiceCommunicationRouting(enabled)
        routeChangedCallback?.invoke(currentAudioRouteLabel())
    }

    fun playMicToggleSound(isMicOn: Boolean) {
        chimeSuppressUntilMs = max(chimeSuppressUntilMs, SystemClock.elapsedRealtime() + 200L)
        scope.launch(Dispatchers.IO) {
            var tg: ToneGenerator? = null
            try {
                tg = ToneGenerator(AudioManager.STREAM_VOICE_CALL, 65)
                if (isMicOn) {
                    tg.startTone(ToneGenerator.TONE_PROP_BEEP, 75)
                    delay(85L)
                    tg.startTone(ToneGenerator.TONE_PROP_BEEP2, 90)
                    delay(110L)
                } else {
                    tg.startTone(ToneGenerator.TONE_PROP_BEEP2, 75)
                    delay(85L)
                    tg.startTone(ToneGenerator.TONE_PROP_BEEP, 90)
                    delay(110L)
                }
            } catch (_: Exception) {
            } finally {
                try { tg?.release() } catch (_: Exception) {}
            }
        }
    }

    fun playUiChime(isStart: Boolean) {
        playMicToggleSound(isStart)
    }

    @SuppressLint("MissingPermission")
    private fun createValidatedAudioRecord(preferredStartIndex: Int = 0): Pair<AudioRecord, String>? {
        if (!hasRecordPermission()) return null
        try {
            audioManager?.mode = AudioManager.MODE_IN_COMMUNICATION
        } catch (_: Exception) {
        }

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE_IN,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return null
        val bufferSize = max(minBuf * 2, 4096)

        val candidates = listOf(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION to "HD Voice AEC",
            MediaRecorder.AudioSource.VOICE_RECOGNITION to "Voice Recog",
            MediaRecorder.AudioSource.MIC to "Direct Mic"
        )

        for (offset in candidates.indices) {
            val idx = (preferredStartIndex + offset) % candidates.size
            val (src, label) = candidates[idx]
            var candidate: AudioRecord? = null
            try {
                candidate = AudioRecord(
                    src,
                    SAMPLE_RATE_IN,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
                if (candidate.state == AudioRecord.STATE_INITIALIZED) {
                    activeRecordSessionId = candidate.audioSessionId
                    activeMicSourceLabel = label
                    attachHardwareAudioEffects(candidate.audioSessionId)
                    return candidate to label
                }
            } catch (_: Exception) {
            }
            try { candidate?.release() } catch (_: Exception) {}
        }
        return null
    }

    private fun attachHardwareAudioEffects(sessionId: Int) {
        releaseHardwareAudioEffects()
        try {
            if (AcousticEchoCanceler.isAvailable()) {
                val aec = AcousticEchoCanceler.create(sessionId)
                if (aec != null) {
                    aec.enabled = true
                    echoCanceler = aec
                    isHardwareAecActive = aec.enabled
                }
            }
        } catch (_: Exception) {
            isHardwareAecActive = false
        }
        try {
            if (NoiseSuppressor.isAvailable()) {
                val ns = NoiseSuppressor.create(sessionId)
                if (ns != null) {
                    ns.enabled = true
                    noiseSuppressor = ns
                    isHardwareNsActive = ns.enabled
                }
            }
        } catch (_: Exception) {
            isHardwareNsActive = false
        }
        try {
            if (AutomaticGainControl.isAvailable()) {
                val agc = AutomaticGainControl.create(sessionId)
                if (agc != null) {
                    agc.enabled = true
                    automaticGainControl = agc
                    isHardwareAgcActive = agc.enabled
                }
            }
        } catch (_: Exception) {
            isHardwareAgcActive = false
        }
    }

    private fun releaseHardwareAudioEffects() {
        try { echoCanceler?.release() } catch (_: Exception) {}
        echoCanceler = null
        isHardwareAecActive = false
        try { noiseSuppressor?.release() } catch (_: Exception) {}
        noiseSuppressor = null
        isHardwareNsActive = false
        try { automaticGainControl?.release() } catch (_: Exception) {}
        automaticGainControl = null
        isHardwareAgcActive = false
    }

    fun startRecording(
        onAudioChunk: (ByteArray) -> Unit,
        onAmplitude: (Float) -> Unit,
        onError: (String) -> Unit = {},
        onUserSpeechStart: (avgEnergy: Float) -> Unit = {},
        onUserSpeechPause: (avgEnergy: Float) -> Unit = {},
        onUserSpeechTurnEnded: () -> Unit = {},
        onUserVoiceActivityChanged: (Boolean) -> Unit = {},
        onAudioRouteChanged: (String) -> Unit = {},
        onMicSourceChanged: (String) -> Unit = {},
        allowHeadsetBargeIn: () -> Boolean = { true }
    ) {
        if (!hasRecordPermission()) {
            onError("Microphone permission (RECORD_AUDIO) is not granted")
            return
        }

        stopRecordingOnly()
        focusPausedBySystem = false
        routeChangedCallback = onAudioRouteChanged
        registerRouteWatcherIfNeeded()
        requestAudioFocus()
        configureVoiceCommunicationRouting(preferSpeakerphone)
        onAudioRouteChanged(currentAudioRouteLabel())

        recordJob = scope.launch(Dispatchers.IO) {
            var sourceIndex = 0
            var created = createValidatedAudioRecord(sourceIndex)
            if (created == null) {
                isRecording = false
                onError("Unable to initialize microphone hardware (busy or unavailable)")
                return@launch
            }
            var recorder = created.first
            audioRecord = recorder
            onMicSourceChanged(created.second)

            val chunkBytes = ByteArray(1280) // 40ms frame at 16kHz 16-bit mono
            var consecutiveReadErrors = 0
            var consecutiveZeroFrames = 0
            var selfHealAttempts = 0

            // Studio DSP 1st-Order High-Pass DC Blocker state (removes fan rumble & DC hum)
            var prevInSample = 0f
            var prevOutSample = 0f

            // Speech-Gated Pre-Roll Uplink State Machine:
            val preRollBuffer = ArrayDeque<ByteArray>(PRE_ROLL_FRAME_COUNT + 2)
            var isUplinkOpenForUtterance = false
            var isUserSpeakingNow = false
            var voicedFramesStreak = 0
            var silentFramesSinceVoice = 0
            var pauseCallbackFiredForUtterance = false
            var bargeInStreak = 0
            var utteranceEnergySum = 0f
            var utteranceEnergyCount = 0
            var ambientNoiseFloor = 0.010f
            var lastVoiceActivityNotified = false

            fun notifyVoiceActivity(active: Boolean) {
                if (lastVoiceActivityNotified != active) {
                    lastVoiceActivityNotified = active
                    onUserVoiceActivityChanged(active)
                }
            }

            fun resetLocalVad() {
                preRollBuffer.clear()
                isUplinkOpenForUtterance = false
                isUserSpeakingNow = false
                voicedFramesStreak = 0
                silentFramesSinceVoice = 0
                pauseCallbackFiredForUtterance = false
                bargeInStreak = 0
                utteranceEnergySum = 0f
                utteranceEnergyCount = 0
                notifyVoiceActivity(false)
            }

            try {
                recorder.startRecording()
                if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    onError("Microphone failed to enter recording state")
                    return@launch
                }
                isRecording = true

                while (isActive && isRecording) {
                    if (vadResetRequested) {
                        vadResetRequested = false
                        resetLocalVad()
                    }

                    if (isMuted || focusPausedBySystem) {
                        resetLocalVad()
                        consecutiveZeroFrames = 0
                        onAmplitude(0f)
                        delay(70L)
                        continue
                    }

                    val read = recorder.read(chunkBytes, 0, chunkBytes.size)
                    if (read > 0) {
                        consecutiveReadErrors = 0

                        // Studio DSP Pass 1: High-Pass DC Blocker + RMS energy measurement
                        val processed = ByteArray(read)
                        var sumSq = 0.0
                        var samples = 0
                        var peakAbs = 0
                        var i = 0
                        while (i + 1 < read) {
                            val lo = chunkBytes[i].toInt() and 0xFF
                            val hi = chunkBytes[i + 1].toInt()
                            val rawSample = ((hi shl 8) or lo).toShort().toFloat()
                            val hp = rawSample - prevInSample + 0.985f * prevOutSample
                            prevInSample = rawSample
                            prevOutSample = hp
                            val clamped = hp.toInt().coerceIn(-32768, 32767)
                            val absVal = if (clamped < 0) -clamped else clamped
                            if (absVal > peakAbs) peakAbs = absVal
                            sumSq += (clamped * clamped).toDouble()
                            processed[i] = (clamped and 0xFF).toByte()
                            processed[i + 1] = ((clamped shr 8) and 0xFF).toByte()
                            samples++
                            i += 2
                        }
                        val rms = if (samples > 0) sqrt(sumSq / samples) else 0.0

                        // DEAD-MIC / ZERO-PCM HARDWARE SELF-HEALING WATCHDOG:
                        // If OEM audio HAL delivers 35 consecutive all-zero frames (~1.4s), auto-cycle AudioSource!
                        if (peakAbs == 0) {
                            consecutiveZeroFrames++
                            if (consecutiveZeroFrames >= 35 && selfHealAttempts < 2) {
                                consecutiveZeroFrames = 0
                                selfHealAttempts++
                                sourceIndex = (sourceIndex + 1) % 3
                                try { recorder.stop() } catch (_: Exception) {}
                                try { recorder.release() } catch (_: Exception) {}
                                val healed = createValidatedAudioRecord(sourceIndex)
                                if (healed != null) {
                                    recorder = healed.first
                                    audioRecord = recorder
                                    recorder.startRecording()
                                    onMicSourceChanged("${healed.second} (Auto-Fixed)")
                                }
                                continue
                            }
                        } else {
                            consecutiveZeroFrames = 0
                        }

                        // Soft-speech adaptive gain pre-amp (boosts quiet voices cleanly without clipping!)
                        val boostGain = when {
                            rms in 85.0..650.0 && peakAbs < 16000 -> 1.65f
                            rms in 650.0..1500.0 && peakAbs < 22000 -> 1.30f
                            else -> 1.0f
                        }
                        if (boostGain > 1.01f) {
                            var j = 0
                            while (j + 1 < read) {
                                val lo = processed[j].toInt() and 0xFF
                                val hi = processed[j + 1].toInt()
                                val s = ((hi shl 8) or lo).toShort().toFloat()
                                val boosted = (s * boostGain).toInt().coerceIn(-32768, 32767)
                                processed[j] = (boosted and 0xFF).toByte()
                                processed[j + 1] = ((boosted shr 8) and 0xFF).toByte()
                                j += 2
                            }
                        }

                        val normAmp = ((rms * boostGain) / 5000.0).toFloat().coerceIn(0f, 1f)

                        // PLAYBACK-AWARE ECHO GATE + GEMINI-STYLE SMART BARGE-IN:
                        if (isEchoGateActive()) {
                            preRollBuffer.clear()
                            isUplinkOpenForUtterance = false
                            isUserSpeakingNow = false
                            voicedFramesStreak = 0
                            silentFramesSinceVoice = 0
                            pauseCallbackFiredForUtterance = false
                            notifyVoiceActivity(false)

                            if (allowHeadsetBargeIn() && isPlaybackActiveNow()) {
                                val onBuiltInSpeaker = isUsingBuiltInSpeaker()
                                val bargeThreshold = if (onBuiltInSpeaker) {
                                    // Speakerphone double-talk protection: requires strong close-mic voice above speaker output
                                    max(0.42f, currentPlaybackRms * 1.48f).coerceAtMost(0.68f)
                                } else {
                                    // Bluetooth / Wired headset / Earpiece: instant effortless barge-in
                                    max(0.18f, ambientNoiseFloor * 3.0f).coerceAtMost(0.38f)
                                }
                                val requiredFrames = if (onBuiltInSpeaker) 5 else 3
                                if (normAmp >= bargeThreshold) {
                                    bargeInStreak++
                                    if (bargeInStreak >= requiredFrames) {
                                        bargeInStreak = 0
                                        flushPlayback(immediateReopen = true)
                                        isUplinkOpenForUtterance = true
                                        isUserSpeakingNow = true
                                        notifyVoiceActivity(true)
                                        onUserSpeechStart(normAmp)
                                        onAudioChunk(processed)
                                        onAmplitude(normAmp)
                                    }
                                } else {
                                    bargeInStreak = 0
                                }
                            } else {
                                bargeInStreak = 0
                            }
                            continue
                        }

                        // Echo gate is OPEN (Suzy is listening cleanly)
                        bargeInStreak = 0
                        onAmplitude(normAmp)

                        val speechThreshold = max(0.020f, ambientNoiseFloor * 2.05f).coerceIn(0.020f, 0.15f)

                        if (normAmp >= speechThreshold) {
                            voicedFramesStreak++
                            silentFramesSinceVoice = 0
                            pauseCallbackFiredForUtterance = false
                            utteranceEnergySum += normAmp
                            utteranceEnergyCount++

                            if (!isUplinkOpenForUtterance) {
                                preRollBuffer.addLast(processed)
                                while (preRollBuffer.size > PRE_ROLL_FRAME_COUNT) preRollBuffer.removeFirst()

                                if (voicedFramesStreak >= 2 || normAmp >= speechThreshold * 1.60f) {
                                    isUplinkOpenForUtterance = true
                                    isUserSpeakingNow = true
                                    notifyVoiceActivity(true)
                                    val avg = if (utteranceEnergyCount > 0) utteranceEnergySum / utteranceEnergyCount else normAmp
                                    onUserSpeechStart(avg)
                                    while (preRollBuffer.isNotEmpty()) {
                                        onAudioChunk(preRollBuffer.removeFirst())
                                    }
                                }
                            } else {
                                if (!isUserSpeakingNow) {
                                    isUserSpeakingNow = true
                                    notifyVoiceActivity(true)
                                    val avg = if (utteranceEnergyCount > 0) utteranceEnergySum / utteranceEnergyCount else normAmp
                                    onUserSpeechStart(avg)
                                }
                                onAudioChunk(processed)
                            }
                        } else {
                            voicedFramesStreak = 0
                            if (!isUplinkOpenForUtterance) {
                                // Quiet room: adapt noise floor slowly and keep rolling 400ms pre-roll ONLY
                                ambientNoiseFloor = (ambientNoiseFloor * 0.96f + normAmp * 0.04f).coerceIn(0.005f, 0.060f)
                                preRollBuffer.addLast(processed)
                                while (preRollBuffer.size > PRE_ROLL_FRAME_COUNT) preRollBuffer.removeFirst()
                            } else {
                                // User paused or finished speaking: stream clean quiet tail
                                silentFramesSinceVoice++
                                onAudioChunk(processed)

                                // At ~680ms (17 frames), notify UI "Thinking..."
                                if (!pauseCallbackFiredForUtterance && silentFramesSinceVoice >= 17) {
                                    pauseCallbackFiredForUtterance = true
                                    isUserSpeakingNow = false
                                    notifyVoiceActivity(false)
                                    val avg = if (utteranceEnergyCount > 0) utteranceEnergySum / utteranceEnergyCount else 0f
                                    utteranceEnergySum = 0f
                                    utteranceEnergyCount = 0
                                    onUserSpeechPause(avg)
                                }

                                // At ~1000ms (25 frames), close uplink cleanly and send ONE audioStreamEnd
                                if (silentFramesSinceVoice >= 25) {
                                    isUplinkOpenForUtterance = false
                                    isUserSpeakingNow = false
                                    silentFramesSinceVoice = 0
                                    pauseCallbackFiredForUtterance = false
                                    preRollBuffer.clear()
                                    notifyVoiceActivity(false)
                                    onUserSpeechTurnEnded()
                                }
                            }
                        }
                    } else if (read < 0) {
                        consecutiveReadErrors++
                        if (consecutiveReadErrors >= 10) {
                            onError("Microphone stream interrupted (code $read)")
                            break
                        }
                        delay(50L)
                    }
                }
            } catch (e: Exception) {
                if (isActive) {
                    onError("Microphone error: ${e.message ?: "Stream stopped"}")
                }
            } finally {
                isRecording = false
                notifyVoiceActivity(false)
                try { recorder.stop() } catch (_: Exception) {}
                try { recorder.release() } catch (_: Exception) {}
                if (audioRecord === recorder) {
                    audioRecord = null
                }
                releaseHardwareAudioEffects()
            }
        }
    }

    private fun stopRecordingOnly() {
        isRecording = false
        recordJob?.cancel()
        recordJob = null
        try { audioRecord?.stop() } catch (_: Exception) {}
        try { audioRecord?.release() } catch (_: Exception) {}
        audioRecord = null
        activeRecordSessionId = AudioManager.AUDIO_SESSION_ID_GENERATE
        releaseHardwareAudioEffects()
    }

    fun startPlayback() {
        registerRouteWatcherIfNeeded()
        ensurePlaybackTrackInitialized()
        if (playbackJob == null || playbackJob?.isActive != true) {
            val ch = Channel<Pair<Long, ByteArray>>(Channel.UNLIMITED)
            playbackChannel = ch
            playbackJob = scope.launch(Dispatchers.IO) {
                for ((epoch, pcm) in ch) {
                    if (epoch != playbackEpoch) {
                        if (queuedPlaybackBytes.addAndGet(-pcm.size.toLong()) < 0L) queuedPlaybackBytes.set(0L)
                        continue
                    }
                    writePcmToTrackBlocking(pcm)
                    if (queuedPlaybackBytes.addAndGet(-pcm.size.toLong()) < 0L) queuedPlaybackBytes.set(0L)
                }
            }
        }
    }

    private fun ensurePlaybackTrackInitialized(): AudioTrack? {
        synchronized(playbackLock) {
            if (audioTrack != null && audioTrack?.state == AudioTrack.STATE_INITIALIZED) {
                try {
                    if (audioTrack?.playState != AudioTrack.PLAYSTATE_PLAYING) {
                        audioTrack?.play()
                    }
                } catch (_: Exception) {
                }
                return audioTrack
            }
            try { audioTrack?.release() } catch (_: Exception) {}
            audioTrack = null

            try {
                audioManager?.mode = AudioManager.MODE_IN_COMMUNICATION
            } catch (_: Exception) {
            }

            val minBuf = AudioTrack.getMinBufferSize(
                SAMPLE_RATE_OUT,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val bufSize = max(minBuf * 2, 8192)
            return try {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val format = AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE_OUT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
                val builder = AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(bufSize)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                if (activeRecordSessionId > 0) {
                    builder.setSessionId(activeRecordSessionId)
                }
                val track = builder.build()
                if (track.state == AudioTrack.STATE_INITIALIZED) {
                    track.play()
                    audioTrack = track
                    track
                } else {
                    track.release()
                    null
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun writePcmToTrackBlocking(pcmBytes: ByteArray) {
        val track = ensurePlaybackTrackInitialized() ?: return
        try {
            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                track.play()
            }
            val now = SystemClock.elapsedRealtime()
            val chunkMs = EchoGuardHelper.computePcmDurationMs(pcmBytes.size, SAMPLE_RATE_OUT)
            playbackDrainEndTimeMs = max(now + HAL_OUTPUT_LATENCY_MS, playbackDrainEndTimeMs) + chunkMs
            track.write(pcmBytes, 0, pcmBytes.size)
        } catch (_: Exception) {
        }

        var sumSq = 0.0
        var samples = 0
        var i = 0
        while (i + 1 < pcmBytes.size) {
            val lo = pcmBytes[i].toInt() and 0xFF
            val hi = pcmBytes[i + 1].toInt()
            val sample = (hi shl 8) or lo
            sumSq += (sample * sample).toDouble()
            samples++
            i += 2
        }
        val rms = if (samples > 0) sqrt(sumSq / samples) else 0.0
        val amp = (rms / 8200.0).toFloat().coerceIn(0f, 1f)
        currentPlaybackRms = currentPlaybackRms * 0.65f + amp * 0.35f
        playbackAmpCallback?.invoke(amp)
    }

    fun playPcmChunk(pcmBytes: ByteArray, onAmplitude: (Float) -> Unit = {}) {
        if (pcmBytes.isEmpty()) return
        playbackAmpCallback = onAmplitude

        val now = SystemClock.elapsedRealtime()
        val chunkMs = EchoGuardHelper.computePcmDurationMs(pcmBytes.size, SAMPLE_RATE_OUT)
        playbackDrainEndTimeMs = max(now + HAL_OUTPUT_LATENCY_MS, playbackDrainEndTimeMs) + chunkMs

        if (playbackChannel == null || playbackJob?.isActive != true) {
            startPlayback()
        }
        queuedPlaybackBytes.addAndGet(pcmBytes.size.toLong())
        playbackChannel?.trySend(playbackEpoch to pcmBytes)
    }

    fun flushPlayback(immediateReopen: Boolean = false) {
        playbackEpoch++
        val ch = playbackChannel
        if (ch != null) {
            while (ch.tryReceive().isSuccess) {
                // Discard all stale queued chunks immediately
            }
        }
        queuedPlaybackBytes.set(0L)
        val now = SystemClock.elapsedRealtime()
        playbackDrainEndTimeMs = if (immediateReopen) 0L else (now + 90L)
        currentPlaybackRms = 0f
        vadResetRequested = true
        synchronized(playbackLock) {
            val track = audioTrack ?: return
            try {
                track.pause()
                track.flush()
                track.play()
            } catch (_: Exception) {
            }
        }
    }

    fun releaseAll() {
        playbackEpoch++
        focusPausedBySystem = false
        playbackDrainEndTimeMs = 0L
        chimeSuppressUntilMs = 0L
        currentPlaybackRms = 0f
        queuedPlaybackBytes.set(0L)
        playbackAmpCallback = null
        routeChangedCallback = null
        unregisterRouteWatcher()
        stopRecordingOnly()
        try { playbackChannel?.close() } catch (_: Exception) {}
        playbackChannel = null
        playbackJob?.cancel()
        playbackJob = null
        synchronized(playbackLock) {
            try { audioTrack?.pause() } catch (_: Exception) {}
            try { audioTrack?.flush() } catch (_: Exception) {}
            try { audioTrack?.stop() } catch (_: Exception) {}
            try { audioTrack?.release() } catch (_: Exception) {}
            audioTrack = null
        }
        stopBluetoothScoSafely()
        try {
            audioManager?.let { am ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    am.clearCommunicationDevice()
                }
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = false
                am.mode = AudioManager.MODE_NORMAL
            }
        } catch (_: Exception) {
        }
        abandonAudioFocus()
    }
}
