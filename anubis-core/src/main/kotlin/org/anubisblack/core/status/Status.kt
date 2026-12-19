package org.anubisblack.core.status

/** Estado del agente para el panel permanente. */
enum class AgentState { IDLE, ACTIVO, ERROR }

/** Estado de un enlace del panel CONEXIONES. */
enum class LinkState { ONLINE, DEGRADADO, OFFLINE, SIN_COMPROBAR, LOCAL, SIN_CONFIGURAR }

/** Reglas de clasificación de estado, fuera de la UI para poder probarlas en JVM. */
object Status {
    /** A partir de esta latencia de ping un núcleo que responde se considera DEGRADADO. */
    const val DEGRADED_LATENCY_MS = 2000L

    /** ACTIVO gana sobre ERROR: mientras trabaja, el último fallo ya no es lo relevante. */
    fun agent(busy: Boolean, lastOperationFailed: Boolean): AgentState = when {
        busy -> AgentState.ACTIVO
        lastOperationFailed -> AgentState.ERROR
        else -> AgentState.IDLE
    }

    /**
     * @param isLocal sin LLM configurado (solo comandos y plan heurístico)
     * @param online resultado del último ping (null = nunca comprobado)
     * @param latencyMs latencia del último ping correcto
     */
    fun engineLink(isLocal: Boolean, online: Boolean?, latencyMs: Long?): LinkState = when {
        isLocal -> LinkState.LOCAL
        online == null -> LinkState.SIN_COMPROBAR
        !online -> LinkState.OFFLINE
        latencyMs != null && latencyMs >= DEGRADED_LATENCY_MS -> LinkState.DEGRADADO
        else -> LinkState.ONLINE
    }

    /** Un enlace cuenta como activo si funciona (aunque degradado) o es el núcleo local. */
    fun isActive(s: LinkState): Boolean = s == LinkState.ONLINE || s == LinkState.DEGRADADO || s == LinkState.LOCAL
}
