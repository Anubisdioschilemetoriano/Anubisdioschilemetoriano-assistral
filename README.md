# ASSISTRAL v2.0.0-OMEGA-SUPERIOR · AnubisBlackOrg

Agente autónomo de grado institucional en Android nativo. **Kotlin + Jetpack Compose**.
Nada de WebView, nada de HTML: binario real, compilable y auditable.

## Las 4 capas (obligatorias, cableadas desde el arranque)

| Capa | Módulo | Archivo |
|---|---|---|
| ① Razonamiento | planificación + oráculo con fallback LOCAL | `anubis-core/.../reasoning/` |
| ② Ejecución | lista blanca + dry-run, cero alucinación de acciones | `anubis-core/.../exec/WhitelistExecutor.kt` |
| ③ Riesgo | exposición, notional, slippage, cadenas + circuit breaker | `anubis-core/.../risk/RiskEngine.kt` |
| ④ Auditoría | JSONL append-only, export JSON vía SAF | `anubis-core/.../audit/AuditTrail.kt` |

## AnubisCore multi-núcleo
- **Ollama** local (`127.0.0.1:11434`) o LAN.
- **Router OpenAI-compatible** (`/v1`): OpenRouter, Groq, LM Studio, etc.
- Fallback **LOCAL** heurístico si ningún núcleo responde. El motor se prueba y se detecta desde Ajustes.

## HITL configurable
OFF / CONFIRM (diálogo) / BIOMETRIC (BiometricPrompt). Los comandos destructivos
jamás corren sin aprobación humana. `DeFiAction.EXECUTE` está deshabilitado por diseño:
DeFi solo DRY-RUN, sin firma ni broadcast.

## Cabina multi-panel
Índice de módulos · Órbita AnubisCore (Canvas) · Terminal (comandos + oráculo streaming) ·
Logs con severidad · Heatmap de riesgo · Ajustes.

## Voz
TTS es-MX (TextToSpeech) + STT es-MX (RecognizerIntent del sistema, permiso RECORD_AUDIO
solo al pisar el micrófono).

## Comandos de terminal
`help · estado · tools · calc <expr> · risk · plan <objetivo> · defi <ACCION> <usd> <slip%> <cadena> · audit · audit_export`

## Build
GitHub Actions: `gradle assembleDebug assembleRelease` (JDK 17, Gradle 8.7, AGP 8.5.2,
Kotlin 2.0.20). Artefacto: **ASSISTRAL-APK-OMEGA**.
