package org.anubisblack.core.forensics

import org.anubisblack.core.audit.AuditEvent
import java.time.Duration
import java.time.Instant

enum class Severity { INFO, WARN, ALERTA }

data class Finding(val severity: Severity, val title: String, val evidence: String)

data class ForensicReport(val total: Int, val firstTs: String?, val lastTs: String?, val findings: List<Finding>)

/**
 * Análisis FORENSE de la auditoría propia. Reglas deterministas, cada hallazgo con su evidencia.
 * Alcance honesto: detecta anomalías visibles en el registro local; NO prueba su integridad
 * (el registro no está encadenado ni firmado) ni inspecciona binarios.
 */
object Forensics {
    private const val BURST_EVENTS = 20
    private val BURST_WINDOW: Duration = Duration.ofSeconds(10)

    fun analyze(events: List<AuditEvent>, failedWrites: Int = 0): ForensicReport {
        val findings = ArrayList<Finding>()

        if (failedWrites > 0) {
            findings += Finding(Severity.ALERTA, "El registro perdió eventos",
                "$failedWrites escrituras de auditoría fallaron: lo que falta no se puede reconstruir")
        }

        val crashes = events.filter { it.level.equals("FATAL", true) || it.message.startsWith("CRASH") }
        if (crashes.isNotEmpty()) {
            findings += Finding(Severity.ALERTA, "Cierres inesperados de la app",
                "${crashes.size} · último: ${crashes.last().ts.take(19)} ${crashes.last().message.take(120)}")
        }

        val errors = events.filter { it.level.equals("ERROR", true) }
        if (errors.size >= 3) {
            val topTag = errors.groupingBy { it.tag }.eachCount().maxByOrNull { it.value }!!
            findings += Finding(Severity.WARN, "Errores repetidos",
                "${errors.size} eventos ERROR, sobre todo en ${topTag.key} (${topTag.value}); último: ${errors.last().message.take(100)}")
        }

        val denials = events.filter { it.tag == "HITL" && it.level.equals("BLOCK", true) }
        if (denials.size >= 3) {
            findings += Finding(Severity.WARN, "Denegaciones HITL repetidas",
                "${denials.size} acciones bloqueadas por el operador o por falta de biometría; última: ${denials.last().message.take(100)}")
        }

        val coreTrouble = events.filter { it.tag == "CORE" && (it.level.equals("WARN", true) || it.level.equals("ERROR", true)) }
        if (coreTrouble.size >= 3) {
            findings += Finding(Severity.WARN, "Núcleo LLM inestable",
                "${coreTrouble.size} avisos/errores del núcleo; último: ${coreTrouble.last().message.take(100)}")
        }

        val times = events.map { parse(it.ts) }
        val unparsable = times.count { it == null }
        if (unparsable > 0) {
            findings += Finding(Severity.WARN, "Marcas de tiempo ilegibles", "$unparsable eventos con fecha inválida")
        }
        val valid = times.filterNotNull()
        val backwards = valid.zipWithNext().count { (a, b) -> b.isBefore(a) }
        if (backwards > 0) {
            findings += Finding(Severity.WARN, "Eventos fuera de orden temporal",
                "$backwards saltos hacia atrás: reloj cambiado o registro editado (no se puede distinguir desde aquí)")
        }

        findBurst(valid)?.let { (n, at) ->
            findings += Finding(Severity.WARN, "Ráfaga de eventos", "$n eventos en ${BURST_WINDOW.seconds} s hacia $at")
        }

        val blocks = events.filter { it.level.equals("BLOCK", true) }
        if (blocks.size >= 3) {
            val byTag = blocks.groupingBy { it.tag }.eachCount().entries.joinToString(", ") { "${it.key}=${it.value}" }
            findings += Finding(Severity.INFO, "Bloqueos registrados", "${blocks.size} eventos BLOCK ($byTag)")
        }

        return ForensicReport(events.size, events.firstOrNull()?.ts, events.lastOrNull()?.ts, findings.sortedByDescending { it.severity })
    }

    fun render(r: ForensicReport): String {
        val sb = StringBuilder()
        sb.append("FORENSIC · ${r.total} eventos")
        if (r.firstTs != null && r.lastTs != null) sb.append(" · ${r.firstTs.take(19)} → ${r.lastTs.take(19)}")
        sb.append('\n')
        if (r.findings.isEmpty()) {
            sb.append("sin anomalías en la ventana analizada\n")
        } else {
            r.findings.forEachIndexed { i, f ->
                sb.append("${i + 1}. [${f.severity}] ${f.title}: ${f.evidence}\n")
            }
        }
        sb.append("alcance: anomalías visibles en el registro local; no prueba integridad ni revisa binarios")
        return sb.toString()
    }

    private fun parse(ts: String): Instant? = try { Instant.parse(ts) } catch (_: Exception) { null }

    /** Mayor concentración de eventos dentro de la ventana, si llega al umbral. */
    private fun findBurst(times: List<Instant>): Pair<Int, String>? {
        if (times.size < BURST_EVENTS) return null
        val sorted = times.sorted()
        var best = 0; var bestAt = sorted.first()
        var lo = 0
        for (hi in sorted.indices) {
            while (Duration.between(sorted[lo], sorted[hi]) > BURST_WINDOW) lo++
            val n = hi - lo + 1
            if (n > best) { best = n; bestAt = sorted[lo] }
        }
        return if (best >= BURST_EVENTS) best to bestAt.toString().take(19) else null
    }
}
