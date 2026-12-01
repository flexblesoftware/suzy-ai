package com.suzy.ai.security

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

enum class BiometricAvailability {
    AVAILABLE,
    NONE_ENROLLED,
    NO_HARDWARE,
    HW_UNAVAILABLE,
    UNAVAILABLE
}

data class BiometricStatus(
    val availability: BiometricAvailability,
    val label: String,
    val isReady: Boolean
)

/**
 * Helper around AndroidX BiometricPrompt for fingerprint and device biometric authentication.
 */
object BiometricAuthHelper {

    private val ALLOWED_AUTHENTICATORS =
        BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK

    /**
     * Checks whether biometric hardware is available and has at least one enrolled credential.
     */
    fun checkAvailability(context: Context): BiometricStatus {
        return try {
            val result = BiometricManager.from(context).canAuthenticate(ALLOWED_AUTHENTICATORS)
            mapBiometricResult(result)
        } catch (_: Exception) {
            BiometricStatus(
                availability = BiometricAvailability.UNAVAILABLE,
                label = "Biometric service unavailable on this device",
                isReady = false
            )
        }
    }

    internal fun mapBiometricResult(resultCode: Int): BiometricStatus {
        return when (resultCode) {
            BiometricManager.BIOMETRIC_SUCCESS -> BiometricStatus(
                availability = BiometricAvailability.AVAILABLE,
                label = "Fingerprint / Biometric sensor ready",
                isReady = true
            )
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricStatus(
                availability = BiometricAvailability.NONE_ENROLLED,
                label = "No fingerprint enrolled in device Settings",
                isReady = false
            )
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> BiometricStatus(
                availability = BiometricAvailability.NO_HARDWARE,
                label = "No biometric hardware detected on this device",
                isReady = false
            )
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> BiometricStatus(
                availability = BiometricAvailability.HW_UNAVAILABLE,
                label = "Biometric sensor is currently busy or unavailable",
                isReady = false
            )
            else -> BiometricStatus(
                availability = BiometricAvailability.UNAVAILABLE,
                label = "Biometric authentication unavailable",
                isReady = false
            )
        }
    }

    /**
     * Opens the system Fingerprint / Biometric enrollment settings screen.
     */
    fun openEnrollmentSettings(context: Context) {
        val enrollIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_BIOMETRIC_ENROLL).apply {
                putExtra(Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED, ALLOWED_AUTHENTICATORS)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        try {
            context.startActivity(enrollIntent)
        } catch (_: Exception) {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Displays the system fingerprint / biometric prompt attached to [activity].
     */
    fun showPrompt(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        description: String? = null,
        negativeButtonText: String = "Use Master PIN",
        onSuccess: () -> Unit,
        onFallbackPin: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val status = checkAvailability(activity)
        if (!status.isReady) {
            onError(status.label)
            return
        }

        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    when (errorCode) {
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON -> onFallbackPin()
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_CANCELED ->
                            onError("Fingerprint cancelled — tap icon or enter PIN")
                        BiometricPrompt.ERROR_LOCKOUT,
                        BiometricPrompt.ERROR_LOCKOUT_PERMANENT ->
                            onError("Too many attempts — enter Master PIN to unlock")
                        else ->
                            onError(errString.toString().ifBlank { "Biometric verification failed" })
                    }
                }
            }
        )

        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(ALLOWED_AUTHENTICATORS)
            .setNegativeButtonText(negativeButtonText)
            .setConfirmationRequired(false)

        if (!description.isNullOrBlank()) {
            builder.setDescription(description)
        }

        try {
            prompt.authenticate(builder.build())
        } catch (e: Exception) {
            onError(e.message ?: "Unable to start biometric prompt")
        }
    }
}

tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}
