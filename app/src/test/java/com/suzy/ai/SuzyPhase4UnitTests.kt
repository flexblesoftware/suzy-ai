package com.suzy.ai

import com.suzy.ai.brain.JarvisMacroEngine
import com.suzy.ai.brain.SuzyEmotionEngine
import com.suzy.ai.brain.SuzyPersonalityEngine
import com.suzy.ai.brain.UserEmotion
import com.suzy.ai.data.DataBackupManager
import com.suzy.ai.data.SuzySettings
import com.suzy.ai.tools.ToolRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
