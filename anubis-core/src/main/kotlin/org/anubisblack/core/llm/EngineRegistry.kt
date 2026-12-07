package org.anubisblack.core.llm

import kotlinx.coroutines.flow.Flow

/** Mensaje de conversación estándar del AnubisCore. */
data class ChatMessage(val role: String, val content: String) {
    companion object {
        fun system(c: String) = ChatMessage("system", c)
        fun user(c: String) = ChatMessage("user", c)
        fun assistant(c: String) = ChatMessage("assistant", c)
    }
}

/** Fragmento de streaming. */
sealed interface LlmChunk {
    data class Token(val text: String) : LlmChunk
    data class Done(val fullText: String) : LlmChunk
    data class Error(val message: String) : LlmChunk
}

/**
 * Contrato de núcleo AnubisCore: cualquier motor (Ollama local, enrutador
 * OpenAI-compatible, motor embebido futuro) implementa esto y entra al registro.
 */
interface LlmEngine {
    val id: String
    val displayName: String
    suspend fun complete(messages: List<ChatMessage>, maxTokens: Int, temperature: Double): String
    fun stream(messages: List<ChatMessage>, maxTokens: Int, temperature: Double): Flow<LlmChunk>
    suspend fun listModels(): List<String>
    suspend fun ping(): Boolean
}

/** Registro multi-núcleo: registra, elige y hace fallback entre núcleos. */
class EngineRegistry {
    private val engines = LinkedHashMap<String, LlmEngine>()
    var activeId: String? = null

    fun register(engine: LlmEngine) { engines[engine.id] = engine }
    fun get(id: String): LlmEngine? = engines[id]
    fun active(): LlmEngine? = engines[activeId]
    fun all(): List<LlmEngine> = engines.values.toList()

    /** Fallback LOCAL: si el núcleo activo no responde, prueba los demás en orden. */
    suspend fun completeWithFallback(messages: List<ChatMessage>, maxTokens: Int, temperature: Double): Pair<LlmEngine, String>? {
        val order = listOfNotNull(active()) + engines.values.filter { it.id != activeId }
        for (e in order) {
            try {
                if (!e.ping()) continue
                return e to e.complete(messages, maxTokens, temperature)
            } catch (_: Exception) { }
        }
        return null
    }
}
