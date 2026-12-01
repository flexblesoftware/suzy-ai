package com.suzy.ai.network

import android.os.Handler
import android.os.Looper
import android.util.Base64
import com.suzy.ai.data.SuzySettings
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Pure-Kotlin Gemini Live (BidiGenerateContent) handshake protocol helpers.
 * Intentionally free of android.* dependencies for direct JVM unit testing.
 */
object GeminiLiveProtocol {
    data class HandshakeStage(
        val stageIndex: Int,
        val apiVersion: String,
        val includeExtendedVad: Boolean,
        val includeThinkingConfig: Boolean,
        val includeTranscriptions: Boolean,
        val includeTemperature: Boolean,
        val includeTools: Boolean,
        val label: String
    )

    val stages: List<HandshakeStage> = listOf(
        HandshakeStage(
            stageIndex = 0,
            apiVersion = "v1beta",
            includeExtendedVad = true,
            includeThinkingConfig = true,
            includeTranscriptions = true,
            includeTemperature = true,
            includeTools = true,
            label = "v1beta full"
        ),
        HandshakeStage(
            stageIndex = 1,
            apiVersion = "v1beta",
            includeExtendedVad = false,
            includeThinkingConfig = false,
            includeTranscriptions = true,
            includeTemperature = false,
            includeTools = true,
            label = "v1beta core+transcriptions"
        ),
        HandshakeStage(
            stageIndex = 2,
            apiVersion = "v1alpha",
            includeExtendedVad = false,
            includeThinkingConfig = false,
            includeTranscriptions = true,
            includeTemperature = false,
            includeTools = true,
            label = "v1alpha core"
        ),
        HandshakeStage(
            stageIndex = 3,
            apiVersion = "v1beta",
            includeExtendedVad = false,
            includeThinkingConfig = false,
            includeTranscriptions = false,
            includeTemperature = false,
            includeTools = true,
            label = "v1beta minimal+tools"
        ),
        HandshakeStage(
            stageIndex = 4,
            apiVersion = "v1beta",
            includeExtendedVad = false,
            includeThinkingConfig = false,
            includeTranscriptions = false,
            includeTemperature = false,
            includeTools = false,
            label = "v1beta bare-voice"
        )
    )

    fun normalizeModelId(rawModelId: String): String {
        val clean = rawModelId.trim().ifBlank { "models/gemini-3.8-live" }
        return if (clean.startsWith("models/")) clean else "models/$clean"
    }

    fun buildWsUrl(apiVersion: String, apiKey: String): String {
        val ver = apiVersion.trim().ifBlank { "v1beta" }
        return "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.$ver.GenerativeService.BidiGenerateContent?key=${apiKey.trim()}"
    }

    fun buildSetupPayloadJson(
        modelName: String,
        voiceName: String,
        temperature: Float,
        systemPrompt: String,
        bargeInEnabled: Boolean,
        stage: HandshakeStage,
        toolDeclarations: JSONArray
    ): JSONObject {
        val cleanVoice = voiceName.trim().ifBlank { "Aoede" }
        val safeTemp = if (temperature.isFinite()) temperature.toDouble().coerceIn(0.0, 2.0) else 0.88
        return JSONObject().apply {
            put("setup", JSONObject().apply {
                put("model", modelName)
                put("generationConfig", JSONObject().apply {
                    put("responseModalities", JSONArray().put("AUDIO"))
                    if (stage.includeTemperature) {
                        put("temperature", safeTemp)
                    }
                    if (stage.includeThinkingConfig) {
                        if (modelName.contains("3.8", ignoreCase = true) &&
                            modelName.contains("extended-thinking", ignoreCase = true)
                        ) {
                            put("thinkingConfig", JSONObject().apply {
                                put("thinkingLevel", "low")
                                put("includeThoughts", false)
                            })
                        } else if (modelName.contains("2.5", ignoreCase = true)) {
                            put("thinkingConfig", JSONObject().apply {
                                put("thinkingBudget", 0)
                            })
                        }
                    }
                    put("speechConfig", JSONObject().apply {
                        put("voiceConfig", JSONObject().apply {
                            put("prebuiltVoiceConfig", JSONObject().apply {
                                put("voiceName", cleanVoice)
                            })
                        })
                    })
                })
                if (stage.includeExtendedVad) {
                    put("realtimeInputConfig", JSONObject().apply {
                        put("automaticActivityDetection", JSONObject().apply {
                            put("disabled", false)
                            put("startOfSpeechSensitivity", "START_SENSITIVITY_HIGH")
                            put("endOfSpeechSensitivity", "END_SENSITIVITY_HIGH")
                            put("prefixPaddingMs", 140)
                            put("silenceDurationMs", 650)
                        })
                        put(
                            "activityHandling",
                            if (bargeInEnabled) "START_OF_ACTIVITY_INTERRUPTS" else "NO_INTERRUPTION"
                        )
                    })
                }
                if (stage.includeTranscriptions) {
                    put("inputAudioTranscription", JSONObject())
                    put("outputAudioTranscription", JSONObject())
                }
                put("systemInstruction", JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
                })
                if (stage.includeTools && toolDeclarations.length() > 0) {
                    put("tools", JSONArray().put(JSONObject().apply {
                        put("functionDeclarations", toolDeclarations)
                    }))
                }
            })
        }
    }

    fun isAuthOrQuotaFatal(reason: String): Boolean {
        return reason.contains("API key not valid", ignoreCase = true) ||
            reason.contains("API_KEY_INVALID", ignoreCase = true) ||
            reason.contains("PERMISSION_DENIED", ignoreCase = true) ||
            reason.contains("UNAUTHENTICATED", ignoreCase = true) ||
            reason.contains("quota", ignoreCase = true) ||
            reason.contains("billing", ignoreCase = true) ||
            reason.contains("401") ||
            reason.contains("403")
    }

    fun isRetryableSetupFailure(code: Int?, reason: String): Boolean {
        if (code == 401 || code == 403 || isAuthOrQuotaFatal(reason)) return false
        return code == 1007 ||
            code == 1008 ||
            reason.contains("1007") ||
            reason.contains("1008") ||
            reason.contains("invalid", ignoreCase = true) ||
            reason.contains("not supported", ignoreCase = true) ||
            reason.contains("not implemented", ignoreCase = true) ||
            reason.contains("not found", ignoreCase = true) ||
            reason.contains("unknown", ignoreCase = true) ||
            reason.contains("Setup timeout", ignoreCase = true) ||
            reason.contains("thinkingConfig", ignoreCase = true) ||
            reason.contains("realtimeInputConfig", ignoreCase = true) ||
            reason.contains("Transcription", ignoreCase = true)
    }
}

class GeminiLiveClient(
    private val onConnected: () -> Unit,
    private val onAudioOutput: (ByteArray) -> Unit,
    private val onTextOutput: (String) -> Unit,
    private val onUserSpeechOutput: (String) -> Unit = {},
    private val onToolCall: (callId: String, name: String, args: JSONObject) -> Unit,
    private val onInterrupted: () -> Unit,
    private val onTurnComplete: () -> Unit,
    private val onError: (String) -> Unit,
    private val onNetworkDrop: (String) -> Unit = {},
    private val onClosed: () -> Unit,
    private val onToolCallCancelled: (List<String>) -> Unit = {}
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val stateLock = Any()

    @Volatile
    private var webSocket: WebSocket? = null

    @Volatile
    private var setupCompleted = false

    @Volatile
    private var currentStageIndex = 0

    @Volatile
    private var connectToken = 0L

    @Volatile
    private var lastSettings: SuzySettings? = null

    @Volatile
    private var activeModelUsed: String = ""

    @Volatile
    private var isManualDisconnect = false

    private var setupWatchdog: Runnable? = null

    private val pendingToolCalls = ConcurrentHashMap<String, Long>()
    private val cancelledToolCallIds: MutableSet<String> = Collections.synchronizedSet(LinkedHashSet())

    fun isToolExecutionGateActive(): Boolean {
        if (pendingToolCalls.isEmpty()) return false
        val now = System.currentTimeMillis()
        pendingToolCalls.entries.forEach { (id, startedAt) ->
            if (now - startedAt > 15_000L) {
                pendingToolCalls.remove(id, startedAt)
            }
        }
        return pendingToolCalls.isNotEmpty()
    }

    fun connect(settings: SuzySettings, stageIndex: Int = 0) {
        cancelWatchdog()
        val stage = GeminiLiveProtocol.stages.getOrElse(stageIndex) { GeminiLiveProtocol.stages.last() }
        val targetModel = GeminiLiveProtocol.normalizeModelId(settings.modelId)
        val myToken: Long
        synchronized(stateLock) {
            isManualDisconnect = false
            setupCompleted = false
            currentStageIndex = stage.stageIndex
            lastSettings = settings
            activeModelUsed = targetModel
            myToken = ++connectToken
        }
        pendingToolCalls.clear()
        cancelledToolCallIds.clear()
        try { webSocket?.close(1000, "Switching") } catch (_: Exception) {}
        webSocket = null

        val apiKey = settings.apiKey.trim()
        val url = GeminiLiveProtocol.buildWsUrl(stage.apiVersion, apiKey)
        val request = Request.Builder().url(url).build()

        val watchdog = Runnable {
            if (myToken == connectToken && !setupCompleted && !isManualDisconnect) {
                advanceStageOrError(myToken, null, "Setup timeout on $targetModel (${stage.label})")
            }
        }
        setupWatchdog = watchdog
        mainHandler.postDelayed(watchdog, 8000L)

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (myToken != connectToken || isManualDisconnect) return
                sendSetupPayload(webSocket, settings, targetModel, stage)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (myToken != connectToken) return
                handleServerJson(text, myToken)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                if (myToken != connectToken) return
                handleServerJson(bytes.utf8(), myToken)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                if (myToken != connectToken) return
                cancelWatchdog()
                try { webSocket.close(1000, null) } catch (_: Exception) {}
                if (isManualDisconnect) return
                val detail = reason.ifBlank { "Server closed with code $code" }
                if (!setupCompleted) {
                    if (GeminiLiveProtocol.isRetryableSetupFailure(code, detail)) {
                        advanceStageOrError(myToken, code, "Gemini ($code): $detail")
                    } else {
                        val shouldError = synchronized(stateLock) {
                            if (myToken == connectToken && !setupCompleted && !isManualDisconnect) {
                                connectToken++
                                true
                            } else {
                                false
                            }
                        }
                        if (shouldError) {
                            onError("Gemini Closed ($code): $detail")
                        }
                    }
                } else if (code != 1000) {
                    if (code == 1001 || code == 1006 || code == 1011 || code == 1012 || code == 1013) {
                        onNetworkDrop("Connection interrupted ($code)")
                    } else {
                        onError("Gemini Closed ($code): $detail")
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (myToken != connectToken) return
                cancelWatchdog()
                if (isManualDisconnect) return
                val httpCode = response?.code
                val baseMsg = t.message?.takeIf { it.isNotBlank() }
                    ?: response?.message?.takeIf { it.isNotBlank() }
                    ?: "WebSocket connection failed"
                val msg = if (httpCode != null && !baseMsg.contains(httpCode.toString())) {
                    "HTTP $httpCode: $baseMsg"
                } else {
                    baseMsg
                }
                if (!setupCompleted) {
                    if (GeminiLiveProtocol.isRetryableSetupFailure(httpCode, msg)) {
                        advanceStageOrError(myToken, httpCode, msg)
                    } else {
                        val shouldError = synchronized(stateLock) {
                            if (myToken == connectToken && !setupCompleted && !isManualDisconnect) {
                                connectToken++
                                true
                            } else {
                                false
                            }
                        }
                        if (shouldError) {
                            val modelUsed = activeModelUsed.ifBlank { "selected model" }
                            onError("Live Voice handshake failed on '$modelUsed' ($msg)")
                        }
                    }
                } else {
                    onNetworkDrop(msg)
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (myToken != connectToken) return
                cancelWatchdog()
                if (isManualDisconnect || code == 1000) {
                    onClosed()
                }
            }
        })
    }

    private fun advanceStageOrError(expectedToken: Long, code: Int?, reason: String) {
        cancelWatchdog()
        val nextAction: Pair<SuzySettings, Int>? = synchronized(stateLock) {
            if (expectedToken != connectToken || setupCompleted || isManualDisconnect) {
                return
            }
            val s = lastSettings
            val nextStageIndex = currentStageIndex + 1
            if (s != null &&
                nextStageIndex < GeminiLiveProtocol.stages.size &&
                GeminiLiveProtocol.isRetryableSetupFailure(code, reason)
            ) {
                connectToken++
                s to nextStageIndex
            } else {
                connectToken++
                null
            }
        }
        if (nextAction != null) {
            connect(nextAction.first, stageIndex = nextAction.second)
            return
        }
        val modelUsed = activeModelUsed.ifBlank { GeminiLiveProtocol.normalizeModelId(lastSettings?.modelId ?: "") }
        onError("Live Voice handshake failed on '$modelUsed' ($reason). Check your Gemini API key or selected Live model in Settings > 2. Gemini Live Voice Studio.")
    }

    private fun cancelWatchdog() {
        setupWatchdog?.let { mainHandler.removeCallbacks(it) }
        setupWatchdog = null
    }

    private fun sendSetupPayload(
        ws: WebSocket,
        settings: SuzySettings,
        modelName: String,
        stage: GeminiLiveProtocol.HandshakeStage
    ) {
        val strictExecutionDirective = "\n\n[LIVE CALL VISION, CAMERA & TOOL PROTOCOL]:\n" +
            "- LIVE VISUAL STREAMING: When the user shares their phone screen or turns on their live camera, you receive continuous real-time JPEG frames via realtimeInput.video (~1 FPS).\n" +
            "- Look directly at the latest visual frame immediately when the user asks what is on screen or in front of the camera. Answer fast, accurately, and naturally — NEVER say 'I cannot see your screen' or 'send a screenshot' when frames are arriving.\n" +
            "- YOUTUBE RULE: Whenever the user asks to open YouTube, search a song/video on YouTube, or play something on YouTube, ALWAYS call youtube_search_and_play(query, auto_play) IMMEDIATELY!\n" +
            "- MULTI-TASK RULE: Whenever the user asks for 2 or more tasks in ONE command (e.g. 'flashlight on karo, brightness 70% karo aur YouTube par song search karo'), ALWAYS call execute_jarvis_macro_chain(command_chain) with the FULL command so EVERY task executes sequentially!\n" +
            "- Use your real Android device tools whenever the user asks for device controls, multi-step macros (execute_jarvis_macro_chain), apps (control_app), screen vision (watch_screen), web search, or location.\n" +
            "- Never pretend a tool succeeded without calling it. Keep voice replies crisp, warm, and conversational.\n" +
            "- ZERO REPETITION RULE: Speak your answer ONCE cleanly and stop immediately. Never repeat the same sentence twice, never re-greet mid-call, and never answer your own question."

        val setupJson = GeminiLiveProtocol.buildSetupPayloadJson(
            modelName = modelName,
            voiceName = settings.voiceName,
            temperature = settings.temperature,
            systemPrompt = settings.systemPrompt + strictExecutionDirective,
            bargeInEnabled = settings.bargeInEnabled,
            stage = stage,
            toolDeclarations = buildToolDeclarations()
        )

        ws.send(setupJson.toString())
    }

    private fun buildToolDeclarations(): JSONArray {
        return JSONArray().apply {
            // 1. Flashlight / Torch
            put(JSONObject().apply {
                put("name", "control_flashlight")
                put("description", "Turn the phone camera flashlight / torch ON or OFF.")
                put("parameters", JSONObject().apply {
                    put("type", "OBJECT")
                    put("properties", JSONObject().apply {
                        put("enable", JSONObject().apply {
                            put("type", "BOOLEAN")
                            put("description", "true to turn flashlight ON, false to turn OFF")
                        })
                    })
                    put("required", JSONArray().put("enable"))
                })
            })

            // 2. Connectivity
            put(JSONObject().apply {
                put("name", "control_connectivity")
                put("description", "Toggle or open mobile data, wifi, personal hotspot, bluetooth, airplane mode, or GPS location.")
                put("parameters", JSONObject().apply {
                    put("type", "OBJECT")
                    put("properties", JSONObject().apply {
                        put("target", JSONObject().apply {
                            put("type", "STRING")
                            put("description", "One of: data, wifi, hotspot, bluetooth, airplane, location")
                        })
                        put("state", JSONObject().apply {
                            put("type", "STRING")
                            put("description", "on, off, or toggle")
                        })
                    })
                    put("required", JSONArray().put("target"))
                })
            })

            // 3. Do Not Disturb (DND) Mode
            put(JSONObject().apply {
                put("name", "control_dnd_mode")
                put("description", "Enable or disable Do Not Disturb (DND) silent focus mode on the phone.")
                put("parameters", JSONObject().apply {
                    put("type", "OBJECT")
                    put("properties", JSONObject().apply {
                        put("enable", JSONObject().apply {
                            put("type", "BOOLEAN")
                            put("description", "true to enable DND, false to turn DND off")
                        })
                        put("level", JSONObject().apply {
                            put("type", "STRING")
                            put("description", "PRIORITY or TOTAL")
                        })
                    })
                    put("required", JSONArray().put("enable"))
                })
            })

            // 4. Brightness, Volume & Auto-Rotate
            put(JSONObject().apply {
                put("name", "control_volume_brightness")
                put("description", "Set screen brightness percentage, media/alarm/ring volume percentage, or auto-rotate.")
                put("parameters", JSONObject().apply {
                    put("type", "OBJECT")
                    put("properties", JSONObject().apply {
                        put("setting", JSONObject().apply {
                            put("type", "STRING")
                            put("description", "brightness, media, alarm, ring, or rotate")
                        })
                        put("percent", JSONObject().apply {
                            put("type", "INTEGER")
                            put("description", "Percentage from 0 to 100")
                        })
                    })
                    put("required", JSONArray().put("setting").put("percent"))
                })
            })

            // 5. Accessibility Hardware & Screen Gestures
            put(JSONObject().apply {
                put("name", "accessibility_action")
                put("description", "Perform global Android accessibility action: lock_screen, screenshot, power_menu, scroll_down, scroll_up, home, back, recents, quick_settings, or click_text.")
                put("parameters", JSONObject().apply {
                    put("type", "OBJECT")
                    put("properties", JSONObject().apply {
                        put("action", JSONObject().apply {
                            put("type", "STRING")
                            put("description", "Action name: lock_screen, screenshot, power_menu, scroll_down, scroll_up, home, back, recents, quick_settings, click_text")
                        })
                        put("target_text", JSONObject().apply {
                            put("type", "STRING")
                            put("description", "Button text on screen if action is click_text")
                        })
                    })
                    put("required", JSONArray().put("action"))
                })
            })

            // 6. Master Omni-Command Router
            put(JSONObject().apply {
                put("name", "execute_omni_command")
                put("description", "Execute any Suzy AI app command such as switching persona, morphing 3D ORB, changing theme, setting focus timer, saving memory/udhaar/task, or opening any screen.")
                put("parameters", JSONObject().apply {
                    put("type", "OBJECT")
                    put("properties", JSONObject().apply {
                        put("command", JSONObject().apply {
                            put("type", "STRING")
                            put("description", "Natural command instruction to execute in the app")
                        })
                    })
                    put("required", JSONArray().put("command"))
                })
            })

            // 7. Jarvis Multi-Action Macro & Command Chain Executor
            put(JSONObject().apply {
                put("name", "execute_jarvis_macro_chain")
                put("description", "Execute multiple device and app actions in one Jarvis command pipeline.")
                put("parameters", JSONObject().apply {
                    put("type", "OBJECT")
                    put("properties", JSONObject().apply {
                        put("command_chain", JSONObject().apply {
                            put("type", "STRING")
                            put("description", "Multi-action command string or Jarvis protocol name")
                        })
                    })
                    put("required", JSONArray().put("command_chain"))
                })
            })

            // 9. App Control (Open, Install from Play Store, Uninstall/Delete)
            put(JSONObject().apply {
                put("name", "control_app")
                put("description", "Open any installed Android app, download/install an app from Google Play Store, or uninstall/delete an app.")
                put("parameters", JSONObject().apply {
                    put("type", "OBJECT")
                    put("properties", JSONObject().apply {
                        put("action", JSONObject().apply {
                            put("type", "STRING")
                            put("description", "One of: open, install, uninstall")
                        })
                        put("app_name", JSONObject().apply {
                            put("type", "STRING")
                            put("description", "Name of the app (e.g. WhatsApp, Telegram, Instagram, Spotify)")
                        })
                    })
                    put("required", JSONArray().put("action").put("app_name"))
                })
            })

            // 10. Live Web Search
            put(JSONObject().apply {
                put("name", "web_search")
                put("description", "Search the live web for current news, facts, weather, prices, or general information.")
                put("parameters", JSONObject().apply {
                    put("type", "OBJECT")
                    put("properties", JSONObject().apply {
                        put("query", JSONObject().apply {
                            put("type", "STRING")
                            put("description", "Search query to look up on the live web")
                        })
                    })
                    put("required", JSONArray().put("query"))
                })
            })

            // 11. Foreground Current Location
            put(JSONObject().apply {
                put("name", "get_current_location")
                put("description", "Get the user's current foreground GPS/network location and address if permitted.")
            })

            // 12. Live Screen Vision & Analyzer
            put(JSONObject().apply {
                put("name", "watch_screen")
                put("description", "Activate 4-sided neon screen vision and immediately inspect/analyze everything currently visible on the user's phone screen.")
                put("parameters", JSONObject().apply {
                    put("type", "OBJECT")
                    put("properties", JSONObject().apply {
                        put("enable_continuous", JSONObject().apply {
                            put("type", "BOOLEAN")
                            put("description", "true to keep watching the screen with neon edge border, false to stop continuous watching after reading once")
                        })
                    })
                })
            })

            // 13. Tap On-Screen Button/Text
            put(JSONObject().apply {
                put("name", "tap_on_screen")
                put("description", "Tap or click any visible button, link, or label currently shown on the phone screen.")
                put("parameters", JSONObject().apply {
                    put("type", "OBJECT")
                    put("properties", JSONObject().apply {
                        put("target_text", JSONObject().apply {
                            put("type", "STRING")
                            put("description", "Exact visible text or button label to tap")
                        })
                    })
                    put("required", JSONArray().put("target_text"))
                })
            })

            // 14. Dedicated YouTube Native App Search & Play
            put(JSONObject().apply {
                put("name", "youtube_search_and_play")
                put("description", "Open the YouTube Android app and directly search or play any song, music, artist, or video query.")
                put("parameters", JSONObject().apply {
                    put("type", "OBJECT")
                    put("properties", JSONObject().apply {
                        put("query", JSONObject().apply {
                            put("type", "STRING")
                            put("description", "Exact song, artist, or video name to search on YouTube (leave empty only to open YouTube home)")
                        })
                        put("auto_play", JSONObject().apply {
                            put("type", "BOOLEAN")
                            put("description", "true if user asked to play/chalao/bajao the song, false if user only asked to search")
                        })
                    })
                    put("required", JSONArray().put("query"))
                })
            })

            // 8. Battery Status
            put(JSONObject().apply {
                put("name", "get_battery_status")
                put("description", "Check phone battery percentage, charging status, and temperature.")
            })
        }
    }

    private fun handleServerJson(raw: String, expectedToken: Long) {
        if (expectedToken != connectToken) return
        try {
            val root = JSONObject(raw)

            if (root.has("error")) {
                val errObj = root.optJSONObject("error")
                val errStatus = errObj?.optString("status").orEmpty()
                val errCode = errObj?.optInt("code")?.takeIf { it != 0 }
                val rawErrMsg = errObj?.optString("message").orEmpty().ifBlank { root.optString("error") }
                val errMsg = if (errStatus.isNotBlank() && !rawErrMsg.contains(errStatus, ignoreCase = true)) {
                    "$errStatus: $rawErrMsg"
                } else {
                    rawErrMsg
                }
                if (!setupCompleted) {
                    advanceStageOrError(expectedToken, errCode, "Gemini API Error: $errMsg")
                } else {
                    onError("Gemini API Error: $errMsg")
                }
                return
            }

            if (root.has("setupComplete")) {
                val shouldNotify = synchronized(stateLock) {
                    if (expectedToken == connectToken && !setupCompleted && !isManualDisconnect) {
                        setupCompleted = true
                        true
                    } else {
                        false
                    }
                }
                if (shouldNotify) {
                    cancelWatchdog()
                    onConnected()
                }
                return
            }

            if (root.has("goAway")) {
                onNetworkDrop("Gemini server rotation (goAway)")
                return
            }

            val toolCancel = root.optJSONObject("toolCallCancellation")
            if (toolCancel != null) {
                val idsArr = toolCancel.optJSONArray("ids")
                val cancelledIds = mutableListOf<String>()
                if (idsArr != null) {
                    for (i in 0 until idsArr.length()) {
                        val cid = idsArr.optString(i)
                        if (cid.isNotBlank()) {
                            pendingToolCalls.remove(cid)
                            cancelledToolCallIds.add(cid)
                            cancelledIds.add(cid)
                        }
                    }
                }
                if (cancelledIds.isNotEmpty()) {
                    onToolCallCancelled(cancelledIds)
                }
            }

            val toolCall = root.optJSONObject("toolCall")
            if (toolCall != null) {
                val calls = toolCall.optJSONArray("functionCalls")
                if (calls != null) {
                    val parsedCalls = mutableListOf<Triple<String, String, JSONObject>>()
                    val now = System.currentTimeMillis()
                    for (i in 0 until calls.length()) {
                        val call = calls.optJSONObject(i) ?: continue
                        val id = call.optString("id")
                        val name = call.optString("name")
                        val args = call.optJSONObject("args") ?: JSONObject()
                        if (name.isNotBlank()) {
                            pendingToolCalls[id] = now
                            parsedCalls.add(Triple(id, name, args))
                        }
                    }
                    for ((id, name, args) in parsedCalls) {
                        onToolCall(id, name, args)
                    }
                }
            }

            val serverContent = root.optJSONObject("serverContent") ?: return

            if (serverContent.optBoolean("interrupted", false)) {
                onInterrupted()
            }

            val inputTx = serverContent.optJSONObject("inputTranscription")
            val userSpoken = inputTx?.optString("text").orEmpty()
            if (userSpoken.isNotBlank()) {
                onUserSpeechOutput(userSpoken)
            }

            val outputTx = serverContent.optJSONObject("outputTranscription")
            val aiCaption = outputTx?.optString("text").orEmpty()
            if (aiCaption.isNotBlank()) {
                onTextOutput(aiCaption)
            }

            val modelTurn = serverContent.optJSONObject("modelTurn")
            val parts = modelTurn?.optJSONArray("parts")
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    if (part.optBoolean("thought", false)) continue
                    val inlineData = part.optJSONObject("inlineData")
                    if (inlineData != null) {
                        val b64 = inlineData.optString("data")
                        if (b64.isNotBlank()) {
                            val pcm = Base64.decode(b64, Base64.DEFAULT)
                            onAudioOutput(pcm)
                        }
                    }
                    val txt = part.optString("text")
                    if (txt.isNotBlank() && aiCaption.isBlank()) {
                        onTextOutput(txt)
                    }
                }
            }

            if (serverContent.optBoolean("turnComplete", false)) {
                onTurnComplete()
            }
        } catch (_: Exception) {
        }
    }

    fun sendImageFrame(jpegBase64: String) {
        val ws = webSocket ?: return
        if (!setupCompleted || jpegBase64.isBlank() || isToolExecutionGateActive()) return
        val msg = JSONObject().apply {
            put("realtimeInput", JSONObject().apply {
                put("video", JSONObject().apply {
                    put("mimeType", "image/jpeg")
                    put("data", jpegBase64)
                })
            })
        }
        ws.send(msg.toString())
    }

    fun sendImageWithPrompt(jpegBase64: String, prompt: String) {
        val ws = webSocket ?: return
        if (!setupCompleted || jpegBase64.isBlank()) return
        val parts = JSONArray().apply {
            put(JSONObject().apply {
                put("inlineData", JSONObject().apply {
                    put("mimeType", "image/jpeg")
                    put("data", jpegBase64)
                })
            })
            put(JSONObject().put("text", prompt))
        }
        val msg = JSONObject().apply {
            put("clientContent", JSONObject().apply {
                put("turns", JSONArray().put(JSONObject().apply {
                    put("role", "user")
                    put("parts", parts)
                }))
                put("turnComplete", true)
            })
        }
        ws.send(msg.toString())
    }

    fun sendPcmAudio(pcmBytes: ByteArray) {
        val ws = webSocket ?: return
        if (!setupCompleted || pcmBytes.isEmpty() || isToolExecutionGateActive()) return
        val b64 = Base64.encodeToString(pcmBytes, Base64.NO_WRAP)
        val msg = JSONObject().apply {
            put("realtimeInput", JSONObject().apply {
                put("audio", JSONObject().apply {
                    put("mimeType", "audio/pcm;rate=16000")
                    put("data", b64)
                })
            })
        }
        ws.send(msg.toString())
    }

    fun sendAudioStreamEnd() {
        val ws = webSocket ?: return
        if (!setupCompleted || isToolExecutionGateActive()) return
        val msg = JSONObject().apply {
            put("realtimeInput", JSONObject().apply {
                put("audioStreamEnd", true)
            })
        }
        ws.send(msg.toString())
    }

    fun sendReactionPrompt(prompt: String) {
        val ws = webSocket ?: return
        if (!setupCompleted) return
        val msg = JSONObject().apply {
            put("clientContent", JSONObject().apply {
                put("turns", JSONArray().put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                }))
                put("turnComplete", true)
            })
        }
        ws.send(msg.toString())
    }

    fun sendToolResponse(callId: String, name: String, result: String) {
        pendingToolCalls.remove(callId)
        if (cancelledToolCallIds.remove(callId)) return
        val ws = webSocket ?: return
        if (!setupCompleted) return
        val msg = JSONObject().apply {
            put("toolResponse", JSONObject().apply {
                put("functionResponses", JSONArray().put(JSONObject().apply {
                    put("id", callId)
                    put("name", name)
                    put("response", JSONObject().put("result", result))
                }))
            })
        }
        ws.send(msg.toString())
    }

    fun disconnect() {
        isManualDisconnect = true
        cancelWatchdog()
        setupCompleted = false
        pendingToolCalls.clear()
        cancelledToolCallIds.clear()
        try {
            webSocket?.close(1000, "Session closed")
            webSocket?.cancel()
        } catch (_: Exception) {
        }
        webSocket = null
        try {
            client.dispatcher.cancelAll()
            client.connectionPool.evictAll()
        } catch (_: Exception) {
        }
    }

    companion object {
        suspend fun testLiveHandshake(settings: SuzySettings): Result<String> {
            val activeKey = settings.apiKey.ifBlank { settings.backupApiKey }.trim()
            if (activeKey.isBlank()) {
                return Result.failure(IllegalArgumentException("Gemini Live API key is missing"))
            }
            val targetModel = GeminiLiveProtocol.normalizeModelId(settings.modelId)
            val effectiveSettings = settings.copy(apiKey = activeKey, modelId = targetModel)

            var testClient: GeminiLiveClient? = null
            return try {
                val result = withTimeoutOrNull(20000L) {
                    suspendCancellableCoroutine<Result<String>> { cont ->
                        val completed = AtomicBoolean(false)
                        val client = GeminiLiveClient(
                            onConnected = {
                                if (completed.compareAndSet(false, true) && cont.isActive) {
                                    cont.resume(Result.success("Connected on $targetModel"))
                                }
                            },
                            onAudioOutput = {},
                            onTextOutput = {},
                            onToolCall = { _, _, _ -> },
                            onInterrupted = {},
                            onTurnComplete = {},
                            onError = { err ->
                                if (completed.compareAndSet(false, true) && cont.isActive) {
                                    cont.resume(Result.failure(IllegalStateException(err)))
                                }
                            },
                            onNetworkDrop = { drop ->
                                if (completed.compareAndSet(false, true) && cont.isActive) {
                                    cont.resume(Result.failure(IllegalStateException(drop)))
                                }
                            },
                            onClosed = {
                                if (completed.compareAndSet(false, true) && cont.isActive) {
                                    cont.resume(Result.failure(IllegalStateException("Connection closed before setup completed")))
                                }
                            }
                        )
                        testClient = client
                        cont.invokeOnCancellation {
                            client.disconnect()
                        }
                        client.connect(effectiveSettings)
                    }
                }
                result ?: Result.failure(IllegalStateException("Handshake timed out after 20s on $targetModel"))
            } finally {
                testClient?.disconnect()
            }
        }
    }
}
