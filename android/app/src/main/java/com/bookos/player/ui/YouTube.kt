package com.bookos.player.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bookos.player.R
import com.bookos.player.youtube.ListaYouTube
import com.bookos.player.youtube.PistaYouTube
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.LoadingIndicator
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

/** El enlace abre la app de YouTube Music si está instalada y, si no, el navegador. */
private fun Context.abrirEnYouTube(idVideo: String?, idLista: String?) {
    val uri = Uri.parse("https://music.youtube.com/").buildUpon().apply {
        if (idVideo != null) appendPath("watch").appendQueryParameter("v", idVideo) else appendPath("playlist")
        if (idLista != null) appendQueryParameter("list", idLista)
    }.build()
    try {
        startActivity(Intent(Intent.ACTION_VIEW, uri))
    } catch (_: ActivityNotFoundException) {
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PantallaYouTube() {
    val ui = LocalInterfaz.current
    val conectado by ui.app.youtube.conectado.collectAsStateWithLifecycle()
    var reintento by remember { mutableIntStateOf(0) }
    PantallaBase(titulo = stringResource(R.string.youtube_music)) { relleno ->
        if (!conectado) {
            EstadoVacio(
                R.drawable.ic_qr_code_scanner,
                stringResource(R.string.youtube_sin_sesion),
                stringResource(R.string.youtube_sin_sesion_detalle),
                Modifier.padding(top = relleno.calculateTopPadding() + 48.dp),
            ) {
                // Vincula aquí mismo: mandar a Ajustes a buscar la sección parecía no hacer nada.
                val conCamara = remember { ui.app.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_ANY) }
                if (ui.vinculando) LoadingIndicator()
                else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (conCamara) Button(onClick = { ui.dialogoVinculo = DialogoVinculo.ESCANER }) { Text(stringResource(R.string.escanear_qr)) }
                    OutlinedButton(onClick = { ui.dialogoVinculo = DialogoVinculo.CODIGO }) { Text(stringResource(R.string.escribir_codigo)) }
                }
            }
            return@PantallaBase
        }
        when (val c = rememberCarga("listas", reintento) { ui.app.youtube.listas() }) {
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
                CaratulaUrl(l.miniatura, Modifier.fillMaxSize(), LADO_REJILLA, androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
            }
        }
    }
}

@Composable
fun PantallaListaYouTube(id: String, titulo: String) = ConBiblioteca { bib ->
    val ui = LocalInterfaz.current
    val contexto = LocalContext.current
    var reintento by remember { mutableIntStateOf(0) }
    val carga = rememberCarga(id, reintento) { ui.app.youtube.canciones(id) }
    // Cada pista con su copia en el móvil, si se sincronizó del ordenador.
    val filas = remember(carga, bib) {
        (carga as? Carga.Lista)?.valor.orEmpty().map { p ->
            p to ui.app.sincronizador.rutasPosibles(p.id).firstNotNullOfOrNull(bib.porRuta::get)
        }
    }
    val locales = remember(filas) { filas.mapNotNull { it.second } }
    PantallaBase(
        titulo = titulo,
        subtitulo = if (carga is Carga.Lista) {
            pluralStringResource(R.plurals.n_en_el_movil, filas.size, locales.size, filas.size)
        } else null,
    ) { relleno ->
        when (carga) {
            Carga.Cargando -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Cargando() }
            is Carga.Fallo -> EstadoVacio(
                R.drawable.ic_cloud_download, carga.texto, null,
                Modifier.padding(top = relleno.calculateTopPadding() + 48.dp),
            ) { Button(onClick = { reintento++ }) { Text(stringResource(R.string.reintentar)) } }
            is Carga.Lista -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = relleno.calculateTopPadding(), bottom = relleno.calculateBottomPadding() + 24.dp),
            ) {
                item {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        BotonesReproducir(locales)
                        FilledTonalButton(
                            onClick = { contexto.abrirEnYouTube(null, id) },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                        ) {
                            Icono(R.drawable.ic_open_in_new, null, Modifier.size(ButtonDefaults.IconSize))
                            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                            Text(stringResource(R.string.abrir_en_youtube_music))
                        }
                    }
                }
                itemsIndexed(filas, key = { i, (p, _) -> "$i:${p.id}" }) { _, (p, local) ->
                    if (local != null) {
                        FilaCancion(local, activa = false, alPulsar = {
                            ui.reproductor.reproducir(locales, locales.indexOf(local))
                        })
                    } else {
                        FilaRemota(p) { contexto.abrirEnYouTube(p.id, id) }
                    }
                }
            }
        }
    }
}

/** Canción que no está en el móvil: se ve atenuada y se abre en YouTube Music. */
@Composable
private fun FilaRemota(p: PistaYouTube, alPulsar: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = alPulsar).padding(start = 16.dp, end = 16.dp).height(64.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CaratulaUrl(p.miniatura, Modifier.size(48.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(p.titulo, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                listOf(p.artista, p.duracion).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icono(R.drawable.ic_open_in_new, stringResource(R.string.abrir_en_youtube_music), Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
