package org.anubisblack.assistral

import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import java.util.concurrent.Executor

/**
 * HITL — Guardián de las puertas.
 * Lectura: libre. Escritura: por sesión. Destructivo: biometría SIEMPRE.
 * El agente no ejecuta nada grave sin la voluntad física del dueño.
 */
object HitlGuard {

    enum class Risk { READ, WRITE, DESTRUCTIVE }

    data class Approval(val granted: Boolean, val reason: String)

    private val writeApprovedThisSession = HashSet<String>()

    fun classify(scope: String): Risk = when {
        scope.startsWith("read:") -> Risk.READ
        scope.startsWith("write:") -> Risk.WRITE
        else -> Risk.DESTRUCTIVE
    }

    fun request(
        activity: AppCompatActivity,
        scope: String,
        onResult: (Approval) -> Unit
    ) {
        when (classify(scope)) {
            Risk.READ -> onResult(Approval(true, "auto"))
            Risk.WRITE -> {
                if (writeApprovedThisSession.contains(scope)) {
                    onResult(Approval(true, "session"))
                } else {
                    writeApprovedThisSession.add(scope)
                    AuditLog.append(activity, "HITL_WRITE_APPROVED", scope)
                    onResult(Approval(true, "session_first"))
                }
            }
            Risk.DESTRUCTIVE -> biometricApproval(activity, scope, onResult)
        }
    }

    private fun biometricApproval(
        activity: AppCompatActivity,
        scope: String,
        onResult: (Approval) -> Unit
    ) {
        val bm = BiometricManager.from(activity)
        val can = bm.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )
        if (can != BiometricManager.BIOMETRIC_SUCCESS) {
            onResult(Approval(false, "no_biometric_available"))
            return
        }
        val executor: Executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity, executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    AuditLog.append(activity, "HITL_DESTRUCTIVE_GRANTED", scope)
                    onResult(Approval(true, "biometric"))
                }
                override fun onAuthenticationError(code: Int, err: CharSequence) {
                    AuditLog.append(activity, "HITL_DESTRUCTIVE_DENIED", scope)
                    onResult(Approval(false, err.toString()))
                }
            }
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("ASSISTRAL · Acción destructiva")
                .setSubtitle(scope)
                .setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
                .build()
        )
    }
}
