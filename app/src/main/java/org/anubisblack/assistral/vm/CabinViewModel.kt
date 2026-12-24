package org.anubisblack.assistral.vm

import android.app.Application
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.anubisblack.assistral.AssistralApp
import org.anubisblack.assistral.security.SecretBox
import org.anubisblack.core.chat.ChatSession
import org.anubisblack.core.exec.StandardCommands
import org.anubisblack.core.exec.WhitelistExecutor
import org.anubisblack.core.hitl.HitlMode
import org.anubisblack.core.llm.EndpointPolicy
import org.anubisblack.core.llm.LlmEngine
import org.anubisblack.core.llm.OllamaEngine
import org.anubisblack.core.llm.OpenAiCompatEngine
import org.anubisblack.core.reasoning.PromptVault
import org.anubisblack.core.risk.RiskHeatmap
import org.anubisblack.core.status.AgentState
import org.anubisblack.core.status.Status
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Fila de log para el panel Logs. */
data class LogRow(val ts: String, val sev: String, val tag: String, val msg: String)

/** Acción destructiva a la espera de la aprobación del operador. */
data class PendingHitl(val input: String, val reason: String)

/** Eventos de una sola vez hacia la UI (no son estado: no deben repetirse al recomponer). */
sealed interface UiEvent {
    data object LaunchStt : UiEvent
    data class PickExportFile(val kind: ExportKind) : UiEvent
}

/** Qué se está exportando al archivo que elige el operador (SAF). */
enum class ExportKind(val noun: String) { AUDIT("auditoría"), MEMORY("memoria") }

/** Estado vivo de la cabina. Todo refleja el core: nada de estado fantasma. */
data class CabinUiState(
    val terminal: List<String> = emptyList(),
    /** Línea viva del oráculo mientras llega el stream (vacía si no hay respuesta en curso). */
    val streaming: String = "",
    val busy: Boolean = false,
    val logs: List<LogRow> = emptyList(),
    val logCount: Int = 0,
    val planSteps: Int = 0,
    val engineType: String = CabinViewModel.TYPE_LOCAL,
    val engineLabel: String = "LOCAL",
    /** null = sin comprobar; true/false = resultado del último ping. */
    val engineOnline: Boolean? = null,
    val breakerOpen: Boolean = false,
    val voiceOn: Boolean = true,
    val listening: Boolean = false,
    val heatmap: List<List<Int>> = RiskHeatmap.build(emptyList()),
    val endpoint: String = "",
    val model: String = "",
    val hasApiKey: Boolean = false,
    val hitlMode: HitlMode = HitlMode.CONFIRM,
    val pendingHitl: PendingHitl? = null,
    val memoryCount: Int = 0,
    val agentState: AgentState = AgentState.IDLE,
    /** "<comando u oráculo> · HH:mm:ss" de la última entrada aceptada. */
    val lastAction: String = "—",
    /** Latencia del último ping correcto al núcleo; null si no hay. */
    val engineLatencyMs: Long? = null,
    val engineSyncedAt: String? = null,
    val systemPromptCustom: Boolean = false,
    val appVersion: String = ""
)

/**
 * Capa delgada entre la UI y el AnubisCore. La lógica con reglas (comandos, chat, ventana de contexto,
 * filtro de pensamiento, riesgo) vive en :anubis-core y está probada en JVM; aquí solo se orquesta
 * estado de pantalla, persistencia y permisos.
 */
class CabinViewModel(app: Application) : AndroidViewModel(app) {

    private val core = app as AssistralApp
    private val prefs = app.getSharedPreferences("assistral_prefs", Context.MODE_PRIVATE)
    private val chat = ChatSession(
        core.engines, core.audit,
        prefs.getString(K_SYSTEM_PROMPT, null)?.takeIf { it.isNotBlank() } ?: PromptVault.GUARDIAN
    )

    private val _state = MutableStateFlow(CabinUiState())
    val state: StateFlow<CabinUiState> = _state.asStateFlow()

    private val _events = Channel<UiEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    private var routeJob: Job? = null
    @Volatile private var apiKey: String = ""
    /** El último turno falló (excepción interna o error del núcleo): alimenta el estado ERROR del agente. */
    @Volatile private var lastFailed = false

    init {
        val hitl = HitlMode.entries.firstOrNull { it.name == prefs.getString(K_HITL, null) }
            ?.takeIf { it != HitlMode.OFF } ?: HitlMode.CONFIRM   // OFF ya no existe: HITL perpetuo
        val voiceOn = prefs.getBoolean(K_VOICE, true)
        core.voice.enabled = voiceOn
        apiKey = loadApiKey()
        _state.update {
            it.copy(
                hitlMode = hitl,
                voiceOn = voiceOn,
                endpoint = prefs.getString(K_ENDPOINT, "").orEmpty(),
                model = prefs.getString(K_MODEL, "").orEmpty(),
                hasApiKey = apiKey.isNotEmpty(),
                systemPromptCustom = prefs.contains(K_SYSTEM_PROMPT),
                appVersion = core.versionName(),
                terminal = listOf("ASSISTRAL ${core.versionName()} · escribe help")
            )
        }
        restoreEngine()
        refreshStatus()
    }

    // ── terminal ──────────────────────────────────────────────────────

    fun log(line: String) {
        _state.update { it.copy(terminal = (it.terminal + line).takeLast(MAX_TERMINAL_LINES)) }
    }

    /** true si la entrada se aceptó (la UI solo limpia el campo en ese caso). */
    fun submit(raw: String): Boolean {
        val input = raw.trim()
        if (input.isEmpty()) return false
        if (input.length > MAX_INPUT) { log("entrada demasiado larga (máx $MAX_INPUT caracteres)"); return false }
        if (_state.value.busy) { log("ocupado: espera la respuesta o pulsa DETENER"); return false }
        log("operador▸ $input")
        lastFailed = false
        val label = if (core.executor.isCommand(input)) input.substringBefore(' ').lowercase() else "oráculo"
        _state.update { it.copy(lastAction = "$label · ${clock()}") }
        launchBusy {
            if (core.executor.isCommand(input)) exec(input) else talk(input)
        }
        return true
    }

    /** Cancela la operación en curso (la llamada HTTP del stream se cancela con ella). */
    fun stop() {
        routeJob?.cancel()
        core.voice.stop()
    }

    private fun launchBusy(block: suspend () -> Unit) {
        _state.update { it.copy(busy = true, agentState = Status.agent(true, lastFailed)) }
        routeJob = viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                log("operación detenida")
                throw e
            } catch (e: Exception) {
                lastFailed = true
                core.audit.log("SYSTEM", "ERROR", "fallo interno: ${e::class.java.simpleName}: ${e.message?.take(160)}")
                log("error interno: ${e.message ?: e::class.java.simpleName}")
            } finally {
                _state.update { it.copy(busy = false, streaming = "", agentState = Status.agent(false, lastFailed)) }
                refreshStatus()
            }
        }
    }

    // ── comandos de lista blanca ──────────────────────────────────────

    private suspend fun exec(input: String, approved: Boolean = false) {
        when (val r = core.executor.execute(input, approved = approved)) {
            is WhitelistExecutor.Result.Ok -> {
                // La señal solo cuenta si la emitió SU comando: `tool b64` podría devolver ese mismo texto.
                val cmd = input.trim().substringBefore(' ').lowercase()
                val kind = when {
                    cmd == "audit_export" && r.output == StandardCommands.EXPORT_SIGNAL -> ExportKind.AUDIT
                    cmd == "mem_export" && r.output == StandardCommands.MEM_EXPORT_SIGNAL -> ExportKind.MEMORY
                    else -> null
                }
                if (kind != null) {
                    log("elige dónde guardar el JSON de ${kind.noun}…")
                    _events.send(UiEvent.PickExportFile(kind))
                } else {
                    log(r.output)
                }
            }
            is WhitelistExecutor.Result.Rejected -> log("rechazado: ${r.reason}")
            is WhitelistExecutor.Result.NeedsApproval -> {
                if (_state.value.pendingHitl != null) {
                    log("ya hay una aprobación pendiente: resuélvela primero")
                } else {
                    _state.update { it.copy(pendingHitl = PendingHitl(input.trim(), r.reason)) }
                    log("HITL: requiere aprobación humana (${r.reason})")
                }
            }
        }
    }

    /** Resolución de la puerta HITL (llega de HitlDialogs vía la UI). */
    fun hitlResolved(granted: Boolean, method: String, reason: String) {
        val pending = _state.value.pendingHitl ?: return
        _state.update { it.copy(pendingHitl = null) }
        core.audit.log(
            "HITL", if (granted) "INFO" else "BLOCK",
            "${pending.input} → ${if (granted) "APROBADO" else "BLOQUEADO"} ($method)" + if (reason.isNotBlank()) ": $reason" else ""
        )
        if (!granted) {
            log("HITL bloqueó: ${pending.input}" + if (reason.isNotBlank()) " ($reason)" else "")
            refreshStatus()
            return
        }
        viewModelScope.launch {
            try {
                exec(pending.input, approved = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                core.audit.log("SYSTEM", "ERROR", "fallo tras aprobación: ${e.message?.take(160)}")
                log("error interno: ${e.message ?: e::class.java.simpleName}")
            } finally {
                refreshStatus()
            }
        }
    }

    // ── oráculo (streaming) ───────────────────────────────────────────

    private suspend fun talk(input: String) {
        var lastPaint = 0L
        chat.send(input).collect { ev ->
            when (ev) {
                is ChatSession.Event.Partial -> {
                    val now = System.nanoTime()
                    if (now - lastPaint >= PAINT_INTERVAL_NS) {   // ~20 fps máx: no recomponer por cada token
                        lastPaint = now
                        _state.update { it.copy(streaming = "oráculo▸ " + ev.text.takeLast(MAX_STREAM_CHARS)) }
                    }
                }
                is ChatSession.Event.Final -> {
                    _state.update { it.copy(streaming = "") }
                    log("oráculo▸ ${ev.text}")
                    core.voice.speak(ev.text)
                }
                is ChatSession.Event.Failed -> {
                    lastFailed = true
                    _state.update { it.copy(streaming = "") }
                    log("error de núcleo: ${ev.message}")
                }
                ChatSession.Event.NoEngine ->
                    log("sin núcleo: configúralo en CONEXIONES (Ollama / API /v1) o usa comandos (help)")
            }
        }
    }

    fun resetConversation() {
        chat.reset()
        log("contexto del oráculo reiniciado")
    }

    // ── INTEGRAR: prompt de sistema ───────────────────────────────────

    fun currentSystemPrompt(): String = chat.systemPrompt

    /** null si se aplicó; si no, el motivo. Solo cambia las instrucciones del LLM: la lista blanca y el HITL no dependen de él. */
    fun injectSystemPrompt(text: String): String? {
        val err = chat.updateSystemPrompt(text)
        if (err == null) {
            prefs.edit().putString(K_SYSTEM_PROMPT, chat.systemPrompt).apply()
            _state.update { it.copy(systemPromptCustom = true) }
            log("prompt de sistema actualizado (${chat.systemPrompt.length} caracteres)")
        }
        return err
    }

    fun resetSystemPrompt() {
        chat.updateSystemPrompt(PromptVault.GUARDIAN)
        prefs.edit().remove(K_SYSTEM_PROMPT).apply()
        _state.update { it.copy(systemPromptCustom = false) }
        log("prompt de sistema restablecido al de fábrica")
    }

    // ── voz ───────────────────────────────────────────────────────────

    fun startVoiceInput() {
        if (_state.value.listening) return
        _state.update { it.copy(listening = true) }
        _events.trySend(UiEvent.LaunchStt)
    }

    fun onVoiceResult(text: String?) {
        _state.update { it.copy(listening = false) }
        if (!text.isNullOrBlank()) submit(text)
    }

    fun onVoiceUnavailable() {
        _state.update { it.copy(listening = false) }
        log("no hay reconocimiento de voz en este dispositivo (instala/activa el servicio de voz de Google)")
    }

    fun setVoice(on: Boolean) {
        prefs.edit().putBoolean(K_VOICE, on).apply()
        core.voice.enabled = on
        if (!on) core.voice.stop()
        _state.update { it.copy(voiceOn = on) }
    }

    fun setHitl(mode: HitlMode) {
        val effective = if (mode == HitlMode.OFF) HitlMode.CONFIRM else mode
        prefs.edit().putString(K_HITL, effective.name).apply()
        _state.update { it.copy(hitlMode = effective) }
        core.audit.log("HITL", "INFO", "modo $effective")
        log("HITL → $effective")
    }

    // ── exportación (SAF): auditoría o memoria ─────────────────────────

    fun exportTo(kind: ExportKind, resolver: ContentResolver, uri: Uri?) {
        if (uri == null) { log("exportación cancelada"); return }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val json = when (kind) {
                        ExportKind.AUDIT -> core.audit.exportJson()
                        ExportKind.MEMORY -> core.memory.exportJson()
                    }
                    val bytes = json.toByteArray(Charsets.UTF_8)
                    val out = resolver.openOutputStream(uri, "wt") ?: error("no se pudo abrir el destino")
                    out.use { it.write(bytes) }
                    bytes.size
                }
            }
            result.onSuccess {
                core.audit.log("EXPORT", "INFO", "${kind.noun} exportada ($it bytes)")
                log("${kind.noun} exportada a JSON ($it bytes)")
            }.onFailure {
                core.audit.log("EXPORT", "ERROR", "falló la exportación de ${kind.noun}: ${it.message?.take(120)}")
                log("falló la exportación: ${it.message}")
            }
            refreshStatus()
        }
    }

    // ── AnubisCore: núcleos ───────────────────────────────────────────

    private fun buildEngine(type: String, url: String, key: String, model: String): LlmEngine = when (type) {
        TYPE_OLLAMA -> OllamaEngine(url, model)
        else -> OpenAiCompatEngine(url, key, model)
    }

    /** Valida el endpoint con la política de red; devuelve la URL normalizada o un mensaje de error. */
    private fun validEndpoint(raw: String): Pair<String?, String?> =
        when (val v = EndpointPolicy.validate(raw)) {
            is EndpointPolicy.Verdict.Ok -> v.url to null
            is EndpointPolicy.Verdict.Rejected -> null to v.reason
        }

    private fun restoreEngine() {
        val type = prefs.getString(K_ENGINE_TYPE, TYPE_LOCAL) ?: TYPE_LOCAL
        val url = prefs.getString(K_ENDPOINT, "").orEmpty()
        val model = prefs.getString(K_MODEL, "").orEmpty()
        if (type == TYPE_LOCAL || url.isBlank() || model.isBlank()) return
        val (valid, why) = validEndpoint(url)
        if (valid == null) {
            core.audit.log("CORE", "WARN", "endpoint guardado rechazado por la política de red: $why")
            log("endpoint guardado rechazado: $why")
            return
        }
        register(type, valid, apiKey, model, announce = false)
        pingCore()
    }

    private fun register(type: String, url: String, key: String, model: String, announce: Boolean) {
        val engine = buildEngine(type, url, key, model)
        core.engines.register(engine)
        core.engines.activeId = engine.id
        _state.update { it.copy(engineOnline = null, engineLatencyMs = null, engineSyncedAt = null, endpoint = url, model = model) }
        if (announce) log("núcleo activo: ${engine.displayName}")
    }

    /** Comprueba el núcleo activo y registra latencia y hora de la última sincronización correcta. */
    fun pingCore() {
        val engine = core.engines.active()
        if (engine == null) { log("núcleo LOCAL: no hay nada que comprobar"); return }
        viewModelScope.launch {
            val t0 = System.nanoTime()
            val ok = try { engine.ping() } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
            val ms = (System.nanoTime() - t0) / 1_000_000
            if (core.engines.active()?.id == engine.id) {
                _state.update {
                    it.copy(
                        engineOnline = ok,
                        engineLatencyMs = if (ok) ms else null,
                        engineSyncedAt = if (ok) clock() else it.engineSyncedAt
                    )
                }
                if (!ok) {
                    core.audit.log("CORE", "WARN", "${engine.id} sin respuesta al ping")
                    log("el núcleo ${engine.displayName} no responde: revisa URL, red y que el servicio esté en pie")
                }
            }
            refreshStatus()
        }
    }

    /** Vuelve al modo LOCAL (sin LLM, solo comandos y plan heurístico). */
    fun useLocal(): String {
        core.engines.clearActive()
        prefs.edit().putString(K_ENGINE_TYPE, TYPE_LOCAL).apply()
        _state.update { it.copy(engineOnline = null, engineLatencyMs = null, engineSyncedAt = null) }
        core.audit.log("CORE", "INFO", "modo LOCAL activado")
        refreshStatus()
        return "modo LOCAL activo: sin LLM; los comandos siguen disponibles"
    }

    /** Prueba el núcleo y SOLO si responde lo activa y lo guarda. */
    suspend fun testCore(type: String, url: String, keyInput: String, model: String): String {
        if (type == TYPE_LOCAL) return useLocal()
        if (url.isBlank() || model.isBlank()) return "endpoint y modelo son obligatorios"
        val (valid, why) = validEndpoint(url)
        if (valid == null) return "endpoint rechazado: $why"
        val key = keyInput.ifBlank { apiKey }
        return try {
            val engine = buildEngine(type, valid, key, model)
            val t0 = System.nanoTime()
            val pinged = engine.ping()
            val ms = (System.nanoTime() - t0) / 1_000_000
            if (!pinged) {
                core.audit.log("CORE", "WARN", "ping falló para $type $valid")
                "sin respuesta del núcleo. Revisa URL, red, clave y que el servicio esté en pie."
            } else {
                persistEngine(type, valid, key, model)
                register(type, valid, key, model, announce = true)
                _state.update { it.copy(engineOnline = true, engineLatencyMs = ms, engineSyncedAt = clock()) }
                refreshStatus()
                "NÚCLEO OK · ${engine.displayName} activo"
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            core.audit.log("CORE", "ERROR", "prueba de núcleo falló: ${e.message?.take(160)}")
            "fallo: ${e.message}"
        }
    }

    suspend fun detectModels(type: String, url: String, keyInput: String): String {
        if (type == TYPE_LOCAL) return "el modo LOCAL no usa modelos"
        if (url.isBlank()) return "endpoint vacío"
        val (valid, why) = validEndpoint(url)
        if (valid == null) return "endpoint rechazado: $why"
        return try {
            val models = buildEngine(type, valid, keyInput.ifBlank { apiKey }, "probe").listModels()
            if (models.isEmpty()) "el endpoint no devolvió modelos" else "modelos: " + models.take(12).joinToString(", ")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "detección falló: ${e.message}"
        }
    }

    fun clearApiKey() {
        apiKey = ""
        prefs.edit().remove(K_API_KEY_LEGACY).remove(K_API_KEY_SEALED).apply()
        _state.update { it.copy(hasApiKey = false) }
        core.audit.log("CORE", "INFO", "API key borrada del dispositivo")
        log("API key borrada del dispositivo")
    }

    private fun persistEngine(type: String, url: String, key: String, model: String) {
        apiKey = key
        val sealed = if (key.isEmpty()) "" else SecretBox.seal(key)
        prefs.edit().apply {
            putString(K_ENGINE_TYPE, type).putString(K_ENDPOINT, url).putString(K_MODEL, model)
            remove(K_API_KEY_LEGACY)                      // jamás en claro
            if (sealed == null) {
                remove(K_API_KEY_SEALED)                  // sin Keystore: la clave vive solo en memoria
                core.audit.log("CORE", "WARN", "Keystore no disponible: la API key no se guardó (solo en memoria)")
            } else {
                putString(K_API_KEY_SEALED, sealed)
            }
        }.apply()
        _state.update { it.copy(hasApiKey = key.isNotEmpty()) }
    }

    /** Lee la clave cifrada; migra y borra la antigua en texto claro si existía. */
    private fun loadApiKey(): String {
        val legacy = prefs.getString(K_API_KEY_LEGACY, "").orEmpty()
        if (legacy.isNotEmpty()) {
            val sealed = SecretBox.seal(legacy)
            prefs.edit().remove(K_API_KEY_LEGACY).apply {
                if (sealed != null) putString(K_API_KEY_SEALED, sealed)
            }.apply()
            core.audit.log("SYSTEM", "INFO", "API key migrada de texto claro a almacenamiento cifrado")
            return legacy
        }
        val sealed = prefs.getString(K_API_KEY_SEALED, "").orEmpty()
        return if (sealed.isEmpty()) "" else SecretBox.open(sealed).orEmpty()
    }

    // ── estado agregado ───────────────────────────────────────────────

    fun refreshStatus() {
        val events = core.audit.recent(200)
        val active = core.engines.active()
        _state.update {
            it.copy(
                engineType = when (active?.id) {
                    null -> TYPE_LOCAL
                    "OLLAMA_LOCAL" -> TYPE_OLLAMA
                    else -> TYPE_OPENAI
                },
                engineLabel = active?.displayName ?: "LOCAL",
                breakerOpen = core.risk.breakerOpen(),
                memoryCount = core.memory.size(),
                logCount = events.size,
                planSteps = core.lastPlanSteps.get(),
                logs = events.map { e -> LogRow(e.ts.take(19), e.level, e.tag, e.message) },
                heatmap = RiskHeatmap.build(events)
            )
        }
    }

    private fun clock(): String = LocalTime.now().format(CLOCK_FORMAT)

    override fun onCleared() {
        core.voice.stop()
        super.onCleared()
    }

    companion object {
        const val TYPE_LOCAL = "local"
        const val TYPE_OLLAMA = "ollama"
        const val TYPE_OPENAI = "openai"

        private const val K_ENGINE_TYPE = "engineType"
        private const val K_ENDPOINT = "endpoint"
        private const val K_MODEL = "model"
        private const val K_API_KEY_LEGACY = "apiKey"
        private const val K_API_KEY_SEALED = "apiKeySealed"
        private const val K_HITL = "hitl"
        private const val K_VOICE = "voice"
        private const val K_SYSTEM_PROMPT = "systemPrompt"
        private val CLOCK_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

        private const val MAX_TERMINAL_LINES = 400
        private const val MAX_INPUT = 2000
        private const val MAX_STREAM_CHARS = 1500
        private const val PAINT_INTERVAL_NS = 50_000_000L
    }
}
