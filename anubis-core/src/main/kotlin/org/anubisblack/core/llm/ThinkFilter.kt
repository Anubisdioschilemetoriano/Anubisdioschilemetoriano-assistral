package org.anubisblack.core.llm

/**
 * Modelos de razonamiento (qwen3, deepseek-r1…) devuelven su cadena de pensamiento dentro de
 * `<think>…</think>`. El modelo por defecto del proyecto es qwen3: sin este filtro el pensamiento
 * se leía en voz alta, ensuciaba el terminal, engordaba el historial y rompía el parser de planes.
 */
object ThinkFilter {

    private const val OPEN = "<think>"
    private const val CLOSE = "</think>"
    private val BLOCK = Regex("<think>.*?</think>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))

    /** Texto visible: sin bloques de pensamiento, y sin el bloque abierto aún sin cerrar (stream en curso o truncado). */
    fun strip(text: String): String {
        var t = BLOCK.replace(text, "")
        val open = t.indexOf(OPEN, ignoreCase = true)
        if (open >= 0) t = t.substring(0, open)
        return t.trim()
    }

    /** true si el texto acumulado está en mitad de un bloque de pensamiento. */
    fun isThinking(text: String): Boolean {
        val open = text.lastIndexOf(OPEN, ignoreCase = true)
        if (open < 0) return false
        return text.indexOf(CLOSE, open, ignoreCase = true) < 0
    }
}
