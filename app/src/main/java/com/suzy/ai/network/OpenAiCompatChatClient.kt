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

data class LlmToolCallRequest(
    val id: String,
    val name: String,
    val argumentsJson: String
)

data class LlmTurnResponse(
    val assistantText: String,
    val toolCalls: List<LlmToolCallRequest>,
    val rawAssistantMessageJson: JSONObject?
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

    fun buildAgentToolsSchema(): JSONArray {
        return JSONArray().apply {
            put(JSONObject().apply {
                put("type", "function")
                put("function", JSONObject().apply {
                    put("name", "execute_device_or_app_command")
                    put("description", "Execute any Android device control, hardware toggle, app launch/install/uninstall, alarm/timer, note, finance entry, WhatsApp/SMS/Call, or multi-step command pipeline.")
                    put("parameters", JSONObject().apply {
                        put("type", "object")
                        put("properties", JSONObject().apply {
                            put("command", JSONObject().apply {
                                put("type", "string")
                                put("description", "Clear imperative command string, e.g. 'flashlight on karo', 'brightness 40% karo', 'install_and_open:meesho', 'uninstall meesho', 'whatsapp 9876543210 Hello'")
                            })
                        })
                        put("required", JSONArray().put("command"))
                    })
                })
            })

            put(JSONObject().apply {
                put("type", "function")
                put("function", JSONObject().apply {
                    put("name", "youtube_search_and_play")
                    put("description", "Open YouTube app and directly search or play any song, artist, or video.")
                    put("parameters", JSONObject().apply {
                        put("type", "object")
                        put("properties", JSONObject().apply {
                            put("query", JSONObject().apply {
                                put("type", "string")
                                put("description", "Exact song or video name to search on YouTube")
                            })
                            put("auto_play", JSONObject().apply {
                                put("type", "boolean")
                                put("description", "true to play automatically, false to show search results")
                            })
                        })
                        put("required", JSONArray().put("query"))
                    })
                })
            })

            put(JSONObject().apply {
                put("type", "function")
                put("function", JSONObject().apply {
                    put("name", "web_search")
                    put("description", "Search the live internet for up-to-date news, weather, prices, sports scores, facts, or technical documentation.")
                    put("parameters", JSONObject().apply {
                        put("type", "object")
                        put("properties", JSONObject().apply {
                            put("query", JSONObject().apply {
                                put("type", "string")
                                put("description", "Search query")
                            })
                        })
                        put("required", JSONArray().put("query"))
                    })
                })
            })

            put(JSONObject().apply {
                put("type", "function")
                put("function", JSONObject().apply {
                    put("name", "get_current_location")
                    put("description", "Get the user's current foreground GPS/network location, coordinates, accuracy, and street/city address.")
                    put("parameters", JSONObject().apply {
                        put("type", "object")
                        put("properties", JSONObject())
                    })
                })
            })

            put(JSONObject().apply {
                put("type", "function")
                put("function", JSONObject().apply {
                    put("name", "watch_and_analyze_screen")
                    put("description", "Turn on 4-sided neon screen vision and read/analyze all visible text, buttons, prices, and elements currently on the user's phone screen.")
                    put("parameters", JSONObject().apply {
                        put("type", "object")
                        put("properties", JSONObject().apply {
                            put("keep_watching", JSONObject().apply {
                                put("type", "boolean")
                                put("description", "true to keep watching screen with neon edge border")
                            })
                        })
                    })
                })
            })

            put(JSONObject().apply {
                put("type", "function")
                put("function", JSONObject().apply {
                    put("name", "tap_on_screen")
                    put("description", "Click or tap any visible button or text label on the user's current phone screen.")
                    put("parameters", JSONObject().apply {
                        put("type", "object")
                        put("properties", JSONObject().apply {
                            put("target_text", JSONObject().apply {
                                put("type", "string")
                                put("description", "Visible button or label text to click")
                            })
                        })
                        put("required", JSONArray().put("target_text"))
                    })
                })
            })

            put(JSONObject().apply {
                put("type", "function")
                put("function", JSONObject().apply {
                    put("name", "save_long_term_memory")
                    put("description", "Save an important fact, event, project, plan, or preference into permanent long-term memory across all sessions.")
                    put("parameters", JSONObject().apply {
                        put("type", "object")
                        put("properties", JSONObject().apply {
                            put("category", JSONObject().apply {
                                put("type", "string")
                                put("description", "Profile, Event, Project, Preference, Routine, Relationship, or Goals")
                            })
                            put("fact", JSONObject().apply {
                                put("type", "string")
                                put("description", "Clear concise fact to remember permanently")
                            })
                        })
                        put("required", JSONArray().put("category").put("fact"))
                    })
                })
            })

            put(JSONObject().apply {
                put("type", "function")
                put("function", JSONObject().apply {
                    put("name", "get_battery_and_device_status")
                    put("description", "Get live phone battery percentage, charging status, temperature, free storage, and RAM usage.")
                    put("parameters", JSONObject().apply {
                        put("type", "object")
                        put("properties", JSONObject())
                    })
                })
            })
        }
    }

    fun buildInitialMessages(
        systemInstruction: String,
        history: List<ChatMessageItem>,
        userMessage: String,
        imageBase64: String?
    ): JSONArray {
        val messages = JSONArray()
        messages.put(JSONObject().apply {
            put("role", "system")
            put("content", systemInstruction)
        })
        history.takeLast(24).forEach { msg ->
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
        return messages
    }

    /**
     * Executes a single non-streaming tool-aware completion step so the LLM can invoke
     * structured function calls (web_search, get_current_location, execute_device_or_app_command, etc.).
     */
    suspend fun requestToolTurn(
        settings: SuzySettings,
        messages: JSONArray,
        tools: JSONArray
    ): Result<LlmTurnResponse> = withContext(Dispatchers.IO) {
        val (baseUrl, apiKey, modelId) = resolveProviderEndpoint(settings)
        if (apiKey.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Chat API key is missing for ${settings.chatProvider.uppercase()}. Open Settings > 1. Chat AI Providers Studio to configure Groq, OpenRouter, or Custom OpenAI-compatible API.")
            )
        }
        if (baseUrl.contains("generativelanguage.googleapis.com", ignoreCase = true)) {
            return@withContext Result.failure(
                IllegalStateException("Gemini is reserved for Live Voice only. Please use Groq, OpenRouter, or a Custom OpenAI-compatible endpoint for Chat.")
            )
        }

        try {
            val payload = JSONObject().apply {
                put("model", modelId)
                put("messages", messages)
                put("temperature", settings.temperature.toDouble().coerceIn(0.0, 1.2))
                put("stream", false)
                if (tools.length() > 0) {
                    put("tools", tools)
                    put("tool_choice", "auto")
                }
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
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            conn.disconnect()

            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("HTTP $code: ${body.take(220)}"))
            }

            val root = JSONObject(body)
            val msgObj = root.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
                ?: return@withContext Result.failure(IllegalStateException("Malformed response from ${settings.chatProvider.uppercase()}"))

            val text = msgObj.optString("content").orEmpty().trim()
            val tcArr = msgObj.optJSONArray("tool_calls")
            val calls = buildList {
                if (tcArr != null) {
                    for (i in 0 until tcArr.length()) {
                        val tc = tcArr.optJSONObject(i) ?: continue
                        val fn = tc.optJSONObject("function") ?: continue
                        add(
                            LlmToolCallRequest(
                                id = tc.optString("id").ifBlank { "call_$i" },
                                name = fn.optString("name"),
                                argumentsJson = fn.optString("arguments", "{}")
                            )
                        )
                    }
                }
            }
            Result.success(LlmTurnResponse(text, calls, msgObj))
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
    ): Result<String> {
        val messages = buildInitialMessages(systemInstruction, history, userMessage, imageBase64)
        return streamFromMessages(settings, messages, onToken)
    }

    suspend fun streamFromMessages(
        settings: SuzySettings,
        messages: JSONArray,
        onToken: (String) -> Unit = {}
    ): Result<String> = withContext(Dispatchers.IO) {
        val (baseUrl, apiKey, modelId) = resolveProviderEndpoint(settings)
        if (apiKey.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Chat API key is missing for ${settings.chatProvider.uppercase()}. Open Settings > 1. Chat AI Providers Studio to configure Groq, OpenRouter, or Custom OpenAI-compatible API.")
            )
        }
        if (baseUrl.contains("generativelanguage.googleapis.com", ignoreCase = true)) {
            return@withContext Result.failure(
                IllegalStateException("Gemini is reserved for Live Voice only. Please use Groq, OpenRouter, or a Custom OpenAI-compatible endpoint for Chat.")
            )
        }

        try {
            val payload = JSONObject().apply {
                put("model", modelId)
                put("messages", messages)
                put("temperature", settings.temperature.toDouble().coerceIn(0.0, 1.2))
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
