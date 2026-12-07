package org.anubisblack.core.tools

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Registro universal de herramientas: cualquier capacidad, en cualquier
 * lenguaje, se adapta a este contrato y queda disponible para el agente.
 * Descriptor JSON estándar (estilo schema OpenAI de funciones).
 */
data class ToolResult(val ok: Boolean, val output: String)

class Tool(
    val name: String,
    val description: String,
    /** Parámetros en formato JSON schema simplificado: {"param": "tipo"} */
    val params: Map<String, String>,
    /** Implementación: puede envolver JNI, HTTP, scripts, procesos nativos, lo que sea. */
    val fn: suspend (args: JsonObject) -> ToolResult
)

class ToolRegistry {

    private val json = Json { prettyPrint = true }
    private val tools = LinkedHashMap<String, Tool>()

    fun register(tool: Tool) { tools[tool.name] = tool }

    fun get(name: String) = tools[name]
    fun names() = tools.keys.toList()
    fun all() = tools.values.toList()

    suspend fun invoke(name: String, argsJson: String): ToolResult {
        val tool = tools[name] ?: return ToolResult(false, "herramienta inexistente: $name")
        val args: JsonObject = try {
            if (argsJson.isBlank()) buildJsonObject { }
            else json.parseToJsonElement(argsJson).let { it as? JsonObject ?: buildJsonObject { } }
        } catch (_: Exception) { buildJsonObject { } }
        return try { tool.fn(args) } catch (e: Exception) { ToolResult(false, "error: ${e.message}") }
    }

    /** Descriptores estilo function-calling para entregarle al LLM. */
    fun descriptorsJson(): String {
        val arr = tools.values.map { t ->
            buildJsonObject {
                put("name", t.name)
                put("description", t.description)
                put("parameters", buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {
                        t.params.forEach { (k, v) -> put(k, buildJsonObject { put("type", v) }) }
                    })
                })
            }.toString()
        }
        return "[" + arr.joinToString(",") + "]"
    }
}
