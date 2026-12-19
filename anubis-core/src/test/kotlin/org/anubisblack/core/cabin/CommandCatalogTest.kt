package org.anubisblack.core.cabin

import org.anubisblack.core.audit.AuditTrail
import org.anubisblack.core.exec.StandardCommands
import org.anubisblack.core.exec.WhitelistExecutor
import org.anubisblack.core.llm.EngineRegistry
import org.anubisblack.core.memory.MemoryStore
import org.anubisblack.core.reasoning.ReasoningEngine
import org.anubisblack.core.risk.RiskEngine
import org.anubisblack.core.risk.RiskLimits
import org.anubisblack.core.tools.BuiltinTools
import org.anubisblack.core.tools.ToolRegistry
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Garantiza que ningún botón de la cabina promete un comando que no existe. */
class CommandCatalogTest {
    private val audit = AuditTrail(File.createTempFile("cat", ".jsonl").also { it.deleteOnExit() })
    private val executor = WhitelistExecutor(audit)
    private val specs: Map<String, org.anubisblack.core.exec.CommandSpec>

    init {
        val engines = EngineRegistry(audit)
        val tools = ToolRegistry().also { BuiltinTools.registerAll(it) }
        val risk = RiskEngine(RiskLimits(500.0, 1000.0, 0.5, listOf("base"), 2), audit)
        val mem = MemoryStore(File.createTempFile("cat", ".json").also { it.delete(); it.deleteOnExit() })
        StandardCommands.register(executor, engines, risk, tools, ReasoningEngine(engines, executor, audit), audit, mem)
        specs = executor.list().associateBy { it.name }
    }

    private val entries = CABIN_BUTTONS.flatMap { b -> b.entries.map { b to it } }
    private fun firstWord(s: String) = s.trim().substringBefore(' ').lowercase()

    @Test fun cadaRunApuntaAUnComandoRegistradoYRespetaSusArgumentos() {
        val runs = entries.mapNotNull { (_, e) -> (e.action as? CabinAction.Run)?.command }
        assertTrue(runs.isNotEmpty())
        for (cmd in runs) {
            val spec = specs[firstWord(cmd)] ?: error("Run('$cmd') no está registrado")
            assertTrue(executor.isCommand(cmd), "Run('$cmd') no se reconocería como comando")
            if (!spec.acceptsArgs) assertEquals(firstWord(cmd), cmd.trim(), "'$cmd' no admite argumentos")
        }
    }

    @Test fun losPrefillQueEmpiezanEnMinusculaSonComandosRegistrados() {
        // "Genera en Kotlin: " (mayúscula inicial) es texto para el oráculo, no un comando.
        val prefills = entries.mapNotNull { (_, e) -> (e.action as? CabinAction.Prefill)?.text }.filter { it.isNotBlank() }
        assertTrue(prefills.isNotEmpty())
        for (t in prefills.filter { it.first().isLowerCase() }) {
            assertTrue(firstWord(t) in specs, "Prefill('$t') no es un comando registrado")
            assertTrue(t.endsWith(" "), "Prefill('$t') debe terminar en espacio para escribir el argumento")
        }
    }

    @Test fun lasEntradasSinMotorDicenPorQueYlosBotonesInactivosNoTienenAcciones() {
        for ((b, e) in entries) {
            if (e.action == null) assertTrue(!e.hint.isNullOrBlank(), "${b.label} › ${e.label} está atenuada sin motivo")
            if (!b.live) assertTrue(e.action == null, "${b.label} está marcado inactivo pero '${e.label}' hace algo")
        }
        assertTrue(CABIN_BUTTONS.filter { it.live }.all { b -> b.entries.any { it.action != null } }, "un botón activo sin ninguna acción")
    }

    @Test fun losOchoBotonesDelSpecYLosDosFijosExistenEnOrden() {
        assertEquals(
            listOf("EJECUTAR", "MEMORIA", "CÓDIGO", "OSINT", "CRIPTO", "TOPOLOGÍA", "FORENSIC", "REPOSITORIO REA", "INTEGRAR", "CONEXIONES"),
            CABIN_BUTTONS.map { it.label }
        )
        assertEquals(CABIN_BUTTONS.size, CABIN_BUTTONS.map { it.label }.toSet().size)
    }

    @Test fun losComandosDestructivosDelMenuSiguenSiendoDestructivos() {
        for (c in listOf("mem_dedup", "mem_export", "audit_export", "mem_prune", "mem_del")) {
            assertTrue(specs.getValue(c).destructive, "$c debe exigir HITL")
        }
    }
}
