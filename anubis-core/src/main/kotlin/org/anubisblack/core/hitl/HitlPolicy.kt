package org.anubisblack.core.hitl

/** CAPA HITL configurable: OFF, confirmación simple o biométrica. */
enum class HitlMode { OFF, CONFIRM, BIOMETRIC }

data class HitlDecision(val granted: Boolean, val method: String, val reason: String = "")

interface HitlGate {
    /** true = continúa la ejecución; false = bloqueada. */
    suspend fun approve(action: String, destructive: Boolean, mode: HitlMode): HitlDecision
}
