package org.anubisblack.assistral.hitl

import android.app.AlertDialog
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import org.anubisblack.core.hitl.HitlDecision
import org.anubisblack.core.hitl.HitlMode
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Puertas HITL reales: confirmación (AlertDialog) o biometría/credencial del dispositivo.
 *
 * Reglas (todas fallan CERRADO):
 *  - `OFF` ya NO se salta la aprobación: se trata como CONFIRM. El proyecto fija "HITL perpetuo";
 *    antes OFF aprobaba sola cualquier acción destructiva.
 *  - Activity en cierre / destruida, biometría no disponible o cancelada = acción BLOQUEADA.
 *  - El resultado se entrega UNA sola vez aunque el sistema dispare varios callbacks.
 */
object HitlDialogs {

    private const val AUTHENTICATORS =
        BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL

    fun approve(
        activity: FragmentActivity,
        action: String,
        mode: HitlMode,
        onResult: (HitlDecision) -> Unit
    ) {
        val once = AtomicBoolean(false)
        val deliver: (HitlDecision) -> Unit = { d -> if (once.compareAndSet(false, true)) onResult(d) }

        if (activity.isFinishing || activity.isDestroyed) {
            deliver(HitlDecision(false, "none", "la pantalla ya no está activa"))
            return
        }
        when (mode) {
            HitlMode.OFF, HitlMode.CONFIRM -> confirmDialog(activity, action, deliver)
            HitlMode.BIOMETRIC -> biometric(activity, action, deliver)
        }
    }

    private fun confirmDialog(activity: FragmentActivity, action: String, deliver: (HitlDecision) -> Unit) {
        runCatching {
            AlertDialog.Builder(activity)
                .setTitle("ASSISTRAL · HITL")
                .setMessage("¿Aprobar esta acción?\n\n$action")
                .setPositiveButton("APROBAR") { _, _ -> deliver(HitlDecision(true, "confirm")) }
                .setNegativeButton("BLOQUEAR") { _, _ -> deliver(HitlDecision(false, "confirm", "denegado por el operador")) }
                .setCancelable(false)
                .show()
        }.onFailure { deliver(HitlDecision(false, "confirm", "no se pudo mostrar el diálogo: ${it.message}")) }
    }

    private fun biometric(activity: FragmentActivity, action: String, deliver: (HitlDecision) -> Unit) {
        val can = BiometricManager.from(activity).canAuthenticate(AUTHENTICATORS)
        if (can != BiometricManager.BIOMETRIC_SUCCESS) {
            deliver(HitlDecision(false, "biometric", "biometría/credencial no disponible (código $can): cambia a CONFIRM en CONEXIONES"))
            return
        }
        runCatching {
            val prompt = BiometricPrompt(
                activity,
                ContextCompat.getMainExecutor(activity),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        deliver(HitlDecision(true, "biometric"))
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        deliver(HitlDecision(false, "biometric", errString.toString()))
                    }
                    // onAuthenticationFailed (huella no reconocida) NO es terminal: el sistema permite reintentar.
                }
            )
            prompt.authenticate(
                BiometricPrompt.PromptInfo.Builder()
                    .setTitle("ASSISTRAL · HITL")
                    .setSubtitle(action.take(120))
                    .setAllowedAuthenticators(AUTHENTICATORS)
                    .build()
            )
        }.onFailure { deliver(HitlDecision(false, "biometric", "fallo al abrir la biometría: ${it.message}")) }
    }
}
