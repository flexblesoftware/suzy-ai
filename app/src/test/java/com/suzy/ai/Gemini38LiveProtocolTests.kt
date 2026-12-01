package com.suzy.ai

import com.suzy.ai.data.SuzySettings
import com.suzy.ai.network.GeminiLiveProtocol
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Gemini38LiveProtocolTests {

    private fun sampleToolDeclarations(): JSONArray = JSONArray().put(
        JSONObject().apply {
            put("name", "control_flashlight")
            put("description", "Turn the phone camera flashlight / torch ON or OFF.")
            put("parameters", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    put("enable", JSONObject().apply {
                        put("type", "BOOLEAN")
                    })
                })
                put("required", JSONArray().put("enable"))
            })
        }
    )

    @Test
    fun testDefaultSettingsUsesGemini38Live() {
        assertEquals("models/gemini-3.8-live", SuzySettings().modelId)
    }

    @Test
    fun testNormalizeModelIdPreservesExactModelWithoutSilentSubstitution() {
        assertEquals("models/gemini-3.8-live", GeminiLiveProtocol.normalizeModelId(""))
        assertEquals("models/gemini-3.8-live", GeminiLiveProtocol.normalizeModelId("   "))
        assertEquals("models/gemini-3.8-live", GeminiLiveProtocol.normalizeModelId("gemini-3.8-live"))
        assertEquals("models/gemini-3.8-live", GeminiLiveProtocol.normalizeModelId("models/gemini-3.8-live"))
        assertEquals(
            "models/gemini-3.8-live-extended-thinking",
            GeminiLiveProtocol.normalizeModelId("gemini-3.8-live-extended-thinking")
        )
        assertEquals(
            "models/gemini-3.8-live-extended-thinking",
            GeminiLiveProtocol.normalizeModelId("models/gemini-3.8-live-extended-thinking")
        )
        assertEquals(
            "models/gemini-2.5-flash-native-audio-preview-12-2025",
            GeminiLiveProtocol.normalizeModelId("models/gemini-2.5-flash-native-audio-preview-12-2025")
        )
    }

    @Test
    fun testBuildWsUrlTrimsApiKeyAndFormatsVersions() {
        assertEquals(
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=key",
            GeminiLiveProtocol.buildWsUrl("v1beta", " key ")
        )
        assertEquals(
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1alpha.GenerativeService.BidiGenerateContent?key=key",
            GeminiLiveProtocol.buildWsUrl("v1alpha", " key ")
        )
        assertEquals(
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=abc",
            GeminiLiveProtocol.buildWsUrl("  ", "abc")
        )
    }

    @Test
    fun testStage0PayloadForGemini38LiveOmitsThinkingConfig() {
        val stage0 = GeminiLiveProtocol.stages[0]
        assertEquals(0, stage0.stageIndex)
        assertEquals("v1beta", stage0.apiVersion)
        assertEquals("v1beta full", stage0.label)

        val payload = GeminiLiveProtocol.buildSetupPayloadJson(
            modelName = "models/gemini-3.8-live",
            voiceName = "Aoede",
            temperature = 0.88f,
            systemPrompt = "You are Suzy.",
            bargeInEnabled = true,
            stage = stage0,
            toolDeclarations = sampleToolDeclarations()
        )

        val setup = payload.getJSONObject("setup")
        assertEquals("models/gemini-3.8-live", setup.getString("model"))

        val genConfig = setup.getJSONObject("generationConfig")
        val modalities = genConfig.getJSONArray("responseModalities")
        assertEquals(1, modalities.length())
        assertEquals("AUDIO", modalities.getString(0))

        assertTrue(genConfig.has("temperature"))
        assertEquals(0.88, genConfig.getDouble("temperature"), 0.001)
        assertFalse(genConfig.has("thinkingConfig"))
        assertFalse(setup.has("thinkingConfig"))
        assertFalse(payload.toString().contains("thinkingConfig"))

        val voiceName = genConfig
            .getJSONObject("speechConfig")
            .getJSONObject("voiceConfig")
            .getJSONObject("prebuiltVoiceConfig")
            .getString("voiceName")
        assertEquals("Aoede", voiceName)

        assertTrue(setup.has("realtimeInputConfig"))
        val realtimeInputConfig = setup.getJSONObject("realtimeInputConfig")
        assertTrue(realtimeInputConfig.has("automaticActivityDetection"))
        assertEquals("START_OF_ACTIVITY_INTERRUPTS", realtimeInputConfig.getString("activityHandling"))

        assertTrue(setup.has("inputAudioTranscription"))
        assertTrue(setup.has("outputAudioTranscription"))
        assertTrue(setup.has("systemInstruction"))
        assertEquals(
            "You are Suzy.",
            setup.getJSONObject("systemInstruction").getJSONArray("parts").getJSONObject(0).getString("text")
        )
        assertTrue(setup.has("tools"))
        assertEquals(
            "control_flashlight",
            setup.getJSONArray("tools").getJSONObject(0).getJSONArray("functionDeclarations").getJSONObject(0).getString("name")
        )

        val noBargeInPayload = GeminiLiveProtocol.buildSetupPayloadJson(
            modelName = "models/gemini-3.8-live",
            voiceName = "Aoede",
            temperature = 0.88f,
            systemPrompt = "You are Suzy.",
            bargeInEnabled = false,
            stage = stage0,
            toolDeclarations = sampleToolDeclarations()
        )
        assertEquals(
            "NO_INTERRUPTION",
            noBargeInPayload.getJSONObject("setup").getJSONObject("realtimeInputConfig").getString("activityHandling")
        )
    }

    @Test
    fun testStage0PayloadForGemini38ExtendedThinkingSetsLowLevelWithoutThoughts() {
        val stage0 = GeminiLiveProtocol.stages[0]
        val payload = GeminiLiveProtocol.buildSetupPayloadJson(
            modelName = "models/gemini-3.8-live-extended-thinking",
            voiceName = "Aoede",
            temperature = 0.88f,
            systemPrompt = "You are Suzy.",
            bargeInEnabled = true,
            stage = stage0,
            toolDeclarations = sampleToolDeclarations()
        )

        val setup = payload.getJSONObject("setup")
        assertEquals("models/gemini-3.8-live-extended-thinking", setup.getString("model"))

        val genConfig = setup.getJSONObject("generationConfig")
        assertTrue(genConfig.has("thinkingConfig"))
        val thinkingConfig = genConfig.getJSONObject("thinkingConfig")
        assertEquals("low", thinkingConfig.getString("thinkingLevel"))
        assertFalse(thinkingConfig.getBoolean("includeThoughts"))
    }

    @Test
    fun testStage0PayloadForGemini25SetsZeroThinkingBudget() {
        val stage0 = GeminiLiveProtocol.stages[0]
        val payload = GeminiLiveProtocol.buildSetupPayloadJson(
            modelName = "models/gemini-2.5-flash-native-audio-preview-12-2025",
            voiceName = "Aoede",
            temperature = 0.88f,
            systemPrompt = "You are Suzy.",
            bargeInEnabled = true,
            stage = stage0,
            toolDeclarations = sampleToolDeclarations()
        )

        val setup = payload.getJSONObject("setup")
        assertEquals("models/gemini-2.5-flash-native-audio-preview-12-2025", setup.getString("model"))

        val genConfig = setup.getJSONObject("generationConfig")
        assertTrue(genConfig.has("thinkingConfig"))
        val thinkingConfig = genConfig.getJSONObject("thinkingConfig")
        assertEquals(0, thinkingConfig.getInt("thinkingBudget"))
    }

    @Test
    fun testStage1CorePlusTranscriptionsOmitsVadThinkingAndTemperature() {
        val stage1 = GeminiLiveProtocol.stages[1]
        assertEquals(1, stage1.stageIndex)
        assertEquals("v1beta", stage1.apiVersion)
        assertEquals("v1beta core+transcriptions", stage1.label)

        val payload = GeminiLiveProtocol.buildSetupPayloadJson(
            modelName = "models/gemini-3.8-live-extended-thinking",
            voiceName = "Aoede",
            temperature = 0.88f,
            systemPrompt = "You are Suzy.",
            bargeInEnabled = true,
            stage = stage1,
            toolDeclarations = sampleToolDeclarations()
        )

        val setup = payload.getJSONObject("setup")
        val genConfig = setup.getJSONObject("generationConfig")
        assertFalse(setup.has("realtimeInputConfig"))
        assertFalse(genConfig.has("thinkingConfig"))
        assertFalse(genConfig.has("temperature"))
        assertTrue(genConfig.has("speechConfig"))
        assertTrue(setup.has("inputAudioTranscription"))
        assertTrue(setup.has("outputAudioTranscription"))
        assertTrue(setup.has("systemInstruction"))
        assertTrue(setup.has("tools"))
    }

    @Test
    fun testStage2UsesV1AlphaAndKeepsTranscriptionsAndTools() {
        val stage2 = GeminiLiveProtocol.stages[2]
        assertEquals(2, stage2.stageIndex)
        assertEquals("v1alpha", stage2.apiVersion)
        assertEquals("v1alpha core", stage2.label)
        assertTrue(
            GeminiLiveProtocol.buildWsUrl(stage2.apiVersion, "test-key")
                .contains(".v1alpha.GenerativeService.BidiGenerateContent")
        )

        val payload = GeminiLiveProtocol.buildSetupPayloadJson(
            modelName = "models/gemini-3.8-live",
            voiceName = "Aoede",
            temperature = 0.88f,
            systemPrompt = "You are Suzy.",
            bargeInEnabled = true,
            stage = stage2,
            toolDeclarations = sampleToolDeclarations()
        )

        val setup = payload.getJSONObject("setup")
        val genConfig = setup.getJSONObject("generationConfig")
        assertFalse(setup.has("realtimeInputConfig"))
        assertFalse(genConfig.has("thinkingConfig"))
        assertFalse(genConfig.has("temperature"))
        assertTrue(genConfig.has("speechConfig"))
        assertTrue(setup.has("inputAudioTranscription"))
        assertTrue(setup.has("outputAudioTranscription"))
        assertTrue(setup.has("systemInstruction"))
        assertTrue(setup.has("tools"))
    }

    @Test
    fun testStage3MinimalPlusToolsOmitsTranscriptionsAndKeepsVoiceSystemAndTools() {
        val stage3 = GeminiLiveProtocol.stages[3]
        assertEquals(3, stage3.stageIndex)
        assertEquals("v1beta", stage3.apiVersion)
        assertEquals("v1beta minimal+tools", stage3.label)

        val payload = GeminiLiveProtocol.buildSetupPayloadJson(
            modelName = "models/gemini-3.8-live",
            voiceName = "Aoede",
            temperature = 0.88f,
            systemPrompt = "You are Suzy.",
            bargeInEnabled = true,
            stage = stage3,
            toolDeclarations = sampleToolDeclarations()
        )

        val setup = payload.getJSONObject("setup")
        val genConfig = setup.getJSONObject("generationConfig")
        assertFalse(setup.has("realtimeInputConfig"))
        assertFalse(genConfig.has("thinkingConfig"))
        assertFalse(genConfig.has("temperature"))
        assertFalse(setup.has("inputAudioTranscription"))
        assertFalse(setup.has("outputAudioTranscription"))
        assertTrue(genConfig.has("speechConfig"))
        assertTrue(setup.has("systemInstruction"))
        assertTrue(setup.has("tools"))
    }

    @Test
    fun testStage4BareVoiceOmitsToolsAndTranscriptions() {
        assertEquals(5, GeminiLiveProtocol.stages.size)
        val stage4 = GeminiLiveProtocol.stages[4]
        assertEquals(4, stage4.stageIndex)
        assertEquals("v1beta", stage4.apiVersion)
        assertEquals("v1beta bare-voice", stage4.label)

        val payload = GeminiLiveProtocol.buildSetupPayloadJson(
            modelName = "models/gemini-3.8-live",
            voiceName = "Aoede",
            temperature = 0.88f,
            systemPrompt = "You are Suzy.",
            bargeInEnabled = true,
            stage = stage4,
            toolDeclarations = sampleToolDeclarations()
        )

        val setup = payload.getJSONObject("setup")
        val genConfig = setup.getJSONObject("generationConfig")
        assertFalse(setup.has("realtimeInputConfig"))
        assertFalse(genConfig.has("thinkingConfig"))
        assertFalse(genConfig.has("temperature"))
        assertFalse(setup.has("inputAudioTranscription"))
        assertFalse(setup.has("outputAudioTranscription"))
        assertFalse(setup.has("tools"))
        assertTrue(genConfig.has("speechConfig"))
        assertTrue(setup.has("systemInstruction"))
    }

    @Test
    fun testAuthOrQuotaFatalAndRetryableSetupFailureClassification() {
        // Fatal auth/quota reasons
        assertTrue(GeminiLiveProtocol.isAuthOrQuotaFatal("HTTP 401 Unauthorized"))
        assertTrue(GeminiLiveProtocol.isAuthOrQuotaFatal("HTTP 403 Forbidden"))
        assertTrue(GeminiLiveProtocol.isAuthOrQuotaFatal("API_KEY_INVALID"))
        assertTrue(GeminiLiveProtocol.isAuthOrQuotaFatal("API key not valid. Please pass a valid API key."))
        assertTrue(GeminiLiveProtocol.isAuthOrQuotaFatal("Exceeded quota for Gemini Live"))

        // Non-auth setup failures should not be marked fatal
        assertFalse(GeminiLiveProtocol.isAuthOrQuotaFatal("1007 Invalid JSON payload"))
        assertFalse(GeminiLiveProtocol.isAuthOrQuotaFatal("1008 Operation is not implemented"))
        assertFalse(GeminiLiveProtocol.isAuthOrQuotaFatal("Setup timeout on models/gemini-3.8-live"))
        assertFalse(GeminiLiveProtocol.isAuthOrQuotaFatal("Field is not supported for this model"))

        // Retryable setup failures
        assertTrue(GeminiLiveProtocol.isRetryableSetupFailure(1007, "Malformed setup payload"))
        assertTrue(GeminiLiveProtocol.isRetryableSetupFailure(1008, "Policy violation"))
        assertTrue(GeminiLiveProtocol.isRetryableSetupFailure(null, "Gemini (1007): bad field"))
        assertTrue(GeminiLiveProtocol.isRetryableSetupFailure(null, "Gemini (1008): unsupported field"))
        assertTrue(GeminiLiveProtocol.isRetryableSetupFailure(null, "Setup timeout on models/gemini-3.8-live (v1beta full)"))
        assertTrue(GeminiLiveProtocol.isRetryableSetupFailure(null, "realtimeInputConfig is not supported"))

        // Fatal auth/quota failures must NOT be retried even when code or substring matches retryable patterns
        assertFalse(GeminiLiveProtocol.isRetryableSetupFailure(401, "Unauthorized"))
        assertFalse(GeminiLiveProtocol.isRetryableSetupFailure(403, "Forbidden"))
        assertFalse(GeminiLiveProtocol.isRetryableSetupFailure(null, "HTTP 401"))
        assertFalse(GeminiLiveProtocol.isRetryableSetupFailure(null, "HTTP 403"))
        assertFalse(GeminiLiveProtocol.isRetryableSetupFailure(null, "API_KEY_INVALID"))
        assertFalse(GeminiLiveProtocol.isRetryableSetupFailure(1008, "API_KEY_INVALID"))
        assertFalse(GeminiLiveProtocol.isRetryableSetupFailure(null, "Resource quota exhausted"))
        assertFalse(GeminiLiveProtocol.isRetryableSetupFailure(1007, "Insufficient quota"))
    }
}
