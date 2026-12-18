package com.bookos.player.ui

import android.app.Activity
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.util.VelocityTracker
import android.content.ContextWrapper
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.MediaRouter2
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.key
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.math.PI
import kotlin.math.sin
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.material3.SliderState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.unit.DpSize
import androidx.compose.material3.SliderDefaults
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.material3.FilledIconToggleButton
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.core.content.ContextCompat
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material3.Slider
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import kotlinx.coroutines.Job
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.bookos.player.R
import com.bookos.player.datos.Cancion
import com.bookos.player.datos.EstadoBiblioteca
import com.bookos.player.datos.Letra
import com.bookos.player.datos.Letras
import com.bookos.player.datos.Texto
import com.bookos.player.reproduccion.ModoTemporizador
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.scaleIn
import com.bookos.player.vinculo.Videoclip
import com.bookos.player.youtube.AudioYouTube
import java.io.IOException

private const val PERIODO_ONDA_SEGUNDOS = 2.4f

/** Posición de reproducción mientras el componente está en pantalla. */
@Composable
private fun rememberPosicion(reproduciendo: Boolean, intervaloMs: Long = if (reproduciendo) 250L else 1000L): State<Long> {
    val rep = LocalInterfaz.current.reproductor
    return produceState(rep.posicionMs, intervaloMs) {
        while (true) {
            value = rep.posicionMs
            // En pausa basta con refrescar de vez en cuando (por si se busca
            // desde la notificación); sonando, cuatro veces por segundo.
            delay(intervaloMs)
        }
    }
}

@Composable
fun cancionActual(): Cancion? {
    val ui = LocalInterfaz.current
    val estado by ui.reproductor.estado.collectAsStateWithLifecycle()
    val bib by ui.app.biblioteca.flujo.collectAsStateWithLifecycle()
    return estado.ruta?.let { (bib as? EstadoBiblioteca.Lista)?.porRuta?.get(it) ?: estado.remotas[it] }
}

// ── Mini reproductor ───────────────────────────────────────────────────────
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MiniReproductor(modifier: Modifier = Modifier) {
    val ui = LocalInterfaz.current
    val estado by ui.reproductor.estado.collectAsStateWithLifecycle()
    val c = cancionActual() ?: return
    val posicion = rememberPosicion(estado.reproduciendo)
    val trazoProgreso = with(LocalDensity.current) { Stroke(3.dp.toPx(), cap = StrokeCap.Round) }
    val umbral = with(LocalDensity.current) { 72.dp.toPx() }
    val velocidad = with(LocalDensity.current) { 400.dp.toPx() }
    var desplazamiento by remember { mutableFloatStateOf(0f) }
    var subida by remember { mutableFloatStateOf(0f) }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            // Un solo detector que fija el eje con el primer movimiento: con uno
            // horizontal y otro vertical por separado, subir pedía 36 dp lentos y
            // un golpe rápido hacia arriba no abría nada. Va antes del graphicsLayer
            // para medir en coordenadas de la pantalla y no de la tarjeta que se mueve.
            .pointerInput(Unit) {
                val seguidor = VelocityTracker()
                var vertical: Boolean? = null
                var dy = 0f
                fun soltar() {
                    desplazamiento = 0f
                    subida = 0f
                    vertical = null
                }
                detectDragGestures(
                    onDragStart = { seguidor.resetTracking(); dy = 0f },
                    onDragEnd = {
                        val v = seguidor.calculateVelocity()
                        when (vertical) {
                            true -> if (dy < -umbral / 3 || v.y < -velocidad) ui.reproductorAbierto = true
                            false -> when {
                                desplazamiento > umbral || v.x > velocidad * 2 -> ui.reproductor.anterior()
                                desplazamiento < -umbral || v.x < -velocidad * 2 -> ui.reproductor.siguiente()
                            }
                            null -> {}
                        }
                        soltar()
                    },
                    onDragCancel = { soltar() },
                ) { cambio, d ->
                    seguidor.addPosition(cambio.uptimeMillis, cambio.position)
                    if (vertical == null) vertical = abs(d.y) > abs(d.x)
                    if (vertical == true) {
                        dy += d.y
                        subida = (dy / 3).coerceIn(-umbral / 3, 0f)
                    } else desplazamiento += d.x
                }
            }
            .graphicsLayer {
                translationX = desplazamiento
                translationY = subida
                alpha = 1f - (abs(desplazamiento) / (umbral * 4)).coerceAtMost(0.5f)
            },
        onClick = { ui.reproductorAbierto = true },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        // Misma elevación que la barra flotante de debajo: se leen como una pareja.
        shadowElevation = 6.dp,
    ) {
        Row(Modifier.height(64.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Caratula(c, Modifier.size(48.dp).caratulaCompartida(), LADO_LISTA, FormaCaratula)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text(c.titulo, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (estado.cargando) stringResource(R.string.preparando_audio) else c.artista,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // El progreso, en un anillo alrededor del botón: como línea al borde de
            // la tarjeta cruzaba la carátula y el texto. Cargando, el anillo deja
            // sitio al indicador de carga.
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                if (estado.cargando) LoadingIndicator(Modifier.size(48.dp))
                else CircularWavyProgressIndicator(
                    progress = { if (estado.duracionMs > 0) (posicion.value.toFloat() / estado.duracionMs).coerceIn(0f, 1f) else 0f },
                    modifier = Modifier.size(44.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                    stroke = trazoProgreso,
                    trackStroke = trazoProgreso,
                    gapSize = 3.dp,
                    amplitude = { if (estado.reproduciendo) 1f else 0f },
                    waveSpeed = if (estado.reproduciendo) {
                        WavyProgressIndicatorDefaults.CircularWavelength / PERIODO_ONDA_SEGUNDOS
                    } else 0.dp,
                )
                BotonReproducir(
                    estado.reproduciendo,
                    stringResource(if (estado.reproduciendo) R.string.pausa else R.string.reproducir),
                    alPulsar = { ui.reproductor.alternar() },
                    glifo = 20.dp,
                )
            }
            BotonSalto(R.drawable.ic_skip_next_relleno, stringResource(R.string.siguiente), adelante = true, alPulsar = { ui.reproductor.siguiente() }, glifo = 24.dp)
        }
    }
}

// ── Reproductor a pantalla completa ─────────────────────────────────────────
/** Lo que ocupa el hueco de la carátula. La cola y la letra se abren ahí para no tapar nunca los controles. */
private enum class Vista { PORTADA, LETRA, COLA }

private sealed interface CargaVideoclip {
    data object Cargando : CargaVideoclip
    data object NoDisponible : CargaVideoclip
    data object Error : CargaVideoclip
    data class Listo(val clip: Videoclip) : CargaVideoclip
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ReproductorCompleto() {
    val ui = LocalInterfaz.current
    val estado by ui.reproductor.estado.collectAsStateWithLifecycle()
    val temporizador by ui.app.temporizador.modo.collectAsStateWithLifecycle()
    val c = cancionActual()
    var vista by remember { mutableStateOf(Vista.PORTADA) }
    var enVideo by remember(c?.ruta) { mutableStateOf(false) }
    var menuTemporizador by remember { mutableStateOf(false) }
    var videoAmpliado by remember(c?.ruta) { mutableStateOf(false) }
    var intentoVideo by remember(c?.ruta) { mutableIntStateOf(0) }
    val esquema = MaterialTheme.colorScheme
    val descargas by ui.app.descargasYouTube.disponibles.collectAsStateWithLifecycle()
    val biblioteca by ui.app.biblioteca.flujo.collectAsStateWithLifecycle()
    val idVideo = c?.let { cancion ->
        if (cancion.uriRemota == null) ui.app.sincronizador.idCancionCopiada(cancion.ruta)
        else cancion.ruta.removePrefix("bookos-youtube://").takeIf { id ->
            AudioYouTube.ID_VIDEO.matches(id) && (id in descargas ||
                ui.app.sincronizador.rutasPosibles(id).any { it in (biblioteca as? EstadoBiblioteca.Lista)?.porRuta.orEmpty() })
        }
    }
    var cargaVideo by remember(c?.ruta, enVideo, intentoVideo) { mutableStateOf<CargaVideoclip>(CargaVideoclip.Cargando) }
    LaunchedEffect(idVideo, enVideo, intentoVideo) {
        if (enVideo && idVideo != null) {
            cargaVideo = try {
                ui.app.descargasYouTube.prepararVideoclip(idVideo)?.let(CargaVideoclip::Listo) ?: CargaVideoclip.NoDisponible
            } catch (e: IOException) {
                android.util.Log.w("BookOS.Video", "No se pudo preparar el videoclip", e)
                CargaVideoclip.Error
            }
        }
    }
    val clip = (cargaVideo as? CargaVideoclip.Listo)?.clip
    // El mapa llega después que el vídeo: se ve ya y se recoloca al tenerlo. Los
    // copiados del ordenador traen el suyo.
    var tramos by remember(clip) { mutableStateOf(clip?.tramos.orEmpty()) }
    LaunchedEffect(clip) {
        if (clip == null || clip.tramos.isNotEmpty() || idVideo == null) return@LaunchedEffect
        if (ui.app.sincronizador.videoclipCopiado(idVideo) != null) return@LaunchedEffect
        try {
            tramos = ui.app.descargasYouTube.mapaVideoclip(idVideo)
        } catch (e: IOException) {
            android.util.Log.w("BookOS.Video", "El videoclip se ve sin alinear", e)
        }
    }
    val video = clip?.takeIf { enVideo && vista == Vista.PORTADA }?.let { rememberVideo(it, estado.reproduciendo, tramos) }
    BackHandler(vista != Vista.PORTADA) { vista = Vista.PORTADA }
    BarraEstadoOculta(ui.reproductorAbierto)

    // Tinte de la carátula, como el --dyn de escritorio.
    var tinte by remember { mutableStateOf(esquema.primary) }
    // Fondo desenfocado calculado una vez por canción (caratulaDifusa).
    // Modifier.blur no existe antes de Android 12 y en la Mali del Redmi 9 se
    // recalcularía en cada fotograma de la barra de progreso.
    var difuso by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(c?.ruta) {
        val bmp = c?.let { ui.app.caratulas.cargar(it, LADO_GRANDE) }
        if (bmp == null) {
            tinte = esquema.primary
            difuso = null
        } else withContext(Dispatchers.Default) {
            tinte = colorDeCaratula(bmp)
            difuso = caratulaDifusa(bmp).asImageBitmap()
        }
    }
    val tinteAnimado by animateColorAsState(tinte, label = "tinte")

    // La letra local basta para el verso bajo el título; descargarla es cosa de la vista de letra.
    val info by ui.app.infoPista.collectAsStateWithLifecycle()
    val incrustada = info.letraIncrustada.takeIf { info.ruta == c?.ruta }
    // Se relee al cambiar de vista: la de letra puede haberla descargado de LRCLIB entretanto.
    val letra by produceState<Letra?>(null, c?.ruta, incrustada, vista) { value = c?.let { ui.app.letras.local(it, incrustada) } }
    val posicion = rememberPosicion(estado.reproduciendo)

    val etiquetaTemporizador = when (val t = temporizador) {
        is ModoTemporizador.Minutos -> {
            val ahora by produceState(System.currentTimeMillis(), t) {
                while (true) { value = System.currentTimeMillis(); delay(15_000) }
            }
            stringResource(R.string.temporizador_min_corto, ((t.finMs - ahora + 59_999) / 60_000).toInt().coerceAtLeast(0))
        }
        ModoTemporizador.FinPista -> stringResource(R.string.temporizador_pista_corto)
        ModoTemporizador.Apagado -> null
    }
    val textoTemporizador = stringResource(R.string.temporizador).let { if (etiquetaTemporizador == null) it else "$it · $etiquetaTemporizador" }
    val extrasMenu = listOf(AccionMenu(R.drawable.ic_bedtime, textoTemporizador) { menuTemporizador = true })

    // Deslizar hacia abajo cierra, como una hoja; hacia arriba abre la cola.
    var bajada by remember { mutableFloatStateOf(0f) }
    var gestoVertical by remember { mutableFloatStateOf(0f) }
    var retorno by remember { mutableStateOf<Job?>(null) }
    val alcance = rememberCoroutineScope()
    val umbralCierre = with(LocalDensity.current) { 140.dp.toPx() }
    val umbralCola = with(LocalDensity.current) { 64.dp.toPx() }
    val vuelta = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    fun volver() {
        retorno?.cancel()
        retorno = alcance.launch { animate(bajada, 0f, animationSpec = vuelta) { valor, _ -> bajada = valor } }
    }
    fun soltarBajada() {
        if (bajada > umbralCierre) ui.reproductorAbierto = false
        volver()
    }
    val cierreDesdeLista = remember(umbralCierre, vuelta) {
        object : NestedScrollConnection {
            private var tirando = false

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                // La lista tiene prioridad mientras aún pueda retroceder.
                if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                retorno?.cancel()
                tirando = true
                bajada += available.y
                return Offset(0f, available.y)
            }

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!tirando || source != NestedScrollSource.UserInput || available.y >= 0f) return Offset.Zero
                val vuelta = available.y.coerceAtLeast(-bajada)
                bajada += vuelta
                return Offset(0f, vuelta)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!tirando) return Velocity.Zero
                tirando = false
                val desplazada = bajada > 0f
                if (desplazada) soltarBajada()
                return if (desplazada) Velocity(0f, available.y) else Velocity.Zero
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .offset { IntOffset(0, bajada.roundToInt()) }
            .background(lerp(esquema.surface, tinteAnimado, 0.16f))
            .then(if (vista == Vista.PORTADA) Modifier else Modifier.nestedScroll(cierreDesdeLista))
            .pointerInput(vista, umbralCierre, umbralCola, vuelta) {
                detectVerticalDragGestures(
                    onDragStart = { retorno?.cancel(); gestoVertical = bajada },
                    onDragEnd = {
                        if (vista == Vista.PORTADA && gestoVertical < -umbralCola) {
                            vista = Vista.COLA
                            volver()
                        } else soltarBajada()
                    },
                    onDragCancel = { volver() },
                ) { cambio, dy -> cambio.consume(); gestoVertical += dy; bajada = gestoVertical.coerceAtLeast(0f) }
            },
    ) {
        Crossfade(difuso, label = "fondo") { img ->
            if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, filterQuality = FilterQuality.Low, alpha = 0.6f)
        }
        // Velo del color de superficie: deja ver el color de la carátula arriba
        // y la apaga abajo, donde están el texto pequeño y los controles.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(esquema.surface.copy(alpha = 0.3f), esquema.surface.copy(alpha = 0.7f), esquema.surface.copy(alpha = 0.9f))),
            ),
        )
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // En horizontal no caben carátula y controles uno encima del otro: van lado a lado.
            val horizontal = maxWidth > maxHeight
            val asa: @Composable (Modifier) -> Unit = { modificador ->
                Box(
                    modificador.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                        .clickable(onClickLabel = stringResource(R.string.cerrar_reproductor)) { ui.reproductorAbierto = false }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) { Box(Modifier.size(32.dp, 4.dp).clip(CircleShape).background(esquema.onSurface.copy(alpha = 0.5f))) }
            }
            val panelClip: @Composable (Cancion, Modifier) -> Unit = { cancion, modificador ->
                if (video != null) {
                    if (videoAmpliado) Spacer(modificador.aspectRatio(video.proporcion))
                    else PanelVideo(video, cancion, modificador) { videoAmpliado = true }
                } else Box(modificador.padding(16.dp), contentAlignment = Alignment.Center) {
                    when (cargaVideo) {
                        CargaVideoclip.Cargando -> LoadingIndicator()
                        CargaVideoclip.NoDisponible, CargaVideoclip.Error -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            val mensaje = if (cargaVideo == CargaVideoclip.NoDisponible) R.string.videoclip_no_disponible
                                else R.string.videoclip_error_descarga
                            Text(stringResource(mensaje), textAlign = TextAlign.Center)
                            TextButton(onClick = { intentoVideo++ }) { Text(stringResource(R.string.reintentar)) }
                        }
                        is CargaVideoclip.Listo -> Unit
                    }
                }
            }
            val pie: @Composable () -> Unit = {
                PieReproductor(
                    vista = vista,
                    conVideo = idVideo != null,
                    enVideo = enVideo,
                    conEtiquetas = !horizontal && idVideo != null,
                    alCambiarVista = { vista = if (vista == it) Vista.PORTADA else it },
                    alElegirVideo = { conVideo ->
                        enVideo = conVideo
                        videoAmpliado = false
                        if (conVideo) vista = Vista.PORTADA
                    },
                )
            }
            val zona: @Composable (Modifier) -> Unit = { modificador ->
                val movimiento = MaterialTheme.motionScheme
                AnimatedContent(
                    vista,
                    modificador,
                    transitionSpec = {
                        (fadeIn(movimiento.defaultEffectsSpec()) + scaleIn(movimiento.defaultSpatialSpec(), 0.94f)) togetherWith
                            fadeOut(movimiento.fastEffectsSpec())
                    },
                    label = "vista",
                ) { v ->
                    Box(Modifier.fillMaxSize()) {
                        if (v == Vista.PORTADA && c != null && !enVideo) {
                            CaratulaPaginada(c, sangre = !horizontal, Modifier.fillMaxSize())
                            // El asa necesita contraste también sobre las carátulas claras;
                            // sin imagen debajo, el velo era una banda gris.
                            if (!horizontal && rememberProporcionApaisada(c) == null) Box(
                                Modifier.fillMaxWidth().height(96.dp)
                                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.3f), Color.Transparent))),
                            )
                        }
                        when {
                            c == null -> EstadoVacio(R.drawable.ic_music_note, stringResource(R.string.nada_sonando))
                            v == Vista.PORTADA && enVideo -> {
                                val zonaVideo = Modifier.fillMaxSize()
                                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                                    .padding(top = 32.dp)
                                if (horizontal) panelClip(c, zonaVideo)
                                else Box(zonaVideo.padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
                                    val fondo = if (video != null && !video.fallo) Color.Black else esquema.surface.copy(alpha = 0.94f)
                                    Box(Modifier.widthIn(max = 360.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(24.dp)).background(fondo)) {
                                        panelClip(c, Modifier.fillMaxSize())
                                    }
                                }
                            }
                            v == Vista.PORTADA -> Unit
                            else -> Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).padding(top = 32.dp)) {
                                if (v == Vista.COLA) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                                        shape = RoundedCornerShape(20.dp),
                                        color = esquema.surfaceContainerHigh,
                                    ) {
                                        Column {
                                            Text(
                                                stringResource(R.string.sonando_ahora),
                                                Modifier.padding(start = 16.dp, top = 10.dp),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = esquema.primary,
                                            )
                                            CabeceraCompacta(c) { BotonesCancion(c, extrasMenu) }
                                        }
                                    }
                                } else CabeceraCompacta(c) { BotonesCancion(c, extrasMenu) }
                                if (v == Vista.LETRA) {
                                    // Fundido también arriba: los versos se cortaban en seco contra la cabecera.
                                    Box(Modifier.weight(1f).padding(horizontal = 24.dp).fundidoInferior(desde = 0.8f, arriba = 0.12f)) { VistaLetra(c, estado.reproduciendo) }
                                } else PanelCola(Modifier.weight(1f))
                            }
                        }
                        asa(Modifier.align(Alignment.TopCenter))
                    }
                }
            }
            val controles: @Composable () -> Unit = {
                Column {
                    if (vista == Vista.PORTADA && c != null) {
                        FilaTitulo(c) { BotonesCancion(c, extrasMenu) }
                        Spacer(Modifier.height(20.dp))
                    }
                    val sincronizada = letra as? Letra.Sincronizada
                    if (vista != Vista.LETRA && sincronizada != null) {
                        FilaVerso(sincronizada, posicion) { vista = Vista.LETRA }
                        Spacer(Modifier.height(12.dp))
                    }
                    if (estado.cargando || estado.error != null) Text(
                        estado.error ?: stringResource(R.string.preparando_audio),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (estado.error != null) esquema.error else esquema.onSurfaceVariant,
                    )
                    BarraProgreso(posicion, estado.duracionMs, estado.reproduciendo) { ui.reproductor.buscar(it) }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BotonSalto(R.drawable.ic_skip_previous_relleno, stringResource(R.string.anterior), adelante = false, alPulsar = { ui.reproductor.anterior() }, glifo = 44.dp)
                        Box(contentAlignment = Alignment.Center) {
                            BotonReproducir(
                                estado.reproduciendo,
                                stringResource(if (estado.reproduciendo) R.string.pausa else R.string.reproducir),
                                alPulsar = { ui.reproductor.alternar() },
                                glifo = 60.dp,
                                expresivo = true,
                                cargando = estado.cargando,
                            )
                        }
                        BotonSalto(R.drawable.ic_skip_next_relleno, stringResource(R.string.siguiente), adelante = true, alPulsar = { ui.reproductor.siguiente() }, glifo = 44.dp)
                    }
                    Spacer(Modifier.height(12.dp))
                    BarraVolumen()
                    Spacer(Modifier.height(12.dp))
                    pie()
                }
            }
            if (horizontal) Row(
                Modifier.fillMaxSize().navigationBarsPadding().windowInsetsPadding(WindowInsets.displayCutout).padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(32.dp),
            ) {
                zona(Modifier.weight(1f).fillMaxHeight().padding(vertical = 16.dp))
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) { controles() }
            } else Column(Modifier.fillMaxSize()) {
                zona(Modifier.weight(1f).fillMaxWidth())
                Column(Modifier.navigationBarsPadding().padding(horizontal = 24.dp).padding(top = 16.dp, bottom = 12.dp)) { controles() }
            }
        }
        if (ui.reproductorAbierto) SnackbarHost(ui.avisos, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp))
    }

    if (menuTemporizador) HojaTemporizador { menuTemporizador = false }
    if (videoAmpliado && video != null && !video.fallo) VideoPantallaCompleta(video) { videoAmpliado = false }
}

/**
 * Pantalla completa de verdad mientras el reproductor está abierto: la barra de
 * estado se esconde y vuelve deslizando desde arriba, como en un vídeo.
 */
@Composable
private fun BarraEstadoOculta(activa: Boolean) {
    val vista = LocalView.current
    DisposableEffect(vista, activa) {
        val ventana = generateSequence(vista.context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().first().window
        val control = WindowCompat.getInsetsController(ventana, vista)
        if (activa) {
            control.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            control.hide(WindowInsetsCompat.Type.statusBars())
        }
        onDispose { control.show(WindowInsetsCompat.Type.statusBars()) }
    }
}

/**
 * La carátula con sus vecinas de la cola a los lados, como un paginador: al
 * arrastrar ya asoma la siguiente. Antes solo se movía la actual y pedía un
 * tercio del ancho o 2500 px/s; a sangre eso es casi media pantalla, y parecía
 * que el gesto no hacía nada.
 */
@Composable
private fun CaratulaPaginada(c: Cancion, sangre: Boolean, modifier: Modifier) {
    val ui = LocalInterfaz.current
    val estado by ui.reproductor.estado.collectAsStateWithLifecycle()
    val bib by ui.app.biblioteca.flujo.collectAsStateWithLifecycle()
    val pos = estado.cola.indexOfFirst { it.indice == estado.indice }
    fun vecina(d: Int) = estado.cola.getOrNull(pos + d)?.ruta?.let { (bib as? EstadoBiblioteca.Lista)?.porRuta?.get(it) ?: estado.remotas[it] }
    val anterior = vecina(-1)
    val siguiente = vecina(1)
    // Estado simple y no Animatable con snapTo en corrutinas: un snapTo del último
    // movimiento llegaba después de soltar, cancelaba la animación de salida y la
    // canción no cambiaba; la carátula se quedaba quieta a medio camino.
    var arrastre by remember(c.ruta) { mutableFloatStateOf(0f) }
    val haptica = LocalHapticFeedback.current
    val densidad = LocalDensity.current
    val velocidadMinima = with(densidad) { 500.dp.toPx() }
    BoxWithConstraints(modifier.clipToBounds(), contentAlignment = Alignment.Center) {
        val lado = minOf(maxWidth, maxHeight)
        val paso = with(densidad) { if (sangre) maxWidth.toPx() else (lado + 24.dp).toPx() }
        val forma = if (sangre) RectangleShape else RoundedCornerShape(20.dp)
        Box(
            Modifier.fillMaxSize().draggable(
                rememberDraggableState { d ->
                    // Hacia un lado sin vecina se resiste, para que se note el tope.
                    val sinVecina = (d > 0 && arrastre >= 0f && anterior == null) || (d < 0 && arrastre <= 0f && siguiente == null)
                    arrastre += if (sinVecina) d / 3 else d
                },
                Orientation.Horizontal,
                onDragStopped = { v ->
                    android.util.Log.d("TRAZA", "soltar arrastre=$arrastre paso=$paso v=$v ant=${anterior?.titulo} sig=${siguiente?.titulo}")
                    val f = arrastre / paso
                    val salto = when {
                        (f < -0.25f || v < -velocidadMinima) && siguiente != null -> 1
                        (f > 0.25f || v > velocidadMinima) && anterior != null -> -1
                        else -> 0
                    }
                    if (salto == 0) {
                        animate(arrastre, 0f, v, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)) { x, _ -> arrastre = x }
                    } else {
                        haptica.performHapticFeedback(HapticFeedbackType.Confirm)
                        // Llega justo al sitio de la vecina y entonces cambia la canción:
                        // la vecina ya estaba dibujada ahí, así que no hay salto.
                        animate(arrastre, -salto * paso, v, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMedium)) { x, _ -> arrastre = x }
                        android.util.Log.d("TRAZA", "salto=$salto")
                        if (salto > 0) ui.reproductor.siguiente() else ui.reproductor.cancionAnterior()
                        // Al cambiar la canción este estado se descarta. Si no cambió
                        // (la orden no llegó), vuelve al centro en vez de quedarse a medias.
                        delay(600)
                        animate(arrastre, 0f, animationSpec = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)) { x, _ -> arrastre = x }
                    }
                },
            ),
            contentAlignment = Alignment.Center,
        ) {
            listOf(-1 to anterior, 0 to c, 1 to siguiente).forEach { (k, cancion) ->
                if (cancion != null) key(k) {
                    val proporcion = rememberProporcionApaisada(cancion)
                    val movida = Modifier.graphicsLayer { translationX = arrastre + k * paso }
                    val compartida = if (k == 0) Modifier.caratulaCompartida() else Modifier
                    // Una portada de vídeo a sangre perdía más de la mitad por
                    // los lados: se enseña entera, como el panel del vídeo.
                    if (sangre && proporcion != null) Box(movida.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Caratula(
                            cancion,
                            // De borde a borde y fundida por arriba y abajo: como tarjeta
                            // flotaba suelta en mitad de la pantalla.
                            Modifier.fillMaxWidth().aspectRatio(proporcion).then(compartida).fundidoInferior(desde = 0.7f, arriba = 0.3f),
                            LADO_COMPLETO,
                            RectangleShape,
                        )
                    } else Caratula(
                        cancion,
                        (if (sangre) Modifier.fillMaxSize() else Modifier.size(lado))
                            .then(movida)
                            .then(compartida)
                            .then(if (sangre) Modifier.fundidoInferior() else Modifier),
                        if (sangre) LADO_COMPLETO else LADO_GRANDE,
                        forma,
                    )
                }
            }
        }
    }
}

/**
 * Ancho entre alto si la portada es apaisada (un vídeo), o null. Mientras no
 * llega la imagen se supone 16:9 para los que vienen de un vídeo.
 */
@Composable
private fun rememberProporcionApaisada(c: Cancion): Float? {
    val caratulas = LocalInterfaz.current.app.caratulas
    val proporcion by produceState(if (c.esVideo) 16f / 9f else null, c.ruta) {
        caratulas.cargar(c, LADO_GRANDE)?.let { value = (it.width.toFloat() / it.height).takeIf { r -> r > 1.2f } }
    }
    return proporcion
}

/** Estrella y «⋯»: botones tonales de M3 sobre el fondo teñido, los mismos en todas las vistas. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BotonesCancion(c: Cancion, extras: List<AccionMenu>) {
    val ui = LocalInterfaz.current
    val favoritas by ui.app.estado.favoritos.collectAsStateWithLifecycle()
    val esquema = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    val favorita = c.ruta in favoritas
    val tonal = esquema.onSurface.copy(alpha = 0.12f)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Al marcar cambia de círculo a cuadrado redondeado (forma de M3 Expressive).
        FilledIconToggleButton(
            checked = favorita,
            onCheckedChange = { ui.app.estado.alternarFavorita(c.ruta) },
            shapes = IconButtonDefaults.toggleableShapes(),
            colors = IconButtonDefaults.filledIconToggleButtonColors(
                containerColor = tonal,
                contentColor = esquema.onSurface,
                checkedContainerColor = esquema.primary,
                checkedContentColor = esquema.onPrimary,
            ),
        ) {
            Icono(
                if (favorita) R.drawable.ic_favorite_relleno else R.drawable.ic_favorite,
                stringResource(if (favorita) R.string.quitar_me_gusta else R.string.me_gusta),
                Modifier.size(20.dp),
            )
        }
        Box {
            FilledIconButton(
                onClick = { menu = true },
                shapes = IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = tonal, contentColor = esquema.onSurface),
            ) { Icono(R.drawable.ic_more_horiz, stringResource(R.string.mas_opciones), Modifier.size(20.dp)) }
            MenuCancion(c, menu, { menu = false }, extras)
        }
    }
}

@Composable
private fun FilaTitulo(c: Cancion, acciones: @Composable () -> Unit) {
    val ui = LocalInterfaz.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    c.titulo,
                    Modifier.weight(1f, fill = false).basicMarquee(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                if (esExplicita(c)) {
                    Spacer(Modifier.width(8.dp))
                    MarcaExplicita()
                }
            }
            Text(
                c.artista,
                Modifier.basicMarquee().clickable(enabled = c.artista.isNotBlank()) { ui.ir(Pantalla.Artista(c.artista)) },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(12.dp))
        acciones()
    }
}

@Composable
private fun CabeceraCompacta(c: Cancion, acciones: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Caratula(c, Modifier.size(56.dp), LADO_LISTA, FormaCaratula)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(c.titulo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(c.artista, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(12.dp))
        acciones()
    }
}

/** El verso que suena, bajo el título; tocarlo abre la letra entera. */
@Composable
private fun FilaVerso(letra: Letra.Sincronizada, posicion: State<Long>, alPulsar: () -> Unit) {
    val activo by remember(letra) { derivedStateOf { Letras.versoActivo(letra.versos, posicion.value) } }
    val verso = letra.versos.getOrNull(activo)?.takeUnless { it.pausa }?.texto ?: "•  •  •"
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = alPulsar).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(verso, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icono(R.drawable.ic_chevron_right, stringResource(R.string.letra), Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Letra y cola a los lados; en el centro, el selector canción/vídeo (como en
 * YouTube Music) o, con la cola abierta, aleatorio y repetir, que es donde se
 * deciden. Ambos son grupos de botones conectados de M3.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PieReproductor(vista: Vista, conVideo: Boolean, enVideo: Boolean, conEtiquetas: Boolean, alCambiarVista: (Vista) -> Unit, alElegirVideo: (Boolean) -> Unit) {
    val ui = LocalInterfaz.current
    val estado by ui.reproductor.estado.collectAsStateWithLifecycle()
    val esquema = MaterialTheme.colorScheme
    // Sin marcar, solo el icono en el color de acento; marcado, relleno.
    val colores = IconButtonDefaults.filledIconToggleButtonColors(
        containerColor = Color.Transparent,
        contentColor = esquema.primary,
        checkedContainerColor = esquema.primary,
        checkedContentColor = esquema.onPrimary,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        FilledIconToggleButton(
            checked = vista == Vista.LETRA,
            onCheckedChange = { alCambiarVista(Vista.LETRA) },
            shapes = IconButtonDefaults.toggleableShapes(),
            colors = colores,
        ) { Icono(R.drawable.ic_lyrics, stringResource(R.string.letra)) }
        when {
            vista == Vista.COLA -> GrupoConectado(
                listOf(
                    Triple(R.drawable.ic_shuffle, stringResource(R.string.aleatorio), estado.aleatorio),
                    Triple(
                        if (estado.repetir == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
                        stringResource(when (estado.repetir) {
                            Player.REPEAT_MODE_ONE -> R.string.repetir_una
                            Player.REPEAT_MODE_ALL -> R.string.repetir_todo
                            else -> R.string.repetir
                        }),
                        estado.repetir != Player.REPEAT_MODE_OFF,
                    ),
                ),
            ) { if (it == 0) ui.reproductor.alternarAleatorio() else ui.reproductor.cicloRepetir() }
            else -> GrupoConectado(
                listOf(
                    Triple(R.drawable.ic_music_note, stringResource(R.string.cancion), !enVideo),
                    Triple(R.drawable.ic_videocam, stringResource(R.string.video_selector), enVideo),
                ),
                desactivada = if (conVideo) null else 1,
                conEtiquetas = conEtiquetas,
            ) { alElegirVideo(it == 1) }
        }
        FilledIconToggleButton(
            checked = vista == Vista.COLA,
            onCheckedChange = { alCambiarVista(Vista.COLA) },
            shapes = IconButtonDefaults.toggleableShapes(),
            colors = colores,
        ) { Icono(R.drawable.ic_queue_music, stringResource(R.string.cola)) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GrupoConectado(
    opciones: List<Triple<Int, String, Boolean>>,
    desactivada: Int? = null,
    conEtiquetas: Boolean = false,
    alPulsar: (Int) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        opciones.forEachIndexed { i, (icono, texto, activo) ->
            ToggleButton(
                checked = activo,
                onCheckedChange = { alPulsar(i) },
                enabled = i != desactivada,
                shapes = when (i) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    opciones.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                contentPadding = PaddingValues(horizontal = if (conEtiquetas) 10.dp else 16.dp),
            ) {
                Icono(icono, if (conEtiquetas) null else texto, Modifier.size(if (conEtiquetas) 18.dp else 20.dp))
                if (conEtiquetas) {
                    Spacer(Modifier.width(6.dp))
                    Text(texto, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/**
 * La barra de progreso y la de volumen son la misma pieza: pista de 4 dp, asa
 * vertical con un hueco a cada lado para que se vea dónde agarrar, y el punto de
 * parada al final, como el deslizador de M3 Expressive. El progreso ondula
 * mientras suena; al agarrar, la onda se aplana y el asa se estrecha.
 */
@Composable
private fun TrazoConAsa(fraccion: () -> Float, onda: () -> Float, fase: () -> Float, agarrada: Boolean, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    val anchoAsa by animateDpAsState(if (agarrada) 3.dp else 4.dp, MaterialTheme.motionScheme.fastSpatialSpec(), label = "anchoAsa")
    val altoAsa by animateDpAsState(if (agarrada) 24.dp else 20.dp, MaterialTheme.motionScheme.fastSpatialSpec(), label = "altoAsa")
    val camino = remember { Path() }
    Canvas(modifier.fillMaxWidth().height(24.dp)) {
        val grosor = 4.dp.toPx()
        val hueco = 4.dp.toPx()
        val aw = anchoAsa.toPx()
        val ah = altoAsa.toPx()
        val cy = size.height / 2
        val x = aw / 2 + fraccion().coerceIn(0f, 1f) * (size.width - aw)
        val finActivo = x - aw / 2 - hueco - grosor / 2
        if (finActivo > grosor / 2) {
            val amplitud = onda() * 3.dp.toPx()
            if (amplitud < 0.5f) {
                drawLine(color, Offset(grosor / 2, cy), Offset(finActivo, cy), grosor, StrokeCap.Round)
            } else {
                val longitud = 32.dp.toPx()
                val desfase = fase()
                camino.reset()
                var px = grosor / 2
                while (px <= finActivo) {
                    val y = cy + amplitud * sin(2f * PI.toFloat() * (px / longitud - desfase))
                    if (px == grosor / 2) camino.moveTo(px, y) else camino.lineTo(px, y)
                    px += 2f
                }
                drawPath(camino, color, style = Stroke(grosor, cap = StrokeCap.Round))
            }
        }
        val inicioPista = x + aw / 2 + hueco + grosor / 2
        val finPista = size.width - grosor / 2
        if (inicioPista < finPista) drawLine(color.copy(alpha = 0.3f), Offset(inicioPista, cy), Offset(finPista, cy), grosor, StrokeCap.Round)
        drawCircle(color, radius = 2.dp.toPx(), center = Offset(size.width - 2.dp.toPx(), cy))
        drawRoundRect(color, Offset(x - aw / 2, cy - ah / 2), Size(aw, ah), CornerRadius(aw / 2))
    }
}

@Composable
private fun BarraProgreso(posicion: State<Long>, duracionMs: Long, reproduciendo: Boolean, alBuscar: (Long) -> Unit) {
    var arrastre by remember { mutableStateOf<Float?>(null) }
    val amplitud by animateFloatAsState(if (reproduciendo && arrastre == null) 1f else 0f, MaterialTheme.motionScheme.slowEffectsSpec(), label = "onda")
    // La fase solo se lee al dibujar: avanza cada fotograma sin recomponer.
    var fase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(reproduciendo) {
        if (!reproduciendo) return@LaunchedEffect
        var anterior = 0L
        while (true) withFrameNanos { t ->
            if (anterior != 0L) fase = (fase + (t - anterior) / (PERIODO_ONDA_SEGUNDOS * 1e9f)) % 1f
            anterior = t
        }
    }
    val fraccion = { arrastre ?: if (duracionMs > 0) (posicion.value.toFloat() / duracionMs).coerceIn(0f, 1f) else 0f }
    Column {
        Box(
            Modifier
                .fillMaxWidth()
                .height(36.dp)
                .semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(fraccion(), 0f..1f)
                    setProgress { valor ->
                        if (duracionMs <= 0) false else { alBuscar((valor.coerceIn(0f, 1f) * duracionMs).toLong()); true }
                    }
                }
                .pointerInput(duracionMs) {
                    detectTapGestures { o -> alBuscar(((o.x / size.width).coerceIn(0f, 1f) * duracionMs).toLong()) }
                }
                .pointerInput(duracionMs) {
                    detectHorizontalDragGestures(
                        onDragStart = { o -> arrastre = (o.x / size.width).coerceIn(0f, 1f) },
                        onDragEnd = {
                            arrastre?.let { alBuscar((it * duracionMs).toLong()) }
                            arrastre = null
                        },
                        onDragCancel = { arrastre = null },
                    ) { cambio, _ -> arrastre = (cambio.position.x / size.width).coerceIn(0f, 1f) }
                },
            contentAlignment = Alignment.Center,
        ) {
            TrazoConAsa(fraccion, { amplitud }, { fase }, arrastre != null)
        }
        Row(Modifier.fillMaxWidth()) {
            val mostrada = arrastre?.let { (it * duracionMs).toLong() } ?: posicion.value
            Text(Texto.duracion(mostrada), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            // Lo que falta, como en la referencia: dice más que la duración total.
            Text("−" + Texto.duracion((duracionMs - mostrada).coerceAtLeast(0)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ── Letra ──────────────────────────────────────────────────────────────────
private sealed interface CargaLetra {
    data object Cargando : CargaLetra
    data object SinLetra : CargaLetra
    data object Descargando : CargaLetra
    data class Error(val mensaje: String) : CargaLetra
    data class Lista(val letra: Letra) : CargaLetra
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun VistaLetra(c: Cancion, reproduciendo: Boolean) {
    val ui = LocalInterfaz.current
    val info by ui.app.infoPista.collectAsStateWithLifecycle()
    val ajustes by ui.app.estado.ajustes.collectAsStateWithLifecycle()
    var carga by remember(c.ruta) { mutableStateOf<CargaLetra>(CargaLetra.Cargando) }
    val alcance = rememberCoroutineScope()
    val incrustada = info.letraIncrustada.takeIf { info.ruta == c.ruta }

    LaunchedEffect(c.ruta, incrustada) {
        val local = ui.app.letras.local(c, incrustada)
        carga = when {
            local != null -> CargaLetra.Lista(local)
            ajustes.letrasEnLinea -> {
                // Sin letra local se busca sola en LRCLIB, como en escritorio al abrir la vista.
                carga = CargaLetra.Descargando
                runCatching { ui.app.letras.descargar(c) }.fold(
                    { it?.let(CargaLetra::Lista) ?: CargaLetra.SinLetra },
                    { CargaLetra.Error(it.message ?: "") },
                )
            }
            else -> CargaLetra.SinLetra
        }
    }

    when (val e = carga) {
        CargaLetra.Cargando, CargaLetra.Descargando -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
        CargaLetra.SinLetra, is CargaLetra.Error -> EstadoVacio(
            R.drawable.ic_lyrics,
            stringResource(if (e is CargaLetra.Error) R.string.letra_error else R.string.sin_letra),
            stringResource(if (ajustes.letrasEnLinea) R.string.sin_letra_detalle else R.string.sin_letra_desactivada),
        ) {
            if (ajustes.letrasEnLinea) {
                OutlinedButton(onClick = {
                    carga = CargaLetra.Descargando
                    alcance.launch {
                        carga = runCatching { ui.app.letras.descargar(c) }.fold(
                            { it?.let(CargaLetra::Lista) ?: CargaLetra.SinLetra },
                            { CargaLetra.Error(it.message ?: "") },
                        )
                    }
                }) { Text(stringResource(R.string.reintentar)) }
            }
        }
        is CargaLetra.Lista -> when (val l = e.letra) {
            is Letra.Plana -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 24.dp)) {
                itemsIndexed(l.lineas) { _, linea ->
                    Text(linea, Modifier.padding(vertical = 6.dp), style = MaterialTheme.typography.titleLarge)
                }
            }
            is Letra.Sincronizada -> LetraSincronizada(l, reproduciendo)
        }
    }
}

@Composable
private fun LetraSincronizada(letra: Letra.Sincronizada, reproduciendo: Boolean) {
    val ui = LocalInterfaz.current
    val posicion = rememberPosicion(reproduciendo, intervaloMs = 100L)
    val activo by remember(letra) { derivedStateOf { Letras.versoActivo(letra.versos, posicion.value) } }
    val lista = rememberLazyListState()
    var seguir by remember { mutableStateOf(true) }
    var desplazamientoPropio by remember { mutableIntStateOf(0) }

    // Si se desplaza a mano se deja de seguir hasta pulsar «Seguir letra»: si
    // no, la lista volvía al verso activo en mitad de la lectura.
    LaunchedEffect(lista.isScrollInProgress) {
        if (lista.isScrollInProgress && desplazamientoPropio == 0) seguir = false
    }
    LaunchedEffect(activo, seguir) {
        if (!seguir || activo < 0) return@LaunchedEffect
        desplazamientoPropio++
        try {
            lista.animateScrollToItem(activo, -lista.layoutInfo.viewportSize.height / 3)
        } finally {
            desplazamientoPropio--
        }
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = lista, contentPadding = PaddingValues(vertical = 120.dp)) {
            itemsIndexed(letra.versos) { i, v ->
                val esActivo = i == activo
                val colores = MaterialTheme.colorScheme
                val fondo by animateColorAsState(if (esActivo) colores.primaryContainer else Color.Transparent, label = "verso")
                Text(
                    if (v.pausa) "•  •  •" else v.texto,
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(fondo)
                        .clickable { ui.reproductor.buscar(v.inicioMs); seguir = true }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = if (esActivo) FontWeight.Bold else FontWeight.Medium,
                    color = if (esActivo) colores.onPrimaryContainer else colores.onSurfaceVariant,
                )
            }
        }
        if (!seguir) {
            Button(onClick = { seguir = true }, Modifier.align(Alignment.BottomCenter)) {
                Text(stringResource(R.string.seguir_letra))
            }
        }
    }
}

// ── Cola ───────────────────────────────────────────────────────────────────
/** La cola en el hueco de la carátula: como hoja tapaba los controles de reproducción. */
@Composable
private fun PanelCola(modifier: Modifier) {
    val ui = LocalInterfaz.current
    val alcance = rememberCoroutineScope()
    val estado by ui.reproductor.estado.collectAsStateWithLifecycle()
    val bib by ui.app.biblioteca.flujo.collectAsStateWithLifecycle()
    val porRuta = (bib as? EstadoBiblioteca.Lista)?.porRuta.orEmpty() + estado.remotas
    val posActual = estado.cola.indexOfFirst { it.indice == estado.indice }
    val siguientes = if (posActual >= 0) estado.cola.drop(posActual + 1) else estado.cola
    val lista = rememberLazyListState()
    var centroInicial by remember { mutableFloatStateOf(0f) }
    val claves = remember(siguientes) {
        val repeticiones = HashMap<String, Int>()
        siguientes.map { val n = repeticiones.getOrDefault(it.ruta, 0); repeticiones[it.ruta] = n + 1; "${it.ruta}#$n" }
    }
    // LazyColumn sigue a la primera fila visible: al subir otra por encima,
    // la recién colocada quedaba escondida. Aquí se mantiene el puesto.
    remember(claves) {
        Snapshot.withoutReadObservation { lista.requestScrollToItem(lista.firstVisibleItemIndex, lista.firstVisibleItemScrollOffset) }
    }
    var arrastrando by remember { mutableStateOf<Int?>(null) }
    var dy by remember { mutableFloatStateOf(0f) }

    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.a_continuacion), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (siguientes.isNotEmpty()) {
                TextButton(onClick = {
                    ui.reproductor.vaciarPendientes()?.let { ui.avisarConDeshacer(ui.app.getString(R.string.cola_vaciada), it) }
                }) { Text(stringResource(R.string.vaciar)) }
            }
        }
        if (siguientes.isEmpty()) {
            EstadoVacio(R.drawable.ic_queue_music, stringResource(R.string.cola_vacia), modifier = Modifier.weight(1f))
            return@Column
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f).fundidoInferior(desde = 0.9f), state = lista, contentPadding = PaddingValues(bottom = 16.dp)) {
            itemsIndexed(siguientes, key = { i, _ -> claves[i] }) { pos, entrada ->
                val c = porRuta[entrada.ruta] ?: return@itemsIndexed
                val estadoDeslizar = rememberSwipeToDismissBoxState()
                val moviendo = arrastrando == pos
                SwipeToDismissBox(
                    estadoDeslizar,
                    backgroundContent = {
                        // Las filas son transparentes sobre el fondo teñido: el rojo solo
                        // se pinta mientras se desliza, si no se vería a través en reposo.
                        if (estadoDeslizar.dismissDirection == SwipeToDismissBoxValue.EndToStart) {
                            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 24.dp), contentAlignment = Alignment.CenterEnd) {
                                Icono(R.drawable.ic_delete, stringResource(R.string.quitar_de_cola), tinte = MaterialTheme.colorScheme.onErrorContainer)
                            }
                        }
                    },
                    modifier = Modifier
                        .then(if (moviendo) Modifier else Modifier.animateItem())
                        .zIndex(if (moviendo) 1f else 0f)
                        .graphicsLayer { if (moviendo) { translationY = dy; shadowElevation = 8f } },
                    enableDismissFromStartToEnd = false,
                    onDismiss = { if (it == SwipeToDismissBoxValue.EndToStart) alcance.launch {
                        // El estado guardado de la fila debe estar en reposo si reaparece al deshacer.
                        estadoDeslizar.snapTo(SwipeToDismissBoxValue.Settled)
                        ui.reproductor.quitarDeCola(entrada.indice)?.let { deshacer ->
                            ui.avisarConDeshacer(ui.app.getString(R.string.cola_quitada), deshacer)
                        }
                    } },
                ) {
                    FilaCancion(
                        modifier = if (moviendo) Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh) else Modifier,
                        c = c,
                        seleccionMultiple = false,
                        deslizarSiguiente = false,
                        huecoVideo = siguientes.any { porRuta[it.ruta]?.esVideo == true },
                        activa = false,
                        secundaria = if (entrada.manual) {
                            listOf(c.artista, stringResource(R.string.cola_anadida_por_ti)).filter { it.isNotBlank() }.joinToString(" · ")
                        } else listOf(c.artista, c.album).filter { it.isNotBlank() }.joinToString(" · "),
                        alPulsar = { ui.reproductor.saltarA(entrada.indice) },
                        final = {
                            Box(
                                Modifier.size(48.dp).pointerInput(entrada) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            arrastrando = pos; dy = 0f
                                            centroInicial = lista.layoutInfo.visibleItemsInfo.firstOrNull { it.index == pos }?.let { it.offset + it.size / 2f } ?: 0f
                                        },
                                        onDragEnd = {
                                            val centro = centroInicial + dy
                                            val destino = lista.layoutInfo.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2f - centro) }?.index ?: pos
                                            if (destino != pos) ui.reproductor.mover(entrada.indice, siguientes[destino].indice)?.let {
                                                ui.avisarConDeshacer(ui.app.getString(R.string.cola_reordenada), it)
                                            }
                                            arrastrando = null
                                            dy = 0f
                                        },
                                        onDragCancel = { arrastrando = null; dy = 0f },
                                    ) { _, arrastre -> dy += arrastre.y }
                                },
                                contentAlignment = Alignment.Center,
                            ) { Icono(R.drawable.ic_drag_handle, stringResource(R.string.mover)) }
                        },
                    )
                }
            }
        }
    }
}

// ── Temporizador ─────────────────────────────────────────────────────────────
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HojaTemporizador(alCerrar: () -> Unit) {
    val ui = LocalInterfaz.current
    val modo by ui.app.temporizador.modo.collectAsStateWithLifecycle()
    ModalBottomSheet(onDismissRequest = alCerrar) {
        Text(stringResource(R.string.temporizador), Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
        val opciones = listOf(15, 30, 45, 60, 90)
        opciones.forEach { n ->
            OpcionHoja(R.drawable.ic_timer, if (n == 60) stringResource(R.string.una_hora) else stringResource(R.string.n_minutos, n)) {
                ui.app.temporizador.minutos(n)
                alCerrar()
            }
        }
        OpcionHoja(R.drawable.ic_music_note, stringResource(R.string.al_terminar_cancion)) {
            ui.app.temporizador.finDePista()
            alCerrar()
        }
        if (modo != ModoTemporizador.Apagado) {
            OpcionHoja(R.drawable.ic_close, stringResource(R.string.temporizador_desactivar)) {
                ui.app.temporizador.cancelar()
                alCerrar()
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun OpcionHoja(icono: Int, texto: String, alPulsar: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = alPulsar).padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icono(icono, null)
        Spacer(Modifier.width(16.dp))
        Text(texto, style = MaterialTheme.typography.bodyLarge)
    }
}

// ── Detalles de la canción ───────────────────────────────────────────────────
@Composable
fun DialogoDetalles(c: Cancion, alCerrar: () -> Unit) {
    val ui = LocalInterfaz.current
    val info by ui.app.infoPista.collectAsStateWithLifecycle()
    val formato = info.formato.takeIf { info.ruta == c.ruta }
    val filas = buildList {
        add(stringResource(R.string.titulo) to c.titulo)
        if (c.artista.isNotBlank()) add(stringResource(R.string.orden_artista) to c.artista)
        if (c.album.isNotBlank()) add(stringResource(R.string.orden_album) to c.album)
        if (c.anio > 0) add(stringResource(R.string.anio) to c.anio.toString())
        if (c.numeroPista % 1000 > 0) add(stringResource(R.string.pista) to (c.numeroPista % 1000).toString())
        add(stringResource(R.string.duracion) to Texto.duracion(c.duracionMs))
        if (formato != null) {
            add(stringResource(R.string.formato) to listOf(
                formato.codec,
                if (formato.sinPerdida) stringResource(R.string.sin_perdidas) else null,
            ).filterNotNull().filter { it.isNotBlank() }.joinToString(" · "))
            if (formato.muestreoHz > 0) add(stringResource(R.string.muestreo) to "%.1f kHz".format(formato.muestreoHz / 1000f))
            if (formato.bitrate > 0) add(stringResource(R.string.tasa) to "${formato.bitrate / 1000} kb/s")
            if (formato.canales > 0) add(stringResource(R.string.canales) to formato.canales.toString())
        }
        if (info.ruta == c.ruta && (info.gananciaPistaDb != null || info.gananciaAlbumDb != null)) {
            add("ReplayGain" to listOfNotNull(
                info.gananciaPistaDb?.let { stringResource(R.string.rg_pista, it) },
                info.gananciaAlbumDb?.let { stringResource(R.string.rg_album, it) },
            ).joinToString(" · "))
        }
        add(stringResource(R.string.ruta) to c.ruta)
    }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.detalles)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                itemsIndexed(filas) { _, (clave, valor) ->
                    Column {
                        Text(clave, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text(valor, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cerrar)) } },
    )
}

/**
 * Volumen del sistema (música), como en BitChord. Se sincroniza con las teclas
 * físicas por VOLUME_CHANGED_ACTION, que no es pública pero el sistema la envía
 * desde Android 1; sin ella el deslizador se quedaba atrás al pulsar las teclas.
 * Al final, la salida de audio: el sitio donde se busca al tocar el volumen.
 */
@Composable
private fun BarraVolumen() {
    val contexto = LocalContext.current
    val descripcionVolumen = stringResource(R.string.volumen)
    val audio = remember { contexto.getSystemService(AudioManager::class.java) }
    val maximo = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }
    var nivel by remember { mutableIntStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC)) }
    var auriculares by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val receptor = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { nivel = audio.getStreamVolume(AudioManager.STREAM_MUSIC) }
        }
        ContextCompat.registerReceiver(contexto, receptor, IntentFilter("android.media.VOLUME_CHANGED_ACTION"), ContextCompat.RECEIVER_NOT_EXPORTED)
        val dispositivos = object : AudioDeviceCallback() {
            fun revisar() {
                auriculares = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in TIPOS_AURICULARES }
            }
            override fun onAudioDevicesAdded(añadidos: Array<out AudioDeviceInfo>) = revisar()
            override fun onAudioDevicesRemoved(quitados: Array<out AudioDeviceInfo>) = revisar()
        }
        // El sistema llama a onAudioDevicesAdded con los ya conectados al registrar.
        audio.registerAudioDeviceCallback(dispositivos, null)
        onDispose {
            contexto.unregisterReceiver(receptor)
            audio.unregisterAudioDeviceCallback(dispositivos)
        }
    }
    var arrastre by remember { mutableStateOf<Float?>(null) }
    fun fijar(f: Float) {
        val n = (f.coerceIn(0f, 1f) * maximo).roundToInt()
        if (n != nivel) {
            nivel = n
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, n, 0)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icono(R.drawable.ic_volume_down, null, Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier
                .weight(1f)
                .height(40.dp)
                .semantics {
                    contentDescription = descripcionVolumen
                    progressBarRangeInfo = ProgressBarRangeInfo(nivel.toFloat(), 0f..maximo.toFloat(), maximo - 1)
                    setProgress { v -> fijar(v / maximo); true }
                }
                .pointerInput(maximo) { detectTapGestures { o -> fijar(o.x / size.width) } }
                .pointerInput(maximo) {
                    detectHorizontalDragGestures(
                        onDragStart = { o -> arrastre = (o.x / size.width).coerceIn(0f, 1f); fijar(o.x / size.width) },
                        onDragEnd = { arrastre = null },
                        onDragCancel = { arrastre = null },
                    ) { cambio, _ ->
                        arrastre = (cambio.position.x / size.width).coerceIn(0f, 1f)
                        fijar(cambio.position.x / size.width)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            // Mientras se arrastra, el asa sigue al dedo y no a los escalones del volumen.
            TrazoConAsa({ arrastre ?: (nivel.toFloat() / maximo) }, { 0f }, { 0f }, arrastre != null)
        }
        IconButton(onClick = { abrirSalidaDeAudio(contexto) }) {
            Icono(
                if (auriculares) R.drawable.ic_headphones else R.drawable.ic_volume_up,
                stringResource(R.string.salida_audio),
                Modifier.size(20.dp),
                MaterialTheme.colorScheme.primary,
            )
        }
    }
}

private val TIPOS_AURICULARES = setOf(
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
    AudioDeviceInfo.TYPE_WIRED_HEADSET,
    AudioDeviceInfo.TYPE_USB_HEADSET,
)

/**
 * El selector de salida del propio sistema (Android 14+), el mismo del centro de
 * control: elegir y conectar dispositivos es cosa suya y ya lo hace bien. Antes
 * de Android 14 no hay forma pública de abrirlo; queda el Bluetooth.
 */
private fun abrirSalidaDeAudio(contexto: Context) {
    if (Build.VERSION.SDK_INT >= 34 && MediaRouter2.getInstance(contexto).showSystemOutputSwitcher()) return
    contexto.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/**
 * Funde el borde inferior de la carátula con el fondo difuminado. Se pinta en
 * una capa aparte y se recorta con DstIn: un degradado de color encima no
 * valdría, porque debajo no hay un color liso sino la propia carátula difusa.
 */
private fun Modifier.fundidoInferior(desde: Float = 0.55f, arriba: Float = 0f): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            Brush.verticalGradient(0f to (if (arriba > 0f) Color.Transparent else Color.Black), arriba to Color.Black, desde to Color.Black, 1f to Color.Transparent),
            blendMode = BlendMode.DstIn,
        )
    }
