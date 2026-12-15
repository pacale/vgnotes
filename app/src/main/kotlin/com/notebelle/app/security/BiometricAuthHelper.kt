package com.notebelle.app.security

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.notebelle.core.model.l10nText

/**
 * Wrapper sicuro per l'autenticazione di sistema Android (impronta, volto o PIN/sequenza/password).
 * Usa esclusivamente `BiometricPrompt` con fallback nativo `DEVICE_CREDENTIAL`.
 */
object BiometricAuthHelper {

    private const val ALLOWED_AUTHENTICATORS =
        Authenticators.BIOMETRIC_STRONG or
            Authenticators.BIOMETRIC_WEAK or
            Authenticators.DEVICE_CREDENTIAL

    fun canAuthenticate(context: Context): Boolean {
        val status = BiometricManager.from(context).canAuthenticate(ALLOWED_AUTHENTICATORS)
        return status == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun unavailableReason(context: Context): String {
        return when (BiometricManager.from(context).canAuthenticate(ALLOWED_AUTHENTICATORS)) {
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
                l10nText(
                    it = "Imposta prima un PIN, una sequenza o un'impronta nelle Impostazioni di sistema del tablet.",
                    en = "First set up a PIN, pattern, or fingerprint in your tablet's system Settings.",
                )
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE,
            -> l10nText(
                it = "Nessun blocco schermo o sensore biometrico disponibile su questo dispositivo.",
                en = "No screen lock or biometric sensor is available on this device.",
            )
            else -> l10nText(
                it = "Autenticazione di sistema non disponibile al momento.",
                en = "System authentication is currently unavailable.",
            )
        }
    }

    fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onError: (String?) -> Unit = {},
    ) {
        if (!canAuthenticate(activity)) {
            onError(unavailableReason(activity))
            return
        }
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    val userCancelled = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                        errorCode == BiometricPrompt.ERROR_CANCELED
                    onError(if (userCancelled) null else errString.toString())
                }
            },
        )
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(ALLOWED_AUTHENTICATORS)
            .build()
        prompt.authenticate(promptInfo)
    }
}
