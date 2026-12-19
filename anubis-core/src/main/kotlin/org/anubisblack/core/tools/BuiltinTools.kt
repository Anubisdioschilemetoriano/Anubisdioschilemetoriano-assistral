package org.anubisblack.core.tools

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID

/** Herramientas nativas de arranque. El dueño registra más cuando quiera. */
object BuiltinTools {

    private const val MAX_TEXT = 100_000

    fun registerAll(registry: ToolRegistry) {
        registry.register(Tool(
            "calc", "calculadora aritmética segura (+ - * / paréntesis, decimales, signo unario)",
            mapOf("expression" to "string")
        ) { args -> calc(args) })

        registry.register(Tool(
            "uuid", "genera hasta 20 UUID v4", mapOf("count" to "integer")
        ) { args -> uuid(args) })

        registry.register(Tool(
            "hash", "hash SHA-256 de un texto", mapOf("text" to "string")
        ) { args -> hash(args) })

        registry.register(Tool(
            "b64", "codifica/decodifica Base64 (mode=encode|decode)", mapOf("mode" to "string", "text" to "string")
        ) { args -> b64(args) })
    }

    /** Lee un argumento como texto, sea string o número JSON. Null si falta o es null. */
    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private fun calc(args: JsonObject): ToolResult {
        val expr = args.text("expression") ?: ""
        if (expr.isBlank()) return ToolResult(false, "falta expression")
        return when (val r = Calculator.evaluate(expr)) {
            is Calculator.Outcome.Value -> ToolResult(true, "resultado: ${Calculator.format(r.value)}")
            is Calculator.Outcome.Failure -> ToolResult(false, r.message)
        }
    }

    private fun uuid(args: JsonObject): ToolResult {
        val n = (args.text("count")?.toIntOrNull() ?: 1).coerceIn(1, 20)
        return ToolResult(true, (1..n).joinToString("\n") { UUID.randomUUID().toString() })
    }

    private fun hash(args: JsonObject): ToolResult {
        val text = args.text("text") ?: ""
        if (text.length > MAX_TEXT) return ToolResult(false, "texto demasiado largo (máx $MAX_TEXT)")
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return ToolResult(true, digest.joinToString("") { "%02x".format(it) })
    }

    private fun b64(args: JsonObject): ToolResult {
        val text = args.text("text") ?: ""
        if (text.length > MAX_TEXT) return ToolResult(false, "texto demasiado largo (máx $MAX_TEXT)")
        return when (val mode = (args.text("mode") ?: "encode").lowercase()) {
            "encode" -> ToolResult(true, Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8)))
            "decode" -> try {
                ToolResult(true, String(Base64.getDecoder().decode(text.trim()), Charsets.UTF_8))
            } catch (_: IllegalArgumentException) {
                ToolResult(false, "base64 inválido")
            }
            else -> ToolResult(false, "mode debe ser 'encode' o 'decode' (llegó '$mode')")
        }
    }
}
