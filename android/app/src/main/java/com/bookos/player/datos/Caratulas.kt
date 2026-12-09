package com.bookos.player.datos

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.bookos.player.app
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * Carátulas en miniatura con una caché acotada en bytes.
 *
 * Se piden por álbum y no por canción: todas las pistas de un disco comparten
 * imagen, y en una lista de 2000 canciones eso deja la caché en unos cientos de
 * bitmaps en vez de miles. El tamaño se pide ya reducido al decodificar
 * (loadThumbnail / inSampleSize): una portada de 3000 px a tamaño completo son
 * 36 MB de RAM y en un Redmi 9 bastan unas pocas para que el sistema mate la app.
 */
class Caratulas(private val contexto: Context) {
    // Una octava parte del heap: en un Redmi 9 (heap de 256 MB) son 32 MB, unas
    // 500 miniaturas de lista o una docena de portadas grandes.
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    /** Álbumes sin portada: no se vuelve a intentar en cada fotograma de desplazamiento. */
    private val sinPortada = ConcurrentHashMap.newKeySet<String>()

    // Dos decodificaciones a la vez como mucho: con más, un desplazamiento
    // rápido por la lista saturaba los núcleos pequeños y daba tirones.
    private val decodificador = Dispatchers.IO.limitedParallelism(2)

    // Las de internet esperan a la red, no a la CPU: aparte, para que una
    // conexión lenta no bloquee las carátulas locales.
    private val red = Dispatchers.IO.limitedParallelism(4)

    fun enCache(albumId: Long, lado: Int): Bitmap? = cache.get(clave(albumId, lado))

    fun enCache(url: String, lado: Int): Bitmap? = cache.get("$url@$lado")

    /** Miniaturas de YouTube Music. Un fallo de red no se apunta como «sin portada»: se reintenta al volver. */
    suspend fun cargar(url: String, lado: Int): Bitmap? {
        val clave = "$url@$lado"
        cache.get(clave)?.let { return it }
        if (clave in sinPortada) return null
        return withContext(red) {
            val bytes = try {
                (URL(url).openConnection() as HttpURLConnection).run {
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    try { inputStream.use { it.readBytes() } } finally { disconnect() }
                }
            } catch (e: IOException) {
                return@withContext null
            }
            reducida(lado) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, it) }?.also { cache.put(clave, it) }
                ?: run { sinPortada += clave; null }
        }
    }

    /** Fotos de artista guardadas en la app. La fecha va en la clave: una foto nueva no sale de la caché vieja. */
    suspend fun cargar(archivo: File, lado: Int): Bitmap? {
        val clave = "${archivo.path}@${archivo.lastModified()}@$lado"
        cache.get(clave)?.let { return it }
        return withContext(decodificador) {
            reducida(lado) { BitmapFactory.decodeFile(archivo.path, it) }?.also { cache.put(clave, it) }
        }
    }

    fun enCache(archivo: File, lado: Int): Bitmap? = cache.get("${archivo.path}@${archivo.lastModified()}@$lado")

    suspend fun cargar(albumId: Long, cancionId: Long, lado: Int): Bitmap? {
        val clave = clave(albumId, lado)
        cache.get(clave)?.let { return it }
        if (clave in sinPortada) return null
        return withContext(decodificador) {
            cache.get(clave) ?: decodificar(albumId, cancionId, lado)?.also { cache.put(clave, it) }
                ?: run { sinPortada += clave; null }
        }
    }

    /** Para la notificación y la pantalla de bloqueo, que piden por URI de la pista. */
    fun cargarSincrono(uriPista: Uri, lado: Int): Bitmap? {
        val id = ContentUris.parseId(uriPista)
        val albumId = contexto.contentResolver.query(
            uriPista, arrayOf(MediaStore.Audio.Media.ALBUM_ID), null, null, null,
        )?.use { if (it.moveToFirst()) it.getLong(0) else null } ?: return null
        val clave = clave(albumId, lado)
        return cache.get(clave) ?: decodificar(albumId, id, lado)?.also { cache.put(clave, it) }
    }

    fun vaciar() {
        cache.evictAll()
        sinPortada.clear()
    }

    /** El sistema pide memoria: lo que no está en pantalla se vuelve a decodificar si hace falta. */
    fun recortar(nivel: Int) {
        if (nivel >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) cache.evictAll()
        else cache.trimToSize(cache.maxSize() / 2)
    }

    private fun clave(albumId: Long, lado: Int) = "$albumId@$lado"

    private fun decodificar(albumId: Long, cancionId: Long, lado: Int): Bitmap? {
        val resolver = contexto.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val album = ContentUris.withAppendedId(MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI, albumId)
            val pista = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cancionId)
            for (uri in listOf(album, pista)) {
                runCatching { return resolver.loadThumbnail(uri, Size(lado, lado), null) }
            }
            return portadaCopiada(cancionId, lado)
        }
        // Android 8 y 9: la columna album_art apunta a la imagen que MediaStore
        // ya extrajo; si no la hay, la incrustada en el archivo.
        @Suppress("DEPRECATION")
        val rutaArte = resolver.query(
            MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Audio.Albums.ALBUM_ART),
            "${MediaStore.Audio.Albums._ID} = ?",
            arrayOf(albumId.toString()),
            null,
        )?.use { if (it.moveToFirst()) it.getString(0) else null }
        if (rutaArte != null) {
            reducida(lado) { BitmapFactory.decodeFile(rutaArte, it) }?.let { return it }
        }
        val bytes = runCatching {
            MediaMetadataRetriever().run {
                try {
                    setDataSource(contexto, ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cancionId))
                    embeddedPicture
                } finally {
                    release()
                }
            }
        }.getOrNull() ?: return portadaCopiada(cancionId, lado)
        return reducida(lado) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, it) }
    }

    /** Las canciones copiadas del ordenador traen la carátula aparte, no incrustada (ver Sincronizador). */
    private fun portadaCopiada(cancionId: Long, lado: Int): Bitmap? {
        val nombre = contexto.contentResolver.query(
            ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cancionId),
            arrayOf(MediaStore.Audio.Media.DISPLAY_NAME), null, null, null,
        )?.use { if (it.moveToFirst()) it.getString(0) else null } ?: return null
        val archivo = contexto.app.sincronizador.portadaDe(nombre) ?: return null
        return reducida(lado) { BitmapFactory.decodeFile(archivo.path, it) }
    }

    private inline fun reducida(lado: Int, decodificar: (BitmapFactory.Options) -> Bitmap?): Bitmap? {
        val opciones = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        decodificar(opciones)
        if (opciones.outWidth <= 0) return null
        var muestra = 1
        while (opciones.outWidth / (muestra * 2) >= lado && opciones.outHeight / (muestra * 2) >= lado) muestra *= 2
        opciones.inJustDecodeBounds = false
        opciones.inSampleSize = muestra
        // RGB_565 a mitad de memoria: una portada no tiene transparencia.
        opciones.inPreferredConfig = Bitmap.Config.RGB_565
        return decodificar(opciones)
    }
}
