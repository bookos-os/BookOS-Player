package com.bookos.player.datos

import android.content.Context
import android.util.Log
import com.bookos.player.vinculo.FalloVinculo
import com.bookos.player.vinculo.Vinculo
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest

/**
 * Fotos de artista que consigue el ordenador vinculado: allí ya están en
 * caché las que pinta el escritorio, y las que faltan las busca con su propia
 * conexión a YouTube Music. Aquí se guardan para siempre en la app.
 */
class FotosArtistas(contexto: Context) {
    private val carpeta = File(contexto.filesDir, "artistas")
    private val _llegadas = MutableStateFlow(0)
    /** Sube con cada foto nueva: la interfaz vuelve a mirar las que no tenía. */
    val llegadas: StateFlow<Int> = _llegadas

    fun de(nombre: String): File? = File(carpeta, "${clave(nombre)}.jpg").takeIf { it.isFile }

    suspend fun traer(nombres: Collection<String>, vinculo: Vinculo, idioma: String) {
        carpeta.mkdirs()
        val ahora = System.currentTimeMillis()
        val pendientes = nombres.filter { it.isNotBlank() }.distinct().filter { nombre ->
            de(nombre) == null && File(carpeta, "${clave(nombre)}.nada").lastModified() < ahora - REINTENTO_MS
        }
        // Dos a la vez, como el escritorio: cada una puede lanzar una búsqueda
        // en su lado y no conviene acumularlas.
        val turnos = Semaphore(2)
        coroutineScope {
            pendientes.map { nombre ->
                async { turnos.withPermit { traerUna(nombre, vinculo, idioma) } }
            }.awaitAll()
        }
    }

    private suspend fun traerUna(nombre: String, vinculo: Vinculo, idioma: String) {
        val base = clave(nombre)
        val temporal = File(carpeta, "$base.tmp")
        try {
            vinculo.fotoArtista(nombre, idioma) { entrada -> temporal.outputStream().use { entrada.copyTo(it) } }
            temporal.renameTo(File(carpeta, "$base.jpg"))
            _llegadas.update { it + 1 }
        } catch (_: FileNotFoundException) {
            // Sin foto en YouTube Music: no se vuelve a preguntar en una semana.
            File(carpeta, "$base.nada").writeText("")
        } catch (e: FalloVinculo) {
            throw e
        } catch (e: IOException) {
            Log.w(TAG, "Sin foto para $nombre", e)
        } finally {
            temporal.delete()
        }
    }

    private fun clave(nombre: String): String =
        MessageDigest.getInstance("SHA-1").digest(nombre.toByteArray()).joinToString("") { "%02x".format(it) }

    private companion object {
        const val TAG = "BookOS.FotosArtistas"
        const val REINTENTO_MS = 7 * 24 * 3_600_000L
    }
}
