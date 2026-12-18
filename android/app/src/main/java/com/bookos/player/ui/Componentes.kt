package com.bookos.player.ui

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.IntrinsicSize
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.lazy.LazyListState
import kotlinx.coroutines.delay
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableFloatStateOf
import kotlinx.coroutines.Job
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bookos.player.R
import com.bookos.player.app
import com.bookos.player.datos.Cancion

@Composable
fun Icono(@DrawableRes id: Int, descripcion: String?, modifier: Modifier = Modifier, tinte: Color? = null) {
    if (tinte == null) Icon(painterResource(id), descripcion, modifier)
    else Icon(painterResource(id), descripcion, modifier, tint = tinte)
}

/**
 * Carátula de un álbum. [lado] son los píxeles que se piden al decodificar:
 * pedir más de los que se pintan solo gasta memoria.
 */
@Composable
fun Caratula(
    albumId: Long,
    cancionId: Long,
    modifier: Modifier = Modifier,
    lado: Int = LADO_LISTA,
    forma: Shape = FormaCaratula,
) {
    val caratulas = LocalContext.current.app.caratulas
    var imagen by remember(albumId, lado) { mutableStateOf(caratulas.enCache(albumId, lado)?.asImageBitmap()) }
    LaunchedEffect(albumId, lado) {
        if (imagen == null) imagen = caratulas.cargar(albumId, cancionId, lado)?.asImageBitmap()
    }
    Box(
        modifier.clip(forma).background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        val img = imagen
        if (img != null) {
            Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Icono(R.drawable.ic_music_note, null, Modifier.fillMaxSize(0.4f), MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun Caratula(c: Cancion, modifier: Modifier = Modifier, lado: Int = LADO_LISTA, forma: Shape = FormaCaratula) {
    if (c.uriRemota == null || c.id > 0) {
        Caratula(c.albumId, c.id, modifier, lado, forma)
        return
    }
    // Mismo camino que Caratulas.cargar(cancion): aquí se repetía aparte y no
    // pedía la miniatura grande, así que a sangre se veía la de 512 px.
    val app = LocalContext.current.app
    val disponibles by app.descargasYouTube.disponibles.collectAsStateWithLifecycle()
    var imagen by remember(c.ruta, disponibles, lado) { mutableStateOf(app.caratulas.enCache(c, lado)?.asImageBitmap()) }
    LaunchedEffect(c.ruta, disponibles, lado) { if (imagen == null) imagen = app.caratulas.cargar(c, lado)?.asImageBitmap() }
    Box(modifier.clip(forma).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
        val img = imagen
        if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icono(R.drawable.ic_music_note, null, Modifier.fillMaxSize(0.4f), MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Carga en segundo plano las carátulas de las filas que vienen por debajo, para
 * que al llegar ya estén en memoria y no aparezca el icono vacío. Si el
 * desplazamiento cambia, la tanda anterior se cancela y sigue desde lo nuevo.
 * [antes] son los elementos de la lista que no son canciones (la cabecera).
 */
@Composable
fun PrecargarCaratulas(estado: LazyListState, canciones: List<Cancion>, antes: Int = 0) {
    val caratulas = LocalContext.current.app.caratulas
    LaunchedEffect(estado, canciones) {
        snapshotFlow { estado.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .distinctUntilChanged()
            .collectLatest { ultimo ->
                val desde = (ultimo + 1 - antes).coerceIn(0, canciones.size)
                canciones.subList(desde, (desde + 30).coerceAtMost(canciones.size)).forEach { caratulas.cargar(it, LADO_LISTA) }
            }
    }
}

/** Miniatura de YouTube Music: la misma caja que [Caratula], pero desde una URL. */
@Composable
fun CaratulaUrl(
    url: String?,
    modifier: Modifier = Modifier,
    lado: Int = LADO_LISTA,
    forma: Shape = FormaCaratula,
) {
    val caratulas = LocalContext.current.app.caratulas
    var imagen by remember(url, lado) { mutableStateOf(url?.let { caratulas.enCache(it, lado) }?.asImageBitmap()) }
    LaunchedEffect(url, lado) {
        if (imagen == null && url != null) imagen = caratulas.cargar(url, lado)?.asImageBitmap()
    }
    Box(
        modifier.clip(forma).background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        val img = imagen
        if (img != null) {
            Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Icono(R.drawable.ic_music_note, null, Modifier.fillMaxSize(0.4f), MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

const val LADO_LISTA = 144
const val LADO_REJILLA = 384
const val LADO_GRANDE = 768
/** El ancho de la carátula a sangre del reproductor: a 768 px se veía borrosa en 1080 de pantalla. */
const val LADO_COMPLETO = 1080

/**
 * La foto del artista si el ordenador la consiguió; si no, la carátula de una
 * de sus canciones, que es lo que se veía antes y nunca queda vacío.
 */
@Composable
fun FotoArtista(nombre: String, muestra: Cancion, lado: Int, forma: Shape, modifier: Modifier = Modifier) {
    val app = LocalContext.current.app
    val ajustes by app.estado.ajustes.collectAsStateWithLifecycle()
    val llegadas by app.fotosArtistas.llegadas.collectAsStateWithLifecycle()
    val archivo = remember(nombre, llegadas, ajustes.fotosArtistas) { if (ajustes.fotosArtistas) app.fotosArtistas.de(nombre) else null }
    if (archivo == null) {
        Caratula(muestra, modifier, lado, forma)
        return
    }
    var imagen by remember(archivo, lado) { mutableStateOf(app.caratulas.enCache(archivo, lado)?.asImageBitmap()) }
    LaunchedEffect(archivo, lado) { if (imagen == null) imagen = app.caratulas.cargar(archivo, lado)?.asImageBitmap() }
    Box(modifier.clip(forma).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        imagen?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

/** La «E» de contenido explícito, como en YouTube Music y en escritorio. */
@Composable
fun MarcaExplicita(modifier: Modifier = Modifier) {
    Box(
        modifier.size(16.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.onSurfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "E",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.surface,
        )
    }
}

/** Si a esta canción le toca la «E»: lo dice el ordenador al sincronizar, y se puede ocultar en Ajustes. */
@Composable
fun esExplicita(c: Cancion): Boolean {
    val estado = LocalContext.current.app.estado
    val ajustes by estado.ajustes.collectAsStateWithLifecycle()
    val explicitas by estado.explicitas.collectAsStateWithLifecycle()
    return ajustes.marcarExplicitas && c.ruta in explicitas
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilaCancion(
    c: Cancion,
    activa: Boolean,
    alPulsar: () -> Unit,
    modifier: Modifier = Modifier,
    secundaria: String = listOf(c.artista, c.album).filter { it.isNotBlank() }.joinToString(" · "),
    numero: Int? = null,
    extras: List<AccionMenu> = emptyList(),
    final: (@Composable () -> Unit)? = null,
    huecoVideo: Boolean = c.esVideo,
    seleccionMultiple: Boolean = true,
    // En la cola la fila ya se desliza para quitarla: dos gestos horizontales chocarían.
    deslizarSiguiente: Boolean = true,
    // En una lista con vídeos todas las filas reservan su ancho, para que los títulos queden alineados.
) {
    val ui = LocalInterfaz.current
    val teclado = LocalSoftwareKeyboardController.current
    val seleccionando = seleccionMultiple && ui.seleccion.isNotEmpty()
    val elegida = c.ruta in ui.seleccion
    var menu by remember { mutableStateOf(false) }
    val colores = MaterialTheme.colorScheme
    // Deslizar a la derecha pone la canción a continuación, como en Bitchord:
    // la acción más usada de la cola sin abrir dos niveles de menú.
    var desliz by remember(c.ruta) { mutableFloatStateOf(0f) }
    var retorno by remember(c.ruta) { mutableStateOf<Job?>(null) }
    val descargada = if (c.uriRemota != null) {
        val disponibles by ui.app.descargasYouTube.disponibles.collectAsStateWithLifecycle()
        c.id > 0 || c.ruta.substringAfter("://") in disponibles
    } else ui.app.sincronizador.idCancionCopiada(c.ruta) != null
    val umbral = with(LocalDensity.current) { 96.dp.toPx() }
    val haptica = LocalHapticFeedback.current
    val alcance = rememberCoroutineScope()
    val avisoSiguiente = stringResource(R.string.aviso_a_continuacion)
    val armado = desliz >= umbral
    Box(modifier.fillMaxWidth()) {
    if (desliz > 0f) Row(
        Modifier.matchParentSize().padding(start = 32.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icono(R.drawable.ic_queue_play_next, null, Modifier.scale(if (armado) 1.15f else 1f), if (armado) colores.primary else colores.onSurfaceVariant)
    }
    Row(
        Modifier
            .offset { IntOffset(desliz.roundToInt(), 0) }
            .draggable(
                rememberDraggableState { d ->
                    val antes = desliz >= umbral
                    // Pasado el umbral el dedo arrastra con resistencia, para que se note el tope.
                    val paso = if (antes) d / 3 else d
                    desliz = (desliz + paso).coerceIn(0f, umbral * 1.5f)
                    if (antes != (desliz >= umbral)) haptica.performHapticFeedback(HapticFeedbackType.SegmentTick)
                },
                Orientation.Horizontal,
                enabled = deslizarSiguiente && !seleccionando,
                onDragStarted = { retorno?.cancel() },
                onDragStopped = {
                    if (desliz >= umbral) {
                        haptica.performHapticFeedback(HapticFeedbackType.Confirm)
                        ui.reproductor.reproducirDespues(listOf(c))
                        ui.avisarBreve(avisoSiguiente)
                    }
                    // Un solo retorno por gesto evita que el último movimiento lo cancele.
                    retorno = alcance.launch {
                        animate(desliz, 0f, animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)) { valor, _ ->
                            desliz = valor
                        }
                    }
                },
            )
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            // La que suena ya se distingue por el título en primario: el relleno
            // fuerte se reserva para la selección, que sí necesita destacar.
            .background(if (elegida) colores.secondaryContainer else if (activa) colores.surfaceContainerHigh else Color.Transparent)
            .combinedClickable(
                onClick = { if (seleccionando) ui.alternarSeleccion(c) else alPulsar() },
                onLongClick = if (seleccionMultiple) ({ teclado?.hide(); ui.alternarSeleccion(c) }) else null,
                onLongClickLabel = stringResource(if (seleccionMultiple) R.string.seleccionar_cancion else R.string.mas_opciones),
            )
            .heightIn(min = 72.dp)
            .padding(start = 8.dp, end = 0.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (seleccionando) {
            Checkbox(checked = elegida, onCheckedChange = null)
            Spacer(Modifier.width(16.dp))
        } else if (numero != null) {
            Text(
                numero.toString(),
                Modifier.width(32.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = if (activa) colores.primary else colores.onSurfaceVariant,
            )
        } else {
            // Todas arrancan en la misma línea; la de vídeo sobresale por la
            // derecha, que es lo que la distingue. El hueco fijo alinea los títulos.
            Box(Modifier.width(if (huecoVideo) 80.dp else 56.dp), contentAlignment = Alignment.CenterStart) {
                Caratula(c, if (c.esVideo) Modifier.size(80.dp, 45.dp) else Modifier.size(56.dp))
            }
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                c.titulo,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (activa) FontWeight.SemiBold else null,
                color = if (activa) colores.primary else colores.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val explicita = esExplicita(c)
            if (secundaria.isNotEmpty() || explicita) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (explicita) {
                        MarcaExplicita()
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        secundaria,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colores.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (descargada) {
            Box(
                Modifier.padding(start = 8.dp).size(24.dp).clip(CircleShape).background(colores.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icono(R.drawable.ic_check, stringResource(R.string.sin_conexion), Modifier.size(16.dp), colores.onPrimaryContainer)
            }
        }
        if (activa) {
            val reproduccion by LocalInterfaz.current.reproductor.estado.collectAsStateWithLifecycle()
            Icono(
                if (reproduccion.reproduciendo) R.drawable.ic_bar_chart else R.drawable.ic_pause_relleno,
                stringResource(if (reproduccion.reproduciendo) R.string.sonando_ahora else R.string.en_pausa),
                Modifier.padding(horizontal = 8.dp).size(20.dp),
                colores.primary,
            )
        }
        if (final != null) final()
        Box {
            IconButton(onClick = { menu = true }) {
                Icono(R.drawable.ic_more_vert, stringResource(R.string.mas_opciones))
            }
            MenuCancion(c, menu, { menu = false }, extras)
        }
    }
    }
}

class OpcionMenu(@DrawableRes val icono: Int, val texto: String, val detalle: String? = null, val accion: () -> Unit)

/**
 * Menú agrupado de M3 Expressive dentro de su contenedor: el mismo en las
 * canciones y en los «⋮» de las pantallas. [grupos] vacíos se omiten.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MenuAgrupado(abierto: Boolean, alCerrar: () -> Unit, grupos: List<List<OpcionMenu>>) {
    DropdownMenuPopup(expanded = abierto, onDismissRequest = alCerrar) {
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 3.dp) {
            Column(Modifier.width(IntrinsicSize.Max).widthIn(min = 200.dp).padding(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                GruposMenu(grupos.filter { it.isNotEmpty() }, alCerrar)
            }
        }
    }
}

/** [gruposAntes]: bloques que ya van encima (la fila rápida), para que las formas cuenten con ellos. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GruposMenu(grupos: List<List<OpcionMenu>>, alCerrar: () -> Unit, gruposAntes: Int = 0) {
    grupos.forEachIndexed { g, opciones ->
        DropdownMenuGroup(
            shapes = MenuDefaults.groupShape(g + gruposAntes, grupos.size + gruposAntes),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            opciones.forEachIndexed { i, o ->
                DropdownMenuItem(
                    onClick = { alCerrar(); o.accion() },
                    text = { Text(o.texto) },
                    shape = MenuDefaults.itemShape(i, opciones.size).shape,
                    leadingIcon = { Icono(o.icono, null) },
                    supportingText = o.detalle?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                )
            }
        }
    }
}

data class AccionMenu(@DrawableRes val icono: Int, val texto: String, val accion: () -> Unit)

@Composable
fun MenuCancion(c: Cancion, abierto: Boolean, alCerrar: () -> Unit, extras: List<AccionMenu> = emptyList()) {
    // Cada fila de una lista lleva su menú: cerrado no se compone. Antes leía
    // cuatro flujos y recorría todos los álbumes y artistas por fila al desplazar.
    // Se mantiene un momento tras cerrar para que se vea la animación de salida.
    var compuesto by remember { mutableStateOf(abierto) }
    LaunchedEffect(abierto) {
        if (abierto) compuesto = true
        else { delay(400); compuesto = false }
    }
    if (!abierto && !compuesto) return
    val ui = LocalInterfaz.current
    val favoritas by ui.app.estado.favoritos.collectAsStateWithLifecycle()
    val favorita = c.ruta in favoritas
    val avisoSiguiente = stringResource(R.string.aviso_a_continuacion)
    val avisoCola = stringResource(R.string.aviso_en_cola)
    val descargadas by ui.app.descargasYouTube.disponibles.collectAsStateWithLifecycle()
    val bib by ui.app.biblioteca.flujo.collectAsStateWithLifecycle()
    val remotas by ui.app.estado.remotas.collectAsStateWithLifecycle()
    val enBiblioteca = bib as? com.bookos.player.datos.EstadoBiblioteca.Lista
    val conAlbum = enBiblioteca?.albumes?.any { it.id == c.albumId } == true || remotas.values.any { it.albumId == c.albumId }
    val conArtista = enBiblioteca?.artistas?.any { it.nombre == c.artista } == true || (c.artista.isNotBlank() && remotas.values.any { it.artista == c.artista })
    val guardada = c.uriRemota != null && (c.id > 0 || c.ruta.substringAfter("://") in descargadas)
    // Menú agrupado de M3 Expressive: todo a la vista en bloques, sin el submenú
    // «Más opciones» que escondía ir al álbum o al artista detrás de un toque más.
    val siguiente = OpcionMenu(R.drawable.ic_queue_play_next, stringResource(R.string.reproducir_a_continuacion)) {
        ui.reproductor.reproducirDespues(listOf(c))
        ui.avisarBreve(avisoSiguiente)
    }
    // Fila de acciones rápidas arriba, como el prototipo: lo que más se toca. La
    // tercera es la propia de quien abre el menú (el temporizador en el reproductor).
    val rapidas = listOf(
        OpcionMenu(if (favorita) R.drawable.ic_favorite_relleno else R.drawable.ic_favorite, stringResource(if (favorita) R.string.quitar_me_gusta else R.string.me_gusta)) {
            ui.app.estado.registrarRemotas(listOf(c))
            ui.app.estado.alternarFavorita(c.ruta)
        },
        OpcionMenu(R.drawable.ic_playlist_add, stringResource(R.string.anadir_a_lista)) { ui.elegirLista(listOf(c)) },
        extras.firstOrNull()?.let { OpcionMenu(it.icono, it.texto, accion = it.accion) } ?: siguiente,
    )
    val grupos = listOf(
        listOfNotNull(
            siguiente.takeIf { it !in rapidas },
            OpcionMenu(R.drawable.ic_queue_music, stringResource(R.string.anadir_a_cola)) {
                ui.reproductor.anadirACola(listOf(c))
                ui.avisarBreve(avisoCola)
            },
            if (c.uriRemota == null) null else OpcionMenu(if (guardada) R.drawable.ic_check else R.drawable.ic_download, stringResource(if (guardada) R.string.sin_conexion else R.string.descargar)) {
                if (!guardada) ui.app.descargasYouTube.encolar(listOf(c))
                ui.ir(Pantalla.DescargasYouTube)
            },
        ),
        listOfNotNull(
            if (conAlbum) OpcionMenu(R.drawable.ic_album, stringResource(R.string.ir_al_album), c.album.ifBlank { null }) { ui.ir(Pantalla.Album(c.albumId)) } else null,
            if (conArtista) OpcionMenu(R.drawable.ic_person, stringResource(R.string.ir_al_artista), c.artista) { ui.ir(Pantalla.Artista(c.artista)) } else null,
            OpcionMenu(R.drawable.ic_info, stringResource(R.string.detalles)) { ui.detalles = c },
            if (c.uriRemota == null) OpcionMenu(R.drawable.ic_edit, stringResource(R.string.editar_detalles)) { ui.editar = c } else null,
        ),
        extras.drop(1).map { OpcionMenu(it.icono, it.texto, accion = it.accion) },
    ).filter { it.isNotEmpty() }
    // DropdownMenuPopup no pone contenedor: sin esta superficie los grupos flotaban
    // sueltos sobre la carátula. Grupos un tono por encima del contenedor.
    val esquema = MaterialTheme.colorScheme
    DropdownMenuPopup(expanded = abierto, onDismissRequest = alCerrar) {
        Surface(shape = RoundedCornerShape(24.dp), color = esquema.surfaceContainer, shadowElevation = 3.dp) {
            Column(Modifier.width(288.dp).padding(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    rapidas.forEachIndexed { i, o ->
                        val r = 20.dp
                        val p = 4.dp
                        Surface(
                            onClick = { alCerrar(); o.accion() },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(if (i == 0) r else p, if (i == rapidas.lastIndex) r else p, p, p),
                            color = esquema.surfaceContainerHigh,
                        ) {
                            Column(Modifier.padding(horizontal = 4.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Icono(o.icono, null)
                                Spacer(Modifier.height(6.dp))
                                Text(o.texto, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                GruposMenu(grupos, alCerrar, gruposAntes = 1)
            }
        }
    }
}

@Composable
fun ItemMenu(@DrawableRes icono: Int, texto: String, alCerrar: () -> Unit, accion: () -> Unit) {
    DropdownMenuItem(
        text = { Text(texto) },
        leadingIcon = { Icono(icono, null) },
        onClick = { alCerrar(); accion() },
    )
}

/** Reproducir y Aleatorio en la cabecera de álbumes, artistas y listas. */
@Composable
fun BotonesReproducir(canciones: List<Cancion>, modifier: Modifier = Modifier) {
    val ui = LocalInterfaz.current
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = { ui.reproductor.reproducir(canciones); ui.reproductorAbierto = true },
            enabled = canciones.isNotEmpty(),
            modifier = Modifier.weight(1f).height(48.dp),
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
        ) {
            Icono(R.drawable.ic_play_arrow_relleno, null, Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.reproducir))
        }
        FilledTonalButton(
            onClick = { ui.reproductor.reproducir(canciones, aleatorio = true); ui.reproductorAbierto = true },
            enabled = canciones.isNotEmpty(),
            modifier = Modifier.weight(1f).height(48.dp),
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
        ) {
            Icono(R.drawable.ic_shuffle, null, Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.aleatorio))
        }
    }
}

@Composable
fun EstadoVacio(@DrawableRes icono: Int, titulo: String, detalle: String? = null, modifier: Modifier = Modifier, accion: (@Composable () -> Unit)? = null) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icono(icono, null, Modifier.size(48.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        Text(titulo, style = MaterialTheme.typography.titleMedium)
        if (detalle != null) {
            Text(
                detalle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
        if (accion != null) {
            Spacer(Modifier.height(8.dp))
            accion()
        }
    }
}

@Composable
fun TituloSeccion(texto: String, modifier: Modifier = Modifier, accion: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 24.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(texto, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        accion?.invoke()
    }
}
