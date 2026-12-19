package org.anubisblack.core.memory

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.format.DateTimeFormatter

data class MemoryEntry(val id: Int, val ts: String, val text: String)

/**
 * Memoria persistente del operador: notas que ÉL escribe y gestiona (no hay escritura automática).
 * Archivo JSON local, escritura atómica (temporal + renombrado), tope de entradas y de longitud.
 * Un archivo corrupto no se pisa en silencio: se aparta como `.corrupt` y se avisa en [loadWarning].
 * Si guardar falla, la operación se revierte en memoria: nunca se miente sobre lo persistido.
 */
class MemoryStore(
    private val file: File,
    val maxEntries: Int = 500,
    val maxChars: Int = 2000,
    private val clock: () -> Instant = { Instant.now() }
) {
    sealed interface AddResult {
        data class Added(val entry: MemoryEntry) : AddResult
        data class Refused(val reason: String) : AddResult
    }

    private val lock = Any()
    private val entries = ArrayList<MemoryEntry>()
    private var nextId = 1

    /** null = carga limpia; si no, qué ocurrió con el archivo al arrancar. */
    @Volatile var loadWarning: String? = null
        private set

    init { load() }

    fun size(): Int = synchronized(lock) { entries.size }

    /** De la más antigua a la más reciente. */
    fun all(): List<MemoryEntry> = synchronized(lock) { entries.toList() }

    fun get(id: Int): MemoryEntry? = synchronized(lock) { entries.firstOrNull { it.id == id } }

    fun add(text: String): AddResult = synchronized(lock) {
        val clean = text.trim()
        if (clean.isEmpty()) return AddResult.Refused("texto vacío")
        if (clean.length > maxChars) return AddResult.Refused("demasiado largo (${clean.length} > $maxChars caracteres)")
        if (entries.size >= maxEntries) return AddResult.Refused("memoria llena ($maxEntries): poda con mem_prune o mem_dedup")
        val entry = MemoryEntry(nextId, DateTimeFormatter.ISO_INSTANT.format(clock()), clean)
        mutate { entries.add(entry); nextId++ }?.let { return AddResult.Refused(it) }
        AddResult.Added(entry)
    }

    fun remove(id: Int): Boolean = synchronized(lock) {
        if (entries.none { it.id == id }) return false
        mutate { entries.removeAll { it.id == id } } == null
    }

    /** Conserva las [keepNewest] más recientes; devuelve cuántas borró (0 si no hizo falta o si falló al guardar). */
    fun prune(keepNewest: Int): Int = synchronized(lock) {
        val keep = keepNewest.coerceAtLeast(0)
        val drop = entries.size - keep
        if (drop <= 0) return 0
        if (mutate { repeat(drop) { entries.removeAt(0) } } != null) 0 else drop
    }

    /** Quita duplicados exactos (ignorando mayúsculas y espacios repetidos); conserva la más antigua. */
    fun dedup(): Int = synchronized(lock) {
        val seen = HashSet<String>()
        val dup = entries.filter { !seen.add(norm(it.text)) }.map { it.id }.toSet()
        if (dup.isEmpty()) return 0
        if (mutate { entries.removeAll { it.id in dup } } != null) 0 else dup.size
    }

    fun exportJson(): String = synchronized(lock) { encode().toString() }

    // ── persistencia ──────────────────────────────────────────────────

    /** Aplica [change]; si guardar falla, revierte y devuelve el motivo. */
    private inline fun mutate(change: () -> Unit): String? {
        val backup = entries.toList()
        val backupNext = nextId
        change()
        val err = persist()
        if (err != null) {
            entries.clear(); entries.addAll(backup); nextId = backupNext
        }
        return err
    }

    private fun encode(): JsonObject = buildJsonObject {
        put("v", 1)
        put("nextId", nextId)
        put("entries", buildJsonArray {
            entries.forEach { e ->
                add(buildJsonObject { put("id", e.id); put("ts", e.ts); put("text", e.text) })
            }
        })
    }

    private fun persist(): String? = try {
        file.absoluteFile.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(encode().toString(), StandardCharsets.UTF_8)
        try {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        null
    } catch (e: Exception) {
        "no se pudo guardar: ${e.message ?: e::class.simpleName}"
    }

    private fun load() {
        if (!file.exists()) return
        try {
            val root = Json.parseToJsonElement(file.readText(StandardCharsets.UTF_8)).jsonObject
            val arr: JsonArray = root["entries"]?.jsonArray ?: error("falta 'entries'")
            val loaded = arr.map { el ->
                val o = el.jsonObject
                MemoryEntry(
                    id = o["id"]?.jsonPrimitive?.intOrNull ?: error("entrada sin id"),
                    ts = o["ts"]?.jsonPrimitive?.contentOrNull ?: "",
                    text = o["text"]?.jsonPrimitive?.contentOrNull ?: error("entrada sin texto")
                )
            }
            entries.addAll(loaded)
            nextId = maxOf(root["nextId"]?.jsonPrimitive?.intOrNull ?: 1, (loaded.maxOfOrNull { it.id } ?: 0) + 1)
        } catch (e: Exception) {
            entries.clear(); nextId = 1
            val quarantine = File(file.path + ".corrupt")
            val moved = try { quarantine.delete(); file.renameTo(quarantine) } catch (_: Exception) { false }
            loadWarning = "memoria ilegible (${e.message?.take(80)}); " +
                if (moved) "se apartó como ${quarantine.name} y se empezó vacía" else "se empezó vacía (no se pudo apartar el archivo)"
        }
    }

    private fun norm(s: String) = s.trim().lowercase().replace(Regex("\\s+"), " ")
}
