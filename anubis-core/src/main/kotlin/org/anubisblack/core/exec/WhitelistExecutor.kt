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
        if (input.length > MAX_INPUT) return Result.Rejected("entrada demasiado larga (máx $MAX_INPUT)")
        val (name, args) = split(input) ?: return Result.Rejected("comando vacío")
        val spec = commands[name] ?: return Result.Rejected("comando fuera de lista blanca: $name")
        if (!spec.acceptsArgs && args.isNotEmpty()) return Result.Rejected("$name no admite argumentos")

        if (dryRun) {
            audit.log("EXEC", "INFO", "DRY-RUN $name args='$args'")
            return Result.Ok("[DRY-RUN] ejecutaría: $name (${spec.description}) con args='$args'")
        }
        if (spec.destructive && !approved) {
            audit.log("EXEC", "WARN", "HITL requerido para $name")
            return Result.NeedsApproval(name, args, "comando destructivo: ${spec.description}")
        }
        return try {
            val out = spec.handler(args)
            audit.log("EXEC", "INFO", "OK $name args='$args'")
            Result.Ok(out)
        } catch (e: CancellationException) {
            throw e   // nunca tragarse la cancelación estructurada
        } catch (e: Exception) {
            audit.log("EXEC", "ERROR", "FALLO $name: ${e.message}")
            Result.Rejected("fallo en $name: ${e.message}")
        }
    }

    private fun split(input: String): Pair<String, String>? {
        val t = input.trim()
        if (t.isEmpty()) return null
        val i = t.indexOfFirst { it.isWhitespace() }
        return if (i < 0) t.lowercase() to "" else t.substring(0, i).lowercase() to t.substring(i + 1).trim()
    }

    private companion object {
        const val MAX_INPUT = 2000
    }
}
