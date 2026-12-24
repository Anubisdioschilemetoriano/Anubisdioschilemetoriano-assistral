# ASSISTRAL · Cabina Anubis Black Omega

App Android nativa (Kotlin + Jetpack Compose) con un núcleo propio `:anubis-core` (JVM puro, probado sin dispositivo):

| Capa | Qué hace |
|---|---|
| ① Razonamiento | `plan <objetivo>` con el LLM activo (Ollama o API OpenAI-compatible) o plan heurístico LOCAL |
| ② Ejecución | lista blanca de comandos; los destructivos exigen aprobación humana (HITL) |
| ③ Riesgo | límites + circuit breaker; DeFi **solo dry-run** (nunca firma ni transmite) |
| ④ Auditoría | registro local con rotación, exportable a JSON con el selector de archivos del sistema |

Voz es-MX (dictado con el reconocedor del sistema, TTS con degradación a `es`), mapa de riesgo calculado de la auditoría real.

## Estado de verificación (léelo antes de instalar)

Este árbol se corrigió y se probó **en un entorno sin Android SDK ni acceso a Google Maven**, así que **este repositorio no trae un APK compilado y nadie ha ejecutado la app en un teléfono todavía**. El primer APK real sale de tu CI (abajo).

- **Verificado [VERIFICADO]:** el núcleo `:anubis-core` compila con Kotlin 2.0.21 sin avisos; **106 pruebas unitarias pasan**; la lógica de streaming HTTP se probó contra un `Call` falso (9 pruebas, cancelación y cierre de conexión incluidos, no se incluyen en el repo porque usan stubs de OkHttp); el código Android no-Compose (ViewModel, Application, SecretBox, HITL, voz) pasa el análisis de tipos contra stubs hechos a mano; manifiesto, recursos y workflow son XML/YAML válidos.
- **No verificado [NO VERIFICADO]:** resolución de plugins/dependencias de Gradle, compilación de los archivos Compose (`ui/`), enlace de recursos, generación y firma del APK, instalación y ejecución en dispositivo, OkHttp real, JUnit real.

Si el CI falla, el log trae las últimas líneas del error: pégalo y se corrige.

## Obtener el APK (GitHub Actions, ~10 min)

1. Sube este árbol a tu repo (rama `main`). Reemplaza el contenido anterior por completo (ver "Migración").
2. Pestaña **Actions → ASSISTRAL APK → Run workflow** (o simplemente haz push a `main`).
3. Al terminar, descarga el artefacto **ASSISTRAL-APK**: trae `assistral-release.apk`, `assistral-debug.apk` y `SHA256SUMS.txt`. El workflow ya verificó firma (`apksigner`), paquete `org.anubisblack.assistral` y `minSdk 26`.
4. En el teléfono: copia el APK, ábrelo y permite *instalar apps de esta fuente*. Instala **uno** de los dos: comparten paquete y tienen firmas distintas.

Alternativa local: Android Studio (Koala o superior) → abrir la carpeta → *Run*, o `./gradlew :app:assembleDebug`.

### Firma estable (para actualizar sin desinstalar)

Sin configurar nada, el release se firma con la clave debug de la máquina de CI: **instala bien, pero cada build lleva una firma distinta y Android no deja actualizar encima.** Para firmar siempre igual:

```bash
./tools/make-keystore.sh          # crea anubis-release.jks y te dice qué 4 secretos crear en GitHub
```

Guarda el `.jks` y la contraseña en un gestor de contraseñas. Si los pierdes, no podrás actualizar la app ya instalada.

## Uso

Cabina: panel de comandos (un botón con menú propio por función) + área de ejecución + estado permanente. En teléfono vertical los botones van en una franja superior y el estado en chips; en pantallas anchas (≥720 dp) son tres columnas. Las entradas de menú sin motor detrás salen atenuadas con el motivo (nada se simula): OSINT y REPOSITORIO REA están en fase 2.

| Botón | Qué hace de verdad |
|---|---|
| EJECUTAR | single-shot al oráculo, `plan <objetivo>`, `help`, reiniciar contexto |
| MEMORIA | notas locales persistentes: `mem [add\|show\|find]`, `mem_del*`, `mem_prune*`, `mem_dedup*`, `mem_export*` |
| CRIPTO | `crypto hash <texto>`, `crypto weak <texto>` (MD5, SHA-1, DES/3DES, RC4, ECB, RSA<2048, TLS viejo…), `crypto pqc` (ML-KEM / ML-DSA / SLH-DSA) |
| FORENSIC | `forensic` (anomalías de la auditoría propia, con evidencia), `audit`, `audit_export*` |
| TOPOLOGÍA | órbita de módulos y mapa de riesgo |
| INTEGRAR | inyectar / restablecer el prompt de sistema del oráculo (no toca la lista blanca ni el HITL) |
| CONEXIONES | estado, latencia medida y última sincronización del núcleo; configuración del núcleo |

Otros comandos: `estado · tools · tool <nombre> [json] · calc <expr> · risk · defi <ACCIÓN> <monto> <slippage%> <cadena> · breaker_reset*` (`*` = pide aprobación humana). Cualquier otro texto va al oráculo si hay un núcleo activo. Frases como "estado de mi pedido" van al oráculo, no disparan `estado`.

Límites declarados: FORENSIC no prueba la integridad del registro ni revisa binarios; `crypto weak` es búsqueda por patrones sobre texto pegado, no una auditoría de código; el texto de `mem` y de `crypto` nunca se vuelca a la auditoría (solo su longitud). Autonomía fija en SEMI (HITL perpetuo); no hay swarm, loop, sandbox de código ni REA-EVOLVE.

Núcleo (CONEXIONES): **Ollama** (`http://IP-de-tu-PC:11434`, el servicio debe escuchar en la LAN) o **API /v1** (`https://…/v1` + clave). Se prueba antes de activarse. `http://` solo se acepta hacia red local; hosts públicos exigen `https://`. La API key se guarda cifrada (AES-GCM, AndroidKeyStore).

## Seguridad y reglas duras

- HITL perpetuo: el modo OFF ya no existe; solo CONFIRM o BIOMETRIC. Si no se puede mostrar la aprobación, la acción se **bloquea**.
- DeFi es dry-run: `EXECUTE` está bloqueado por diseño en el motor de riesgo, no hay ruta que firme ni haga broadcast.
- `allowBackup=false`; sin permiso `RECORD_AUDIO` (el dictado lo hace el reconocedor del sistema).
- El registro de auditoría es local y de mejor esfuerzo: no es a prueba de manipulación.

## Estructura

```
anubis-core/     JVM puro: chat, comandos, riesgo, auditoría, LLM (Ollama / OpenAI-compat). Sin imports de Android.
app/             Android: Application, ViewModel (capa delgada), Compose UI, HITL, voz, SecretBox
tools/           make-keystore.sh
docs/            AUDITORIA-OMEGA.md (defectos hallados, correcciones y estado de verificación)
legacy-webview/  El proyecto Java/WebView original (Assistral upstream): archivado, NO se compila
```

Pruebas: `./gradlew :anubis-core:test`.

## Migración desde el repo anterior

El repo original mezclaba dos sistemas de build (Groovy y Kotlin DSL) y dos apps. Para no arrastrar archivos viejos:

```bash
git clone <tu-repo> assistral && cd assistral
git rm -r -q . && git clean -fdxq          # vacía el árbol; el historial se conserva
unzip -o /ruta/assistral-omega-fixed.zip -d .
git add -A && git commit -m "Reestructura: app Kotlin/Compose + núcleo probado" && git push
```

## Licencia

GPLv3 (`LICENSE`), heredada del proyecto upstream Assistral. Se conserva sin cambios.
