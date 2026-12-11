package com.bookos.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bookos.player.R
import com.bookos.player.datos.Pestana

data class Destino(val pantalla: Pantalla, val texto: Int, val icono: Int, val iconoActivo: Int)

fun Pestana.destino(): Destino = when (this) {
    Pestana.INICIO -> Destino(Pantalla.Inicio, R.string.inicio, R.drawable.ic_home, R.drawable.ic_home_relleno)
    Pestana.CANCIONES -> Destino(Pantalla.Canciones(), R.string.canciones, R.drawable.ic_music_note, R.drawable.ic_music_note)
    Pestana.ALBUMES -> Destino(Pantalla.Albumes, R.string.albumes, R.drawable.ic_album, R.drawable.ic_album_relleno)
    Pestana.ARTISTAS -> Destino(Pantalla.Artistas, R.string.artistas, R.drawable.ic_person, R.drawable.ic_person_relleno)
    Pestana.BIBLIOTECA -> Destino(Pantalla.Biblioteca, R.string.biblioteca, R.drawable.ic_library_music, R.drawable.ic_library_music_relleno)
    Pestana.FAVORITOS -> Destino(Pantalla.Favoritos, R.string.favoritos, R.drawable.ic_favorite, R.drawable.ic_favorite_relleno)
    Pestana.YOUTUBE -> Destino(Pantalla.YouTube, R.string.youtube_music, R.drawable.ic_cloud_download, R.drawable.ic_cloud_download)
    Pestana.BUSQUEDA -> Destino(Pantalla.Busqueda, R.string.buscar, R.drawable.ic_search, R.drawable.ic_search)
    Pestana.ESTADISTICAS -> Destino(Pantalla.Estadisticas, R.string.estadisticas, R.drawable.ic_bar_chart, R.drawable.ic_bar_chart)
    Pestana.AJUSTES -> Destino(Pantalla.Ajustes, R.string.ajustes, R.drawable.ic_settings, R.drawable.ic_settings)
}

/** Las posiciones fijas evitan mover los destinos que el usuario acaba de aprender a pulsar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BarraFlotante(pestanas: List<Pestana>, activa: Pantalla, alPulsar: (Pantalla) -> Unit, modifier: Modifier = Modifier) {
    // Barra de herramientas flotante de M3 Expressive: del ancho de sus destinos,
    // centrada y con elevación de nivel 3. A todo el ancho, en surfaceContainer y
    // con 1 dp de sombra, se confundía con el fondo y parecía pegada al borde.
    Surface(
        modifier = modifier.widthIn(max = 88.dp * pestanas.size + 8.dp).fillMaxWidth(),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
    ) {
        // La barra reparte el ancho entre los destinos; no deben heredar el mínimo de la superficie.
        Box {
            ShortNavigationBar(
                modifier = Modifier.padding(horizontal = 4.dp).height(64.dp),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                // El contenedor común ya deja libre la navegación del sistema.
                windowInsets = WindowInsets(0),
            ) {
                pestanas.forEach { p ->
                    val d = p.destino()
                    val activo = d.pantalla == activa
                    ShortNavigationBarItem(
                        selected = activo,
                        onClick = { alPulsar(d.pantalla) },
                        icon = { Icono(if (activo) d.iconoActivo else d.icono, null, Modifier.size(24.dp)) },
                        label = {
                            Text(stringResource(d.texto), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                        },
                    )
                }
            }
        }
    }
}

/**
 * Elegir qué sale en la barra. El orden es el de marcado: tocar añade al final
 * y tocar otra vez quita. Arriba, la barra tal cual quedará.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HojaBarra(alCerrar: () -> Unit) {
    val ui = LocalInterfaz.current
    val ajustes by ui.app.estado.ajustes.collectAsStateWithLifecycle()
    val elegidas = ajustes.pestanas
    fun guardar(nuevas: List<Pestana>) = ui.app.estado.ajustar { it.copy(pestanas = Pestana.normalizar(nuevas)) }
    val colores = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = alCerrar, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 24.dp)) {
            Text(stringResource(R.string.barra_navegacion), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.barra_navegacion_ayuda, Pestana.MAXIMO),
                style = MaterialTheme.typography.bodyMedium,
                color = colores.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            // Vista previa con la primera activa, como se verá al abrir la app.
            BarraFlotante(elegidas, Pantalla.Inicio, alPulsar = {})
            Spacer(Modifier.height(20.dp))
            Surface(color = colores.surfaceContainer, shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.padding(vertical = 8.dp)) {
                    Pestana.entries.forEach { p ->
                        val posicion = elegidas.indexOf(p)
                        val marcada = posicion >= 0
                        val fija = p == Pestana.INICIO
                        val llena = !marcada && elegidas.size >= Pestana.MAXIMO
                        val d = p.destino()
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .toggleable(marcada, enabled = !fija && !llena, role = Role.Checkbox) { marcar ->
                                    guardar(if (marcar) elegidas + p else elegidas - p)
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icono(d.icono, null, Modifier.size(24.dp), if (llena) colores.outline else colores.onSurfaceVariant)
                            Spacer(Modifier.width(16.dp))
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(d.texto), style = MaterialTheme.typography.bodyLarge, color = if (llena) colores.outline else colores.onSurface)
                                if (fija) {
                                    Text(stringResource(R.string.pestana_fija), style = MaterialTheme.typography.bodySmall, color = colores.onSurfaceVariant)
                                }
                            }
                            // El número dice el orden: es lo que se ve de izquierda a derecha en la barra.
                            Box(
                                Modifier.size(32.dp).clip(CircleShape)
                                    .background(if (marcada) colores.primary else colores.surfaceContainerHighest),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (marcada) {
                                    Text("${posicion + 1}", style = MaterialTheme.typography.labelLarge, color = colores.onPrimary)
                                }
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { guardar(Pestana.PREDETERMINADAS) }, enabled = elegidas != Pestana.PREDETERMINADAS) {
                    Text(stringResource(R.string.restablecer))
                }
            }
        }
    }
}
