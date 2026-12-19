package org.anubisblack.core.risk

import org.anubisblack.core.audit.AuditSink

/**
 * CAPA 3 · RIESGO. Límites por exposición, slippage, cadena y notional.
 * Circuit breaker: si se rompen los límites, el sistema se congela.
 * DeFi: SOLO DRY-RUN + aprobación humana. Jamás firma ni broadcast.
 *
 * Nota de diseño: la exposición vigente se compara contra `exposureMaxUsd`; con los valores
 * por defecto (exposición 500, notional 1000) el tope efectivo de una operación es 500.
 */
data class RiskLimits(
    val exposureMaxUsd: Double,
    val notionalMaxUsd: Double,
    val slippageMaxPct: Double,
    val chainsAllowed: List<String>,
    val circuitBreakerLosses: Int
) {
    init {
        require(exposureMaxUsd.isFinite() && exposureMaxUsd > 0.0) { "exposureMaxUsd debe ser finito y > 0" }
        require(notionalMaxUsd.isFinite() && notionalMaxUsd > 0.0) { "notionalMaxUsd debe ser finito y > 0" }
        require(slippageMaxPct.isFinite() && slippageMaxPct >= 0.0) { "slippageMaxPct debe ser finito y >= 0" }
        require(circuitBreakerLosses >= 1) { "circuitBreakerLosses debe ser >= 1" }
    }
}

enum class DeFiAction { QUOTE, SIMULATE, DRY_RUN, EXECUTE }

data class RiskVerdict(
    val allowed: Boolean,
    val mode: String,          // DRY_RUN | BLOCKED
    val reasons: List<String>
)

class RiskEngine(
    var limits: RiskLimits,
    private val audit: AuditSink
) {
    private var consecutiveLosses = 0
    private var breakerOpen = false
    private var exposureUsd = 0.0

    @Synchronized
    fun breakerOpen() = breakerOpen

    @Synchronized
    fun registerLoss() {
        consecutiveLosses++
        if (!breakerOpen && consecutiveLosses >= limits.circuitBreakerLosses) {
            breakerOpen = true
            audit.log("RISK", "BLOCK", "Circuit breaker ABIERTO: $consecutiveLosses pérdidas consecutivas")
        }
    }

    @Synchronized
    fun registerWin() { consecutiveLosses = 0 }

    @Synchronized
    fun resetBreaker() {
        breakerOpen = false
        consecutiveLosses = 0
        audit.log("RISK", "INFO", "Circuit breaker rearmado manualmente")
    }

    /**
     * Veredicto de riesgo para una acción DeFi propuesta por el agente.
     * Entradas no finitas (NaN/Infinity) o no positivas se rechazan: antes, NaN pasaba todas las
     * comparaciones (`NaN > x` es siempre false) y salía "dentro de límites".
     */
    @Synchronized
    fun evaluate(
        action: DeFiAction,
        notionalUsd: Double,
        slippagePct: Double,
        chain: String
    ): RiskVerdict {
        val reasons = mutableListOf<String>()
        val normalizedChain = chain.trim().lowercase()
        val allowedChains = limits.chainsAllowed.map { it.trim().lowercase() }

        val notionalOk = notionalUsd.isFinite() && notionalUsd > 0.0
        val slippageOk = slippagePct.isFinite() && slippagePct >= 0.0

        if (!notionalOk) reasons.add("notional inválido: $notionalUsd (debe ser finito y > 0)")
        if (!slippageOk) reasons.add("slippage inválido: $slippagePct (debe ser finito y >= 0)")
        if (breakerOpen) reasons.add("circuit breaker abierto")
        if (normalizedChain !in allowedChains) reasons.add("cadena no permitida: $chain")
        if (notionalOk && notionalUsd > limits.notionalMaxUsd) {
            reasons.add("notional $notionalUsd > máximo ${limits.notionalMaxUsd}")
        }
        if (notionalOk && exposureUsd + notionalUsd > limits.exposureMaxUsd) {
            reasons.add("exposición excedería el máximo")
        }
        if (slippageOk && slippagePct > limits.slippageMaxPct) {
            reasons.add("slippage $slippagePct% > máximo ${limits.slippageMaxPct}%")
        }

        // Regla dura del sistema: EXECUTE jamás pasa; está deshabilitado por diseño.
        if (action == DeFiAction.EXECUTE) reasons.add("EXECUTE deshabilitado por diseño (solo DRY-RUN)")

        val allowed = reasons.isEmpty()
        val mode = if (allowed) "DRY_RUN" else "BLOCKED"
        audit.log(
            "RISK", if (allowed) "INFO" else "BLOCK",
            "evaluación $action notional=$notionalUsd chain=$chain → $mode",
            mapOf("reasons" to reasons.joinToString("; "))
        )
        return RiskVerdict(allowed, mode, reasons)
    }

    @Synchronized
    fun status(): String =
        "breaker=${if (breakerOpen) "ABIERTO" else "cerrado"} | pérdidas_consec=$consecutiveLosses | " +
        "exposición=$exposureUsd/${limits.exposureMaxUsd} USD | cadenas=${limits.chainsAllowed.joinToString(",")}"
}
