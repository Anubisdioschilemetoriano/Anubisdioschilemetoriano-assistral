package org.anubisblack.core.exec

import kotlinx.coroutines.runBlocking
import org.anubisblack.core.RecordingAudit
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WhitelistExecutorTest {
    private val audit = RecordingAudit()
    private var calls = 0
    private fun executor() = WhitelistExecutor(audit).apply {
        register(CommandSpec("echo", "repite") { calls++; "eco:$it" })
        register(CommandSpec("wipe", "borra todo", destructive = true) { calls++; "borrado" })
        register(CommandSpec("boom", "falla") { throw IllegalStateException("kaboom") })
        register(CommandSpec("cancel", "cancela") { throw CancellationException("cancelado") })
    }

    @Test fun comandoFueraDeListaBlancaSeRechaza() = runBlocking {
        val r = executor().execute("rm -rf /")
        assertTrue(r is WhitelistExecutor.Result.Rejected && r.reason.contains("fuera de lista blanca"))
        assertEquals(0, calls)
    }
    @Test fun ejecutaComandoNormalYRegistraAuditoria() = runBlocking {
        val r = executor().execute("echo hola mundo")
        assertEquals(WhitelistExecutor.Result.Ok("eco:hola mundo"), r)
        assertTrue(audit.has("EXEC", "INFO"))
    }
    @Test fun nombreInsensibleAMayusculasYSeparadorTab() = runBlocking {
        assertEquals(WhitelistExecutor.Result.Ok("eco:x"), executor().execute("ECHO\tx"))
    }
    @Test fun dryRunNoEjecutaElHandler() = runBlocking {
        val r = executor().execute("echo hola", dryRun = true)
        assertTrue(r is WhitelistExecutor.Result.Ok && r.output.startsWith("[DRY-RUN]"))
        assertEquals(0, calls)
    }
    @Test fun destructivoSinAprobacionPideHitl() = runBlocking {
        val e = executor()
        val r = e.execute("wipe todo")
        assertTrue(r is WhitelistExecutor.Result.NeedsApproval && r.command == "wipe" && r.args == "todo")
        assertEquals(0, calls); assertTrue(audit.has("EXEC", "WARN"))
        assertEquals(WhitelistExecutor.Result.Ok("borrado"), e.execute("wipe todo", approved = true))
        assertEquals(1, calls)
    }
    @Test fun fallaDelHandlerSeConvierteEnRechazoAuditado() = runBlocking {
        val r = executor().execute("boom")
        assertTrue(r is WhitelistExecutor.Result.Rejected && r.reason.contains("kaboom"))
        assertTrue(audit.has("EXEC", "ERROR"))
    }
    @Test fun laCancelacionNoSeTraga() {
        assertFailsWith<CancellationException> { runBlocking { executor().execute("cancel") } }
    }
    @Test fun entradaVaciaOMuyLarga() = runBlocking {
        val e = executor()
        assertTrue(e.execute("   ") is WhitelistExecutor.Result.Rejected)
        assertTrue(e.execute("echo " + "x".repeat(3000)) is WhitelistExecutor.Result.Rejected)
    }
    @Test fun isCommandUsaLaMismaReglaQueExecute() {
        val e = executor()
        assertTrue(e.isCommand("echo hola")); assertTrue(e.isCommand("  ECHO ")); assertTrue(e.isCommand("echo\thola"))
        assertFalse(e.isCommand("echoes")); assertFalse(e.isCommand("hola echo")); assertFalse(e.isCommand(""))
    }
    @Test fun registroConNombreInvalidoFalla() {
        assertFailsWith<IllegalArgumentException> { WhitelistExecutor(audit).register(CommandSpec("dos palabras", "x") { "" }) }
        assertFailsWith<IllegalArgumentException> { WhitelistExecutor(audit).register(CommandSpec("", "x") { "" }) }
    }
}
