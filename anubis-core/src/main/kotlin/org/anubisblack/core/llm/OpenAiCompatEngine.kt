package org.anubisblack.core.llm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * Núcleo compatible OpenAI: OpenRouter, Groq, Together, LM Studio (/v1),
 * o cualquier enrutador con base URL terminada en /v1.
 */
class OpenAiCompatEngine(
    private val baseUrl: String,
    private val apiKey: String,
    private val model: String,
    override val id: String = "OPENAI_COMPAT",
    override val displayName: String = "Router ($model)",
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .build()
) : LlmEngine {

    private val json = Json { ignoreUnknownKeys = true }

    private fun payload(messages: List<ChatMessage>, maxTokens: Int, temperature: Double, stream: Boolean): String {
        return buildJsonObject {
            put("model", model)
            put("stream", stream)
            put("max_tokens", maxTokens)
            put("temperature", temperature)
            put("messages", JsonArray(messages.map {
                buildJsonObject { put("role", it.role); put("content", it.content) }
            }))
        }.toString()
    }

    private fun request(url: String, body: String): Request.Builder =
        Request.Builder().url(url)
            .post(body.toRequestBody("application/json".toMediaType()))
            .header("Authorization", "Bearer $apiKey")
            .header("HTTP-Referer", "https://anubisblackomega.local")
            .header("X-Title", "ASSISTRAL")

    override suspend fun complete(messages: List<ChatMessage>, maxTokens: Int, temperature: Double): String =
        withContext(Dispatchers.IO) {
            val req = request(baseUrl.trimEnd('/') + "/chat/completions", payload(messages, maxTokens, temperature, false)).build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string() ?: ""
                if (!resp.isSuccessful) throw RuntimeException("Router HTTP ${resp.code}: $body")
                json.parseToJsonElement(body).jsonObject["choices"]?.jsonArray
                    ?.firstOrNull()?.jsonObject?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.content ?: ""
            }
        }

    override fun stream(messages: List<ChatMessage>, maxTokens: Int, temperature: Double): Flow<LlmChunk> =
        callbackFlow {
            val thread = Thread {
                var acc = StringBuilder()
                try {
                    val req = request(baseUrl.trimEnd('/') + "/chat/completions", payload(messages, maxTokens, temperature, true)).build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) { trySend(LlmChunk.Error("Router HTTP ${resp.code}")); return@Thread }
                        val src = resp.body?.source() ?: return@Thread
                        while (true) {
                            val line = src.readUtf8Line() ?: break
                            if (!line.startsWith("data:")) continue
                            val data = line.removePrefix("data:").trim()
                            if (data == "[DONE]") break
                            try {
                                val delta = json.parseToJsonElement(data).jsonObject["choices"]?.jsonArray
                                    ?.firstOrNull()?.jsonObject?.get("delta")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
                                if (!delta.isNullOrEmpty()) { acc.append(delta); trySend(LlmChunk.Token(delta)) }
                            } catch (_: Exception) { }
                        }
                    }
                    trySend(LlmChunk.Done(acc.toString()))
                } catch (e: Exception) {
                    trySend(LlmChunk.Error(e.message ?: "error router"))
                }
                close()
            }
            thread.isDaemon = true
            thread.start()
            awaitClose { }
        }

    override suspend fun listModels(): List<String> = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(baseUrl.trimEnd('/') + "/models")
            .header("Authorization", "Bearer $apiKey").build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use emptyList()
            val arr = json.parseToJsonElement(resp.body?.string() ?: "{}")
                .jsonObject["data"]?.jsonArray ?: return@use emptyList()
            arr.mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.contentOrNull }
        }
    }

    override suspend fun ping(): Boolean = withContext(Dispatchers.IO) {
        try {
            listModels().isNotEmpty()
        } catch (_: Exception) { false }
    }
}
