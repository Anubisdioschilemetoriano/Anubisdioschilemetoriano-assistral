package org.anubisblack.core.tools

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ToolRegistryTest {
    private fun reg() = ToolRegistry().also { BuiltinTools.registerAll(it) }
    private fun call(name: String, args: String) = runBlocking { reg().invoke(name, args) }

    @Test fun herramientaInexistente() { assertFalse(call("nope", "{}").ok) }
    @Test fun jsonInvalidoYNoObjetoYaNoSeConvierteEnVacioEnSilencio() {
        assertTrue(call("calc", "{no json").output.contains("inválido"))
        assertTrue(call("calc", "[1,2]").output.contains("objeto JSON"))
    }
    @Test fun calcMapeaElBugDeEspacios() {
        assertEquals("resultado: 5", call("calc", """{"expression":"2 + 3"}""").output)
        assertFalse(call("calc", """{"expression":"1/0"}""").ok); assertFalse(call("calc", "{}").ok)
    }
    @Test fun hashSha256ConocidoYLimite() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", call("hash", """{"text":"abc"}""").output)
        assertFalse(call("hash", """{"text":"${"a".repeat(100_001)}"}""").ok)
    }
    @Test fun base64IdaYVueltaConUnicodeYEntradaInvalida() {
        val enc = call("b64", """{"mode":"encode","text":"hola ☥"}""").output
        assertEquals("hola ☥", call("b64", """{"mode":"decode","text":"$enc"}""").output)
        assertEquals("base64 inválido", call("b64", """{"mode":"decode","text":"@@@"}""").output)
        assertFalse(call("b64", """{"mode":"zip","text":"x"}""").ok)
    }
    @Test fun uuidRespetaCuentaYLimite() {
        assertEquals(1, call("uuid", "{}").output.lines().size)
        assertEquals(3, call("uuid", """{"count":3}""").output.lines().size)
        assertEquals(20, call("uuid", """{"count":999}""").output.lines().size)
        assertEquals(1, call("uuid", """{"count":"abc"}""").output.lines().size)
    }
    @Test fun excepcionesDeHerramientaSeConvierteEnError_PeroLaCancelacionPasa() {
        val r = ToolRegistry()
        r.register(Tool("boom", "x", emptyMap()) { throw IllegalStateException("fallo interno") })
        r.register(Tool("cancel", "x", emptyMap()) { throw CancellationException("c") })
        assertTrue(runBlocking { r.invoke("boom", "") }.output.contains("fallo interno"))
        assertFailsWith<CancellationException> { runBlocking { r.invoke("cancel", "") } }
    }
    @Test fun descriptoresSonJsonValidoConLasCuatroHerramientas() {
        val a = Json.parseToJsonElement(reg().descriptorsJson()) as JsonArray
        assertEquals(listOf("calc", "uuid", "hash", "b64"), a.map { (it as JsonObject)["name"]!!.jsonPrimitive.content })
    }
}
