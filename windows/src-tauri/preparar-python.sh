#!/usr/bin/env bash
# Prepara el Python que va dentro del instalador de Windows, para que el
# usuario no tenga que instalar Python, ytmusicapi ni yt-dlp por su cuenta.
# Usa la distribución «embeddable» de python.org: un zip que funciona desde
# su carpeta sin instalar nada ni tocar el registro.
# Se ejecuta una vez desde Linux, antes de `cargo tauri build`.
set -euo pipefail

VERSION=3.14.10
cd "$(dirname "$0")"
rm -rf python
mkdir python
curl -fsSL "https://www.python.org/ftp/python/$VERSION/python-$VERSION-embed-amd64.zip" -o python/embed.zip
python3 -m zipfile -e python/embed.zip python/
rm python/embed.zip

# Los dos son Python puro (y sus dependencias tienen ruedas py3-none-any),
# así que pip los puede instalar para Windows desde Linux.
python3 -m pip install --quiet --disable-pip-version-check \
    --platform win_amd64 --python-version "${VERSION%.*}" --only-binary=:all: \
    --target python/Lib/site-packages ytmusicapi yt-dlp

# La versión embeddable ignora PYTHONPATH y solo mira las rutas de su ._pth.
echo 'Lib\site-packages' >> python/python3*._pth
echo "Python $VERSION listo en $(pwd)/python"

# yt-dlp necesita ffmpeg y ffprobe para --extract-audio y --embed-metadata:
# sin ellos baja el audio y luego falla con «ffprobe and ffmpeg not found».
# Compilación «shared» para que los dos .exe compartan las DLL (con la
# estática serían ~170 MB por duplicado) y LGPL, que basta para AAC y Opus.
FFMPEG=ffmpeg-n9.0-latest-win64-lgpl-shared-9.0
curl -fsSL "https://github.com/BtbN/FFmpeg-Builds/releases/download/latest/$FFMPEG.zip" -o ffmpeg.zip
python3 -m zipfile -e ffmpeg.zip ffmpeg-tmp/
rm ffmpeg.zip
rm -f bin/*.exe bin/*.dll
cp ffmpeg-tmp/$FFMPEG/bin/{ffmpeg,ffprobe}.exe ffmpeg-tmp/$FFMPEG/bin/*.dll bin/
rm -rf ffmpeg-tmp
echo "ffmpeg listo en $(pwd)/bin"
