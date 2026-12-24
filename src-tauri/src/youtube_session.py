import json
import re
from http.cookies import CookieError, SimpleCookie
import sys
import unicodedata

try:
    from requests.exceptions import ConnectionError, Timeout
    from ytmusicapi import YTMusic, setup
    from ytmusicapi.exceptions import YTMusicServerError, YTMusicUserError
except ImportError:
    sys.exit(10)


def cabeceras_sesion(texto):
    if texto.lstrip().startswith("{"):
        datos = json.loads(texto)
        if isinstance(datos, dict) and isinstance(datos.get("cabeceras"), str):
            pegadas = datos["cabeceras"].lstrip()
            datos = json.loads(pegadas if pegadas.startswith("{") else setup(headers_raw=pegadas))
    elif texto.lstrip().lower().startswith("cookie:") and "\n" not in texto.strip():
        datos = {"cookie": texto.split(":", 1)[1].strip()}
    elif "\n" not in texto and "=" in texto and ":" not in texto:
        datos = {"cookie": texto.strip()}
    else:
        datos = json.loads(setup(headers_raw=texto))
    if not isinstance(datos, dict):
        raise ValueError
    permitidas = {"cookie", "user-agent", "x-goog-authuser", "x-goog-visitor-id"}
    cabeceras = {
        clave.lower(): valor for clave, valor in datos.items()
        if clave.lower() in permitidas and isinstance(valor, str)
    }
    cookie = cabeceras.get("cookie", "")
    identificadores = SimpleCookie()
    identificadores.load(cookie.replace('"', ""))
    if "__Secure-3PAPISID" not in identificadores or any("\r" in valor or "\n" in valor for valor in cabeceras.values()):
        raise ValueError
    # ytmusicapi genera el hash de autorización con la cookie en cada solicitud.
    cabeceras.update({
        "authorization": "SAPISIDHASH",
        "x-origin": "https://music.youtube.com",
        "content-type": "application/json",
        "accept": "*/*",
    })
    cabeceras.setdefault("x-goog-authuser", "0")
    return cabeceras


def portada(datos):
    fotos = datos.get("thumbnails") or []
    def prioridad(foto):
        ancho = foto.get("width") or 0
        return ancho < 256, abs(ancho - 256)

    return min(fotos, key=prioridad, default={}).get("url")


def foto_artista(yt, nombre):
    def normalizado(texto):
        return " ".join(unicodedata.normalize("NFKC", texto).casefold().split())

    clave = normalizado(nombre)
    for resultado in yt.search(nombre, filter="artists", limit=3, ignore_spelling=True):
        if normalizado(resultado.get("artist") or "") == clave and (foto := portada(resultado)):
            return foto
    return None


TIPOS_YOUTUBE = {
    "MUSIC_VIDEO_TYPE_ATV": "cancion",
    "MUSIC_VIDEO_TYPE_OMV": "video",
    "MUSIC_VIDEO_TYPE_UGC": "video",
    "MUSIC_VIDEO_TYPE_OFFICIAL_SOURCE_MUSIC": "video",
}


def videoclip(yt, cancion):
    # Una canción de YouTube Music (ATV) es solo audio sobre la portada. La
    # «counterpart» que enlazaba su videoclip ya no llega en /next (comprobado
    # con y sin sesión), así que se busca entre los vídeos uno del mismo
    # artista cuyo título contenga el de la canción; si ninguno encaja, nada.
    def normalizado(texto):
        return " ".join(unicodedata.normalize("NFKC", texto).casefold().split())

    datos = yt.get_song(cancion).get("videoDetails") or {}
    titulo, autor = normalizado(datos.get("title", "")), normalizado(datos.get("author", ""))
    if not titulo or not autor:
        return None
    for video in yt.search(f"{autor} {titulo}", filter="videos", limit=5):
        artistas = [normalizado(artista.get("name") or "") for artista in video.get("artists") or []]
        if titulo in normalizado(video.get("title") or "") and any(
            artista and (artista in autor or autor in artista) for artista in artistas
        ):
            return video.get("videoId")
    return None


def alternativas(yt, pedido):
    # Cuando YouTube retira la subida enlazada en la lista (o le pone límite de
    # edad), la misma canción suele seguir en otra: un álbum, un recopilatorio
    # o el canal del artista. Se acepta si lleva el título y el artista, y si
    # dura lo mismo que la original: así se caen los slowed, loops y covers.
    def palabras(texto):
        texto = unicodedata.normalize("NFKC", texto or "").casefold()
        return " ".join(re.sub(r"[^\w]+", " ", texto).split())

    # «(con evok3r)», «(From "…")»: cada subida pone el apellido a su manera.
    titulo = palabras(re.sub(r"\s*[(\[][^)\]]*[)\]]", "", pedido.get("titulo") or ""))
    # La lista puede traer varios artistas; basta con que coincida el primero.
    artista = palabras((pedido.get("artista") or "").split(",")[0])
    if not titulo:
        return []
    # Con filter="songs"/"videos" la búsqueda anónima volvía vacía (ytmusicapi
    # del venv, noviembre 2026); sin filtro llegan ~30 resultados mezclados.
    resultados = [r for r in yt.search(f"{artista} {titulo}") if r.get("resultType") in ("song", "video")]
    resultados.sort(key=lambda r: r["resultType"] != "song")
    duracion = next((r.get("duration_seconds") for r in resultados if r.get("videoId") == pedido.get("id")), None)
    # Si la original ya no sale en la búsqueda no hay duración con la que
    # comparar; entonces se descartan por nombre las versiones derivadas.
    derivadas = {"slowed", "reverb", "sped", "nightcore", "8d", "lofi", "lo fi", "remix", "cover",
                 "loop", "hour", "1h", "mashup", "instrumental", "karaoke", "acapella"}
    original = f" {palabras(pedido.get('titulo'))} "
    encontrados = []
    for resultado in resultados:
        identificador = resultado.get("videoId")
        nombre = f" {palabras(resultado.get('title'))} "
        artistas = " ".join(palabras(a.get("name")) for a in resultado.get("artists") or [])
        segundos = resultado.get("duration_seconds")
        if (
            identificador and identificador != pedido.get("id") and identificador not in encontrados
            and f" {titulo} " in nombre
            and (not artista or artista in artistas or f" {artista} " in nombre)
            and (duracion is None or (segundos is not None and abs(segundos - duracion) <= 8))
            and not any(f" {d} " in nombre and f" {d} " not in original for d in derivadas)
        ):
            encontrados.append(identificador)
    return encontrados[:3]


def pistas(entradas):
    return [
        {
            "id": pista["videoId"],
            "title": pista.get("title") or pista["videoId"],
            "artist": ", ".join(
                artista["name"] for artista in (pista.get("artists") or []) if artista.get("name")
            ) or None,
            "album": (pista.get("album") or {}).get("name"),
            "artwork": portada(pista),
            "tipo_youtube": TIPOS_YOUTUBE.get(
                pista.get("videoType"), {"song": "cancion", "video": "video"}.get(pista.get("resultType"))
            ),
            "explicit": bool(pista.get("isExplicit")),
        }
        for pista in entradas if pista.get("videoId")
    ]


def buscar(yt, consulta):
    vistos = set()
    resultados = []
    for pista in pistas(r for r in yt.search(consulta) if r.get("resultType") in ("song", "video")):
        if pista["id"] not in vistos:
            vistos.add(pista["id"])
            resultados.append(pista)
    return resultados[:20]


def estado_http(error):
    return str(error).partition(":")[0].removeprefix("Server returned HTTP ")


def leer_lista(identificador, titulo, cargar, miniatura=None):
    try:
        contenido = cargar()
        return {
            "id": identificador,
            "title": contenido.get("title") or titulo,
            "artwork": miniatura or portada(contenido),
            "entries": pistas(contenido["tracks"]),
        }
    except YTMusicServerError as error:
        if estado_http(error) in ("401", "429"):
            raise
    except (KeyError, IndexError, TypeError, AttributeError, ValueError):
        pass
    # Algunas listas llegan con otro tipo de estante. Una respuesta que no se
    # pudo leer debe conservar la copia local, igual que una lista inaccesible.
    return {"id": identificador, "title": titulo, "artwork": miniatura, "entries": None}


def biblioteca(yt, idioma):
    resumen = yt.get_library_playlists(limit=None)
    listas = [
        leer_lista("library", "Tu biblioteca" if idioma == "es" else "Your library",
                   lambda: {"tracks": yt.get_library_songs(limit=None)}),
        leer_lista("LM", "Me gusta en YouTube Music" if idioma == "es" else "Liked on YouTube Music",
                   lambda: {**yt.get_playlist("LM", limit=None), "title": None}),
    ]
    for lista in resumen:
        identificador = lista.get("playlistId")
        # RDPN es el feed automático de episodios de pódcast de YouTube Music.
        if not identificador or identificador.removeprefix("VL") in ("LM", "RDPN"):
            continue
        listas.append(leer_lista(identificador, lista["title"],
                                 lambda: yt.get_playlist(identificador, limit=None), portada(lista)))
    return listas


def principal():
    texto = sys.stdin.read()
    accion = sys.argv[1]
    if accion == "anadir":
        pedido = json.loads(texto)
        texto = pedido["sesion"]
    if accion == "artista":
        return foto_artista(YTMusic(language=sys.argv[2]), texto)
    if accion == "alternativas":
        return alternativas(YTMusic(language=sys.argv[2]), json.loads(texto))
    if accion == "video":
        return videoclip(YTMusic(language=sys.argv[2]), texto.strip())
    if accion == "buscar":
        return buscar(YTMusic(language=sys.argv[2]), texto)
    try:
        cabeceras = cabeceras_sesion(texto)
    except (CookieError, TypeError, ValueError, YTMusicUserError):
        sys.exit(11)
    yt = YTMusic(auth=json.dumps(cabeceras), language=sys.argv[2])
    if accion == "anadir":
        resultado = yt.add_playlist_items(pedido["lista"], videoIds=pedido["videos"])
        return isinstance(resultado, dict) and resultado.get("status") == "STATUS_SUCCEEDED"
    if accion == "verificar":
        yt.get_library_playlists(limit=1)
        return cabeceras
    return biblioteca(yt, sys.argv[2])


if __name__ == "__main__":
    try:
        print(json.dumps(principal()))
    except YTMusicUserError:
        sys.exit(11)
    except (ConnectionError, Timeout):
        sys.exit(13)
    except YTMusicServerError as error:
        sys.exit({"401": 11, "403": 11, "429": 14}.get(estado_http(error), 12))
    except Exception:
        sys.exit(12)
