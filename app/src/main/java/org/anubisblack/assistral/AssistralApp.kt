package org.anubisblack.assistral

import android.app.Application
import org.anubisblack.core.audit.AuditTrail
import org.anubisblack.core.llm.EngineRegistry
import org.anubisblack.core.reasoning.ReasoningEngine
import org.anubisblack.core.risk.RiskEngine
import org.anubisblack.core.risk.RiskLimits
import org.anubisblack.core.tools.ToolRegistry
import org.anubisblack.core.tools.BuiltinTools
import org.anubisblack.core.exec.WhitelistExecutor
import java.io.File
import org.anubisblack.assistral.voice.VoiceController

/**
 * AnubisCore multi-núcleo: un solo contenedor vivo con las 4 capas
 * (razonamiento, ejecución, riesgo, auditoría) cableadas desde el arranque.
 */
class AssistralApp : Application() {

    lateinit var audit: AuditTrail
    lateinit var executor: WhitelistExecutor
    lateinit var risk: RiskEngine
    lateinit var reasoning: ReasoningEngine
    lateinit var tools: ToolRegistry
    lateinit var engines: EngineRegistry
    val voice by lazy { VoiceController(this) }

    override fun onCreate() {
        super.onCreate()
        audit = AuditTrail(File(filesDir, "audit_omega.jsonl"))
        tools = ToolRegistry().also { BuiltinTools.registerAll(it) }
        executor = WhitelistExecutor(audit)
        risk = RiskEngine(
            RiskLimits(
                exposureMaxUsd = 500.0,
                notionalMaxUsd = 1000.0,
                slippageMaxPct = 0.5,
                chainsAllowed = listOf("ethereum", "base", "arbitrum"),
                circuitBreakerLosses = 3
            ),
            audit
        )
        engines = EngineRegistry()
        reasoning = ReasoningEngine(engines, executor, audit)
        org.anubisblack.assistral.bridge.CommandRouter.registerDefaults(this)
        audit.log("SYSTEM", "INFO", "ASSISTRAL 2.0.0-OMEGA-SUPERIOR despierta · 4 capas en pie")
    }
}
