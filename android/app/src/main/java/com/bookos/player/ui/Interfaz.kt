package com.bookos.player.ui

import android.os.Build
import android.view.accessibility.AccessibilityManager
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import com.bookos.player.R
import com.bookos.player.datos.restaurarEnLista
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import com.bookos.player.BookOSApp
import com.bookos.player.datos.Cancion
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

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
    data object DescargasYouTube : Pantalla
    data object AccesoYouTube : Pantalla
    data object YouTube : Pantalla
    data object AcercaDe : Pantalla
    data class ListaYouTube(val id: String, val titulo: String) : Pantalla
}

/** Cómo se llegó a la pantalla actual: decide la animación del cambio. */
enum class DialogoVinculo { ESCANER, CODIGO }

enum class Movimiento { ENTRAR, VOLVER, PESTANA }


/**
 * Navegación y diálogos globales. Una pila propia y no navigation-compose: son
 * doce pantallas sin enlaces profundos, y la biblioteca añadía ~1 MB al APK y
 * una capa de serialización de rutas que aquí no hace falta.
 */
class Interfaz(val app: BookOSApp, val reproductor: Reproductor, navegacion: EstadoNavegacion) {
    val pila = navegacion.pila
    val actual: Pantalla get() = pila.last()
    var movimiento by mutableStateOf(Movimiento.ENTRAR)
    /** Sube cada vez que se toca la pestaña ya activa: sus listas vuelven arriba. */
    var subirArriba by mutableIntStateOf(0)
        private set

    var reproductorAbierto by navegacion.reproductorAbierto
    /** Rutas pendientes de añadir a una lista: abre el diálogo de elegir lista. */
    var anadirALista by mutableStateOf<List<String>?>(null)
    var seleccion by mutableStateOf<Map<String, Cancion>>(emptyMap())
        private set

    fun alternarSeleccion(cancion: Cancion) {
        seleccion = if (cancion.ruta in seleccion) seleccion - cancion.ruta else seleccion + (cancion.ruta to cancion)
    }

    fun salirSeleccion() { seleccion = emptyMap() }

    fun quitarDeLista(id: String, rutas: Set<String>) {
        val original = app.estado.listas.value.firstOrNull { it.id == id } ?: return
        val quitadas = original.rutas.filter { it in rutas }.toSet()
        if (quitadas.isEmpty()) return
        app.estado.editarLista(id) { it.copy(rutas = it.rutas.filterNot(rutas::contains)) }
        avisarConDeshacer(app.resources.getQuantityString(R.plurals.canciones_quitadas, quitadas.size, quitadas.size)) {
            app.estado.editarLista(id) { it.copy(rutas = restaurarEnLista(it.rutas, original.rutas, quitadas)) }
        }
    }

    fun avisarConDeshacer(texto: String, deshacer: () -> Unit) {
        avisos.currentSnackbarData?.dismiss()
        app.ambito.launch {
            if (avisos.showSnackbar(texto, app.getString(R.string.deshacer), withDismissAction = true, duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) deshacer()
        }
    }
    var detalles by mutableStateOf<Cancion?>(null)
    var editar by mutableStateOf<Cancion?>(null)
    /** Mientras se prueba un código con el ordenador: el diálogo enseña el progreso. */
    var vinculando by mutableStateOf(false)
    /** Escáner o código: se abren desde Ajustes y desde YouTube Music, así que viven aquí y no en una pantalla. */
    var dialogoVinculo by mutableStateOf<DialogoVinculo?>(null)
    val avisos = SnackbarHostState()
    /** Lo pone MainActivity: el permiso se pide desde la actividad. */
    var pedirPermiso: () -> Unit = {}
    fun elegirLista(canciones: List<Cancion>) {
        app.estado.registrarRemotas(canciones)
        anadirALista = canciones.map { it.ruta }.distinct()
    }
    var conRedLocal: (() -> Unit) -> Unit = { it() }

    /** Las de la barra inferior, las que elija el usuario: cambiar entre ellas no apila, como en cualquier app de Android. */
    val raices: List<Pantalla> get() = app.estado.ajustes.value.pestanas.map { it.destino().pantalla }

    fun ir(p: Pantalla) {
        salirSeleccion()
        reproductorAbierto = false
        if (p == actual) return
        val raiz = p in raices
        movimiento = if (raiz) Movimiento.PESTANA else Movimiento.ENTRAR
        if (raiz) {
            pila.clear()
            if (p != Pantalla.Inicio) pila += Pantalla.Inicio
        }
        pila += p
    }

    fun pulsarPestana(p: Pantalla) {
        if (p == actual) subirArriba++ else ir(p)
    }

    fun avisar(texto: String) {
        avisos.currentSnackbarData?.dismiss()
        app.ambito.launch { avisos.showSnackbar(texto) }
    }

    fun avisarResultadoLista(nuevas: Int) {
        if (nuevas <= 0) {
            avisar(app.getString(R.string.sin_canciones_nuevas))
            return
        }
        val texto = app.resources.getQuantityString(R.plurals.canciones_anadidas, nuevas, nuevas)
        avisarBreve(texto, 1800)
    }

    /** Para confirmar un gesto: se quita solo enseguida y no tapa el mini reproductor. */
    fun avisarBreve(texto: String, ms: Int = 1000) {
        val accesibilidad = app.getSystemService(AccessibilityManager::class.java)
        val duracion = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && accesibilidad != null) {
            accesibilidad.getRecommendedTimeoutMillis(ms, AccessibilityManager.FLAG_CONTENT_TEXT)
        } else if (accesibilidad?.isTouchExplorationEnabled == true) 4000 else ms
        avisos.currentSnackbarData?.dismiss()
        app.ambito.launch {
            withTimeoutOrNull(duracion.toLong()) {
                avisos.showSnackbar(texto, duration = SnackbarDuration.Indefinite)
            }
        }
    }

    fun atras(): Boolean {
        if (seleccion.isNotEmpty()) { salirSeleccion(); return true }
        if (reproductorAbierto) {
            reproductorAbierto = false
            return true
        }
        if (pila.size <= 1) return false
        movimiento = Movimiento.VOLVER
        pila.removeAt(pila.lastIndex)
        return true
    }
}

/**
 * Lo que tiene que sobrevivir a recrear la actividad (tema, modo de navegación,
 * giro, tamaño de letra): en Interfaz, que se crea en cada onCreate, la app
 * volvía a Inicio con cada cambio de configuración.
 */
class EstadoNavegacion : ViewModel() {
    val pila = mutableStateListOf<Pantalla>(Pantalla.Inicio)
    val reproductorAbierto = mutableStateOf(false)
}

val LocalInterfaz = staticCompositionLocalOf<Interfaz> { error("Sin Interfaz") }
