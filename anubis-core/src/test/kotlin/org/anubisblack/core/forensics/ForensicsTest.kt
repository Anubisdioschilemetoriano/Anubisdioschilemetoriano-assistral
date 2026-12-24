package org.anubisblack.core.forensics

import org.anubisblack.core.audit.AuditEvent
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ForensicsTest {
    private val t0 = Instant.parse("2026-12-18T10:00:00Z")
    private fun ev(sec: Long, tag: String, level: String, msg: String) =
        AuditEvent(t0.plusSeconds(sec).toString(), tag, level, msg)
    private fun titles(events: List<AuditEvent>, failed: Int = 0) = Forensics.analyze(events, failed).findings.map { it.title }

    @Test fun registroSanoNoGeneraHallazgos() {
        val events = (0L until 10L).map { ev(it * 60, "EXEC", "INFO", "OK calc") }
        val r = Forensics.analyze(events)
        assertEquals(emptyList(), r.findings)
        assertTrue(Forensics.render(r).contains("sin anomalías"))
    }

    @Test fun detectaCierresInesperadosConEvidencia() {
        val r = Forensics.analyze(listOf(ev(0, "SYSTEM", "INFO", "arranque"), ev(5, "SYSTEM", "FATAL", "CRASH en main: X")))
        val f = r.findings.single()
        assertEquals(Severity.ALERTA, f.severity); assertTrue(f.evidence.contains("CRASH en main"))
    }

    @Test fun detectaDenegacionesHitlRepetidasSoloDesdeTres() {
        val two = (0L..1L).map { ev(it, "HITL", "BLOCK", "audit_export → BLOQUEADO") }
        assertEquals(emptyList(), titles(two))
        val three = (0L..2L).map { ev(it, "HITL", "BLOCK", "audit_export → BLOQUEADO") }
        assertTrue("Denegaciones HITL repetidas" in titles(three))
    }

    @Test fun detectaErroresRepetidosYElTagDominante() {
        val events = listOf(ev(0, "CORE", "ERROR", "a"), ev(1, "CORE", "ERROR", "b"), ev(2, "CORE", "ERROR", "c"), ev(3, "EXEC", "ERROR", "d"))
        val f = Forensics.analyze(events).findings.first { it.title == "Errores repetidos" }
        assertTrue(f.evidence.contains("CORE (3)"), f.evidence)
    }

    @Test fun detectaNucleoInestable() {
        val events = (0L..2L).map { ev(it, "CORE", "WARN", "núcleo OLLAMA_LOCAL no responde al ping") }
        assertTrue("Núcleo LLM inestable" in titles(events))
    }

    @Test fun detectaRafagasPeroNoElRitmoNormal() {
        val burst = (0L until 25L).map { ev(it / 5, "EXEC", "INFO", "OK x") }          // 25 eventos en 5 s
        assertTrue("Ráfaga de eventos" in titles(burst))
        val slow = (0L until 25L).map { ev(it * 30, "EXEC", "INFO", "OK x") }          // 1 cada 30 s
        assertTrue("Ráfaga de eventos" !in titles(slow))
    }

    @Test fun detectaEventosFueraDeOrdenYFechasIlegibles() {
        val events = listOf(ev(100, "A", "INFO", "x"), ev(50, "A", "INFO", "y"), AuditEvent("no-es-fecha", "A", "INFO", "z"))
        val t = titles(events)
        assertTrue("Eventos fuera de orden temporal" in t); assertTrue("Marcas de tiempo ilegibles" in t)
    }

    @Test fun escriturasPerdidasSonAlertaYVanPrimero() {
        val events = (0L..2L).map { ev(it, "EXEC", "BLOCK", "fuera de lista blanca: x") }
        val r = Forensics.analyze(events, failedWrites = 4)
        assertEquals("El registro perdió eventos", r.findings.first().title)
        assertEquals(Severity.ALERTA, r.findings.first().severity)
        assertTrue(r.findings.any { it.title == "Bloqueos registrados" })
    }

    @Test fun elInformeDeclaraSuAlcanceYLaVentana() {
        val r = Forensics.analyze(listOf(ev(0, "A", "INFO", "x"), ev(60, "A", "INFO", "y")))
        val text = Forensics.render(r)
        assertTrue(text.startsWith("FORENSIC · 2 eventos")); assertTrue(text.contains("2026-12-18T10:00:00"))
        assertTrue(text.contains("no prueba integridad"))
    }

    @Test fun listaVaciaNoRompe() {
        val r = Forensics.analyze(emptyList())
        assertEquals(0, r.total); assertTrue(Forensics.render(r).contains("0 eventos"))
    }
}
