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

/** Núcleo Ollama: local (127.0.0.1) o LAN. Sin claves, sin nube. */
class OllamaEngine(
    private val baseUrl: String,
    private val model: String,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .build()
) : LlmEngine {

    override val id = "OLLAMA_LOCAL"
    override val displayName = "Ollama ($model)"

    private val json = Json { ignoreUnknownKeys = true }

    private fun payload(messages: List<ChatMessage>, maxTokens: Int, temperature: Double, stream: Boolean): String {
        return buildJsonObject {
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
    }

    override suspend fun complete(messages: List<ChatMessage>, maxTokens: Int, temperature: Double): String =
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url(baseUrl.trimEnd('/') + "/api/chat")
                .post(payload(messages, maxTokens, temperature, false).toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string() ?: ""
                if (!resp.isSuccessful) throw RuntimeException("Ollama HTTP ${resp.code}: $body")
                json.parseToJsonElement(body).jsonObject["message"]?.jsonObject?.get("content")?.jsonPrimitive?.content ?: ""
            }
        }

    override fun stream(messages: List<ChatMessage>, maxTokens: Int, temperature: Double): Flow<LlmChunk> =
        callbackFlow {
            val thread = Thread {
                var acc = StringBuilder()
                try {
                    val req = Request.Builder()
                        .url(baseUrl.trimEnd('/') + "/api/chat")
                        .post(payload(messages, maxTokens, temperature, true).toRequestBody("application/json".toMediaType()))
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) { trySend(LlmChunk.Error("Ollama HTTP ${resp.code}")); return@Thread }
                        val src = resp.body?.source() ?: return@Thread
                        while (true) {
                            val line = src.readUtf8Line() ?: break
                            if (line.isBlank()) continue
                            val obj = json.parseToJsonElement(line).jsonObject
                            val msg = obj["message"]?.jsonObject?.get("content")?.jsonPrimitive?.content ?: ""
                            if (msg.isNotEmpty()) { acc.append(msg); trySend(LlmChunk.Token(msg)) }
                            if (obj["done"]?.jsonPrimitive?.booleanOrNull == true) break
                        }
                    }
                    trySend(LlmChunk.Done(acc.toString()))
                } catch (e: Exception) {
                    trySend(LlmChunk.Error(e.message ?: "error Ollama"))
                }
                close()
            }
            thread.isDaemon = true
            thread.start()
            awaitClose { }
        }

    override suspend fun listModels(): List<String> = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(baseUrl.trimEnd('/') + "/api/tags").build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use emptyList()
            val arr = json.parseToJsonElement(resp.body?.string() ?: "{}")
                .jsonObject["models"]?.jsonArray ?: return@use emptyList()
            arr.mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.contentOrNull }
        }
    }

    override suspend fun ping(): Boolean = withContext(Dispatchers.IO) {
        try {
            client.newCall(Request.Builder().url(baseUrl.trimEnd('/') + "/api/tags").build())
                .execute().use { it.isSuccessful }
        } catch (_: Exception) { false }
    }
}
