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

/**
 * Núcleo compatible OpenAI: OpenRouter, Groq, Together, LM Studio (/v1),
 * o cualquier enrutador con base URL terminada en /v1.
 */
class OpenAiCompatEngine(
    baseUrl: String,
    private val apiKey: String,
    private val model: String,
    override val id: String = "OPENAI_COMPAT",
    override val displayName: String = "Router ($model)",
    private val client: OkHttpClient = defaultHttpClient(15)
) : LlmEngine {

    private val root = baseUrl.trim().trimEnd('/')

    private val quick: OkHttpClient by lazy { client.newBuilder().callTimeout(8, TimeUnit.SECONDS).build() }

    private fun payload(messages: List<ChatMessage>, maxTokens: Int, temperature: Double, stream: Boolean): String =
        buildJsonObject {
            put("model", model)
            put("stream", stream)
            put("max_tokens", maxTokens)
            put("temperature", temperature)
            put("messages", JsonArray(messages.map {
                buildJsonObject { put("role", it.role); put("content", it.content) }
            }))
        }.toString()

    /** La cabecera Authorization solo se envía si hay clave (LM Studio local no la necesita). */
    private fun Request.Builder.withAuth(): Request.Builder =
        if (apiKey.isBlank()) this else header("Authorization", "Bearer $apiKey")

    private fun chatRequest(body: String): Request =
        Request.Builder().url("$root/chat/completions")
            .post(body.toRequestBody("application/json".toMediaType()))
            .withAuth()
            .header("HTTP-Referer", "https://anubisblackomega.local")
            .header("X-Title", "ASSISTRAL")
            .build()

    override suspend fun complete(messages: List<ChatMessage>, maxTokens: Int, temperature: Double): String {
        val req = try {
            chatRequest(payload(messages, maxTokens, temperature, false))
        } catch (e: IllegalArgumentException) {
            throw LlmException("Router: URL inválida (${e.message})", e)
        }
        return client.newCall(req).awaitResponse().use { resp ->
            val body = withContext(Dispatchers.IO) { resp.body?.string().orEmpty() }
            if (!resp.isSuccessful) throw LlmException("Router HTTP ${resp.code}: ${body.take(300)}")
            OpenAiParsers.parseComplete(body)
        }
    }

    override fun stream(messages: List<ChatMessage>, maxTokens: Int, temperature: Double): Flow<LlmChunk> {
        val req = try {
            chatRequest(payload(messages, maxTokens, temperature, true))
        } catch (e: IllegalArgumentException) {
            return flowOf(LlmChunk.Error("Router: URL inválida (${e.message})"))
        }
        return client.streamChunks(req, "Router") { OpenAiParsers.parseLine(it) }
    }

    override suspend fun listModels(): List<String> {
        val req = try {
            Request.Builder().url("$root/models").withAuth().build()
        } catch (_: IllegalArgumentException) {
            return emptyList()
        }
        return quick.newCall(req).awaitResponse().use { resp ->
            if (!resp.isSuccessful) emptyList()
            else OpenAiParsers.parseModels(withContext(Dispatchers.IO) { resp.body?.string().orEmpty() })
        }
    }

    override suspend fun ping(): Boolean = try {
        listModels().isNotEmpty()
    } catch (c: CancellationException) {
        throw c
    } catch (_: Exception) {
        false
    }
}
