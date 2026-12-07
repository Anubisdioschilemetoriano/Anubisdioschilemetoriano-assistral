package org.anubisblack.core.reasoning

import org.anubisblack.core.audit.AuditTrail
import org.anubisblack.core.exec.WhitelistExecutor
import org.anubisblack.core.llm.ChatMessage
import org.anubisblack.core.llm.EngineRegistry

/**
 * CAPA 1 · RAZONAMIENTO. Planificación, ranking y explicación breve.
 * Fallback heurístico si no hay núcleo disponible: nunca se detiene el oráculo.
 */
data class PlanStep(val index: Int, val risk: String, val action: String, val verification: String)
data class Plan(val summary: String, val steps: List<PlanStep>, val source: String)

class ReasoningEngine(
    private val registry: EngineRegistry,
    private val executor: WhitelistExecutor,
    private val audit: AuditTrail
) {

    /** Plan vía LLM con el prompt PLANNER; si no hay núcleo, plan heurístico con la lista blanca. */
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
            val (engine, text) = pair
            audit.log("REASON", "INFO", "plan emitido por ${engine.id}")
            return parsePlan(text, engine.id)
        }
        return heuristicPlan(objective)
    }

    private fun heuristicPlan(objective: String): Plan {
        audit.log("REASON", "WARN", "sin núcleo disponible: plan heurístico LOCAL")
        val steps = listOf(
            PlanStep(1, "BAJO", "estado — contexto del objetivo: $objective", "salida no vacía"),
            PlanStep(2, "BAJO", "tools — capacidades disponibles", "lista de herramientas visible"),
            PlanStep(3, "BAJO", "risk — estado de límites y circuit breaker", "estado legible"),
            PlanStep(4, "MEDIO", "help — comandos de lista blanca aplicables", "comando objetivo presente")
        )
        return Plan("plan heurístico LOCAL para: $objective", steps, "HEURISTIC")
    }

    fun parsePlan(text: String, source: String): Plan {
        val lines = text.lines()
        val summary = lines.firstOrNull { it.startsWith("PLAN") }?.removePrefix("PLAN")?.trim() ?: "plan"
        val steps = lines.mapNotNull { line ->
            val m = Regex("^\\s*(\\d+)\\.\\s*\\[(\\w+)]\\s*(.+?)(?:\\s*→\\s*verificación:\\s*(.+))?$").find(line) ?: return@mapNotNull null
            PlanStep(
                index = m.groupValues[1].toInt(),
                risk = m.groupValues[2],
                action = m.groupValues[3].trim(),
                verification = m.groupValues[4].ifBlank { "revisión manual" }
            )
        }
        return Plan(summary, steps, source)
    }

    /** Explicación breve de un plan para el operador. */
    fun explain(plan: Plan): String =
        "${plan.summary} [fuente: ${plan.source}]\n" +
        plan.steps.joinToString("\n") { "${it.index}. [${it.risk}] ${it.action} → verificar: ${it.verification}" }
}
