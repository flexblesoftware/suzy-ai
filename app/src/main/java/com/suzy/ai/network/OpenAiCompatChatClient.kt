package com.suzy.ai.network

import com.suzy.ai.data.ChatMessageItem
import com.suzy.ai.data.SuzySettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class ChatProviderSpec(
    val id: String,
    val label: String,
    val defaultBaseUrl: String,
    val defaultModel: String
)

object OpenAiCompatChatClient {

    val providers: List<ChatProviderSpec> = listOf(
        ChatProviderSpec(
            id = "groq",
            label = "Groq",
            defaultBaseUrl = "https://api.groq.com/openai/v1",
            defaultModel = "llama-3.3-70b-versatile"
        ),
        ChatProviderSpec(
            id = "openrouter",
            label = "OpenRouter",
            defaultBaseUrl = "https://openrouter.ai/api/v1",
            defaultModel = "meta-llama/llama-3.3-70b-instruct:free"
        ),
        ChatProviderSpec(
            id = "custom",
            label = "Custom OpenAI-Compatible",
            defaultBaseUrl = "https://api.openai.com/v1",
            defaultModel = "gpt-4o-mini"
        )
    )

    private fun resolveProviderEndpoint(settings: SuzySettings): Triple<String, String, String> {
        return when (settings.chatProvider.lowercase()) {
            "openrouter" -> Triple(
                "https://openrouter.ai/api/v1",
                settings.openRouterApiKey.trim(),
                settings.chatModelId.ifBlank { "meta-llama/llama-3.3-70b-instruct:free" }
            )
            "custom" -> Triple(
                settings.customChatBaseUrl.trim().trimEnd('/').ifBlank { "https://api.openai.com/v1" },
                settings.customChatApiKey.trim(),
                settings.chatModelId.ifBlank { "gpt-4o-mini" }
            )
            else -> Triple(
                "https://api.groq.com/openai/v1",
                settings.groqApiKey.trim(),
                settings.chatModelId.ifBlank { "llama-3.3-70b-versatile" }
            )
        }
    }

    suspend fun testConnection(settings: SuzySettings): Result<String> = withContext(Dispatchers.IO) {
        val (baseUrl, apiKey, modelId) = resolveProviderEndpoint(settings)
        if (apiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("API key is missing for ${settings.chatProvider.uppercase()}"))
        }
        try {
            val url = URL("$baseUrl/models")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10000
                readTimeout = 12000
                setRequestProperty("Authorization", "Bearer $apiKey")
                if (baseUrl.contains("openrouter.ai")) {
                    setRequestProperty("HTTP-Referer", "https://github.com/suzy-ai")
                    setRequestProperty("X-Title", "Suzy AI")
                }
            }
            val code = conn.responseCode
            conn.disconnect()
            if (code in 200..299) {
                Result.success("Connected to ${settings.chatProvider.uppercase()} ($modelId)")
            } else {
                Result.failure(IllegalStateException("HTTP $code from ${settings.chatProvider.uppercase()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchAvailableModels(settings: SuzySettings): Result<List<String>> = withContext(Dispatchers.IO) {
        val (baseUrl, apiKey, _) = resolveProviderEndpoint(settings)
        if (apiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("API key is missing for ${settings.chatProvider.uppercase()}"))
        }
        try {
            val conn = (URL("$baseUrl/models").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12000
                readTimeout = 15000
                setRequestProperty("Authorization", "Bearer $apiKey")
                if (baseUrl.contains("openrouter.ai")) {
                    setRequestProperty("HTTP-Referer", "https://github.com/suzy-ai")
                    setRequestProperty("X-Title", "Suzy AI")
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            conn.disconnect()
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("HTTP $code: ${body.take(180)}"))
            }
            val root = JSONObject(body)
            val dataArr = root.optJSONArray("data") ?: JSONArray()
            val models = buildList {
                for (i in 0 until dataArr.length()) {
                    val id = dataArr.optJSONObject(i)?.optString("id").orEmpty()
                    if (id.isNotBlank()) add(id)
                }
            }.sorted().take(40)
            Result.success(models)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendMessageStreaming(
        settings: SuzySettings,
        systemInstruction: String,
        history: List<ChatMessageItem>,
        userMessage: String,
        imageBase64: String? = null,
        onToken: (String) -> Unit = {}
    ): Result<String> = withContext(Dispatchers.IO) {
        val (baseUrl, apiKey, modelId) = resolveProviderEndpoint(settings)
        if (apiKey.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Chat API key is missing for ${settings.chatProvider.uppercase()}. Open Settings > Chat AI Providers to configure Groq, OpenRouter, or Custom OpenAI-compatible API.")
            )
        }
        if (baseUrl.contains("generativelanguage.googleapis.com", ignoreCase = true)) {
            return@withContext Result.failure(
                IllegalStateException("Gemini is reserved for Live Voice only. Please use Groq, OpenRouter, or a Custom OpenAI-compatible endpoint for Chat.")
            )
        }

        try {
            val messages = JSONArray()
            messages.put(JSONObject().apply {
                put("role", "system")
                put("content", systemInstruction)
            })
            history.takeLast(14).forEach { msg ->
                val role = if (msg.role == "user") "user" else "assistant"
                messages.put(JSONObject().apply {
                    put("role", role)
                    put("content", msg.text)
                })
            }
            if (!imageBase64.isNullOrBlank()) {
                val contentParts = JSONArray().apply {
                    put(JSONObject().apply {
                        put("type", "text")
                        put("text", userMessage)
                    })
                    put(JSONObject().apply {
                        put("type", "image_url")
                        put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$imageBase64"))
                    })
                }
                messages.put(JSONObject().apply {
                    put("role", "user")
                    put("content", contentParts)
                })
            } else {
                messages.put(JSONObject().apply {
                    put("role", "user")
                    put("content", userMessage)
                })
            }

            val payload = JSONObject().apply {
                put("model", modelId)
                put("messages", messages)
                put("temperature", settings.temperature.toDouble().coerceIn(0.0, 1.5))
                put("stream", true)
            }

            val conn = (URL("$baseUrl/chat/completions").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15000
                readTimeout = 30000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Authorization", "Bearer $apiKey")
                if (baseUrl.contains("openrouter.ai")) {
                    setRequestProperty("HTTP-Referer", "https://github.com/suzy-ai")
                    setRequestProperty("X-Title", "Suzy AI")
                }
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val code = conn.responseCode
            if (code !in 200..299) {
                val errBody = BufferedReader(InputStreamReader(conn.errorStream, Charsets.UTF_8)).use { it.readText() }
                conn.disconnect()
                return@withContext Result.failure(IllegalStateException("HTTP $code: ${errBody.take(220)}"))
            }

            val fullText = StringBuilder()
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val trimmed = line?.trim().orEmpty()
                    if (!trimmed.startsWith("data:")) continue
                    val data = trimmed.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    try {
                        val obj = JSONObject(data)
                        val choices = obj.optJSONArray("choices")
                        val delta = choices?.optJSONObject(0)?.optJSONObject("delta")
                        val chunk = delta?.optString("content").orEmpty()
                        if (chunk.isNotBlank()) {
                            fullText.append(chunk)
                            onToken(chunk)
                        }
                    } catch (_: Exception) {
                    }
                }
            }
            conn.disconnect()

            val finalStr = fullText.toString().trim()
            if (finalStr.isBlank()) {
                Result.failure(IllegalStateException("Empty response from ${settings.chatProvider.uppercase()}"))
            } else {
                Result.success(finalStr)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
