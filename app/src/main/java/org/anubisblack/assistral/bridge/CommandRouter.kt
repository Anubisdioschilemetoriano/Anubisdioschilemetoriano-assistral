package org.anubisblack.assistral.bridge

import org.anubisblack.assistral.AssistralApp
import org.anubisblack.core.audit.AuditTrail
import org.anubisblack.core.exec.WhitelistExecutor

/**
 * Registro de comandos de lista blanca en el arranque.
 * Todo lo que el agente puede ejecutar pasa por aquí. Lo demás no existe.
 */
object CommandRouter {

    fun registerDefaults(core: AssistralApp) {
        val e = core.executor

        e.register(WhitelistExecutor.CommandSpec("help", "lista comandos de lista blanca") { _ ->
            e.list().joinToString("\n") { "  ${it.name}: ${it.description}" }
        })

        e.register(WhitelistExecutor.CommandSpec("estado", "estado de núcleos y riesgo") { _ ->
            "núcleo activo: ${core.engines.active()?.displayName ?: "ninguno"}\n${core.risk.status()}"
        })

        e.register(WhitelistExecutor.CommandSpec("tools", "herramientas registradas") { _ ->
            core.tools.names().joinToString(", ")
        })

        e.register(WhitelistExecutor.CommandSpec("calc", "calculadora segura", destructive = false) { args ->
            val r = runCatching { org.anubisblack.core.tools.BuiltinTools.evalSimple(args) }
            r.getOrDefault("expresión inválida")
        })

        e.register(WhitelistExecutor.CommandSpec(
            "audit_export", "exporta auditoría JSON (SAF)", destructive = true
        ) { _ ->
            "EXPORT_READY"
        })
    }
}
