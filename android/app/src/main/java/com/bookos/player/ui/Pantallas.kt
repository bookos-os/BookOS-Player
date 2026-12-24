package com.bookos.player.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import com.bookos.player.datos.OrdenLista
import com.bookos.player.datos.cancionesDeLista
import androidx.compose.runtime.produceState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import kotlinx.coroutines.flow.drop
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.animation.core.animate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bookos.player.R
import com.bookos.player.datos.Cancion
import com.bookos.player.datos.EstadoBiblioteca
import com.bookos.player.datos.Periodo
import com.bookos.player.datos.Texto
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.lerp
import com.bookos.player.datos.M3u
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape

/**
 * Esqueleto común: barra superior grande que se pliega al desplazar, como
 * piden las pautas de Material 3 Expressive para pantallas de contenido.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PantallaBase(
    titulo: String,
    subtitulo: String? = null,
    compacta: Boolean = false,
    // Las pestañas de la barra no llevan flecha; cuáles son lo elige el usuario.
    conAtras: Boolean = LocalPantalla.current !in LocalInterfaz.current.raices,
    acciones: @Composable () -> Unit = {},
    fab: @Composable () -> Unit = {},
    contenido: @Composable (PaddingValues) -> Unit,
) {
    val ui = LocalInterfaz.current
    val plegado = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    // Subir la lista por código no pasa por el desplazamiento anidado, así que
    // la barra grande seguiría plegada arriba del todo: se despliega a mano.
    if (!conAtras) AlTocarPestanaActiva {
        animate(plegado.state.heightOffset, 0f) { v, _ -> plegado.state.heightOffset = v }
    }
    Scaffold(
        modifier = Modifier.nestedScroll(plegado.nestedScrollConnection),
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0),
        // Por encima de la barra flotante, que tapa el borde inferior.
        floatingActionButton = { if (ui.seleccion.isEmpty()) Box(Modifier.padding(bottom = LocalRellenoInferior.current)) { fab() } },
        topBar = {
            if (ui.seleccion.isNotEmpty()) BarraSeleccion(Modifier.statusBarsPadding())
            else if (compacta) TopAppBar(
                title = { Text(titulo, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    if (conAtras) IconButton(onClick = { ui.atras() }) { Icono(R.drawable.ic_arrow_back, stringResource(R.string.atras)) }
                },
                actions = { acciones() },
            ) else LargeFlexibleTopAppBar(
                title = { Text(titulo, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                subtitle = subtitulo?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                navigationIcon = {
                    if (conAtras) {
                        IconButton(onClick = { ui.atras() }) { Icono(R.drawable.ic_arrow_back, stringResource(R.string.atras)) }
                    }
                },
                actions = { acciones() },
                scrollBehavior = plegado,
            )
        },
        content = { r ->
            val inferior = LocalRellenoInferior.current
            contenido(PaddingValues(top = r.calculateTopPadding(), bottom = r.calculateBottomPadding() + inferior))
        },
    )
}

/** Ejecuta [subir] cada vez que se toca la pestaña ya activa; nunca al componer. */
@Composable
fun AlTocarPestanaActiva(subir: suspend () -> Unit) {
    val ui = LocalInterfaz.current
    val subirActual by rememberUpdatedState(subir)
    LaunchedEffect(Unit) { snapshotFlow { ui.subirArriba }.drop(1).collect { subirActual() } }
}

/** Estado de la lista de una pestaña raíz: vuelve arriba al tocar otra vez la pestaña. */
@Composable
fun rememberListaRaiz(): LazyListState {
    val estado = rememberLazyListState()
    AlTocarPestanaActiva { estado.animateScrollToItem(0) }
    return estado
}

@Composable
fun rememberRejillaRaiz(): LazyGridState {
    val estado = rememberLazyGridState()
    AlTocarPestanaActiva { estado.animateScrollToItem(0) }
    return estado
}

/**
 * La biblioteca local junto con las canciones del ordenador. Se compone una vez
 * en [AppBookOS] y llega a las pantallas por [LocalBiblioteca]: calculada dentro
 * de cada pantalla, el remember moría con ella y cada cambio de pestaña la
 * rehacía entera en el primer fotograma de la transición.
 */
class Biblioteca(val estado: EstadoBiblioteca, val combinada: EstadoBiblioteca.Lista?)

val LocalBiblioteca = compositionLocalOf<Biblioteca> { error("sin biblioteca: falta AppBookOS") }

@Composable
fun recordarBiblioteca(): Biblioteca {
    val ui = LocalInterfaz.current
    val estado by ui.app.biblioteca.flujo.collectAsStateWithLifecycle()
    val remotas by ui.app.estado.remotas.collectAsStateWithLifecycle()
    val combinada = remember(estado, remotas) {
        val local = estado as? EstadoBiblioteca.Lista
        val nuevas = remotas.values.filter { c ->
            ui.app.sincronizador.rutasPosibles(c.ruta.substringAfter("://")).none { it in local?.porRuta.orEmpty() }
        }
        val alias = remotas.mapValues { (ruta, c) ->
            ui.app.sincronizador.rutasPosibles(ruta.substringAfter("://")).firstNotNullOfOrNull(local?.porRuta.orEmpty()::get)
                ?.copy(ruta = ruta, uriRemota = c.uriRemota, miniaturaRemota = c.miniaturaRemota) ?: c
        }
        if (nuevas.isEmpty()) local?.copy(porRuta = local.porRuta + alias) else {
            val canciones = local?.canciones.orEmpty() + nuevas
            val albumes = nuevas.groupBy { it.albumId }.map { (id, pistas) ->
                com.bookos.player.datos.Album(id, pistas.first().album.ifBlank { pistas.first().titulo }, pistas.first().artista, 0, pistas)
            }
            val artistas = canciones.filter { it.artista.isNotBlank() }.groupBy { it.artista }.map { (nombre, pistas) ->
                com.bookos.player.datos.Artista(nombre, pistas, pistas.distinctBy { it.albumId }.size)
            }
            EstadoBiblioteca.Lista(canciones, local?.albumes.orEmpty() + albumes, artistas,
                canciones.associateBy { it.ruta } + alias, local?.carpetas.orEmpty())
        }
    }
    return remember(estado, combinada) { Biblioteca(estado, combinada) }
}

@Composable
fun ConBiblioteca(contenido: @Composable (EstadoBiblioteca.Lista) -> Unit) {
    val (estado, combinada) = LocalBiblioteca.current.let { it.estado to it.combinada }
    when {
        combinada != null -> contenido(combinada)
        estado is EstadoBiblioteca.Cargando -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Cargando() }
        else -> SinPermiso()
    }
}

// ── Canciones ──────────────────────────────────────────────────────────────
private enum class Orden { TITULO, ARTISTA, ALBUM, RECIENTES }

@Composable
fun PantallaCanciones(filtro: Filtro?) = ConBiblioteca { bib ->
    val ui = LocalInterfaz.current
    val escuchadas by ui.app.estado.escuchadas.collectAsStateWithLifecycle()
    val versionStats by ui.app.estadisticas.version.collectAsStateWithLifecycle()
    var orden by rememberSaveable { mutableStateOf(Orden.TITULO) }
    val actual by ui.reproductor.estado.collectAsStateWithLifecycle()

    val lista = remember(bib, filtro, orden, escuchadas, versionStats) {
        val base = when (filtro) {
            null -> bib.canciones
            Filtro.RECIENTES -> {
                val semana = System.currentTimeMillis() / 1000 - 7 * 24 * 3600
                bib.canciones.filter { it.anadidaSeg >= semana }.sortedByDescending { it.anadidaSeg }
            }
            Filtro.SIN_ESCUCHAR -> bib.canciones.filter { it.ruta !in escuchadas }
            Filtro.TOP_MES -> ui.app.estadisticas.masEscuchadas(Periodo.MES, bib.porRuta)
            Filtro.DUPLICADOS -> Texto.gruposDuplicados(bib.canciones).flatten()
        }
        // Los filtros con orden propio (ranking, grupos de duplicados) lo
        // conservan; el resto se ordena por la columna elegida.
        if (filtro == Filtro.TOP_MES || filtro == Filtro.DUPLICADOS || filtro == Filtro.RECIENTES) base
        else when (orden) {
            Orden.TITULO -> base
            Orden.ARTISTA -> base.sortedWith(compareBy(Texto.ORDEN) { it.artista })
            Orden.ALBUM -> base.sortedWith(compareBy<Cancion, String>(Texto.ORDEN) { it.album }.thenBy { it.numeroPista })
            Orden.RECIENTES -> base.sortedByDescending { it.anadidaSeg }
        }
    }
    val titulo = when (filtro) {
        null -> stringResource(R.string.canciones)
        Filtro.RECIENTES -> stringResource(R.string.anadidas_recientemente)
        Filtro.SIN_ESCUCHAR -> stringResource(R.string.sin_escuchar)
        Filtro.TOP_MES -> stringResource(R.string.mas_escuchadas_mes)
        Filtro.DUPLICADOS -> stringResource(R.string.duplicadas)
    }
    PantallaBase(
        titulo = titulo,
        subtitulo = pluralStringResource(R.plurals.n_canciones, lista.size, lista.size),
        conAtras = filtro != null,
        acciones = { if (filtro == null) BotonBuscar() },
    ) { relleno ->
        val estadoLista = rememberListaRaiz()
        PrecargarCaratulas(estadoLista, lista, antes = 1)
        LazyColumn(Modifier.fillMaxSize(), state = estadoLista, contentPadding = relleno) {
            item(key = "cabecera") {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    BotonesReproducir(lista)
                    if (filtro == null) {
                        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Orden.entries.forEach { o ->
                                FilterChip(
                                    selected = orden == o,
                                    onClick = { orden = o },
                                    label = {
                                        Text(stringResource(when (o) {
                                            Orden.TITULO -> R.string.orden_titulo
                                            Orden.ARTISTA -> R.string.orden_artista
                                            Orden.ALBUM -> R.string.orden_album
                                            Orden.RECIENTES -> R.string.orden_recientes
                                        }))
                                    },
                                )
                            }
                        }
                    }
                }
            }
            if (lista.isEmpty()) {
                item { EstadoVacio(R.drawable.ic_music_note, stringResource(R.string.nada_aqui), stringResource(R.string.nada_aqui_detalle)) }
            }
            itemsIndexed(lista, key = { _, c -> c.ruta }, contentType = { _, _ -> "cancion" }) { i, c ->
                FilaCancion(
                    c,
                    activa = c.ruta == actual.ruta,
                    alPulsar = { ui.reproductor.reproducir(lista, i) },
                    secundaria = if (filtro == Filtro.DUPLICADOS) "${c.artista} · ${Texto.origen(c)}"
                    else listOf(c.artista, c.album).filter { it.isNotBlank() }.joinToString(" · "),
                )
            }
        }
    }
}

@Composable
fun BotonBuscar() {
    val ui = LocalInterfaz.current
    IconButton(onClick = { ui.ir(Pantalla.Busqueda) }) { Icono(R.drawable.ic_search, stringResource(R.string.buscar)) }
}

// ── Álbumes ────────────────────────────────────────────────────────────────
@Composable
fun PantallaAlbumes() = ConBiblioteca { bib ->
    val ui = LocalInterfaz.current
    PantallaBase(
        titulo = stringResource(R.string.albumes),
        subtitulo = pluralStringResource(R.plurals.n_albumes, bib.albumes.size, bib.albumes.size),
        conAtras = false,
        acciones = { BotonBuscar() },
    ) { relleno ->
        if (bib.albumes.isEmpty()) {
            EstadoVacio(R.drawable.ic_album, stringResource(R.string.sin_albumes), modifier = Modifier.padding(relleno))
            return@PantallaBase
        }
        LazyVerticalGrid(
            GridCells.Adaptive(152.dp),
            Modifier.fillMaxSize(),
            state = rememberRejillaRaiz(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = relleno.calculateTopPadding() + 8.dp, bottom = relleno.calculateBottomPadding() + 16.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(bib.albumes, key = { it.id }) { a ->
                FichaRejilla(
                    titulo = a.nombre.ifBlank { stringResource(R.string.album_desconocido) },
                    detalle = a.artista,
                    alPulsar = { ui.ir(Pantalla.Album(a.id)) },
                    canciones = a.canciones,
                ) { Caratula(a.canciones.first(), Modifier.fillMaxSize(), LADO_REJILLA, FormaFicha) }
            }
        }
    }
}

@Composable
fun FichaRejilla(titulo: String, detalle: String, alPulsar: () -> Unit, modifier: Modifier = Modifier, canciones: List<Cancion> = emptyList(), arte: @Composable BoxScope.() -> Unit) {
    val ui = LocalInterfaz.current
    var menu by remember(titulo) { mutableStateOf(false) }
    Column(modifier.combinedClickable(
        onClick = alPulsar,
        onLongClick = if (canciones.isEmpty()) null else ({ menu = true }),
        onLongClickLabel = stringResource(R.string.mas_opciones),
    )) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            arte()
            DropdownMenu(menu, { menu = false }) {
                ItemMenu(R.drawable.ic_play_arrow_relleno, stringResource(R.string.reproducir), { menu = false }) {
                    ui.reproductor.reproducir(canciones); ui.reproductorAbierto = true
                }
                ItemMenu(R.drawable.ic_shuffle, stringResource(R.string.aleatorio), { menu = false }) {
                    ui.reproductor.reproducir(canciones, aleatorio = true); ui.reproductorAbierto = true
                }
                ItemMenu(R.drawable.ic_queue_play_next, stringResource(R.string.reproducir_a_continuacion), { menu = false }) { ui.reproductor.reproducirDespues(canciones) }
                ItemMenu(R.drawable.ic_queue_music, stringResource(R.string.anadir_a_cola), { menu = false }) { ui.reproductor.anadirACola(canciones) }
                ItemMenu(R.drawable.ic_playlist_add, stringResource(R.string.anadir_a_lista), { menu = false }) { ui.elegirLista(canciones) }
                if (canciones.any { it.uriRemota != null }) ItemMenu(R.drawable.ic_download, stringResource(R.string.descargar), { menu = false }) {
                    ui.app.descargasYouTube.encolar(canciones)
                    ui.ir(Pantalla.DescargasYouTube)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(titulo, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (detalle.isNotBlank()) {
            Text(
                detalle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun PantallaAlbum(id: Long) = ConBiblioteca { bib ->
    val ui = LocalInterfaz.current
    val actual by ui.reproductor.estado.collectAsStateWithLifecycle()
    val album = bib.albumes.firstOrNull { it.id == id }
    if (album == null) {
        PantallaBase(stringResource(R.string.albumes)) { EstadoVacio(R.drawable.ic_album, stringResource(R.string.no_disponible), modifier = Modifier.padding(it)) }
        return@ConBiblioteca
    }
    val duracion = album.canciones.sumOf { it.duracionMs }
    PantallaBase(titulo = album.nombre.ifBlank { stringResource(R.string.album_desconocido) }) { relleno ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = relleno) {
            item(key = "cabecera") {
                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Caratula(album.canciones.first(), Modifier.size(240.dp), LADO_GRANDE, RoundedCornerShape(28.dp))
                    Spacer(Modifier.height(16.dp))
                    Text(
                        album.artista,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable(enabled = album.artista.isNotBlank()) { ui.ir(Pantalla.Artista(album.canciones.first().artista)) },
                    )
                    Text(
                        listOfNotNull(
                            album.anio.takeIf { it > 0 }?.toString(),
                            pluralStringResource(R.plurals.n_canciones, album.canciones.size, album.canciones.size),
                            Texto.duracion(duracion),
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                    BotonesReproducir(album.canciones, Modifier.fillMaxWidth())
                }
            }
            itemsIndexed(album.canciones, key = { _, c -> c.ruta }) { i, c ->
                FilaCancion(
                    c,
                    activa = c.ruta == actual.ruta,
                    alPulsar = { ui.reproductor.reproducir(album.canciones, i) },
                    numero = (c.numeroPista % 1000).takeIf { it > 0 } ?: (i + 1),
                    secundaria = listOf(c.artista.takeIf { it != album.artista }.orEmpty(), Texto.duracion(c.duracionMs))
                        .filter { it.isNotBlank() }.joinToString(" · "),
                )
            }
        }
    }
}

// ── Artistas ───────────────────────────────────────────────────────────────
@Composable
fun PantallaArtistas() = ConBiblioteca { bib ->
    val ui = LocalInterfaz.current
    PantallaBase(
        titulo = stringResource(R.string.artistas),
        subtitulo = pluralStringResource(R.plurals.n_artistas, bib.artistas.size, bib.artistas.size),
        conAtras = false,
        acciones = { BotonBuscar() },
    ) { relleno ->
        LazyColumn(Modifier.fillMaxSize(), state = rememberListaRaiz(), contentPadding = relleno) {
            if (bib.artistas.isEmpty()) item { EstadoVacio(R.drawable.ic_person, stringResource(R.string.sin_artistas)) }
            items(bib.artistas, key = { it.nombre }) { a ->
                Row(
                    Modifier.fillMaxWidth().clickable { ui.ir(Pantalla.Artista(a.nombre)) }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FotoArtista(a.nombre, a.canciones.first(), LADO_LISTA, CircleShape, Modifier.size(56.dp))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(a.nombre, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            pluralStringResource(R.plurals.n_canciones, a.canciones.size, a.canciones.size) + " · " +
                                pluralStringResource(R.plurals.n_albumes, a.albumes, a.albumes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PantallaArtista(nombre: String) = ConBiblioteca { bib ->
    val ui = LocalInterfaz.current
    val actual by ui.reproductor.estado.collectAsStateWithLifecycle()
    val artista = bib.artistas.firstOrNull { it.nombre == nombre }
    if (artista == null) {
        PantallaBase(nombre) { EstadoVacio(R.drawable.ic_person, stringResource(R.string.no_disponible), modifier = Modifier.padding(it)) }
        return@ConBiblioteca
    }
    val albumes = remember(artista, bib) {
        val ids = artista.canciones.mapTo(HashSet()) { it.albumId }
        bib.albumes.filter { it.id in ids }.sortedByDescending { it.anio }
    }
    PantallaBase(
        titulo = artista.nombre,
        subtitulo = pluralStringResource(R.plurals.n_canciones, artista.canciones.size, artista.canciones.size),
    ) { relleno ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = relleno) {
            item(key = "cabecera") {
                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    FotoArtista(artista.nombre, artista.canciones.first(), LADO_GRANDE, MaterialShapes.Cookie12Sided.toShape(), Modifier.size(200.dp))
                    Spacer(Modifier.height(16.dp))
                    BotonesReproducir(artista.canciones, Modifier.fillMaxWidth())
                }
            }
            if (albumes.size > 1 || albumes.firstOrNull()?.nombre?.isNotBlank() == true) {
                item(key = "albumes") {
                    TituloSeccion(stringResource(R.string.albumes))
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(albumes, key = { it.id }) { a ->
                            FichaRejilla(
                                a.nombre.ifBlank { stringResource(R.string.album_desconocido) },
                                a.anio.takeIf { it > 0 }?.toString().orEmpty(),
                                { ui.ir(Pantalla.Album(a.id)) },
                                Modifier.width(140.dp),
                                canciones = a.canciones,
                            ) { Caratula(a.canciones.first(), Modifier.fillMaxSize(), LADO_REJILLA, FormaFicha) }
                        }
                    }
                    TituloSeccion(stringResource(R.string.canciones))
                }
            }
            itemsIndexed(artista.canciones, key = { _, c -> c.ruta }) { i, c ->
                FilaCancion(c, c.ruta == actual.ruta, { ui.reproductor.reproducir(artista.canciones, i) }, secundaria = c.album)
            }
        }
    }
}

// ── Biblioteca: favoritas y listas ────────────────────────────────────────────
@Composable
fun PantallaBiblioteca() = ConBiblioteca { bib ->
    val ui = LocalInterfaz.current
    val listas by ui.app.estado.listas.collectAsStateWithLifecycle()
    val favoritas by ui.app.estado.favoritos.collectAsStateWithLifecycle()
    var nueva by remember { mutableStateOf(false) }
    var menuFlotante by rememberSaveable { mutableStateOf(false) }
    BackHandler(menuFlotante) { menuFlotante = false }
    val importar = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importarM3u(ui, uri, bib.canciones)
    }
    val ordenadas = remember(listas) { listas.sortedWith(compareByDescending<com.bookos.player.datos.ListaReproduccion> { it.fijada }.thenBy(Texto.ORDEN) { it.nombre }) }
    PantallaBase(
        titulo = stringResource(R.string.biblioteca),
        conAtras = false,
        acciones = { BotonBuscar() },
        fab = {
            FloatingActionButtonMenu(
                expanded = menuFlotante,
                button = {
                    ToggleFloatingActionButton(checked = menuFlotante, onCheckedChange = { menuFlotante = it }) {
                        val c = MaterialTheme.colorScheme
                        // El «+» gira hasta ser una «×»: el mismo botón abre y cierra.
                        Icono(
                            R.drawable.ic_add, stringResource(R.string.mas_opciones),
                            Modifier.rotate(checkedProgress * 45f),
                            lerp(c.onPrimaryContainer, c.onPrimary, checkedProgress),
                        )
                    }
                },
            ) {
                FloatingActionButtonMenuItem(
                    onClick = { menuFlotante = false; nueva = true },
                    text = { Text(stringResource(R.string.nueva_lista)) },
                    icon = { Icono(R.drawable.ic_playlist_add, null) },
                )
                FloatingActionButtonMenuItem(
                    onClick = {
                        menuFlotante = false
                        // Cada gestor de archivos etiqueta las M3U a su manera; con */* al final se ven todas.
                        importar.launch(arrayOf("audio/x-mpegurl", "audio/mpegurl", "application/vnd.apple.mpegurl", "application/x-mpegurl", "*/*"))
                    },
                    text = { Text(stringResource(R.string.importar_m3u)) },
                    icon = { Icono(R.drawable.ic_download, null) },
                )
            }
        },
    ) { relleno ->
        LazyVerticalGrid(
            GridCells.Adaptive(152.dp),
            Modifier.fillMaxSize(),
            state = rememberRejillaRaiz(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = relleno.calculateTopPadding() + 8.dp, bottom = relleno.calculateBottomPadding() + 96.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "favoritas", span = { GridItemSpan(maxLineSpan) }) {
                Surface(
                    onClick = { ui.ir(Pantalla.Favoritos) },
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                ) {
                    Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icono(R.drawable.ic_favorite_relleno, null, Modifier.size(32.dp))
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text(stringResource(R.string.favoritos), style = MaterialTheme.typography.titleLarge)
                            Text(
                                pluralStringResource(R.plurals.n_canciones, favoritas.count { it in bib.porRuta }, favoritas.count { it in bib.porRuta }),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
            item(key = "youtube", span = { GridItemSpan(maxLineSpan) }) {
                Surface(
                    onClick = { ui.ir(Pantalla.YouTube) },
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icono(R.drawable.ic_cloud_download, null, Modifier.size(32.dp))
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text(stringResource(R.string.youtube_music), style = MaterialTheme.typography.titleLarge)
                            Text(stringResource(R.string.youtube_music_detalle), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            item(key = "titulo", span = { GridItemSpan(maxLineSpan) }) {
                Text(stringResource(R.string.tus_listas), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))
            }
            if (ordenadas.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EstadoVacio(R.drawable.ic_queue_music, stringResource(R.string.sin_listas), stringResource(R.string.sin_listas_detalle))
                }
            }
            items(ordenadas, key = { it.id }) { l ->
                val canciones = l.rutas.mapNotNull(bib.porRuta::get)
                FichaRejilla(
                    titulo = l.nombre,
                    detalle = pluralStringResource(R.plurals.n_canciones, canciones.size, canciones.size),
                    alPulsar = { ui.ir(Pantalla.Lista(l.id)) },
                    canciones = canciones,
                ) {
                    Mosaico(canciones, Modifier.fillMaxSize())
                    if (l.fijada) {
                        Icono(
                            R.drawable.ic_push_pin, null,
                            Modifier.align(Alignment.TopEnd).padding(8.dp).size(20.dp),
                            MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }
        }
    }
    if (nueva) {
        DialogoNombre(
            titulo = stringResource(R.string.nueva_lista),
            inicial = "",
            alAceptar = { nombre -> ui.ir(Pantalla.Lista(ui.app.estado.crearLista(nombre))) },
            alCerrar = { nueva = false },
        )
    }
}

/** Portada de lista: las cuatro primeras portadas distintas, o una si no hay más. */
/** Crea una lista con lo que se encuentre de la M3U y la abre. */
private fun importarM3u(ui: Interfaz, uri: Uri, canciones: List<Cancion>) {
    val app = ui.app
    app.ambito.launch(Dispatchers.IO) {
        val texto = try {
            app.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        } catch (_: IOException) {
            null
        }
        if (texto == null) {
            ui.avisar(app.getString(R.string.error_m3u))
            return@launch
        }
        val r = M3u.importar(texto, canciones)
        if (r.canciones.isEmpty()) {
            ui.avisar(app.getString(R.string.m3u_sin_canciones))
            return@launch
        }
        val nombre = app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
            ?.substringBeforeLast('.')?.ifBlank { null } ?: "M3U"
        val id = app.estado.crearLista(nombre, r.canciones.map { it.ruta })
        withContext(Dispatchers.Main) { ui.ir(Pantalla.Lista(id)) }
        val n = r.canciones.size
        ui.avisar(
            app.resources.getQuantityString(R.plurals.m3u_importada, n, n) +
                if (r.sinEncontrar > 0) " · " + app.resources.getQuantityString(R.plurals.m3u_sin_encontrar, r.sinEncontrar, r.sinEncontrar) else "",
        )
    }
}

@Composable
fun Mosaico(canciones: List<Cancion>, modifier: Modifier = Modifier) {
    val distintas = remember(canciones) { canciones.distinctBy { it.albumId }.take(4) }
    val forma = FormaFicha
    when {
        distintas.isEmpty() -> Surface(modifier, shape = forma, color = MaterialTheme.colorScheme.primaryContainer) {
            Box(contentAlignment = Alignment.Center) {
                Icono(R.drawable.ic_queue_music, null, Modifier.size(40.dp), MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        distintas.size < 4 -> Caratula(distintas[0], modifier, LADO_REJILLA, forma)
        else -> Column(modifier.clip(forma)) {
            for (fila in 0..1) Row(Modifier.weight(1f)) {
                for (col in 0..1) {
                    val c = distintas[fila * 2 + col]
                    Caratula(c, Modifier.weight(1f).fillMaxSize(), LADO_REJILLA / 2, RoundedCornerShape(0.dp))
                }
            }
        }
    }
}

@Composable
fun PantallaFavoritos() = ConBiblioteca { bib ->
    val ui = LocalInterfaz.current
    val favoritas by ui.app.estado.favoritos.collectAsStateWithLifecycle()
    val actual by ui.reproductor.estado.collectAsStateWithLifecycle()
    val canciones = remember(favoritas, bib) { favoritas.mapNotNull(bib.porRuta::get) }
    PantallaBase(
        titulo = stringResource(R.string.favoritos),
        subtitulo = pluralStringResource(R.plurals.n_canciones, canciones.size, canciones.size),
    ) { relleno ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = relleno) {
            item(key = "cabecera") { BotonesReproducir(canciones, Modifier.padding(16.dp)) }
            if (canciones.isEmpty()) {
                item { EstadoVacio(R.drawable.ic_favorite, stringResource(R.string.sin_favoritos), stringResource(R.string.sin_favoritos_detalle)) }
            }
            itemsIndexed(canciones, key = { _, c -> c.ruta }) { i, c ->
                FilaCancion(c, c.ruta == actual.ruta, { ui.reproductor.reproducir(canciones, i) }, huecoVideo = canciones.any { it.esVideo })
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PantallaLista(id: String) = ConBiblioteca { bib ->
    val ui = LocalInterfaz.current
    val listas by ui.app.estado.listas.collectAsStateWithLifecycle()
    val actual by ui.reproductor.estado.collectAsStateWithLifecycle()
    val lista = listas.firstOrNull { it.id == id }
    if (lista == null) {
        PantallaBase(stringResource(R.string.biblioteca)) { EstadoVacio(R.drawable.ic_queue_music, stringResource(R.string.no_disponible), modifier = Modifier.padding(it)) }
        return@ConBiblioteca
    }
    val todas = remember(lista, bib) { lista.rutas.mapNotNull(bib.porRuta::get) }
    val desplazamientoLista = rememberLazyListState()
    var consulta by rememberSaveable(id) { mutableStateOf("") }
    var buscar by rememberSaveable(id) { mutableStateOf(false) }
    var orden by rememberSaveable(id) { mutableStateOf(OrdenLista.ORIGINAL) }
    LaunchedEffect(buscar) { if (buscar) desplazamientoLista.scrollToItem(0) }
    val canciones by produceState(initialValue = todas, key1 = todas, key2 = consulta, key3 = orden) {
        value = withContext(Dispatchers.Default) { cancionesDeLista(todas, consulta, orden) }
    }
    val hayVideos = remember(canciones) { canciones.any { it.esVideo } }
    BackHandler(enabled = buscar && ui.seleccion.isEmpty()) { buscar = false; consulta = "" }
    var menu by remember { mutableStateOf(false) }
    var renombrar by remember { mutableStateOf(false) }
    var borrar by remember { mutableStateOf(false) }
    var vincularYouTube by remember { mutableStateOf(false) }
    var agregarCanciones by remember { mutableStateOf(false) }
    if (agregarCanciones) DialogoAgregarCanciones(lista, bib.canciones) { agregarCanciones = false }
    val sincronizando by ui.app.descargasYouTube.sincronizando.collectAsStateWithLifecycle()
    val erroresYouTube by ui.app.descargasYouTube.erroresListas.collectAsStateWithLifecycle()
    if (vincularYouTube) DialogoVincularYouTube(id) { vincularYouTube = false }
    val quitar = stringResource(R.string.quitar_de_lista)
    val exportar = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val texto = M3u.exportar(canciones)
        ui.app.ambito.launch(Dispatchers.IO) {
            val guardada = try {
                ui.app.contentResolver.openOutputStream(uri)?.use { it.write(texto.toByteArray()) } != null
            } catch (_: IOException) {
                false
            }
            ui.avisar(ui.app.getString(if (guardada) R.string.lista_exportada else R.string.error_exportar))
        }
    }
    PantallaBase(
        titulo = lista.nombre,
        subtitulo = pluralStringResource(R.plurals.n_canciones, todas.size, todas.size) +
            " · " + Texto.duracion(todas.sumOf { it.duracionMs }),
        acciones = {
            IconButton(onClick = { buscar = !buscar; if (!buscar) consulta = "" }) { Icono(R.drawable.ic_search, stringResource(R.string.buscar_en_lista)) }
            MenuOrdenLista(orden) { orden = it }
            IconButton(onClick = { agregarCanciones = true }) { Icono(R.drawable.ic_playlist_add, stringResource(R.string.anadir_canciones)) }
            Box {
                IconButton(onClick = { menu = true }) { Icono(R.drawable.ic_more_vert, stringResource(R.string.mas_opciones)) }
                DropdownMenu(menu, { menu = false }) {
                    ItemMenu(R.drawable.ic_cloud_download, stringResource(R.string.vincular_youtube), { menu = false }) { vincularYouTube = true }
                    if (lista.youtubeId != null) {
                        ItemMenu(R.drawable.ic_download, stringResource(R.string.sincronizar_youtube), { menu = false }) { ui.app.descargasYouTube.sincronizarLista(id) }
                        ItemMenu(R.drawable.ic_close, stringResource(R.string.desvincular_youtube), { menu = false }) {
                            ui.app.estado.editarLista(id) { it.copy(youtubeId = null, pendientesYouTube = null, youtubeTitulo = null, ultimaSincronizacionMs = 0, cancionesAnadidas = 0) }
                        }
                    }
                    ItemMenu(R.drawable.ic_edit, stringResource(R.string.renombrar), { menu = false }) { renombrar = true }
                    ItemMenu(R.drawable.ic_push_pin, stringResource(if (lista.fijada) R.string.desfijar else R.string.fijar), { menu = false }) {
                        ui.app.estado.editarLista(id) { it.copy(fijada = !it.fijada) }
                    }
                    ItemMenu(R.drawable.ic_upload, stringResource(R.string.exportar_m3u), { menu = false }) { exportar.launch("${lista.nombre}.m3u") }
                    ItemMenu(R.drawable.ic_delete, stringResource(R.string.borrar_lista), { menu = false }) { borrar = true }
                }
            }
        },
    ) { relleno ->
        LazyColumn(Modifier.fillMaxSize(), state = desplazamientoLista, contentPadding = relleno) {
            if (buscar) stickyHeader(key = "buscar") {
                Surface { CampoBusquedaLista(consulta) { consulta = it } }
            }
            if (!buscar) item(key = "cabecera") {
                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Mosaico(todas, Modifier.size(200.dp))
                    Spacer(Modifier.height(16.dp))
                    BotonesReproducir(canciones, Modifier.fillMaxWidth())
                    if (lista.youtubeId != null) {
                        Spacer(Modifier.height(12.dp))
                        Text(stringResource(R.string.lista_vinculada_youtube, lista.youtubeTitulo.orEmpty()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (lista.ultimaSincronizacionMs > 0) Text(
                            stringResource(R.string.ultima_sincronizacion,
                                android.text.format.DateUtils.getRelativeTimeSpanString(lista.ultimaSincronizacionMs, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS).toString(), pluralStringResource(R.plurals.canciones_anadidas, lista.cancionesAnadidas, lista.cancionesAnadidas)),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (id in sincronizando) androidx.compose.material3.LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                        erroresYouTube[id]?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
            if (buscar && canciones.isEmpty()) item { EstadoVacio(R.drawable.ic_search, stringResource(R.string.listas_sin_resultados)) }
            if (todas.isEmpty()) {
                item { EstadoVacio(R.drawable.ic_playlist_add, stringResource(R.string.lista_vacia), stringResource(R.string.lista_vacia_detalle), accion = {
                    androidx.compose.material3.Button(onClick = { agregarCanciones = true }) { Text(stringResource(R.string.anadir_canciones)) }
                }) }
            }
            itemsIndexed(canciones, key = { _, c -> c.ruta }) { i, c ->
                FilaCancion(
                    c, c.ruta == actual.ruta, { ui.reproductor.reproducir(canciones, i) },
                    huecoVideo = hayVideos,
                    extras = listOf(AccionMenu(R.drawable.ic_playlist_remove, quitar) {
                        ui.quitarDeLista(id, setOf(c.ruta))
                    }),
                )
            }
        }
    }
    if (renombrar) {
        DialogoNombre(stringResource(R.string.renombrar), lista.nombre, { nombre ->
            ui.app.estado.editarLista(id) { it.copy(nombre = nombre) }
        }) { renombrar = false }
    }
    if (borrar) {
        AlertDialog(
            onDismissRequest = { borrar = false },
            icon = { Icono(R.drawable.ic_delete, null) },
            title = { Text(stringResource(R.string.borrar_lista_pregunta, lista.nombre)) },
            text = { Text(stringResource(R.string.borrar_lista_detalle)) },
            confirmButton = {
                TextButton(onClick = {
                    borrar = false
                    ui.atras()
                    ui.app.estado.borrarLista(id)
                }) { Text(stringResource(R.string.borrar)) }
            },
            dismissButton = { TextButton(onClick = { borrar = false }) { Text(stringResource(R.string.cancelar)) } },
        )
    }
}

@Composable
fun DialogoNombre(titulo: String, inicial: String, alAceptar: (String) -> Unit, alCerrar: () -> Unit) {
    var texto by rememberSaveable { mutableStateOf(inicial) }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(titulo) },
        text = {
            OutlinedTextField(
                texto, { texto = it },
                label = { Text(stringResource(R.string.nombre)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(enabled = texto.isNotBlank(), onClick = { alCerrar(); alAceptar(texto.trim()) }) {
                Text(stringResource(R.string.guardar))
            }
        },
        dismissButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cancelar)) } },
    )
}

/** «Añadir a lista»: elegir una existente o crear una nueva con estas canciones. */
@Composable
fun DialogoAnadirALista(rutas: List<String>, alCerrar: () -> Unit) {
    val ui = LocalInterfaz.current
    val listas by ui.app.estado.listas.collectAsStateWithLifecycle()
    var nueva by remember { mutableStateOf(false) }
    var consulta by remember { mutableStateOf("") }
    val visibles = remember(listas, consulta) { listas.filter { Texto.plegar(it.nombre).contains(Texto.plegar(consulta)) } }
    if (nueva) {
        DialogoNombre(stringResource(R.string.nueva_lista), "", { nombre ->
            ui.app.estado.crearLista(nombre, rutas)
            ui.avisar(ui.app.getString(R.string.aviso_anadida_a, nombre))
        }, alCerrar)
        return
    }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.anadir_a_lista)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                item {
                    OutlinedTextField(consulta, { consulta = it }, label = { Text(stringResource(R.string.buscar)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                item {
                    Row(
                        Modifier.fillMaxWidth().clickable { nueva = true }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icono(R.drawable.ic_add, null)
                        Spacer(Modifier.width(16.dp))
                        Text(stringResource(R.string.nueva_lista), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                if (visibles.isEmpty()) item { Text(stringResource(R.string.listas_sin_resultados), Modifier.padding(vertical = 12.dp)) }
                items(visibles, key = { it.id }) { l ->
                    val incluidas = rutas.all { it in l.rutas }
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = !incluidas) {
                            val nuevas = ui.app.estado.anadirALista(l.id, rutas)
                            ui.avisarResultadoLista(nuevas)
                            alCerrar()
                        }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icono(if (incluidas) R.drawable.ic_check else R.drawable.ic_queue_music, null)
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text(l.nombre, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (incluidas) Text(stringResource(R.string.ya_en_lista), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cancelar)) } },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Cargando() {
    androidx.compose.material3.LoadingIndicator()
}

@Composable
fun SinPermiso() {
    val ui = LocalInterfaz.current
    EstadoVacio(
        R.drawable.ic_library_music,
        stringResource(R.string.sin_permiso),
        stringResource(R.string.sin_permiso_detalle),
        Modifier.fillMaxSize().padding(top = 96.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            androidx.compose.material3.Button(onClick = { ui.pedirPermiso() }) { Text(stringResource(R.string.dar_permiso)) }
            androidx.compose.material3.TextButton(onClick = { ui.ir(Pantalla.YouTube) }) { Text(stringResource(R.string.youtube_music)) }
        }
    }
}
