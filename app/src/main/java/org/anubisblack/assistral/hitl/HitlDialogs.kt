package org.anubisblack.assistral.hitl

import android.app.AlertDialog
import androidx.fragment.app.FragmentActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import org.anubisblack.core.hitl.HitlDecision
import org.anubisblack.core.hitl.HitlMode
import java.util.concurrent.Executor

/**
 * Puertas HITL reales: confirmación simple (AlertDialog) o biometría
 * (BiometricPrompt). OFF = el operador asume todo el peso.
 */
object HitlDialogs {

    fun approve(
        activity: FragmentActivity,
        action: String,
        mode: HitlMode,
        onResult: (HitlDecision) -> Unit
    ) {
        when (mode) {
            HitlMode.OFF -> onResult(HitlDecision(true, "off", "HITL desactivado por el operador"))
            HitlMode.CONFIRM -> confirmDialog(activity, action) { ok ->
                onResult(HitlDecision(ok, "confirm", if (ok) "" else "denegado por operador"))
            }
            HitlMode.BIOMETRIC -> biometric(activity, action, onResult)
        }
    }

    private fun confirmDialog(activity: FragmentActivity, action: String, onResult: (Boolean) -> Unit) {
        AlertDialog.Builder(activity)
            .setTitle("ASSISTRAL · HITL")
            .setMessage("Aprobar acción:\n\n$action")
            .setPositiveButton("APROBAR") { _, _ -> onResult(true) }
            .setNegativeButton("BLOQUEAR") { _, _ -> onResult(false) }
            .setCancelable(false)
            .show()
    }

    private fun biometric(activity: FragmentActivity, action: String, onResult: (HitlDecision) -> Unit) {
        val bm = BiometricManager.from(activity)
        val can = bm.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )
        if (can != BiometricManager.BIOMETRIC_SUCCESS) {
            onResult(HitlDecision(false, "biometric", "biometría no disponible"))
            return
        }
        val executor: Executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(activity, executor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onResult(HitlDecision(true, "biometric"))
            }
            override fun onAuthenticationError(code: Int, err: CharSequence) {
                onResult(HitlDecision(false, "biometric", err.toString()))
            }
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("ASSISTRAL · HITL")
                .setSubtitle(action)
                .setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
                .build()
        )
    }
}
