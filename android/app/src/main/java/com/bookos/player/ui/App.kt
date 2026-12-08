package com.bookos.player.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bookos.player.R

private data class Destino(val pantalla: Pantalla, val texto: Int, val icono: Int, val iconoActivo: Int)

private val DESTINOS = listOf(
    Destino(Pantalla.Inicio, R.string.inicio, R.drawable.ic_home, R.drawable.ic_home_relleno),
    Destino(Pantalla.Canciones(), R.string.canciones, R.drawable.ic_music_note, R.drawable.ic_music_note),
    Destino(Pantalla.Albumes, R.string.albumes, R.drawable.ic_album, R.drawable.ic_album_relleno),
    Destino(Pantalla.Artistas, R.string.artistas, R.drawable.ic_person, R.drawable.ic_person_relleno),
    Destino(Pantalla.Biblioteca, R.string.biblioteca, R.drawable.ic_library_music, R.drawable.ic_library_music_relleno),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppBookOS(ui: Interfaz) {
    val ajustes by ui.app.estado.ajustes.collectAsStateWithLifecycle()
    TemaBookOS(ajustes.tema, ajustes.colorDinamico) {
        CompositionLocalProvider(LocalInterfaz provides ui) {
            BackHandler(enabled = ui.reproductorAbierto || ui.pila.size > 1) { ui.atras() }
            // Conserva el desplazamiento de cada pantalla al volver atrás.
            val estados = rememberSaveableStateHolder()
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                Scaffold(
                    snackbarHost = { SnackbarHost(ui.avisos) },
                    bottomBar = {
                        Column {
                            MiniReproductor()
                            val raiz = ui.pila.getOrNull(1)?.takeIf { it in PANTALLAS_RAIZ } ?: Pantalla.Inicio
                            ShortNavigationBar {
                                DESTINOS.forEach { d ->
                                    val activo = raiz == d.pantalla
                                    ShortNavigationBarItem(
                                        selected = activo,
                                        onClick = { ui.ir(d.pantalla) },
                                        icon = { Icono(if (activo) d.iconoActivo else d.icono, null) },
                                        label = { Text(stringResource(d.texto), maxLines = 1) },
                                    )
                                }
                            }
                        }
                    },
                ) { relleno ->
                    Box(Modifier.padding(bottom = relleno.calculateBottomPadding())) {
                        val profundidad = ui.pila.size
                        val fundido = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
                        AnimatedContent(
                            targetState = profundidad to ui.actual,
                            transitionSpec = {
                                // Solo un fundido corto: orienta sin bloquear (escritorio
                                // limita la interfaz a 300 ms y aquí se queda en 220).
                                fadeIn(fundido) togetherWith fadeOut(fundido)
                            },
                            label = "pantalla",
                        ) { (nivel, p) ->
                            estados.SaveableStateProvider("$nivel:$p") { Contenido(p) }
                        }
                    }
                }
            }
            AnimatedVisibility(
                ui.reproductorAbierto,
                enter = slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it },
                exit = slideOutVertically(MaterialTheme.motionScheme.fastSpatialSpec()) { it },
            ) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { ReproductorCompleto() }
            }
            ui.anadirALista?.let { rutas -> DialogoAnadirALista(rutas) { ui.anadirALista = null } }
            ui.detalles?.let { c -> DialogoDetalles(c) { ui.detalles = null } }
        }
    }
}

@Composable
private fun Contenido(p: Pantalla) {
    when (p) {
        Pantalla.Inicio -> PantallaInicio()
        is Pantalla.Canciones -> PantallaCanciones(p.filtro)
        Pantalla.Albumes -> PantallaAlbumes()
        Pantalla.Artistas -> PantallaArtistas()
        Pantalla.Biblioteca -> PantallaBiblioteca()
        Pantalla.Favoritos -> PantallaFavoritos()
        Pantalla.Estadisticas -> PantallaEstadisticas()
        Pantalla.Ajustes -> PantallaAjustes()
        Pantalla.Busqueda -> PantallaBusqueda()
        is Pantalla.Album -> PantallaAlbum(p.id)
        is Pantalla.Artista -> PantallaArtista(p.nombre)
        is Pantalla.Lista -> PantallaLista(p.id)
        Pantalla.YouTube -> PantallaYouTube()
        is Pantalla.ListaYouTube -> PantallaListaYouTube(p.id, p.titulo)
    }
}
