package com.bookos.player.ui

import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.RadioButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bookos.player.R
import com.bookos.player.youtube.ListaYouTube
import com.bookos.player.youtube.idListaYouTube
import java.util.Locale

@Composable
fun PantallaDescargasYouTube() {
    val ui = LocalInterfaz.current
    var colaCompleta by remember { mutableStateOf(false) }
    val descargas = ui.app.descargasYouTube
    val estado by descargas.estado.collectAsStateWithLifecycle()
    val disponibles by descargas.disponibles.collectAsStateWithLifecycle()
    val remotas by ui.app.estado.remotas.collectAsStateWithLifecycle()
    val reproduccion by ui.reproductor.estado.collectAsStateWithLifecycle()
    val sincronizando by descargas.sincronizando.collectAsStateWithLifecycle()
    val canciones = remember(disponibles, remotas) { remotas.values.filter { it.ruta.substringAfter("://") in disponibles }.sortedBy { it.titulo } }
    PantallaBase(titulo = stringResource(R.string.descargas), compacta = true) { relleno ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = relleno.calculateTopPadding(), bottom = relleno.calculateBottomPadding() + 24.dp)) {
            if (estado.pendientes.isNotEmpty() || estado.activa || estado.aviso != null || estado.fallidas.isNotEmpty() || sincronizando.isNotEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val actual = estado.actual
                    if (estado.activa && actual != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(actual.cancion.titulo, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            IconButton(onClick = { descargas.cancelar(actual.cancion.ruta) }) { Icono(R.drawable.ic_close, stringResource(R.string.cancelar_descarga)) }
                        }
                        if (actual.total > 0) {
                            val fraccion = (actual.bytes.toFloat() / actual.total).coerceIn(0f, 1f)
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                LinearWavyProgressIndicator(progress = { fraccion }, modifier = Modifier.weight(1f))
                                Text("${(fraccion * 100).toInt()} %", style = MaterialTheme.typography.labelMedium)
                            }
                            Text("${tamanoDescarga(actual.bytes)} / ${tamanoDescarga(actual.total)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                    }
                    if (!estado.activa && estado.pendientes.isNotEmpty()) Text(stringResource(R.string.descarga_pausada), style = MaterialTheme.typography.titleMedium)
                    if (estado.pendientes.isNotEmpty()) Text(pluralStringResource(R.plurals.descargas_pendientes, estado.pendientes.size, estado.pendientes.size), style = MaterialTheme.typography.bodyMedium)
                    if (sincronizando.isNotEmpty()) { Text(stringResource(R.string.sincronizando_listas)); LinearWavyProgressIndicator(Modifier.fillMaxWidth()) }
                    estado.aviso?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (estado.fallidas.isNotEmpty()) Text(pluralStringResource(R.plurals.descargas_fallidas, estado.fallidas.size, estado.fallidas.size), color = MaterialTheme.colorScheme.error)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (estado.activa) TextButton(onClick = descargas::pausar) { Text(stringResource(R.string.pausar)) }
                        else if (estado.pendientes.isNotEmpty()) Button(onClick = descargas::reanudar) { Text(stringResource(R.string.reanudar)) }
                        if (estado.fallidas.isNotEmpty()) TextButton(onClick = descargas::reintentar) { Text(stringResource(R.string.reintentar)) }
                    }
                }
            }
            val pendientes = estado.pendientes.filterNot { estado.activa && it.ruta == estado.actual?.cancion?.ruta }
            if (pendientes.isNotEmpty()) {
                item { TituloSeccion(stringResource(R.string.descargas_en_espera)) }
                items(if (colaCompleta) pendientes else pendientes.take(3), key = { "pendiente:${it.ruta}" }) { c ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(c.titulo, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { descargas.cancelar(c.ruta) }) { Icono(R.drawable.ic_close, stringResource(R.string.cancelar_descarga)) }
                    }
                }
                if (!colaCompleta && pendientes.size > 3) item {
                    TextButton(onClick = { colaCompleta = true }, modifier = Modifier.padding(horizontal = 16.dp)) { Text(stringResource(R.string.ver_cola_completa, pendientes.size)) }
                }
            }
            if (canciones.isNotEmpty()) {
                item { TituloSeccion(stringResource(R.string.sin_conexion)) }
                itemsIndexed(canciones, key = { _, c -> c.ruta }) { i, c -> FilaCancion(c, c.ruta == reproduccion.ruta, { ui.reproductor.reproducir(canciones, i) }) }
            } else if (estado.pendientes.isEmpty() && !estado.activa && sincronizando.isEmpty()) item {
                EstadoVacio(R.drawable.ic_download, stringResource(R.string.sin_descargas), stringResource(R.string.sin_descargas_detalle))
            }
        }
    }
}

private fun tamanoDescarga(bytes: Long): String = String.format(Locale.getDefault(), "%.1f MB", bytes / 1_000_000.0)

@Composable
fun DialogoVincularYouTube(listaId: String?, alCerrar: () -> Unit) {
    val ui = LocalInterfaz.current
    val conectado by ui.app.youtube.conectado.collectAsStateWithLifecycle()
    val version by ui.app.youtube.versionSesion.collectAsStateWithLifecycle()
    var enlace by remember { mutableStateOf("") }
    var seleccionada by remember { mutableStateOf<ListaYouTube?>(null) }
    var nombre by remember { mutableStateOf("") }
    var reintento by remember { mutableIntStateOf(0) }
    val carga = if (conectado) rememberCarga("vincular-$version", reintento) { ui.app.youtube.listas() } else Carga.Lista(emptyList())
    val idRemoto = seleccionada?.id ?: idListaYouTube(enlace)
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.vincular_youtube)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.vincular_youtube_detalle))
                if (listaId == null) OutlinedTextField(nombre, { nombre = it }, label = { Text(stringResource(R.string.nombre)) }, singleLine = true)
                OutlinedTextField(enlace, { enlace = it; seleccionada = null }, label = { Text(stringResource(R.string.enlace_lista_youtube)) },
                    isError = enlace.isNotBlank() && idListaYouTube(enlace) == null,
                    supportingText = if (enlace.isNotBlank() && idListaYouTube(enlace) == null) ({ Text(stringResource(R.string.enlace_lista_invalido)) }) else null,
                    singleLine = true)
                when (carga) {
                    Carga.Cargando -> LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                    is Carga.Fallo -> {
                        Text(carga.texto, maxLines = 3, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { reintento++ }) { Text(stringResource(R.string.reintentar)) }
                    }
                    is Carga.Lista -> {
                        if (carga.valor.isNotEmpty()) LazyColumn(Modifier.fillMaxWidth().heightIn(max = 180.dp)) {
                            itemsIndexed(carga.valor) { _, l ->
                                TextButton(onClick = { seleccionada = l; enlace = ""; if (nombre.isBlank()) nombre = l.titulo }, modifier = Modifier.fillMaxWidth()) {
                                    RadioButton(selected = seleccionada?.id == l.id, onClick = null)
                                    Text(l.titulo, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = idRemoto != null && (listaId != null || nombre.isNotBlank()), onClick = {
                val remoto = idRemoto ?: return@TextButton
                val id = listaId ?: ui.app.estado.crearLista(nombre)
                ui.app.estado.editarLista(id) { it.copy(youtubeId = remoto, pendientesYouTube = if (it.youtubeId == remoto) it.pendientesYouTube.orEmpty() else emptyList(), youtubeTitulo = seleccionada?.titulo ?: "YouTube Music", ultimaSincronizacionMs = 0, cancionesAnadidas = 0) }
                ui.app.descargasYouTube.sincronizarLista(id)
                alCerrar()
                if (listaId == null) ui.ir(Pantalla.DescargasYouTube)
            }) { Text(stringResource(R.string.vincular_y_descargar)) }
        },
        dismissButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cancelar)) } },
    )
}
