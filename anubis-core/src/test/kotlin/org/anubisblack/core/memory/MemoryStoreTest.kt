package org.anubisblack.core.memory

import org.anubisblack.core.memory.MemoryStore.AddResult
import java.io.File
import java.nio.file.Files
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MemoryStoreTest {
    private val dir: File = Files.createTempDirectory("memtest").toFile().also { it.deleteOnExit() }
    private val file = File(dir, "memoria.json")
    private val clock = { Instant.parse("2026-12-18T12:00:00Z") }
    private fun store(max: Int = 500, chars: Int = 2000) = MemoryStore(file, max, chars, clock)

    @Test fun agregaConIdsCrecientesYSobreviveAlReinicio() {
        val m = store()
        assertTrue(m.add("primera") is AddResult.Added)
        assertTrue(m.add("  segunda  ") is AddResult.Added)
        assertEquals(listOf("primera", "segunda"), m.all().map { it.text })
        assertEquals(listOf(1, 2), m.all().map { it.id })
        assertEquals("2026-12-18T12:00:00Z", m.all()[0].ts)

        val again = store()
        assertEquals(listOf(1, 2), again.all().map { it.id })
        assertNull(again.loadWarning)
        val third = again.add("tercera") as AddResult.Added
        assertEquals(3, third.entry.id)
    }

    @Test fun losIdsNoSeReutilizanTrasBorrar() {
        val m = store()
        m.add("a"); m.add("b")
        assertTrue(m.remove(2))
        assertEquals(3, (m.add("c") as AddResult.Added).entry.id)
        assertTrue(m.remove(3))
        val reloaded = store()                       // tras reiniciar tampoco se reutiliza el 3
        assertEquals(4, (reloaded.add("d") as AddResult.Added).entry.id)
    }

    @Test fun rechazaVacioLargoYLlena() {
        val m = store(max = 2, chars = 5)
        assertTrue((m.add("   ") as AddResult.Refused).reason.contains("vacío"))
        assertTrue((m.add("123456") as AddResult.Refused).reason.contains("largo"))
        assertTrue(m.add("12345") is AddResult.Added)
        assertTrue(m.add("abc") is AddResult.Added)
        assertTrue((m.add("zzz") as AddResult.Refused).reason.contains("llena"))
        assertEquals(2, m.size())
    }

    @Test fun removeDevuelveFalsoSiNoExiste() {
        val m = store(); m.add("a")
        assertFalse(m.remove(99)); assertTrue(m.remove(1)); assertEquals(0, m.size())
        assertEquals(0, store().size())
    }

    @Test fun podaConservaLasMasRecientes() {
        val m = store(); repeat(5) { m.add("n$it") }
        assertEquals(0, m.prune(10))
        assertEquals(3, m.prune(2))
        assertEquals(listOf("n3", "n4"), m.all().map { it.text })
        assertEquals(2, m.prune(0)); assertEquals(0, m.size())
        assertEquals(0, store().size())
    }

    @Test fun dedupIgnoraMayusculasYEspaciosYConservaLaMasAntigua() {
        val m = store()
        m.add("Hola  mundo"); m.add("otra"); m.add("hola mundo"); m.add("  HOLA MUNDO ")
        assertEquals(2, m.dedup())
        assertEquals(listOf("Hola  mundo", "otra"), m.all().map { it.text })
        assertEquals(0, m.dedup())
    }

    @Test fun archivoCorruptoSeApartaYSeAvisa() {
        file.writeText("{esto no es json")
        val m = store()
        assertEquals(0, m.size())
        assertNotNull(m.loadWarning)
        assertTrue(File(dir, "memoria.json.corrupt").exists(), "el original debe conservarse para recuperarlo")
        assertFalse(file.exists())
        assertTrue(m.add("nueva") is AddResult.Added)
        assertEquals(1, store().size())
    }

    @Test fun archivoConEstructuraInvalidaTambienSeAparta() {
        file.writeText("""{"v":1,"entries":[{"id":1}]}""")
        val m = store()
        assertEquals(0, m.size()); assertNotNull(m.loadWarning)
    }

    @Test fun siGuardarFallaSeRevierteYNoSeMiente() {
        val blocker = File(dir, "es-un-archivo").also { it.writeText("x") }
        val m = MemoryStore(File(blocker, "mem.json"), 10, 100, clock)   // el "directorio" padre es un archivo
        val r = m.add("no debería quedar")
        assertTrue(r is AddResult.Refused && r.reason.contains("no se pudo guardar"), r.toString())
        assertEquals(0, m.size())
    }

    @Test fun exportJsonEsJsonValidoConLasNotas() {
        val m = store(); m.add("con \"comillas\" y\nsalto")
        val json = m.exportJson()
        val parsed = kotlinx.serialization.json.Json.parseToJsonElement(json)
        assertTrue(json.contains("entries") && parsed.toString().contains("comillas"))
        assertEquals("con \"comillas\" y\nsalto", store().all().single().text)
    }
}
