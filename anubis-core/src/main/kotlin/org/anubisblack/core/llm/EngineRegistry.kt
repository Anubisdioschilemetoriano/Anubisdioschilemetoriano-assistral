package org.anubisblack.core.llm

import kotlinx.coroutines.flow.Flow
import org.anubisblack.core.audit.AuditSink
import org.anubisblack.core.audit.NoopAuditSink
import kotlin.coroutines.cancellation.CancellationException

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

/** Error de un núcleo LLM con mensaje apto para mostrar al operador. */
class LlmException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Contrato de núcleo AnubisCore: cualquier motor (Ollama local, enrutador
 * OpenAI-compatible, motor embebido futuro) implementa esto y entra al registro.
 *
 * Contrato de [stream]: el Flow SIEMPRE termina. Emite Token* y luego Done, o bien un único
 * Error. Si el colector cancela, la llamada HTTP subyacente se cancela también.
 */
interface LlmEngine {
    val id: String
    val displayName: String
    suspend fun complete(messages: List<ChatMessage>, maxTokens: Int, temperature: Double): String
    fun stream(messages: List<ChatMessage>, maxTokens: Int, temperature: Double): Flow<LlmChunk>
    suspend fun listModels(): List<String>
    suspend fun ping(): Boolean
}

/** Registro multi-núcleo: registra, elige y hace fallback entre núcleos. Seguro entre hilos. */
class EngineRegistry(private val audit: AuditSink = NoopAuditSink) {
    private val lock = Any()
    private val engines = LinkedHashMap<String, LlmEngine>()

    @Volatile
    var activeId: String? = null

    fun register(engine: LlmEngine) {
        synchronized(lock) { engines[engine.id] = engine }
    }

    fun get(id: String): LlmEngine? = synchronized(lock) { engines[id] }

    fun active(): LlmEngine? = activeId?.let { id -> synchronized(lock) { engines[id] } }

    fun all(): List<LlmEngine> = synchronized(lock) { engines.values.toList() }

    /** Deja el registro sin núcleo activo (modo LOCAL: heurístico, sin red). */
    fun clearActive() { activeId = null }

    /** Fallback LOCAL: si el núcleo activo no responde, prueba los demás en orden. */
    suspend fun completeWithFallback(
        messages: List<ChatMessage>,
        maxTokens: Int,
        temperature: Double
    ): Pair<LlmEngine, String>? {
        val current = activeId
        val order = synchronized(lock) {
            listOfNotNull(current?.let { engines[it] }) + engines.values.filter { it.id != current }
        }
        for (e in order) {
            try {
                if (!e.ping()) {
                    audit.log("CORE", "WARN", "núcleo ${e.id} no responde al ping")
                    continue
                }
                return e to e.complete(messages, maxTokens, temperature)
            } catch (c: CancellationException) {
                throw c   // cancelar la corrutina no es "fallo del núcleo"
            } catch (ex: Exception) {
                audit.log("CORE", "WARN", "núcleo ${e.id} falló: ${ex.message?.take(160)}")
            }
        }
        return null
    }
}
