package org.anubisblack.core.audit

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.time.Instant
import java.time.format.DateTimeFormatter

/** Contrato mínimo de auditoría: permite probar cada capa sin disco ni Android. */
interface AuditSink {
    fun log(tag: String, level: String, message: String, meta: Map<String, String> = emptyMap())
}

/** Sumidero vacío para pruebas o componentes sin auditoría. */
object NoopAuditSink : AuditSink {
    override fun log(tag: String, level: String, message: String, meta: Map<String, String>) = Unit
}

data class AuditEvent(
    val ts: String,
    val tag: String,
    val level: String,     // INFO | WARN | BLOCK | ERROR
    val message: String,
    val meta: Map<String, String> = emptyMap()
)

/**
 * CAPA 4 · AUDITORÍA. Registro append-only en JSONL, seguro entre hilos.
 *
 * - Sin reflexión: el JSON se arma a mano (no depende del plugin de serialización).
 * - Rotación: al pasar de [maxFileBytes] el archivo actual pasa a `<archivo>.1`
 *   (se conserva una generación), así el disco no crece sin límite.
 * - Un fallo de escritura nunca tumba al llamador, pero SE CUENTA ([failedWrites]).
 * - Es un registro local de mejor esfuerzo: NO es a prueba de manipulación.
 */
class AuditTrail(
    private val file: File,
    private val maxFileBytes: Long = 1_048_576L,
    private val maxMemoryEvents: Int = 5000,
    private val clock: () -> Instant = { Instant.now() }
) : AuditSink {

    private val lock = Any()
    private val events = ArrayDeque<AuditEvent>()

    @Volatile
    var failedWrites: Int = 0
        private set

    init {
        file.parentFile?.mkdirs()
    }

    override fun log(tag: String, level: String, message: String, meta: Map<String, String>) {
        val ev = AuditEvent(
            ts = DateTimeFormatter.ISO_INSTANT.format(clock()),
            tag = tag, level = level, message = message, meta = meta
        )
        synchronized(lock) {
            events.addLast(ev)
            while (events.size > maxMemoryEvents) events.removeFirst()
            appendLine(encode(ev))
        }
    }

    fun recent(n: Int = 200): List<AuditEvent> =
        synchronized(lock) { events.toList().takeLast(n.coerceAtLeast(0)) }

    /** JSON completo (generación rotada + actual). Las líneas corruptas se omiten, nunca rompen el export. */
    fun exportJson(): String {
        val lines = synchronized(lock) {
            listOf(rotatedFile(), file)
                .filter { it.exists() }
                .flatMap { f ->
                    try { f.readLines(Charsets.UTF_8) } catch (_: Exception) { emptyList() }
                }
        }
        val valid = lines.filter { it.isNotBlank() && isJsonObject(it) }
        return "[" + valid.joinToString(",") + "]"
    }

    private fun rotatedFile() = File(file.path + ".1")

    private fun appendLine(line: String) {
        try {
            if (file.exists() && file.length() > maxFileBytes) rotate()
            file.appendText(line + "\n", Charsets.UTF_8)
        } catch (_: Exception) {
            failedWrites++
        }
    }

    private fun rotate() {
        val old = rotatedFile()
        if (old.exists()) old.delete()
        file.renameTo(old)
    }

    private fun encode(ev: AuditEvent): String = buildJsonObject {
        put("ts", ev.ts)
        put("tag", ev.tag)
        put("level", ev.level)
        put("message", ev.message)
        put("meta", buildJsonObject { ev.meta.forEach { (k, v) -> put(k, v) } })
    }.toString()

    private fun isJsonObject(s: String): Boolean =
        try { Json.parseToJsonElement(s) is JsonObject } catch (_: IllegalArgumentException) { false }
}
