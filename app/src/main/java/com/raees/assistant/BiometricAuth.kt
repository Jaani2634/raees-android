package com.raees.assistant

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * Fingerprint confirmation: sensitive kaam se pehle BiometricPrompt.
 *
 * - Fingerprint hardware aur enrolled fingerprint ho to BiometricPrompt
 *   dikhta hai. User ungli lagata hai, match ho to kaam hota hai.
 * - Negative button "PIN use karein" par PIN dialog khulta hai (fallback).
 * - Fingerprint na ho (hardware nahi, ya koi fingerprint enroll nahi)
 *   to seedha PIN hi hota hai.
 * - Biometric data kabhi app ke paas nahi aata: match Android system
 *   ke andar hota hai, app ko sirf haan/naa milti hai.
 */
object BiometricAuth {

    fun canUseBiometrics(context: Context): Boolean {
        val manager = BiometricManager.from(context)
        return manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }

    fun biometricStatusText(context: Context): String {
        val manager = BiometricManager.from(context)
        return when (manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)) {
            BiometricManager.BIOMETRIC_SUCCESS -> "Fingerprint tayyar hai"
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> "Is phone me fingerprint sensor nahi hai"
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> "Fingerprint sensor abhi available nahi hai"
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "Koi fingerprint enroll nahi hai, Settings se enroll karein"
            else -> "Fingerprint available nahi hai"
        }
    }

    /**
     * Fingerprint prompt dikhata hai.
     * onSuccess: match ho gaya. onFallbackPin: user ne PIN choose kiya.
     * onFailed: match nahi hua ya error aaya.
     */
    fun authenticate(
        activity: FragmentActivity,
        title: String,
        onSuccess: () -> Unit,
        onFallbackPin: () -> Unit,
        onFailed: (String) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationFailed() {
                    onFailed("Fingerprint match nahi hui")
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                        errorCode == BiometricPrompt.ERROR_USER_CANCELED
                    ) {
                        onFallbackPin()
                    } else {
                        onFailed(errString.toString())
                    }
                }
            }
        )
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle("Sensitive kaam ke liye fingerprint lagayein")
            .setNegativeButtonText("PIN use karein")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()
        prompt.authenticate(promptInfo)
    }
}
