package com.suzy.ai.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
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
        private const val HAL_OUTPUT_LATENCY_MS = 220L
        private const val PRE_ROLL_FRAME_COUNT = 10 // 10 x 40ms = 400ms pre-roll (zero first-word clipping)
    }

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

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
    private var preferSpeakerphone: Boolean = true

    @Volatile
    private var focusPausedBySystem: Boolean = false

    // Monotonic playback drain & echo-tail tracking (immune to wall-clock adjustments)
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

    private var recordJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var automaticGainControl: AutomaticGainControl? = null

    private var audioTrack: AudioTrack? = null
    private val playbackLock = Any()

    private var focusRequest: AudioFocusRequest? = null
    private var hasAudioFocus: Boolean = false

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
                // Do not permanently lock out user mic on transient OEM focus glitches;
                // real phone calls are handled cleanly by CallPrivacyShield.
                focusPausedBySystem = false
            }
        }
    }

    fun hasRecordPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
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
        val am = audioManager
        if (isExternalHeadsetConnected()) {
            val isBt = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && am != null) {
                    am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
                    }
                } else false
            } catch (_: Exception) { false }
            return if (isBt) "Bluetooth" else "Headset"
        }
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
            val headsetConnected = isExternalHeadsetConnected()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val available = am.availableCommunicationDevices
                val chosen = if (headsetConnected) {
                    available.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
                    }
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
                } else if (!speakerEnabled) {
                    am.clearCommunicationDevice()
                }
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

    fun setSpeakerphone(enabled: Boolean) {
        configureVoiceCommunicationRouting(enabled)
    }

    fun playMicToggleSound(isMicOn: Boolean) {
        chimeSuppressUntilMs = max(chimeSuppressUntilMs, SystemClock.elapsedRealtime() + 240L)
        scope.launch(Dispatchers.IO) {
            var tg: ToneGenerator? = null
            try {
                tg = ToneGenerator(AudioManager.STREAM_VOICE_CALL, 68)
                if (isMicOn) {
                    tg.startTone(ToneGenerator.TONE_PROP_BEEP, 80)
                    delay(90L)
                    tg.startTone(ToneGenerator.TONE_PROP_BEEP2, 100)
                    delay(120L)
                } else {
                    tg.startTone(ToneGenerator.TONE_PROP_BEEP2, 80)
                    delay(90L)
                    tg.startTone(ToneGenerator.TONE_PROP_BEEP, 100)
                    delay(120L)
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
    private fun createValidatedAudioRecord(): AudioRecord? {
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

        val sources = intArrayOf(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        )

        for (src in sources) {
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
                    attachHardwareAudioEffects(candidate.audioSessionId)
                    return candidate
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
        allowHeadsetBargeIn: () -> Boolean = { true }
    ) {
        if (!hasRecordPermission()) {
            onError("Microphone permission (RECORD_AUDIO) is not granted")
            return
        }

        stopRecordingOnly()
        focusPausedBySystem = false
        requestAudioFocus()
        configureVoiceCommunicationRouting(preferSpeakerphone)

        recordJob = scope.launch(Dispatchers.IO) {
            val recorder = createValidatedAudioRecord()
            if (recorder == null) {
                isRecording = false
                onError("Unable to initialize microphone hardware (busy or unavailable)")
                return@launch
            }
            audioRecord = recorder

            val chunkBytes = ByteArray(1280) // 40ms frame at 16kHz 16-bit mono
            var consecutiveReadErrors = 0

            // Speech-Gated Pre-Roll Uplink State Machine:
            // - Prevents idle room/fan noise from EVER triggering phantom duplicate Gemini turns
            // - Preserves 100% of user's first syllable via 400ms ring buffer pre-roll
            // - Sends a clean quiet tail (1040ms) then fires onUserSpeechTurnEnded() ONCE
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
                        onAmplitude(0f)
                        delay(80L)
                        continue
                    }

                    val read = recorder.read(chunkBytes, 0, chunkBytes.size)
                    if (read > 0) {
                        consecutiveReadErrors = 0

                        var sumSq = 0.0
                        var samples = 0
                        var i = 0
                        while (i + 1 < read) {
                            val lo = chunkBytes[i].toInt() and 0xFF
                            val hi = chunkBytes[i + 1].toInt()
                            val sample = (hi shl 8) or lo
                            sumSq += (sample * sample).toDouble()
                            samples++
                            i += 2
                        }
                        val rms = if (samples > 0) sqrt(sumSq / samples) else 0.0
                        val normAmp = (rms / 5200.0).toFloat().coerceIn(0f, 1f)

                        // STRICT PLAYBACK-AWARE ECHO GATE:
                        // While Suzy is playing audio OR within HAL + room echo decay tail,
                        // NEVER buffer or stream speaker bleed to Gemini Live!
                        if (isEchoGateActive()) {
                            preRollBuffer.clear()
                            isUplinkOpenForUtterance = false
                            isUserSpeakingNow = false
                            voicedFramesStreak = 0
                            silentFramesSinceVoice = 0
                            pauseCallbackFiredForUtterance = false

                            val onBuiltInSpeaker = isUsingBuiltInSpeaker()
                            if (onBuiltInSpeaker) {
                                bargeInStreak = 0
                            } else if (allowHeadsetBargeIn() && isPlaybackActiveNow()) {
                                val doubleTalkThreshold = max(0.22f, ambientNoiseFloor * 3.2f).coerceAtMost(0.45f)
                                if (normAmp >= doubleTalkThreshold) {
                                    bargeInStreak++
                                    if (bargeInStreak >= 4) { // 160ms sustained user voice on headset/earpiece
                                        bargeInStreak = 0
                                        flushPlayback(immediateReopen = true)
                                        isUplinkOpenForUtterance = true
                                        isUserSpeakingNow = true
                                        onUserSpeechStart(normAmp)
                                        onAudioChunk(chunkBytes.copyOf(read))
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

                        // Echo gate is OPEN (Suzy is quiet & room echo decayed)
                        bargeInStreak = 0
                        val frameCopy = chunkBytes.copyOf(read)
                        onAmplitude(normAmp)

                        val speechThreshold = max(0.022f, ambientNoiseFloor * 2.10f).coerceIn(0.022f, 0.16f)

                        if (normAmp >= speechThreshold) {
                            voicedFramesStreak++
                            silentFramesSinceVoice = 0
                            pauseCallbackFiredForUtterance = false
                            utteranceEnergySum += normAmp
                            utteranceEnergyCount++

                            if (!isUplinkOpenForUtterance) {
                                // Buffer while confirming 2 frames (80ms) of genuine speech
                                preRollBuffer.addLast(frameCopy)
                                while (preRollBuffer.size > PRE_ROLL_FRAME_COUNT) preRollBuffer.removeFirst()

                                if (voicedFramesStreak >= 2 || normAmp >= speechThreshold * 1.65f) {
                                    isUplinkOpenForUtterance = true
                                    isUserSpeakingNow = true
                                    val avg = if (utteranceEnergyCount > 0) utteranceEnergySum / utteranceEnergyCount else normAmp
                                    onUserSpeechStart(avg)
                                    // Flush complete 400ms pre-roll so the first syllable is crystal-clear
                                    while (preRollBuffer.isNotEmpty()) {
                                        onAudioChunk(preRollBuffer.removeFirst())
                                    }
                                }
                            } else {
                                if (!isUserSpeakingNow) {
                                    isUserSpeakingNow = true
                                    val avg = if (utteranceEnergyCount > 0) utteranceEnergySum / utteranceEnergyCount else normAmp
                                    onUserSpeechStart(avg)
                                }
                                onAudioChunk(frameCopy)
                            }
                        } else {
                            voicedFramesStreak = 0
                            if (!isUplinkOpenForUtterance) {
                                // Quiet room: adapt noise floor slowly and keep rolling 400ms pre-roll ONLY (send NOTHING!)
                                ambientNoiseFloor = (ambientNoiseFloor * 0.96f + normAmp * 0.04f).coerceIn(0.005f, 0.065f)
                                preRollBuffer.addLast(frameCopy)
                                while (preRollBuffer.size > PRE_ROLL_FRAME_COUNT) preRollBuffer.removeFirst()
                            } else {
                                // User just paused mid-turn or finished speaking:
                                // Stream clean quiet tail so Gemini's server VAD closes naturally
                                silentFramesSinceVoice++
                                onAudioChunk(frameCopy)

                                // At ~720ms (18 frames), notify UI "Thinking..."
                                if (!pauseCallbackFiredForUtterance && silentFramesSinceVoice >= 18) {
                                    pauseCallbackFiredForUtterance = true
                                    isUserSpeakingNow = false
                                    val avg = if (utteranceEnergyCount > 0) utteranceEnergySum / utteranceEnergyCount else 0f
                                    utteranceEnergySum = 0f
                                    utteranceEnergyCount = 0
                                    onUserSpeechPause(avg)
                                }

                                // At ~1040ms (26 frames), close uplink cleanly and send ONE audioStreamEnd
                                if (silentFramesSinceVoice >= 28) {
                                    isUplinkOpenForUtterance = false
                                    isUserSpeakingNow = false
                                    silentFramesSinceVoice = 0
                                    pauseCallbackFiredForUtterance = false
                                    preRollBuffer.clear()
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
        releaseHardwareAudioEffects()
    }

    fun startPlayback() {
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
                val track = AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(bufSize)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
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
            // Keep monotonic drain deadline accurate with HAL latency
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

    /**
     * Non-blocking enqueue: returns immediately so OkHttp WebSocket thread NEVER stalls!
     */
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
        playbackDrainEndTimeMs = if (immediateReopen) 0L else (now + 110L)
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
