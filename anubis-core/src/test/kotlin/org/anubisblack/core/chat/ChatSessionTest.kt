package org.anubisblack.core.chat

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.anubisblack.core.RecordingAudit
import org.anubisblack.core.chat.ChatSession.Event
import org.anubisblack.core.llm.ChatMessage
import org.anubisblack.core.llm.EngineRegistry
import org.anubisblack.core.llm.LlmChunk
import org.anubisblack.core.llm.LlmEngine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Núcleo falso: el guion de chunks lo decide cada prueba. Sin red. */
private class ScriptedEngine(private val script: (List<ChatMessage>) -> Flow<LlmChunk>) : LlmEngine {
    override val id = "FAKE"
    override val displayName = "Fake"
    val received = ArrayList<List<ChatMessage>>()
    override suspend fun complete(messages: List<ChatMessage>, maxTokens: Int, temperature: Double) = ""
    override fun stream(messages: List<ChatMessage>, maxTokens: Int, temperature: Double): Flow<LlmChunk> {
        received.add(messages)
        return script(messages)
    }
    override suspend fun listModels() = emptyList<String>()
    override suspend fun ping() = true
}

class ChatSessionTest {
    private val audit = RecordingAudit()
    private val registry = EngineRegistry(audit)

    private fun session(engine: ScriptedEngine?): ChatSession {
        if (engine != null) { registry.register(engine); registry.activeId = engine.id }
        return ChatSession(registry, audit, "SYS")
    }

    private fun tokens(vararg t: String, done: String = t.joinToString("")): Flow<LlmChunk> =
        flow { t.forEach { emit(LlmChunk.Token(it)) }; emit(LlmChunk.Done(done)) }

    @Test fun sinNucleoActivoEmiteNoEngineYNoTocaElHistorial() = runBlocking {
        val s = session(null)
        assertEquals(listOf<Event>(Event.NoEngine), s.send("hola").toList())
        assertEquals(1, s.snapshot().size) // solo el system
    }

    @Test fun streamingEmiteParcialesYUnFinalYGuardaElTurno() = runBlocking {
        val s = session(ScriptedEngine { tokens("Ho", "la ", "mundo") })
        val ev = s.send("saluda").toList()
        assertEquals(listOf(Event.Partial("Ho"), Event.Partial("Hola"), Event.Partial("Hola mundo"), Event.Final("Hola mundo")), ev)
        val h = s.snapshot()
        assertEquals(listOf("system", "user", "assistant"), h.map { it.role })
        assertEquals("Hola mundo", h.last().content)
    }

    @Test fun elPensamientoNuncaSeVeNiSeGuarda() = runBlocking {
        val s = session(ScriptedEngine { tokens("<think>", "razono...", "</think>", "Respuesta") })
        val ev = s.send("x").toList()
        // mientras piensa no hay Partial (texto visible vacío); luego solo la respuesta
        assertTrue(ev.filterIsInstance<Event.Partial>().all { !it.text.contains("think") && !it.text.contains("razono") })
        assertEquals(Event.Final("Respuesta"), ev.last())
        assertEquals("Respuesta", s.snapshot().last().content)
    }

    @Test fun errorDelNucleoEmiteFailedYRetiraElMensajeDelUsuario() = runBlocking {
        val s = session(ScriptedEngine { flowOf(LlmChunk.Error("HTTP 500")) })
        val ev = s.send("x").toList()
        assertEquals(listOf<Event>(Event.Failed("HTTP 500")), ev)
        assertEquals(1, s.snapshot().size)
        assertTrue(audit.has("CORE", "WARN"))
    }

    @Test fun respuestaVaciaSeTrataComoFallo() = runBlocking {
        val s = session(ScriptedEngine { flowOf(LlmChunk.Done("<think>solo pienso</think>")) })
        val ev = s.send("x").toList()
        assertTrue(ev.single() is Event.Failed)
        assertEquals(1, s.snapshot().size)
    }

    @Test fun flujoQueTerminaSinDoneNiErrorEsFallo() = runBlocking {
        val s = session(ScriptedEngine { flow { emit(LlmChunk.Token("a")) } })
        val ev = s.send("x").toList()
        assertTrue(ev.last() is Event.Failed)
        assertEquals(1, s.snapshot().size)
    }

    @Test fun excepcionDelMotorSeConvierteEnFailedSinReventarElColector() = runBlocking {
        val s = session(ScriptedEngine { flow { emit(LlmChunk.Token("a")); throw IllegalStateException("boom") } })
        val ev = s.send("x").toList()
        assertEquals(Event.Failed("boom"), ev.last())
        assertTrue(audit.has("CORE", "ERROR"))
        assertEquals(1, s.snapshot().size)
    }

    @Test fun cancelarAMitadRetiraElMensajeDelUsuario() = runBlocking {
        val s = session(ScriptedEngine { flow { emit(LlmChunk.Token("a")); awaitCancellation() } })
        val first = s.send("x").first()   // first() cancela el flujo tras el primer evento
        assertEquals(Event.Partial("a"), first)
        assertEquals(1, s.snapshot().size)
    }

    @Test fun elSegundoTurnoLlevaElContextoDelPrimero() = runBlocking {
        val engine = ScriptedEngine { tokens("r") }
        val s = session(engine)
        s.send("uno").toList(); s.send("dos").toList()
        val second = engine.received[1]
        assertEquals(listOf("system", "user", "assistant", "user"), second.map { it.role })
        assertEquals("uno", second[1].content); assertEquals("dos", second.last().content)
    }

    @Test fun laVentanaLimitaLoQueSeEnviaYElAlmacenTambien() = runBlocking {
        val engine = ScriptedEngine { tokens("ok") }
        val s = ChatSession(registry.also { it.register(engine); it.activeId = engine.id }, audit, "SYS", maxStoredMessages = 10)
        repeat(30) { s.send("m$it").toList() }
        assertTrue(engine.received.last().size <= 25, "enviado: ${engine.received.last().size}")
        assertTrue(s.snapshot().size <= 11, "almacenado: ${s.snapshot().size}")
        assertEquals("m29", engine.received.last().last().content)
    }

    @Test fun resetVaciaElHistorialPeroConservaElSystem() = runBlocking {
        val s = session(ScriptedEngine { tokens("r") })
        s.send("x").toList(); s.reset()
        assertEquals(listOf("system"), s.snapshot().map { it.role })
    }

    @Test fun updateSystemPromptCambiaElPromptDeLosSiguientesTurnosSinTocarElHistorial() = runBlocking {
        val engine = ScriptedEngine { tokens("ok") }
        val s = session(engine)
        s.send("uno").toList()
        assertEquals(null, s.updateSystemPrompt("  Eres un auditor estricto.  "))
        assertEquals("Eres un auditor estricto.", s.systemPrompt)
        s.send("dos").toList()
        assertEquals("SYS", engine.received[0].first().content)
        assertEquals("Eres un auditor estricto.", engine.received[1].first().content)
        assertEquals(listOf("system", "user", "assistant", "user", "assistant"), s.snapshot().map { it.role })
        assertTrue(audit.entries.any { it.tag == "CHAT" && it.message.contains("25 caracteres") })
        assertTrue(audit.entries.none { it.message.contains("auditor estricto") })   // el contenido no se audita
    }

    @Test fun updateSystemPromptRechazaVacioYExcesivoYConservaElAnterior() {
        val s = session(null)
        assertTrue(s.updateSystemPrompt("   ")!!.contains("vacío"))
        assertTrue(s.updateSystemPrompt("x".repeat(ChatSession.MAX_SYSTEM_PROMPT + 1))!!.contains("demasiado largo"))
        assertEquals("SYS", s.systemPrompt)
        assertEquals(null, s.updateSystemPrompt("x".repeat(ChatSession.MAX_SYSTEM_PROMPT)))
    }
}
