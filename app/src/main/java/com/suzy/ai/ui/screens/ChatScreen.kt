package com.suzy.ai.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.net.Uri
import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import java.util.Locale
import kotlin.math.sin
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suzy.ai.brain.AgentStepTrace
import com.suzy.ai.brain.PendingConfirmationRequest
import com.suzy.ai.data.ChatMessageItem
import com.suzy.ai.data.SuzySettings
import com.suzy.ai.ui.components.GlassCard
import com.suzy.ai.ui.theme.NeonCyan
import com.suzy.ai.ui.theme.NeonPink
import com.suzy.ai.ui.theme.NeonPurple
import com.suzy.ai.ui.theme.TextPrimary
import com.suzy.ai.ui.theme.TextSecondary

@Composable
fun ChatScreen(
    settings: SuzySettings,
    messages: List<ChatMessageItem>,
    isSending: Boolean,
    streamingText: String = "",
    agentTrace: List<AgentStepTrace> = emptyList(),
    pendingConfirmation: PendingConfirmationRequest? = null,
    isAgentWorkflowActive: Boolean = false,
    onApproveConfirmation: () -> Unit = {},
    onDismissConfirmation: () -> Unit = {},
    onCancelAgentWorkflow: () -> Unit = {},
    onStopGeneration: () -> Unit = {},
    onRegenerateLast: () -> Unit = {},
    onSendMessage: (text: String, imageBase64: String?, attachmentLabel: String) -> Unit,
    onSpeakInGeminiVoice: (String) -> Unit,
    onSetDictationActive: (Boolean) -> Unit = {},
    onGoLiveCall: () -> Unit = {},
    onClearChat: () -> Unit
) {
    val context = LocalContext.current
    var inputText by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var showSearch by remember { mutableStateOf(false) }
    var attachedImageB64 by remember { mutableStateOf<String?>(null) }
    var attachedLabel by remember { mutableStateOf("") }
    var isDictating by remember { mutableStateOf(false) }
    var dictationStatus by remember { mutableStateOf("") }
    var showClearConfirm by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()

    val filteredMessages = remember(messages, searchQuery) {
        if (searchQuery.isBlank()) messages
        else messages.filter { it.text.contains(searchQuery, ignoreCase = true) }
    }

    LaunchedEffect(filteredMessages.size) {
        if (filteredMessages.isNotEmpty()) {
            listState.animateScrollToItem(filteredMessages.lastIndex)
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                if (bytes != null && bytes.size <= 4_000_000) {
                    attachedImageB64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                    attachedLabel = "Image Attached (${bytes.size / 1024} KB)"
                } else {
                    Toast.makeText(context, "Image 4MB se chhoti chunein", Toast.LENGTH_SHORT).show()
                }
            } catch (_: Exception) {
            }
        }
    }

    var speechRecognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var lastPartialSpoken by remember { mutableStateOf("") }
    var autoSendVoice by remember { mutableStateOf(false) }
    var liveVoiceRms by remember { mutableFloatStateOf(0.08f) }
    var voiceLangMode by remember { mutableIntStateOf(0) } // 0=Auto/Hinglish(en-IN), 1=Hindi(hi-IN), 2=English(en-US)
    var offlineRetryUsed by remember { mutableStateOf(false) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var pendingStartRunnable by remember { mutableStateOf<Runnable?>(null) }

    val voiceLangOptions = listOf(
        "HI-EN" to "en-IN",
        "HINDI" to "hi-IN",
        "ENG" to "en-US"
    )

    fun resolveSpeechLocaleTag(): String {
        if (voiceLangMode in voiceLangOptions.indices && voiceLangMode != 0) {
            return voiceLangOptions[voiceLangMode].second
        }
        val lang = settings.conversationLanguage.lowercase(Locale.US)
        return when {
            lang.contains("hindi") && !lang.contains("hinglish") -> "hi-IN"
            lang.contains("urdu") -> "ur-IN"
            lang.contains("tamil") -> "ta-IN"
            lang.contains("telugu") -> "te-IN"
            lang.contains("marathi") -> "mr-IN"
            lang.contains("bengali") -> "bn-IN"
            lang.contains("gujarati") -> "gu-IN"
            lang.contains("kannada") -> "kn-IN"
            lang.contains("punjabi") -> "pa-IN"
            else -> "en-IN"
        }
    }

    fun buildNativeSpeechIntent(preferOffline: Boolean = false): Intent {
        val langTag = resolveSpeechLocaleTag()
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to ${settings.activePersonaName}...")
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 5000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 4000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 3000L)
            if (preferOffline) {
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }
    }

    fun applyRecognizedSpeech(spoken: String, forceSendNow: Boolean = false) {
        val clean = spoken.trim()
        if (clean.isBlank()) return
        val combined = if (inputText.isBlank()) clean else "$inputText $clean"
        if (autoSendVoice || forceSendNow) {
            onSendMessage(combined, attachedImageB64, attachedLabel)
            inputText = ""
            attachedImageB64 = null
            attachedLabel = ""
        } else {
            inputText = combined
        }
    }

    fun stopDictationCleanly(notifyParent: Boolean = true) {
        pendingStartRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingStartRunnable = null
        lastPartialSpoken = ""
        liveVoiceRms = 0.08f
        if (isDictating || speechRecognizer != null) {
            isDictating = false
            dictationStatus = ""
            val sr = speechRecognizer
            speechRecognizer = null
            mainHandler.post {
                try { sr?.stopListening() } catch (_: Exception) {}
                try { sr?.cancel() } catch (_: Exception) {}
                try { sr?.destroy() } catch (_: Exception) {}
            }
            if (notifyParent) {
                onSetDictationActive(false)
            }
        }
    }

    // Official Android System Native Voice Mic Dialog Fallback (100% reliable on every Android OEM)
    val nativeVoiceModalLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        isDictating = false
        dictationStatus = ""
        liveVoiceRms = 0.08f
        onSetDictationActive(false)
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            applyRecognizedSpeech(spoken)
        }
    }

    fun launchSystemNativeVoiceFallback() {
        stopDictationCleanly(notifyParent = false)
        onSetDictationActive(true)
        isDictating = true
        dictationStatus = "Opening Android Native Voice Mic..."
        try {
            nativeVoiceModalLauncher.launch(buildNativeSpeechIntent(preferOffline = false))
        } catch (_: Exception) {
            isDictating = false
            dictationStatus = ""
            onSetDictationActive(false)
            Toast.makeText(context, "Google Speech Services not found — please enable Google app", Toast.LENGTH_LONG).show()
        }
    }

    fun startDictationWithPermission(preferOffline: Boolean = false) {
        stopDictationCleanly(notifyParent = false)
        onSetDictationActive(true)
        isDictating = true
        lastPartialSpoken = ""
        liveVoiceRms = 0.12f
        if (!preferOffline) offlineRetryUsed = false
        dictationStatus = if (preferOffline) "Offline Voice Mic listening..." else "Listening... speak clearly"

        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            launchSystemNativeVoiceFallback()
            return
        }

        val startTask = Runnable {
            pendingStartRunnable = null
            if (!isDictating) return@Runnable
            try {
                val sr = SpeechRecognizer.createSpeechRecognizer(context)
                speechRecognizer = sr
                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        isDictating = true
                        dictationStatus = "Listening (${voiceLangOptions[voiceLangMode].first})..."
                    }
                    override fun onBeginningOfSpeech() {
                        dictationStatus = "Hearing your voice..."
                    }
                    override fun onRmsChanged(rmsdB: Float) {
                        val norm = ((rmsdB + 2f) / 12f).coerceIn(0.08f, 1.0f)
                        liveVoiceRms = liveVoiceRms * 0.45f + norm * 0.55f
                    }
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {
                        liveVoiceRms = 0.10f
                        dictationStatus = "Processing speech..."
                    }
                    override fun onError(error: Int) {
                        val savedPartial = lastPartialSpoken.trim()
                        if (savedPartial.isNotBlank() && (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)) {
                            applyRecognizedSpeech(savedPartial)
                            stopDictationCleanly(notifyParent = true)
                            return
                        }
                        if ((error == SpeechRecognizer.ERROR_NETWORK || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT) && !offlineRetryUsed) {
                            offlineRetryUsed = true
                            startDictationWithPermission(preferOffline = true)
                            return
                        }
                        if (error == SpeechRecognizer.ERROR_CLIENT ||
                            error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                            error == SpeechRecognizer.ERROR_AUDIO ||
                            error == SpeechRecognizer.ERROR_SERVER
                        ) {
                            launchSystemNativeVoiceFallback()
                            return
                        }
                        val errLabel = when (error) {
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required"
                            SpeechRecognizer.ERROR_NO_MATCH -> "Aawaz samajh nahi aayi — phir bolein"
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Koi aawaz nahi sunayi di — phir try karein"
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Internet slow hai voice recognition ke liye"
                            else -> "Voice mic stopped ($error)"
                        }
                        Toast.makeText(context, errLabel, Toast.LENGTH_SHORT).show()
                        stopDictationCleanly(notifyParent = true)
                    }
                    override fun onResults(results: Bundle?) {
                        val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull().orEmpty().ifBlank { lastPartialSpoken }
                        applyRecognizedSpeech(spoken)
                        stopDictationCleanly(notifyParent = true)
                    }
                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                        if (partial.isNotBlank()) {
                            lastPartialSpoken = partial
                            dictationStatus = partial
                        }
                    }
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
                sr.startListening(buildNativeSpeechIntent(preferOffline = preferOffline))
            } catch (_: Exception) {
                launchSystemNativeVoiceFallback()
            }
        }
        pendingStartRunnable = startTask
        mainHandler.postDelayed(startTask, 240L)
    }

    val dictationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startDictationWithPermission()
        } else {
            Toast.makeText(context, "Microphone permission is required for voice input", Toast.LENGTH_LONG).show()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            stopDictationCleanly(notifyParent = true)
        }
    }

    val quickPrompts = listOf(
        "YouTube खोलो और YouTube पर Kesariya song सर्च करो",
        "Flashlight on karo, brightness 70% karo aur YouTube par Arijit Singh song chalao",
        "Screen dekho aur batao kya dikh raha hai",
        "Play Store खोलो, मीशो ऐप डाउनलोड करो, डाउनलोड होने के बाद उसे ओपन करो",
        "Meesho app uninstall karo",
        "Search the web for latest Android news",
        "Where am I right now?",
        "Battery status batao",
        "Boss briefing do",
        "Vikram hero persona lagao",
        "ARC Reactor ORB lagao",
        "25 min focus timer lagao",
        "Aaj ka hisab batao"
    )

    if (showClearConfirm) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = Color(0xFF101226),
            title = { Text("Clear Chat History?", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("This will permanently remove all local chat messages.", color = TextSecondary, fontSize = 13.sp) },
            confirmButton = {
                androidx.compose.material3.Button(
                    onClick = { showClearConfirm = false; onClearChat() },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                ) { Text("CLEAR", color = Color.White, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showClearConfirm = false }) {
                    Text("CANCEL", color = NeonCyan)
                }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${settings.activePersonaName.uppercase()} • AI CHAT & COMMANDS",
                    color = NeonCyan,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.3.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "[NEW] ${settings.chatProvider.uppercase()} Streaming • ${settings.chatModelId}",
                    color = TextSecondary,
                    fontSize = 10.sp
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GlassCard(shape = CircleShape, accentBorder = if (showSearch) NeonCyan else null) {
                    IconButton(onClick = { showSearch = !showSearch; if (!showSearch) searchQuery = "" }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Search, contentDescription = "Search Chat", tint = NeonCyan, modifier = Modifier.size(18.dp))
                    }
                }
                if (messages.isNotEmpty()) {
                    GlassCard(shape = CircleShape) {
                        IconButton(onClick = { showClearConfirm = true }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear Chat", tint = TextSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        if (showSearch) {
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search messages...", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Quick Command & Prompt Chips
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            quickPrompts.forEach { qp ->
                GlassCard(
                    shape = RoundedCornerShape(50),
                    accentBorder = NeonPurple,
                    modifier = Modifier.clickable {
                        onSendMessage(qp, null, "")
                    }
                ) {
                    Text(
                        text = qp,
                        color = TextPrimary,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Messages List
        if (filteredMessages.isEmpty()) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                GlassCard(shape = RoundedCornerShape(22.dp), accentBorder = NeonPurple, modifier = Modifier.padding(16.dp)) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = NeonPink, modifier = Modifier.size(32.dp))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "${settings.activePersonaName} Ready in Chat & Command Mode",
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Koi bhi sawaal poochho, photo attach karo, ya seedha command likho jaise:\n• \"Vikram South Hero persona lagao\"\n• \"Brightness 40% karo aur 15 min timer lagao\"\n• \"Rahul ke 500 rupaye udhaar mein likho\"",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                items(filteredMessages, key = { it.id }) { msg ->
                    val isUser = msg.role == "user"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                    ) {
                        GlassCard(
                            shape = RoundedCornerShape(
                                topStart = 18.dp,
                                topEnd = 18.dp,
                                bottomStart = if (isUser) 18.dp else 4.dp,
                                bottomEnd = if (isUser) 4.dp else 18.dp
                            ),
                            accentBorder = if (isUser) NeonCyan else NeonPink,
                            modifier = Modifier.widthIn(max = 300.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isUser) settings.ownerName.uppercase() else msg.personaName.uppercase(),
                                        color = if (isUser) NeonCyan else NeonPink,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.8.sp
                                    )
                                    Text(text = msg.timestamp, color = TextSecondary, fontSize = 9.sp)
                                }

                                if (msg.attachmentLabel.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(text = "[${msg.attachmentLabel}]", color = NeonCyan, fontSize = 10.sp)
                                }

                                if (msg.commandExecuted.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "⚡ Executed: ${msg.commandExecuted}",
                                        color = Color(0xFF34D399),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }

                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = msg.text,
                                    color = TextPrimary,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp
                                )

                                if (!isUser) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.clickable { onSpeakInGeminiVoice(msg.text) }
                                        ) {
                                            Icon(Icons.Rounded.VolumeUp, contentDescription = "Speak", tint = NeonCyan, modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(3.dp))
                                            Text("Speak", color = NeonCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.clickable {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                cm.setPrimaryClip(ClipData.newPlainText("SuzyReply", msg.text))
                                                Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                                            }
                                        ) {
                                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = TextSecondary, modifier = Modifier.size(13.dp))
                                            Spacer(modifier = Modifier.width(3.dp))
                                            Text("Copy", color = TextSecondary, fontSize = 10.sp)
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.clickable {
                                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/plain"
                                                    putExtra(Intent.EXTRA_TEXT, msg.text)
                                                }
                                                context.startActivity(Intent.createChooser(sendIntent, "Share via"))
                                            }
                                        ) {
                                            Icon(Icons.Rounded.Share, contentDescription = "Share", tint = TextSecondary, modifier = Modifier.size(13.dp))
                                            Spacer(modifier = Modifier.width(3.dp))
                                            Text("Share", color = TextSecondary, fontSize = 10.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (pendingConfirmation != null) {
            GlassCard(
                shape = RoundedCornerShape(14.dp),
                accentBorder = Color(0xFFEF4444),
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "⚠️ ${pendingConfirmation.title} [${pendingConfirmation.riskLevel} RISK]",
                        color = Color(0xFFEF4444),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(pendingConfirmation.description, color = TextPrimary, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        androidx.compose.material3.Button(
                            onClick = onApproveConfirmation,
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                            modifier = Modifier.weight(1f)
                        ) { Text("APPROVE & EXECUTE", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                        androidx.compose.material3.Button(
                            onClick = onDismissConfirmation,
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Color(0xFF334155)),
                            modifier = Modifier.weight(1f)
                        ) { Text("CANCEL", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }

        if (isAgentWorkflowActive) {
            GlassCard(
                shape = RoundedCornerShape(12.dp),
                accentBorder = NeonCyan,
                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("AGENT MULTI-STEP PIPELINE RUNNING...", color = NeonCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = "STOP AGENT",
                        color = Color(0xFFEF4444),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { onCancelAgentWorkflow() }
                    )
                }
            }
        }

        if (agentTrace.isNotEmpty()) {
            GlassCard(
                shape = RoundedCornerShape(12.dp),
                accentBorder = Color(0xFF34D399),
                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("PRO AGENT EXECUTION TRACE", color = Color(0xFF34D399), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                    agentTrace.forEach { step ->
                        Text(
                            text = "• ${step.toolName} [${step.status} • ${step.riskLevel} • ${step.latencyMs}ms]: ${step.observation}",
                            color = if (step.status == "ERROR") Color(0xFFEF4444) else TextPrimary,
                            fontSize = 10.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (isSending) {
            GlassCard(
                shape = RoundedCornerShape(14.dp),
                accentBorder = NeonPink,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp, color = NeonPink)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("${settings.activePersonaName} is streaming...", color = NeonPink, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            text = "STOP",
                            color = Color(0xFFEF4444),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { onStopGeneration() }
                        )
                    }
                    if (streamingText.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(streamingText, color = TextPrimary, fontSize = 12.sp, lineHeight = 17.sp)
                    }
                }
            }
        } else if (messages.any { it.role == "user" }) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.End
            ) {
                Text(
                    text = "REGENERATE LAST REPLY",
                    color = NeonCyan,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { onRegenerateLast() }
                )
            }
        }

        if (isDictating || dictationStatus.isNotBlank()) {
            GlassCard(
                shape = RoundedCornerShape(18.dp),
                accentBorder = NeonCyan,
                modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(NeonPink)
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = "GEMINI VOICE INPUT",
                                color = NeonCyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.sp
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = voiceLangOptions[voiceLangMode].first,
                                color = NeonCyan,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(NeonPurple.copy(alpha = 0.25f))
                                    .clickable {
                                        voiceLangMode = (voiceLangMode + 1) % voiceLangOptions.size
                                        if (isDictating) startDictationWithPermission(preferOffline = false)
                                    }
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                            Text(
                                text = if (autoSendVoice) "AUTO-SEND ON" else "AUTO-SEND OFF",
                                color = if (autoSendVoice) Color(0xFF34D399) else TextSecondary,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { autoSendVoice = !autoSendVoice }
                            )
                        }
                    }

                    // Live RMS-Reactive Equalizer Bars (Gemini Voice feel)
                    Row(
                        modifier = Modifier.fillMaxWidth().height(26.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (bar in 0 until 15) {
                            val centerWeight = 1f - (kotlin.math.abs(bar - 7f) / 7f) * 0.55f
                            val wave = (sin(bar * 0.9 + liveVoiceRms * 12.0).toFloat() * 0.35f + 0.65f)
                            val targetH by animateFloatAsState(
                                targetValue = (5f + liveVoiceRms * 20f * centerWeight * wave).coerceIn(4f, 25f),
                                label = "chat_mic_bar_$bar"
                            )
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .height(targetH.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (bar % 2 == 0) NeonCyan else NeonPink)
                            )
                        }
                    }

                    // Live Streaming Spoken Preview
                    Text(
                        text = lastPartialSpoken.ifBlank { dictationStatus.ifBlank { "Listening... speak clearly" } },
                        color = if (lastPartialSpoken.isNotBlank()) TextPrimary else TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    // Action Row: System Mic Fallback | Send Now | Stop
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x3322D3EE))
                                .clickable { launchSystemNativeVoiceFallback() }
                                .padding(horizontal = 9.dp, vertical = 5.dp)
                        ) {
                            Icon(Icons.Rounded.Public, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("SYSTEM MIC", color = NeonCyan, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (lastPartialSpoken.isNotBlank() || inputText.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF10B981))
                                        .clickable {
                                            val toSend = lastPartialSpoken.ifBlank { inputText }
                                            stopDictationCleanly(notifyParent = true)
                                            applyRecognizedSpeech(toSend, forceSendNow = true)
                                        }
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text("SEND NOW", color = Color.Black, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFFDC2626))
                                    .clickable { stopDictationCleanly(notifyParent = true) }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text("STOP", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }
            }
        }

        if (attachedLabel.isNotBlank()) {
            GlassCard(shape = RoundedCornerShape(12.dp), accentBorder = NeonCyan, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(attachedLabel, color = NeonCyan, fontSize = 11.sp)
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Remove",
                        tint = TextSecondary,
                        modifier = Modifier.size(16.dp).clickable {
                            attachedImageB64 = null
                            attachedLabel = ""
                        }
                    )
                }
            }
        }

        // Gemini-Style Bottom Composer Bar (+ Attach | Input | Pro Mic | Smart Send / Go-Live)
        val hasContentToSend = inputText.isNotBlank() || attachedImageB64 != null
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            GlassCard(shape = CircleShape, accentBorder = NeonPurple) {
                IconButton(onClick = { imagePicker.launch("image/*") }, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Rounded.Add, contentDescription = "Attach Image", tint = NeonCyan)
                }
            }

            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text("Ask ${settings.activePersonaName} or tap Mic...", fontSize = 12.sp) },
                maxLines = 3,
                modifier = Modifier.weight(1f)
            )

            GlassCard(
                shape = CircleShape,
                accentBorder = if (isDictating) NeonPink else NeonCyan
            ) {
                IconButton(
                    onClick = {
                        if (isDictating) {
                            val partial = lastPartialSpoken.trim()
                            stopDictationCleanly(notifyParent = true)
                            if (partial.isNotBlank()) applyRecognizedSpeech(partial)
                        } else {
                            val hasPerm = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasPerm) {
                                startDictationWithPermission(preferOffline = false)
                            } else {
                                dictationPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    },
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = if (isDictating) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = if (isDictating) "Stop Voice Mic" else "Start Voice Mic",
                        tint = if (isDictating) NeonPink else TextPrimary
                    )
                }
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(
                        if (hasContentToSend) Brush.linearGradient(listOf(NeonPurple, NeonCyan))
                        else Brush.linearGradient(listOf(NeonPink, NeonPurple))
                    )
                    .clickable {
                        if (hasContentToSend) {
                            val msg = inputText.trim()
                            stopDictationCleanly(notifyParent = true)
                            onSendMessage(msg.ifBlank { "Is photo ko dekho aur batao" }, attachedImageB64, attachedLabel)
                            inputText = ""
                            attachedImageB64 = null
                            attachedLabel = ""
                        } else {
                            stopDictationCleanly(notifyParent = true)
                            onGoLiveCall()
                        }
                    }
            ) {
                Icon(
                    imageVector = if (hasContentToSend) Icons.Rounded.Send else Icons.Rounded.GraphicEq,
                    contentDescription = if (hasContentToSend) "Send" else "Go Live Voice Call",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
