package com.bookos.player.datos

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

sealed interface EstadoBiblioteca {
    data object Cargando : EstadoBiblioteca
    data object SinPermiso : EstadoBiblioteca
    data class Lista(
        val canciones: List<Cancion>,
        val albumes: List<Album>,
        val artistas: List<Artista>,
        val porRuta: Map<String, Cancion>,
        /** Todas las carpetas con música, también las excluidas: Ajustes las lista para volver a incluirlas. */
        val carpetas: List<String>,
    ) : EstadoBiblioteca
}

/**
 * La biblioteca sale de MediaStore y no de recorrer carpetas como en
 * escritorio: Android ya mantiene el índice con las etiquetas leídas, y
 * recorrer la tarjeta con un lector de etiquetas tardaba y gastaba batería en
 * cada arranque. Las carpetas de Ajustes se convierten en un filtro.
 */
class Biblioteca(private val contexto: Context, private val ambito: CoroutineScope, private val estado: Estado) {
    private val _estado = MutableStateFlow<EstadoBiblioteca>(EstadoBiblioteca.Cargando)
    val flujo: StateFlow<EstadoBiblioteca> = _estado

    private var observador: ContentObserver? = null
    private var recarga: Job? = null

    fun cargar(conPermiso: Boolean) {
        if (!conPermiso) {
            _estado.value = EstadoBiblioteca.SinPermiso
            return
        }
        programarRecarga(0)
        if (observador == null) {
            observador = object : ContentObserver(Handler(Looper.getMainLooper())) {
                // MediaStore avisa una vez por archivo al copiar un álbum: se
                // agrupan los avisos para no releer la biblioteca veinte veces.
                override fun onChange(selfChange: Boolean) = programarRecarga(1500)
            }.also {
                contexto.contentResolver.registerContentObserver(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, it,
                )
            }
        }
    }

    fun recargar() = programarRecarga(0)

    private fun programarRecarga(esperaMs: Long) {
        recarga?.cancel()
        recarga = ambito.launch(Dispatchers.IO) {
            delay(esperaMs)
            _estado.value = leer(estado.ajustes.value.carpetasExcluidas, estado.ediciones.value)
        }
    }

    private fun leer(excluidas: Set<String>, ediciones: Map<String, Edicion>): EstadoBiblioteca.Lista {
        val columnas = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            // ALBUM_ARTIST existe como columna desde la API 30, pero MediaStore
            // ya la rellenaba antes con el nombre literal «album_artist».
            "album_artist",
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.MIME_TYPE,
        )
        val canciones = ArrayList<Cancion>(1024)
        val carpetas = HashSet<String>()
        contexto.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            columnas,
            "${MediaStore.Audio.Media.IS_MUSIC} != 0",
            null,
            null,
        )?.use { c ->
            val desconocido = "<unknown>"
            while (c.moveToNext()) {
                val ruta = c.getString(1) ?: continue
                val carpeta = ruta.substringBeforeLast('/', "")
                carpetas += carpeta
                if (excluidas.any { carpeta == it || carpeta.startsWith("$it/") }) continue
                val artista = c.getString(3)?.takeUnless { it == desconocido }.orEmpty()
                val leida = Cancion(
                    id = c.getLong(0),
                    ruta = ruta,
                    titulo = c.getString(2)?.ifBlank { null } ?: ruta.substringAfterLast('/').substringBeforeLast('.'),
                    artista = artista,
                    album = c.getString(4)?.takeUnless { it == desconocido }.orEmpty(),
                    albumId = c.getLong(5),
                    artistaAlbum = c.getString(6)?.takeUnless { it == desconocido }.orEmpty(),
                    duracionMs = c.getLong(7),
                    // TRACK lleva el disco en los millares (2003 = disco 2, pista 3).
                    numeroPista = c.getInt(8),
                    anio = c.getInt(9),
                    anadidaSeg = c.getLong(10),
                    mime = c.getString(11).orEmpty(),
                )
                canciones += ediciones[ruta]?.let { e ->
                    leida.copy(
                        titulo = e.titulo ?: leida.titulo,
                        artista = e.artista ?: leida.artista,
                        album = e.album ?: leida.album,
                        artistaAlbum = e.artistaAlbum ?: leida.artistaAlbum,
                        anio = e.anio ?: leida.anio,
                    )
                } ?: leida
            }
        }
        val comparador = compareBy<Cancion, String>(Texto.ORDEN) { it.titulo }
        canciones.sortWith(comparador)

        val albumes = canciones.groupBy { it.albumId }.map { (id, pistas) ->
            val ordenadas = pistas.sortedBy { it.numeroPista }
            Album(
                id = id,
                nombre = ordenadas.first().album,
                artista = ordenadas.first().artistaPrincipal,
                anio = ordenadas.maxOf { it.anio },
                canciones = ordenadas,
            )
        }.sortedWith(compareBy(Texto.ORDEN) { it.nombre })

        val artistas = canciones.filter { it.artista.isNotBlank() }
            .groupBy { it.artista }
            .map { (nombre, pistas) -> Artista(nombre, pistas, pistas.distinctBy { it.albumId }.size) }
            .sortedWith(compareBy(Texto.ORDEN) { it.nombre })

        return EstadoBiblioteca.Lista(
            canciones = canciones,
            albumes = albumes,
            artistas = artistas,
            porRuta = canciones.associateBy { it.ruta },
            carpetas = carpetas.sorted(),
        )
    }
}
