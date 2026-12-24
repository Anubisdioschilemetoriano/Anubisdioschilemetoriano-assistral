package org.anubisblack.core.exec

import kotlinx.coroutines.runBlocking
import org.anubisblack.core.audit.AuditTrail
import org.anubisblack.core.exec.WhitelistExecutor.Result
import org.anubisblack.core.llm.EngineRegistry
import org.anubisblack.core.memory.MemoryStore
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
    private val memFile = File.createTempFile("mem", ".json").also { it.delete(); it.deleteOnExit() }
    private val memory = MemoryStore(memFile)
    private var lastPlan: Plan? = null

    init {
        StandardCommands.register(executor, engines, risk, tools, ReasoningEngine(engines, executor, audit), audit, memory) { lastPlan = it }
    }

    private fun run(cmd: String, approved: Boolean = false) = runBlocking { executor.execute(cmd, approved = approved) }
    private fun out(cmd: String) = (run(cmd) as Result.Ok).output

    @Test fun todoLoQueAnunciaHelpEstaRegistrado() {
        val names = executor.list().map { it.name }.toSet()
        for (n in listOf("help", "estado", "tools", "tool", "calc", "risk", "audit", "audit_export", "breaker_reset", "plan", "defi",
            "mem", "mem_del", "mem_prune", "mem_dedup", "mem_export", "forensic", "crypto")) {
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

    // ── MEMORIA ───────────────────────────────────────────────────────

    @Test fun memGuardaListaMuestraYBusca() {
        assertTrue(out("mem").contains("memoria vacía"))
        assertTrue(out("mem add comprar café").startsWith("guardada #1"))
        assertTrue(out("mem add revisar el PR").startsWith("guardada #2"))
        val list = out("mem")
        assertTrue(list.contains("#1") && list.contains("#2") && list.contains("2/500"))
        assertTrue(out("mem show 2").contains("revisar el PR"))
        assertEquals("no existe #9", out("mem show 9"))
        assertTrue(out("mem find CAFÉ").contains("#1"))
        assertEquals("sin coincidencias", out("mem find zzz"))
        assertTrue(out("mem add").startsWith("no guardada"))
        assertTrue(out("mem raro").startsWith("uso:"))
    }

    @Test fun memBorrarPodarDedupYExportarExigenAprobacion() {
        out("mem add uno"); out("mem add dos"); out("mem add UNO"); out("mem add tres")
        for (c in listOf("mem_del 1", "mem_prune 2", "mem_dedup", "mem_export")) {
            assertTrue(run(c) is Result.NeedsApproval, "$c debe pedir HITL")
        }
        assertEquals(4, memory.size())   // nada se ejecutó sin aprobar
        assertEquals("duplicados eliminados: 1; quedan 3", (run("mem_dedup", approved = true) as Result.Ok).output)
        assertEquals("nota #1 borrada", (run("mem_del 1", approved = true) as Result.Ok).output)
        assertTrue((run("mem_del 1", approved = true) as Result.Ok).output.startsWith("no se borró"))
        assertEquals("podadas 1 notas; quedan 1", (run("mem_prune 1", approved = true) as Result.Ok).output)
        assertEquals(StandardCommands.MEM_EXPORT_SIGNAL, (run("mem_export", approved = true) as Result.Ok).output)
    }

    @Test fun memArgumentosInvalidosSeRechazanAntesDePedirAprobacion() {
        for (c in listOf("mem_del", "mem_del abc", "mem_prune", "mem_prune -1", "mem_prune x")) {
            val r = run(c)
            assertTrue(r is Result.Rejected, "$c → $r")
        }
        assertTrue(run("mem_dedup 3") is Result.Rejected)
    }

    @Test fun memExportarVaciaNoAbreSelector() {
        assertEquals("memoria vacía: nada que exportar", (run("mem_export", approved = true) as Result.Ok).output)
    }

    @Test fun elContenidoDeLaMemoriaYDelTextoCriptoNoSeVuelcaALaAuditoria() {
        out("mem add secreto-del-operador-123")
        out("crypto weak md5 de mi-clave-privada-456")
        val dump = audit.recent(100).joinToString("\n") { it.message }
        assertTrue(!dump.contains("secreto-del-operador-123"), "la nota no debe estar en la auditoría")
        assertTrue(!dump.contains("mi-clave-privada-456"), "el texto auditado no debe estar en la auditoría")
        assertTrue(dump.contains("OK mem args=<"))
    }

    // ── FORENSIC / CRIPTO ─────────────────────────────────────────────

    @Test fun forensicAnalizaLaAuditoriaRealYDeclaraSuAlcance() {
        audit.log("SYSTEM", "FATAL", "CRASH en main: java.lang.IllegalStateException: x")
        val text = out("forensic")
        assertTrue(text.contains("[ALERTA]") && text.contains("Cierres inesperados"), text)
        assertTrue(text.contains("no prueba integridad"))
    }

    @Test fun rechazosDelEjecutorQuedanAuditadosComoBlock() {
        run("rm -rf /")
        assertTrue(audit.recent(10).any { it.tag == "EXEC" && it.level == "BLOCK" && it.message.contains("fuera de lista blanca") })
    }

    @Test fun cryptoWeakPqcYUsoSonReales() {
        assertTrue(out("crypto weak usamos MD5 y RC4 con ECB").let { it.contains("MD5") && it.contains("RC4") && it.contains("ECB") })
        assertTrue(out("crypto weak AES-256-GCM con SHA-256").contains("sin algoritmos débiles"))
        assertTrue(out("crypto pqc").contains("ML-KEM"))
        assertEquals("SHA-256 ca978112ca1bbdcafac231b39a23dc4da786eff8147c4e72b9807785afee48bb", out("crypto hash a"))
        assertTrue(out("crypto hash \"comillas\" y {llaves}").startsWith("SHA-256 "))   // el texto se escapa como JSON
        assertTrue(out("crypto hash").startsWith("uso:"))
        assertTrue(out("crypto weak").startsWith("uso:"))
        assertTrue(out("crypto").startsWith("uso:"))
    }
}
