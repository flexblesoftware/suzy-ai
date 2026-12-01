package com.suzy.ai.audio

import java.util.Locale

object EchoGuardHelper {

    /**
     * Calculates exact playback duration in milliseconds for 16-bit mono PCM audio.
     */
    fun computePcmDurationMs(byteCount: Int, sampleRateHz: Int = AudioEngine.SAMPLE_RATE_OUT): Long {
        if (byteCount <= 0 || sampleRateHz <= 0) return 0L
        val bytesPerSecond = sampleRateHz.toLong() * 2L // 16-bit mono = 2 bytes per sample
        return ((byteCount.toLong() * 1000L) / bytesPerSecond).coerceAtLeast(1L)
    }

    /**
     * Returns an adaptive post-playback echo tail cooldown (in ms) based on the active audio route
     * and whether hardware Acoustic Echo Cancellation (AEC) is active.
     */
    fun computeEchoTailGuardMs(
        isBuiltInSpeaker: Boolean,
        isExternalHeadset: Boolean,
        hasHardwareAec: Boolean
    ): Long {
        return when {
            isExternalHeadset -> 120L
            !isBuiltInSpeaker -> 220L // Earpiece (phone held to ear)
            hasHardwareAec -> 620L    // Speakerphone with HW AEC (covers HAL buffer + room reverb)
            else -> 850L              // Speakerphone without HW AEC (extra safety margin)
        }
    }

    /**
     * Defense-in-depth transcript filter: detects if an incoming ASR transcription right after
     * AI playback is actually residual acoustic echo of Suzy's own just-spoken words.
     */
    fun isLikelySelfEchoTranscript(
        userTranscript: String,
        recentAiTranscript: String,
        msSincePlaybackEnd: Long
    ): Boolean {
        if (msSincePlaybackEnd > 2200L) return false
        val userTokens = tokenizeNormalized(userTranscript)
        val aiTokens = tokenizeNormalized(recentAiTranscript)
        if (userTokens.size < 2 || aiTokens.isEmpty()) return false

        val aiSet = aiTokens.toSet()
        val matched = userTokens.count { aiSet.contains(it) }
        val overlapRatio = matched.toFloat() / userTokens.size.toFloat()
        return overlapRatio >= 0.62f
    }

    private fun tokenizeNormalized(text: String): List<String> {
        return text
            .lowercase(Locale.US)
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length >= 2 }
    }
}
