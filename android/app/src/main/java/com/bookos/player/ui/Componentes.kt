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
import androidx.compose.foundation.layout.heightIn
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
        Caratula(muestra.albumId, muestra.id, modifier, lado, forma)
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
) {
    var menu by remember { mutableStateOf(false) }
    val colores = MaterialTheme.colorScheme
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (activa) colores.secondaryContainer else Color.Transparent)
            .combinedClickable(onClick = alPulsar, onLongClick = { menu = true })
            .heightIn(min = 72.dp)
            .padding(start = 8.dp, end = 0.dp, top = 8.dp, bottom = 8.dp),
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
        ItemMenu(R.drawable.ic_edit, stringResource(R.string.editar_detalles), alCerrar) { ui.editar = c }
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
