package org.anubisblack.core.audit

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.format.DateTimeFormatter

/**
 * CAPA 4 · AUDITORÍA. Registro append-only: todo evento con timestamp,
 * tag y mensaje estructurado. Exportable a JSON.
 */
@Serializable
data class AuditEvent(
    val ts: String,
    val tag: String,
    val level: String,     // INFO | WARN | BLOCK | ERROR
    val message: String,
    val meta: Map<String, String> = emptyMap()
)

class AuditTrail(private val file: File) {

    private val json = Json { prettyPrint = false }
    private val events = ArrayDeque<AuditEvent>()

    init { file.parentFile?.mkdirs() }

    @Synchronized
    fun log(tag: String, level: String, message: String, meta: Map<String, String> = emptyMap()) {
        val ev = AuditEvent(
            ts = DateTimeFormatter.ISO_INSTANT.format(Instant.now()),
            tag = tag, level = level, message = message, meta = meta
        )
        events.addLast(ev)
        if (events.size > 5000) events.removeFirst()
        try { file.appendText(json.encodeToString(ev) + "\n") } catch (_: Exception) { }
    }

    fun recent(n: Int = 200): List<AuditEvent> = events.toList().takeLast(n)

    /** Export JSON completo (para SAF). */
    fun exportJson(): String {
        val all = try {
            file.readLines().filter { it.isNotBlank() }.joinToString(",")
        } catch (_: Exception) { "" }
        return "[$all]"
    }

    fun clear() {
        events.clear()
        try { file.writeText("") } catch (_: Exception) { }
    }
}
