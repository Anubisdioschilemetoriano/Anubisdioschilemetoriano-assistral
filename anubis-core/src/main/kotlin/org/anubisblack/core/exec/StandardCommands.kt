package org.anubisblack.core.exec

import org.anubisblack.core.audit.AuditTrail
import org.anubisblack.core.crypto.CryptoAudit
import org.anubisblack.core.forensics.Forensics
import org.anubisblack.core.llm.EngineRegistry
import org.anubisblack.core.memory.MemoryStore
import org.anubisblack.core.reasoning.Plan
import org.anubisblack.core.reasoning.ReasoningEngine
import org.anubisblack.core.risk.DefiCommand
import org.anubisblack.core.risk.RiskEngine
import org.anubisblack.core.tools.Calculator
import org.anubisblack.core.tools.ToolRegistry
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Lista blanca estándar de la cabina. Vive en el núcleo JVM (no en la app Android) para poder
 * probarse sin dispositivo. Antes `help` anunciaba `risk`, `breaker_reset`, `plan`, `defi` y
 * `audit` que NO estaban registrados: la cabina prometía comandos que no existían.
 *
 * Comandos destructivos (`audit_export`, `breaker_reset`, `mem_del`, `mem_prune`, `mem_dedup`,
 * `mem_export`) devuelven NeedsApproval y exigen HITL.
 * DeFi es SIEMPRE dry-run: aquí no existe ninguna ruta que firme o transmita nada.
 */
object StandardCommands {

    /** Salida de `audit_export`: la UI lo interpreta como "abre el selector de archivo". */
    const val EXPORT_SIGNAL = "EXPORT_READY"

    /** Salida de `mem_export`: la UI abre el selector de archivo para la memoria. */
    const val MEM_EXPORT_SIGNAL = "MEM_EXPORT_READY"

    private const val LIST_LIMIT = 20

    fun register(
        executor: WhitelistExecutor,
        engines: EngineRegistry,
        risk: RiskEngine,
        tools: ToolRegistry,
        reasoning: ReasoningEngine,
        audit: AuditTrail,
        memory: MemoryStore,
        onPlan: (Plan) -> Unit = {}
    ) {
        executor.register(CommandSpec("help", "lista los comandos de la lista blanca", acceptsArgs = false) { _ ->
            executor.list().joinToString("\n") {
                "  ${it.name}${if (it.destructive) " [HITL]" else ""}: ${it.description}"
            } + "\n(cualquier otro texto se envía al oráculo si hay un núcleo activo)"
        })

        executor.register(CommandSpec("estado", "núcleo activo, límites de riesgo y salud de la auditoría", acceptsArgs = false) { _ ->
            val failed = audit.failedWrites
            "núcleo activo: ${engines.active()?.displayName ?: "LOCAL (sin LLM)"}\n${risk.status()}" +
                if (failed > 0) "\nADVERTENCIA: $failed escrituras de auditoría fallaron" else ""
        })

        executor.register(CommandSpec("tools", "herramientas registradas con su descripción", acceptsArgs = false) { _ ->
            tools.all().joinToString("\n") { "  ${it.name}: ${it.description}" }
        })

        executor.register(CommandSpec("tool", "tool <nombre> [json]: invoca una herramienta con argumentos JSON") { args ->
            val i = args.indexOfFirst { it.isWhitespace() }
            val name = (if (i < 0) args else args.substring(0, i)).trim()
            val json = if (i < 0) "" else args.substring(i + 1).trim()
            if (name.isEmpty()) {
                "uso: tool <nombre> [json]. Disponibles: ${tools.names().joinToString(", ")}"
            } else {
                val r = tools.invoke(name, json)
                if (r.ok) r.output else "error: ${r.output}"
            }
        })

        executor.register(CommandSpec("calc", "calc <expresión>: calculadora aritmética segura") { args ->
            if (args.isBlank()) "uso: calc <expresión>, p. ej. calc (2+3)*4" else Calculator.evaluateToText(args)
        })

        executor.register(CommandSpec("risk", "estado de límites y circuit breaker", acceptsArgs = false) { _ -> risk.status() })

        executor.register(CommandSpec("audit", "últimos 20 eventos de auditoría", acceptsArgs = false) { _ ->
            audit.recent(20)
                .joinToString("\n") { "${it.ts.take(19)} [${it.level}] ${it.tag}: ${it.message}" }
                .ifEmpty { "(sin eventos)" }
        })

        executor.register(CommandSpec(
            "audit_export", "exporta la auditoría a un JSON que tú eliges (requiere aprobación)",
            destructive = true, acceptsArgs = false
        ) { _ -> EXPORT_SIGNAL })

        executor.register(CommandSpec(
            "breaker_reset", "rearma el circuit breaker de riesgo (requiere aprobación)",
            destructive = true, acceptsArgs = false
        ) { _ ->
            risk.resetBreaker()
            "circuit breaker rearmado"
        })

        // ── MEMORIA ───────────────────────────────────────────────────
        executor.register(CommandSpec(
            "mem", "mem [add <texto> | show <id> | find <texto>]: memoria persistente local",
            logArgs = false
        ) { args -> memCommand(memory, args) })

        executor.register(CommandSpec(
            "mem_del", "mem_del <id>: borra una nota de la memoria (requiere aprobación)",
            destructive = true, validate = { a -> if (a.trim().toIntOrNull() == null) "uso: mem_del <id numérico>" else null }
        ) { args ->
            val id = args.trim().toInt()
            if (memory.remove(id)) "nota #$id borrada" else "no se borró: no existe #$id o no se pudo guardar"
        })

        executor.register(CommandSpec(
            "mem_prune", "mem_prune <n>: conserva solo las n notas más recientes (requiere aprobación)",
            destructive = true,
            validate = { a ->
                val n = a.trim().toIntOrNull()
                if (n == null || n < 0) "uso: mem_prune <n> con n entero ≥ 0" else null
            }
        ) { args ->
            val n = args.trim().toInt()
            val dropped = memory.prune(n)
            "podadas $dropped notas; quedan ${memory.size()}"
        })

        executor.register(CommandSpec(
            "mem_dedup", "elimina notas duplicadas exactas, conserva la más antigua (requiere aprobación)",
            destructive = true, acceptsArgs = false
        ) { _ ->
            val removed = memory.dedup()
            "duplicados eliminados: $removed; quedan ${memory.size()}"
        })

        executor.register(CommandSpec(
            "mem_export", "exporta la memoria a un JSON que tú eliges (requiere aprobación)",
            destructive = true, acceptsArgs = false
        ) { _ -> if (memory.size() == 0) "memoria vacía: nada que exportar" else MEM_EXPORT_SIGNAL })

        // ── FORENSIC ──────────────────────────────────────────────────
        executor.register(CommandSpec("forensic", "analiza la auditoría propia en busca de anomalías", acceptsArgs = false) { _ ->
            Forensics.render(Forensics.analyze(audit.recent(FORENSIC_WINDOW), audit.failedWrites))
        })

        // ── CRIPTO ────────────────────────────────────────────────────
        executor.register(CommandSpec(
            "crypto", "crypto hash <texto> | weak <texto> | pqc: SHA-256, auditoría de algoritmos débiles y guía post-cuántica",
            logArgs = false
        ) { args ->
            val i = args.indexOfFirst { it.isWhitespace() }
            val sub = (if (i < 0) args else args.substring(0, i)).trim().lowercase()
            val rest = if (i < 0) "" else args.substring(i + 1).trim()
            when (sub) {
                "pqc" -> CryptoAudit.pqcAdvisory()
                "hash" -> if (rest.isEmpty()) "uso: crypto hash <texto>" else {
                    val r = tools.invoke("hash", buildJsonObject { put("text", rest) }.toString())
                    if (r.ok) "SHA-256 ${r.output}" else "error: ${r.output}"
                }
                "weak" -> if (rest.isEmpty()) "uso: crypto weak <texto a auditar>" else CryptoAudit.render(CryptoAudit.scan(rest))
                else -> "uso: crypto hash <texto> | crypto weak <texto> | crypto pqc  (base64: tool b64)"
            }
        })

        executor.register(CommandSpec("plan", "plan <objetivo>: plan numerado vía núcleo (o heurístico LOCAL)") { args ->
            if (args.isBlank()) {
                "uso: plan <objetivo>"
            } else {
                val p = reasoning.plan(args)
                onPlan(p)
                reasoning.explain(p)
            }
        })

        executor.register(CommandSpec("defi", "${DefiCommand.USAGE} — SOLO dry-run") { args ->
            when (val parsed = DefiCommand.parse(args)) {
                is DefiCommand.Parsed.Invalid -> "defi: ${parsed.message}"
                is DefiCommand.Parsed.Ok -> {
                    val v = risk.evaluate(parsed.action, parsed.notionalUsd, parsed.slippagePct, parsed.chain)
                    if (v.allowed) {
                        "DeFi DRY_RUN: dentro de límites (simulación; no se firma ni se transmite nada)"
                    } else {
                        "DeFi BLOQUEADO: ${v.reasons.joinToString("; ")}"
                    }
                }
            }
        })
    }

    private const val FORENSIC_WINDOW = 5000

    private fun memCommand(memory: MemoryStore, args: String): String {
        val i = args.indexOfFirst { it.isWhitespace() }
        val sub = (if (i < 0) args else args.substring(0, i)).trim().lowercase()
        val rest = if (i < 0) "" else args.substring(i + 1).trim()
        val warn = memory.loadWarning?.let { "AVISO: $it\n" } ?: ""
        return warn + when (sub) {
            "", "list" -> {
                val latest = memory.all().takeLast(LIST_LIMIT)
                if (latest.isEmpty()) "(memoria vacía) · mem add <texto> para guardar una nota"
                else latest.joinToString("\n") { "  #${it.id} ${it.ts.take(10)} ${preview(it.text)}" } +
                    "\n${memory.size()}/${memory.maxEntries} notas" +
                    if (memory.size() > latest.size) " (se muestran las ${latest.size} más recientes)" else ""
            }
            "add" -> when (val r = memory.add(rest)) {
                is MemoryStore.AddResult.Added -> "guardada #${r.entry.id} (${memory.size()}/${memory.maxEntries})"
                is MemoryStore.AddResult.Refused -> "no guardada: ${r.reason}"
            }
            "show" -> {
                val id = rest.toIntOrNull()
                if (id == null) "uso: mem show <id>"
                else memory.get(id)?.let { "#${it.id} ${it.ts.take(19)}\n${it.text}" } ?: "no existe #$id"
            }
            "find" -> {
                if (rest.isEmpty()) "uso: mem find <texto>"
                else memory.all().filter { it.text.contains(rest, ignoreCase = true) }.takeLast(LIST_LIMIT)
                    .joinToString("\n") { "  #${it.id} ${it.ts.take(10)} ${preview(it.text)}" }
                    .ifEmpty { "sin coincidencias" }
            }
            else -> "uso: mem [list | add <texto> | show <id> | find <texto>]  ·  borrar/podar/exportar: mem_del, mem_prune, mem_dedup, mem_export"
        }
    }

    private fun preview(t: String, max: Int = 80): String {
        val one = t.replace(Regex("\\s+"), " ")
        return if (one.length <= max) one else one.take(max) + "…"
    }
}
