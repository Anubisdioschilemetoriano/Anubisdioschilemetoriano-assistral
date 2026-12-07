package org.anubisblack.core.tools

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID

/** Herramientas nativas de arranque. El dueño registra más cuando quiera. */
object BuiltinTools {

    fun registerAll(registry: ToolRegistry) {
        registry.register(Tool(
            "calc", "calculadora aritmética segura (solo + - * / ( ) . dígitos)",
            mapOf("expression" to "string")
        ) { args ->
            val expr = args["expression"]?.jsonPrimitive?.contentOrNull ?: ""
            if (expr.isEmpty()) return@register ToolResult(false, "falta expression")
            if (!expr.all { it.isDigit() || it in "+-*/(). " }) {
                return@register ToolResult(false, "caracteres no permitidos")
            }
            ToolResult(true, "resultado: ${evalSimple(expr)}")
        })

        registry.register(Tool(
            "uuid", "genera un UUID v4", mapOf("count" to "integer")
        ) { args ->
            val n = (args["count"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 1).coerceIn(1, 20)
            ToolResult(true, (1..n).joinToString("\n") { UUID.randomUUID().toString() })
        })

        registry.register(Tool(
            "hash", "hash SHA-256 de un texto", mapOf("text" to "string")
        ) { args ->
            val text = args["text"]?.jsonPrimitive?.contentOrNull ?: ""
            val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
            ToolResult(true, digest.joinToString("") { "%02x".format(it) })
        })

        registry.register(Tool(
            "b64", "codifica/decodifica Base64", mapOf("mode" to "string", "text" to "string")
        ) { args ->
            val text = args["text"]?.jsonPrimitive?.contentOrNull ?: ""
            val mode = args["mode"]?.jsonPrimitive?.contentOrNull ?: "encode"
            if (mode == "decode") ToolResult(true, String(Base64.getDecoder().decode(text)))
            else ToolResult(true, Base64.getEncoder().encodeToString(text.toByteArray()))
        })
    }

    /** Evaluador aritmético recursivo descendente (sin reflexión, sin shell). */
    fun evalSimple(expr: String): String {
        var pos = 0
        fun parseExpr(): Double {
            var v = parseTerm()
            while (pos < expr.length) {
                when (expr[pos]) {
                    '+' -> { pos++; v += parseTerm() }
                    '-' -> { pos++; v -= parseTerm() }
                    else -> return v
                }
            }
            return v
        }
        fun parseTerm(): Double {
            var v = parseFactor()
            while (pos < expr.length) {
                when (expr[pos]) {
                    '*' -> { pos++; v *= parseFactor() }
                    '/' -> { pos++; v /= parseFactor() }
                    else -> return v
                }
            }
            return v
        }
        fun parseFactor(): Double {
            if (pos < expr.length && expr[pos] == '(') {
                pos++
                val v = parseExpr()
                if (pos < expr.length && expr[pos] == ')') pos++
                return v
            }
            val start = pos
            while (pos < expr.length && (expr[pos].isDigit() || expr[pos] == '.')) pos++
            return expr.substring(start, pos).toDoubleOrNull() ?: 0.0
        }
        val v = parseExpr()
        return if (v % 1.0 == 0.0) v.toLong().toString() else "%.6f".format(v)
    }
}
