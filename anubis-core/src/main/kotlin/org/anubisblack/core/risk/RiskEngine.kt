package org.anubisblack.core.risk

import kotlinx.serialization.Serializable
import org.anubisblack.core.audit.AuditTrail

/**
 * CAPA 3 · RIESGO. Límites por exposición, slippage, cadena y notional.
 * Circuit breaker: si se rompen los límites, el sistema se congela.
 * DeFi: SOLO DRY-RUN + aprobación humana. Jamás firma ni broadcast.
 */
@Serializable
data class RiskLimits(
    val exposureMaxUsd: Double,
    val notionalMaxUsd: Double,
    val slippageMaxPct: Double,
    val chainsAllowed: List<String>,
    val circuitBreakerLosses: Int
)

enum class DeFiAction { QUOTE, SIMULATE, DRY_RUN, EXECUTE }

data class RiskVerdict(
    val allowed: Boolean,
    val mode: String,          // DRY_RUN | EXECUTE | BLOCKED
    val reasons: List<String>
)

class RiskEngine(
    var limits: RiskLimits,
    private val audit: AuditTrail
) {
    private var consecutiveLosses = 0
    private var breakerOpen = false
    private var exposureUsd = 0.0

    fun breakerOpen() = breakerOpen

    fun registerLoss() {
        consecutiveLosses++
        if (consecutiveLosses >= limits.circuitBreakerLosses) {
            breakerOpen = true
            audit.log("RISK", "BLOCK", "Circuit breaker ABIERTO: $consecutiveLosses pérdidas consecutivas")
        }
    }

    fun registerWin() { consecutiveLosses = 0 }

    fun resetBreaker() {
        breakerOpen = false
        consecutiveLosses = 0
        audit.log("RISK", "INFO", "Circuit breaker rearmado manualmente")
    }

    /** Veredicto de riesgo para una acción DeFi propuesta por el agente. */
    fun evaluate(
        action: DeFiAction,
        notionalUsd: Double,
        slippagePct: Double,
        chain: String
    ): RiskVerdict {
        val reasons = mutableListOf<String>()

        if (breakerOpen) reasons.add("circuit breaker abierto")
        if (chain !in limits.chainsAllowed) reasons.add("cadena no permitida: $chain")
        if (notionalUsd > limits.notionalMaxUsd) reasons.add("notional $notionalUsd > máximo ${limits.notionalMaxUsd}")
        if (exposureUsd + notionalUsd > limits.exposureMaxUsd) reasons.add("exposición excedería el máximo")
        if (slippagePct > limits.slippageMaxPct) reasons.add("slippage $slippagePct% > máximo ${limits.slippageMaxPct}%")

        // Regla dura del sistema: EXECUTE jamás pasa sin HITL y está deshabilitado por diseño.
        if (action == DeFiAction.EXECUTE) reasons.add("EXECUTE deshabilitado por diseño (solo DRY-RUN)")

        val allowed = reasons.isEmpty()
        val mode = when {
            !allowed -> "BLOCKED"
            action == DeFiAction.EXECUTE -> "BLOCKED"
            else -> "DRY_RUN"
        }
        audit.log(
            "RISK", if (allowed) "INFO" else "BLOCK",
            "evaluación $action notional=$notionalUsd chain=$chain → $mode",
            mapOf("reasons" to reasons.joinToString("; "))
        )
        return RiskVerdict(allowed, mode, reasons)
    }

    fun status(): String =
        "breaker=${if (breakerOpen) "ABIERTO" else "cerrado"} | pérdidas_consec=$consecutiveLosses | " +
        "exposición=$exposureUsd/${limits.exposureMaxUsd} USD | cadenas=${limits.chainsAllowed.joinToString(",")}"
}
