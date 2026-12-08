package com.bookos.player.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bookos.player.BuildConfig
import com.bookos.player.R
import com.bookos.player.actualizacion.Actualizador
import com.bookos.player.actualizacion.EstadoActualizacion
import com.bookos.player.datos.Ajustes
import com.bookos.player.datos.EstadoBiblioteca
import com.bookos.player.datos.FinCola
import com.bookos.player.datos.ModoGanancia
import com.bookos.player.datos.Tema
import com.bookos.player.datos.Texto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun PantallaAjustes() {
    val ui = LocalInterfaz.current
    val estado = ui.app.estado
    val a by estado.ajustes.collectAsStateWithLifecycle()
    val bib by ui.app.biblioteca.flujo.collectAsStateWithLifecycle()
    var dialogo by remember { mutableStateOf<String?>(null) }
    fun cambiar(cambio: (Ajustes) -> Ajustes) = estado.ajustar(cambio)

    PantallaBase(titulo = stringResource(R.string.ajustes)) { relleno ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = relleno.calculateTopPadding(), bottom = 32.dp)) {
            item { Grupo(stringResource(R.string.apariencia)) }
            item {
                Opcion(
                    R.drawable.ic_dark_mode, stringResource(R.string.tema),
                    stringResource(when (a.tema) {
                        Tema.SISTEMA -> R.string.tema_sistema
                        Tema.CLARO -> R.string.tema_claro
                        Tema.OSCURO -> R.string.tema_oscuro
                    }),
                ) { dialogo = "tema" }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                item {
                    Interruptor(R.drawable.ic_palette, stringResource(R.string.color_dinamico), stringResource(R.string.color_dinamico_detalle), a.colorDinamico) {
                        cambiar { x -> x.copy(colorDinamico = it) }
                    }
                }
            }

            item { Grupo(stringResource(R.string.reproduccion)) }
            item {
                Opcion(
                    R.drawable.ic_equalizer, stringResource(R.string.igualar_volumen),
                    stringResource(when (a.ganancia) {
                        ModoGanancia.NO -> R.string.desactivado
                        ModoGanancia.PISTA -> R.string.por_cancion
                        ModoGanancia.ALBUM -> R.string.por_album
                    }) + " · " + stringResource(R.string.igualar_volumen_detalle),
                ) { dialogo = "ganancia" }
            }
            if (a.ganancia != ModoGanancia.NO) {
                item {
                    Column(Modifier.padding(start = 72.dp, end = 24.dp)) {
                        Text(stringResource(R.string.preamplificacion, a.preampDb), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(R.string.preamplificacion_detalle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val deslizador = rememberSliderState(a.preampDb.toFloat(), steps = 11, trackRange = -6f..6f)
                        Slider(
                            state = deslizador,
                            onValueChange = { v ->
                                deslizador.value = v
                                cambiar { it.copy(preampDb = v.roundToInt()) }
                            },
                        )
                    }
                }
            }
            item {
                Interruptor(R.drawable.ic_tune, stringResource(R.string.fundido_pausa), stringResource(R.string.fundido_pausa_detalle), a.fundidoPausa) {
                    cambiar { x -> x.copy(fundidoPausa = it) }
                }
            }
            item {
                Interruptor(R.drawable.ic_play_arrow, stringResource(R.string.reproducir_al_abrir), stringResource(R.string.reproducir_al_abrir_detalle), a.reproducirAlAbrir) {
                    cambiar { x -> x.copy(reproducirAlAbrir = it) }
                }
            }
            item {
                Opcion(
                    R.drawable.ic_queue_music, stringResource(R.string.fin_cola),
                    stringResource(if (a.finCola == FinCola.PARAR) R.string.fin_cola_parar else R.string.fin_cola_aleatorio),
                ) { dialogo = "finCola" }
            }

            item { Grupo(stringResource(R.string.ordenador)) }
            item { TarjetaOrdenador(alPedirCodigo = { dialogo = "codigo" }) }
            item {
                val conectado by ui.app.youtube.conectado.collectAsStateWithLifecycle()
                Opcion(
                    R.drawable.ic_cloud_download, stringResource(R.string.youtube_music),
                    stringResource(if (conectado) R.string.youtube_conectado else R.string.youtube_sin_sesion),
                ) { ui.ir(Pantalla.YouTube) }
            }

            item { Grupo(stringResource(R.string.biblioteca)) }
            val lista = bib as? EstadoBiblioteca.Lista
            item {
                val n = lista?.carpetas?.size ?: 0
                val excluidas = a.carpetasExcluidas.size
                Opcion(
                    R.drawable.ic_folder, stringResource(R.string.carpetas),
                    pluralStringResource(R.plurals.n_carpetas, n, n) +
                        if (excluidas > 0) " · " + pluralStringResource(R.plurals.n_ocultas, excluidas, excluidas) else "",
                ) { dialogo = "carpetas" }
            }
            item {
                val grupos = remember(lista) { lista?.let { Texto.gruposDuplicados(it.canciones) }.orEmpty() }
                val n = grupos.sumOf { it.size }
                Opcion(
                    R.drawable.ic_content_copy, stringResource(R.string.duplicadas),
                    if (n == 0) stringResource(R.string.sin_duplicadas)
                    // El plural va por grupos: canciones duplicadas siempre son dos o más.
                    else pluralStringResource(R.plurals.n_duplicadas, grupos.size, n, grupos.size),
                ) { if (n > 0) ui.ir(Pantalla.Canciones(Filtro.DUPLICADOS)) }
            }
            item {
                Opcion(R.drawable.ic_refresh, stringResource(R.string.volver_a_leer), stringResource(R.string.volver_a_leer_detalle)) {
                    ui.app.biblioteca.recargar()
                    ui.avisar(ui.app.getString(R.string.leyendo_biblioteca))
                }
            }

            item { Grupo(stringResource(R.string.letras)) }
            item {
                Interruptor(R.drawable.ic_lyrics, stringResource(R.string.letras_en_linea), stringResource(R.string.letras_en_linea_detalle), a.letrasEnLinea) {
                    cambiar { x -> x.copy(letrasEnLinea = it) }
                }
            }
            item {
                var ocupado by remember { mutableLongStateOf(-1L) }
                LaunchedEffect(Unit) { ocupado = withContext(Dispatchers.IO) { ui.app.letras.ocupado() } }
                Opcion(
                    R.drawable.ic_delete, stringResource(R.string.borrar_letras),
                    if (ocupado < 0) "…" else android.text.format.Formatter.formatShortFileSize(LocalContext.current, ocupado),
                ) {
                    ui.app.letras.borrarCache()
                    ocupado = 0
                }
            }

            item { Grupo(stringResource(R.string.actualizaciones)) }
            item {
                Interruptor(R.drawable.ic_new_releases, stringResource(R.string.buscar_actualizaciones), stringResource(R.string.buscar_actualizaciones_detalle), a.buscarActualizaciones) {
                    cambiar { x -> x.copy(buscarActualizaciones = it) }
                }
            }
            item { TarjetaActualizacion() }

            item { Grupo(stringResource(R.string.acerca_de)) }
            item {
                val contexto = LocalContext.current
                Opcion(R.drawable.ic_info, stringResource(R.string.app_name), stringResource(R.string.version, BuildConfig.VERSION_NAME)) {
                    contexto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/${Actualizador.REPO}")))
                }
            }
        }
    }

    when (dialogo) {
        "tema" -> DialogoOpciones(
            stringResource(R.string.tema),
            Tema.entries.map { it to stringResource(when (it) {
                Tema.SISTEMA -> R.string.tema_sistema
                Tema.CLARO -> R.string.tema_claro
                Tema.OSCURO -> R.string.tema_oscuro
            }) },
            a.tema,
            { v -> cambiar { it.copy(tema = v) } },
        ) { dialogo = null }
        "ganancia" -> DialogoOpciones(
            stringResource(R.string.igualar_volumen),
            ModoGanancia.entries.map { it to stringResource(when (it) {
                ModoGanancia.NO -> R.string.desactivado
                ModoGanancia.PISTA -> R.string.por_cancion
                ModoGanancia.ALBUM -> R.string.por_album
            }) },
            a.ganancia,
            { v -> cambiar { it.copy(ganancia = v) } },
            nota = stringResource(R.string.modo_igualado_detalle),
        ) { dialogo = null }
        "finCola" -> DialogoOpciones(
            stringResource(R.string.fin_cola),
            listOf(FinCola.PARAR to stringResource(R.string.fin_cola_parar), FinCola.ALEATORIO to stringResource(R.string.fin_cola_aleatorio)),
            a.finCola,
            { v -> cambiar { it.copy(finCola = v) } },
        ) { dialogo = null }
        "codigo" -> DialogoCodigo { dialogo = null }
        "carpetas" -> DialogoCarpetas((bib as? EstadoBiblioteca.Lista)?.carpetas.orEmpty(), a.carpetasExcluidas) { dialogo = null }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TarjetaActualizacion() {
    val ui = LocalInterfaz.current
    val estado by ui.app.actualizador.estado.collectAsStateWithLifecycle()
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (val e = estado) {
                EstadoActualizacion.Inactivo -> Text(stringResource(R.string.version, BuildConfig.VERSION_NAME))
                EstadoActualizacion.Buscando -> {
                    Text(stringResource(R.string.buscando_actualizacion))
                    LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                }
                EstadoActualizacion.AlDia -> Text(stringResource(R.string.al_dia, BuildConfig.VERSION_NAME))
                is EstadoActualizacion.Disponible -> {
                    Text(stringResource(R.string.actualizacion_disponible, e.info.version), style = MaterialTheme.typography.titleMedium)
                    if (e.info.notas.isNotBlank()) {
                        Text(e.info.notas, style = MaterialTheme.typography.bodyMedium, maxLines = 8, overflow = TextOverflow.Ellipsis)
                    }
                }
                is EstadoActualizacion.Descargando -> {
                    Text(stringResource(R.string.actualizacion_descargando, e.info.version))
                    LinearWavyProgressIndicator(progress = { e.fraccion }, modifier = Modifier.fillMaxWidth())
                }
                EstadoActualizacion.Instalando -> {
                    Text(stringResource(R.string.instalando))
                    LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                }
                is EstadoActualizacion.Error -> Text(
                    stringResource(R.string.error_actualizacion, e.mensaje),
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val disponible = estado as? EstadoActualizacion.Disponible
                if (disponible != null) {
                    Button(onClick = { ui.app.actualizador.descargarEInstalar(disponible.info) }) { Text(stringResource(R.string.instalar)) }
                }
                OutlinedButton(
                    onClick = { ui.app.actualizador.comprobar() },
                    enabled = estado !is EstadoActualizacion.Buscando && estado !is EstadoActualizacion.Descargando &&
                        estado != EstadoActualizacion.Instalando,
                ) { Text(stringResource(R.string.buscar_ahora)) }
            }
        }
    }
}

@Composable
private fun Grupo(titulo: String) {
    Text(
        titulo,
        Modifier.padding(start = 72.dp, top = 24.dp, bottom = 8.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun Opcion(icono: Int, titulo: String, detalle: String?, alPulsar: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = alPulsar).padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icono(icono, null, Modifier.size(24.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(24.dp))
        Column(Modifier.weight(1f)) {
            Text(titulo, style = MaterialTheme.typography.bodyLarge)
            if (!detalle.isNullOrEmpty()) {
                Text(detalle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Interruptor(icono: Int, titulo: String, detalle: String, valor: Boolean, alCambiar: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .toggleable(valor, role = Role.Switch, onValueChange = alCambiar)
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icono(icono, null, Modifier.size(24.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(24.dp))
        Column(Modifier.weight(1f)) {
            Text(titulo, style = MaterialTheme.typography.bodyLarge)
            Text(detalle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(16.dp))
        Switch(checked = valor, onCheckedChange = null)
    }
}

@Composable
private fun <T> DialogoOpciones(
    titulo: String,
    opciones: List<Pair<T, String>>,
    actual: T,
    alElegir: (T) -> Unit,
    nota: String? = null,
    alCerrar: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(titulo) },
        text = {
            Column {
                if (nota != null) Text(nota, Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium)
                opciones.forEach { (valor, texto) ->
                    Row(
                        Modifier.fillMaxWidth()
                            .selectable(valor == actual, role = Role.RadioButton) { alElegir(valor); alCerrar() }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = valor == actual, onClick = null)
                        Spacer(Modifier.width(16.dp))
                        Text(texto, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cerrar)) } },
    )
}

/**
 * Carpetas con música que ha encontrado Android. Desmarcar una la oculta de la
 * biblioteca (con sus subcarpetas): es el equivalente móvil de elegir carpetas
 * en escritorio, sin tener que recorrer la tarjeta.
 */
@Composable
private fun DialogoCarpetas(carpetas: List<String>, excluidas: Set<String>, alCerrar: () -> Unit) {
    val ui = LocalInterfaz.current
    var marcadas by remember { mutableStateOf(excluidas) }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.carpetas)) },
        text = {
            if (carpetas.isEmpty()) {
                Text(stringResource(R.string.sin_carpetas))
            } else {
                LazyColumn {
                    item {
                        Text(stringResource(R.string.carpetas_detalle), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium)
                    }
                    items(carpetas, key = { it }) { carpeta ->
                        val visible = carpeta !in marcadas
                        Row(
                            Modifier.fillMaxWidth()
                                .toggleable(visible, role = Role.Checkbox) { marcadas = if (it) marcadas - carpeta else marcadas + carpeta }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = visible, onCheckedChange = null)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(carpeta.substringAfterLast('/'), style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    carpeta.removePrefix("/storage/emulated/0"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                ui.app.estado.ajustar { it.copy(carpetasExcluidas = marcadas) }
                ui.app.biblioteca.recargar()
                alCerrar()
            }) { Text(stringResource(R.string.guardar)) }
        },
        dismissButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cancelar)) } },
    )
}
