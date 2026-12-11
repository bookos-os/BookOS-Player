package com.bookos.player

import com.bookos.player.datos.Cancion
import com.bookos.player.youtube.idListaYouTube
import com.bookos.player.youtube.incorporarCancionesYouTube
import org.junit.Assert.*
import org.junit.Test

class ListasYouTubeTest {
    private fun pista(ruta: String, titulo: String, artista: String) = Cancion(
        1, ruta, titulo, artista, "Álbum", artista, 1, 180000, 1, 2026, 0, "audio/flac")

    @Test fun conserva_las_propias_y_anade_las_novedades_sin_duplicarlas() {
        val propia = pista("/musica/tema.flac", "Canción", "Ana")
        val copia = pista("bookos-youtube://abcdefghijk", "cancion (Official Audio)", "Ana feat. Luis")
        val nueva = pista("bookos-youtube://lmnopqrstuv", "Otra", "Ana")
        val conocidas = mapOf(propia.ruta to propia)
        val resultado = incorporarCancionesYouTube(listOf(propia.ruta), conocidas, listOf(copia, nueva, nueva))
        assertEquals(listOf(propia.ruta, nueva.ruta), resultado)
        assertEquals(resultado, incorporarCancionesYouTube(resultado, conocidas + (nueva.ruta to nueva), listOf(copia, nueva)))
    }

    @Test fun reconoce_la_colaboracion_traducida_como_en_escritorio() {
        val propia = pista("/musica/cancion.flac", "Canción (feat. Luis)", "Ana")
        val remota = pista("bookos-youtube://abcdefghijk", "cancion (con Luis)", "Ana, Luis")
        assertEquals(listOf(propia.ruta), incorporarCancionesYouTube(listOf(propia.ruta), mapOf(propia.ruta to propia), listOf(remota)))
    }

    @Test fun no_borra_una_pista_local_si_desaparece_de_la_lista_remota() {
        val propia = pista("/musica/tema.flac", "Canción", "Ana")
        assertEquals(listOf(propia.ruta), incorporarCancionesYouTube(listOf(propia.ruta), mapOf(propia.ruta to propia), emptyList()))
    }

    @Test fun admite_enlaces_de_music_y_youtube_con_otros_parametros() {
        assertEquals("PLabc_123", idListaYouTube("https://music.youtube.com/playlist?list=PLabc_123&si=compartir"))
        assertEquals("PLabc_123", idListaYouTube("https://www.youtube.com/watch?v=abcdefghijk&list=PLabc_123"))
        assertEquals("PLabc_123", idListaYouTube("PLabc_123"))
    }

    @Test fun rechaza_otros_dominios_y_enlaces_sin_lista() {
        assertNull(idListaYouTube("https://youtube.com.otro.example/playlist?list=PLabc"))
        assertNull(idListaYouTube("https://music.youtube.com/watch?v=abcdefghijk"))
        assertNull(idListaYouTube("http://music.youtube.com/playlist?list=PLabc"))
    }
}
