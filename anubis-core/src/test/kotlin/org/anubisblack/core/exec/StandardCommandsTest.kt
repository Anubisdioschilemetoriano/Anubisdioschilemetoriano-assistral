package org.anubisblack.core.exec

import kotlinx.coroutines.runBlocking
import org.anubisblack.core.audit.AuditTrail
import org.anubisblack.core.exec.WhitelistExecutor.Result
import org.anubisblack.core.llm.EngineRegistry
import org.anubisblack.core.reasoning.Plan
import org.anubisblack.core.reasoning.ReasoningEngine
import org.anubisblack.core.risk.RiskEngine
import org.anubisblack.core.risk.RiskLimits
import org.anubisblack.core.tools.BuiltinTools
import org.anubisblack.core.tools.ToolRegistry
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class StandardCommandsTest {
    private val file = File.createTempFile("audit", ".jsonl").also { it.deleteOnExit() }
    private val audit = AuditTrail(file)
    private val executor = WhitelistExecutor(audit)
    private val engines = EngineRegistry(audit)
    private val risk = RiskEngine(RiskLimits(500.0, 1000.0, 0.5, listOf("ethereum", "base", "arbitrum"), 2), audit)
    private val tools = ToolRegistry().also { BuiltinTools.registerAll(it) }
    private var lastPlan: Plan? = null

    init {
        StandardCommands.register(executor, engines, risk, tools, ReasoningEngine(engines, executor, audit), audit) { lastPlan = it }
    }

    private fun run(cmd: String, approved: Boolean = false) = runBlocking { executor.execute(cmd, approved = approved) }
    private fun out(cmd: String) = (run(cmd) as Result.Ok).output

    @Test fun todoLoQueAnunciaHelpEstaRegistrado() {
        val names = executor.list().map { it.name }.toSet()
        for (n in listOf("help", "estado", "tools", "tool", "calc", "risk", "audit", "audit_export", "breaker_reset", "plan", "defi")) {
            assertTrue(n in names, "falta $n")
        }
        val help = out("help")
        names.forEach { assertTrue(help.contains("  $it"), "help no menciona $it") }
    }

    @Test fun calcUsaLaCalculadoraCorrecta() {
        assertEquals("5", out("calc 2 + 3")); assertEquals("-6", out("calc 2*-3"))
        assertTrue(out("calc 1/0").contains("cero", ignoreCase = true) || out("calc 1/0").contains("división", ignoreCase = true))
        assertTrue(out("calc").startsWith("uso:"))
    }

    @Test fun toolInvocaHerramientasYReportaErrores() {
        assertEquals(64, out("tool hash {\"text\":\"a\"}").length)
        assertTrue(out("tool noexiste").startsWith("error:"))
        assertTrue(out("tool").startsWith("uso:"))
        assertTrue(out("tool calc {malformado").startsWith("error:"))
    }

    @Test fun defiEsSiempreDryRunYValidaArgumentos() {
        assertTrue(out("defi DRY_RUN 100 0.1 base").contains("DRY_RUN"))
        assertTrue(out("defi EXECUTE 100 0.1 base").contains("BLOQUEADO"))
        assertTrue(out("defi DRY_RUN 100 5 base").contains("slippage"))
        assertTrue(out("defi DRY_RUN 100").contains("4 argumentos"))
        assertTrue(out("defi DRY_RUN NaN 0.1 base").contains("inválido"))
        assertTrue(out("defi DRY_RUN 100 0.1 solana").contains("cadena no permitida"))
    }

    @Test fun planPublicaElPlanYUsaHeuristicoSinNucleo() {
        val text = out("plan revisar el sistema")
        assertNotNull(lastPlan); assertEquals("HEURISTIC", lastPlan!!.source)
        assertTrue(text.contains("revisar el sistema"))
        assertTrue(out("plan").startsWith("uso:"))
    }

    @Test fun comandosDestructivosExigenAprobacionYSeEjecutanTrasAprobar() {
        assertTrue(run("audit_export") is Result.NeedsApproval)
        assertTrue(run("breaker_reset") is Result.NeedsApproval)
        assertEquals(StandardCommands.EXPORT_SIGNAL, (run("audit_export", approved = true) as Result.Ok).output)
    }

    @Test fun breakerResetRealmenteRearmaElBreaker() {
        risk.registerLoss(); risk.registerLoss()
        assertTrue(risk.breakerOpen())
        assertTrue(out("defi DRY_RUN 100 0.1 base").contains("circuit breaker"))
        assertEquals("circuit breaker rearmado", (run("breaker_reset", approved = true) as Result.Ok).output)
        assertTrue(!risk.breakerOpen())
        assertTrue(out("defi DRY_RUN 100 0.1 base").contains("DRY_RUN: dentro"))
    }

    @Test fun auditMuestraEventosRecientesYEstadoNoFalla() {
        out("calc 1+1")
        assertTrue(out("audit").contains("EXEC"))
        assertTrue(out("estado").contains("LOCAL"))
        assertTrue(out("risk").startsWith("breaker="))
    }

    @Test fun lasPreguntasEnLenguajeNaturalNoDisparanComandosSinArgumentos() {
        assertTrue(!executor.isCommand("estado de mi pedido por favor"))
        assertTrue(!executor.isCommand("help me con esto"))
        assertTrue(!executor.isCommand("audit_export ahora"))
        assertTrue(executor.isCommand("estado")); assertTrue(executor.isCommand("  HELP  "))
        assertTrue(executor.isCommand("plan semana de trabajo")); assertTrue(executor.isCommand("calc 1+1"))
        assertTrue(!executor.isCommand("hola mundo")); assertTrue(!executor.isCommand(""))
    }

    @Test fun ejecutarUnComandoSinArgumentosConTextoSeRechazaYNoCorre() {
        val r = run("breaker_reset ya", approved = true)
        assertTrue(r is Result.Rejected, "resultado: $r")
        assertTrue(run("estado extra") is Result.Rejected)
    }
}
