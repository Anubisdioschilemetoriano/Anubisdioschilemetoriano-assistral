package org.anubisblack.core.chat

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import org.anubisblack.core.audit.AuditSink
import org.anubisblack.core.llm.ChatMessage
import org.anubisblack.core.llm.ConversationWindow
import org.anubisblack.core.llm.EngineRegistry
import org.anubisblack.core.llm.LlmChunk
import org.anubisblack.core.llm.ThinkFilter

/**
 * Conversación con el oráculo (núcleo LLM activo). Toda la lógica que antes vivía dentro del
 * ViewModel y no se podía probar: ventana deslizante, filtro de `<think>`, rollback del mensaje
 * del usuario cuando el turno falla y cierre garantizado del flujo.
 *
 * Contrato de [send]: el Flow emite `Partial*` y termina con EXACTAMENTE uno de
 * `Final`, `Failed` o `NoEngine`. Si el colector cancela a mitad, el mensaje del usuario se
 * retira del historial (un turno sin respuesta no debe contaminar el contexto).
 * No admite dos `send` concurrentes: el llamador los serializa (el ViewModel usa un Mutex).
 */
class ChatSession(
    private val engines: EngineRegistry,
    private val audit: AuditSink,
    initialSystemPrompt: String,
    private val maxTokens: Int = 1024,
    private val temperature: Double = 0.6,
    private val maxStoredMessages: Int = 200
) {
    sealed interface Event {
        /** Texto visible acumulado hasta ahora (ya sin bloques de pensamiento). */
        data class Partial(val text: String) : Event
        data class Final(val text: String) : Event
        data class Failed(val message: String) : Event
        data object NoEngine : Event
    }

    private val lock = Any()
    private val history = ArrayList<ChatMessage>()

    /** Prompt de sistema vigente. Se cambia con [updateSystemPrompt]; cada turno usa el valor del momento. */
    @Volatile var systemPrompt: String = initialSystemPrompt
        private set

    /**
     * INTEGRAR → inyectar prompt de sistema. Rechaza vacío o excesivo; no toca el historial.
     * Devuelve null si se aplicó o el motivo del rechazo. El contenido NO se audita (solo su longitud).
     */
    fun updateSystemPrompt(text: String): String? {
        val clean = text.trim()
        if (clean.isEmpty()) return "el prompt de sistema no puede estar vacío"
        if (clean.length > MAX_SYSTEM_PROMPT) return "prompt demasiado largo (${clean.length} > $MAX_SYSTEM_PROMPT caracteres)"
        systemPrompt = clean
        audit.log("CHAT", "INFO", "prompt de sistema actualizado (${clean.length} caracteres)")
        return null
    }

    /** Historial completo tal como se almacena (system + turnos), para inspección y pruebas. */
    fun snapshot(): List<ChatMessage> = synchronized(lock) { listOf(ChatMessage.system(systemPrompt)) + history }

    fun reset() = synchronized(lock) { history.clear() }

    /** Acota la memoria: el historial almacenado nunca pasa de [maxStoredMessages]. Requiere `lock`. */
    private fun capStored() {
        while (history.size > maxStoredMessages) history.removeAt(0)
    }

    companion object {
        const val MAX_SYSTEM_PROMPT = 4000
    }

    fun send(userText: String): Flow<Event> = flow {
        val engine = engines.active()
        if (engine == null) {
            emit(Event.NoEngine)
            return@flow
        }

        val userMsg = ChatMessage.user(userText)
        val window = synchronized(lock) {
            history.add(userMsg)
            capStored()
            ConversationWindow.trim(listOf(ChatMessage.system(systemPrompt)) + history)
        }

        var committed = false
        try {
            val acc = StringBuilder()
            var terminal = false

            engine.stream(window, maxTokens, temperature)
                // Solo captura fallos de AGUAS ARRIBA (el motor). Las excepciones del colector y la
                // cancelación no pasan por aquí, así que no se viola la transparencia de excepciones.
                .catch { e ->
                    audit.log("CORE", "ERROR", "el núcleo ${engine.id} lanzó ${e::class.simpleName}: ${e.message?.take(160)}")
                    emit(LlmChunk.Error(e.message ?: e::class.simpleName ?: "fallo desconocido del núcleo"))
                }
                .collect { chunk ->
                    when (chunk) {
                        is LlmChunk.Token -> {
                            acc.append(chunk.text)
                            val visible = ThinkFilter.strip(acc.toString())
                            if (visible.isNotEmpty()) emit(Event.Partial(visible))
                        }
                        is LlmChunk.Done -> {
                            terminal = true
                            val finalText = ThinkFilter.strip(chunk.fullText)
                            if (finalText.isEmpty()) {
                                audit.log("CORE", "WARN", "respuesta vacía de ${engine.id}")
                                emit(Event.Failed("el núcleo devolvió una respuesta vacía"))
                            } else {
                                synchronized(lock) { history.add(ChatMessage.assistant(finalText)); capStored() }
                                committed = true
                                emit(Event.Final(finalText))
                            }
                        }
                        is LlmChunk.Error -> {
                            terminal = true
                            audit.log("CORE", "WARN", "error de ${engine.id}: ${chunk.message.take(160)}")
                            emit(Event.Failed(chunk.message))
                        }
                    }
                }

            if (!terminal) {
                audit.log("CORE", "WARN", "${engine.id} cerró el flujo sin Done ni Error")
                emit(Event.Failed("el núcleo cerró la conexión sin terminar la respuesta"))
            }
        } finally {
            if (!committed) synchronized(lock) {
                val i = history.indexOfLast { it === userMsg }
                if (i >= 0) history.removeAt(i)
            }
        }
    }
}
