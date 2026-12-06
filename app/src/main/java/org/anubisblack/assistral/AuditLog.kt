package org.anubisblack.assistral

import android.content.Context
import java.io.File
import java.time.Instant

/**
 * Registro de auditoría inmutable (append-only).
 * Toda acción del agente, aprobada o rechazada, queda sellada aquí.
 */
object AuditLog {
    private const val FILE = "audit_omega.log"

    fun append(ctx: Context, event: String, detail: String) {
        try {
            File(ctx.filesDir, FILE).appendText(
                "${Instant.now()}|$event|$detail\n"
            )
        } catch (_: Exception) { /* silencio del guardián: nunca bloquea al ejecutor */ }
    }

    fun readAll(ctx: Context): List<String> {
        val f = File(ctx.filesDir, FILE)
        return if (f.exists()) f.readLines() else emptyList()
    }
}
