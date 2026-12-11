package com.bookos.player

import com.bookos.player.datos.Cancion
import com.bookos.player.datos.OrdenLista
import com.bookos.player.datos.cancionesDeLista
import com.bookos.player.datos.restaurarEnLista
import org.junit.Assert.*
import org.junit.Test

class ListasInteraccionTest {
    private fun pista(titulo: String, artista: String, duracion: Long) = Cancion(
        1, titulo, titulo, artista, "Álbum", artista, 1, duracion, 1, 2026, 0, "audio/flac")

    @Test fun busca_por_titulo_y_artista_sin_distinguir_acentos() {
        val cancion = pista("Árbol", "Lucía", 2000)
        assertEquals(listOf(cancion), cancionesDeLista(listOf(cancion), "LUCIA", OrdenLista.ORIGINAL))
        assertEquals(listOf(cancion), cancionesDeLista(listOf(cancion), "arbol", OrdenLista.ORIGINAL))
        assertTrue(cancionesDeLista(listOf(cancion), "otra", OrdenLista.ORIGINAL).isEmpty())
    }

    @Test fun ordenar_no_modifica_la_lista_original() {
        val canciones = listOf(pista("Zeta", "Ana", 1000), pista("Árbol", "Luis", 3000))
        assertEquals(listOf("Árbol", "Zeta"), cancionesDeLista(canciones, "", OrdenLista.TITULO).map { it.titulo })
        assertEquals(listOf("Ana", "Luis"), cancionesDeLista(canciones, "", OrdenLista.ARTISTA).map { it.artista })
        assertEquals(listOf(3000L, 1000L), cancionesDeLista(canciones, "", OrdenLista.DURACION).map { it.duracionMs })
        assertEquals("Zeta", canciones.first().titulo)
        assertEquals(canciones.reversed(), cancionesDeLista(canciones, "", OrdenLista.ULTIMAS))
    }

    @Test fun deshacer_recupera_posiciones_sin_perder_nuevas_canciones() {
        val originales = listOf("a", "b", "c", "d")
        assertEquals(listOf("a", "b", "c", "d", "nueva"), restaurarEnLista(listOf("a", "c", "nueva"), originales, setOf("b", "d")))
    }

    @Test fun deshacer_dos_veces_no_duplica_canciones() {
        val restaurada = restaurarEnLista(listOf("c"), listOf("a", "b", "c"), setOf("a", "b"))
        assertEquals(listOf("a", "b", "c"), restaurarEnLista(restaurada, listOf("a", "b", "c"), setOf("a", "b")))
    }
}
