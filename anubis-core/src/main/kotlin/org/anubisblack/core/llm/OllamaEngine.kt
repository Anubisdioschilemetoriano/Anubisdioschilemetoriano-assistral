package org.anubisblack.core.llm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

/** Núcleo Ollama: local (127.0.0.1) o LAN. Sin claves, sin nube. */
class OllamaEngine(
    baseUrl: String,
    private val model: String,
    private val client: OkHttpClient = defaultHttpClient(10)
) : LlmEngine {

    override val id = "OLLAMA_LOCAL"
    override val displayName = "Ollama ($model)"

    private val root = baseUrl.trim().trimEnd('/')

    /** Cliente con tope total corto para ping/listado: un servidor colgado ya no bloquea 300 s. */
    private val quick: OkHttpClient by lazy { client.newBuilder().callTimeout(8, TimeUnit.SECONDS).build() }

    private fun payload(messages: List<ChatMessage>, maxTokens: Int, temperature: Double, stream: Boolean): String =
        buildJsonObject {
            put("model", model)
            put("stream", stream)
            put("messages", JsonArray(messages.map {
                buildJsonObject { put("role", it.role); put("content", it.content) }
            }))
            put("options", buildJsonObject {
                put("num_predict", maxTokens)
                put("temperature", temperature)
            })
        }.toString()

    private fun chatRequest(body: String): Request =
        Request.Builder().url("$root/api/chat")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()

    override suspend fun complete(messages: List<ChatMessage>, maxTokens: Int, temperature: Double): String {
        val req = try {
            chatRequest(payload(messages, maxTokens, temperature, false))
        } catch (e: IllegalArgumentException) {
            throw LlmException("Ollama: URL inválida (${e.message})", e)
        }
        return client.newCall(req).awaitResponse().use { resp ->
            val body = withContext(Dispatchers.IO) { resp.body?.string().orEmpty() }
            if (!resp.isSuccessful) throw LlmException("Ollama HTTP ${resp.code}: ${body.take(300)}")
            OllamaParsers.parseComplete(body)
        }
    }

    override fun stream(messages: List<ChatMessage>, maxTokens: Int, temperature: Double): Flow<LlmChunk> {
        val req = try {
            chatRequest(payload(messages, maxTokens, temperature, true))
        } catch (e: IllegalArgumentException) {
            return flowOf(LlmChunk.Error("Ollama: URL inválida (${e.message})"))
        }
        return client.streamChunks(req, "Ollama") { OllamaParsers.parseLine(it) }
    }

    override suspend fun listModels(): List<String> {
        val req = try {
            Request.Builder().url("$root/api/tags").build()
        } catch (_: IllegalArgumentException) {
            return emptyList()
        }
        return quick.newCall(req).awaitResponse().use { resp ->
            if (!resp.isSuccessful) emptyList()
            else OllamaParsers.parseModels(withContext(Dispatchers.IO) { resp.body?.string().orEmpty() })
        }
    }

    override suspend fun ping(): Boolean = try {
        quick.newCall(Request.Builder().url("$root/api/tags").build()).awaitResponse().use { it.isSuccessful }
    } catch (c: CancellationException) {
        throw c
    } catch (_: Exception) {
        false
    }
}
