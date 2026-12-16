package org.anubisblack.core.llm

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StreamParsersTest {
    private fun data(e: StreamEvent) = e as StreamEvent.Data

    @Test fun ollamaToken() {
        val d = data(OllamaParsers.parseLine("""{"message":{"role":"assistant","content":"Hola"},"done":false}"""))
        assertEquals("Hola", d.text); assertFalse(d.done)
    }
    @Test fun ollamaFinal() {
        val d = data(OllamaParsers.parseLine("""{"message":{"content":""},"done":true,"total_duration":1}"""))
        assertEquals("", d.text); assertTrue(d.done)
    }
    @Test fun ollamaLineasSinUtilidadSeIgnoran() {
        for (l in listOf("", "   ", "no es json", "[1]", "\"x\"", """{"message":{"content":null}}""", """{"message":"texto"}""", "{}"))
            assertEquals(StreamEvent.Skip, OllamaParsers.parseLine(l), "línea: $l")
    }
    @Test fun ollamaErrorEnElStream() {
        assertEquals(StreamEvent.Failure("model 'x' not found"), OllamaParsers.parseLine("""{"error":"model 'x' not found"}"""))
    }
    @Test fun ollamaCompleteYModelos() {
        assertEquals("ok", OllamaParsers.parseComplete("""{"message":{"content":"ok"},"done":true}"""))
        assertFailsWith<LlmException> { OllamaParsers.parseComplete("""{"error":"boom"}""") }
        assertFailsWith<LlmException> { OllamaParsers.parseComplete("<html>") }
        assertEquals(listOf("qwen3:4b", "llama3"), OllamaParsers.parseModels("""{"models":[{"name":"qwen3:4b"},{"name":"llama3"},{"x":1}]}"""))
        assertEquals(emptyList(), OllamaParsers.parseModels("basura"))
    }
    @Test fun sseToken() {
        val d = data(OpenAiParsers.parseLine("""data: {"choices":[{"delta":{"content":"Hi"}}]}"""))
        assertEquals("Hi", d.text); assertFalse(d.done)
    }
    @Test fun sseDoneYSinEspacio() {
        assertTrue(data(OpenAiParsers.parseLine("data: [DONE]")).done)
        assertEquals("x", data(OpenAiParsers.parseLine("""data:{"choices":[{"delta":{"content":"x"}}]}""")).text)
    }
    @Test fun sseLineasSinUtilidadSeIgnoran() {
        for (l in listOf("", ": keep-alive", "event: ping", "data:", "data: no-json", """data: {"choices":[{"delta":{"role":"assistant"}}]}""", """data: {"choices":[]}"""))
            assertEquals(StreamEvent.Skip, OpenAiParsers.parseLine(l), "línea: $l")
    }
    @Test fun sseErrorEnElStream() {
        val f = OpenAiParsers.parseLine("""data: {"error":{"message":"rate limited","code":429}}""") as StreamEvent.Failure
        assertEquals("rate limited", f.message)
    }
    @Test fun sseCompleteYModelos() {
        assertEquals("ok", OpenAiParsers.parseComplete("""{"choices":[{"message":{"role":"assistant","content":"ok"}}]}"""))
        assertEquals("", OpenAiParsers.parseComplete("""{"choices":[]}"""))
        assertFailsWith<LlmException> { OpenAiParsers.parseComplete("""{"error":{"message":"no key"}}""") }
        assertEquals(listOf("a/b", "c"), OpenAiParsers.parseModels("""{"data":[{"id":"a/b"},{"id":"c"},{"foo":1}]}"""))
    }
}

class EndpointPolicyTest {
    private fun ok(u: String) = (EndpointPolicy.validate(u) as EndpointPolicy.Verdict.Ok).url
    private fun rejected(u: String) = (EndpointPolicy.validate(u) as EndpointPolicy.Verdict.Rejected).reason

    @Test fun httpSoloEnRedLocalOPrivada() {
        for (u in listOf(
            "http://127.0.0.1:11434", "http://localhost:11434", "http://192.168.1.50:11434", "http://10.0.2.2:11434",
            "http://172.16.0.5", "http://172.31.255.1", "http://100.64.1.2:1234", "http://169.254.10.1",
            "http://mi-pc.local:1234", "http://[::1]:11434", "http://[fd12:3456::1]:80"
        )) assertEquals(u, ok(u), u)
    }
    @Test fun httpHaciaHostsPublicosSeRechaza() {      // la API key viajaría en claro
        for (u in listOf(
            "http://openrouter.ai/api/v1", "http://8.8.8.8", "http://172.32.0.1", "http://172.15.0.1", "http://100.128.0.1",
            "http://2130706433", "http://0177.0.0.1", "http://[2001:db8::1]", "http://evil.com/.local"
        )) assertTrue(rejected(u).contains("https"), u)
    }
    @Test fun httpsSiempreSePermite() {
        assertEquals("https://openrouter.ai/api/v1", ok("https://openrouter.ai/api/v1/"))
        assertEquals("https://api.groq.com/openai/v1", ok("  https://api.groq.com/openai/v1  "))
    }
    @Test fun entradasInvalidas() {
        for (u in listOf("", "   ", "not a url", "localhost:11434", "ftp://host/x", "file:///etc/passwd", "http://", "https://user:pw@host.com", "//host"))
            rejected(u)
    }
}

class ThinkFilterTest {
    @Test fun quitaBloquesCerradosYAbiertos() {
        assertEquals("Hola", ThinkFilter.strip("<think>pienso\nmucho</think>\nHola"))
        assertEquals("AB", ThinkFilter.strip("A<think>x</think><THINK>y</THINK>B"))
        assertEquals("Respuesta", ThinkFilter.strip("Respuesta<think>sin cerrar por truncamiento"))
        assertEquals("", ThinkFilter.strip("<think>solo pensamiento"))
        assertEquals("texto normal", ThinkFilter.strip("  texto normal "))
    }
    @Test fun detectaPensamientoEnCurso() {
        assertTrue(ThinkFilter.isThinking("<think>aún pienso"))
        assertFalse(ThinkFilter.isThinking("<think>listo</think> y sigo"))
        assertTrue(ThinkFilter.isThinking("<think>a</think>texto<think>otra vez"))
        assertFalse(ThinkFilter.isThinking("sin etiquetas"))
    }
}

class ConversationWindowTest {
    private fun conv(n: Int) = (1..n).flatMap { listOf(ChatMessage.user("u$it"), ChatMessage.assistant("a$it")) }

    @Test fun conservaSystemYLosMasRecientes() {
        val h = listOf(ChatMessage.system("sys")) + conv(30)
        val w = ConversationWindow.trim(h, maxMessages = 6)
        assertEquals("sys", w.first().content); assertEquals(1 + 6, w.size)
        assertEquals("a30", w.last().content); assertEquals("user", w[1].role)
    }
    @Test fun siemprePrincipiaConUsuario() {
        val w = ConversationWindow.trim(conv(5), maxMessages = 3)   // cortaría en un "assistant": se descarta
        assertEquals("user", w.first().role); assertEquals("a5", w.last().content)
    }
    @Test fun respetaMaxCharsPeroNuncaDejaSinUltimoMensaje() {
        val h = listOf(ChatMessage.user("x".repeat(100)), ChatMessage.assistant("y".repeat(100)), ChatMessage.user("z".repeat(500)))
        assertEquals(listOf("z".repeat(500)), ConversationWindow.trim(h, maxChars = 50).map { it.content })
    }
    @Test fun casosVacios() {
        assertEquals(emptyList(), ConversationWindow.trim(emptyList()))
        assertEquals(listOf(ChatMessage.system("s")), ConversationWindow.trim(listOf(ChatMessage.system("s"))))
    }
}
