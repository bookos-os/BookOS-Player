package com.bookos.player.datos

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore

/**
 * Una pista de la biblioteca. La clave estable es [ruta], como en escritorio:
 * el id de MediaStore cambia si el sistema vuelve a indexar la tarjeta, y con
 * él se perderían favoritos, listas y estadísticas.
 */
data class Cancion(
    val id: Long,
    val ruta: String,
    val titulo: String,
    val artista: String,
    val album: String,
    val artistaAlbum: String,
    val albumId: Long,
    val duracionMs: Long,
    val numeroPista: Int,
    val anio: Int,
    val anadidaSeg: Long,
    val mime: String,
) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
    val carpeta: String get() = ruta.substringBeforeLast('/', "")
    val artistaPrincipal: String get() = artistaAlbum.ifBlank { artista }
}

data class Album(
    val id: Long,
    val nombre: String,
    val artista: String,
    val anio: Int,
    val canciones: List<Cancion>,
)

data class Artista(
    val nombre: String,
    val canciones: List<Cancion>,
    val albumes: Int,
)
