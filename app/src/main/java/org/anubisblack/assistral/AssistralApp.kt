package org.anubisblack.assistral

import android.app.Application
import org.anubisblack.assistral.voice.VoiceController
import org.anubisblack.core.audit.AuditTrail
import org.anubisblack.core.exec.StandardCommands
import org.anubisblack.core.exec.WhitelistExecutor
import org.anubisblack.core.llm.EngineRegistry
import org.anubisblack.core.memory.MemoryStore
import org.anubisblack.core.reasoning.Plan
import org.anubisblack.core.reasoning.ReasoningEngine
import org.anubisblack.core.risk.RiskEngine
import org.anubisblack.core.risk.RiskLimits
import org.anubisblack.core.tools.BuiltinTools
import org.anubisblack.core.tools.ToolRegistry
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * Contenedor del AnubisCore: las 4 capas (razonamiento, ejecución, riesgo, auditoría) cableadas
 * en el arranque. Toda la lógica de comandos vive en :anubis-core (probada en JVM); aquí solo se ensambla.
 */
class AssistralApp : Application() {

    lateinit var audit: AuditTrail
        private set
    lateinit var executor: WhitelistExecutor
        private set
    lateinit var risk: RiskEngine
        private set
    lateinit var reasoning: ReasoningEngine
        private set
    lateinit var tools: ToolRegistry
        private set
    lateinit var engines: EngineRegistry
        private set
    lateinit var memory: MemoryStore
        private set

    /** Pasos del último plan emitido por el comando `plan` (lo muestra la órbita). */
    val lastPlanSteps = AtomicInteger(0)

    val voice by lazy { VoiceController(this) }

    override fun onCreate() {
        super.onCreate()
        audit = AuditTrail(File(filesDir, "audit_omega.jsonl"))
        installCrashLogger()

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
        engines = EngineRegistry(audit)
        reasoning = ReasoningEngine(engines, executor, audit)
        memory = MemoryStore(File(filesDir, "memoria_omega.json"))
        memory.loadWarning?.let { audit.log("SYSTEM", "WARN", "memoria: $it") }
        StandardCommands.register(executor, engines, risk, tools, reasoning, audit, memory) { plan: Plan ->
            lastPlanSteps.set(plan.steps.size)
        }
        audit.log("SYSTEM", "INFO", "ASSISTRAL ${versionName()} despierta · 4 capas en pie")
    }

    /** versionName real del APK (una sola fuente de verdad: build.gradle.kts). */
    fun versionName(): String =
        runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?"

    /** Un cierre inesperado deja huella en la auditoría y luego sigue el manejador del sistema. */
    private fun installCrashLogger() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                audit.log("SYSTEM", "FATAL", "CRASH en ${thread.name}: ${error::class.java.name}: ${error.message?.take(200)}")
            }
            previous?.uncaughtException(thread, error)
        }
    }
}

