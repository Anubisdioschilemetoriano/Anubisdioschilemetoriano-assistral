# Auditoría ASSISTRAL · defectos, correcciones y estado de verificación

Etiquetas: **[V]** verificado ejecutando código aquí · **[T]** verificado solo por análisis de tipos/estático · **[N]** no verificado (requiere Android SDK/Gradle/dispositivo).

Entorno de verificación: JDK 21, Kotlin 2.0.21 (el embebido en Gradle), coroutines 1.6.4, serialization 1.6.2; `kotlin.test` y OkHttp sustituidos por un shim y stubs propios (no son las librerías reales). Sin Android SDK; Google Maven, Maven Central y el portal de plugins de Gradle no eran alcanzables.

## A. Defectos que impedían construir o instalar el APK

| # | Defecto (evidencia en el zip original) | Corrección | Estado |
|---|---|---|---|
| A1 | Dos sistemas de build a la vez: Groovy (`settings.gradle`, AGP 9.1.1) tapaba a Kotlin DSL (AGP 8.5.2); el CI usaba Gradle 8.7, incompatible con AGP 9 | Un solo build Kotlin DSL; Groovy archivado en `legacy-webview/` | [N] |
| A2 | Las fuentes Java del proyecto WebView se compilaban dentro de la app Kotlin | Movidas a `legacy-webview/` (nada borrado) | [N] |
| A3 | `WhitelistExecutor.CommandSpec` no existía (el router no compilaba) | `CommandSpec` de primer nivel; comandos movidos al núcleo | [V] compila + 20 pruebas (ejecutor y comandos) |
| A4 | `return@register` inválido y falta de `import ...contentOrNull` en `BuiltinTools` | Reescrito | [V] |
| A5 | `jvmToolchain(17)` rompe en máquinas con JDK 21 | Se fija solo `jvmTarget` 17 | [N] |
| A6 | `okhttp` como `implementation` en el core: `:app` fallaba con "Cannot access class OkHttpClient" | `api` en coroutines, serialization y okhttp | [N] |
| A7 | Release sin firmar: Android no lo instala | Firma desde secretos o clave debug de respaldo; script `tools/make-keystore.sh` | [N] (script [V]) |
| A8 | Idiomas en `values-xx` con la app solo en español: lint `ExtraTranslation` fatal en release | Traducciones al archivo legado; `lint` no bloquea el APK | [N] |
| A9 | `HorizontalDivider` (llena el ancho) dentro de un `Row`: el panel principal quedaba de ancho 0, pantalla en blanco | Rediseño: barra inferior + `Column`; divisores solo en `Column` | [N] revisión manual |
| A10 | Enum `Panel` chocaba con el color `Panel` del tema | `CabinPanel` | [N] |
| A11 | `startActivityForResult`/`onActivityResult` en desuso; el ViewModel colgaba de un campo de la Activity | Activity Result API en Compose; Activity mínima | [N] |
| A12 | `SpeechRecognizer.isRecognitionAvailable` y `TextToSpeech` fallan en Android 11+ sin `<queries>` | `<queries>` en el manifiesto; se lanza el intent y se captura `ActivityNotFoundException` | [N] |
| A13 | CI: `gradle` global en vez del wrapper, sin verificar el APK | Wrapper, `apksigner verify`, `aapt2 dump badging`, SHA-256, artefacto con nombre fijo | [N] YAML [V] |

## B. Defectos de lógica y seguridad

| # | Defecto | Corrección | Estado |
|---|---|---|---|
| B1 | `HitlGuard` aprobaba solo las acciones WRITE (y no se usaba); el modo HITL `OFF` autoaprobaba todo | Eliminado; `OFF` se trata como CONFIRM y desaparece de la UI; si no se puede mostrar la aprobación, se bloquea | [T] + pruebas del ejecutor [V] |
| B2 | `audit_export` se interceptaba antes del ejecutor: el HITL era inalcanzable | Pasa por el ejecutor (`NeedsApproval`) y luego abre el selector de archivos | [V] ejecutor · [N] UI |
| B3 | `help` anunciaba `risk`, `breaker_reset`, `plan`, `defi`, `audit` que no existían | Registrados; una prueba exige que todo lo anunciado exista | [V] |
| B4 | La calculadora devolvía `2` para `2 + 3` y `-3` para `2*-3` | Descenso recursivo con espacios, signo unario, división por cero, profundidad y longitud acotadas | [V] 9 pruebas |
| B5 | `NaN`, negativos e infinitos pasaban el motor de riesgo ("dentro de límites"); `defi` sin argumentos rellenaba con 0 | Validación estricta; parser de 4 argumentos con mensaje de uso | [V] |
| B6 | El mapa de riesgo eran constantes escritas a mano | Se calcula de los eventos reales de auditoría | [V] |
| B7 | El Flow de streaming no se cerraba ante error HTTP y no cancelaba la llamada | `callbackFlow` + `awaitClose { call.cancel() }`; el flujo siempre termina | [V] 9 pruebas contra `Call` falso |
| B8 | Historial sin límite (contexto infinito); `<think>` de qwen3 se leía en voz alta y rompía el plan | `ConversationWindow`, `ThinkFilter`, `ChatSession` con rollback del turno fallido | [V] |
| B9 | API key en `SharedPreferences` en claro y campo sin enmascarar | `SecretBox` (AES-GCM en AndroidKeyStore), migración automática, campo oculto, botón de borrado | [T] · [N] en dispositivo |
| B10 | `http://` hacia cualquier host con la API key en claro | `EndpointPolicy`: `http://` solo loopback/red privada/`.local`; resto `https://`; sin credenciales en la URL | [V] |
| B11 | Frases como "estado de mi pedido" disparaban el comando `estado` | Comandos sin argumentos solo coinciden si van solos | [V] |
| B12 | Permiso `RECORD_AUDIO` declarado sin usarse; `allowBackup` por defecto | Quitado; `allowBackup=false` | [N] |
| B13 | `HitlMode.valueOf` podía reventar con un valor guardado inválido; `voice.enabled` no se restauraba; el chip LOCAL no hacía nada | Parseo seguro, restauración de preferencias, `useLocal()` real | [T] |
| B14 | La auditoría podía crecer sin límite y `clear()` contradecía "append-only" | Rotación a `.1`, `failedWrites`, export tolerante a líneas corruptas, `clear()` eliminado | [V] 8 pruebas |
| B15 | El terminal no hacía autoscroll ni mostraba el stream; sin cancelar una respuesta larga | `reverseLayout`, línea viva, botón DETENER (cancela la llamada HTTP) | [N] |

## C. Lo que sigue sin existir (honestidad)

- **No hay APK compilado ni ejecutado.** El primer artefacto real sale del CI; el resultado se confirma en tu teléfono.
- **El LLM local embebido no existe:** "LOCAL" es heurística sin red, no un modelo en el dispositivo.
- DeFi es una simulación de límites: no hay conexión a cadenas, billeteras ni firma.
- El registro de auditoría es local y de mejor esfuerzo, no inmutable.

## D. Riesgos residuales para el primer build [N]

1. Compatibilidad exacta de versiones (AGP 8.5.2 con `compileSdk 35` bajo `android.suppressUnsupportedCompileSdk=35`): si Gradle se queja, bajar a `compileSdk 34` o subir AGP a 8.6.x.
2. API de Compose escrita contra BOM 2024.09.02 sin compilador: un error de firma sería un fallo de compilación localizable en el log del CI.
3. `ubuntu-latest` debe traer `ANDROID_HOME` y el SDK 35 (lo habitual; no comprobado).
4. Las pruebas del núcleo corrieron con un shim de `kotlin.test` y no con JUnit real; el CI las vuelve a correr con JUnit en su propio job.
