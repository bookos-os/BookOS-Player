package com.bookos.player.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.Surface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.bookos.player.datos.OrdenLista
import com.bookos.player.datos.cancionesDeLista
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import com.bookos.player.datos.EstadoBiblioteca
import com.bookos.player.datos.cancionDeYouTube
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bookos.player.R
import com.bookos.player.youtube.aCancion
import com.bookos.player.youtube.ListaYouTube
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi

/** Lo que tarda en llegar algo de la red: cargando, listo o el error ya traducido. */
internal sealed interface Carga<out T> {
    data object Cargando : Carga<Nothing>
    data class Lista<T>(val valor: T) : Carga<T>
    data class Fallo(val texto: String) : Carga<Nothing>
}

@Composable
internal fun <T> rememberCarga(clave: Any, reintento: Int, cargar: suspend () -> T): Carga<T> {
    val contexto = LocalContext.current
    var carga by remember(clave) { mutableStateOf<Carga<T>>(Carga.Cargando) }
    LaunchedEffect(clave, reintento) {
        carga = Carga.Cargando
        carga = try {
            Carga.Lista(cargar())
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Carga.Fallo(contexto.textoDeFallo(e))
        }
    }
    return carga
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PantallaYouTube() {
    val ui = LocalInterfaz.current
    val conectado by ui.app.youtube.conectado.collectAsStateWithLifecycle()
    val versionSesion by ui.app.youtube.versionSesion.collectAsStateWithLifecycle()
    var porEnlace by remember { mutableStateOf(false) }
    if (porEnlace) DialogoVincularYouTube(null) { porEnlace = false }
    var reintento by remember { mutableIntStateOf(0) }
    PantallaBase(titulo = stringResource(R.string.youtube_music), acciones = {
        IconButton(onClick = { ui.ir(Pantalla.DescargasYouTube) }) { Icono(R.drawable.ic_download, stringResource(R.string.descargas)) }
        if (conectado) IconButton(onClick = { ui.ir(Pantalla.AccesoYouTube) }) {
            Icono(R.drawable.ic_person, stringResource(R.string.youtube_cambiar_cuenta))
        }
    }) { relleno ->
        if (!conectado) {
            EstadoVacio(
                R.drawable.ic_qr_code_scanner,
                stringResource(R.string.youtube_sin_sesion),
                stringResource(R.string.youtube_sin_sesion_detalle),
                Modifier.padding(top = relleno.calculateTopPadding() + 48.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Button(onClick = { ui.ir(Pantalla.AccesoYouTube) }) { Text(stringResource(R.string.youtube_iniciar_sesion)) }
                    TextButton(onClick = { porEnlace = true }) { Text(stringResource(R.string.lista_por_enlace)) }
                }
            }
            return@PantallaBase
        }
        when (val c = rememberCarga("listas:$versionSesion", reintento) { ui.app.youtube.listas() }) {
            Carga.Cargando -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Cargando() }
            is Carga.Fallo -> EstadoVacio(
                R.drawable.ic_cloud_download, c.texto, null,
                Modifier.padding(top = relleno.calculateTopPadding() + 48.dp),
            ) { Button(onClick = { reintento++ }) { Text(stringResource(R.string.reintentar)) } }
            is Carga.Lista -> RejillaListasYouTube(c.valor, relleno)
        }
    }
}

@Composable
private fun RejillaListasYouTube(listas: List<ListaYouTube>, relleno: PaddingValues) {
    val ui = LocalInterfaz.current
    if (listas.isEmpty()) {
        EstadoVacio(R.drawable.ic_queue_music, stringResource(R.string.sin_listas), null, Modifier.padding(top = relleno.calculateTopPadding() + 48.dp))
        return
    }
    LazyVerticalGrid(
        GridCells.Adaptive(152.dp),
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = relleno.calculateTopPadding() + 8.dp, bottom = relleno.calculateBottomPadding() + 24.dp,
        ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(listas, key = { it.id }) { l ->
            FichaRejilla(l.titulo, l.detalle, alPulsar = { ui.ir(Pantalla.ListaYouTube(l.id, l.titulo)) }) {
                CaratulaUrl(l.miniatura, Modifier.fillMaxSize(), LADO_REJILLA, FormaFicha)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PantallaListaYouTube(id: String, titulo: String) {
    val ui = LocalInterfaz.current
    val biblioteca by ui.app.biblioteca.flujo.collectAsStateWithLifecycle()
    val actual by ui.reproductor.estado.collectAsStateWithLifecycle()
    val disponibles by ui.app.descargasYouTube.disponibles.collectAsStateWithLifecycle()
    var reintento by remember { mutableIntStateOf(0) }
    val versionSesion by ui.app.youtube.versionSesion.collectAsStateWithLifecycle()
    val carga = rememberCarga("$id:$versionSesion", reintento) { ui.app.youtube.canciones(id) }
    var consulta by rememberSaveable(id) { mutableStateOf("") }
    var buscar by rememberSaveable(id) { mutableStateOf(false) }
    var orden by rememberSaveable(id) { mutableStateOf(OrdenLista.ORIGINAL) }
    val lista = rememberLazyListState()
    LaunchedEffect(buscar) { if (buscar) lista.scrollToItem(0) }
    BackHandler(enabled = buscar && ui.seleccion.isEmpty()) { buscar = false; consulta = "" }
    val todas = remember(carga, biblioteca) {
        val locales = (biblioteca as? EstadoBiblioteca.Lista)?.porRuta.orEmpty()
        (carga as? Carga.Lista)?.valor.orEmpty().map { p ->
            ui.app.sincronizador.rutasPosibles(p.id).firstNotNullOfOrNull(locales::get)
                ?: p.aCancion()
        }
    }
    val canciones by produceState(initialValue = todas, key1 = todas, key2 = consulta, key3 = orden) {
        value = withContext(Dispatchers.Default) { cancionesDeLista(todas, consulta, orden) }
    }
    val pendientes = canciones.any { it.uriRemota != null && it.ruta.substringAfter("://") !in disponibles }
    PantallaBase(titulo = titulo, acciones = {
        IconButton(onClick = { buscar = !buscar; if (!buscar) consulta = "" }) { Icono(R.drawable.ic_search, stringResource(R.string.buscar_en_lista)) }
        MenuOrdenLista(orden) { orden = it }
        IconButton(onClick = { ui.elegirLista(canciones) }, enabled = canciones.isNotEmpty()) {
            Icono(R.drawable.ic_playlist_add, stringResource(R.string.anadir_a_lista))
        }
        IconButton(onClick = { ui.app.descargasYouTube.encolar(canciones); ui.ir(Pantalla.DescargasYouTube) }, enabled = pendientes) {
            Icono(if (pendientes) R.drawable.ic_download else R.drawable.ic_check,
                stringResource(if (pendientes) R.string.descargar_lista else R.string.sin_conexion))
        }
    }) { relleno ->
        val hayVideos = remember(canciones) { canciones.any { it.esVideo } }
        when (carga) {
            Carga.Cargando -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Cargando() }
            is Carga.Fallo -> EstadoVacio(
                R.drawable.ic_cloud_download, carga.texto, null,
                Modifier.padding(top = relleno.calculateTopPadding() + 48.dp),
            ) { Button(onClick = { reintento++ }) { Text(stringResource(R.string.reintentar)) } }
            is Carga.Lista -> LazyColumn(
                Modifier.fillMaxSize(), state = lista,
                contentPadding = PaddingValues(top = relleno.calculateTopPadding(), bottom = relleno.calculateBottomPadding() + 24.dp),
            ) {
                if (buscar) stickyHeader(key = "buscar") { Surface { CampoBusquedaLista(consulta) { consulta = it } } }
                if (buscar && canciones.isEmpty()) item { EstadoVacio(R.drawable.ic_search, stringResource(R.string.listas_sin_resultados)) }
                if (!buscar) item { BotonesReproducir(canciones, Modifier.padding(16.dp)) }
                itemsIndexed(canciones, key = { i, c -> "$i:${c.ruta}" }) { i, c ->
                    FilaCancion(c, activa = c.ruta == actual.ruta, alPulsar = { ui.reproductor.reproducir(canciones, i) }, huecoVideo = hayVideos)
                }
            }
        }
    }
}
