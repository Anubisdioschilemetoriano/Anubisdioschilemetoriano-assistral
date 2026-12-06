# ASSISTRAL vΩ.1-ULTRA-MYTHOS · AnubisBlackOrg

APK nativa Android del sistema Anubis Black Omega.
Cuerpo: cabina `assistral_os.html` intacta en assets.
Alma: Kotlin + llama.cpp (Qwen2.5-1.5B GGUF Q5_K_M local).
Diente nuevo: MYTHOS FORGE, agente de código local 100% gratuito.

## MYTHOS FORGE

Agente de programación integrado, equivalente local de un agente CLI tipo
Claude Code, con costo cero: corre sobre el LLM del dispositivo (llama.cpp).
Nada de nube, nada de API keys, nada de cuotas.

- `CodeAgent.kt` — sandbox `filesDir/forge`, diff unificado, undo (20 niveles),
  barrera anti-escape, protocolo JSONL: plan → write → done.
- Ciclo: LEER → PLANIFICAR (LLM) → DIFF → HITL → ESCRIBIR → AUDITORÍA.
- API JS: `AnubisBridge.forgeList/forgeRead/forgeWrite/forgeUndo/forgeSystemPrompt/forgeRun`.

## Forja de la APK

Push a `main` → Actions compila debug + release → artifact `ASSISTRAL-APK-OMEGA`.
Requisitos: JDK 17, Android SDK 34, NDK (vía CMake).

## Instalación

`adb install -r app-debug.apk` o abre el APK desde el administrador de archivos.
Primer arranque: descarga el modelo (~1.1 GB) en Wi-Fi; después todo offline.
