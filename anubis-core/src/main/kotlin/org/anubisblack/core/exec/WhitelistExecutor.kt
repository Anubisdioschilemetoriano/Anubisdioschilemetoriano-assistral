package org.anubisblack.core.exec

import org.anubisblack.core.audit.AuditTrail

/**
 * CAPA 2 · EJECUCIÓN. Solo comandos de lista blanca. Dry-run por defecto.
 * Cero alucinación de acciones: lo que no está en la lista blanca no existe.
 */
data class CommandSpec(
    val name: String,
    val description: String,
    val destructive: Boolean = false,
    val handler: suspend (args: String) -> String
)

class WhitelistExecutor(private val audit: AuditTrail) {

    private val commands = LinkedHashMap<String, CommandSpec>()

    fun register(spec: CommandSpec) { commands[spec.name] = spec }

    fun list(): List<CommandSpec> = commands.values.toList()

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
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return Result.Rejected("comando vacío")
        val parts = trimmed.split(" ", limit = 2)
        val name = parts[0].lowercase()
        val args = parts.getOrNull(1)?.trim() ?: ""
        val spec = commands[name]
            ?: return Result.Rejected("comando fuera de lista blanca: $name")

        if (dryRun) {
            audit.log("EXEC", "INFO", "DRY-RUN $name args='$args'")
            return Result.Ok("[DRY-RUN] ejecutaría: $name ${spec.description} con args='$args'")
        }
        if (spec.destructive && !approved) {
            audit.log("EXEC", "WARN", "HITL requerido para $name")
            return Result.NeedsApproval(name, args, "comando destructivo: ${spec.description}")
        }
        return try {
            val out = spec.handler(args)
            audit.log("EXEC", "INFO", "OK $name args='$args'")
            Result.Ok(out)
        } catch (e: Exception) {
            audit.log("EXEC", "ERROR", "FALLO $name: ${e.message}")
            Result.Rejected("fallo en $name: ${e.message}")
        }
    }
}
