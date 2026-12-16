package org.anubisblack.core.reasoning

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.anubisblack.core.RecordingAudit
import org.anubisblack.core.exec.CommandSpec
import org.anubisblack.core.exec.WhitelistExecutor
import org.anubisblack.core.llm.ChatMessage
import org.anubisblack.core.llm.EngineRegistry
import org.anubisblack.core.llm.LlmChunk
import org.anubisblack.core.llm.LlmEngine
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlanParserTest {
    @Test fun planBienFormado() {
        val p = PlanParser.parse("PLAN revisar estado\n1. [BAJO] estado → verificación: salida no vacía\n2. [ALTO] defi dry_run 10 1 base → verificación: veredicto", "X")!!
        assertEquals("revisar estado", p.summary); assertEquals(2, p.steps.size)
        assertEquals(PlanStep(1, "BAJO", "estado", "salida no vacía"), p.steps[0]); assertEquals("ALTO", p.steps[1].risk)
    }
    @Test fun toleraMarkdownParentesisFlechaAsciiYMayusculas() {
        val p = PlanParser.parse("**PLAN** Mi plan\n1) [medio] `tools` -> VERIFICACION: lista\n2. [Bajo] help", "X")!!
        assertEquals("Mi plan", p.summary); assertEquals("MEDIO", p.steps[0].risk); assertEquals("tools", p.steps[0].action)
        assertEquals("lista", p.steps[0].verification); assertEquals("revisión manual", p.steps[1].verification)
    }
    @Test fun sinPasosDevuelveNullParaUsarElHeuristico() {
        assertNull(PlanParser.parse("Lo siento, no puedo planificar eso.", "X")); assertNull(PlanParser.parse("", "X"))
    }
    @Test fun sinLineaPlanUsaResumenPorDefecto() { assertEquals("plan", PlanParser.parse("1. [BAJO] a", "X")!!.summary) }
}

/** Núcleo falso: sin red. */
private class FakeEngine(
    override val id: String, private val alive: Boolean = true,
    private val reply: String = "", private val failWith: Throwable? = null
) : LlmEngine {
    var completeCalls = 0
    override val displayName = id
    override suspend fun complete(messages: List<ChatMessage>, maxTokens: Int, temperature: Double): String {
        completeCalls++; failWith?.let { throw it }; return reply
    }
    override fun stream(messages: List<ChatMessage>, maxTokens: Int, temperature: Double): Flow<LlmChunk> = flowOf(LlmChunk.Done(reply))
    override suspend fun listModels() = emptyList<String>()
    override suspend fun ping() = alive
}

class EngineRegistryTest {
    private val msgs = listOf(ChatMessage.user("hola"))

    @Test fun usaElActivoPrimero() = runBlocking {
        val r = EngineRegistry(); r.register(FakeEngine("A", reply = "ra")); r.register(FakeEngine("B", reply = "rb")); r.activeId = "B"
        val (e, text) = r.completeWithFallback(msgs, 10, 0.1)!!
        assertEquals("B", e.id); assertEquals("rb", text)
    }
    @Test fun caeAlSiguienteSiElActivoNoRespondeOFalla() = runBlocking {
        val audit = RecordingAudit(); val r = EngineRegistry(audit)
        r.register(FakeEngine("A", alive = false)); r.register(FakeEngine("B", failWith = IllegalStateException("x"))); r.register(FakeEngine("C", reply = "rc"))
        r.activeId = "A"
        assertEquals("C", r.completeWithFallback(msgs, 10, 0.1)!!.first.id)
        assertEquals(2, audit.entries.count { it.tag == "CORE" && it.level == "WARN" })
    }
    @Test fun sinNingunoDisponibleDevuelveNull() = runBlocking {
        val r = EngineRegistry(); assertNull(r.completeWithFallback(msgs, 10, 0.1))
        r.register(FakeEngine("A", alive = false)); assertNull(r.completeWithFallback(msgs, 10, 0.1))
    }
    @Test fun laCancelacionSePropagaYNoSeTrataComoFalloDelNucleo() {
        val r = EngineRegistry(); val b = FakeEngine("B", reply = "rb")
        r.register(FakeEngine("A", failWith = CancellationException("cancelado"))); r.register(b); r.activeId = "A"
        assertFailsWith<CancellationException> { runBlocking { r.completeWithFallback(msgs, 10, 0.1) } }
        assertEquals(0, b.completeCalls)
    }
    @Test fun clearActiveYActive() {
        val r = EngineRegistry(); r.register(FakeEngine("A")); r.activeId = "A"
        assertEquals("A", r.active()!!.id); r.clearActive(); assertNull(r.active())
    }
}

class ReasoningEngineTest {
    private fun setup(engine: LlmEngine?): ReasoningEngine {
        val reg = EngineRegistry(); engine?.let { reg.register(it); reg.activeId = it.id }
        val ex = WhitelistExecutor(RecordingAudit()).apply { register(CommandSpec("estado", "estado general") { "ok" }) }
        return ReasoningEngine(reg, ex, RecordingAudit())
    }
    @Test fun planDelModeloIgnorandoElBloqueThink() = runBlocking {
        val raw = "<think>pensando 1. [BAJO] esto NO es un paso</think>\nPLAN demo\n1. [BAJO] estado → verificación: ok"
        val p = setup(FakeEngine("M", reply = raw)).plan("revisar")
        assertEquals("M", p.source); assertEquals(1, p.steps.size); assertEquals("estado", p.steps[0].action)
    }
    @Test fun salidaIlegibleCaeAlPlanHeuristicoEnVezDeUnPlanVacio() = runBlocking {
        val p = setup(FakeEngine("M", reply = "no sé qué decir")).plan("revisar")
        assertEquals("HEURISTIC", p.source); assertTrue(p.steps.isNotEmpty())
    }
    @Test fun sinNucleoPlanHeuristico() = runBlocking {
        assertEquals("HEURISTIC", setup(null).plan("x").source)
    }
    @Test fun explainFormateaElPlan() {
        val text = setup(null).explain(Plan("resumen", listOf(PlanStep(1, "BAJO", "a", "v")), "SRC"))
        assertEquals("resumen [fuente: SRC]\n1. [BAJO] a → verificar: v", text)
    }
}
