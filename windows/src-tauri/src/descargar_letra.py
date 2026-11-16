import json
import re
import sys
import unicodedata
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode
from urllib.request import Request, urlopen

CABECERAS = {"User-Agent": "BookOS Player (https://github.com/bookos-os/BookOS-Player)"}

# Adornos de los títulos de YouTube que LRCLIB nunca tiene: «(Official Video)»,
# «[SFM]», «(feat. …)», «| (The Coffin of …)», «~».
ADORNOS = re.compile(
    r"\s*(?:[(\[][^)\]]*(?:official|video|audio|lyric|letra|visuali[sz]er|feat\.?|ft\.|sfm|mv|hd|4k)[^)\]]*[)\]]"
    r"|\[[^\]]*\]|\|.*$|~+\s*$)",
    re.IGNORECASE,
)


def consultar(ruta, parametros):
    peticion = Request(f"https://lrclib.net/api/{ruta}?" + urlencode(parametros), headers=CABECERAS)
    try:
        with urlopen(peticion, timeout=15) as respuesta:
            return json.loads(respuesta.read(4 * 1024 * 1024))
    except HTTPError as error:
        if error.code == 404:
            return None
        raise


def normalizado(texto):
    return " ".join(unicodedata.normalize("NFKC", texto).casefold().split())


def limpiar_titulo(titulo, artistas):
    limpio = ADORNOS.sub("", titulo).strip()
    # «Artista - Canción» en el título de muchos vídeos.
    if " - " in limpio:
        delante, detras = limpio.split(" - ", 1)
        if any(normalizado(a) in normalizado(delante) or normalizado(delante) in normalizado(a) for a in artistas):
            limpio = detras
    return ADORNOS.sub("", limpio).strip() or titulo


def buscar(titulo, artista, duracion):
    # La coincidencia exacta de /api/get falla con títulos de YouTube y con
    # varios artistas en uno («A, B, C»). Se busca por el título limpio y el
    # primer artista, y se exige que algún artista coincida y, si se conoce,
    # que la duración no se aleje más de 3 s: con más margen entraban versiones
    # distintas (remix, slowed) con la letra desfasada.
    artistas = [a.strip() for a in artista.split(",") if a.strip()] or [artista]
    nombre = limpiar_titulo(titulo, artistas)
    resultados = consultar("search", {"track_name": nombre, "artist_name": artistas[0]}) or []
    if not resultados:
        resultados = consultar("search", {"q": f"{artistas[0]} {nombre}"}) or []
    # «FNAF: The Ultimate Fright»: el prefijo es la franquicia, no el título.
    if not resultados and ":" in nombre:
        resultados = consultar("search", {"track_name": nombre.rsplit(":", 1)[1].strip(), "artist_name": artistas[0]}) or []
    buscados = [normalizado(a) for a in artistas]
    for resultado in resultados:
        letra = resultado.get("syncedLyrics")
        suyo = normalizado(resultado.get("artistName") or "")
        if not letra or not any(a in suyo or suyo in a for a in buscados if a and suyo):
            continue
        if duracion and abs(float(resultado.get("duration") or 0) - float(duracion)) > 3:
            continue
        return letra.strip()
    return ""


def descargar(titulo, artista, album, duracion):
    parametros = {"track_name": titulo, "artist_name": artista}
    if album:
        parametros["album_name"] = album
    if duracion:
        parametros["duration"] = duracion
    exacta = consultar("get", parametros)
    letra = exacta and exacta.get("syncedLyrics")
    return letra.strip() if letra else buscar(titulo, artista, duracion)


if __name__ == "__main__":
    try:
        sys.stdout.buffer.write(descargar(*sys.argv[1:]).encode("utf-8"))
    except (URLError, TimeoutError, ValueError) as error:
        sys.exit(f"No se pudo consultar LRCLIB: {error}")
