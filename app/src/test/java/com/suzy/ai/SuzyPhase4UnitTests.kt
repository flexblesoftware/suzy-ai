package com.suzy.ai

import com.suzy.ai.audio.EchoGuardHelper
import com.suzy.ai.brain.JarvisMacroEngine
import com.suzy.ai.brain.SuzyEmotionEngine
import com.suzy.ai.brain.SuzyPersonalityEngine
import com.suzy.ai.brain.UserEmotion
import com.suzy.ai.data.DataBackupManager
import com.suzy.ai.data.SuzySettings
import com.suzy.ai.security.BiometricAuthHelper
import com.suzy.ai.security.BiometricAvailability
import com.suzy.ai.tools.ToolRegistry
import com.suzy.ai.ui.components.sanitizeNumericPin
import com.suzy.ai.ui.components.validateNewPinPair
import androidx.biometric.BiometricManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SuzyPhase4UnitTests {

    @Test
    fun testJarvisNaturalChainSplitting() {
        val steps = JarvisMacroEngine.splitNaturalChain("flashlight on karo, dnd lagao aur 15 min timer lagao")
        assertEquals(3, steps.size)
        assertEquals("flashlight on karo", steps[0])
        assertEquals("dnd lagao", steps[1])
        assertEquals("15 min timer lagao", steps[2])
    }

    @Test
    fun testHindiMultiStepInstallAndOpenPipeline() {
        val steps = JarvisMacroEngine.splitNaturalChain("suji Play Store खोलो, मीशो ऐप डाउनलोड करो, डाउनलोड होने के बाद उसे ओपन करो")
        assertTrue(steps.any { it.contains("play store", ignoreCase = true) })
        assertTrue(steps.any { it.equals("install_and_open:meesho", ignoreCase = true) })
    }

    @Test
    fun testJarvisBuiltInProtocolExpansion() {
        val (title, steps) = JarvisMacroEngine.expandToExecutableSteps("good morning suzy", emptyList())
        assertEquals("Morning Jarvis Protocol", title)
        assertTrue(steps.size >= 4)
    }

    @Test
    fun testEmotionEngineSoftContextualDetection() {
        val tired = SuzyEmotionEngine.analyzeContext("Aaj bahut thak gaya hoon, neend aa rahi hai")
        assertEquals(UserEmotion.TIRED, tired.emotion)

        val excited = SuzyEmotionEngine.analyzeContext("Yay! Good news, main select ho gaya!")
        assertEquals(UserEmotion.EXCITED, excited.emotion)

        val sad = SuzyEmotionEngine.analyzeContext("Yaar aaj bahut udaas lag raha hai, dil theek nahi hai")
        assertEquals(UserEmotion.SAD, sad.emotion)
    }

    @Test
    fun testPersonalityPromptIncludesNaturalRulesAndReconnectGuard() {
        val settings = SuzySettings(activePersonaName = "Suzy", voiceStyle = "Natural & Warm")
        val prompt = SuzyPersonalityEngine.buildSystemInstruction(
            settings = settings,
            memories = emptyList(),
            emotionSignal = SuzyEmotionEngine.buildSignal(UserEmotion.HAPPY),
            isLiveVoiceCall = true,
            reconnectContextLines = listOf("[09:00 AM] Shahid: Hey Suzy", "[09:00 AM] Suzy: Haan bolo!")
        )
        assertTrue(prompt.contains("NATURAL FEMALE PERSONALITY"))
        assertTrue(prompt.contains("DO NOT repeat your last reply"))
        assertTrue(prompt.contains("Voice Style: Natural & Warm"))
    }

    @Test
    fun testToolRegistryIntegrity() {
        assertTrue(ToolRegistry.allTools.isNotEmpty())
        assertTrue(ToolRegistry.allTools.any { it.name == "control_flashlight" })
        assertTrue(ToolRegistry.allTools.any { it.name == "web_search" })
        assertTrue(ToolRegistry.allTools.any { it.name == "get_current_location" })
        assertTrue(ToolRegistry.allTools.any { it.name == "control_app" && it.requiresConfirmation })
    }

    @Test
    fun testBackupExcludesSecrets() {
        val dummySettings = SuzySettings(
            apiKey = "SECRET_GEMINI_KEY_123",
            groqApiKey = "SECRET_GROQ_KEY_456",
            webSearchApiKey = "SECRET_SEARCH_789",
            ownerPin = "9999",
            ownerPassphrase = "topsecret"
        )
        val json = DataBackupManager.buildSecretFreeBackupJson(
            settings = dummySettings,
            memories = emptyList(),
            tasks = emptyList(),
            notes = emptyList(),
            finance = emptyList()
        )
        assertFalse(json.contains("SECRET_GEMINI_KEY_123"))
        assertFalse(json.contains("SECRET_GROQ_KEY_456"))
        assertFalse(json.contains("SECRET_SEARCH_789"))
        assertFalse(json.contains("9999"))
        assertFalse(json.contains("topsecret"))
    }

    @Test
    fun testEchoGuardDurationAndTailTiming() {
        // 24kHz 16-bit mono = 48 bytes per ms -> 4800 bytes = 100ms
        assertEquals(100L, EchoGuardHelper.computePcmDurationMs(4800, 24000))
        // Speakerphone has longer tail guard than headset
        val speakerTail = EchoGuardHelper.computeEchoTailGuardMs(isBuiltInSpeaker = true, isExternalHeadset = false, hasHardwareAec = true)
        val headsetTail = EchoGuardHelper.computeEchoTailGuardMs(isBuiltInSpeaker = false, isExternalHeadset = true, hasHardwareAec = true)
        assertTrue(speakerTail > headsetTail)
    }

    @Test
    fun testSelfEchoTranscriptRejection() {
        val aiSaid = "Haan yaar, main bilkul theek hoon, tum batao aaj ka din kaisa raha"
        // Residual echo of Suzy's own words right after playback must be rejected
        assertTrue(EchoGuardHelper.isLikelySelfEchoTranscript("main bilkul theek hoon tum batao", aiSaid, 450L))
        // Genuine different user speech right after playback must be accepted
        assertFalse(EchoGuardHelper.isLikelySelfEchoTranscript("Mera din thoda busy tha coding mein", aiSaid, 450L))
        // Even similar words much later (after 3s) should not be rejected as echo
        assertFalse(EchoGuardHelper.isLikelySelfEchoTranscript("main bilkul theek hoon", aiSaid, 3500L))
    }

    @Test
    fun testIntraTurnAndImmediateDuplicateRepetitionDetector() {
        val repeated = "Haan yaar main bilkul theek hoon tum batao. Haan yaar main bilkul theek hoon tum batao"
        assertTrue(EchoGuardHelper.isIntraTurnSelfRepetition(repeated))

        val normal = "Haan yaar main bilkul theek hoon, aaj mausam bahut achha lag raha hai, tum kya kar rahe ho?"
        assertFalse(EchoGuardHelper.isIntraTurnSelfRepetition(normal))

        assertTrue(
            EchoGuardHelper.isImmediateDuplicateTurn(
                currentTurnTranscript = "Arre wah, ye toh bahut badhiya khabar hai!",
                previousAiTranscript = "Arre wah, ye toh bahut badhiya khabar hai!",
                msSinceLastTurnEnd = 1200L
            )
        )
        assertFalse(
            EchoGuardHelper.isImmediateDuplicateTurn(
                currentTurnTranscript = "Chalo ab next task dekhte hain",
                previousAiTranscript = "Arre wah, ye toh bahut badhiya khabar hai!",
                msSinceLastTurnEnd = 1200L
            )
        )
    }

    @Test
    fun testYouTubeHindiOpenAndSearchMerge() {
        val steps = JarvisMacroEngine.splitNaturalChain("YouTube खोलो और YouTube पर Kesariya song सर्च करो")
        assertEquals(1, steps.size)
        assertTrue(steps[0].startsWith("youtube_search_play:"))
        assertTrue(steps[0].contains("Kesariya", ignoreCase = true))
    }

    @Test
    fun testSingleCommandCommaLessMultiTaskPipeline() {
        val steps = JarvisMacroEngine.splitNaturalChain("Flashlight on karo brightness 70% karo aur YouTube kholo us par Arijit Singh song chalao")
        assertEquals(3, steps.size)
        assertEquals("Flashlight on karo", steps[0])
        assertEquals("brightness 70% karo", steps[1])
        assertTrue(steps[2].startsWith("youtube_search_play:"))
        assertTrue(steps[2].endsWith("|true"))
    }

    @Test
    fun testBiometricAvailabilityMappingAndDefaultSetting() {
        assertFalse(SuzySettings().fingerprintLockEnabled)

        val ready = BiometricAuthHelper.mapBiometricResult(BiometricManager.BIOMETRIC_SUCCESS)
        assertEquals(BiometricAvailability.AVAILABLE, ready.availability)
        assertTrue(ready.isReady)

        val notEnrolled = BiometricAuthHelper.mapBiometricResult(BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED)
        assertEquals(BiometricAvailability.NONE_ENROLLED, notEnrolled.availability)
        assertFalse(notEnrolled.isReady)

        val noHw = BiometricAuthHelper.mapBiometricResult(BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE)
        assertEquals(BiometricAvailability.NO_HARDWARE, noHw.availability)
        assertFalse(noHw.isReady)
    }

    @Test
    fun testMasterPinSanitizationAndValidation() {
        assertEquals("4829", sanitizeNumericPin("48a2-9!"))
        assertEquals("123456", sanitizeNumericPin("123456789"))
        assertEquals("PIN kam se kam 4 digits ka hona chahiye", validateNewPinPair("123", "123"))
        assertEquals("Dono PIN match nahi kar rahe", validateNewPinPair("1234", "4321"))
        assertNull(validateNewPinPair("2580", "2580"))
    }
}