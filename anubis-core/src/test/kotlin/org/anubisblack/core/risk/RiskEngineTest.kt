package org.anubisblack.core.risk

import org.anubisblack.core.RecordingAudit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RiskEngineTest {
    private val audit = RecordingAudit()
    private fun engine() = RiskEngine(RiskLimits(500.0, 1000.0, 1.0, listOf("ethereum", "base"), 3), audit)

    @Test fun operacionValidaPasaEnDryRun() {
        val v = engine().evaluate(DeFiAction.DRY_RUN, 100.0, 0.5, "base")
        assertTrue(v.allowed); assertEquals("DRY_RUN", v.mode); assertTrue(v.reasons.isEmpty())
    }
    @Test fun nanYValoresNoFinitosSeRechazan() {      // bug original: NaN pasaba todas las comparaciones
        val e = engine()
        for (bad in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            val v = e.evaluate(DeFiAction.DRY_RUN, bad, 0.5, "base")
            assertFalse(v.allowed, "notional=$bad");  assertTrue(v.reasons.any { it.contains("notional inválido") })
        }
        assertFalse(e.evaluate(DeFiAction.DRY_RUN, 10.0, Double.NaN, "base").allowed)
    }
    @Test fun negativosYCeroSeRechazan() {            // bug original: notional negativo pasaba
        val e = engine()
        assertFalse(e.evaluate(DeFiAction.DRY_RUN, -100.0, 0.5, "base").allowed)
        assertFalse(e.evaluate(DeFiAction.DRY_RUN, 0.0, 0.5, "base").allowed)
        assertFalse(e.evaluate(DeFiAction.DRY_RUN, 10.0, -1.0, "base").allowed)
    }
    @Test fun executeNuncaPasa() {
        val v = engine().evaluate(DeFiAction.EXECUTE, 10.0, 0.1, "base")
        assertFalse(v.allowed); assertEquals("BLOCKED", v.mode); assertTrue(v.reasons.any { it.contains("EXECUTE") })
    }
    @Test fun cadenaSinImportarMayusculasNiEspacios() {
        val e = engine()
        assertTrue(e.evaluate(DeFiAction.QUOTE, 10.0, 0.1, "ETHEREUM").allowed)
        assertTrue(e.evaluate(DeFiAction.QUOTE, 10.0, 0.1, "  base ").allowed)
        assertFalse(e.evaluate(DeFiAction.QUOTE, 10.0, 0.1, "solana").allowed)
    }
    @Test fun limitesDeExposicionNotionalYSlippage() {
        val e = engine()
        val exp = e.evaluate(DeFiAction.QUOTE, 600.0, 0.5, "base")        // 600 < notionalMax 1000 pero > exposición 500
        assertFalse(exp.allowed); assertTrue(exp.reasons.any { it.contains("exposición") })
        val big = e.evaluate(DeFiAction.QUOTE, 5000.0, 0.5, "base")
        assertTrue(big.reasons.any { it.contains("máximo 1000") })
        val slip = e.evaluate(DeFiAction.QUOTE, 10.0, 3.0, "base")
        assertTrue(slip.reasons.any { it.contains("slippage") })
    }
    @Test fun circuitBreakerSeAbreYSeRearma() {
        val e = engine()
        e.registerLoss(); e.registerLoss()
        assertFalse(e.breakerOpen())
        e.registerWin(); e.registerLoss(); e.registerLoss()
        assertFalse(e.breakerOpen(), "registerWin debe reiniciar la racha")
        e.registerLoss()
        assertTrue(e.breakerOpen()); assertTrue(audit.has("RISK", "BLOCK"))
        assertFalse(e.evaluate(DeFiAction.QUOTE, 10.0, 0.1, "base").allowed)
        e.resetBreaker()
        assertFalse(e.breakerOpen()); assertTrue(e.evaluate(DeFiAction.QUOTE, 10.0, 0.1, "base").allowed)
    }
    @Test fun limitesInvalidosFallanAlConstruir() {
        assertFailsWith<IllegalArgumentException> { RiskLimits(Double.NaN, 1.0, 1.0, listOf("a"), 3) }
        assertFailsWith<IllegalArgumentException> { RiskLimits(1.0, -1.0, 1.0, listOf("a"), 3) }
        assertFailsWith<IllegalArgumentException> { RiskLimits(1.0, 1.0, 1.0, listOf("a"), 0) }
    }
    @Test fun todaEvaluacionQuedaAuditada() {
        val e = engine()
        e.evaluate(DeFiAction.QUOTE, 10.0, 0.1, "base"); e.evaluate(DeFiAction.EXECUTE, 10.0, 0.1, "base")
        assertTrue(audit.has("RISK", "INFO")); assertTrue(audit.has("RISK", "BLOCK"))
    }
}

class DefiCommandTest {
    private fun ok(s: String) = DefiCommand.parse(s) as DefiCommand.Parsed.Ok
    private fun bad(s: String) = (DefiCommand.parse(s) as DefiCommand.Parsed.Invalid).message

    @Test fun parseaComandoValido() {
        val p = ok("dry_run 100 0.5 BASE")
        assertEquals(DeFiAction.DRY_RUN, p.action); assertEquals(100.0, p.notionalUsd)
        assertEquals(0.5, p.slippagePct); assertEquals("base", p.chain)
    }
    @Test fun aceptaGuionYMinusculas() { assertEquals(DeFiAction.DRY_RUN, ok("dry-run 1 1 base").action) }
    @Test fun argumentosFaltantesYaNoSeRellenanConCero() {   // bug original: "defi" daba "dentro de límites"
        assertTrue(bad("").contains("4 argumentos")); assertTrue(bad("quote 100").contains("llegaron 2"))
        assertTrue(bad("quote 1 1 base extra").contains("llegaron 5"))
    }
    @Test fun valoresInvalidos() {
        assertTrue(bad("foo 1 1 base").contains("acción desconocida"))
        assertTrue(bad("quote NaN 1 base").contains("notional inválido"))
        assertTrue(bad("quote Infinity 1 base").contains("notional inválido"))
        assertTrue(bad("quote 1 abc base").contains("slippage inválido"))
    }
}

class RiskHeatmapTest {
    private fun ev(tag: String, level: String) = org.anubisblack.core.audit.AuditEvent("t", tag, level, "m")

    @Test fun sinEventosTodoEnNivelUno() {
        val g = RiskHeatmap.build(emptyList())
        assertEquals(3, g.size); assertTrue(g.all { it.size == 4 && it.all { c -> c == 1 } })
    }
    @Test fun ubicaIncidentesPorFilaYTramo() {
        val events = List(8) { ev("OTRO", "INFO") }.toMutableList()
        events[0] = ev("RISK", "BLOCK")      // primer tramo, fila RIESGO
        events[7] = ev("EXEC", "WARN")       // último tramo, fila EXEC
        val g = RiskHeatmap.build(events)
        assertEquals(3, g[1][0]); assertEquals(2, g[0][3]); assertEquals(1, g[0][0]); assertEquals(1, g[1][3])
    }
    @Test fun unSoloEventoNoDesbordaIndices() {
        val g = RiskHeatmap.build(listOf(ev("EXEC", "ERROR")))
        assertEquals(3, g[0][0])
    }
    @Test fun lasEtiquetasDesconocidasCaenEnSistema() {
        assertEquals(2, RiskHeatmap.build(listOf(ev("CORE", "WARN")))[2][0])
    }
}
