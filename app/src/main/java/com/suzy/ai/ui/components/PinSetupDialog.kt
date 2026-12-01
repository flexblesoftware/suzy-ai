package com.suzy.ai.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suzy.ai.security.BiometricAuthHelper
import com.suzy.ai.security.findFragmentActivity
import com.suzy.ai.ui.theme.NeonCyan
import com.suzy.ai.ui.theme.NeonPurple
import com.suzy.ai.ui.theme.TextPrimary
import com.suzy.ai.ui.theme.TextSecondary

internal fun sanitizeNumericPin(raw: String): String =
    raw.filter { it.isDigit() }.take(6)

internal fun validateNewPinPair(pin: String, confirmPin: String): String? = when {
    pin.length < 4 -> "PIN kam se kam 4 digits ka hona chahiye"
    pin != confirmPin -> "Dono PIN match nahi kar rahe"
    else -> null
}

/**
 * Dialog for creating or updating the 4-6 digit numeric Master PIN.
 */
@Composable
fun PinSetupDialog(
    title: String = "Setup Master PIN",
    subtitle: String = "Set a 4 to 6 digit numeric PIN for app lock and fingerprint fallback.",
    keepDefaultLabel: String? = null,
    onKeepDefault: (() -> Unit)? = null,
    onPinSaved: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var showDigits by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF101226),
        icon = {
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = NeonCyan)
        },
        title = {
            Text(title, color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(subtitle, color = TextSecondary, fontSize = 12.sp)
                OutlinedTextField(
                    value = pin,
                    onValueChange = {
                        pin = sanitizeNumericPin(it)
                        errorMsg = ""
                    },
                    label = { Text("New PIN (4–6 digits)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = if (showDigits) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showDigits = !showDigits }) {
                            Icon(
                                imageVector = if (showDigits) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Toggle PIN visibility"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = {
                        confirmPin = sanitizeNumericPin(it)
                        errorMsg = ""
                    },
                    label = { Text("Confirm PIN") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = if (showDigits) VisualTransformation.None else PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorMsg.isNotBlank()) {
                    Text(errorMsg, color = Color(0xFFEF4444), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val err = validateNewPinPair(pin, confirmPin)
                    if (err != null) {
                        errorMsg = err
                    } else {
                        onPinSaved(pin)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = NeonPurple)
            ) {
                Text("SAVE PIN", color = Color.White, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            if (keepDefaultLabel != null && onKeepDefault != null) {
                TextButton(onClick = onKeepDefault) {
                    Text(keepDefaultLabel, color = NeonCyan, fontWeight = FontWeight.Bold)
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text("CANCEL", color = TextSecondary)
                }
            }
        }
    )
}

/**
 * Two-step PIN recovery dialog on the Lock Screen: verify identity via Fingerprint or Owner Passphrase,
 * then allow setting a new 4-6 digit Master PIN.
 */
@Composable
fun PinRecoveryDialog(
    ownerName: String,
    expectedPassphrase: String,
    onPinResetAndUnlock: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val biometricStatus = remember { BiometricAuthHelper.checkAvailability(context) }
    var isVerified by remember { mutableStateOf(false) }
    var passphraseInput by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf("") }

    if (isVerified) {
        PinSetupDialog(
            title = "Set New Master PIN",
            subtitle = "Identity verified for $ownerName. Enter your new 4–6 digit PIN.",
            onPinSaved = { newPin -> onPinResetAndUnlock(newPin) },
            onDismiss = onDismiss
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF101226),
        icon = {
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = NeonCyan)
        },
        title = {
            Text("Forgot / Reset Master PIN", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Verify your identity with Fingerprint or your Owner Voice Passphrase to set a new PIN.",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                if (biometricStatus.isReady) {
                    Button(
                        onClick = {
                            val activity = context.findFragmentActivity()
                            if (activity == null) {
                                errorMsg = "Biometric prompt unavailable here"
                                return@Button
                            }
                            errorMsg = ""
                            BiometricAuthHelper.showPrompt(
                                activity = activity,
                                title = "Verify Identity",
                                subtitle = "Scan fingerprint to reset PIN for $ownerName",
                                negativeButtonText = "Use Passphrase",
                                onSuccess = { isVerified = true },
                                onFallbackPin = {},
                                onError = { msg -> errorMsg = msg }
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Fingerprint, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("VERIFY WITH FINGERPRINT", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                }
                OutlinedTextField(
                    value = passphraseInput,
                    onValueChange = {
                        passphraseInput = it
                        errorMsg = ""
                    },
                    label = { Text("Owner Passphrase") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorMsg.isNotBlank()) {
                    Text(errorMsg, color = Color(0xFFEF4444), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val target = expectedPassphrase.trim().ifBlank { "omega" }
                    if (passphraseInput.trim().equals(target, ignoreCase = true)) {
                        isVerified = true
                    } else {
                        errorMsg = "Incorrect Owner Passphrase"
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = NeonPurple)
            ) {
                Text("VERIFY PASSPHRASE", color = Color.White, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("CANCEL", color = TextSecondary)
            }
        }
    )
}
