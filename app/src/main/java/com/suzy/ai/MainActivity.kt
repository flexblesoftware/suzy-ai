package com.suzy.ai

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import android.content.Context
import android.media.projection.MediaProjectionManager
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import com.suzy.ai.ui.components.GlassBackground
import com.suzy.ai.ui.components.UpdateDialog
import com.suzy.ai.ui.screens.AppLockScreen
import com.suzy.ai.ui.screens.HomeScreen
import com.suzy.ai.update.GitHubReleaseGate
import com.suzy.ai.update.GitHubReleaseInfo
import com.suzy.ai.ui.screens.SettingsScreen
import com.suzy.ai.ui.theme.SuzyTheme
import com.suzy.ai.update.UpdateManager
import com.suzy.ai.service.FloatingOrbOverlayService
import com.suzy.ai.util.PermissionHelper
import com.suzy.ai.viewmodel.SuzyViewModel

class MainActivity : FragmentActivity() {

    private var resumeTick by mutableIntStateOf(0)
    private var pauseTick by mutableIntStateOf(0)

    override fun onResume() {
        super.onResume()
        resumeTick++
    }

    override fun onPause() {
        super.onPause()
        pauseTick++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SuzyTheme {
                val vm: SuzyViewModel = viewModel()
                val uiState by vm.uiState.collectAsState()
                val settings by vm.settings.collectAsState()
                val memories by vm.memories.collectAsState()
                val customPersonas by vm.customPersonas.collectAsState()
                val transcripts by vm.transcripts.collectAsState()
                val chatMessages by vm.chatMessages.collectAsState()
                val tasks by vm.tasks.collectAsState()
                val financeEntries by vm.financeEntries.collectAsState()
                val habits by vm.habits.collectAsState()
                val notes by vm.notes.collectAsState()
                val rules by vm.rules.collectAsState()
                val securityLogs by vm.securityLogs.collectAsState()
                val parkingNote by vm.parkingNote.collectAsState()
                val medicalId by vm.medicalId.collectAsState()
                val favouriteContacts by vm.favouriteContacts.collectAsState()

                var showSettings by remember { mutableStateOf(false) }
                val isLockGateReady by vm.isLockGateReady.collectAsState()
                val isAppLocked by vm.isAppLocked.collectAsState()
                var mandatoryRelease by remember { mutableStateOf<GitHubReleaseInfo?>(null) }
                var initialStudioSection by remember { mutableIntStateOf(0) }
                var pendingOverlayActivation by remember { mutableStateOf(false) }

                val scope = rememberCoroutineScope()
                val updateManager = remember { UpdateManager(applicationContext, scope) }
                val updateState by updateManager.state.collectAsState()

                LaunchedEffect(resumeTick) {
                    vm.onAppReturnedToForeground()
                    vm.refreshGuardAndPermissions()
                    vm.refreshDeviceTelemetry()
                    if (pendingOverlayActivation && FloatingOrbOverlayService.canDrawOverlay(this@MainActivity)) {
                        pendingOverlayActivation = false
                        vm.toggleFloatingOrbOverlay(forceShowNow = true)
                        Toast.makeText(this@MainActivity, "Floating Mini-ORB Activated! Always alive over other apps.", Toast.LENGTH_SHORT).show()
                    }
                }

                LaunchedEffect(pauseTick) {
                    if (pauseTick > 0) {
                        vm.onAppMovedToBackground()
                    }
                }

                val multiPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) {
                    vm.refreshGuardAndPermissions()
                    if (settings.backgroundGuardEnabled) {
                        vm.syncBackgroundGuard(true)
                    }
                }

                val startCallMicLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    vm.refreshGuardAndPermissions()
                    if (granted) {
                        PermissionHelper.requestIgnoreBatteryOptimizations(this@MainActivity)
                        vm.startSession()
                    }
                }

                val screenCaptureLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) { res ->
                    vm.onScreenSharePermissionResult(res.resultCode, res.data)
                }

                fun triggerFloatingOrbToggle() {
                    if (FloatingOrbOverlayService.canDrawOverlay(this@MainActivity)) {
                        vm.toggleFloatingOrbOverlay(forceShowNow = false)
                    } else {
                        pendingOverlayActivation = true
                        Toast.makeText(this@MainActivity, "Enable 'Display over other apps' for Suzy AI", Toast.LENGTH_LONG).show()
                        try {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                            }
                        } catch (_: Exception) {
                        }
                    }
                }

                fun triggerRealScreenShareToggle() {
                    if (uiState.isScreenVisionActive) {
                        vm.stopRealScreenShare()
                    } else {
                        try {
                            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                            screenCaptureLauncher.launch(mpm.createScreenCaptureIntent())
                        } catch (_: Exception) {
                            vm.toggleScreenVision(true)
                        }
                    }
                }

                LaunchedEffect(Unit) {
                    multiPermissionLauncher.launch(PermissionHelper.requiredRuntimePermissions())
                    updateManager.checkForUpdate(silent = true)
                }

                LaunchedEffect(settings.githubRepoOwner, settings.githubRepoName, settings.mandatoryUpdateGateEnabled) {
                    if (settings.mandatoryUpdateGateEnabled && settings.githubRepoOwner.isNotBlank() && settings.githubRepoName.isNotBlank()) {
                        GitHubReleaseGate.checkLatestRelease(settings.githubRepoOwner, settings.githubRepoName).onSuccess { info ->
                            if (info.isNewerThanCurrent && info.isMandatory) {
                                mandatoryRelease = info
                            }
                        }
                    }
                }

                LaunchedEffect(settings.backgroundGuardEnabled) {
                    vm.syncBackgroundGuard(settings.backgroundGuardEnabled)
                }

                UpdateDialog(
                    state = updateState,
                    onDownloadClick = { updateManager.startDownload() },
                    onInstallClick = { updateManager.installApk() },
                    onDismiss = { updateManager.dismissDialog() }
                )

                val pendingGate = mandatoryRelease
                if (!isLockGateReady) {
                    GlassBackground {}
                } else if ((settings.appLockEnabled || settings.fingerprintLockEnabled) && isAppLocked) {
                    AppLockScreen(
                        expectedPin = settings.ownerPin,
                        ownerName = settings.ownerName,
                        ownerPassphrase = settings.ownerPassphrase,
                        fingerprintEnabled = settings.fingerprintLockEnabled,
                        onResetPin = { newPin -> vm.updateMasterPin(newPin) },
                        onUnlocked = { vm.unlockApp() }
                    )
                } else if (pendingGate != null) {
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = {},
                        title = { androidx.compose.material3.Text("Mandatory Update: ${pendingGate.releaseName}") },
                        text = { androidx.compose.material3.Text(pendingGate.changelog) },
                        confirmButton = {
                            androidx.compose.material3.Button(onClick = { GitHubReleaseGate.openDownloadUrl(this@MainActivity, pendingGate) }) {
                                androidx.compose.material3.Text("DOWNLOAD APK")
                            }
                        },
                        dismissButton = {
                            androidx.compose.material3.TextButton(onClick = { mandatoryRelease = null }) {
                                androidx.compose.material3.Text("LATER (OFFLINE SAFE)")
                            }
                        }
                    )
                } else if (showSettings) {
                    SettingsScreen(
                        current = settings,
                        initialStudioSection = initialStudioSection,
                        onSave = { vm.updateSettings(it) },
                        onRunCommand = { vm.executeOmniCommand(it, speakResponse = false) },
                        onLockAppNow = { vm.lockAppNow() },
                        onBack = { showSettings = false }
                    )
                } else {
                    HomeScreen(
                        uiState = uiState,
                        settings = settings,
                        memories = memories,
                        customPersonas = customPersonas,
                        transcripts = transcripts,
                        chatMessages = chatMessages,
                        favouriteContacts = favouriteContacts,
                        onAddFavouriteContact = { n, r, p, e -> vm.addFavouriteContact(n, r, p, e) },
                        onDeleteFavouriteContact = { vm.deleteFavouriteContact(it) },
                        tasks = tasks,
                        financeEntries = financeEntries,
                        habits = habits,
                        notes = notes,
                        rules = rules,
                        securityLogs = securityLogs,
                        parkingNote = parkingNote,
                        medicalId = medicalId,
                        updateStatus = updateState.statusMessage,
                        onStartClick = {
                            val hasMic = ContextCompat.checkSelfPermission(
                                this@MainActivity,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasMic) {
                                PermissionHelper.requestIgnoreBatteryOptimizations(this@MainActivity)
                                vm.startSession()
                            } else {
                                startCallMicLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        onStopClick = { vm.stopSession() },
                        onToggleMute = { vm.toggleMute() },
                        onToggleSpeaker = { vm.toggleSpeaker() },
                        onToggleCaptions = { vm.toggleCaptions() },
                        onSelectMood = { vm.selectMood(it) },
                        onSelectPersona = { vm.selectPersona(it) },
                        onCreateCustomPersona = { name, role, voice, colorHex, prompt, gender ->
                            vm.createCustomPersona(name, role, voice, colorHex, prompt, gender)
                        },
                        onDeleteCustomPersona = { vm.deleteCustomPersona(it) },
                        onSelectVoice = { vm.selectVoice(it) },
                        onAddMemory = { cat, text -> vm.addMemory(cat, text) },
                        onUpdateMemory = { id, cat, text -> vm.updateMemory(id, cat, text) },
                        onClearAllMemories = { vm.clearAllMemories() },
                        onDeleteMemory = { vm.deleteMemory(it) },
                        onTogglePinMemory = { vm.togglePinMemory(it) },
                        onSendChatMessage = { msg, imgB64, lbl -> vm.sendChatMessage(msg, imgB64, lbl) },
                        onSpeakInGeminiVoice = { vm.speakTextInGeminiVoice(it) },
                        onSetDictationActive = { vm.setChatDictationActive(it) },
                        onClearChat = { vm.clearChatHistory() },
                        onClearTranscripts = { vm.clearCallTranscripts() },
                        onStopChatGeneration = { vm.stopChatGeneration() },
                        onApproveConfirmation = { vm.approvePendingConfirmation() },
                        onDismissConfirmation = { vm.dismissPendingConfirmation() },
                        onCancelAgentWorkflow = { vm.cancelActiveAgentWorkflow() },
                        onRegenerateLastChat = { vm.regenerateLastChatReply() },
                        onUpdateSettings = { vm.updateSettings(it) },
                        onRunOmniCommand = { vm.executeOmniCommand(it, speakResponse = true) },
                        onConsumeNavRoute = { vm.consumeNavigationRoute() },
                        onAddTask = { vm.addPlannerTask(it) },
                        onToggleTask = { vm.togglePlannerTask(it) },
                        onDeleteTask = { vm.deletePlannerTask(it) },
                        onAddFinance = { k, t, p, a -> vm.addFinanceEntry(k, t, p, a) },
                        onToggleFinanceSettled = { vm.toggleFinanceSettled(it) },
                        onDeleteFinance = { vm.deleteFinanceEntry(it) },
                        onToggleHabit = { vm.toggleHabit(it) },
                        onAddHabit = { vm.addHabit(it) },
                        onAddNote = { k, t, b -> vm.addNoteItem(k, t, b) },
                        onToggleNote = { vm.toggleNoteChecked(it) },
                        onDeleteNote = { vm.deleteNoteItem(it) },
                        onAddRule = { k, tr, s, tg -> vm.addAutomationRule(k, tr, s, tg) },
                        onDeleteRule = { vm.deleteAutomationRule(it) },
                        onToggleRule = { vm.toggleAutomationRule(it) },
                        onToggleScreenVision = { triggerRealScreenShareToggle() },
                        onToggleFloatingOrb = { triggerFloatingOrbToggle() },
                        onCameraActiveChanged = { vm.onCameraVisionActiveChanged(it) },
                        onCameraFrameCaptured = { vm.onCameraFrameCaptured(it) },
                        onAskAboutCameraNow = { vm.askAboutCameraFrameNow(it) },
                        onAnalyzeScreenNow = { vm.analyzeCurrentScreenNow(askInChat = true) },
                        onSaveParking = { vm.saveParkingSpot(it) },
                        onSaveMedical = { vm.saveMedicalId(it) },
                        onToggleWakeWord = { vm.toggleWakeWord(it) },
                        onToggleMediaShield = { vm.toggleMediaShield(it) },
                        onToggleCallPrivacyShield = { vm.toggleCallPrivacyShield(it) },
                        onToggleCallAnnouncer = { vm.toggleCallAnnouncer(it) },
                        onToggleNotificationReader = { vm.toggleNotificationReader(it) },
                        onTestCallAnnouncement = { vm.triggerTestCallAnnouncement() },
                        onTestNotificationAnnouncement = { vm.triggerTestNotificationAnnouncement() },
                        onToggleFlashlight = { vm.toggleFlashlightManual() },
                        onTestServerPing = { vm.testServerPing() },
                        onStartTimer = { vm.startCountdownTimer(it) },
                        onCancelTimer = { vm.cancelCountdownTimer() },
                        onCheckUpdate = { updateManager.checkForUpdate(silent = false) },
                        onQuickReaction = { vm.sendQuickReaction(it) },
                        onInterruptClick = { vm.interruptSuzy() },
                        onPrepareMicForVoiceprint = { vm.prepareMicForVoiceprintRecording(it) },
                        onYieldMicManually = { vm.yieldMicManuallyForExternalAi(30) },
                        onLogSecurityEvent = { c, s, r -> vm.logSecurityEventManual(c, s, r) },
                        onOpenSettings = { studioSec ->
                            initialStudioSection = studioSec
                            showSettings = true
                        },
                        onExitApp = { finish() }
                    )
                }
            }
        }
    }
}