package com.bookos.player.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.EaseInCubic
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException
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
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.onSizeChanged

/** Lo que ocupan abajo la barra y el minirreproductor flotantes: las listas lo dejan libre al final. */
val LocalRellenoInferior = compositionLocalOf { 0.dp }

/** La pantalla que se está componiendo; durante una transición conviven dos. */
val LocalPantalla = compositionLocalOf<Pantalla> { Pantalla.Inicio }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppBookOS(ui: Interfaz) {
    val ajustes by ui.app.estado.ajustes.collectAsStateWithLifecycle()
    TemaBookOS(ajustes.tema, ajustes.colorDinamico) {
        CompositionLocalProvider(LocalInterfaz provides ui) {
            // Conserva el desplazamiento de cada pantalla al volver atrás.
            val estados = rememberSaveableStateHolder()
            val clave = ui.pila.size to ui.actual
            // Transición que se puede llevar a mano: el gesto atrás predictivo la
            // arrastra hacia la pantalla anterior mientras el dedo se mueve.
            val transicion = remember { SeekableTransitionState(clave) }
            LaunchedEffect(clave) { transicion.animateTo(clave) }
            val anterior = ui.pila.getOrNull(ui.pila.lastIndex - 1)
            PredictiveBackHandler(enabled = anterior != null && !ui.reproductorAbierto) { gesto ->
                val destino = (ui.pila.size - 1) to (anterior ?: return@PredictiveBackHandler)
                ui.movimiento = Movimiento.VOLVER
                try {
                    gesto.collect { e -> transicion.seekTo(e.progress, destino) }
                    ui.atras()
                } catch (e: CancellationException) {
                    // Al cancelar el gesto, el manejador cancela también esta
                    // corrutina (onBackCancelled cancela el Job): sin NonCancellable
                    // la página se quedaría a medio camino.
                    withContext(NonCancellable) { transicion.animateTo(transicion.currentState) }
                    throw e
                }
            }
            // Después del predictivo: el último registrado manda, y el reproductor
            // abierto se cierra antes de tocar la pila.
            BackHandler(enabled = ui.reproductorAbierto) { ui.atras() }
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                val densidad = LocalDensity.current
                var altoInferior by remember { mutableStateOf(0.dp) }
                Box(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalRellenoInferior provides altoInferior) {
                    Box(Modifier.fillMaxSize()) {
                        val espacial = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
                        val escala = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
                        // Fundidos escalonados del patrón de Material (eje compartido y
                        // fundido cruzado): la saliente se va en 90 ms y la entrante
                        // aparece de 90 a 300. Con los resortes del esquema las dos
                        // páginas se veían a medias a la vez (capturado con las
                        // animaciones del emulador a ×10).
                        val efectos = tween<Float>(durationMillis = 210, delayMillis = 90)
                        val efectosRapidos = tween<Float>(durationMillis = 90)
                        rememberTransition(transicion).AnimatedContent(
                            transitionSpec = {
                                // Desplazamientos de un octavo del ancho, no de la pantalla
                                // entera: orientan (adelante, atrás) sin que la página viaje.
                                when (ui.movimiento) {
                                    Movimiento.ENTRAR ->
                                        (slideInHorizontally(espacial) { it / 8 } + fadeIn(efectos)) togetherWith
                                            (slideOutHorizontally(espacial) { -it / 8 } + fadeOut(efectosRapidos))
                                    // La que se va encoge por encima de la anterior, como el
                                    // gesto atrás del sistema. Todo dura lo mismo porque el
                                    // gesto predictivo arrastra la transición por fracciones:
                                    // con el fundido de 90 ms, a un tercio del gesto la página
                                    // ya había desaparecido sin llegar a verse encoger. La
                                    // curva de aceleración la mantiene visible hasta el final.
                                    Movimiento.VOLVER ->
                                        ((slideInHorizontally(tween(300)) { -it / 8 } + fadeIn(tween(300))) togetherWith
                                            (scaleOut(tween(300), targetScale = 0.9f) + fadeOut(tween(300, easing = EaseInCubic))))
                                            .apply { targetContentZIndex = -1f }
                                    Movimiento.PESTANA ->
                                        (fadeIn(efectos) + scaleIn(escala, initialScale = 0.94f)) togetherWith fadeOut(efectosRapidos)
                                }
                            },
                        ) { (nivel, p) ->
                            CompositionLocalProvider(LocalPantalla provides p) {
                                estados.SaveableStateProvider("$nivel:$p") { Contenido(p) }
                            }
                        }
                    }
                    }
                    // El contenido pasa por debajo de la barra: un degradado del fondo
                    // lo apaga ahí para que el texto no se cruce con los iconos.
                    val fondo = MaterialTheme.colorScheme.surface
                    Box(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(altoInferior + 24.dp)
                            .background(Brush.verticalGradient(listOf(fondo.copy(alpha = 0f), fondo.copy(alpha = 0.92f), fondo))),
                    )
                    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                        SnackbarHost(ui.avisos)
                        Column(
                            Modifier
                                .onSizeChanged { altoInferior = with(densidad) { it.height.toDp() } }
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp)
                                .padding(bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MiniReproductor()
                            val raiz = ui.pila.getOrNull(1)?.takeIf { it in ui.raices } ?: Pantalla.Inicio
                            BarraFlotante(ajustes.pestanas, raiz, ui::pulsarPestana)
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
            ui.editar?.let { c -> HojaEditar(c) { ui.editar = null } }
            when (ui.dialogoVinculo) {
                DialogoVinculo.ESCANER -> EscanerQr { ui.dialogoVinculo = null }
                DialogoVinculo.CODIGO -> DialogoCodigo { ui.dialogoVinculo = null }
                null -> {}
            }
            val aviso by ui.app.actualizador.aviso.collectAsStateWithLifecycle()
            aviso?.let { AvisoActualizacion(it) { ui.app.actualizador.cerrarAviso() } }
        }
    }
}

@Composable
private fun Contenido(p: Pantalla) {
    when (p) {
        Pantalla.AcercaDe -> PantallaAcercaDe()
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
