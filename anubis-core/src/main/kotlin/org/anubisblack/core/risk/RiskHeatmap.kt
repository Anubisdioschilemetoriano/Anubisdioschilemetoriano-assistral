package org.anubisblack.core.risk

import org.anubisblack.core.audit.AuditEvent

/**
 * Mapa de calor REAL derivado de la auditoría: filas = grupo de eventos, columnas = tramos de
 * tiempo (antiguo → reciente). Nivel de cada celda: 1 sin incidentes · 2 hay WARN · 3 hay BLOCK/ERROR.
 * Antes la matriz eran constantes escritas a mano que solo reaccionaban al circuit breaker.
 */
object RiskHeatmap {

    val ROW_LABELS: List<String> = listOf("EXEC", "RIESGO", "SISTEMA")
    const val COLUMNS: Int = 4

    fun build(events: List<AuditEvent>): List<List<Int>> {
        val grid = Array(ROW_LABELS.size) { IntArray(COLUMNS) { 1 } }
        val n = events.size
        events.forEachIndexed { i, ev ->
            val col = (i * COLUMNS / n).coerceIn(0, COLUMNS - 1)
            val row = when (ev.tag.uppercase()) {
                "EXEC" -> 0
                "RISK" -> 1
                else -> 2
            }
            val level = when (ev.level.uppercase()) {
                "WARN" -> 2
                "BLOCK", "ERROR", "FATAL" -> 3
                else -> 1
            }
            if (level > grid[row][col]) grid[row][col] = level
        }
        return grid.map { it.toList() }
    }
}
