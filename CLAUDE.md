# ASSISTRAL (Kotlin / Jetpack Compose)

App Android nativa. El código vivo es **Kotlin**; `legacy-webview/` es el proyecto Java/WebView original, archivado y fuera del build.

## Comandos
- Pruebas del núcleo: `./gradlew :anubis-core:test`
- APK debug: `./gradlew :app:assembleDebug` (necesita Android SDK; en CI lo hace `.github/workflows/build-apk.yml`)

## Reglas del proyecto
- `:anubis-core` es JVM puro: **ningún import de `android.*` ni `androidx.*`**. Toda lógica con reglas va ahí y con pruebas; `app/` solo ensambla (ViewModel delgado, UI, permisos).
- Ninguna capacidad se declara existente sin componente, interceptor y criterio de aceptación en el mismo commit. `help` solo anuncia comandos realmente registrados (hay prueba que lo comprueba).
- DeFi es dry-run: `EXECUTE` queda bloqueado en `RiskEngine`; no añadir rutas que firmen o transmitan.
- HITL perpetuo: los comandos destructivos (`destructive = true`) pasan por aprobación humana. No reintroducir un modo que la omita. Si no se puede mostrar la aprobación, se bloquea.
- La API key va por `SecretBox` (AndroidKeyStore); nunca en `SharedPreferences` en claro ni en logs.
- No afirmar que el APK "funciona" sin un artefacto de CI con `apksigner verify` correcto y, idealmente, prueba en dispositivo.
- Versiones fijadas: AGP 8.5.2, Kotlin 2.0.20, Gradle 8.7, JDK 17, compileSdk 35 / targetSdk 34 / minSdk 26.
