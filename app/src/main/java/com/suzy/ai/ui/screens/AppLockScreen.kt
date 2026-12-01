package com.suzy.ai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backspace
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.suzy.ai.security.BiometricAuthHelper
import com.suzy.ai.security.BiometricAvailability
import com.suzy.ai.security.findFragmentActivity
import com.suzy.ai.ui.components.GlassBackground
import com.suzy.ai.ui.components.GlassCard
import com.suzy.ai.ui.components.PinRecoveryDialog
import com.suzy.ai.ui.components.sanitizeNumericPin
import com.suzy.ai.ui.theme.NeonCyan
import com.suzy.ai.ui.theme.NeonPink
import com.suzy.ai.ui.theme.NeonPurple
import com.suzy.ai.ui.theme.TextPrimary
import com.suzy.ai.ui.theme.TextSecondary

@Composable
fun AppLockScreen(
    expectedPin: String,
    ownerName: String,
    ownerPassphrase: String = "",
    fingerprintEnabled: Boolean = false,
    onResetPin: ((String) -> Unit)? = null,
    onUnlocked: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val targetPin = sanitizeNumericPin(expectedPin).let { if (it.length >= 4) it else "1234" }
    var entered by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf("") }
    var refreshTick by remember { mutableIntStateOf(0) }
    var autoPrompted by remember { mutableStateOf(false) }
    var showPinRecovery by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val biometricStatus = remember(fingerprintEnabled, refreshTick) {
        BiometricAuthHelper.checkAvailability(context)
    }

    fun triggerFingerprintPrompt() {
        val activity = context.findFragmentActivity()
        if (activity == null) {
            errorMsg = "Biometric prompt unavailable — enter Master PIN"
            return
        }
        errorMsg = ""
        BiometricAuthHelper.showPrompt(
            activity = activity,
            title = "Unlock Suzy AI",
            subtitle = "Verify fingerprint for $ownerName",
            negativeButtonText = "Use Master PIN",
            onSuccess = { onUnlocked() },
            onFallbackPin = { errorMsg = "" },
            onError = { msg -> errorMsg = msg }
        )
    }

    LaunchedEffect(fingerprintEnabled, biometricStatus.isReady) {
        if (fingerprintEnabled && biometricStatus.isReady && !autoPrompted) {
            autoPrompted = true
            triggerFingerprintPrompt()
        }
    }

    if (showPinRecovery && onResetPin != null) {
        PinRecoveryDialog(
            ownerName = ownerName,
            expectedPassphrase = ownerPassphrase,
            onPinResetAndUnlock = { newPin ->
                onResetPin(newPin)
                showPinRecovery = false
                onUnlocked()
            },
            onDismiss = { showPinRecovery = false }
        )
    }

    fun pushDigit(d: String) {
        if (entered.length >= targetPin.length) return
        val next = entered + d
        entered = next
        errorMsg = ""
        if (next.length == targetPin.length) {
            if (next == targetPin) {
                onUnlocked()
            } else {
                errorMsg = "Incorrect PIN — please try again"
                entered = ""
            }
        }
    }

    GlassBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(NeonPurple.copy(alpha = 0.25f))
            ) {
                Icon(
                    imageVector = if (fingerprintEnabled && biometricStatus.isReady) Icons.Rounded.Fingerprint else Icons.Rounded.Lock,
                    contentDescription = "Locked",
                    tint = NeonCyan,
                    modifier = Modifier.size(34.dp)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text("SUZY AI PRIVACY LOCK", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
            Text(
                text = if (fingerprintEnabled && biometricStatus.isReady) {
                    "Touch fingerprint sensor or enter Master PIN for $ownerName"
                } else {
                    "Enter Master PIN for $ownerName"
                },
                color = TextSecondary,
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(20.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (i in 0 until targetPin.length) {
                    val filled = i < entered.length
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(if (filled) NeonCyan else TextSecondary.copy(alpha = 0.25f))
                    )
                }
            }

            if (errorMsg.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(errorMsg, color = Color(0xFFEF4444), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            }

            Spacer(modifier = Modifier.height(24.dp))

            val rows = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("C", "0", "DEL")
            )

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                rows.forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        row.forEach { key ->
                            GlassCard(
                                shape = CircleShape,
                                accentBorder = if (key == "DEL" || key == "C") NeonPink else NeonPurple,
                                modifier = Modifier
                                    .size(66.dp)
                                    .clickable {
                                        when (key) {
                                            "C" -> { entered = ""; errorMsg = "" }
                                            "DEL" -> if (entered.isNotEmpty()) entered = entered.dropLast(1)
                                            else -> pushDigit(key)
                                        }
                                    }
                            ) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    if (key == "DEL") {
                                        Icon(Icons.Rounded.Backspace, contentDescription = "Delete", tint = NeonPink, modifier = Modifier.size(22.dp))
                                    } else {
                                        Text(key, color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (fingerprintEnabled) {
                Spacer(modifier = Modifier.height(20.dp))
                if (biometricStatus.isReady) {
                    GlassCard(
                        shape = RoundedCornerShape(16.dp),
                        accentBorder = NeonCyan,
                        modifier = Modifier
                            .fillMaxWidth(0.84f)
                            .height(48.dp)
                            .clickable { triggerFingerprintPrompt() }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Fingerprint, contentDescription = "Fingerprint Unlock", tint = NeonCyan, modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("UNLOCK WITH FINGERPRINT", color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                        }
                    }
                } else {
                    Text(
                        text = biometricStatus.label,
                        color = Color(0xFFF59E0B),
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center
                    )
                    if (biometricStatus.availability == BiometricAvailability.NONE_ENROLLED) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = { BiometricAuthHelper.openEnrollmentSettings(context) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("ENROLL FINGERPRINT", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (onResetPin != null) {
                Spacer(modifier = Modifier.height(10.dp))
                TextButton(onClick = { showPinRecovery = true }) {
                    Text(
                        text = "Forgot PIN? Reset / Setup PIN",
                        color = NeonCyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}