from pathlib import Path
import runpy
import unittest

from ytmusicapi.exceptions import YTMusicServerError

conector = runpy.run_path(
    str(Path(__file__).resolve().parents[1] / "src" / "youtube_session.py")
)
biblioteca = conector["biblioteca"]


class CuentaDePrueba:
    def __init__(self):
        self.consultadas = []

    def get_library_playlists(self, limit):
        return [
            {"playlistId": "VLRDPN", "title": "Episodios nuevos"},
            {"playlistId": "PLincompatible", "title": "Lista incompatible"},
            {"playlistId": "PLcanciones", "title": "Lista de canciones"},
        ]

    def get_library_songs(self, limit):
        return []

    def get_playlist(self, identificador, limit):
        self.consultadas.append(identificador)
        if identificador == "PLincompatible":
            raise KeyError("musicPlaylistShelfRenderer")
        return {"tracks": [{"videoId": "abcdefghijk", "title": "Canción"}]}


class PruebasDeBiblioteca(unittest.TestCase):
    def test_busqueda_conserva_canciones_y_videos_sin_duplicar(self):
        class BusquedaDePrueba:
            def search(self, consulta):
                return [
                    {"resultType": "album", "title": consulta},
                    {"resultType": "song", "videoId": "abcdefghijk", "title": "Canción"},
                    {"resultType": "video", "videoId": "abcdefghijk", "title": "Duplicada"},
                    {"resultType": "video", "videoId": "lmnopqrstuv", "title": "Vídeo"},
                ]

        resultados = conector["buscar"](BusquedaDePrueba(), "Consulta")
        self.assertEqual([pista["title"] for pista in resultados], ["Canción", "Vídeo"])

    def test_distingue_pistas_de_album_y_videoclips_y_conserva_el_desconocido(self):
        entradas = [
            {"videoId": "abcdefghijk", "videoType": tipo}
            for tipo in ("MUSIC_VIDEO_TYPE_ATV", "MUSIC_VIDEO_TYPE_OMV", "MUSIC_VIDEO_TYPE_UGC", None)
        ]
        tipos = [pista["tipo_youtube"] for pista in conector["pistas"](entradas)]
        self.assertEqual(tipos, ["cancion", "video", "video", None])

    def test_conserva_miniaturas_sin_elegir_la_imagen_mas_pesada(self):
        miniaturas = [
            {"width": 120, "url": "pequeña"},
            {"width": 360, "url": "media"},
            {"width": 1200, "url": "grande"},
        ]
        pista, = conector["pistas"]([{"videoId": "abcdefghijk", "thumbnails": miniaturas}])
        self.assertEqual(pista["artwork"], "media")

    def test_foto_artista_exige_que_coincida_el_nombre(self):
        class BusquedaDePrueba:
            def search(self, nombre, **opciones):
                return [
                    {"artist": "El Grupo Tributo", "thumbnails": [{"url": "tributo"}]},
                    {"artist": "El Grupo", "thumbnails": [{"url": "original"}]},
                ]

        self.assertEqual(conector["foto_artista"](BusquedaDePrueba(), " el grupo "), "original")
        self.assertIsNone(conector["foto_artista"](BusquedaDePrueba(), "Otro"))

    def test_omite_episodios_y_continua_despues_de_una_lista_incompatible(self):
        cuenta = CuentaDePrueba()
        listas = {lista["id"]: lista["entries"] for lista in biblioteca(cuenta, "es")}
        self.assertEqual(cuenta.consultadas, ["LM", "PLincompatible", "PLcanciones"])
        self.assertEqual(listas["library"], [])
        self.assertIsNone(listas["PLincompatible"])
        self.assertEqual(listas["PLcanciones"][0]["id"], "abcdefghijk")

    def test_detiene_la_consulta_al_alcanzar_el_limite_del_servicio(self):
        class CuentaLimitada(CuentaDePrueba):
            def get_playlist(self, identificador, limit):
                raise YTMusicServerError("Server returned HTTP 429: Too Many Requests.")

        with self.assertRaises(YTMusicServerError):
            biblioteca(CuentaLimitada(), "es")


if __name__ == "__main__":
    unittest.main()
