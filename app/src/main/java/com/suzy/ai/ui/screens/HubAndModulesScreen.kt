package com.suzy.ai.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suzy.ai.BuildConfig
import com.suzy.ai.brain.JarvisMacroEngine
import com.suzy.ai.data.AutomationRuleItem
import com.suzy.ai.data.DataBackupManager
import com.suzy.ai.data.FinanceEntryItem
import com.suzy.ai.data.MemoryItem
import com.suzy.ai.data.NoteVaultItem
import com.suzy.ai.data.PlannerTaskItem
import com.suzy.ai.data.SecurityAuditItem
import com.suzy.ai.data.SuzyCatalog
import com.suzy.ai.data.SuzySettings
import com.suzy.ai.ui.components.GlassCard
import com.suzy.ai.ui.theme.NeonCyan
import com.suzy.ai.ui.theme.NeonPink
import com.suzy.ai.ui.theme.NeonPurple
import com.suzy.ai.ui.theme.TextPrimary
import com.suzy.ai.ui.theme.TextSecondary
import com.suzy.ai.viewmodel.SuzyUiState
import java.util.Locale

data class CoreHubModule(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val tint: Color
)

@Composable
fun HubAndModulesScreen(
    activeModuleId: String?,
    onSelectModule: (String?) -> Unit,
    uiState: SuzyUiState,
    settings: SuzySettings,
    memories: List<MemoryItem> = emptyList(),
    tasks: List<PlannerTaskItem> = emptyList(),
    financeEntries: List<FinanceEntryItem> = emptyList(),
    notes: List<NoteVaultItem> = emptyList(),
    rules: List<AutomationRuleItem> = emptyList(),
    securityLogs: List<SecurityAuditItem> = emptyList(),
    onUpdateSettings: (SuzySettings) -> Unit,
    onRunCommand: (String) -> Unit,
    onSpeakInGeminiVoice: (String) -> Unit,
    onAddTask: (String) -> Unit = {},
    onAddMemory: (String, String) -> Unit = { _, _ -> },
    onAddNote: (String, String, String) -> Unit = { _, _, _ -> },
    onAddRule: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onDeleteRule: (String) -> Unit = {},
    onToggleRule: (String) -> Unit = {},
    onToggleScreenVision: () -> Unit = {},
    onToggleFloatingOrb: () -> Unit = {},
    onAnalyzeScreenNow: () -> Unit = {},
    onToggleFlashlight: () -> Unit = {},
    onPrepareMicForVoiceprint: (Boolean) -> Unit = {},
    onYieldMicManually: () -> Unit = {},
    onLogSecurityEvent: (String, String, String) -> Unit = { _, _, _ -> },
    onOpenSettingsStudio: (Int) -> Unit
) {
    val context = LocalContext.current

    val coreModules = listOf(
        CoreHubModule("mod_vision", "Screen Vision & Controls", "4-Edge Neon Vision, Scan Screen, Torch & Shot", Icons.Rounded.Visibility, NeonPink),
        CoreHubModule("mod_web_search", "Live Web Search", "Search live web with source links", Icons.Rounded.Search, NeonCyan),
        CoreHubModule("mod_location", "Current Location", "Foreground GPS address & nearby places", Icons.Rounded.Explore, Color(0xFF34D399)),
        CoreHubModule("mod_automation", "Macros & Commands", "Multi-step commands & Jarvis workflows", Icons.Rounded.Terminal, NeonPurple),
        CoreHubModule("mod_owner", "Owner Voice ID & Lock", "Voiceprint auth, PIN lock & mic safe-yield", Icons.Rounded.Fingerprint, Color(0xFFEF4444)),
        CoreHubModule("mod_orb_ui", "ORB & Theme Style", "Orb style, colors, UI skin & low-RAM mode", Icons.Rounded.Palette, NeonCyan),
        CoreHubModule("mod_backup", "Backup & Diagnostics", "Secret-free JSON backup & system status", Icons.Rounded.Shield, Color(0xFF34D399)),
        CoreHubModule("mod_settings", "Settings Studios", "API keys, models, language & permissions", Icons.Rounded.Settings, NeonPurple)
    )

    if (activeModuleId == null) {
        Column(modifier = Modifier.fillMaxSize()) {
            Text("SUZY CORE HUB", color = NeonCyan, fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
            Text("Only essential tools & controls", color = TextSecondary, fontSize = 11.sp)
            Spacer(modifier = Modifier.height(10.dp))

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(coreModules, key = { it.id }) { mod ->
                    GlassCard(
                        accentBorder = mod.tint,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (mod.id == "mod_settings") {
                                    onOpenSettingsStudio(0)
                                } else {
                                    onSelectModule(mod.id)
                                }
                            }
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(mod.tint.copy(alpha = 0.20f))
                            ) {
                                Icon(mod.icon, contentDescription = null, tint = mod.tint, modifier = Modifier.size(18.dp))
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(mod.title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(mod.subtitle, color = TextSecondary, fontSize = 10.sp, lineHeight = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    } else {
        val currentMod = coreModules.firstOrNull { it.id == activeModuleId }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                IconButton(onClick = { onSelectModule(null) }) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(currentMod?.title ?: "Module", color = NeonCyan, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(currentMod?.subtitle ?: "", color = TextSecondary, fontSize = 11.sp)
                }
            }

            when (activeModuleId) {
                "mod_vision" -> {
                    GlassCard(accentBorder = NeonPink, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("SCREEN VISION (4-EDGE NEON GLOW)", color = NeonPink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = "Top-to-bottom flowing neon border along all 4 screen edges while reading screen context.",
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = onToggleScreenVision,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (uiState.isScreenVisionActive) Color(0xFFEF4444) else NeonCyan
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = if (uiState.isScreenVisionActive) "STOP VISION" else "START VISION",
                                        color = if (uiState.isScreenVisionActive) Color.White else Color.Black,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    )
                                }
                                Button(
                                    onClick = onAnalyzeScreenNow,
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF34D399)),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Color.Black, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("SCAN SCREEN", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                }
                            }
                            Button(
                                onClick = onToggleFloatingOrb,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (uiState.isFloatingOrbActive) Color(0xFF34D399) else NeonPink
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (uiState.isFloatingOrbActive) "FLOATING MINI-ORB: ON (DISPLAY OVER APPS)" else "ENABLE FLOATING MINI-ORB (DISPLAY OVER APPS)",
                                    color = if (uiState.isFloatingOrbActive) Color.Black else Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = onToggleFlashlight,
                                    colors = ButtonDefaults.buttonColors(containerColor = NeonPurple),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (uiState.isFlashlightOn) "TORCH OFF" else "TORCH ON", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                }
                                Button(
                                    onClick = { onRunCommand("screenshot lo") },
                                    colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("SCREENSHOT", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                }
                            }
                            if (uiState.latestScreenSummary.isNotBlank()) {
                                Text(uiState.latestScreenSummary.take(450), color = TextPrimary, fontSize = 11.sp, lineHeight = 15.sp)
                            }
                        }
                    }
                }

                "mod_web_search" -> WebSearchScreen(settings = settings, onSpeakSummary = onSpeakInGeminiVoice)
                "mod_location" -> LocationScreen()
                "mod_owner" -> OwnerVoiceIdScreen(
                    settings = settings,
                    securityLogs = securityLogs,
                    isExternalMicYielded = uiState.isExternalMicYielded,
                    externalMicReason = uiState.externalMicReason,
                    onUpdateSettings = onUpdateSettings,
                    onPrepareMicForVoiceprint = onPrepareMicForVoiceprint,
                    onYieldMicManually = onYieldMicManually,
                    onLogSecurityEvent = onLogSecurityEvent,
                    onRunCommand = onRunCommand
                )

                "mod_orb_ui" -> {
                    GlassCard(accentBorder = NeonCyan, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("ORB STYLE", color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                SuzyCatalog.orbStyles.forEach { st ->
                                    FilterChip(
                                        selected = settings.orbStyle == st.id,
                                        onClick = { onUpdateSettings(settings.copy(orbStyle = st.id)) },
                                        label = { Text(st.label, fontSize = 11.sp) }
                                    )
                                }
                            }
                            Text("UI THEME", color = NeonPink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                SuzyCatalog.uiThemeSkins.forEach { sk ->
                                    FilterChip(
                                        selected = settings.uiThemeSkin == sk.id,
                                        onClick = { onUpdateSettings(settings.copy(uiThemeSkin = sk.id)) },
                                        label = { Text(sk.label, fontSize = 11.sp) }
                                    )
                                }
                            }
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                Text("Low-Effects Mode (4GB RAM)", color = TextPrimary, fontSize = 13.sp)
                                Switch(
                                    checked = settings.lowEffectsMode,
                                    onCheckedChange = { onUpdateSettings(settings.copy(lowEffectsMode = it)) }
                                )
                            }
                        }
                    }
                }

                "mod_automation" -> {
                    var cmdInput by remember { mutableStateOf("") }
                    var trigInput by remember { mutableStateOf("") }
                    var actsInput by remember { mutableStateOf("") }

                    GlassCard(accentBorder = NeonPink, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("RUN COMMAND OR CHAIN", color = NeonPink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            OutlinedTextField(
                                value = cmdInput,
                                onValueChange = { cmdInput = it },
                                placeholder = { Text("e.g. flashlight on karo aur brightness 60% karo", fontSize = 11.sp) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = { if (cmdInput.isNotBlank()) { onRunCommand(cmdInput); cmdInput = "" } },
                                colors = ButtonDefaults.buttonColors(containerColor = NeonPink),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("RUN COMMAND", fontWeight = FontWeight.Bold, fontSize = 11.sp) }
                        }
                    }

                    JarvisMacroEngine.builtInProtocols.forEach { preset ->
                        GlassCard(
                            accentBorder = NeonCyan,
                            modifier = Modifier.fillMaxWidth().clickable { onRunCommand(preset.triggerPhrases.first()) }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(preset.title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Text(preset.description, color = TextSecondary, fontSize = 10.sp)
                                }
                                Text("RUN", color = NeonCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    GlassCard(accentBorder = NeonPurple, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("ADD CUSTOM MACRO", color = NeonPurple, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            OutlinedTextField(value = trigInput, onValueChange = { trigInput = it }, label = { Text("Trigger phrase") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = actsInput, onValueChange = { actsInput = it }, label = { Text("Comma-separated actions") }, modifier = Modifier.fillMaxWidth())
                            Button(
                                onClick = {
                                    if (trigInput.isNotBlank() && actsInput.isNotBlank()) {
                                        onAddRule("MACRO", trigInput, actsInput, "custom")
                                        Toast.makeText(context, "Macro saved", Toast.LENGTH_SHORT).show()
                                        trigInput = ""; actsInput = ""
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = NeonPurple),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("SAVE MACRO", fontWeight = FontWeight.Bold, fontSize = 11.sp) }
                        }
                    }

                    rules.forEach { r ->
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(r.triggerPhrase, color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    Text(r.actionSummary, color = TextSecondary, fontSize = 10.sp)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Switch(checked = r.enabled, onCheckedChange = { onToggleRule(r.id) })
                                    IconButton(onClick = { onDeleteRule(r.id) }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = Color(0xFFEF4444), modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                "mod_backup" -> {
                    var status by remember { mutableStateOf("") }
                    val stat = StatFs(Environment.getDataDirectory().path)
                    val freeGb = String.format(Locale.US, "%.1f", stat.availableBytes / (1024.0 * 1024.0 * 1024.0))
                    GlassCard(accentBorder = Color(0xFF34D399), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("BACKUP & DIAGNOSTICS", color = Color(0xFF34D399), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text("Version: v${BuildConfig.VERSION_NAME} • Free Storage: $freeGb GB • Battery: ${uiState.batteryPercent}%", color = TextSecondary, fontSize = 11.sp)
                            Button(
                                onClick = {
                                    val json = DataBackupManager.buildSecretFreeBackupJson(settings, memories, tasks, notes, financeEntries)
                                    DataBackupManager.saveBackupToAppStorage(context, json).fold(
                                        onSuccess = { status = "Saved: ${it.name}" },
                                        onFailure = { status = "Failed: ${it.message}" }
                                    )
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF34D399)),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("SAVE SECRET-FREE BACKUP", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 11.sp) }

                            Button(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val clip = cm.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                                    DataBackupManager.parseBackupJson(clip).fold(
                                        onSuccess = { parsed ->
                                            parsed.memories.forEach { (c, m) -> onAddMemory(c, m) }
                                            parsed.tasks.forEach { t -> onAddTask(t) }
                                            parsed.notes.forEach { (k, t, b) -> onAddNote(k, t, b) }
                                            status = "Restored ${parsed.memories.size} memories & ${parsed.tasks.size} tasks"
                                        },
                                        onFailure = { status = "Invalid JSON: ${it.message}" }
                                    )
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("RESTORE FROM CLIPBOARD", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 11.sp) }

                            if (status.isNotBlank()) Text(status, color = NeonCyan, fontSize = 11.sp)
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}
