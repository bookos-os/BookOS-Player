#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"

REPO="${GITHUB_REPO:-bookos-os/BookOS-Player}"
FIRMA="$HOME/.config/bookos-player/android-firma.properties"
TOKEN_FILE="$HOME/.config/bookos-player/github.token"
GRADLE_APP="app/build.gradle.kts"

SOLO_COMPILAR=false
CON_DISCORD=false
POSITIONALS=()

uso() {
  cat <<EOF
Uso: ./publicar-android.sh [opciones] [version] [notas]

Opciones:
  --solo-compilar  Compila y firma el APK sin subir a GitHub.
  -h, --help       Muestra esta ayuda.

  --con-discord    Incluye el Social SDK oficial de Discord.
                   BOOKOS_DISCORD_ANDROID_AAR permite indicar su ruta absoluta.

La firma se lee de $FIRMA
(storeFile, storePassword, keyAlias, keyPassword). Guarda copia de esa
clave: sin ella ningún móvil aceptará una actualización de esta app.

Variables opcionales:
  GITHUB_REPO   Repositorio destino (por defecto: $REPO)
  GITHUB_TOKEN  Token de GitHub (alternativa a $TOKEN_FILE o gh)
EOF
}

while [[ $# -gt 0 ]]; do
  # Tras la versión todo es posicional: las notas en Markdown empiezan por
  # «- » y se tomaban por una opción desconocida.
  if [[ ${#POSITIONALS[@]} -gt 0 ]]; then POSITIONALS+=("$1"); shift; continue; fi
  case "$1" in
    --con-discord) CON_DISCORD=true; shift ;;
    --solo-compilar) SOLO_COMPILAR=true; shift ;;
    -h|--help) uso; exit 0 ;;
    -*) echo "Opción desconocida: $1" >&2; uso >&2; exit 1 ;;
    *) POSITIONALS+=("$1"); shift ;;
  esac
done

VERSION="${POSITIONALS[0]:-}"
NOTAS="${POSITIONALS[1]:-}"

AAR_DISCORD="${BOOKOS_DISCORD_ANDROID_AAR:-$HOME/.config/bookos-player/discord_partner_sdk.aar}"
if $CON_DISCORD && [[ "$AAR_DISCORD" != /* || ! -f "$AAR_DISCORD" ]]; then
  echo "No se encontró el AAR oficial de Discord en $AAR_DISCORD. Usa una ruta absoluta con BOOKOS_DISCORD_ANDROID_AAR." >&2
  exit 1
fi

if [[ -n "$VERSION" ]]; then
  if [[ ! "$VERSION" =~ ^([0-9]+)\.([0-9]+)\.([0-9]+)$ ]]; then
    echo "Versión inválida: $VERSION (esperado X.Y.Z, p. ej. 0.8.1)" >&2
    exit 1
  fi
  # versionCode sale de la versión para que nunca baje: Android rechaza
  # instalar encima un APK con un código menor que el instalado.
  CODIGO=$(( BASH_REMATCH[1] * 10000 + BASH_REMATCH[2] * 100 + BASH_REMATCH[3] ))
  sed -i -E "s/^(\s*versionCode = )[0-9]+/\1$CODIGO/; s/^(\s*versionName = )\"[^\"]*\"/\1\"$VERSION\"/" "$GRADLE_APP"
else
  VERSION="$(sed -nE 's/^\s*versionName = "([^"]+)"/\1/p' "$GRADLE_APP")"
fi

if [[ -z "$NOTAS" ]]; then
  NOTAS="BookOS Player v$VERSION para Android"
fi

if [[ ! -f "$FIRMA" ]]; then
  echo "No está $FIRMA: sin él el APK saldría sin firmar y no se podría instalar." >&2
  exit 1
fi

echo "==> Compilando BookOS Player v$VERSION para Android..."
if $CON_DISCORD; then
  ./gradlew -q :app:assembleDiscordRelease \
    "-PbookosDiscordSdkAar=$AAR_DISCORD" \
    "-PbookosDiscordAppId=${BOOKOS_DISCORD_APP_ID:-1583467650783383574}"
  DIRECTORIO_APK="app/build/outputs/apk/discord/release"
  VARIANTE="discordRelease"
else
  ./gradlew -q :app:assembleRelease -PbookosDiscordSdkAar=
  DIRECTORIO_APK="app/build/outputs/apk/release"
  VARIANTE="release"
fi

ARCHIVO_APK="$(jq -er --arg version "$VERSION" --arg variante "$VARIANTE" '
  select(.variantName == $variante) |
  .elements[] | select(.type == "SINGLE" and .versionName == $version) | .outputFile
' "$DIRECTORIO_APK/output-metadata.json")"
APK="$DIRECTORIO_APK/$ARCHIVO_APK"
if [[ ! -f "$APK" ]]; then
  echo "No se encontró el APK esperado: $APK" >&2
  exit 1
fi

APKSIGNER="$(ls -d "${ANDROID_HOME:-$HOME/Android/Sdk}"/build-tools/*/apksigner | sort -V | tail -n1)"
"$APKSIGNER" verify "$APK"

# Comprueba el APK empaquetado antes de reemplazar el que reciben los usuarios.
if $CON_DISCORD; then
  CONTENIDO_APK="$(unzip -Z1 "$APK")"
  if ! grep -Fxq 'lib/arm64-v8a/libbookos_discord_android.so' <<<"$CONTENIDO_APK" ||
     ! grep -Fxq 'lib/arm64-v8a/libdiscord_partner_sdk.so' <<<"$CONTENIDO_APK"; then
    echo "El APK no contiene la integración completa de Discord para ARM64." >&2
    exit 1
  fi
fi

# El nombre lleva la versión: el actualizador de la app busca el primer
# adjunto .apk de cada release y le da igual cómo se llame.
NOMBRE="BookOS-Player-${VERSION}.apk"
SALIDA="$DIRECTORIO_APK/$NOMBRE"
cp -f "$APK" "$SALIDA"
echo "==> APK listo: $SALIDA"

if $SOLO_COMPILAR; then
  exit 0
fi

# Prefijo propio y nunca «latest»: el actualizador de Windows descarga
# releases/latest/download/latest.json, y una release de Android marcada
# como la última lo dejaría sin manifiesto.
TAG="android-v${VERSION}"

if command -v gh >/dev/null && gh auth status >/dev/null 2>&1; then
  echo "==> Subiendo release $TAG a $REPO con gh..."
  if gh release view "$TAG" --repo "$REPO" >/dev/null 2>&1; then
    gh release upload "$TAG" "$SALIDA" --repo "$REPO" --clobber
    gh release edit "$TAG" --repo "$REPO" --title "$TAG" --notes "$NOTAS" --draft=false --latest=false
  else
    gh release create "$TAG" "$SALIDA" --repo "$REPO" --title "$TAG" --notes "$NOTAS" --latest=false
  fi
  echo "==> Release $TAG publicada en https://github.com/$REPO/releases/tag/$TAG"
  exit 0
fi

TOKEN="${GITHUB_TOKEN:-}"
if [[ -z "$TOKEN" && -f "$TOKEN_FILE" ]]; then
  TOKEN="$(tr -d '\r\n' < "$TOKEN_FILE")"
fi
if [[ -z "$TOKEN" ]]; then
  echo "Falta autenticación de GitHub: instala y autentica 'gh' o guarda un token en $TOKEN_FILE (o GITHUB_TOKEN)." >&2
  exit 1
fi

API="https://api.github.com/repos/$REPO"
auth_curl() {
  curl -fsSL \
    -H "Authorization: Bearer $TOKEN" \
    -H "Accept: application/vnd.github+json" \
    -H "X-GitHub-Api-Version: 2022-11-28" \
    "$@"
}

echo "==> Creando borrador de release $TAG en $REPO..."
RELEASES_JSON="$(auth_curl "$API/releases?per_page=50")"
RELEASE_JSON="$(jq -c --arg tag "$TAG" 'map(select(.tag_name == $tag)) | .[0] // empty' <<<"$RELEASES_JSON")"

if [[ -z "$RELEASE_JSON" ]]; then
  PAYLOAD="$(jq -n --arg tag "$TAG" --arg body "$NOTAS" '{tag_name: $tag, name: $tag, body: $body, draft: true, prerelease: false, make_latest: "false"}')"
  RELEASE_JSON="$(auth_curl -X POST "$API/releases" -H "Content-Type: application/json" -d "$PAYLOAD")"
fi

RELEASE_ID="$(jq -r '.id' <<<"$RELEASE_JSON")"
UPLOAD_URL="$(jq -r '.upload_url' <<<"$RELEASE_JSON")"
UPLOAD_BASE="${UPLOAD_URL%\{*}"

existente="$(jq -r --arg n "$NOMBRE" '.assets[]? | select(.name == $n) | .id' <<<"$RELEASE_JSON" | head -n1)"
if [[ -n "$existente" ]]; then
  auth_curl -X DELETE "$API/releases/assets/$existente" >/dev/null
fi
echo "==> Subiendo $NOMBRE..."
auth_curl -X POST "${UPLOAD_BASE}?name=${NOMBRE}" \
  -H "Content-Type: application/vnd.android.package-archive" \
  --data-binary "@$SALIDA" >/dev/null

echo "==> Publicando release $TAG..."
PUB_PAYLOAD="$(jq -n --arg name "$TAG" --arg body "$NOTAS" '{name: $name, body: $body, draft: false, make_latest: "false"}')"
auth_curl -X PATCH "$API/releases/$RELEASE_ID" -H "Content-Type: application/json" -d "$PUB_PAYLOAD" >/dev/null
echo "==> Release $TAG publicada en https://github.com/$REPO/releases/tag/$TAG"
