package org.anubisblack.core.exec

import org.anubisblack.core.audit.AuditSink
import kotlin.coroutines.cancellation.CancellationException

/**
 * CAPA 2 · EJECUCIÓN. Solo comandos de lista blanca. Dry-run por defecto disponible.
 * Cero alucinación de acciones: lo que no está en la lista blanca no existe.
 */
data class CommandSpec(
    val name: String,
    val description: String,
    val destructive: Boolean = false,
    /** false = comando sin argumentos (`help`, `estado`…): con texto detrás NO es ese comando. */
    val acceptsArgs: Boolean = true,
    /** false = el registro de auditoría guarda solo la longitud de los argumentos (texto pegado, notas). */
    val logArgs: Boolean = true,
    /** Valida los argumentos ANTES de pedir aprobación o ejecutar: devuelve el motivo de rechazo o null. */
    val validate: (args: String) -> String? = { null },
    val handler: suspend (args: String) -> String
)

class WhitelistExecutor(private val audit: AuditSink) {

    private val commands = LinkedHashMap<String, CommandSpec>()

    fun register(spec: CommandSpec) {
        require(spec.name.isNotBlank() && spec.name.none { it.isWhitespace() }) {
            "nombre de comando inválido: '${spec.name}'"
        }
        commands[spec.name.lowercase()] = spec
    }

    fun list(): List<CommandSpec> = commands.values.toList()

    /**
     * true si [input] ES un comando: primera palabra registrada y, si el comando no admite argumentos,
     * sin texto detrás. Así "estado de mi pedido" (una pregunta al oráculo) no dispara `estado`.
     */
    fun isCommand(input: String): Boolean {
        val (name, args) = split(input) ?: return false
        val spec = commands[name] ?: return false
        return spec.acceptsArgs || args.isEmpty()
    }

    sealed interface Result {
        data class Ok(val output: String) : Result
        data class NeedsApproval(val command: String, val args: String, val reason: String) : Result
        data class Rejected(val reason: String) : Result
    }

    /**
     * dryRun=true devuelve el plan sin ejecutar. Los comandos destructivos
     * devuelven NeedsApproval para pasar por HITL antes de correr.
     */
    suspend fun execute(input: String, dryRun: Boolean = false, approved: Boolean = false): Result {
        if (input.length > MAX_INPUT) return reject("entrada demasiado larga (máx $MAX_INPUT)", "entrada de ${input.length} caracteres")
        val (name, args) = split(input) ?: return Result.Rejected("comando vacío")
        val spec = commands[name] ?: return reject("comando fuera de lista blanca: $name", "fuera de lista blanca: ${name.take(40)}")
        if (!spec.acceptsArgs && args.isNotEmpty()) return reject("$name no admite argumentos", "$name con argumentos no admitidos")
        spec.validate(args)?.let { return reject("$name: $it", "$name con argumentos inválidos") }
        val shown = if (spec.logArgs) "args='${args.take(MAX_LOGGED_ARGS)}'" else "args=<${args.length} caracteres>"

        if (dryRun) {
            audit.log("EXEC", "INFO", "DRY-RUN $name $shown")
            return Result.Ok("[DRY-RUN] ejecutaría: $name (${spec.description}) con ${if (spec.logArgs) "args='$args'" else "${args.length} caracteres de argumentos"}")
        }
        if (spec.destructive && !approved) {
            audit.log("EXEC", "WARN", "HITL requerido para $name")
            return Result.NeedsApproval(name, args, "comando destructivo: ${spec.description}")
        }
        return try {
            val out = spec.handler(args)
            audit.log("EXEC", "INFO", "OK $name $shown")
            Result.Ok(out)
        } catch (e: CancellationException) {
            throw e   // nunca tragarse la cancelación estructurada
        } catch (e: Exception) {
            audit.log("EXEC", "ERROR", "FALLO $name: ${e.message}")
            Result.Rejected("fallo en $name: ${e.message}")
        }
    }

    /** Un rechazo también es evidencia: queda en la auditoría como BLOCK (lo usa FORENSIC). */
    private fun reject(reason: String, auditMessage: String): Result.Rejected {
        audit.log("EXEC", "BLOCK", auditMessage)
        return Result.Rejected(reason)
    }

    private fun split(input: String): Pair<String, String>? {
        val t = input.trim()
        if (t.isEmpty()) return null
        val i = t.indexOfFirst { it.isWhitespace() }
        return if (i < 0) t.lowercase() to "" else t.substring(0, i).lowercase() to t.substring(i + 1).trim()
    }

    private companion object {
        const val MAX_INPUT = 2000
        const val MAX_LOGGED_ARGS = 200
    }
}
