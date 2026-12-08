package com.bookos.player.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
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
    forma: Shape = RoundedCornerShape(12.dp),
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

/** Miniatura de YouTube Music: la misma caja que [Caratula], pero desde una URL. */
@Composable
fun CaratulaUrl(
    url: String?,
    modifier: Modifier = Modifier,
    lado: Int = LADO_LISTA,
    forma: Shape = RoundedCornerShape(12.dp),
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
) {
    var menu by remember { mutableStateOf(false) }
    val colores = MaterialTheme.colorScheme
    Row(
        modifier
            .fillMaxWidth()
            .combinedClickable(onClick = alPulsar, onLongClick = { menu = true })
            .padding(start = 16.dp, end = 4.dp)
            .height(64.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (numero != null) {
            Text(
                numero.toString(),
                Modifier.width(32.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = if (activa) colores.primary else colores.onSurfaceVariant,
            )
        } else {
            Caratula(c.albumId, c.id, Modifier.size(48.dp))
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                c.titulo,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (activa) FontWeight.SemiBold else null,
                color = if (activa) colores.primary else colores.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (secundaria.isNotEmpty()) {
                Text(
                    secundaria,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colores.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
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

data class AccionMenu(@DrawableRes val icono: Int, val texto: String, val accion: () -> Unit)

@Composable
fun MenuCancion(c: Cancion, abierto: Boolean, alCerrar: () -> Unit, extras: List<AccionMenu> = emptyList()) {
    val ui = LocalInterfaz.current
    val favoritas by ui.app.estado.favoritos.collectAsStateWithLifecycle()
    val favorita = c.ruta in favoritas
    val avisoSiguiente = stringResource(R.string.aviso_a_continuacion)
    val avisoCola = stringResource(R.string.aviso_en_cola)
    DropdownMenu(expanded = abierto, onDismissRequest = alCerrar) {
        ItemMenu(R.drawable.ic_queue_play_next, stringResource(R.string.reproducir_a_continuacion), alCerrar) {
            ui.reproductor.reproducirDespues(listOf(c))
            ui.avisar(avisoSiguiente)
        }
        ItemMenu(R.drawable.ic_queue_music, stringResource(R.string.anadir_a_cola), alCerrar) {
            ui.reproductor.anadirACola(listOf(c))
            ui.avisar(avisoCola)
        }
        ItemMenu(
            if (favorita) R.drawable.ic_favorite_relleno else R.drawable.ic_favorite,
            stringResource(if (favorita) R.string.quitar_me_gusta else R.string.me_gusta),
            alCerrar,
        ) { ui.app.estado.alternarFavorita(c.ruta) }
        ItemMenu(R.drawable.ic_playlist_add, stringResource(R.string.anadir_a_lista), alCerrar) { ui.anadirALista = listOf(c.ruta) }
        if (c.album.isNotBlank()) ItemMenu(R.drawable.ic_album, stringResource(R.string.ir_al_album), alCerrar) { ui.ir(Pantalla.Album(c.albumId)) }
        if (c.artista.isNotBlank()) ItemMenu(R.drawable.ic_person, stringResource(R.string.ir_al_artista), alCerrar) { ui.ir(Pantalla.Artista(c.artista)) }
        extras.forEach { ItemMenu(it.icono, it.texto, alCerrar, it.accion) }
        ItemMenu(R.drawable.ic_info, stringResource(R.string.detalles), alCerrar) { ui.detalles = c }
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
