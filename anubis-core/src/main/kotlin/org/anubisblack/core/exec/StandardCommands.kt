package org.anubisblack.core.exec

import org.anubisblack.core.audit.AuditTrail
import org.anubisblack.core.llm.EngineRegistry
import org.anubisblack.core.reasoning.Plan
import org.anubisblack.core.reasoning.ReasoningEngine
import org.anubisblack.core.risk.DefiCommand
import org.anubisblack.core.risk.RiskEngine
import org.anubisblack.core.tools.Calculator
import org.anubisblack.core.tools.ToolRegistry

/**
 * Lista blanca estándar de la cabina. Vive en el núcleo JVM (no en la app Android) para poder
 * probarse sin dispositivo. Antes `help` anunciaba `risk`, `breaker_reset`, `plan`, `defi` y
 * `audit` que NO estaban registrados: la cabina prometía comandos que no existían.
 *
 * Comandos destructivos (`audit_export`, `breaker_reset`) devuelven NeedsApproval y exigen HITL.
 * DeFi es SIEMPRE dry-run: aquí no existe ninguna ruta que firme o transmita nada.
 */
object StandardCommands {

    /** Salida de `audit_export`: la UI lo interpreta como "abre el selector de archivo". */
    const val EXPORT_SIGNAL = "EXPORT_READY"

    fun register(
        executor: WhitelistExecutor,
        engines: EngineRegistry,
        risk: RiskEngine,
        tools: ToolRegistry,
        reasoning: ReasoningEngine,
        audit: AuditTrail,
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
}
