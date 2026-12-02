package com.suzy.ai.ui.components

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.suzy.ai.security.BiometricAuthHelper
import com.suzy.ai.security.BiometricAvailability
import com.suzy.ai.security.findFragmentActivity
import com.suzy.ai.ui.theme.NeonCyan
import com.suzy.ai.ui.theme.NeonPurple
import com.suzy.ai.ui.theme.TextPrimary
import com.suzy.ai.ui.theme.TextSecondary

/**
 * Shared App Lock, Master PIN setup & Fingerprint Biometric controls used across
 * Settings Studio and Owner Voice ID.
 */
@Composable
fun BiometricLockControls(
    appLockEnabled: Boolean,
    fingerprintLockEnabled: Boolean,
    ownerName: String,
    currentPin: String = "1234",
    onLockSettingsChanged: (appLockEnabled: Boolean, fingerprintLockEnabled: Boolean, newPin: String?) -> Unit,
    onLockAppNow: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var refreshTick by remember { mutableIntStateOf(0) }
    var showPinDialog by remember { mutableStateOf(false) }
    var pendingEnableAfterPin by remember { mutableStateOf<Pair<Boolean, Boolean>?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val biometricStatus = remember(refreshTick) {
        BiometricAuthHelper.checkAvailability(context)
    }

    val cleanPin = sanitizeNumericPin(currentPin)
    val isDefaultPin = cleanPin.length < 4 || cleanPin == "1234"

    if (showPinDialog) {
        val pending = pendingEnableAfterPin
        PinSetupDialog(
            title = if (isDefaultPin) "Setup Master PIN" else "Change Master PIN",
            subtitle = if (isDefaultPin) {
                "Abhi default PIN (1234) active hai. Apna personal 4–6 digit PIN set karein."
            } else {
                "Apna naya 4–6 digit numeric Master PIN enter aur confirm karein."
            },
            keepDefaultLabel = if (pending != null) "KEEP 1234" else null,
            onKeepDefault = if (pending != null) {
                {
                    onLockSettingsChanged(pending.first, pending.second, "1234")
                    pendingEnableAfterPin = null
                    showPinDialog = false
                    Toast.makeText(context, "App Lock ON (Fallback PIN: 1234)", Toast.LENGTH_SHORT).show()
                }
            } else null,
            onPinSaved = { newPin ->
                val targetAppLock = pending?.first ?: appLockEnabled
                val targetFpLock = pending?.second ?: fingerprintLockEnabled
                onLockSettingsChanged(targetAppLock, targetFpLock, newPin)
                pendingEnableAfterPin = null
                showPinDialog = false
                Toast.makeText(context, "Master PIN saved!", Toast.LENGTH_SHORT).show()
            },
            onDismiss = {
                pendingEnableAfterPin = null
                showPinDialog = false
            }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isDefaultPin) "Master PIN: Default (1234)" else "Master PIN: Custom (${cleanPin.length} digits)",
                    color = if (isDefaultPin) Color(0xFFF59E0B) else Color(0xFF34D399),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isDefaultPin) "Naya PIN set karne ke liye Setup button dabayein" else "Fingerprint fallback aur App Lock ke liye active",
                    color = TextSecondary,
                    fontSize = 10.sp
                )
            }
            Button(
                onClick = {
                    pendingEnableAfterPin = null
                    showPinDialog = true
                },
                colors = ButtonDefaults.buttonColors(containerColor = NeonPurple)
            ) {
                Text(
                    text = if (isDefaultPin) "SETUP PIN" else "CHANGE PIN",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "App Privacy PIN Lock on Launch",
                    color = Color(0xFF34D399),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Require Master PIN whenever Suzy AI opens",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
            }
            Switch(
                checked = appLockEnabled,
                onCheckedChange = { enabled ->
                    if (!enabled) {
                        onLockSettingsChanged(false, false, null)
                    } else if (isDefaultPin) {
                        pendingEnableAfterPin = true to fingerprintLockEnabled
                        showPinDialog = true
                    } else {
                        onLockSettingsChanged(true, fingerprintLockEnabled, null)
                    }
                }
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Fingerprint,
                        contentDescription = null,
                        tint = NeonCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Fingerprint / Biometric Unlock",
                        color = NeonCyan,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = biometricStatus.label,
                    color = if (biometricStatus.isReady) Color(0xFF34D399) else Color(0xFFF59E0B),
                    fontSize = 10.sp
                )
            }
            Switch(
                checked = fingerprintLockEnabled,
                onCheckedChange = { wantEnable ->
                    if (!wantEnable) {
                        onLockSettingsChanged(appLockEnabled, false, null)
                        return@Switch
                    }
                    if (!biometricStatus.isReady) {
                        Toast.makeText(context, biometricStatus.label, Toast.LENGTH_LONG).show()
                        return@Switch
                    }
                    val activity = context.findFragmentActivity()
                    if (activity == null) {
                        Toast.makeText(context, "Unable to open biometric prompt here", Toast.LENGTH_SHORT).show()
                        return@Switch
                    }
                    BiometricAuthHelper.showPrompt(
                        activity = activity,
                        title = "Enable Fingerprint Lock",
                        subtitle = "Verify fingerprint for $ownerName",
                        negativeButtonText = "Cancel",
                        onSuccess = {
                            if (isDefaultPin) {
                                pendingEnableAfterPin = true to true
                                showPinDialog = true
                                Toast.makeText(context, "Fingerprint verified! Now set your fallback PIN.", Toast.LENGTH_SHORT).show()
                            } else {
                                onLockSettingsChanged(true, true, null)
                                Toast.makeText(context, "Fingerprint Lock verified & enabled!", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onFallbackPin = {
                            Toast.makeText(context, "Fingerprint setup cancelled", Toast.LENGTH_SHORT).show()
                        },
                        onError = { msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            )
        }

        if (biometricStatus.availability == BiometricAvailability.NONE_ENROLLED) {
            Button(
                onClick = { BiometricAuthHelper.openEnrollmentSettings(context) },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Fingerprint, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("ENROLL FINGERPRINT IN PHONE SETTINGS", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            }
        }

        if (onLockAppNow != null && (appLockEnabled || fingerprintLockEnabled)) {
            Button(
                onClick = onLockAppNow,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF334155)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("LOCK SUZY NOW (TEST LOCK SCREEN)", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            }
        }
    }
}
