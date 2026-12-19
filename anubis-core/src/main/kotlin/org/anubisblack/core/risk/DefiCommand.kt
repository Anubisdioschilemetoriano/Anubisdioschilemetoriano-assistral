package org.anubisblack.core.risk

/**
 * Parser del comando `defi <ACCIÓN> <notionalUsd> <slippage%> <cadena>`.
 * Antes, los argumentos faltantes se rellenaban con 0 y salía "dentro de límites".
 * Ahora faltan o sobran argumentos = error explícito con el uso correcto.
 */
object DefiCommand {

    const val USAGE = "uso: defi <QUOTE|SIMULATE|DRY_RUN|EXECUTE> <notionalUsd> <slippage%> <cadena>"

    sealed interface Parsed {
        data class Ok(
            val action: DeFiAction,
            val notionalUsd: Double,
            val slippagePct: Double,
            val chain: String
        ) : Parsed

        data class Invalid(val message: String) : Parsed
    }

    fun parse(spec: String): Parsed {
        val p = spec.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (p.size != 4) return Parsed.Invalid("se esperaban 4 argumentos y llegaron ${p.size}. $USAGE")

        val wanted = p[0].uppercase().replace('-', '_')
        val action = DeFiAction.entries.firstOrNull { it.name == wanted }
            ?: return Parsed.Invalid("acción desconocida '${p[0]}'. $USAGE")

        val notional = p[1].toDoubleOrNull()?.takeIf { it.isFinite() }
            ?: return Parsed.Invalid("notional inválido '${p[1]}' (número finito)")
        val slippage = p[2].toDoubleOrNull()?.takeIf { it.isFinite() }
            ?: return Parsed.Invalid("slippage inválido '${p[2]}' (número finito)")

        return Parsed.Ok(action, notional, slippage, p[3].lowercase())
    }
}
