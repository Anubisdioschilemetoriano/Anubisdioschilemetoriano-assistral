package org.anubisblack.core.reasoning

/**
 * Interpreta la salida del LLM con el formato del PLANNER:
 *   PLAN <resumen>
 *   1. [BAJO] <paso> → verificación: <criterio>
 * Tolera markdown (**negritas**, `código`), `1)` en vez de `1.`, `->` en vez de `→` y mayúsculas libres.
 * Devuelve null si no hay ni un paso interpretable, para que el llamador use el plan heurístico
 * en lugar de mostrar un plan vacío como si fuera válido.
 */
object PlanParser {

    private val STEP = Regex(
        """^\s*(\d+)[.)]\s*\[(\w+)]\s*(.+?)(?:\s*(?:→|->)\s*verificaci[oó]n:\s*(.+))?\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val SUMMARY = Regex("""^\s*PLAN\b[:\s-]*(.*)$""", RegexOption.IGNORE_CASE)

    fun parse(text: String, source: String): Plan? {
        val lines = text.lines().map { it.replace("**", "").replace("`", "").trimEnd() }

        val summary = lines.firstNotNullOfOrNull { line ->
            SUMMARY.find(line)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
        } ?: "plan"

        val steps = lines.mapNotNull { line ->
            val m = STEP.find(line) ?: return@mapNotNull null
            val index = m.groupValues[1].toIntOrNull() ?: return@mapNotNull null
            PlanStep(
                index = index,
                risk = m.groupValues[2].uppercase(),
                action = m.groupValues[3].trim(),
                verification = m.groupValues[4].trim().ifBlank { "revisión manual" }
            )
        }
        return if (steps.isEmpty()) null else Plan(summary, steps, source)
    }
}
