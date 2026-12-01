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
     * Snappy Gemini-grade adaptive post-playback echo tail cooldown (in ms)
     * tuned per active audio route and hardware AEC state.
     */
    fun computeEchoTailGuardMs(
        isBuiltInSpeaker: Boolean,
        isExternalHeadset: Boolean,
        hasHardwareAec: Boolean
    ): Long {
        return when {
            isExternalHeadset -> 140L // Bluetooth / Wired headset: instant full-duplex turn-taking
            !isBuiltInSpeaker -> 220L // Earpiece (phone held to ear)
            hasHardwareAec -> 420L    // Speakerphone with HW AEC bound to shared session
            else -> 620L              // Speakerphone without HW AEC (safe echo decay margin)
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
        if (msSincePlaybackEnd > 2400L) return false
        val userTokens = tokenizeNormalized(userTranscript)
        val aiTokens = tokenizeNormalized(recentAiTranscript)
        if (userTokens.size < 2 || aiTokens.isEmpty()) return false

        val aiSet = aiTokens.toSet()
        val matched = userTokens.count { aiSet.contains(it) }
        val overlapRatio = matched.toFloat() / userTokens.size.toFloat()
        return overlapRatio >= 0.58f
    }

    /**
     * Detects when Gemini Live's native audio model starts repeating its own sentence a second time
     * inside the same response turn.
     */
    fun isIntraTurnSelfRepetition(liveTranscript: String): Boolean {
        val tokens = tokenizeNormalized(liveTranscript)
        if (tokens.size < 10) return false

        val maxWindow = (tokens.size / 2).coerceAtMost(10)
        for (w in maxWindow downTo 5) {
            val tail = tokens.subList(tokens.size - w, tokens.size)
            val prefixLimit = tokens.size - w
            for (start in 0..(prefixLimit - w)) {
                var matches = 0
                for (k in 0 until w) {
                    if (tokens[start + k] == tail[k]) matches++
                }
                if (matches.toFloat() / w.toFloat() >= 0.80f) {
                    return true
                }
            }
        }
        return false
    }

    /**
     * Detects when a brand-new turn repeats almost the exact same utterance Suzy just finished saying
     * within a short window without a clear reason.
     */
    fun isImmediateDuplicateTurn(
        currentTurnTranscript: String,
        previousAiTranscript: String,
        msSinceLastTurnEnd: Long
    ): Boolean {
        if (msSinceLastTurnEnd > 4200L) return false
        val cur = tokenizeNormalized(currentTurnTranscript)
        val prev = tokenizeNormalized(previousAiTranscript)
        if (cur.size < 4 || prev.size < 4) return false
        val prevSet = prev.toSet()
        val matched = cur.count { prevSet.contains(it) }
        return (matched.toFloat() / cur.size.toFloat()) >= 0.78f
    }

    private fun tokenizeNormalized(text: String): List<String> {
        return text
            .lowercase(Locale.US)
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length >= 2 }
    }
}
