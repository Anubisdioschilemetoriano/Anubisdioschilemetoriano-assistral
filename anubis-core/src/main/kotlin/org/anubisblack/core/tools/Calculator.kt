package org.anubisblack.core.tools

import java.util.Locale

/**
 * Calculadora aritmética segura: + - * / paréntesis, decimales, signo unario y espacios.
 * Descenso recursivo, sin reflexión ni shell. Errores explícitos en vez de resultados falsos:
 * división entre cero, paréntesis sin cerrar, basura al final, resultado no finito.
 */
object Calculator {

    sealed interface Outcome {
        data class Value(val value: Double) : Outcome
        data class Failure(val message: String) : Outcome
    }

    private const val MAX_LENGTH = 500
    private const val MAX_DEPTH = 64

    fun evaluate(expression: String): Outcome {
        if (expression.isBlank()) return Outcome.Failure("expresión vacía")
        if (expression.length > MAX_LENGTH) return Outcome.Failure("expresión demasiado larga (máx $MAX_LENGTH)")
        return try {
            Outcome.Value(Parser(expression).parse())
        } catch (e: CalcError) {
            Outcome.Failure(e.message ?: "expresión inválida")
        }
    }

    /** Texto listo para terminal: el número formateado o `error: <motivo>`. */
    fun evaluateToText(expression: String): String = when (val r = evaluate(expression)) {
        is Outcome.Value -> format(r.value)
        is Outcome.Failure -> "error: ${r.message}"
    }

    fun format(v: Double): String {
        val abs = Math.abs(v)
        if (v == Math.rint(v) && abs < 1e15) return v.toLong().toString()
        if (abs >= 1e15 || (v != 0.0 && abs < 1e-6)) return "%.6e".format(Locale.ROOT, v)
        return "%.6f".format(Locale.ROOT, v).trimEnd('0').trimEnd('.')
    }

    private class CalcError(message: String) : Exception(message)

    private class Parser(private val s: String) {
        private var pos = 0
        private var depth = 0

        fun parse(): Double {
            val v = expr()
            skipWs()
            if (pos < s.length) throw CalcError("carácter inesperado '${s[pos]}' en la posición $pos")
            if (v.isNaN() || v.isInfinite()) throw CalcError("resultado no finito")
            return v
        }

        private fun skipWs() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }

        private fun enter() {
            if (++depth > MAX_DEPTH) throw CalcError("anidación excesiva")
        }

        private fun expr(): Double {
            var v = term()
            while (true) {
                skipWs()
                if (pos >= s.length) return v
                when (s[pos]) {
                    '+' -> { pos++; v += term() }
                    '-' -> { pos++; v -= term() }
                    else -> return v
                }
            }
        }

        private fun term(): Double {
            var v = unary()
            while (true) {
                skipWs()
                if (pos >= s.length) return v
                when (s[pos]) {
                    '*' -> { pos++; v *= unary() }
                    '/' -> {
                        pos++
                        val d = unary()
                        if (d == 0.0) throw CalcError("división entre cero")
                        v /= d
                    }
                    else -> return v
                }
            }
        }

        private fun unary(): Double {
            skipWs()
            if (pos < s.length && (s[pos] == '+' || s[pos] == '-')) {
                val negative = s[pos] == '-'
                pos++
                enter()
                val v = unary()
                depth--
                return if (negative) -v else v
            }
            return primary()
        }

        private fun primary(): Double {
            skipWs()
            if (pos >= s.length) throw CalcError("expresión incompleta")
            if (s[pos] == '(') {
                pos++
                enter()
                val v = expr()
                skipWs()
                if (pos >= s.length || s[pos] != ')') throw CalcError("falta cerrar ')'")
                pos++
                depth--
                return v
            }
            val start = pos
            while (pos < s.length && (s[pos] in '0'..'9' || s[pos] == '.')) pos++
            if (start == pos) throw CalcError("se esperaba un número en la posición $pos")
            val text = s.substring(start, pos)
            return text.toDoubleOrNull() ?: throw CalcError("número inválido '$text'")
        }
    }
}
