package com.bookos.player.reproduccion

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

/**
 * Lo escuchado en streaming se guarda: repetir una canción no vuelve a gastar
 * datos ni depende de la cobertura. La clave identifica vídeo, calidad y
 * codificación, porque las URL firmadas cambian en cada petición.
 */
@OptIn(UnstableApi::class)
class CacheAudio(contexto: Context) {
    private val cache = SimpleCache(
        File(contexto.cacheDir, "audio"),
        LeastRecentlyUsedCacheEvictor(512L * 1024 * 1024),
        StandaloneDatabaseProvider(contexto),
    )

    fun fuente(): CacheDataSource.Factory = CacheDataSource.Factory()
        .setCache(cache)
        .setUpstreamDataSourceFactory(DefaultHttpDataSource.Factory())
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    fun clave(id: String, ahorro: Boolean, uri: Uri): String =
        "yt:$id:${if (ahorro) "b" else "a"}:${uri.getQueryParameter("itag")}:${uri.getQueryParameter("clen")}"

    /** La clave de una copia completa; la de ahorro solo vale si se está ahorrando. */
    fun completa(id: String, ahorro: Boolean): String? = cache.keys
        .filter { it.startsWith("yt:$id:a:") || ahorro && it.startsWith("yt:$id:b:") }
        .sorted()
        .firstOrNull {
            val largo = ContentMetadata.getContentLength(cache.getContentMetadata(it))
            largo > 0 && cache.isCached(it, 0, largo)
        }

    /**
     * Baja entera una pista ya resuelta. Por bloques de 1 MB: pidiendo el
     * archivo de una vez, YouTube lo sirve a unos 30 KB/s.
     */
    fun precargar(pista: DataSpec, alEscribir: (CacheWriter) -> Unit) {
        val clave = pista.key ?: return
        val total = pista.uri.getQueryParameter("clen")?.toLongOrNull() ?: return
        val origen = fuente().createDataSource()
        for (desde in 0 until total step BLOQUE) {
            val bloque = pista.buildUpon().setPosition(desde).setLength(minOf(BLOQUE, total - desde)).build()
            CacheWriter(origen, bloque, null, null).also(alEscribir).cache()
        }
        // Con rangos sueltos la caché no llega a saber cuánto mide el archivo.
        cache.applyContentMetadataMutations(clave, ContentMetadataMutations().also { ContentMetadataMutations.setContentLength(it, total) })
    }

    private companion object {
        const val BLOQUE = 1024 * 1024L
    }
}
