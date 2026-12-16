package org.anubisblack.core.llm

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/** Evento ya interpretado de una línea de streaming. Funciones puras: se prueban sin red. */
sealed interface StreamEvent {
    /** Línea sin contenido útil (keep-alive, comentario, JSON ajeno). */
    object Skip : StreamEvent

    data class Data(val text: String, val done: Boolean) : StreamEvent

    /** El servidor reportó un error dentro del propio stream. */
    data class Failure(val message: String) : StreamEvent
}

private fun parseObject(s: String): JsonObject? =
    try { Json.parseToJsonElement(s) as? JsonObject } catch (_: IllegalArgumentException) { null }

private fun errorText(el: JsonElement): String = when (el) {
    is JsonPrimitive -> el.contentOrNull ?: "error desconocido"
    is JsonObject -> (el["message"] as? JsonPrimitive)?.contentOrNull ?: el.toString().take(200)
    else -> el.toString().take(200)
}

private fun JsonElement?.primitiveText(): String? = (this as? JsonPrimitive)?.contentOrNull

/** Ollama: NDJSON, una línea JSON por fragmento. */
object OllamaParsers {

    fun parseLine(line: String): StreamEvent {
        if (line.isBlank()) return StreamEvent.Skip
        val obj = parseObject(line) ?: return StreamEvent.Skip
        obj["error"]?.let { return StreamEvent.Failure(errorText(it)) }
        val text = ((obj["message"] as? JsonObject)?.get("content")).primitiveText() ?: ""
        val done = (obj["done"] as? JsonPrimitive)?.booleanOrNull == true
        return if (text.isEmpty() && !done) StreamEvent.Skip else StreamEvent.Data(text, done)
    }

    fun parseComplete(body: String): String {
        val obj = parseObject(body) ?: throw LlmException("Ollama: la respuesta no es JSON")
        obj["error"]?.let { throw LlmException("Ollama: ${errorText(it)}") }
        return ((obj["message"] as? JsonObject)?.get("content")).primitiveText() ?: ""
    }

    fun parseModels(body: String): List<String> {
        val models = parseObject(body)?.get("models") as? JsonArray ?: return emptyList()
        return models.mapNotNull { ((it as? JsonObject)?.get("name")).primitiveText() }
    }
}

/** API compatible con OpenAI: SSE (`data: {...}` / `data: [DONE]`). */
object OpenAiParsers {

    fun parseLine(line: String): StreamEvent {
        if (!line.startsWith("data:")) return StreamEvent.Skip   // incluye comentarios ": keep-alive"
        val data = line.substring(5).trim()
        if (data.isEmpty()) return StreamEvent.Skip
        if (data == "[DONE]") return StreamEvent.Data("", true)
        val obj = parseObject(data) ?: return StreamEvent.Skip
        obj["error"]?.let { return StreamEvent.Failure(errorText(it)) }
        val choice = (obj["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
        val delta = (((choice?.get("delta")) as? JsonObject)?.get("content")).primitiveText() ?: ""
        return if (delta.isEmpty()) StreamEvent.Skip else StreamEvent.Data(delta, false)
    }

    fun parseComplete(body: String): String {
        val obj = parseObject(body) ?: throw LlmException("Router: la respuesta no es JSON")
        obj["error"]?.let { throw LlmException("Router: ${errorText(it)}") }
        val choice = (obj["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
        return (((choice?.get("message")) as? JsonObject)?.get("content")).primitiveText() ?: ""
    }

    fun parseModels(body: String): List<String> {
        val data = parseObject(body)?.get("data") as? JsonArray ?: return emptyList()
        return data.mapNotNull { ((it as? JsonObject)?.get("id")).primitiveText() }
    }
}
