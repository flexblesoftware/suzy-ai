package com.suzy.ai.network

import android.os.Handler
import android.os.Looper
import android.util.Base64
import com.suzy.ai.data.SuzySettings
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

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
    private val onClosed: () -> Unit
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var webSocket: WebSocket? = null

    @Volatile
    private var setupCompleted = false

    @Volatile
    private var currentTier = 0

    @Volatile
    private var lastSettings: SuzySettings? = null

    @Volatile
    private var activeModelUsed: String = ""

    @Volatile
    private var isManualDisconnect = false

    private var setupWatchdog: Runnable? = null

    private fun resolveTierConfig(baseModelId: String, tier: Int): Triple<String, Boolean, String> {
        val clean = baseModelId.trim().ifBlank { "models/gemini-3.8-live" }
        val normalized = if (clean.startsWith("models/")) clean else "models/$clean"
        return when (tier) {
            0 -> Triple(normalized, true, "v1beta")
            1 -> Triple(normalized, false, "v1beta")
            2 -> Triple("models/gemini-3.8-live", false, "v1beta")
            3 -> Triple("models/gemini-3.8-live", false, "v1alpha")
            else -> Triple("models/gemini-2.5-flash-native-audio-preview-12-2025", false, "v1beta")
        }
    }

    fun connect(settings: SuzySettings, tier: Int = 0) {
        cancelWatchdog()
        isManualDisconnect = false
        try { webSocket?.close(1000, "Switching") } catch (_: Exception) {}
        webSocket = null
        setupCompleted = false
        currentTier = tier
        lastSettings = settings

        val (targetModel, useExtendedConfig, apiVer) = resolveTierConfig(settings.modelId, tier)
        activeModelUsed = targetModel

        val apiKey = settings.apiKey.trim()
        val url = "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.$apiVer.GenerativeService.BidiGenerateContent?key=$apiKey"
        val request = Request.Builder().url(url).build()

        // 7-second watchdog: if Google server silently hangs on an invalid model (like 3.8-live), auto-fallback!
        val watchdog = Runnable {
            if (!setupCompleted && !isManualDisconnect) {
                tryNextFallbackOrError("Setup timeout on $targetModel")
            }
        }
        setupWatchdog = watchdog
        mainHandler.postDelayed(watchdog, 10000L)

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                sendSetupPayload(webSocket, settings, targetModel, useExtendedConfig)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleServerJson(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                handleServerJson(bytes.utf8())
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                cancelWatchdog()
                try { webSocket.close(1000, null) } catch (_: Exception) {}
                if (!isManualDisconnect && code != 1000) {
                    val detail = reason.ifBlank { "Server closed with code $code" }
                    if (code == 1007 || code == 1008 || detail.contains("not found", true) || detail.contains("invalid", true) || detail.contains("not supported", true)) {
                        tryNextFallbackOrError("Gemini ($code): $detail")
                    } else if (setupCompleted && (code == 1001 || code == 1006 || code == 1011 || code == 1012)) {
                        onNetworkDrop("Connection interrupted ($code)")
                    } else {
                        onError("Gemini Closed ($code): $detail")
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                cancelWatchdog()
                if (isManualDisconnect) return
                val msg = t.message ?: response?.message ?: "WebSocket connection failed"
                if (!setupCompleted) {
                    tryNextFallbackOrError(msg)
                } else {
                    onNetworkDrop(msg)
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                cancelWatchdog()
                if (isManualDisconnect) {
                    onClosed()
                    return
                }
                if (code == 1000) {
                    onClosed()
                }
            }
        })
    }

    private fun tryNextFallbackOrError(reason: String) {
        cancelWatchdog()
        val s = lastSettings
        if (s != null && currentTier < 4) {
            connect(s, tier = currentTier + 1)
            return
        }
        val modelUsed = activeModelUsed.ifBlank { "selected model" }
        onError("Live Voice handshake failed on '$modelUsed' ($reason). Check your Gemini API key in Settings > 2. Gemini Live Voice Studio.")
    }

    private fun cancelWatchdog() {
        setupWatchdog?.let { mainHandler.removeCallbacks(it) }
        setupWatchdog = null
    }

    private fun sendSetupPayload(ws: WebSocket, settings: SuzySettings, modelName: String, useExtendedConfig: Boolean) {
        val strictExecutionDirective = "\n\n[LIVE CALL VISION, CAMERA & TOOL PROTOCOL]:\n" +
            "- LIVE VISUAL STREAMING: When the user shares their phone screen or turns on their live camera, you receive continuous real-time JPEG frames via realtimeInput.video (~1 FPS).\n" +
            "- Look directly at the latest visual frame immediately when the user asks what is on screen or in front of the camera. Answer fast, accurately, and naturally — NEVER say 'I cannot see your screen' or 'send a screenshot' when frames are arriving.\n" +
            "- YOUTUBE RULE: Whenever the user asks to open YouTube, search a song/video on YouTube, or play something on YouTube, ALWAYS call youtube_search_and_play(query, auto_play) IMMEDIATELY!\n" +
            "- MULTI-TASK RULE: Whenever the user asks for 2 or more tasks in ONE command (e.g. 'flashlight on karo, brightness 70% karo aur YouTube par song search karo'), ALWAYS call execute_jarvis_macro_chain(command_chain) with the FULL command so EVERY task executes sequentially!\n" +
            "- Use your real Android device tools whenever the user asks for device controls, multi-step macros (execute_jarvis_macro_chain), apps (control_app), screen vision (watch_screen), web search, or location.\n" +
            "- Never pretend a tool succeeded without calling it. Keep voice replies crisp, warm, and conversational.\n" +
            "- ZERO REPETITION RULE: Speak your answer ONCE cleanly and stop immediately. Never repeat the same sentence twice, never re-greet mid-call, and never answer your own question."

        val setupJson = JSONObject().apply {
            put("setup", JSONObject().apply {
                put("model", modelName)
                put("generationConfig", JSONObject().apply {
                    put("responseModalities", JSONArray().put("AUDIO"))
                    put("temperature", settings.temperature.toDouble())
                    if (useExtendedConfig && modelName.contains("2.5", ignoreCase = true) && !modelName.contains("3.8", ignoreCase = true)) {
                        put("thinkingConfig", JSONObject().apply {
                            put("thinkingBudget", 0)
                        })
                    }
                    put("speechConfig", JSONObject().apply {
                        put("voiceConfig", JSONObject().apply {
                            put("prebuiltVoiceConfig", JSONObject().apply {
                                put("voiceName", settings.voiceName)
                            })
                        })
                    })
                })
                if (useExtendedConfig) {
                    put("realtimeInputConfig", JSONObject().apply {
                        put("automaticActivityDetection", JSONObject().apply {
                            put("disabled", false)
                            put("startOfSpeechSensitivity", "START_SENSITIVITY_HIGH")
                            put("endOfSpeechSensitivity", "END_SENSITIVITY_LOW")
                            put("prefixPaddingMs", 250)
                            put("silenceDurationMs", 1800)
                        })
                        put("activityHandling", if (settings.bargeInEnabled) "START_OF_ACTIVITY_INTERRUPTS" else "NO_INTERRUPTION")
                    })
                }
                if (currentTier <= 4) {
                    put("inputAudioTranscription", JSONObject())
                    put("outputAudioTranscription", JSONObject())
                }
                put("systemInstruction", JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put("text", settings.systemPrompt + strictExecutionDirective)))
                })
                put("tools", JSONArray().put(JSONObject().apply {
                    put("functionDeclarations", buildToolDeclarations())
                }))
            })
        }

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

            // 15. Proactive Long-Term Memory Saver
            put(JSONObject().apply {
                put("name", "save_long_term_memory")
                put("description", "Save an important personal fact, event, ongoing project, plan, relationship detail, or user preference into permanent long-term memory so you remember it across all future sessions.")
                put("parameters", JSONObject().apply {
                    put("type", "OBJECT")
                    put("properties", JSONObject().apply {
                        put("category", JSONObject().apply {
                            put("type", "STRING")
                            put("description", "Category: Profile, Event, Project, Preference, Routine, Relationship, or Goals")
                        })
                        put("fact", JSONObject().apply {
                            put("type", "STRING")
                            put("description", "Concise clear memory to remember permanently")
                        })
                    })
                    put("required", JSONArray().put("category").put("fact"))
                })
            })

            // 8. Battery Status
            put(JSONObject().apply {
                put("name", "get_battery_status")
                put("description", "Check phone battery percentage, charging status, and temperature.")
            })
        }
    }

    private fun handleServerJson(raw: String) {
        try {
            val root = JSONObject(raw)

            if (root.has("error")) {
                val errObj = root.optJSONObject("error")
                val errMsg = errObj?.optString("message").orEmpty().ifBlank { root.optString("error") }
                if (!setupCompleted) {
                    tryNextFallbackOrError("Gemini API Error: $errMsg")
                } else {
                    onError("Gemini API Error: $errMsg")
                }
                return
            }

            if (root.has("setupComplete") && !setupCompleted) {
                cancelWatchdog()
                setupCompleted = true
                onConnected()
                return
            }

            val toolCall = root.optJSONObject("toolCall")
            if (toolCall != null) {
                val calls = toolCall.optJSONArray("functionCalls")
                if (calls != null) {
                    for (i in 0 until calls.length()) {
                        val call = calls.optJSONObject(i) ?: continue
                        val id = call.optString("id")
                        val name = call.optString("name")
                        val args = call.optJSONObject("args") ?: JSONObject()
                        if (name.isNotBlank()) {
                            onToolCall(id, name, args)
                        }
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
        if (!setupCompleted || jpegBase64.isBlank()) return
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
        if (!setupCompleted || pcmBytes.isEmpty()) return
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
        if (!setupCompleted) return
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
        val ws = webSocket ?: return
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
}
