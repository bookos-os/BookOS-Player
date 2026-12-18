package com.bookos.player.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.SwitchDefaults
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedVisibility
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
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = relleno.calculateTopPadding(), bottom = relleno.calculateBottomPadding() + 32.dp)) {
            // De lo que más se toca a lo que menos. Antes eran siete secciones: Letras
            // y Actualizaciones, de dos filas, sueltas, y YouTube dentro de «Ordenador».
            item {
                Seccion(stringResource(R.string.reproduccion), Tono.TERCIARIO) {
                    fila {
                        Column {
                            Opcion(
                                R.drawable.ic_equalizer, stringResource(R.string.igualar_volumen),
                                stringResource(when (a.ganancia) {
                                    ModoGanancia.NO -> R.string.desactivado
                                    ModoGanancia.PISTA -> R.string.por_cancion
                                    ModoGanancia.ALBUM -> R.string.por_album
                                }) + " · " + stringResource(R.string.igualar_volumen_detalle),
                            ) { dialogo = "ganancia" }
                            // Dentro de la misma fila para que se despliegue con ella
                            // y no aparezca de golpe un bloque nuevo.
                            AnimatedVisibility(a.ganancia != ModoGanancia.NO) {
                                Column(Modifier.padding(start = 72.dp, end = 20.dp, bottom = 12.dp)) {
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
                    }
                    fila {
                        Interruptor(R.drawable.ic_tune, stringResource(R.string.fundido_pausa), stringResource(R.string.fundido_pausa_detalle), a.fundidoPausa) {
                            cambiar { x -> x.copy(fundidoPausa = it) }
                        }
                    }
                    fila {
                        Interruptor(R.drawable.ic_skip_next_relleno, stringResource(R.string.saltar_silencios), stringResource(R.string.saltar_silencios_detalle), a.saltarSilencios) {
                            cambiar { x -> x.copy(saltarSilencios = it) }
                        }
                    }
                    fila {
                        Interruptor(R.drawable.ic_cloud_download, stringResource(R.string.ahorrar_datos), stringResource(R.string.ahorrar_datos_detalle), a.ahorrarDatos) {
                            cambiar { x -> x.copy(ahorrarDatos = it) }
                        }
                    }
                    fila { FundidoCruzado(a.fundidoCruzadoSeg) { seg -> cambiar { it.copy(fundidoCruzadoSeg = seg) } } }
                    fila {
                        Interruptor(R.drawable.ic_play_arrow, stringResource(R.string.reproducir_al_abrir), stringResource(R.string.reproducir_al_abrir_detalle), a.reproducirAlAbrir) {
                            cambiar { x -> x.copy(reproducirAlAbrir = it) }
                        }
                    }
                    fila {
                        Opcion(
                            R.drawable.ic_queue_music, stringResource(R.string.fin_cola),
                            stringResource(if (a.finCola == FinCola.PARAR) R.string.fin_cola_parar else R.string.fin_cola_aleatorio),
                        ) { dialogo = "finCola" }
                    }
                }
            }
            item {
                val lista = bib as? EstadoBiblioteca.Lista
                Seccion(stringResource(R.string.biblioteca), Tono.PRIMARIO) {
                    fila {
                        val n = lista?.carpetas?.size ?: 0
                        val excluidas = a.carpetasExcluidas.size
                        Opcion(
                            R.drawable.ic_folder, stringResource(R.string.carpetas),
                            pluralStringResource(R.plurals.n_carpetas, n, n) +
                                if (excluidas > 0) " · " + pluralStringResource(R.plurals.n_ocultas, excluidas, excluidas) else "",
                        ) { dialogo = "carpetas" }
                    }
                    fila {
                        val grupos = remember(lista) { lista?.let { Texto.gruposDuplicados(it.canciones) }.orEmpty() }
                        val n = grupos.sumOf { it.size }
                        Opcion(
                            R.drawable.ic_content_copy, stringResource(R.string.duplicadas),
                            if (n == 0) stringResource(R.string.sin_duplicadas)
                            // El plural va por grupos: canciones duplicadas siempre son dos o más.
                            else pluralStringResource(R.plurals.n_duplicadas, grupos.size, n, grupos.size),
                            navega = n > 0,
                        ) { if (n > 0) ui.ir(Pantalla.Canciones(Filtro.DUPLICADOS)) }
                    }
                    fila {
                        Interruptor(R.drawable.ic_info, stringResource(R.string.marcar_explicitas), stringResource(R.string.marcar_explicitas_detalle), a.marcarExplicitas) {
                            cambiar { x -> x.copy(marcarExplicitas = it) }
                        }
                    }
                    fila {
                        Opcion(R.drawable.ic_refresh, stringResource(R.string.volver_a_leer), stringResource(R.string.volver_a_leer_detalle)) {
                            ui.app.biblioteca.recargar()
                            ui.avisar(ui.app.getString(R.string.leyendo_biblioteca))
                        }
                    }
                    fila {
                        Interruptor(R.drawable.ic_lyrics, stringResource(R.string.letras_en_linea), stringResource(R.string.letras_en_linea_detalle), a.letrasEnLinea) {
                            cambiar { x -> x.copy(letrasEnLinea = it) }
                        }
                    }
                    fila {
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
                }
            }
            item {
                Seccion(stringResource(R.string.conexiones), Tono.SECUNDARIO) {
                    fila { TarjetaOrdenador() }
                    fila {
                        val conectado by ui.app.youtube.conectado.collectAsStateWithLifecycle()
                        Opcion(
                            R.drawable.ic_cloud_download, stringResource(R.string.youtube_music),
                            stringResource(if (conectado) R.string.youtube_conectado else R.string.youtube_sin_sesion),
                            navega = true,
                        ) { ui.ir(Pantalla.YouTube) }
                    }
                    fila {
                        Interruptor(R.drawable.ic_videocam, stringResource(R.string.copiar_videoclips), stringResource(R.string.copiar_videoclips_detalle), a.copiarVideoclips) {
                            cambiar { x -> x.copy(copiarVideoclips = it) }
                        }
                    }
                    fila {
                        Interruptor(R.drawable.ic_person, stringResource(R.string.fotos_artistas), stringResource(R.string.fotos_artistas_detalle), a.fotosArtistas) {
                            cambiar { x -> x.copy(fotosArtistas = it) }
                        }
                    }
                }
            }
            item {
                Seccion("Discord", Tono.TERCIARIO) { fila { TarjetaDiscord() } }
            }
            item {
                Seccion(stringResource(R.string.apariencia), Tono.TERCIARIO) {
                    fila {
                        Opcion(
                            R.drawable.ic_dark_mode, stringResource(R.string.tema),
                            stringResource(when (a.tema) {
                                Tema.SISTEMA -> R.string.tema_sistema
                                Tema.CLARO -> R.string.tema_claro
                                Tema.OSCURO -> R.string.tema_oscuro
                            }),
                        ) { dialogo = "tema" }
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) fila {
                        Interruptor(R.drawable.ic_palette, stringResource(R.string.color_dinamico), stringResource(R.string.color_dinamico_detalle), a.colorDinamico) {
                            cambiar { x -> x.copy(colorDinamico = it) }
                        }
                    }
                    fila {
                        Opcion(R.drawable.ic_drag_handle, stringResource(R.string.barra_navegacion), stringResource(R.string.barra_navegacion_detalle), navega = true) {
                            dialogo = "barra"
                        }
                    }
                }
            }
            item {
                // Versión, actualizaciones y la búsqueda automática juntas: es lo que
                // se busca al preguntar «¿qué versión tengo y hay otra?».
                Seccion(stringResource(R.string.acerca_de), Tono.PRIMARIO) {
                    fila {
                        Opcion(R.drawable.ic_info, stringResource(R.string.app_name), stringResource(R.string.version, BuildConfig.VERSION_NAME), navega = true) {
                            ui.ir(Pantalla.AcercaDe)
                        }
                    }
                    fila {
                        Interruptor(R.drawable.ic_new_releases, stringResource(R.string.buscar_actualizaciones), stringResource(R.string.buscar_actualizaciones_detalle), a.buscarActualizaciones) {
                            cambiar { x -> x.copy(buscarActualizaciones = it) }
                        }
                    }
                    fila { TarjetaActualizacion() }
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
        "barra" -> HojaBarra { dialogo = null }
        "carpetas" -> DialogoCarpetas((bib as? EstadoBiblioteca.Lista)?.carpetas.orEmpty(), a.carpetasExcluidas) { dialogo = null }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TarjetaActualizacion() {
    val ui = LocalInterfaz.current
    val estado by ui.app.actualizador.estado.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (val e = estado) {
            // La versión ya está en la fila de arriba, en la misma sección.
            EstadoActualizacion.Inactivo -> {}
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
            when (val e = estado) {
                is EstadoActualizacion.Disponible -> Button(onClick = { ui.app.actualizador.mostrarAviso(e.info) }) {
                    Text(stringResource(R.string.instalar))
                }
                is EstadoActualizacion.Descargando -> TextButton(onClick = { ui.app.actualizador.mostrarAviso(e.info) }) {
                    Text(stringResource(R.string.actualizacion_ver_progreso))
                }
                else -> Unit
            }
            OutlinedButton(
                onClick = { ui.app.actualizador.comprobar() },
                enabled = estado !is EstadoActualizacion.Buscando && estado !is EstadoActualizacion.Descargando &&
                    estado != EstadoActualizacion.Instalando,
            ) { Text(stringResource(R.string.buscar_ahora)) }
        }
    }
}

/** Color de los círculos de icono: uno por sección para distinguirlas de un vistazo. */
private enum class Tono { PRIMARIO, SECUNDARIO, TERCIARIO }

private val LocalTono = staticCompositionLocalOf { Tono.PRIMARIO }

private class FilasSeccion {
    val filas = mutableListOf<@Composable () -> Unit>()
    fun fila(contenido: @Composable () -> Unit) {
        filas += contenido
    }
}

/**
 * Título y filas en un bloque redondeado, cada fila con su propia superficie:
 * esquinas de 24 dp por fuera, 4 dp entre filas y 2 dp de hueco, como la lista
 * segmentada de Material 3 Expressive que usan los ajustes de Android 16.
 */
@Composable
private fun Seccion(titulo: String, tono: Tono, contenido: FilasSeccion.() -> Unit) {
    val filas = FilasSeccion().apply(contenido).filas
    Column(Modifier.padding(horizontal = 16.dp)) {
        Text(
            titulo,
            Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            CompositionLocalProvider(LocalTono provides tono) {
                filas.forEachIndexed { i, fila ->
                    val forma = RoundedCornerShape(
                        topStart = if (i == 0) 24.dp else 4.dp, topEnd = if (i == 0) 24.dp else 4.dp,
                        bottomStart = if (i == filas.lastIndex) 24.dp else 4.dp, bottomEnd = if (i == filas.lastIndex) 24.dp else 4.dp,
                    )
                    Surface(Modifier.fillMaxWidth(), shape = forma, color = MaterialTheme.colorScheme.surfaceContainer) { fila() }
                }
            }
        }
    }
}

@Composable
private fun IconoAjuste(icono: Int) {
    val c = MaterialTheme.colorScheme
    val (fondo, tinta) = when (LocalTono.current) {
        Tono.PRIMARIO -> c.primaryContainer to c.onPrimaryContainer
        Tono.SECUNDARIO -> c.secondaryContainer to c.onSecondaryContainer
        Tono.TERCIARIO -> c.tertiaryContainer to c.onTertiaryContainer
    }
    Box(Modifier.size(40.dp).background(fondo, CircleShape), contentAlignment = Alignment.Center) {
        Icono(icono, null, Modifier.size(22.dp), tinta)
    }
}

/** [navega]: lleva a otra pantalla o fuera de la app, y lo dice con un chevrón. */
@Composable
internal fun Opcion(icono: Int, titulo: String, detalle: String?, navega: Boolean = false, alPulsar: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = alPulsar).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconoAjuste(icono)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(titulo, style = MaterialTheme.typography.bodyLarge)
            if (!detalle.isNullOrEmpty()) {
                Text(detalle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (navega) {
            Spacer(Modifier.width(8.dp))
            Icono(R.drawable.ic_chevron_right, null, Modifier.size(24.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Deslizador de 0 a 12 s como en escritorio; en 0 no hay fundido y lo dice en vez de «0 s». */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FundidoCruzado(segundos: Int, alCambiar: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconoAjuste(R.drawable.ic_queue_play_next)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.fundido_cruzado), style = MaterialTheme.typography.bodyLarge)
                Text(
                    if (segundos == 0) stringResource(R.string.desactivado) else stringResource(R.string.n_segundos, segundos),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val deslizador = rememberSliderState(segundos.toFloat(), steps = 11, trackRange = 0f..12f)
        Slider(
            state = deslizador,
            modifier = Modifier.padding(start = 56.dp, top = 4.dp),
            onValueChange = { v ->
                deslizador.value = v
                alCambiar(v.roundToInt())
            },
        )
    }
}

@Composable
private fun Interruptor(icono: Int, titulo: String, detalle: String, valor: Boolean, alCambiar: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .toggleable(valor, role = Role.Switch, onValueChange = alCambiar)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconoAjuste(icono)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(titulo, style = MaterialTheme.typography.bodyLarge)
            Text(detalle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(16.dp))
        Switch(
            checked = valor,
            onCheckedChange = null,
            thumbContent = if (valor) {
                { Icono(R.drawable.ic_check, null, Modifier.size(SwitchDefaults.IconSize)) }
            } else null,
        )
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
