package org.anubisblack.core.cabin

/** Paneles del área central (catálogo puro, sin Android: se prueba en JVM). `label` en la franja ancha, `short` en la barra inferior del teléfono. */
enum class CabinPanel(val label: String, val short: String, val seal: String) {
    EXECUTION("EJECUCIÓN", "EJEC", "▸"),
    LOGS("LOGS", "LOGS", "☰"),
    HEATMAP("RIESGO", "RIESGO", "▩"),
    ORBIT("ÓRBITA", "ÓRBITA", "◎"),
    CONNECTIONS("CONEXIONES", "CONEX", "◈")
}

/** Lo que hace una entrada de menú. Todo se resuelve en la lista blanca, la UI o el ViewModel: nada se inventa. */
sealed interface CabinAction {
    /** Ejecuta un comando de la lista blanca ya (los destructivos pasan por HITL). */
    data class Run(val command: String) : CabinAction
    /** Deja texto en la entrada para que el operador complete el argumento. */
    data class Prefill(val text: String) : CabinAction
    data class Show(val panel: CabinPanel) : CabinAction
    data object PingCore : CabinAction
    data object ResetChat : CabinAction
    data object InjectPrompt : CabinAction
    data object ResetPrompt : CabinAction
}

/** `action == null` = sin motor detrás: se muestra atenuada con el motivo, no como promesa. */
data class MenuEntry(val label: String, val hint: String? = null, val action: CabinAction? = null)

data class CommandButtonSpec(
    val label: String,
    val short: String,
    /** false = botón del spec que aún no tiene motor (se ve atenuado y su menú explica por qué). */
    val live: Boolean,
    val entries: List<MenuEntry>
)

private fun off(label: String, why: String) = MenuEntry(label, why, null)

/**
 * Botones del panel de comandos, en el orden del spec. Cada entrada activa apunta a un comando
 * registrado en `StandardCommands` (hay prueba que comprueba que `help` solo anuncia los reales)
 * o a una acción real de la app. Las entradas atenuadas dicen por qué no existen aún.
 */
val CABIN_BUTTONS: List<CommandButtonSpec> = listOf(
    CommandButtonSpec("EJECUTAR", "EJECUTAR", true, listOf(
        MenuEntry("Single-shot", "escribe al oráculo (necesita núcleo activo)", CabinAction.Prefill("")),
        MenuEntry("Plan", "objetivo → pasos numerados", CabinAction.Prefill("plan ")),
        MenuEntry("Ver comandos", "help", CabinAction.Run("help")),
        MenuEntry("Reiniciar contexto del oráculo", null, CabinAction.ResetChat),
        off("Loop · Swarm · verificar→actuar", "sin motor de ejecución autónoma; no se simula")
    )),
    CommandButtonSpec("MEMORIA", "MEMORIA", true, listOf(
        MenuEntry("Lectura", "mem", CabinAction.Run("mem")),
        MenuEntry("Escritura", "mem add <texto>", CabinAction.Prefill("mem add ")),
        MenuEntry("Buscar", "mem find <texto>", CabinAction.Prefill("mem find ")),
        MenuEntry("Poda", "mem_prune <n> · pide aprobación", CabinAction.Prefill("mem_prune ")),
        MenuEntry("Borrar nota", "mem_del <id> · pide aprobación", CabinAction.Prefill("mem_del ")),
        MenuEntry("Consolidación", "quita duplicados · pide aprobación", CabinAction.Run("mem_dedup")),
        MenuEntry("Export", "JSON a donde tú elijas · pide aprobación", CabinAction.Run("mem_export"))
    )),
    CommandButtonSpec("CÓDIGO", "CÓDIGO", true, listOf(
        MenuEntry("Generar", "vía oráculo (necesita núcleo activo)", CabinAction.Prefill("Genera en Kotlin: ")),
        off("Sandbox · fuzz · refactor · commit", "no hay compiladores ni sandbox en Android")
    )),
    CommandButtonSpec("OSINT", "OSINT", false, listOf(
        off("Repos · advisories", "fase 2: API pública de GitHub"),
        off("Web · X", "sin buscador integrado ni API usable"),
        off("Superficie autorizada", "no se construye: reconocimiento activo")
    )),
    CommandButtonSpec("CRIPTO", "CRIPTO", true, listOf(
        MenuEntry("Hash", "crypto hash <texto> · SHA-256", CabinAction.Prefill("crypto hash ")),
        MenuEntry("Auditoría de debilidad", "crypto weak <texto> · MD5, SHA-1, DES, RC4, ECB, RSA<2048…", CabinAction.Prefill("crypto weak ")),
        MenuEntry("Migración post-cuántica", "ML-KEM · ML-DSA · SLH-DSA", CabinAction.Run("crypto pqc")),
        off("Cifrado", "sin passphrase en terminal: quedaría en historial y auditoría")
    )),
    CommandButtonSpec("TOPOLOGÍA", "TOPOLOG.", true, listOf(
        MenuEntry("Grafo de módulos", "órbita con estado real", CabinAction.Show(CabinPanel.ORBIT)),
        MenuEntry("Puntos de fallo", "mapa de riesgo", CabinAction.Show(CabinPanel.HEATMAP)),
        off("Flujo de datos", "sin analizador de dependencias")
    )),
    CommandButtonSpec("FORENSIC", "FORENSIC", true, listOf(
        MenuEntry("Anomalías", "analiza la auditoría propia", CabinAction.Run("forensic")),
        MenuEntry("Auto-verificación", "últimos eventos", CabinAction.Run("audit")),
        MenuEntry("Exportar auditoría", "JSON · pide aprobación", CabinAction.Run("audit_export")),
        off("Backdoors en binarios", "no es viable desde la app")
    )),
    CommandButtonSpec("REPOSITORIO REA", "REA", false, listOf(
        off("REA-AUDIT", "fase 2: lectura de commits"),
        off("REA-PIPELINE", "fase 2: lectura de Actions"),
        off("REA-SNAPSHOT", "fase 2: export local"),
        off("REA-SYNC · BRANCH · COMMIT · LOCK", "fase 2: escritura exige token guardado + HITL"),
        off("REA-EVOLVE", "no se construye: auto-merge contradice el HITL perpetuo")
    )),
    CommandButtonSpec("INTEGRAR", "INTEGRAR", true, listOf(
        MenuEntry("Inyectar prompt de sistema", "instrucciones del oráculo", CabinAction.InjectPrompt),
        MenuEntry("Restablecer prompt de fábrica", null, CabinAction.ResetPrompt),
        off("Skills · memoria externa · pipelines", "sin motor aún"),
        off("Multi-agente Heavy · Workflow · Bot", "no hay mecanismo real detrás")
    )),
    CommandButtonSpec("CONEXIONES", "CONEXIONES", true, listOf(
        MenuEntry("Estado de conexiones", "estado, latencia y última sincronización", CabinAction.Show(CabinPanel.CONNECTIONS)),
        MenuEntry("Comprobar núcleo", "ping con latencia", CabinAction.PingCore)
    ))
)
