#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"

REPO="${GITHUB_REPO:-bookos-os/BookOS-Player}"
KEY_FILE="${TAURI_SIGNING_PRIVATE_KEY_PATH:-$HOME/.tauri/bookos-player.key}"
PASS_FILE="$HOME/.tauri/bookos-player.pass"
TOKEN_FILE="$HOME/.config/bookos-player/github.token"

CON_PYTHON=false
SOLO_COMPILAR=false
POSITIONALS=()

uso() {
  cat <<EOF
Uso: ./publicar-windows.sh [opciones] [version] [notas]

Opciones:
  --con-python     Ejecuta src-tauri/preparar-python.sh antes de compilar.
  --solo-compilar  Compila, firma y genera latest.json sin subir a GitHub.
  -h, --help       Muestra esta ayuda.

Variables opcionales:
  GITHUB_REPO                    Repositorio destino (por defecto: $REPO)
  GITHUB_TOKEN                   Token de GitHub (alternativa a $TOKEN_FILE o gh)
  TAURI_SIGNING_PRIVATE_KEY      Clave privada o ruta (por defecto: $KEY_FILE)
  TAURI_SIGNING_PRIVATE_KEY_PATH Ruta a la clave privada
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --con-python) CON_PYTHON=true; shift ;;
    --solo-compilar) SOLO_COMPILAR=true; shift ;;
    -h|--help) uso; exit 0 ;;
    -*) echo "Opción desconocida: $1" >&2; uso >&2; exit 1 ;;
    *) POSITIONALS+=("$1"); shift ;;
  esac
done

VERSION="${POSITIONALS[0]:-}"
NOTAS="${POSITIONALS[1]:-}"

if [[ -n "$VERSION" ]]; then
  if [[ ! "$VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+([-.][0-9A-Za-z.]+)?$ ]]; then
    echo "Versión inválida: $VERSION (esperado semver, p. ej. 0.8.0)" >&2
    exit 1
  fi
  tmp_conf="$(mktemp)"
  jq --arg v "$VERSION" '.version = $v' src-tauri/tauri.conf.json > "$tmp_conf"
  mv "$tmp_conf" src-tauri/tauri.conf.json

  tmp_cargo="$(mktemp)"
  awk -v v="$VERSION" '
    /^\[package\]/ { in_pkg = 1 }
    /^\[/ && !/^\[package\]/ { in_pkg = 0 }
    in_pkg && !done && /^version[[:space:]]*=/ {
      print "version = \"" v "\""
      done = 1
      next
    }
    { print }
  ' src-tauri/Cargo.toml > "$tmp_cargo"
  mv "$tmp_cargo" src-tauri/Cargo.toml
else
  VERSION="$(jq -r '.version' src-tauri/tauri.conf.json)"
fi

if [[ -z "$NOTAS" ]]; then
  NOTAS="BookOS Player v$VERSION para Windows"
fi

if [[ -z "${TAURI_SIGNING_PRIVATE_KEY:-}" ]]; then
  if [[ ! -f "$KEY_FILE" ]]; then
    echo "No se encontró la clave de firma en $KEY_FILE" >&2
    echo "Genera una con: cargo tauri signer generate -w \"$KEY_FILE\"" >&2
    exit 1
  fi
  export TAURI_SIGNING_PRIVATE_KEY="$(cat "$KEY_FILE")"
fi

if [[ -z "${TAURI_SIGNING_PRIVATE_KEY_PASSWORD+x}" ]]; then
  if [[ -f "$PASS_FILE" ]]; then
    export TAURI_SIGNING_PRIVATE_KEY_PASSWORD="$(cat "$PASS_FILE")"
  else
    export TAURI_SIGNING_PRIVATE_KEY_PASSWORD=""
  fi
fi

if $CON_PYTHON; then
  ./src-tauri/preparar-python.sh
fi

echo "==> Compilando y firmando BookOS Player v$VERSION para Windows..."
cargo tauri build --target x86_64-pc-windows-gnu

NSIS_DIR="src-tauri/target/x86_64-pc-windows-gnu/release/bundle/nsis"
# Tauri nombra el instalador con productName («BookOS Player», con espacio).
# GitHub cambia los espacios de los adjuntos por puntos y la URL de
# latest.json dejaría de coincidir: se publica con guion. La firma es del
# contenido, así que renombrar no la invalida.
EXE_NAME="BookOS-Player_${VERSION}_x64-setup.exe"
EXE_PATH="$NSIS_DIR/$EXE_NAME"
SIG_PATH="$EXE_PATH.sig"
if [[ -f "$NSIS_DIR/BookOS Player_${VERSION}_x64-setup.exe" ]]; then
  mv -f "$NSIS_DIR/BookOS Player_${VERSION}_x64-setup.exe" "$EXE_PATH"
  mv -f "$NSIS_DIR/BookOS Player_${VERSION}_x64-setup.exe.sig" "$SIG_PATH"
fi
MANIFEST_PATH="$NSIS_DIR/latest.json"

if [[ ! -f "$EXE_PATH" ]]; then
  echo "No se encontró el instalador esperado: $EXE_PATH" >&2
  exit 1
fi
if [[ ! -f "$SIG_PATH" ]]; then
  echo "No se encontró la firma esperada: $SIG_PATH" >&2
  exit 1
fi

SIGNATURE="$(tr -d '\r\n' < "$SIG_PATH")"
PUB_DATE="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
DOWNLOAD_URL="https://github.com/${REPO}/releases/download/v${VERSION}/${EXE_NAME}"

jq -n \
  --arg version "$VERSION" \
  --arg notes "$NOTAS" \
  --arg pub_date "$PUB_DATE" \
  --arg signature "$SIGNATURE" \
  --arg url "$DOWNLOAD_URL" \
  '{
    version: $version,
    notes: $notes,
    pub_date: $pub_date,
    platforms: {
      "windows-x86_64": {
        signature: $signature,
        url: $url
      }
    }
  }' > "$MANIFEST_PATH"

echo "==> Artefactos listos:"
echo "    Instalador: $EXE_PATH"
echo "    Firma:      $SIG_PATH"
echo "    Manifiesto: $MANIFEST_PATH"

if $SOLO_COMPILAR; then
  exit 0
fi

TAG="v${VERSION}"

if command -v gh >/dev/null && gh auth status >/dev/null 2>&1; then
  echo "==> Subiendo release $TAG a $REPO con gh..."
  if gh release view "$TAG" --repo "$REPO" >/dev/null 2>&1; then
    gh release upload "$TAG" "$EXE_PATH" "$SIG_PATH" "$MANIFEST_PATH" --repo "$REPO" --clobber
    gh release edit "$TAG" --repo "$REPO" --title "$TAG" --notes "$NOTAS" --draft=false
  else
    gh release create "$TAG" "$EXE_PATH" "$SIG_PATH" "$MANIFEST_PATH" \
      --repo "$REPO" --title "$TAG" --notes "$NOTAS" --draft
    gh release edit "$TAG" --repo "$REPO" --draft=false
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
  PAYLOAD="$(jq -n --arg tag "$TAG" --arg body "$NOTAS" '{tag_name: $tag, name: $tag, body: $body, draft: true, prerelease: false}')"
  RELEASE_JSON="$(auth_curl -X POST "$API/releases" -H "Content-Type: application/json" -d "$PAYLOAD")"
fi

RELEASE_ID="$(jq -r '.id' <<<"$RELEASE_JSON")"
UPLOAD_URL="$(jq -r '.upload_url' <<<"$RELEASE_JSON")"
UPLOAD_BASE="${UPLOAD_URL%\{*}"

subir_asset() {
  local archivo="$1"
  local nombre
  nombre="$(basename "$archivo")"
  local existente
  existente="$(jq -r --arg n "$nombre" '.assets[]? | select(.name == $n) | .id' <<<"$RELEASE_JSON" | head -n1)"
  if [[ -n "$existente" ]]; then
    auth_curl -X DELETE "$API/releases/assets/$existente" >/dev/null
  fi
  echo "==> Subiendo $nombre..."
  auth_curl -X POST "${UPLOAD_BASE}?name=${nombre}" \
    -H "Content-Type: application/octet-stream" \
    --data-binary "@$archivo" >/dev/null
}

subir_asset "$EXE_PATH"
subir_asset "$SIG_PATH"
subir_asset "$MANIFEST_PATH"

echo "==> Publicando release $TAG..."
PUB_PAYLOAD="$(jq -n --arg name "$TAG" --arg body "$NOTAS" '{name: $name, body: $body, draft: false}')"
auth_curl -X PATCH "$API/releases/$RELEASE_ID" -H "Content-Type: application/json" -d "$PUB_PAYLOAD" >/dev/null
echo "==> Release $TAG publicada en https://github.com/$REPO/releases/tag/$TAG"
