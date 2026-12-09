package com.bookos.player.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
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

/** Posición de reproducción mientras el componente está en pantalla. */
@Composable
private fun rememberPosicion(reproduciendo: Boolean): State<Long> {
    val rep = LocalInterfaz.current.reproductor
    return produceState(rep.posicionMs, reproduciendo) {
        while (true) {
            value = rep.posicionMs
            // En pausa basta con refrescar de vez en cuando (por si se busca
            // desde la notificación); sonando, cuatro veces por segundo.
            delay(if (reproduciendo) 250 else 1000)
        }
    }
}

@Composable
fun cancionActual(): Cancion? {
    val ui = LocalInterfaz.current
    val estado by ui.reproductor.estado.collectAsStateWithLifecycle()
    val bib by ui.app.biblioteca.flujo.collectAsStateWithLifecycle()
    return estado.ruta?.let { (bib as? EstadoBiblioteca.Lista)?.porRuta?.get(it) }
}

// ── Mini reproductor ───────────────────────────────────────────────────────
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MiniReproductor(modifier: Modifier = Modifier) {
    val ui = LocalInterfaz.current
    val estado by ui.reproductor.estado.collectAsStateWithLifecycle()
    val c = cancionActual() ?: return
    val posicion = rememberPosicion(estado.reproduciendo)
    val umbral = with(LocalDensity.current) { 72.dp.toPx() }
    var desplazamiento by remember { mutableFloatStateOf(0f) }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { translationX = desplazamiento; alpha = 1f - (abs(desplazamiento) / (umbral * 4)).coerceAtMost(0.5f) }
            // Deslizar a los lados cambia de canción, hacia arriba abre el reproductor.
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (desplazamiento > umbral) ui.reproductor.anterior()
                        else if (desplazamiento < -umbral) ui.reproductor.siguiente()
                        desplazamiento = 0f
                    },
                    onDragCancel = { desplazamiento = 0f },
                ) { _, dx -> desplazamiento += dx }
            }
            .pointerInput(Unit) {
                var total = 0f
                detectVerticalDragGestures(onDragStart = { total = 0f }, onDragEnd = { if (total < -umbral / 2) ui.reproductorAbierto = true }) { _, dy -> total += dy }
            },
        onClick = { ui.reproductorAbierto = true },
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Box {
            Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Caratula(c.albumId, c.id, Modifier.size(40.dp), LADO_LISTA, RoundedCornerShape(12.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(c.titulo, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        c.artista,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FilledTonalIconButton(onClick = { ui.reproductor.alternar() }) {
                    Icono(
                        if (estado.reproduciendo) R.drawable.ic_pause_relleno else R.drawable.ic_play_arrow_relleno,
                        stringResource(if (estado.reproduciendo) R.string.pausa else R.string.reproducir),
                    )
                }
                IconButton(onClick = { ui.reproductor.siguiente() }) {
                    Icono(R.drawable.ic_skip_next_relleno, stringResource(R.string.siguiente))
                }
            }
            LinearProgressIndicator(
                progress = { if (estado.duracionMs > 0) (posicion.value.toFloat() / estado.duracionMs).coerceIn(0f, 1f) else 0f },
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 28.dp, vertical = 4.dp).height(2.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                gapSize = 0.dp,
                drawStopIndicator = {},
            )
        }
    }
}

// ── Reproductor a pantalla completa ─────────────────────────────────────────
private enum class Panel { PORTADA, LETRA, VIDEO }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ReproductorCompleto() {
    val ui = LocalInterfaz.current
    val estado by ui.reproductor.estado.collectAsStateWithLifecycle()
    val favoritas by ui.app.estado.favoritos.collectAsStateWithLifecycle()
    val temporizador by ui.app.temporizador.modo.collectAsStateWithLifecycle()
    val c = cancionActual()
    var panel by remember { mutableStateOf(Panel.PORTADA) }
    var cola by remember { mutableStateOf(false) }
    var menuTemporizador by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var videoAmpliado by remember { mutableStateOf(false) }
    val esquema = MaterialTheme.colorScheme
    val clip by produceState<Videoclip?>(null, c?.ruta) {
        value = c?.ruta?.let { withContext(Dispatchers.IO) { ui.app.sincronizador.videoclipDe(it) } }
    }
    // La siguiente canción puede no tener vídeo: se vuelve a la carátula.
    LaunchedEffect(clip, c?.ruta) {
        if (clip == null && panel == Panel.VIDEO) {
            panel = Panel.PORTADA
            videoAmpliado = false
        }
    }
    val video = clip?.takeIf { panel == Panel.VIDEO }?.let { rememberVideo(it, estado.reproduciendo) }

    // Tinte de la carátula, como el --dyn de escritorio. Se mezcla mucho con la
    // superficie para que el texto mantenga el contraste del tema.
    var tinte by remember { mutableStateOf(esquema.primary) }
    LaunchedEffect(c?.albumId) {
        val bmp = c?.let { ui.app.caratulas.cargar(it.albumId, it.id, LADO_GRANDE) }
        tinte = if (bmp == null) esquema.primary else withContext(Dispatchers.Default) { colorDeCaratula(bmp) }
    }
    val tinteAnimado by animateColorAsState(tinte, label = "tinte")
    val fondo = Brush.verticalGradient(
        listOf(lerp(esquema.surface, tinteAnimado, 0.45f), lerp(esquema.surface, tinteAnimado, 0.12f), esquema.surface),
    )

    // Deslizar hacia abajo cierra, como una hoja.
    val bajada = remember { Animatable(0f) }
    val alcance = rememberCoroutineScope()
    val umbralCierre = with(LocalDensity.current) { 140.dp.toPx() }

    Box(
        Modifier
            .fillMaxSize()
            .offset { IntOffset(0, bajada.value.roundToInt()) }
            .background(fondo)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        alcance.launch {
                            if (bajada.value > umbralCierre) ui.reproductorAbierto = false
                            bajada.animateTo(0f)
                        }
                    },
                    onDragCancel = { alcance.launch { bajada.animateTo(0f) } },
                ) { _, dy -> alcance.launch { bajada.snapTo((bajada.value + dy).coerceAtLeast(0f)) } }
            },
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { ui.reproductorAbierto = false }) {
                    Icono(R.drawable.ic_keyboard_arrow_down, stringResource(R.string.cerrar_reproductor))
                }
                Text(
                    stringResource(R.string.reproduciendo),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center,
                )
                Box {
                    IconButton(onClick = { menu = true }, enabled = c != null) {
                        Icono(R.drawable.ic_more_vert, stringResource(R.string.mas_opciones))
                    }
                    if (c != null) MenuCancion(c, menu, { menu = false })
                }
            }

            Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                val movimiento = MaterialTheme.motionScheme
                AnimatedContent(
                    panel,
                    transitionSpec = {
                        // La carátula y el vídeo comparten sitio: el que entra crece desde
                        // un poco más pequeño, como si uno se transformara en el otro.
                        (fadeIn(movimiento.defaultEffectsSpec()) + scaleIn(movimiento.defaultSpatialSpec(), 0.92f)) togetherWith
                            fadeOut(movimiento.fastEffectsSpec())
                    },
                    label = "panel",
                ) { p ->
                    when {
                        c == null -> EstadoVacio(R.drawable.ic_music_note, stringResource(R.string.nada_sonando))
                        p == Panel.LETRA -> VistaLetra(c, estado.reproduciendo)
                        p == Panel.VIDEO && video != null -> if (videoAmpliado) Box(Modifier.fillMaxSize()) else PanelVideo(video, c) { videoAmpliado = true }
                        else -> {
                            // La portada se encoge un poco en pausa: se ve de un vistazo
                            // si suena sin buscar el botón.
                            val escala by animateFloatAsState(if (estado.reproduciendo) 1f else 0.88f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "escala")
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Caratula(
                                    c.albumId, c.id,
                                    Modifier.fillMaxWidth().aspectRatio(1f).scale(escala),
                                    LADO_GRANDE,
                                    RoundedCornerShape(32.dp),
                                )
                            }
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            c?.titulo ?: "—",
                            Modifier.weight(1f, fill = false).basicMarquee(),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                        if (c != null && esExplicita(c)) {
                            Spacer(Modifier.width(8.dp))
                            MarcaExplicita()
                        }
                    }
                    Text(
                        c?.artista.orEmpty(),
                        Modifier.basicMarquee().clickable(enabled = !c?.artista.isNullOrBlank()) {
                            c?.let { ui.ir(Pantalla.Artista(it.artista)) }
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                val favorita = c != null && c.ruta in favoritas
                IconToggleButton(
                    checked = favorita,
                    onCheckedChange = { c?.let { ui.app.estado.alternarFavorita(it.ruta) } },
                    enabled = c != null,
                    shapes = IconButtonDefaults.toggleableShapes(),
                ) {
                    Icono(
                        if (favorita) R.drawable.ic_favorite_relleno else R.drawable.ic_favorite,
                        stringResource(if (favorita) R.string.quitar_me_gusta else R.string.me_gusta),
                        tinte = if (favorita) MaterialTheme.colorScheme.primary else null,
                    )
                }
            }

            val posicion = rememberPosicion(estado.reproduciendo)
            BarraProgreso(posicion, estado.duracionMs, estado.reproduciendo) { ui.reproductor.buscar(it) }

            Row(
                Modifier.fillMaxWidth().padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconToggleButton(checked = estado.aleatorio, onCheckedChange = { ui.reproductor.alternarAleatorio() }, shapes = IconButtonDefaults.toggleableShapes()) {
                    Icono(R.drawable.ic_shuffle, stringResource(R.string.aleatorio))
                }
                FilledTonalIconButton(
                    onClick = { ui.reproductor.anterior() },
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(IconButtonDefaults.mediumContainerSize()),
                ) { Icono(R.drawable.ic_skip_previous_relleno, stringResource(R.string.anterior)) }
                // El botón principal cambia de forma al pulsarlo y es más ancho
                // que alto: la jerarquía de Expressive deja claro cuál es la acción.
                FilledIconButton(
                    onClick = { ui.reproductor.alternar() },
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(IconButtonDefaults.largeContainerSize(IconButtonDefaults.IconButtonWidthOption.Wide)),
                ) {
                    if (estado.cargando) LoadingIndicator(Modifier.size(32.dp), color = MaterialTheme.colorScheme.onPrimary)
                    else Icono(
                        if (estado.reproduciendo) R.drawable.ic_pause_relleno else R.drawable.ic_play_arrow_relleno,
                        stringResource(if (estado.reproduciendo) R.string.pausa else R.string.reproducir),
                        Modifier.size(IconButtonDefaults.largeIconSize),
                    )
                }
                FilledTonalIconButton(
                    onClick = { ui.reproductor.siguiente() },
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(IconButtonDefaults.mediumContainerSize()),
                ) { Icono(R.drawable.ic_skip_next_relleno, stringResource(R.string.siguiente)) }
                IconToggleButton(
                    checked = estado.repetir != Player.REPEAT_MODE_OFF,
                    onCheckedChange = { ui.reproductor.cicloRepetir() },
                    shapes = IconButtonDefaults.toggleableShapes(),
                ) {
                    Icono(
                        if (estado.repetir == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
                        stringResource(when (estado.repetir) {
                            Player.REPEAT_MODE_ONE -> R.string.repetir_una
                            Player.REPEAT_MODE_ALL -> R.string.repetir_todo
                            else -> R.string.repetir
                        }),
                    )
                }
            }

            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                IconToggleButton(
                    checked = panel == Panel.LETRA,
                    onCheckedChange = { panel = if (it) Panel.LETRA else Panel.PORTADA },
                    enabled = c != null,
                    shapes = IconButtonDefaults.toggleableShapes(),
                ) { Icono(R.drawable.ic_lyrics, stringResource(R.string.letra)) }
                AnimatedVisibility(clip != null) {
                    IconToggleButton(
                        checked = panel == Panel.VIDEO,
                        onCheckedChange = {
                            panel = if (it) Panel.VIDEO else Panel.PORTADA
                            videoAmpliado = false
                        },
                        shapes = IconButtonDefaults.toggleableShapes(),
                    ) { Icono(R.drawable.ic_videocam, stringResource(R.string.videoclip)) }
                }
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
                if (etiquetaTemporizador == null) {
                    IconButton(onClick = { menuTemporizador = true }) { Icono(R.drawable.ic_bedtime, stringResource(R.string.temporizador)) }
                } else {
                    TextButton(onClick = { menuTemporizador = true }) {
                        Icono(R.drawable.ic_bedtime, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(etiquetaTemporizador)
                    }
                }
                IconButton(onClick = { cola = true }) { Icono(R.drawable.ic_queue_music, stringResource(R.string.cola)) }
            }
        }
    }

    if (cola) HojaCola { cola = false }
    if (menuTemporizador) HojaTemporizador { menuTemporizador = false }
    if (videoAmpliado && video != null && !video.fallo) VideoPantallaCompleta(video) { videoAmpliado = false }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BarraProgreso(posicion: State<Long>, duracionMs: Long, reproduciendo: Boolean, alBuscar: (Long) -> Unit) {
    var arrastre by remember { mutableStateOf<Float?>(null) }
    // La onda se aplana en pausa y al arrastrar: el movimiento dice «suena».
    val amplitud by animateFloatAsState(if (reproduciendo && arrastre == null) 1f else 0f, label = "onda")
    val fraccion = { arrastre ?: if (duracionMs > 0) (posicion.value.toFloat() / duracionMs).coerceIn(0f, 1f) else 0f }
    Column {
        Box(
            Modifier
                .fillMaxWidth()
                .height(40.dp)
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
            LinearWavyProgressIndicator(progress = fraccion, modifier = Modifier.fillMaxWidth(), amplitude = { amplitud })
        }
        Row(Modifier.fillMaxWidth()) {
            val mostrada = arrastre?.let { (it * duracionMs).toLong() } ?: posicion.value
            Text(Texto.duracion(mostrada), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Text(Texto.duracion(duracionMs), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    val posicion = rememberPosicion(reproduciendo)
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
        lista.animateScrollToItem(activo, -lista.layoutInfo.viewportSize.height / 3)
        desplazamientoPropio--
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = lista, contentPadding = PaddingValues(vertical = 120.dp)) {
            itemsIndexed(letra.versos) { i, v ->
                val esActivo = i == activo
                val alfa by animateFloatAsState(if (esActivo) 1f else 0.45f, label = "alfa")
                Text(
                    if (v.pausa) "•  •  •" else v.texto,
                    Modifier
                        .fillMaxWidth()
                        .clickable { ui.reproductor.buscar(v.inicioMs); seguir = true }
                        .padding(vertical = 8.dp)
                        .graphicsLayer { alpha = alfa },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = if (esActivo) FontWeight.Bold else FontWeight.Medium,
                    color = if (esActivo) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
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
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HojaCola(alCerrar: () -> Unit) {
    val ui = LocalInterfaz.current
    val estado by ui.reproductor.estado.collectAsStateWithLifecycle()
    val bib by ui.app.biblioteca.flujo.collectAsStateWithLifecycle()
    val porRuta = (bib as? EstadoBiblioteca.Lista)?.porRuta.orEmpty()
    val posActual = estado.cola.indexOfFirst { it.indice == estado.indice }
    val siguientes = if (posActual >= 0) estado.cola.drop(posActual + 1) else estado.cola
    val altoFila = with(LocalDensity.current) { 64.dp.toPx() }
    var arrastrando by remember { mutableStateOf<Int?>(null) }
    var dy by remember { mutableFloatStateOf(0f) }

    ModalBottomSheet(onDismissRequest = alCerrar) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.cola), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (siguientes.isNotEmpty()) {
                TextButton(onClick = {
                    // Vacía lo que queda por sonar; la canción en curso sigue.
                    siguientes.map { it.indice }.sortedDescending().forEach(ui.reproductor::quitarDeCola)
                }) { Text(stringResource(R.string.vaciar)) }
            }
        }
        val actual = estado.ruta?.let(porRuta::get)
        if (actual != null) {
            Text(stringResource(R.string.sonando_ahora), Modifier.padding(start = 24.dp, top = 8.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            FilaCancion(actual, true, { alCerrar() })
        }
        if (siguientes.isEmpty()) {
            EstadoVacio(R.drawable.ic_queue_music, stringResource(R.string.cola_vacia))
            return@ModalBottomSheet
        }
        Text(stringResource(R.string.a_continuacion), Modifier.padding(start = 24.dp, top = 8.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 24.dp)) {
            itemsIndexed(siguientes, key = { _, e -> e.indice.toString() + e.ruta }) { pos, entrada ->
                val c = porRuta[entrada.ruta] ?: return@itemsIndexed
                val estadoDeslizar = rememberSwipeToDismissBoxState()
                val moviendo = arrastrando == pos
                SwipeToDismissBox(
                    estadoDeslizar,
                    backgroundContent = {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 24.dp), contentAlignment = Alignment.CenterEnd) {
                            Icono(R.drawable.ic_delete, stringResource(R.string.quitar_de_cola), tinte = MaterialTheme.colorScheme.onErrorContainer)
                        }
                    },
                    modifier = Modifier
                        .animateItem()
                        .graphicsLayer { if (moviendo) { translationY = dy; shadowElevation = 8f } },
                    enableDismissFromStartToEnd = false,
                    onDismiss = { if (it == SwipeToDismissBoxValue.EndToStart) ui.reproductor.quitarDeCola(entrada.indice) },
                ) {
                    // Fondo opaco del color de la hoja: sin él, el rojo de
                    // «quitar» se veía a través de la fila en reposo.
                    FilaCancion(
                        modifier = Modifier.background(BottomSheetDefaults.ContainerColor),
                        c = c,
                        activa = false,
                        alPulsar = { ui.reproductor.saltarA(entrada.indice) },
                        final = {
                            // Con aleatorio la cola mostrada es el barajado y no
                            // el orden real: mover ahí no significaría nada.
                            if (!estado.aleatorio) {
                                Box(
                                    Modifier.size(40.dp).pointerInput(entrada) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = { arrastrando = pos; dy = 0f },
                                            onDragEnd = {
                                                val destino = (pos + (dy / altoFila).roundToInt()).coerceIn(0, siguientes.lastIndex)
                                                if (destino != pos) ui.reproductor.mover(entrada.indice, siguientes[destino].indice)
                                                arrastrando = null
                                                dy = 0f
                                            },
                                            onDragCancel = { arrastrando = null; dy = 0f },
                                        ) { _, arrastre -> dy += arrastre.y }
                                    },
                                    contentAlignment = Alignment.Center,
                                ) { Icono(R.drawable.ic_drag_handle, stringResource(R.string.mover)) }
                            }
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
