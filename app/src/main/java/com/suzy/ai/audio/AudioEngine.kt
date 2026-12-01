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
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.sqrt

class AudioEngine(
    private val context: Context,
    private val scope: CoroutineScope
) {
    companion object {
        const val SAMPLE_RATE_IN = 16000
        const val SAMPLE_RATE_OUT = 24000
    }

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    @Volatile
    var isMuted: Boolean = false

    @Volatile
    var isRecording: Boolean = false
        private set

    @Volatile
    private var focusPausedBySystem: Boolean = false

    private var recordJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null

    private var audioTrack: AudioTrack? = null
    private val playbackLock = Any()

    private var focusRequest: AudioFocusRequest? = null
    private var hasAudioFocus: Boolean = false

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                focusPausedBySystem = true
                isMuted = true
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                focusPausedBySystem = true
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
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

    fun requestAudioFocus(): Boolean {
        val am = audioManager ?: return false
        if (hasAudioFocus) return true
        return try {
            val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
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
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE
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

    fun setSpeakerphone(enabled: Boolean) {
        val am = audioManager ?: return
        try {
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val targetType = if (enabled) {
                    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                } else {
                    AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                }
                val device = am.availableCommunicationDevices.firstOrNull { it.type == targetType }
                if (device != null) {
                    am.setCommunicationDevice(device)
                } else if (!enabled) {
                    am.clearCommunicationDevice()
                }
            }
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = enabled
        } catch (_: Exception) {
        }
    }

    fun playMicToggleSound(isMicOn: Boolean) {
        scope.launch(Dispatchers.IO) {
            var tg: ToneGenerator? = null
            try {
                tg = ToneGenerator(AudioManager.STREAM_MUSIC, 80)
                if (isMicOn) {
                    tg.startTone(ToneGenerator.TONE_PROP_BEEP, 90)
                    delay(100L)
                    tg.startTone(ToneGenerator.TONE_PROP_BEEP2, 125)
                    delay(140L)
                } else {
                    tg.startTone(ToneGenerator.TONE_PROP_BEEP2, 90)
                    delay(100L)
                    tg.startTone(ToneGenerator.TONE_PROP_BEEP, 125)
                    delay(140L)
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
        try {
            if (AcousticEchoCanceler.isAvailable()) {
                echoCanceler?.release()
                echoCanceler = AcousticEchoCanceler.create(sessionId)?.apply {
                    enabled = true
                }
            }
        } catch (_: Exception) {
        }
        try {
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor?.release()
                noiseSuppressor = NoiseSuppressor.create(sessionId)?.apply {
                    enabled = true
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseHardwareAudioEffects() {
        try { echoCanceler?.release() } catch (_: Exception) {}
        echoCanceler = null
        try { noiseSuppressor?.release() } catch (_: Exception) {}
        noiseSuppressor = null
    }

    fun startRecording(
        onAudioChunk: (ByteArray) -> Unit,
        onAmplitude: (Float) -> Unit,
        onError: (String) -> Unit = {},
        onUserSpeechStart: (avgEnergy: Float) -> Unit = {},
        onUserSpeechPause: (avgEnergy: Float) -> Unit = {}
    ) {
        if (!hasRecordPermission()) {
            onError("Microphone permission (RECORD_AUDIO) is not granted")
            return
        }

        stopRecordingOnly()
        requestAudioFocus()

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

            // Natural conversational VAD state (for fast barge-in & smooth Thinking indicator)
            var isUserSpeakingNow = false
            var voicedFramesStreak = 0
            var silentFramesStreak = 0
            var utteranceEnergySum = 0f
            var utteranceEnergyCount = 0

            try {
                recorder.startRecording()
                if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    onError("Microphone failed to enter recording state")
                    return@launch
                }
                isRecording = true

                while (isActive && isRecording) {
                    if (isMuted || focusPausedBySystem) {
                        isUserSpeakingNow = false
                        voicedFramesStreak = 0
                        silentFramesStreak = 0
                        onAmplitude(0f)
                        delay(80L)
                        continue
                    }

                    val read = recorder.read(chunkBytes, 0, chunkBytes.size)
                    if (read > 0) {
                        consecutiveReadErrors = 0
                        val copy = chunkBytes.copyOf(read)
                        onAudioChunk(copy)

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
                        val normAmp = (rms / 7200.0).toFloat().coerceIn(0f, 1f)
                        onAmplitude(normAmp)

                        // Hysteresis speech detection (40ms per frame):
                        // ~160ms sustained speech to trigger speech-start, ~720ms quiet to signal turn pause
                        if (normAmp >= 0.085f) {
                            voicedFramesStreak++
                            silentFramesStreak = 0
                            utteranceEnergySum += normAmp
                            utteranceEnergyCount++
                            if (!isUserSpeakingNow && voicedFramesStreak >= 4) {
                                isUserSpeakingNow = true
                                val avg = if (utteranceEnergyCount > 0) utteranceEnergySum / utteranceEnergyCount else normAmp
                                onUserSpeechStart(avg)
                            }
                        } else {
                            voicedFramesStreak = 0
                            if (isUserSpeakingNow) {
                                silentFramesStreak++
                                if (silentFramesStreak >= 18) { // ~720ms natural pause
                                    isUserSpeakingNow = false
                                    silentFramesStreak = 0
                                    val avg = if (utteranceEnergyCount > 0) utteranceEnergySum / utteranceEnergyCount else 0f
                                    utteranceEnergySum = 0f
                                    utteranceEnergyCount = 0
                                    onUserSpeechPause(avg)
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
        synchronized(playbackLock) {
            if (audioTrack != null && audioTrack?.state == AudioTrack.STATE_INITIALIZED) {
                try {
                    if (audioTrack?.playState != AudioTrack.PLAYSTATE_PLAYING) {
                        audioTrack?.play()
                    }
                } catch (_: Exception) {
                }
                return
            }
            try { audioTrack?.release() } catch (_: Exception) {}
            audioTrack = null

            val minBuf = AudioTrack.getMinBufferSize(
                SAMPLE_RATE_OUT,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val bufSize = max(minBuf * 2, 8192)
            try {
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
                } else {
                    track.release()
                }
            } catch (_: Exception) {
            }
        }
    }

    fun playPcmChunk(pcmBytes: ByteArray, onAmplitude: (Float) -> Unit = {}) {
        if (pcmBytes.isEmpty()) return
        synchronized(playbackLock) {
            if (audioTrack == null || audioTrack?.state != AudioTrack.STATE_INITIALIZED) {
                startPlayback()
            }
            val track = audioTrack ?: return
            try {
                if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                    track.play()
                }
                track.write(pcmBytes, 0, pcmBytes.size)
            } catch (_: Exception) {
            }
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
        onAmplitude((rms / 8200.0).toFloat().coerceIn(0f, 1f))
    }

    fun flushPlayback() {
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
        stopRecordingOnly()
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
