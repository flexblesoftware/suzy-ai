package com.suzy.ai.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suzy.ai.BuildConfig
import com.suzy.ai.data.SuzyCatalog
import com.suzy.ai.data.SuzySettings
import androidx.compose.runtime.rememberCoroutineScope
import com.suzy.ai.network.GeminiLiveClient
import com.suzy.ai.network.OpenAiCompatChatClient
import com.suzy.ai.network.WebSearchClient
import com.suzy.ai.security.SecureKeyStore
import com.suzy.ai.tools.ToolRegistry
import com.suzy.ai.update.GitHubReleaseGate
import kotlinx.coroutines.launch
import com.suzy.ai.ui.components.BiometricLockControls
import com.suzy.ai.ui.components.GlassBackground
import com.suzy.ai.ui.components.GlassCard
import com.suzy.ai.ui.components.sanitizeNumericPin
import com.suzy.ai.ui.theme.NeonCyan
import com.suzy.ai.ui.theme.NeonPink
import com.suzy.ai.ui.theme.NeonPurple
import com.suzy.ai.ui.theme.TextPrimary
import com.suzy.ai.ui.theme.TextSecondary
import com.suzy.ai.util.PermissionHelper
import java.util.Locale

private data class StudioCategory(
    val id: Int,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val tint: Color,
    val isNew: Boolean = false
)

@Composable
fun SettingsScreen(
    current: SuzySettings,
    onSave: (SuzySettings) -> Unit,
    onBack: () -> Unit,
    onRunCommand: (String) -> Unit = {},
    onLockAppNow: () -> Unit = {},
    initialStudioSection: Int = 0
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var activeSection by remember { mutableIntStateOf(initialStudioSection) }
    var chatTestStatus by remember { mutableStateOf("") }
    var fetchedModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var isTestingChat by remember { mutableStateOf(false) }
    var liveTestStatus by remember { mutableStateOf("") }
    var isTestingLive by remember { mutableStateOf(false) }

    BackHandler {
        if (activeSection != 0) activeSection = 0 else onBack()
    }

    // Draft state synchronized with current settings
    var apiKey by remember(current) { mutableStateOf(current.apiKey) }
    var backupApiKey by remember(current) { mutableStateOf(current.backupApiKey) }
    var modelId by remember(current) { mutableStateOf(current.modelId) }
    var showKey by remember { mutableStateOf(false) }

    var chatProvider by remember(current) { mutableStateOf(current.chatProvider) }
    var chatModelId by remember(current) { mutableStateOf(current.chatModelId) }
    var groqApiKey by remember(current) { mutableStateOf(current.groqApiKey) }
    var openRouterApiKey by remember(current) { mutableStateOf(current.openRouterApiKey) }
    var customChatBaseUrl by remember(current) { mutableStateOf(current.customChatBaseUrl) }
    var customChatApiKey by remember(current) { mutableStateOf(current.customChatApiKey) }
    var githubRepoOwner by remember(current) { mutableStateOf(current.githubRepoOwner) }
    var githubRepoName by remember(current) { mutableStateOf(current.githubRepoName) }
    var mandatoryUpdateGate by remember(current) { mutableStateOf(current.mandatoryUpdateGateEnabled) }
    var appLockEnabled by remember(current) { mutableStateOf(current.appLockEnabled) }
    var fingerprintLockEnabled by remember(current) { mutableStateOf(current.fingerprintLockEnabled) }
    var lowEffectsMode by remember(current) { mutableStateOf(current.lowEffectsMode) }
    var webSearchEnabled by remember(current) { mutableStateOf(current.webSearchEnabled) }
    var webSearchProvider by remember(current) { mutableStateOf(current.webSearchProvider) }
    var webSearchApiKey by remember(current) { mutableStateOf(current.webSearchApiKey) }
    var requireCommandConfirmation by remember(current) { mutableStateOf(current.requireCommandConfirmation) }
    var announcerRepeatCount by remember(current) { mutableIntStateOf(current.announcerRepeatCount) }
    var activeAudioProfile by remember(current) { mutableStateOf(current.activeAudioProfile) }
    var orbPrimaryHex by remember(current) { mutableStateOf(current.orbPrimaryHex) }
    var orbSecondaryHex by remember(current) { mutableStateOf(current.orbSecondaryHex) }
    var webTestStatus by remember { mutableStateOf("") }
    var releaseCheckMsg by remember { mutableStateOf("") }
    var conversationLang by remember(current) { mutableStateOf(current.conversationLanguage) }
    var langSearch by remember { mutableStateOf("") }

    var voiceName by remember(current) { mutableStateOf(current.voiceName) }
    var personaName by remember(current) { mutableStateOf(current.activePersonaName) }
    var customNote by remember(current) { mutableStateOf(current.customNote) }
    var temperature by remember(current) { mutableFloatStateOf(current.temperature) }
    var voiceStyle by remember(current) { mutableStateOf(current.voiceStyle) }
    var speakingSpeed by remember(current) { mutableFloatStateOf(current.speakingSpeed) }
    var expressiveness by remember(current) { mutableFloatStateOf(current.expressiveness) }
    var playfulness by remember(current) { mutableFloatStateOf(current.playfulness) }
    var humorLevel by remember(current) { mutableFloatStateOf(current.humorLevel) }
    var affectionLevel by remember(current) { mutableFloatStateOf(current.affectionLevel) }
    var conversationStyle by remember(current) { mutableStateOf(current.conversationStyle) }
    var bargeIn by remember(current) { mutableStateOf(current.bargeInEnabled) }
    var captions by remember(current) { mutableStateOf(current.captionsEnabled) }
    var proximityEar by remember(current) { mutableStateOf(current.proximityEarRoutingEnabled) }
    var loudnessBoost by remember(current) { mutableIntStateOf(current.loudnessBoostDb) }

    var orbStyle by remember(current) { mutableStateOf(current.orbStyle) }
    var orbGlow by remember(current) { mutableFloatStateOf(current.orbGlowIntensity) }
    var orbSpin by remember(current) { mutableFloatStateOf(current.orbSpinSpeed) }
    var moodAutoOrb by remember(current) { mutableStateOf(current.moodAutoOrbSync) }
    var uiThemeSkin by remember(current) { mutableStateOf(current.uiThemeSkin) }
    var layoutMode by remember(current) { mutableStateOf(current.layoutMode) }
    var cornerRadius by remember(current) { mutableIntStateOf(current.cornerRadiusDp) }

    var wakeWord by remember(current) { mutableStateOf(current.wakeWordEnabled) }
    var backgroundKeepAlive by remember(current) { mutableStateOf(current.backgroundKeepAliveEnabled) }
    var floatingOrbEnabled by remember(current) { mutableStateOf(current.floatingOrbEnabled) }
    var customWakePhrase by remember(current) { mutableStateOf(current.customWakePhrase) }
    var shakeToCall by remember(current) { mutableStateOf(current.shakeToCallEnabled) }
    var flipToMute by remember(current) { mutableStateOf(current.flipToMuteEnabled) }

    var callAnnouncer by remember(current) { mutableStateOf(current.callAnnouncerEnabled) }
    var announceCallerName by remember(current) { mutableStateOf(current.announceCallerName) }
    var announcerStyle by remember(current) { mutableStateOf(current.announcerStyle) }
    var notifReader by remember(current) { mutableStateOf(current.notificationReaderEnabled) }
    var readNotifContent by remember(current) { mutableStateOf(current.readNotificationContent) }
    var blockSensitive by remember(current) { mutableStateOf(current.blockSensitiveNotifications) }
    var hideLockScreen by remember(current) { mutableStateOf(current.hideNotificationOnLockScreen) }

    var ownerName by remember(current) { mutableStateOf(current.ownerName) }
    var ownerNickname by remember(current) { mutableStateOf(current.ownerNickname) }
    var ownerPassphrase by remember(current) { mutableStateOf(current.ownerPassphrase) }
    var ownerPin by remember(current) { mutableStateOf(current.ownerPin) }
    var ownerStrict by remember(current) { mutableStateOf(current.ownerModeStrict) }
    var mediaShield by remember(current) { mutableStateOf(current.mediaShieldEnabled) }
    var callShield by remember(current) { mutableStateOf(current.callPrivacyShieldEnabled) }
    var stealthCodeword by remember(current) { mutableStateOf(current.stealthCodeword) }

    var chargerReaction by remember(current) { mutableStateOf(current.chargerReactionEnabled) }
    var lowBatThreshold by remember(current) { mutableIntStateOf(current.lowBatteryThreshold) }
    var thermalAlert by remember(current) { mutableStateOf(current.thermalAlertEnabled) }
    var btAutoMode by remember(current) { mutableStateOf(current.bluetoothAutoMode) }

    fun commitAll() {
        val cleanName = personaName.ifBlank { "Suzy" }
        onSave(
            current.copy(
                apiKey = apiKey,
                backupApiKey = backupApiKey,
                modelId = modelId,
                chatProvider = chatProvider,
                chatModelId = chatModelId,
                groqApiKey = groqApiKey,
                openRouterApiKey = openRouterApiKey,
                customChatBaseUrl = customChatBaseUrl,
                customChatApiKey = customChatApiKey,
                githubRepoOwner = githubRepoOwner,
                githubRepoName = githubRepoName,
                mandatoryUpdateGateEnabled = mandatoryUpdateGate,
                appLockEnabled = appLockEnabled,
                fingerprintLockEnabled = fingerprintLockEnabled,
                lowEffectsMode = lowEffectsMode,
                webSearchEnabled = webSearchEnabled,
                webSearchProvider = webSearchProvider,
                webSearchApiKey = webSearchApiKey,
                requireCommandConfirmation = requireCommandConfirmation,
                announcerRepeatCount = announcerRepeatCount,
                activeAudioProfile = activeAudioProfile,
                orbPrimaryHex = orbPrimaryHex,
                orbSecondaryHex = orbSecondaryHex,
                conversationLanguage = conversationLang,
                voiceName = voiceName,
                activePersonaName = cleanName,
                customNote = customNote,
                systemPrompt = SuzyCatalog.resolveHardcodedPrompt(cleanName, current.systemPrompt),
                temperature = temperature,
                voiceStyle = voiceStyle,
                speakingSpeed = speakingSpeed,
                expressiveness = expressiveness,
                playfulness = playfulness,
                humorLevel = humorLevel,
                affectionLevel = affectionLevel,
                conversationStyle = conversationStyle,
                bargeInEnabled = bargeIn,
                captionsEnabled = captions,
                proximityEarRoutingEnabled = proximityEar,
                loudnessBoostDb = loudnessBoost,
                orbStyle = orbStyle,
                orbGlowIntensity = orbGlow,
                orbSpinSpeed = orbSpin,
                moodAutoOrbSync = moodAutoOrb,
                uiThemeSkin = uiThemeSkin,
                layoutMode = layoutMode,
                cornerRadiusDp = cornerRadius,
                wakeWordEnabled = wakeWord,
                backgroundKeepAliveEnabled = backgroundKeepAlive,
                floatingOrbEnabled = floatingOrbEnabled,
                customWakePhrase = customWakePhrase,
                shakeToCallEnabled = shakeToCall,
                flipToMuteEnabled = flipToMute,
                callAnnouncerEnabled = callAnnouncer,
                announceCallerName = announceCallerName,
                announcerStyle = announcerStyle,
                notificationReaderEnabled = notifReader,
                readNotificationContent = readNotifContent,
                blockSensitiveNotifications = blockSensitive,
                hideNotificationOnLockScreen = hideLockScreen,
                ownerName = ownerName,
                ownerNickname = ownerNickname,
                ownerPassphrase = ownerPassphrase,
                ownerPin = ownerPin,
                ownerModeStrict = ownerStrict,
                mediaShieldEnabled = mediaShield,
                callPrivacyShieldEnabled = callShield,
                stealthCodeword = stealthCodeword,
                chargerReactionEnabled = chargerReaction,
                lowBatteryThreshold = lowBatThreshold,
                thermalAlertEnabled = thermalAlert,
                bluetoothAutoMode = btAutoMode
            )
        )
    }

    val studios = listOf(
        StudioCategory(1, "1. Chat AI Providers Studio", "Groq, OpenRouter & Custom OpenAI-Compatible (Test & Fetch Models)", Icons.Rounded.AutoAwesome, NeonPink, isNew = true),
        StudioCategory(11, "2. Gemini Live Voice Studio", "Dedicated Gemini-Only Live Voice Keys & Strict Model Selector", Icons.Rounded.GraphicEq, NeonCyan, isNew = true),
        StudioCategory(16, "3. Live Web Search & Research Studio", "DuckDuckGo (Free), Tavily & Serper BYOK + Test Connection", Icons.Rounded.AutoAwesome, NeonCyan, isNew = true),
        StudioCategory(12, "4. GitHub Updates & Mandatory Gate", "Configurable Owner/Repo & Mandatory Stable Release Gate", Icons.Rounded.Backup, Color(0xFF34D399), isNew = true),
        StudioCategory(13, "5. Tool Registry & Keystore Vault", "Registered Android Tools, Risk Levels & AES-256 Keystore Status", Icons.Rounded.Security, Color(0xFFF59E0B), isNew = true),
        StudioCategory(14, "6. Conversation Language Studio", "Searchable Language Picker (Default: Hinglish hi-en)", Icons.Rounded.RecordVoiceOver, NeonCyan, isNew = true),
        StudioCategory(15, "7. Usage & System Health Studio", "Active Provider Health, Hardware RAM Mode & Diagnostics", Icons.Rounded.BugReport, Color(0xFF34D399), isNew = true),
        StudioCategory(2, "8. Voice & Audio Pipeline Tuning", "12 Female + 4 Male Hero Voices, Audio Profiles & Boost", Icons.Rounded.RecordVoiceOver, NeonPink),
        StudioCategory(3, "9. Personality & Voice Style Studio", "Voice Style, Speed, Expressiveness, Playfulness, Humor & Affection", Icons.Rounded.Face, NeonPurple),
        StudioCategory(4, "10. ORB, Theme & HUD Customizer", "6 ORB Shaders, ORB Colors, 6 UI Skins & Low-Effects", Icons.Rounded.Palette, Color(0xFFF59E0B)),
        StudioCategory(5, "11. Wake-Word & Sensors Lab", "Custom Wake Phrase, Shake-to-Call & Flip-to-Mute", Icons.Rounded.Hearing, Color(0xFF34D399)),
        StudioCategory(6, "12. Call & Notification Alerts Studio", "Gemini Call Voice, Repeat Count, OTP & Lock Guard", Icons.Rounded.NotificationsActive, NeonCyan),
        StudioCategory(7, "13. Owner Mode & Command Confirmations", "Command Confirmation Gate, Fingerprint & PIN Lock, Media/Call Shields", Icons.Rounded.Security, Color(0xFFEF4444)),
        StudioCategory(8, "14. Smart Triggers & About", "Charger/Battery Rules, Thermal Alert, Version Info", Icons.Rounded.BugReport, NeonPurple),
        StudioCategory(9, "15. All-In-One Permission Manager", "Complete 15-Permission Auditor, DND, Write Settings & Fix-All", Icons.Rounded.Security, Color(0xFF34D399)),
        StudioCategory(10, "16. Accessibility & Hardware Test Deck", "Mobile Data, Hotspot, Wi-Fi, Lock Screen & Screenshot", Icons.Rounded.AutoAwesome, NeonCyan)
    )

    val modelPresets = listOf(
        "Gemini 3.8 Live" to "models/gemini-3.8-live",
        "Gemini 3.8 Thinking" to "models/gemini-3.8-live-extended-thinking",
        "Gemini 3.1 Flash Live" to "models/gemini-3.1-flash-live-preview",
        "Gemini 2.5 Live" to "models/gemini-2.5-flash-native-audio-preview-12-2025",
        "Gemini 2.0 Live" to "models/gemini-2.0-flash-live-001"
    )

    GlassBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                IconButton(onClick = {
                    if (activeSection != 0) activeSection = 0 else onBack()
                }) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (activeSection == 0) "SETTINGS STUDIO (16 DEDICATED MODULES)" else studios.first { it.id == activeSection }.title,
                        color = TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (activeSection == 0) "Dedicated studio for every system category" else "Changes apply immediately on save",
                        color = NeonCyan,
                        fontSize = 11.sp
                    )
                }
            }

            if (activeSection == 0) {
                studios.forEach { st ->
                    GlassCard(
                        accentBorder = st.tint,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { activeSection = st.id }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(st.icon, contentDescription = null, tint = st.tint, modifier = Modifier.size(22.dp))
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(st.title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                        if (st.isNew) {
                                            Text(
                                                text = "NEW",
                                                color = Color.Black,
                                                fontSize = 8.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(Color(0xFF34D399))
                                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                    Text(st.subtitle, color = TextSecondary, fontSize = 11.sp)
                                }
                            }
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = TextSecondary)
                        }
                    }
                }
            } else {
                when (activeSection) {
                    1 -> {
                        GlassCard(accentBorder = NeonPink, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("CHAT AI PROVIDERS (GEMINI EXCLUDED FROM CHAT)", color = NeonPink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text("Select your active Chat provider. Keys are encrypted with Android Keystore AES-256-GCM.", color = TextSecondary, fontSize = 11.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                    OpenAiCompatChatClient.providers.forEach { p ->
                                        FilterChip(
                                            selected = chatProvider.equals(p.id, true),
                                            onClick = {
                                                chatProvider = p.id
                                                chatModelId = p.defaultModel
                                                fetchedModels = emptyList()
                                                chatTestStatus = ""
                                            },
                                            label = { Text(p.label, fontSize = 11.sp) }
                                        )
                                    }
                                }
                                OutlinedTextField(
                                    value = chatModelId,
                                    onValueChange = { chatModelId = it },
                                    label = { Text("Active Chat Model ID") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                when (chatProvider.lowercase()) {
                                    "openrouter" -> {
                                        OutlinedTextField(
                                            value = openRouterApiKey,
                                            onValueChange = { openRouterApiKey = it },
                                            label = { Text("OpenRouter API Key (Keystore Encrypted)") },
                                            singleLine = true,
                                            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                                            trailingIcon = {
                                                IconButton(onClick = { showKey = !showKey }) {
                                                    Icon(if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = null)
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    "custom" -> {
                                        OutlinedTextField(
                                            value = customChatBaseUrl,
                                            onValueChange = { customChatBaseUrl = it },
                                            label = { Text("Custom OpenAI-Compatible Base URL") },
                                            placeholder = { Text("https://api.openai.com/v1") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        OutlinedTextField(
                                            value = customChatApiKey,
                                            onValueChange = { customChatApiKey = it },
                                            label = { Text("Custom Chat API Key (Keystore Encrypted)") },
                                            singleLine = true,
                                            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                                            trailingIcon = {
                                                IconButton(onClick = { showKey = !showKey }) {
                                                    Icon(if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = null)
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    else -> {
                                        OutlinedTextField(
                                            value = groqApiKey,
                                            onValueChange = { groqApiKey = it },
                                            label = { Text("Groq API Key (Keystore Encrypted)") },
                                            singleLine = true,
                                            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                                            trailingIcon = {
                                                IconButton(onClick = { showKey = !showKey }) {
                                                    Icon(if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = null)
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    Button(
                                        onClick = {
                                            isTestingChat = true
                                            chatTestStatus = "Testing connection..."
                                            val previewSettings = current.copy(
                                                chatProvider = chatProvider,
                                                chatModelId = chatModelId,
                                                groqApiKey = groqApiKey,
                                                openRouterApiKey = openRouterApiKey,
                                                customChatBaseUrl = customChatBaseUrl,
                                                customChatApiKey = customChatApiKey
                                            )
                                            scope.launch {
                                                val res = OpenAiCompatChatClient.testConnection(previewSettings)
                                                isTestingChat = false
                                                chatTestStatus = res.fold(
                                                    onSuccess = { "OK: $it" },
                                                    onFailure = { "Error: ${it.message}" }
                                                )
                                            }
                                        },
                                        enabled = !isTestingChat,
                                        colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("TEST CONNECTION", color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Button(
                                        onClick = {
                                            isTestingChat = true
                                            chatTestStatus = "Fetching available models..."
                                            val previewSettings = current.copy(
                                                chatProvider = chatProvider,
                                                chatModelId = chatModelId,
                                                groqApiKey = groqApiKey,
                                                openRouterApiKey = openRouterApiKey,
                                                customChatBaseUrl = customChatBaseUrl,
                                                customChatApiKey = customChatApiKey
                                            )
                                            scope.launch {
                                                val res = OpenAiCompatChatClient.fetchAvailableModels(previewSettings)
                                                isTestingChat = false
                                                res.fold(
                                                    onSuccess = { list ->
                                                        fetchedModels = list
                                                        chatTestStatus = "Loaded ${list.size} models. Tap any chip below to select."
                                                    },
                                                    onFailure = {
                                                        chatTestStatus = "Fetch failed: ${it.message}"
                                                    }
                                                )
                                            }
                                        },
                                        enabled = !isTestingChat,
                                        colors = ButtonDefaults.buttonColors(containerColor = NeonPurple),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("FETCH MODELS", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }

                                if (chatTestStatus.isNotBlank()) {
                                    Text(
                                        text = chatTestStatus,
                                        color = if (chatTestStatus.startsWith("OK") || chatTestStatus.startsWith("Loaded")) Color(0xFF34D399) else Color(0xFFEF4444),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }

                                if (fetchedModels.isNotEmpty()) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                        fetchedModels.forEach { m ->
                                            FilterChip(
                                                selected = chatModelId == m,
                                                onClick = { chatModelId = m },
                                                label = { Text(m, fontSize = 10.sp) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    11 -> {
                        GlassCard(accentBorder = NeonCyan, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("GEMINI LIVE VOICE SUBSYSTEM (VOICE ONLY)", color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text("Strictly separate from Chat. No silent model substitution — if a model is rejected, Suzy reports the exact error.", color = TextSecondary, fontSize = 11.sp)
                                OutlinedTextField(
                                    value = apiKey,
                                    onValueChange = { apiKey = it },
                                    label = { Text("Primary Gemini Live API Key (Keystore Encrypted)") },
                                    singleLine = true,
                                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                                    trailingIcon = {
                                        IconButton(onClick = { showKey = !showKey }) {
                                            Icon(if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = null)
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = backupApiKey,
                                    onValueChange = { backupApiKey = it },
                                    label = { Text("Backup Gemini Live API Key") },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text("Select Live Voice Model", color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                    modelPresets.forEach { (label, id) ->
                                        FilterChip(
                                            selected = modelId.equals(id, true),
                                            onClick = {
                                                modelId = id
                                                liveTestStatus = ""
                                            },
                                            label = { Text(label, fontSize = 11.sp) }
                                        )
                                    }
                                }
                                OutlinedTextField(
                                    value = modelId,
                                    onValueChange = { modelId = it },
                                    label = { Text("Active Live Model ID (BidiGenerateContent)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = {
                                        isTestingLive = true
                                        liveTestStatus = "Testing Gemini Live handshake..."
                                        val previewSettings = current.copy(
                                            apiKey = apiKey,
                                            backupApiKey = backupApiKey,
                                            modelId = modelId,
                                            voiceName = voiceName
                                        )
                                        scope.launch {
                                            val res = GeminiLiveClient.testLiveHandshake(previewSettings)
                                            isTestingLive = false
                                            liveTestStatus = res.fold(
                                                onSuccess = { "OK: $it" },
                                                onFailure = { "Error: ${it.message}" }
                                            )
                                        }
                                    },
                                    enabled = !isTestingLive,
                                    colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = if (isTestingLive) "TESTING HANDSHAKE..." else "TEST GEMINI LIVE HANDSHAKE",
                                        color = Color.Black,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                if (liveTestStatus.isNotBlank()) {
                                    Text(
                                        text = liveTestStatus,
                                        color = when {
                                            liveTestStatus.startsWith("OK") -> Color(0xFF34D399)
                                            isTestingLive || liveTestStatus.startsWith("Testing") -> NeonCyan
                                            else -> Color(0xFFEF4444)
                                        },
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }

                    16 -> {
                        GlassCard(accentBorder = NeonCyan, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("LIVE WEB SEARCH & RESEARCH STUDIO", color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text("DuckDuckGo works free with no API key. Tavily and Serper require your own API key (stored encrypted in Android Keystore).", color = TextSecondary, fontSize = 11.sp)
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Text("Enable Live Web Search", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Switch(checked = webSearchEnabled, onCheckedChange = { webSearchEnabled = it })
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                    WebSearchClient.supportedProviders.forEach { (id, lbl) ->
                                        FilterChip(
                                            selected = webSearchProvider.equals(id, true),
                                            onClick = { webSearchProvider = id; webTestStatus = "" },
                                            label = { Text(lbl, fontSize = 10.sp) }
                                        )
                                    }
                                }
                                if (!webSearchProvider.equals("duckduckgo", true)) {
                                    OutlinedTextField(
                                        value = webSearchApiKey,
                                        onValueChange = { webSearchApiKey = it },
                                        label = { Text("${webSearchProvider.uppercase()} API Key (Keystore Encrypted)") },
                                        singleLine = true,
                                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                                        trailingIcon = {
                                            IconButton(onClick = { showKey = !showKey }) {
                                                Icon(if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = null)
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                Button(
                                    onClick = {
                                        webTestStatus = "Testing web search..."
                                        scope.launch {
                                            val res = WebSearchClient.testConnection(webSearchProvider, webSearchApiKey)
                                            webTestStatus = res.fold(
                                                onSuccess = { it },
                                                onFailure = { "Error: ${it.message}" }
                                            )
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("TEST WEB SEARCH CONNECTION", color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                                if (webTestStatus.isNotBlank()) {
                                    Text(
                                        text = webTestStatus,
                                        color = if (webTestStatus.startsWith("OK")) Color(0xFF34D399) else Color(0xFFEF4444),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }

                    12 -> {
                        GlassCard(accentBorder = Color(0xFF34D399), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("GITHUB RELEASE UPDATE CONFIGURATION", color = Color(0xFF34D399), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text("Configure your GitHub repository for in-app release checks and mandatory update gating.", color = TextSecondary, fontSize = 11.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = githubRepoOwner,
                                        onValueChange = { githubRepoOwner = it },
                                        label = { Text("GitHub Owner") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = githubRepoName,
                                        onValueChange = { githubRepoName = it },
                                        label = { Text("Repository Name") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Mandatory Stable Update Gate", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        Text("Block normal navigation when a new stable release is available (safe offline bypass enabled)", color = TextSecondary, fontSize = 10.sp)
                                    }
                                    Switch(checked = mandatoryUpdateGate, onCheckedChange = { mandatoryUpdateGate = it })
                                }
                                Button(
                                    onClick = {
                                        releaseCheckMsg = "Checking GitHub Releases..."
                                        scope.launch {
                                            val res = GitHubReleaseGate.checkLatestRelease(githubRepoOwner, githubRepoName)
                                            releaseCheckMsg = res.fold(
                                                onSuccess = { info ->
                                                    if (info.isNewerThanCurrent) "Update found: ${info.tagName} (${if (info.isMandatory) "Mandatory" else "Optional"})"
                                                    else "Up to date (Latest: ${info.tagName})"
                                                },
                                                onFailure = { "Check failed: ${it.message}" }
                                            )
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("CHECK GITHUB RELEASE NOW", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                if (releaseCheckMsg.isNotBlank()) {
                                    Text(releaseCheckMsg, color = NeonCyan, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }

                    13 -> {
                        GlassCard(accentBorder = Color(0xFFF59E0B), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("ANDROID KEYSTORE VAULT STATUS", color = Color(0xFF34D399), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text("Cipher: AES/GCM/NoPadding (256-bit Hardware-Backed Keystore)", color = TextPrimary, fontSize = 11.sp)
                                Text("Gemini Live Key: ${if (apiKey.isBlank()) "Not configured" else SecureKeyStore.redactSecret(apiKey)}", color = TextSecondary, fontSize = 11.sp)
                                Text("Groq Key: ${if (groqApiKey.isBlank()) "Not configured" else SecureKeyStore.redactSecret(groqApiKey)}", color = TextSecondary, fontSize = 11.sp)
                                Text("OpenRouter Key: ${if (openRouterApiKey.isBlank()) "Not configured" else SecureKeyStore.redactSecret(openRouterApiKey)}", color = TextSecondary, fontSize = 11.sp)
                                Text("Web Search (${webSearchProvider.uppercase()}): ${if (webSearchApiKey.isBlank()) "Free / No Key" else SecureKeyStore.redactSecret(webSearchApiKey)}", color = TextSecondary, fontSize = 11.sp)

                                Spacer(modifier = Modifier.height(4.dp))
                                Text("REGISTERED TOOL REGISTRY (${ToolRegistry.allTools.size} TOOLS)", color = Color(0xFFF59E0B), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                ToolRegistry.allTools.forEach { t ->
                                    GlassCard(
                                        shape = RoundedCornerShape(12.dp),
                                        accentBorder = when (t.riskLevel) {
                                            "HIGH" -> Color(0xFFEF4444)
                                            "MEDIUM" -> Color(0xFFF59E0B)
                                            else -> Color(0xFF34D399)
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                                Text(t.name, color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                Text(t.riskLevel, color = if (t.riskLevel == "HIGH") Color(0xFFEF4444) else Color(0xFF34D399), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                            }
                                            Text(t.description, color = TextPrimary, fontSize = 11.sp)
                                            Text("Verify: ${t.verificationMethod}", color = TextSecondary, fontSize = 10.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    14 -> {
                        val languages = listOf(
                            "Hinglish (hi-en)" to "Default — Natural Hindi + English mix",
                            "English (en-IN)" to "Clear Indian English",
                            "Hindi (hi-IN)" to "Pure Hindi conversation",
                            "Urdu (ur-IN)" to "Polite Urdu & Hindustani",
                            "Tamil (ta-IN)" to "Natural Tamil conversation",
                            "Telugu (te-IN)" to "Natural Telugu conversation",
                            "Marathi (mr-IN)" to "Natural Marathi conversation",
                            "Bengali (bn-IN)" to "Natural Bengali conversation",
                            "Gujarati (gu-IN)" to "Natural Gujarati conversation",
                            "Kannada (kn-IN)" to "Natural Kannada conversation",
                            "Punjabi (pa-IN)" to "Natural Punjabi conversation"
                        )
                        val filteredLangs = languages.filter {
                            langSearch.isBlank() || it.first.contains(langSearch, true) || it.second.contains(langSearch, true)
                        }
                        GlassCard(accentBorder = NeonCyan, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("CONVERSATION LANGUAGE STUDIO", color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text("App UI stays in clean English. Active conversation language: $conversationLang", color = TextSecondary, fontSize = 11.sp)
                                OutlinedTextField(
                                    value = langSearch,
                                    onValueChange = { langSearch = it },
                                    label = { Text("Search language...") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                filteredLangs.forEach { (langName, desc) ->
                                    val selected = conversationLang.equals(langName, true)
                                    GlassCard(
                                        shape = RoundedCornerShape(12.dp),
                                        accentBorder = if (selected) Color(0xFF34D399) else null,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { conversationLang = langName }
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column {
                                                Text(langName, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                                Text(desc, color = TextSecondary, fontSize = 10.sp)
                                            }
                                            if (selected) {
                                                Text("ACTIVE", color = Color(0xFF34D399), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    15 -> {
                        val rt = Runtime.getRuntime()
                        val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
                        val maxMb = rt.maxMemory() / (1024L * 1024L)
                        GlassCard(accentBorder = Color(0xFF34D399), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("USAGE & SYSTEM HEALTH DIAGNOSTICS", color = Color(0xFF34D399), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text("App Version: Suzy AI v${BuildConfig.VERSION_NAME} (com.suzy.ai)", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text("JVM Heap Usage: ${usedMb} MB / ${maxMb} MB (4GB RAM Optimized)", color = NeonCyan, fontSize = 11.sp)
                                Text("Active Chat Engine: ${chatProvider.uppercase()} • $chatModelId", color = TextPrimary, fontSize = 11.sp)
                                Text("Active Live Voice Engine: Gemini Live • $modelId", color = TextPrimary, fontSize = 11.sp)
                                Text("Conversation Language: $conversationLang", color = TextSecondary, fontSize = 11.sp)
                                Text("Keystore Encryption: AES-256-GCM Active", color = Color(0xFF34D399), fontSize = 11.sp)
                                Text("Privacy PIN Lock: ${if (appLockEnabled) "ENABLED" else "DISABLED"} | Low-Effects Mode: ${if (lowEffectsMode) "ON" else "OFF"}", color = TextSecondary, fontSize = 11.sp)
                            }
                        }
                    }

                    2 -> {
                        GlassCard(accentBorder = NeonPink, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Female Voices (12)", color = NeonPink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                    SuzyCatalog.femaleVoices.forEach { v ->
                                        FilterChip(selected = voiceName.equals(v.id, true), onClick = { voiceName = v.id }, label = { Text("${v.id} (${v.style})", fontSize = 11.sp) })
                                    }
                                }
                                Text("South Movie Male Hero Voices (4)", color = Color(0xFFF59E0B), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                    SuzyCatalog.maleHeroVoices.forEach { v ->
                                        FilterChip(selected = voiceName.equals(v.id, true), onClick = { voiceName = v.id }, label = { Text("${v.id} (${v.style})", fontSize = 11.sp) })
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Proximity Ear-Sensor Auto-Routing", color = TextPrimary, fontSize = 13.sp)
                                        Text("Phone kaan par lagate hi earpiece par shift hoga", color = TextSecondary, fontSize = 11.sp)
                                    }
                                    Switch(checked = proximityEar, onCheckedChange = { proximityEar = it })
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Live Interruption (Barge-In)", color = TextPrimary, fontSize = 13.sp)
                                        Text("Bolte waqt beech mein rokne ki suvidha", color = TextSecondary, fontSize = 11.sp)
                                    }
                                    Switch(checked = bargeIn, onCheckedChange = { bargeIn = it })
                                }
                                Text("Audio Profile Preset", color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                    listOf("Normal" to 0, "Outdoor Boost" to 900, "Max Clarity" to 1400).forEach { (prof, dbVal) ->
                                        FilterChip(
                                            selected = activeAudioProfile == prof,
                                            onClick = { activeAudioProfile = prof; loudnessBoost = dbVal },
                                            label = { Text(prof, fontSize = 11.sp) }
                                        )
                                    }
                                }
                                Text("Audio Loudness Booster: +${loudnessBoost / 100} dB", color = NeonCyan, fontSize = 12.sp)
                                Slider(value = loudnessBoost.toFloat(), onValueChange = { loudnessBoost = it.toInt() }, valueRange = 0f..1500f)
                            }
                        }
                    }

                    3 -> {
                        GlassCard(accentBorder = NeonPink, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("NATURAL PERSONALITY & VOICE TUNING", color = NeonPink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text("Defaults are already tuned for a natural, warm human-like conversation. Customize anytime:", color = TextSecondary, fontSize = 11.sp)

                                Text("Voice Style", color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                    SuzyCatalog.voiceStylePresets.forEach { preset ->
                                        FilterChip(
                                            selected = voiceStyle.equals(preset.label, true),
                                            onClick = {
                                                voiceStyle = preset.label
                                                voiceName = preset.recommendedVoice
                                            },
                                            label = { Text(preset.label, fontSize = 11.sp) }
                                        )
                                    }
                                }

                                Text("Conversation Style", color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                    SuzyCatalog.conversationStylePresets.forEach { cs ->
                                        FilterChip(
                                            selected = conversationStyle.equals(cs, true),
                                            onClick = { conversationStyle = cs },
                                            label = { Text(cs, fontSize = 11.sp) }
                                        )
                                    }
                                }

                                Text("Speaking Speed: ${String.format(Locale.US, "%.2fx", speakingSpeed)}", color = TextPrimary, fontSize = 12.sp)
                                Slider(value = speakingSpeed, onValueChange = { speakingSpeed = it }, valueRange = 0.75f..1.25f)

                                Text("Expressiveness: ${(expressiveness * 100).toInt()}%", color = TextPrimary, fontSize = 12.sp)
                                Slider(
                                    value = expressiveness,
                                    onValueChange = {
                                        expressiveness = it
                                        temperature = (0.55f + it * 0.55f).coerceIn(0.45f, 1.15f)
                                    },
                                    valueRange = 0f..1f
                                )

                                Text("Playfulness: ${(playfulness * 100).toInt()}%", color = TextPrimary, fontSize = 12.sp)
                                Slider(value = playfulness, onValueChange = { playfulness = it }, valueRange = 0f..1f)

                                Text("Humor & Teasing: ${(humorLevel * 100).toInt()}%", color = TextPrimary, fontSize = 12.sp)
                                Slider(value = humorLevel, onValueChange = { humorLevel = it }, valueRange = 0f..1f)

                                Text("Affection Level: ${(affectionLevel * 100).toInt()}%", color = TextPrimary, fontSize = 12.sp)
                                Slider(value = affectionLevel, onValueChange = { affectionLevel = it }, valueRange = 0f..1f)

                                Button(
                                    onClick = {
                                        voiceStyle = "Natural & Warm"
                                        voiceName = "Aoede"
                                        conversationStyle = "Balanced Natural"
                                        speakingSpeed = 1.0f
                                        expressiveness = 0.72f
                                        playfulness = 0.60f
                                        humorLevel = 0.55f
                                        affectionLevel = 0.65f
                                        temperature = 0.88f
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF334155)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("RESET TO NATURAL DEFAULT", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        GlassCard(accentBorder = NeonPurple, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Active Persona (Suzy + Companions)", color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                    SuzyCatalog.personas.forEach { p ->
                                        FilterChip(
                                            selected = personaName.equals(p.name, true),
                                            onClick = { personaName = p.name; voiceName = p.voiceName; temperature = p.temperature },
                                            label = { Text("${p.name} (${p.gender})", fontSize = 11.sp) }
                                        )
                                    }
                                }
                                OutlinedTextField(
                                    value = customNote,
                                    onValueChange = { customNote = it },
                                    label = { Text("Global Personal Instruction") },
                                    minLines = 2,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    4 -> {
                        GlassCard(accentBorder = Color(0xFFF59E0B), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("3D ORB Geometry Style", color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                    SuzyCatalog.orbStyles.forEach { st ->
                                        FilterChip(selected = orbStyle == st.id, onClick = { orbStyle = st.id }, label = { Text(st.label, fontSize = 11.sp) })
                                    }
                                }
                                Text("ORB Core Color Accent", color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                    SuzyCatalog.accentPresets.forEach { preset ->
                                        FilterChip(
                                            selected = orbPrimaryHex == preset.hex,
                                            onClick = { orbPrimaryHex = preset.hex },
                                            label = { Text(preset.label, fontSize = 10.sp) }
                                        )
                                    }
                                }
                                Text("UI Design Theme Skin", color = NeonPink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                    SuzyCatalog.uiThemeSkins.forEach { sk ->
                                        FilterChip(selected = uiThemeSkin == sk.id, onClick = { uiThemeSkin = sk.id }, label = { Text(sk.label, fontSize = 11.sp) })
                                    }
                                }
                                Text("Layout Density Mode", color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("standard" to "Standard 5-Tab", "zen" to "Zen ORB-Only").forEach { (id, lbl) ->
                                        FilterChip(selected = layoutMode == id, onClick = { layoutMode = id }, label = { Text(lbl, fontSize = 11.sp) })
                                    }
                                }
                                Text("Card Corner Radius: ${cornerRadius}dp", color = TextPrimary, fontSize = 12.sp)
                                Slider(value = cornerRadius.toFloat(), onValueChange = { cornerRadius = it.toInt() }, valueRange = 6f..30f)
                                Text("ORB Glow Intensity: ${String.format(Locale.US, "%.1f", orbGlow)}x", color = TextPrimary, fontSize = 12.sp)
                                Slider(value = orbGlow, onValueChange = { orbGlow = it }, valueRange = 0.4f..2.0f)
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Text("Live Transcript HUD", color = TextPrimary, fontSize = 13.sp)
                                    Switch(checked = captions, onCheckedChange = { captions = it })
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Text("Mood-to-ORB Auto Color Sync", color = TextPrimary, fontSize = 13.sp)
                                    Switch(checked = moodAutoOrb, onCheckedChange = { moodAutoOrb = it })
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Low-Effects / 4GB RAM Battery Mode  [NEW]", color = Color(0xFF34D399), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        Text("Reduces Orb glow & spin speed for modest hardware", color = TextSecondary, fontSize = 10.sp)
                                    }
                                    Switch(checked = lowEffectsMode, onCheckedChange = { lowEffectsMode = it })
                                }
                            }
                        }
                    }

                    5 -> {
                        GlassCard(accentBorder = Color(0xFF34D399), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Always-Alive Background Service", color = Color(0xFF34D399), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                        Text("Doosre apps (YouTube/WhatsApp) kholne par bhi Suzy zinda rahegi", color = TextSecondary, fontSize = 11.sp)
                                    }
                                    Switch(checked = backgroundKeepAlive, onCheckedChange = { backgroundKeepAlive = it })
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Floating Mini-ORB (Display Over Apps)", color = NeonCyan, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                        Text("Doosre apps ke upar draggable glowing Mini-ORB bubble dikhaye", color = TextSecondary, fontSize = 11.sp)
                                    }
                                    Switch(checked = floatingOrbEnabled, onCheckedChange = { floatingOrbEnabled = it })
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Text("Hands-Free Wake Word", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    Switch(checked = wakeWord, onCheckedChange = { wakeWord = it })
                                }
                                OutlinedTextField(value = customWakePhrase, onValueChange = { customWakePhrase = it }, label = { Text("Custom Wake Phrase") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Double-Shake to Start/End Call", color = TextPrimary, fontSize = 13.sp)
                                        Text("Phone hila kar bina screen dekhe call connect karein", color = TextSecondary, fontSize = 11.sp)
                                    }
                                    Switch(checked = shakeToCall, onCheckedChange = { shakeToCall = it })
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Flip Face-Down to Instant Mute", color = TextPrimary, fontSize = 13.sp)
                                        Text("Table par ulta rakhte hi mic mute ho jayega", color = TextSecondary, fontSize = 11.sp)
                                    }
                                    Switch(checked = flipToMute, onCheckedChange = { flipToMute = it })
                                }
                            }
                        }
                    }

                    6 -> {
                        GlassCard(accentBorder = NeonCyan, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Text("Gemini Incoming Call Announcer", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Switch(checked = callAnnouncer, onCheckedChange = { callAnnouncer = it })
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Text("Speak Saved Caller Name", color = TextPrimary, fontSize = 13.sp)
                                    Switch(checked = announceCallerName, onCheckedChange = { announceCallerName = it })
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(1, 2, 3).forEach { rep ->
                                        FilterChip(selected = announcerRepeatCount == rep, onClick = { announcerRepeatCount = rep }, label = { Text("${rep}x Repeat", fontSize = 11.sp) })
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("Girlfriend", "Bestie", "Jarvis").forEach { st ->
                                        FilterChip(selected = announcerStyle == st, onClick = { announcerStyle = st }, label = { Text(st, fontSize = 11.sp) })
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Text("Gemini Notification Reader", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Switch(checked = notifReader, onCheckedChange = { notifReader = it })
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Text("Read Message Content Aloud", color = TextPrimary, fontSize = 13.sp)
                                    Switch(checked = readNotifContent, onCheckedChange = { readNotifContent = it })
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Text("OTP & Banking Security Blocker", color = TextPrimary, fontSize = 13.sp)
                                    Switch(checked = blockSensitive, onCheckedChange = { blockSensitive = it })
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Text("Lock-Screen Privacy Guard", color = TextPrimary, fontSize = 13.sp)
                                    Switch(checked = hideLockScreen, onCheckedChange = { hideLockScreen = it })
                                }
                            }
                        }
                    }

                    7 -> {
                        GlassCard(accentBorder = Color(0xFFEF4444), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(value = ownerName, onValueChange = { ownerName = it }, label = { Text("Owner Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(value = ownerNickname, onValueChange = { ownerNickname = it }, label = { Text("Boss / Owner Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(value = ownerPassphrase, onValueChange = { ownerPassphrase = it }, label = { Text("Secret Voice Passphrase") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(
                                    value = ownerPin,
                                    onValueChange = { ownerPin = sanitizeNumericPin(it) },
                                    label = { Text("Master Owner PIN (4–6 digits)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                                    trailingIcon = {
                                        IconButton(onClick = { showKey = !showKey }) {
                                            Icon(if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = null)
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(value = stealthCodeword, onValueChange = { stealthCodeword = it }, label = { Text("Stealth Panic Codeword") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                BiometricLockControls(
                                    appLockEnabled = appLockEnabled,
                                    fingerprintLockEnabled = fingerprintLockEnabled,
                                    ownerName = ownerName.ifBlank { current.ownerName },
                                    currentPin = ownerPin,
                                    onLockSettingsChanged = { appLock, fpLock, newPin ->
                                        appLockEnabled = appLock
                                        fingerprintLockEnabled = fpLock
                                        if (newPin != null) {
                                            ownerPin = newPin
                                        }
                                        commitAll()
                                    },
                                    onLockAppNow = {
                                        commitAll()
                                        onLockAppNow()
                                    }
                                )
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Require Confirmation for App Uninstall / High-Risk Commands  [NEW]", color = NeonCyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        Text("Ask confirmation before uninstalling apps via voice or chat command", color = TextSecondary, fontSize = 11.sp)
                                    }
                                    Switch(checked = requireCommandConfirmation, onCheckedChange = { requireCommandConfirmation = it })
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Strict Owner-Only Command Lock", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        Text("Sensitive commands sirf Owner Passphrase/PIN se chalenge", color = TextSecondary, fontSize = 11.sp)
                                    }
                                    Switch(checked = ownerStrict, onCheckedChange = { ownerStrict = it })
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Text("YouTube & Media Playback Blocker", color = TextPrimary, fontSize = 13.sp)
                                    Switch(checked = mediaShield, onCheckedChange = { mediaShield = it })
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Text("Phone & VoIP Call Privacy Lock", color = TextPrimary, fontSize = 13.sp)
                                    Switch(checked = callShield, onCheckedChange = { callShield = it })
                                }
                                Button(
                                    onClick = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                            val i = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
                                            context.startActivity(i)
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("GRANT SYSTEM WRITE_SETTINGS", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                                Button(
                                    onClick = { PermissionHelper.openNotificationListenerSettings(context) },
                                    colors = ButtonDefaults.buttonColors(containerColor = NeonPurple),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("OPEN NOTIFICATION LISTENER SETTINGS", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    8 -> {
                        GlassCard(accentBorder = NeonPurple, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Text("Charger Plug-In Voice Reaction", color = TextPrimary, fontSize = 13.sp)
                                    Switch(checked = chargerReaction, onCheckedChange = { chargerReaction = it })
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Text("Overheat (>42°C) Thermal Alert", color = TextPrimary, fontSize = 13.sp)
                                    Switch(checked = thermalAlert, onCheckedChange = { thermalAlert = it })
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Text("Bluetooth Earbuds Auto-Companion", color = TextPrimary, fontSize = 13.sp)
                                    Switch(checked = btAutoMode, onCheckedChange = { btAutoMode = it })
                                }
                                Text("Low Battery Voice Alert: ${lowBatThreshold}%", color = NeonCyan, fontSize = 12.sp)
                                Slider(value = lowBatThreshold.toFloat(), onValueChange = { lowBatThreshold = it.toInt() }, valueRange = 5f..40f)
                                Text("Suzy AI v${BuildConfig.VERSION_NAME} • Omni-OS Edition (174 Modules)", color = TextSecondary, fontSize = 12.sp)
                            }
                        }
                    }

                    9 -> {
                        PermissionManagerScreen(
                            focusAccessibilityOnly = false,
                            onExecuteTestCommand = onRunCommand
                        )
                    }

                    10 -> {
                        PermissionManagerScreen(
                            focusAccessibilityOnly = true,
                            onExecuteTestCommand = onRunCommand
                        )
                    }
                }

                Button(
                    onClick = {
                        commitAll()
                        activeSection = 0
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NeonPurple),
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) {
                    Text("SAVE & APPLY LIVE", fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
