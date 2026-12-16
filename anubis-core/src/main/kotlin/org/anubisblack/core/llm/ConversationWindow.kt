package org.anubisblack.core.llm

/**
 * Ventana deslizante del historial. Antes se reenviaba TODO el historial en cada turno: tras unas
 * decenas de mensajes se desbordaba el contexto del modelo (o se disparaba la factura del router).
 * Se conservan los mensajes `system` iniciales y los más recientes que quepan en los límites.
 */
object ConversationWindow {

    fun trim(
        history: List<ChatMessage>,
        maxMessages: Int = 24,
        maxChars: Int = 24_000
    ): List<ChatMessage> {
        val system = history.takeWhile { it.role == "system" }
        val rest = history.drop(system.size)

        val kept = ArrayList<ChatMessage>()
        var chars = 0
        for (m in rest.asReversed()) {
            if (kept.size >= maxMessages) break
            // siempre se conserva al menos el último mensaje, aunque por sí solo exceda maxChars
            if (kept.isNotEmpty() && chars + m.content.length > maxChars) break
            kept.add(m)
            chars += m.content.length
        }
        kept.reverse()
        // la conversación debe abrir con un turno del usuario
        while (kept.isNotEmpty() && kept.first().role != "user") kept.removeAt(0)
        return system + kept
    }
}
