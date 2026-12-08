package com.bookos.player.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.bookos.player.BookOSApp
import com.bookos.player.datos.Cancion
import kotlinx.coroutines.launch

/** Filtros de la lista de canciones que abren las fichas de Inicio y Ajustes. */
enum class Filtro { RECIENTES, SIN_ESCUCHAR, TOP_MES, DUPLICADOS }

sealed interface Pantalla {
    data object Inicio : Pantalla
    data class Canciones(val filtro: Filtro? = null) : Pantalla
    data object Albumes : Pantalla
    data object Artistas : Pantalla
    data object Biblioteca : Pantalla
    data object Favoritos : Pantalla
    data object Estadisticas : Pantalla
    data object Ajustes : Pantalla
    data object Busqueda : Pantalla
    data class Album(val id: Long) : Pantalla
    data class Artista(val nombre: String) : Pantalla
    data class Lista(val id: String) : Pantalla
    data object YouTube : Pantalla
    data class ListaYouTube(val id: String, val titulo: String) : Pantalla
}

/** Las cinco de la barra inferior: cambiar entre ellas no apila, como en cualquier app de Android. */
val PANTALLAS_RAIZ = listOf(Pantalla.Inicio, Pantalla.Canciones(), Pantalla.Albumes, Pantalla.Artistas, Pantalla.Biblioteca)

/**
 * Navegación y diálogos globales. Una pila propia y no navigation-compose: son
 * doce pantallas sin enlaces profundos, y la biblioteca añadía ~1 MB al APK y
 * una capa de serialización de rutas que aquí no hace falta.
 */
class Interfaz(val app: BookOSApp, val reproductor: Reproductor) {
    val pila = mutableStateListOf<Pantalla>(Pantalla.Inicio)
    val actual: Pantalla get() = pila.last()

    var reproductorAbierto by mutableStateOf(false)
    /** Rutas pendientes de añadir a una lista: abre el diálogo de elegir lista. */
    var anadirALista by mutableStateOf<List<String>?>(null)
    var detalles by mutableStateOf<Cancion?>(null)
    /** Mientras se prueba un código con el ordenador: el diálogo enseña el progreso. */
    var vinculando by mutableStateOf(false)
    val avisos = SnackbarHostState()
    /** Lo pone MainActivity: el permiso se pide desde la actividad. */
    var pedirPermiso: () -> Unit = {}

    fun ir(p: Pantalla) {
        reproductorAbierto = false
        if (p == actual) return
        if (p in PANTALLAS_RAIZ) {
            pila.clear()
            if (p != Pantalla.Inicio) pila += Pantalla.Inicio
        }
        pila += p
    }

    fun avisar(texto: String) {
        avisos.currentSnackbarData?.dismiss()
        app.ambito.launch { avisos.showSnackbar(texto) }
    }

    fun atras(): Boolean {
        if (reproductorAbierto) {
            reproductorAbierto = false
            return true
        }
        if (pila.size <= 1) return false
        pila.removeAt(pila.lastIndex)
        return true
    }
}

val LocalInterfaz = staticCompositionLocalOf<Interfaz> { error("Sin Interfaz") }
