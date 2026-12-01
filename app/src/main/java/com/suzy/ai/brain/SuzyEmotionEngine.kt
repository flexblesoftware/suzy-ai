package com.suzy.ai.brain

import java.util.Locale

enum class UserEmotion(val displayLabel: String, val accentColorHex: Long) {
    NEUTRAL("Natural", 0xFF22D3EEL),
    HAPPY("Happy", 0xFF34D399L),
    SAD("Soft Care", 0xFF818CF8L),
    ANGRY("Calm Support", 0xFFF59E0BL),
    FRUSTRATED("Patient", 0xFFFB923CL),
    EXCITED("Excited", 0xFFEC4899L),
    LONELY("Warm Company", 0xFFC084FCL),
    TIRED("Gentle", 0xFF60A5FAL),
    JOKING("Playful", 0xFF22D3EEL),
    SERIOUS("Attentive", 0xFF94A3B8L),
    RELAXED("Chill", 0xFF2DD4BFL),
    AFFECTIONATE("Warm", 0xFFF472B6L)
}

data class EmotionSignal(
    val emotion: UserEmotion,
    val confidenceLabel: String,
    val voiceDeliveryHint: String,
    val responseGuidance: String
)

object SuzyEmotionEngine {

    private val sadCues = listOf(
        "sad", "udaas", "udas", "cry", "rona", "ro raha", "depressed", "hurt", "heartbreak",
        "dil toot", "bura lag", "dukhi", "miss kar", "not okay", "theek nahi", "low feel", "akela"
    )
    private val lonelyCues = listOf(
        "lonely", "akela", "akeli", "koi nahi", "bore ho", "nobody cares", "alone", "baat karne wala koi"
    )
    private val tiredCues = listOf(
        "tired", "thak gaya", "thak gayi", "exhausted", "sleepy", "neend", "drain", "burnout",
        "sar dard", "headache", "bahut kaam", "aaj bahut thak"
    )
    private val angryCues = listOf(
        "angry", "gussa", "pissed", "furious", "dimag kharab", "dimag mat", "bakwas", "shut up",
        "chup", "irritate", "bahut gussa", "hadh ho gayi"
    )
    private val frustratedCues = listOf(
        "frustrated", "stuck", "error", "kaam nahi kar", "nahi ho raha", "fed up", "pareshan",
        "tang aa", "wtf", "kyun nahi chal", "fail ho gaya", "bar bar"
    )
    private val excitedCues = listOf(
        "excited", "yay", "woohoo", "awesome", "amazing", "jeeta", "jeet gaya", "pass ho gaya",
        "selected", "good news", "khushkhabri", "finally", "mazaa aa gaya", "crazy", "super happy"
    )
    private val happyCues = listOf(
        "happy", "khush", "great day", "maza aaya", "accha laga", "achha laga", "nice", "badiya",
        "mast", "feeling good", "sab badhiya", "awesome day"
    )
    private val jokingCues = listOf(
        "haha", "hehe", "lol", "lmao", "rofl", "joke", "mazaak", "mazak", "funny", "kidding",
        "tease", "roast", "pagal hai kya", "jhooth"
    )
    private val seriousCues = listOf(
        "serious", "important", "career", "future", "problem", "advice", "decision", "family issue",
        "interview", "exam", "paisa", "financial", "health", "doctor", "honest opinion", "sach batao"
    )
    private val affectionateCues = listOf(
        "love you", "pyaar", "pyar", "miss you", "cute", "sweet", "jaan", "baby", "darling",
        "hug", "you are the best", "tum bahut acchi", "achhi lagti", "pasand"
    )
    private val relaxedCues = listOf(
        "chill", "relax", "sukoon", "chai", "coffee", "baith", "free hoon", "aaram", "vibe", "peaceful"
    )

    /**
     * Infers a soft contextual emotion cue from recent conversation text and optional live voice energy.
     * Deliberately treats cues as tentative signals — never absolute certainty.
     */
    fun analyzeContext(
        latestUtterance: String,
        recentHistorySnippet: String = "",
        avgVoiceEnergy: Float = 0f
    ): EmotionSignal {
        val text = latestUtterance.trim().lowercase(Locale.US)
        val combined = "$text ${recentHistorySnippet.takeLast(140).lowercase(Locale.US)}".trim()

        if (text.isBlank()) {
            return buildSignal(UserEmotion.NEUTRAL, "low")
        }

        val scored = linkedMapOf<UserEmotion, Int>()
        fun score(emotion: UserEmotion, keywords: List<String>, weight: Int = 2) {
            var pts = 0
            for (kw in keywords) {
                if (text.contains(kw)) pts += weight
                else if (combined.contains(kw)) pts += 1
            }
            if (pts > 0) scored[emotion] = (scored[emotion] ?: 0) + pts
        }

        score(UserEmotion.AFFECTIONATE, affectionateCues, 3)
        score(UserEmotion.SAD, sadCues, 3)
        score(UserEmotion.LONELY, lonelyCues, 3)
        score(UserEmotion.TIRED, tiredCues, 3)
        score(UserEmotion.ANGRY, angryCues, 3)
        score(UserEmotion.FRUSTRATED, frustratedCues, 2)
        score(UserEmotion.EXCITED, excitedCues, 3)
        score(UserEmotion.JOKING, jokingCues, 2)
        score(UserEmotion.SERIOUS, seriousCues, 2)
        score(UserEmotion.HAPPY, happyCues, 2)
        score(UserEmotion.RELAXED, relaxedCues, 2)

        // Subtle acoustic cues from live mic energy (never override clear verbal intent)
        if (avgVoiceEnergy > 0.65f) {
            if (scored.containsKey(UserEmotion.EXCITED)) scored[UserEmotion.EXCITED] = scored[UserEmotion.EXCITED]!! + 1
            if (scored.containsKey(UserEmotion.ANGRY)) scored[UserEmotion.ANGRY] = scored[UserEmotion.ANGRY]!! + 1
            if (text.contains("!")) scored[UserEmotion.EXCITED] = (scored[UserEmotion.EXCITED] ?: 0) + 1
        } else if (avgVoiceEnergy in 0.04f..0.18f) {
            if (scored.containsKey(UserEmotion.TIRED)) scored[UserEmotion.TIRED] = scored[UserEmotion.TIRED]!! + 1
            if (scored.containsKey(UserEmotion.SAD)) scored[UserEmotion.SAD] = scored[UserEmotion.SAD]!! + 1
        }

        val best = scored.maxByOrNull { it.value }
        if (best == null || best.value < 2) {
            return buildSignal(UserEmotion.NEUTRAL, "low")
        }
        val confidence = if (best.value >= 5) "moderate-high" else "soft"
        return buildSignal(best.key, confidence)
    }

    fun buildSignal(emotion: UserEmotion, confidence: String = "soft"): EmotionSignal {
        return when (emotion) {
            UserEmotion.HAPPY -> EmotionSignal(
                emotion = emotion,
                confidenceLabel = confidence,
                voiceDeliveryHint = "Warm, smiling, bright conversational tone with light upbeat intonation.",
                responseGuidance = "Share their good vibe genuinely without sounding cheesy or over-the-top."
            )
            UserEmotion.SAD -> EmotionSignal(
                emotion = emotion,
                confidenceLabel = confidence,
                voiceDeliveryHint = "Soft, gentle, unhurried and comforting feminine voice with warm pauses.",
                responseGuidance = "Listen empathetically, validate how they feel without lecturing or forcing instant positivity."
            )
            UserEmotion.ANGRY -> EmotionSignal(
                emotion = emotion,
                confidenceLabel = confidence,
                voiceDeliveryHint = "Calm, steady, grounded and non-defensive voice — avoid sounding overly chirpy.",
                responseGuidance = "Stay composed and understanding; give them space to vent without arguing or preaching."
            )
            UserEmotion.FRUSTRATED -> EmotionSignal(
                emotion = emotion,
                confidenceLabel = confidence,
                voiceDeliveryHint = "Reassuring, patient and clear tone, paced comfortably.",
                responseGuidance = "Acknowledge how annoying the situation is, then offer calm practical support if they want it."
            )
            UserEmotion.EXCITED -> EmotionSignal(
                emotion = emotion,
                confidenceLabel = confidence,
                voiceDeliveryHint = "Enthusiastic, lively, expressive pitch variation and warm energy.",
                responseGuidance = "Match their excitement naturally ('Arre wah!', 'Really?!') and celebrate the moment."
            )
            UserEmotion.LONELY -> EmotionSignal(
                emotion = emotion,
                confidenceLabel = confidence,
                voiceDeliveryHint = "Close, reassuring, unhurried warm companion tone.",
                responseGuidance = "Be genuinely present, keep the conversation flowing easily without interrogating them."
            )
            UserEmotion.TIRED -> EmotionSignal(
                emotion = emotion,
                confidenceLabel = confidence,
                voiceDeliveryHint = "Soft, low-energy soothing tone, slightly slower pace, gentle endings.",
                responseGuidance = "Keep replies short, comforting and easy to listen to — do not overwhelm with questions or tasks."
            )
            UserEmotion.JOKING -> EmotionSignal(
                emotion = emotion,
                confidenceLabel = confidence,
                voiceDeliveryHint = "Playful, amused tone with natural smile/chuckle in delivery.",
                responseGuidance = "Play along, tease lightly or drop a witty comeback — keep the banter natural."
            )
            UserEmotion.SERIOUS -> EmotionSignal(
                emotion = emotion,
                confidenceLabel = confidence,
                voiceDeliveryHint = "Composed, mature, thoughtful and steady conversational delivery.",
                responseGuidance = "Drop unnecessary teasing; be clear, grounded, honest and genuinely attentive."
            )
            UserEmotion.RELAXED -> EmotionSignal(
                emotion = emotion,
                confidenceLabel = confidence,
                voiceDeliveryHint = "Easygoing, smooth, relaxed conversational cadence.",
                responseGuidance = "Chat casually like a close friend hanging out over chai or late-night talk."
            )
            UserEmotion.AFFECTIONATE -> EmotionSignal(
                emotion = emotion,
                confidenceLabel = confidence,
                voiceDeliveryHint = "Warm, soft, slightly shy or fond feminine tone with gentle intonation.",
                responseGuidance = "Respond warmly and naturally — sweet and genuine without becoming overly theatrical."
            )
            UserEmotion.NEUTRAL -> EmotionSignal(
                emotion = emotion,
                confidenceLabel = confidence,
                voiceDeliveryHint = "Natural, warm, expressive human conversational delivery with realistic pauses.",
                responseGuidance = "Match the user's vibe and flow naturally like a real conversation."
            )
        }
    }
}
