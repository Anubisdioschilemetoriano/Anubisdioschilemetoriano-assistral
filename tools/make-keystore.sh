#!/usr/bin/env bash
# Genera UNA VEZ la llave de firma de ASSISTRAL y te dice qué guardar en GitHub (Settings → Secrets → Actions).
# Con la MISMA llave en cada build, cada APK nuevo se instala ENCIMA del anterior sin desinstalar.
# GUARDA el .jks y la contraseña en un gestor de contraseñas: si los pierdes no podrás actualizar la app instalada.
set -euo pipefail

OUT="${1:-anubis-release.jks}"
ALIAS="${ANUBIS_KEY_ALIAS:-anubis}"

command -v keytool >/dev/null 2>&1 || { echo "No encuentro keytool. Instala un JDK 17 y reintenta." >&2; exit 1; }
if [ -e "$OUT" ]; then echo "Ya existe $OUT: no lo sobrescribo." >&2; exit 1; fi

# 24 bytes aleatorios -> base64 -> solo alfanuméricos (sin tuberías que mueran por SIGPIPE).
PASS="$(head -c 24 /dev/urandom | base64 | tr -dc 'A-Za-z0-9')"
[ "${#PASS}" -ge 20 ] || { echo "No pude generar una contraseña aleatoria." >&2; exit 1; }

# PKCS12 usa la misma contraseña para el almacén y la llave.
keytool -genkeypair -keystore "$OUT" -storetype PKCS12 -alias "$ALIAS" \
  -keyalg RSA -keysize 4096 -validity 36500 \
  -storepass "$PASS" -keypass "$PASS" \
  -dname "CN=Anubis Black, O=Anubis Black, C=MX" >/dev/null 2>&1

chmod 600 "$OUT"
echo "Keystore creado: $OUT"
echo
echo "Crea estos 4 secretos en GitHub (Settings -> Secrets and variables -> Actions):"
echo "  ANUBIS_KEY_ALIAS          = $ALIAS"
echo "  ANUBIS_KEYSTORE_PASSWORD  = $PASS"
echo "  ANUBIS_KEY_PASSWORD       = $PASS"
echo "  ANUBIS_KEYSTORE_B64       = (el texto de la línea siguiente)"
base64 < "$OUT" | tr -d '\n'
echo
echo
echo "NO subas $OUT al repositorio (el .gitignore ya lo excluye)."
