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
    val uriRemota: String? = null,
    val miniaturaRemota: String? = null,
) {
    val uri: Uri get() = uriRemota?.let(Uri::parse) ?: ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
    val carpeta: String get() = ruta.substringBeforeLast('/', "")
    val artistaPrincipal: String get() = artistaAlbum.ifBlank { artista }
    /** YouTube Music sirve las portadas de canciones desde googleusercontent y las de vídeos desde i.ytimg. */
    val esVideo: Boolean get() = miniaturaRemota?.startsWith("https://i.ytimg.com/") == true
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

/** Los datos remotos viajan en la sesión; no dependen del permiso de MediaStore. */
fun cancionDeYouTube(id: String, titulo: String, artista: String, album: String, duracionMs: Long, miniatura: String?): Cancion = Cancion(
    id = -(id.hashCode().toLong() and 0xffffffffL) - 1, ruta = "bookos-youtube://$id", titulo = titulo, artista = artista, album = album,
    artistaAlbum = artista, albumId = -("$artista/${album.ifBlank { titulo }}".hashCode().toLong() and 0xffffffffL) - 1, duracionMs = duracionMs, numeroPista = 0, anio = 0,
    anadidaSeg = 0, mime = "audio/*", uriRemota = "bookos-youtube://$id", miniaturaRemota = miniatura,
)

fun Cancion.aJsonRemoto(): org.json.JSONObject = org.json.JSONObject()
    .put("id", ruta.substringAfter("://")).put("titulo", titulo).put("artista", artista)
    .put("album", album).put("duracionMs", duracionMs).put("miniatura", miniaturaRemota)

fun cancionesRemotasDesdeJson(a: org.json.JSONArray?): List<Cancion> =
    if (a == null) emptyList() else (0 until a.length()).map { i ->
        val r = a.getJSONObject(i)
        cancionDeYouTube(r.getString("id"), r.optString("titulo"), r.optString("artista"),
            r.optString("album"), r.optLong("duracionMs"), r.optString("miniatura").takeIf { it.isNotBlank() })
    }
