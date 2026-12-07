package org.anubisblack.assistral.vm

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.anubisblack.assistral.AssistralApp
import org.anubisblack.core.hitl.HitlMode
import org.anubisblack.core.llm.ChatMessage
import org.anubisblack.core.llm.LlmChunk
import org.anubisblack.core.llm.OllamaEngine
import org.anubisblack.core.llm.OpenAiCompatEngine
import org.anubisblack.core.reasoning.PromptVault
import org.anubisblack.core.reasoning.Plan
import org.anubisblack.core.risk.DeFiAction
import org.anubisblack.core.exec.WhitelistExecutor

/** Fila de log para el panel Logs. */
data class LogRow(val ts: String, val sev: String, val tag: String, val msg: String)

data class PendingHitl(val action: String, val reason: String)

/** Estado vivo de la cabina multi-panel. */
data class CabinUiState(
    val terminal: List<String> = listOf("ASSISTRAL v2.0.0-OMEGA-SUPERIOR · escribe help"),
    val logs: List<LogRow> = emptyList(),
    val logCount: Int = 0,
    val planSteps: Int = 0,
    val engineLabel: String = "LOCAL",
    val breakerOpen: Boolean = false,
    val voiceOn: Boolean = true,
    val listening: Boolean = false,
    val heatmap: List<List<Int>> = List(3) { listOf(1, 1, 1, 1) },
    val endpoint: String = "",
    val model: String = "",
    val hitlMode: HitlMode = HitlMode.CONFIRM,
    val pendingHitl: PendingHitl? = null
)

/**
 * Centro nervioso de la cabina: enruta comandos, chat del oráculo, voz,
 * HITL y ajustes del AnubisCore. Nada de estado fantasma: todo refleja el core.
 */
class CabinViewModel(app: Application) : AndroidViewModel(app) {

    private val core = app as AssistralApp
    private val prefs = app.getSharedPreferences("assistral_prefs", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(CabinUiState())
    val state: StateFlow<CabinUiState> = _state.asStateFlow()

    /** Evento one-shot: la UI lanza el intent de STT. */
    val voiceEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Evento one-shot: la UI lanza el SAF para exportar auditoría. */
    val exportEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private val history = mutableListOf<ChatMessage>(ChatMessage.system(PromptVault.GUARDIAN))

    init {
        val type = prefs.getString("engineType", "local") ?: "local"
        val url = prefs.getString("endpoint", "") ?: ""
        val key = prefs.getString("apiKey", "") ?: ""
        val model = prefs.getString("model", "") ?: ""
        _state.value = _state.value.copy(
            hitlMode = HitlMode.valueOf(prefs.getString("hitl", "CONFIRM") ?: "CONFIRM"),
            voiceOn = prefs.getBoolean("voice", true),
            endpoint = url,
            model = model
        )
        if (type != "local" && url.isNotBlank() && model.isNotBlank()) {
            activate(type, url, key, model, announce = false)
        }
        refreshStatus()
        log("comandos: help · estado · risk · tools · calc <expr> · plan <objetivo> · defi <acción> · audit · audit_export")
    }

    // ── terminal ──────────────────────────────────────────────────────

    fun log(line: String) {
        _state.value = _state.value.copy(
            terminal = (_state.value.terminal + line).takeLast(400)
        )
    }

    fun submit(raw: String) {
        val input = raw.trim()
        if (input.isEmpty()) return
        log("operador▸ $input")
        viewModelScope.launch { route(input) }
    }

    private suspend fun route(input: String) {
        val lower = input.lowercase()
        val whitelisted = core.executor.list().any { lower == it.name || lower.startsWith(it.name + " ") }
        when {
            lower.startsWith("plan ") -> plan(input.removePrefix("plan ").trim())
            lower.startsWith("defi ") -> defiDryRun(input.removePrefix("defi ").trim())
            lower == "audit" -> log(core.audit.recent(20).joinToString("\n") { "${it.ts.take(19)} [${it.level}] ${it.tag}: ${it.message}" })
            lower == "audit_export" -> { log("SAF: elige destino del JSON de auditoría"); exportEvents.tryEmit(Unit) }
            whitelisted -> exec(input)
            else -> chat(input)
        }
    }

    private suspend fun exec(input: String) {
        when (val r = core.executor.execute(input)) {
            is WhitelistExecutor.Result.Ok -> log(r.output)
            is WhitelistExecutor.Result.Rejected -> log("rechazado: ${r.reason}")
            is WhitelistExecutor.Result.NeedsApproval -> {
                _state.value = _state.value.copy(pendingHitl = PendingHitl(r.command + " " + r.args, r.reason))
                log("HITL: requiere aprobación humana (${r.reason})")
            }
        }
        refreshStatus()
    }

    /** Resolución de la puerta HITL (llegada desde HitlDialogs vía la UI). */
    fun hitlResolved(granted: Boolean) {
        val pending = _state.value.pendingHitl ?: return
        _state.value = _state.value.copy(pendingHitl = null)
        core.audit.log("HITL", if (granted) "INFO" else "BLOCK", "${pending.action} → ${if (granted) "APROBADO" else "BLOQUEADO"}")
        if (!granted) { log("HITL bloqueó: ${pending.action}"); refreshStatus(); return }
        viewModelScope.launch {
            when (val r = core.executor.execute(pending.action, approved = true)) {
                is WhitelistExecutor.Result.Ok -> log(r.output)
                is WhitelistExecutor.Result.Rejected -> log("rechazado: ${r.reason}")
                is WhitelistExecutor.Result.NeedsApproval -> log("aún requiere aprobación")
            }
            refreshStatus()
        }
    }

    // ── capas 1 y 3 ───────────────────────────────────────────────────

    private suspend fun plan(objective: String) {
        val p = core.reasoning.plan(objective)
        log(core.reasoning.explain(p))
        refreshStatus(planSteps = p.steps.size)
    }

    /** DeFi SOLO DRY-RUN: <ACCION> <notionalUsd> <slippagePct> <cadena> */
    private suspend fun defiDryRun(spec: String) {
        val p = spec.split(" ")
        val action = runCatching { DeFiAction.valueOf(p.getOrNull(0)?.uppercase() ?: "DRY_RUN") }
            .getOrDefault(DeFiAction.DRY_RUN)
        val verdict = core.risk.evaluate(
            action,
            p.getOrNull(1)?.toDoubleOrNull() ?: 0.0,
            p.getOrNull(2)?.toDoubleOrNull() ?: 0.0,
            p.getOrNull(3)?.lowercase() ?: "ethereum"
        )
        log("DeFi ${verdict.mode}: ${verdict.reasons.ifEmpty { listOf("dentro de límites") }.joinToString("; ")}")
        refreshStatus()
    }

    // ── oráculo (capa 1, streaming) ───────────────────────────────────

    private suspend fun chat(input: String) {
        val engine = core.engines.active()
        if (engine == null) {
            log("sin núcleo: configúralo en Ajustes (Ollama / API /v1) o usa comandos de lista blanca")
            return
        }
        history.add(ChatMessage.user(input))
        val acc = StringBuilder()
        engine.stream(history, 1024, 0.6).collect { chunk ->
            when (chunk) {
                is LlmChunk.Token -> { acc.append(chunk.text); if (acc.length % 120 < 4) log("oráculo▸ " + acc.takeLast(80)) }
                is LlmChunk.Done -> {
                    history.add(ChatMessage.assistant(chunk.fullText))
                    log("oráculo▸ " + chunk.fullText.take(600))
                    core.voice.speak(chunk.fullText.take(280))
                }
                is LlmChunk.Error -> log("error de núcleo: ${chunk.message}")
            }
        }
        refreshStatus()
    }

    // ── voz ───────────────────────────────────────────────────────────

    fun startVoiceInput() {
        _state.value = _state.value.copy(listening = true)
        voiceEvents.tryEmit(Unit)
    }

    fun onVoiceResult(text: String?) {
        _state.value = _state.value.copy(listening = false)
        if (!text.isNullOrBlank()) submit(text)
    }

    fun setVoice(on: Boolean) {
        prefs.edit().putBoolean("voice", on).apply()
        core.voice.enabled = on
        _state.value = _state.value.copy(voiceOn = on)
    }

    fun setHitl(mode: HitlMode) {
        prefs.edit().putString("hitl", mode.name).apply()
        _state.value = _state.value.copy(hitlMode = mode)
        core.audit.log("HITL", "INFO", "modo $mode")
        log("HITL → $mode")
    }

    // ── AnubisCore: núcleos ───────────────────────────────────────────

    private fun buildEngine(type: String, url: String, key: String, model: String) = when (type) {
        "ollama" -> OllamaEngine(url, model)
        else -> OpenAiCompatEngine(url, key, model)
    }

    private fun activate(type: String, url: String, key: String, model: String, announce: Boolean = true) {
        val engine = buildEngine(type, url, key, model)
        core.engines.register(engine)
        core.engines.activeId = engine.id
        prefs.edit().putString("engineType", type).putString("endpoint", url)
            .putString("apiKey", key).putString("model", model).apply()
        _state.value = _state.value.copy(engineLabel = engine.displayName, endpoint = url, model = model)
        if (announce) log("núcleo activo: ${engine.displayName}")
        viewModelScope.launch {
            val ok = runCatching { engine.ping() }.getOrDefault(false)
            if (!ok) {
                _state.value = _state.value.copy(engineLabel = "LOCAL (núcleo sin respuesta)")
                log("el núcleo no respondió al ping: cae a LOCAL hasta que conteste")
            }
            refreshStatus()
        }
    }

    suspend fun testCore(type: String, url: String, key: String, model: String): String {
        if (type != "local" && (url.isBlank() || model.isBlank())) return "endpoint y modelo son obligatorios"
        return try {
            val engine = buildEngine(type, url, key, model)
            val ok = engine.ping()
            if (ok) {
                activate(type, url, key, model)
                "NÚCLEO OK · ${engine.displayName} activo"
            } else {
                core.audit.log("CORE", "WARN", "ping falló para $type $url")
                "sin respuesta del núcleo (HTTP/ping). Revisa URL y que el servicio esté en pie."
            }
        } catch (e: Exception) {
            core.audit.log("CORE", "ERROR", "prueba de núcleo falló: ${e.message}")
            "fallo: ${e.message}"
        }
    }

    suspend fun detectModels(type: String, url: String, key: String): String {
        if (url.isBlank()) return "endpoint vacío"
        return try {
            val engine = buildEngine(type, url, key, "probe")
            val models = engine.listModels()
            if (models.isEmpty()) "el endpoint no devolvió modelos"
            else "modelos: " + models.take(12).joinToString(", ")
        } catch (e: Exception) {
            "detección falló: ${e.message}"
        }
    }

    // ── estado agregado ───────────────────────────────────────────────

    fun refreshStatus(planSteps: Int = _state.value.planSteps) {
        val events = core.audit.recent(200)
        val b = core.risk.breakerOpen()
        _state.value = _state.value.copy(
            engineLabel = core.engines.active()?.displayName ?: "LOCAL",
            breakerOpen = b,
            logCount = events.size,
            planSteps = planSteps,
            logs = events.map { LogRow(it.ts.take(19), it.level, it.tag, it.message) },
            heatmap = listOf(
                listOf(1, 1, if (b) 3 else 1, 1),
                listOf(2, 2, if (b) 3 else 2, 1),
                listOf(if (_state.value.pendingHitl != null) 3 else 2, 2, 3, 2)
            )
        )
    }
}
