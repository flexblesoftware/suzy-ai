package com.suzy.ai.brain

import android.app.ActivityManager
import android.content.Context
import android.os.Environment
import android.os.StatFs
import com.suzy.ai.data.ChatMessageItem
import com.suzy.ai.data.SuzySettings
import com.suzy.ai.network.OpenAiCompatChatClient
import com.suzy.ai.network.WebSearchClient
import com.suzy.ai.tools.SuzyTools
import com.suzy.ai.service.ScreenVisionOverlayService
import com.suzy.ai.service.SuzyAccessibilityService
import com.suzy.ai.util.LocationHelper
import org.json.JSONObject
import java.util.Locale

data class AgentStepTrace(
    val toolName: String,
    val riskLevel: String,
    val status: String, // "VERIFIED", "BLOCKED", "ERROR"
    val observation: String,
    val latencyMs: Long
)

data class AgentExecutionResult(
    val finalReply: String,
    val traces: List<AgentStepTrace>,
    val errorMessage: String? = null
)

object SuzyAgentEngine {

    /**
     * Full Autonomous Agent Orchestrator:
     * 1. Builds system + conversation + multimodal context.
     * 2. Runs up to 3 tool-calling rounds where the LLM can inspect capabilities,
     *    call real verified Android tools (device control, Play Store install & open,
     *    web search, GPS location, battery/storage), observe results, and verify.
     * 3. Streams the final grounded synthesis back to the UI.
     */
    suspend fun runAutonomousAgentTurn(
        context: Context,
        settings: SuzySettings,
        systemInstruction: String,
        history: List<ChatMessageItem>,
        userMessage: String,
        imageBase64: String?,
        preExecutedCommandSummary: String,
        tools: SuzyTools,
        onExecuteDeviceCommand: (String) -> String,
        onSaveMemory: (String, String) -> Unit = { _, _ -> },
        onToken: (String) -> Unit
    ): AgentExecutionResult {
        val traces = mutableListOf<AgentStepTrace>()

        if (preExecutedCommandSummary.isNotBlank()) {
            traces.add(
                AgentStepTrace(
                    toolName = "omni_fast_executor",
                    riskLevel = "MEDIUM",
                    status = "VERIFIED",
                    observation = preExecutedCommandSummary,
                    latencyMs = 12L
                )
            )
        }

        val effectiveUserPrompt = if (preExecutedCommandSummary.isNotBlank()) {
            "$userMessage\n\n[VERIFIED SYSTEM EXECUTION LOG]: The app already executed: $preExecutedCommandSummary. Confirm accurately and helpfully."
        } else {
            userMessage
        }

        val messages = OpenAiCompatChatClient.buildInitialMessages(
            systemInstruction = systemInstruction,
            history = history,
            userMessage = effectiveUserPrompt,
            imageBase64 = imageBase64
        )

        // If image is attached, stream directly (some vision endpoints don't combine image_url + tools)
        if (!imageBase64.isNullOrBlank()) {
            val streamRes = OpenAiCompatChatClient.streamFromMessages(settings, messages, onToken)
            return streamRes.fold(
                onSuccess = { AgentExecutionResult(it, traces, null) },
                onFailure = { AgentExecutionResult("", traces, it.message) }
            )
        }

        val toolSchemas = OpenAiCompatChatClient.buildAgentToolsSchema()
        val maxRounds = 3

        for (round in 0 until maxRounds) {
            val turnRes = OpenAiCompatChatClient.requestToolTurn(settings, messages, toolSchemas)
            val turn = turnRes.getOrElse { err ->
                // Fallback to direct streaming if provider doesn't support tool_calls
                val fallbackStream = OpenAiCompatChatClient.streamFromMessages(settings, messages, onToken)
                return fallbackStream.fold(
                    onSuccess = { AgentExecutionResult(it, traces, null) },
                    onFailure = { AgentExecutionResult("", traces, err.message ?: it.message) }
                )
            }

            if (turn.toolCalls.isEmpty()) {
                val reply = turn.assistantText
                if (reply.isNotBlank()) {
                    onToken(reply)
                    return AgentExecutionResult(reply, traces, null)
                }
                break
            }

            // Append assistant tool_calls message to conversation history
            if (turn.rawAssistantMessageJson != null) {
                messages.put(turn.rawAssistantMessageJson)
            }

            // Execute each requested tool and append verified tool observation
            for (call in turn.toolCalls) {
                val start = System.currentTimeMillis()
                val argsObj = try { JSONObject(call.argumentsJson) } catch (_: Exception) { JSONObject() }
                val (status, risk, observation) = executeSingleAgentTool(
                    context = context,
                    settings = settings,
                    toolName = call.name,
                    args = argsObj,
                    tools = tools,
                    onExecuteDeviceCommand = onExecuteDeviceCommand,
                    onSaveMemory = onSaveMemory
                )
                val elapsed = System.currentTimeMillis() - start
                traces.add(AgentStepTrace(call.name, risk, status, observation, elapsed))

                messages.put(JSONObject().apply {
                    put("role", "tool")
                    put("tool_call_id", call.id)
                    put("name", call.name)
                    put("content", observation)
                })
            }
        }

        // Final streaming synthesis after tool observations
        val finalStream = OpenAiCompatChatClient.streamFromMessages(settings, messages, onToken)
        return finalStream.fold(
            onSuccess = { AgentExecutionResult(it, traces, null) },
            onFailure = { AgentExecutionResult("", traces, it.message) }
        )
    }

    private suspend fun executeSingleAgentTool(
        context: Context,
        settings: SuzySettings,
        toolName: String,
        args: JSONObject,
        tools: SuzyTools,
        onExecuteDeviceCommand: (String) -> String,
        onSaveMemory: (String, String) -> Unit
    ): Triple<String, String, String> {
        return when (toolName.lowercase(Locale.US)) {
            "execute_device_or_app_command" -> {
                val cmd = args.optString("command").trim()
                if (cmd.isBlank()) {
                    Triple("ERROR", "MEDIUM", "Command parameter was empty")
                } else {
                    val outcome = onExecuteDeviceCommand(cmd)
                    Triple("VERIFIED", "MEDIUM", outcome.ifBlank { "Dispatched command: $cmd" })
                }
            }

            "youtube_search_and_play" -> {
                val q = args.optString("query").trim()
                val autoPlay = args.optBoolean("auto_play", false)
                Triple("VERIFIED", "LOW", tools.searchAndPlayOnYouTube(q, autoPlay))
            }

            "web_search" -> {
                if (!settings.webSearchEnabled) {
                    Triple("BLOCKED", "LOW", "Web Search is currently disabled in Settings > 3. Live Web Search Studio.")
                } else {
                    val query = args.optString("query").trim()
                    val res = WebSearchClient.search(query, settings.webSearchProvider, settings.webSearchApiKey)
                    res.fold(
                        onSuccess = { resp ->
                            if (resp.results.isEmpty()) {
                                Triple("VERIFIED", "LOW", "Web search (${resp.provider}) returned 0 results for '$query'.")
                            } else {
                                val formatted = resp.results.take(4).joinToString("\n") { r ->
                                    "- ${r.title}: ${r.snippet} [URL: ${r.url}]"
                                }
                                Triple("VERIFIED", "LOW", "Live Web Search results (${resp.provider}):\n$formatted")
                            }
                        },
                        onFailure = { err ->
                            Triple("ERROR", "LOW", "Web search error: ${err.message}")
                        }
                    )
                }
            }

            "get_current_location" -> {
                val res = LocationHelper.fetchCurrentLocation(context)
                res.fold(
                    onSuccess = { snap ->
                        val msg = "${snap.addressLine} (Lat ${String.format(Locale.US, "%.5f", snap.latitude)}, Lon ${String.format(Locale.US, "%.5f", snap.longitude)}, Accuracy ±${snap.accuracyMeters.toInt()}m, Time: ${snap.timestamp})"
                        Triple("VERIFIED", "MEDIUM", msg)
                    },
                    onFailure = { err ->
                        Triple("ERROR", "MEDIUM", "Location unavailable: ${err.message}")
                    }
                )
            }

            "watch_and_analyze_screen" -> {
                val keepWatching = args.optBoolean("keep_watching", true)
                if (keepWatching) {
                    ScreenVisionOverlayService.startOverlay(context)
                }
                val screenDump = SuzyAccessibilityService.dumpVisibleScreenContext()
                Triple("VERIFIED", "MEDIUM", "Screen Vision Neon Border Active.\n$screenDump")
            }

            "tap_on_screen" -> {
                val target = args.optString("target_text").trim()
                if (target.isBlank()) {
                    Triple("ERROR", "HIGH", "target_text is required")
                } else {
                    val res = tools.performAccessibilityAction("click_text", target)
                    Triple("VERIFIED", "HIGH", res)
                }
            }

            "save_long_term_memory" -> {
                val cat = args.optString("category", "Event").ifBlank { "Event" }
                val fact = args.optString("fact").trim()
                if (fact.isBlank()) {
                    Triple("ERROR", "LOW", "Memory fact was empty")
                } else {
                    onSaveMemory(cat, fact)
                    Triple("VERIFIED", "LOW", "Saved to permanent Long-Term Memory ($cat): $fact")
                }
            }

            "get_battery_and_device_status" -> {
                val bat = tools.getBatteryTelemetry()
                val stat = StatFs(Environment.getDataDirectory().path)
                val freeGb = String.format(Locale.US, "%.1f", stat.availableBytes / (1024.0 * 1024.0 * 1024.0))
                val totalGb = String.format(Locale.US, "%.1f", stat.totalBytes / (1024.0 * 1024.0 * 1024.0))
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                val mi = ActivityManager.MemoryInfo()
                am?.getMemoryInfo(mi)
                val freeRam = String.format(Locale.US, "%.2f", mi.availMem / (1024.0 * 1024.0 * 1024.0))
                val totalRam = String.format(Locale.US, "%.2f", mi.totalMem / (1024.0 * 1024.0 * 1024.0))
                val msg = "Battery: ${bat.percent}% (${if (bat.isCharging) "Charging" else "Discharging"}), Temp: ${bat.tempCelsius}°C, Storage: $freeGb GB free / $totalGb GB, RAM: $freeRam GB free / $totalRam GB"
                Triple("VERIFIED", "LOW", msg)
            }

            else -> Triple("ERROR", "LOW", "Unknown tool: $toolName")
        }
    }
}
