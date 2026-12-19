package org.anubisblack.core.reasoning

import org.anubisblack.core.audit.AuditSink
import org.anubisblack.core.exec.WhitelistExecutor
import org.anubisblack.core.llm.ChatMessage
import org.anubisblack.core.llm.EngineRegistry
import org.anubisblack.core.llm.ThinkFilter

/**
 * CAPA 1 · RAZONAMIENTO. Planificación, ranking y explicación breve.
 * Fallback heurístico si no hay núcleo disponible: nunca se detiene el oráculo.
 */
class ReasoningEngine(
    private val registry: EngineRegistry,
    private val executor: WhitelistExecutor,
    private val audit: AuditSink
) {

    /** Plan vía LLM con el prompt PLANNER; si no hay núcleo (o su salida no se puede leer), plan heurístico. */
    suspend fun plan(objective: String, maxTokens: Int = 800, temperature: Double = 0.4): Plan {
        audit.log("REASON", "INFO", "planificando: $objective")
        val catalog = executor.list().joinToString("\n") { "  ${it.name}: ${it.description}" }
        val pair = registry.completeWithFallback(
            listOf(
                ChatMessage.system(PromptVault.PLANNER + "\n\nComandos disponibles:\n" + catalog),
                ChatMessage.user(objective)
            ),
            maxTokens, temperature
        )
        if (pair != null) {
            val (engine, raw) = pair
            val parsed = PlanParser.parse(ThinkFilter.strip(raw), engine.id)
            if (parsed != null) {
                audit.log("REASON", "INFO", "plan emitido por ${engine.id}")
                return parsed
            }
            audit.log("REASON", "WARN", "salida de ${engine.id} sin pasos interpretables: plan heurístico")
        }
        return heuristicPlan(objective)
    }

    private fun heuristicPlan(objective: String): Plan {
        audit.log("REASON", "WARN", "sin plan del núcleo: plan heurístico LOCAL")
        val steps = listOf(
            PlanStep(1, "BAJO", "estado — contexto del objetivo: $objective", "salida no vacía"),
            PlanStep(2, "BAJO", "tools — capacidades disponibles", "lista de herramientas visible"),
            PlanStep(3, "BAJO", "risk — estado de límites y circuit breaker", "estado legible"),
            PlanStep(4, "MEDIO", "help — comandos de lista blanca aplicables", "comando objetivo presente")
        )
        return Plan("plan heurístico LOCAL para: $objective", steps, "HEURISTIC")
    }

    /** Explicación breve de un plan para el operador. */
    fun explain(plan: Plan): String =
        "${plan.summary} [fuente: ${plan.source}]\n" +
        plan.steps.joinToString("\n") { "${it.index}. [${it.risk}] ${it.action} → verificar: ${it.verification}" }
}
