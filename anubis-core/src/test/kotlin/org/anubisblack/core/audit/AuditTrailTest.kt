package org.anubisblack.core.audit

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AuditTrailTest {
    private fun tmp(): File = Files.createTempDirectory("anubis-audit").toFile().also { it.deleteOnExit() }
    private fun arr(json: String) = Json.parseToJsonElement(json) as JsonArray

    @Test fun registraYDevuelveEnOrden() {
        val t = AuditTrail(File(tmp(), "a.jsonl"))
        t.log("EXEC", "INFO", "uno"); t.log("RISK", "BLOCK", "dos")
        assertEquals(listOf("uno", "dos"), t.recent().map { it.message })
        assertEquals(listOf("dos"), t.recent(1).map { it.message })
        assertEquals(0, t.recent(0).size)
    }
    @Test fun cadaLineaDelArchivoEsJsonValidoYEscapaCaracteresPeligrosos() {
        val f = File(tmp(), "a.jsonl"); val t = AuditTrail(f, clock = { Instant.parse("2026-01-02T03:04:05Z") })
        val nasty = "comilla\" barra\\ salto\nlinea2 tab\t unicode ☥"
        t.log("EXEC", "WARN", nasty, mapOf("k\"ey" to "v\nal"))
        val line = f.readLines().single()
        val o = Json.parseToJsonElement(line) as JsonObject
        assertEquals(nasty, o["message"]!!.jsonPrimitive.content)
        assertEquals("2026-01-02T03:04:05Z", o["ts"]!!.jsonPrimitive.content)
        assertEquals("v\nal", (o["meta"] as JsonObject)["k\"ey"]!!.jsonPrimitive.content)
    }
    @Test fun exportEsUnArregloJsonValido() {
        val t = AuditTrail(File(tmp(), "a.jsonl"))
        assertEquals(0, arr(t.exportJson()).size)
        repeat(5) { t.log("EXEC", "INFO", "m$it") }
        assertEquals(5, arr(t.exportJson()).size)
    }
    @Test fun rotaAlSuperarElTamanioYElExportIncluyeAmbasGeneraciones() {
        val f = File(tmp(), "a.jsonl"); val t = AuditTrail(f, maxFileBytes = 300)
        repeat(40) { t.log("EXEC", "INFO", "evento número $it con relleno suficiente") }
        assertTrue(File(f.path + ".1").exists(), "debía existir la generación rotada")
        assertTrue(f.length() <= 300 + 200, "el archivo vigente no debe crecer sin límite")
        val exported = arr(t.exportJson()).size
        assertTrue(exported in 2..40, "export=$exported")
    }
    @Test fun lineaCorruptaSeOmiteEnElExport() {
        val f = File(tmp(), "a.jsonl"); val t = AuditTrail(f)
        t.log("EXEC", "INFO", "bueno")
        f.appendText("{esto no es json\n\n[1,2]\n")        // basura, línea vacía y JSON que no es objeto
        t.log("EXEC", "INFO", "bueno2")
        assertEquals(2, arr(t.exportJson()).size)
    }
    @Test fun seguroEntreHilos() {
        val t = AuditTrail(File(tmp(), "a.jsonl"), maxFileBytes = 50_000_000)
        val threads = List(8) { n -> Thread { repeat(200) { i -> t.log("T$n", "INFO", "m$i"); t.recent(50) } } }
        threads.forEach { it.start() }; threads.forEach { it.join() }
        assertEquals(1600, t.recent(5000).size)
        assertEquals(1600, arr(t.exportJson()).size)
        assertEquals(0, t.failedWrites)
    }
    @Test fun memoriaAcotada() {
        val t = AuditTrail(File(tmp(), "a.jsonl"), maxMemoryEvents = 10)
        repeat(50) { t.log("EXEC", "INFO", "m$it") }
        assertEquals(10, t.recent(1000).size); assertEquals("m49", t.recent(1).single().message)
    }
    @Test fun unFalloDeEscrituraNoTumbaAlLlamadorPeroSeCuenta() {
        val blocker = File(tmp(), "soy-un-archivo").also { it.writeText("x") }
        val t = AuditTrail(File(blocker, "a.jsonl"))          // el "directorio padre" es un archivo
        t.log("EXEC", "INFO", "no debe lanzar")
        assertTrue(t.failedWrites > 0); assertEquals(1, t.recent().size)
    }
}
