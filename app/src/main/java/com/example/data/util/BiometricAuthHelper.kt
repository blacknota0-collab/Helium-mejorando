package com.example.data.util

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal

/**
 * Zero-dependency wrapper around native Android `BiometricPrompt` (API 29+ with device credential).
 * On Galaxy S24 Ultra / Android 11+, triggers the ultrasonic fingerprint sensor
 * with automatic fallback to device PIN/pattern/password (`DEVICE_CREDENTIAL`).
 * On API 28 and below, returns `false` so callers fall back to `KeyguardManager`.
 */
object BiometricAuthHelper {

    /** Returns true when native BiometricPrompt can authenticate with biometrics or device credential. */
    fun canUseNativeBiometricPrompt(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val bm = context.getSystemService(BiometricManager::class.java) ?: return false
                val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
                bm.canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS
            }.getOrDefault(false)
        } else {
            runCatching {
                val km = context.getSystemService(KeyguardManager::class.java)
                km?.isDeviceSecure == true
            }.getOrDefault(false)
        }
    }

    /**
     * Launches the native biometric prompt. Returns `true` if displayed, or `false`
     * so callers can fall back cleanly to `KeyguardManager.createConfirmDeviceCredentialIntent`.
     */
    fun promptUnlock(
        activity: Activity,
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit = {},
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        if (!canUseNativeBiometricPrompt(activity)) return false
        return runCatching {
            val builder = BiometricPrompt.Builder(activity)
                .setTitle(title)
                .setSubtitle(subtitle)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL,
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                @Suppress("DEPRECATION")
                builder.setDeviceCredentialAllowed(true)
            }
            val prompt = builder.build()
            val signal = CancellationSignal()
            prompt.authenticate(
                signal,
                activity.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        onSuccess()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED &&
                            errorCode != BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                        ) {
                            onError(errString?.toString().orEmpty())
                        }
                    }
                },
            )
            true
        }.getOrDefault(false)
    }
}
