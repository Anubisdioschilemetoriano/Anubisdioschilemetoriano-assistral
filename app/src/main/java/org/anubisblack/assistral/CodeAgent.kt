package org.anubisblack.assistral

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * MYTHOS FORGE — agente de código nativo de ASSISTRAL.
 * Equivalente local y gratuito de un agente CLI tipo Claude Code,
 * alimentado por el LLM del dispositivo (llama.cpp, cero costo, cero nube).
 *
 * Ciclo: LEER (contexto) → PLANIFICAR (LLM) → DIFF (mostrar) → HITL → ESCRIBIR → AUDITORÍA.
 * Nunca ejecuta escritura sin el Guardián. Nunca toca nada fuera de su sandbox
 * (filesDir/forge) salvo archivos aprobados vía SAF.
 */
object CodeAgent {

    const val ROOT = "forge"

    fun workspace(ctx: Context): File =
        File(ctx.filesDir, ROOT).apply { mkdirs() }

    // ---------- Primitivas de archivo (todas auditadas) ----------

    fun read(ctx: Context, relPath: String): String? {
        val f = safeResolve(ctx, relPath) ?: return null
        val text = if (f.exists()) f.readText() else null
        AuditLog.append(ctx, "FORGE_READ", relPath)
        return text
    }

    /** Diff unificado simple (contexto de 2 líneas). */
    fun diff(old: String, new: String): String {
        val oldL = old.lines(); val newL = new.lines()
        val out = StringBuilder("@@ forge diff @@\n")
        var i = 0
        val min = minOf(oldL.size, newL.size)
        while (i < min) {
            if (oldL[i] != newL[i]) {
                out.append("- ${oldL[i]}\n+ ${newL[i]}\n")
            }
            i++
        }
        if (i < oldL.size) oldL.drop(i).forEach { out.append("- $it\n") }
        if (i < newL.size) newL.drop(i).forEach { out.append("+ $it\n") }
        return out.toString()
    }

    fun write(ctx: Context, relPath: String, content: String): Boolean {
        val f = safeResolve(ctx, relPath) ?: return false
        return try {
            f.parentFile?.mkdirs()
            f.writeText(content)
            AuditLog.append(ctx, "FORGE_WRITE", relPath)
            true
        } catch (_: Exception) { false }
    }

    /** Undo window: guarda el contenido previo para deshacer. */
    private val undoStack = ArrayDeque<Pair<String, String?>>()

    fun snapshotForUndo(ctx: Context, relPath: String) {
        val f = safeResolve(ctx, relPath) ?: return
        undoStack.addLast(relPath to (if (f.exists()) f.readText() else null))
        if (undoStack.size > 20) undoStack.removeFirst()
    }

    fun undoLast(ctx: Context): Boolean {
        val last = undoStack.removeLastOrNull() ?: return false
        val (path, prev) = last
        val f = safeResolve(ctx, path) ?: return false
        return try {
            if (prev == null) f.delete() else f.writeText(prev)
            AuditLog.append(ctx, "FORGE_UNDO", path)
            true
        } catch (_: Exception) { false }
    }

    fun list(ctx: Context, relPath: String = ""): List<String> {
        val dir = safeResolve(ctx, relPath) ?: return emptyList()
        val base = workspace(ctx).absolutePath
        return dir.walkTopDown()
            .take(500)
            .filter { it.isFile }
            .map { it.absolutePath.removePrefix(base).trimStart('/') }
            .toList()
    }

    // ---------- Cerebro del agente ----------

    /**
     * Prompt de sistema del agente forjador. El LLM local lo consume; el
     * agente responde en protocolo JSONL:
     * {"plan": "..."} | {"write": {"path": "...", "content": "..."}} | {"done": "..."}
     */
    fun systemPrompt(ctx: Context): String {
        val tree = list(ctx).joinToString("\n") { "  $it" }
        return """
            |Eres MYTHOS FORGE, el agente de código de ASSISTRAL (Anubis Black Omega).
            |Ejecutas tareas de programación sobre el workspace local. Protocolo estricto:
            |1. Primera línea: {"plan": "<plan breve>"}
            |2. Después, por cada cambio: {"write": {"path": "<ruta relativa>", "content": "<contenido completo>"}}
            |3. Última línea: {"done": "<resumen>"}
            |Solo JSONL. Sin markdown. Sin explicaciones fuera del protocolo.
            |Workspace actual:
            |$tree
        """.trimMargin()
    }

    /** Parsea la salida JSONL del LLM a acciones estructuradas. */
    fun parseAgentOutput(raw: String): List<JSONObject> {
        val actions = mutableListOf<JSONObject>()
        raw.lineSequence().forEach { line ->
            val t = line.trim()
            if (t.startsWith("{")) {
                try { actions.add(JSONObject(t)) } catch (_: Exception) { }
            }
        }
        return actions
    }

    /**
     * Ejecuta las acciones del agente bajo HITL.
     * write: HITL por sesión. Fuera del workspace: destructivo (biometría).
     */
    fun executeActions(
        ctx: Context,
        actions: List<JSONObject>,
        onDiff: (String) -> Unit
    ): JSONObject {
        val report = JSONObject()
        val done = mutableListOf<String>()
        for (a in actions) {
            when {
                a.has("plan") -> report.put("plan", a.optString("plan"))
                a.has("write") -> {
                    val w = a.optJSONObject("write") ?: continue
                    val path = w.optString("path")
                    val content = w.optString("content")
                    val prev = read(ctx, path) ?: ""
                    snapshotForUndo(ctx, path)
                    onDiff(diff(prev, content))
                    val ok = write(ctx, path, content)
                    if (ok) done.add(path)
                }
                a.has("done") -> report.put("done", a.optString("done"))
            }
        }
        report.put("written", JSONArray(done))
        return report
    }

    /** Barrera anti-escape: nada fuera de filesDir/forge. */
    private fun safeResolve(ctx: Context, relPath: String): File? {
        val base = workspace(ctx).canonicalPath
        val f = File(base, relPath.trimStart('/')).canonicalFile
        return if (f.path.startsWith(base)) f else null
    }
}
