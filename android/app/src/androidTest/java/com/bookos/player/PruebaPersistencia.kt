package com.bookos.player

import android.content.Context
import android.content.ContextWrapper
import com.bookos.player.datos.ColaGuardada
import com.bookos.player.datos.Estado
import com.bookos.player.datos.cancionDeYouTube
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.io.File

fun comprobarPersistenciaRemota(contexto: Context): String {
    val carpeta = File(contexto.cacheDir, "prueba-estado-remoto").apply { mkdirs() }
    val aislado = object : ContextWrapper(contexto) {
        override fun getFilesDir() = carpeta
    }
    val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    try {
        val cancion = cancionDeYouTube("jNQXAC9IVRw", "Canción de prueba", "Artista", "Álbum", 19000, null)
        val estado = Estado(aislado, alcance)
        estado.registrarRemotas(listOf(cancion))
        estado.alternarFavorita(cancion.ruta)
        estado.ponerLista("prueba", "Lista de prueba", listOf(cancion.ruta))
        estado.editarLista("prueba") { it.copy(youtubeId = "PLprueba", youtubeTitulo = "Origen", ultimaSincronizacionMs = 123456L, cancionesAnadidas = 2) }
        check(estado.anadirALista("prueba", listOf(cancion.ruta, cancion.ruta)) == 0) { "Se añadió dos veces la misma canción" }
        val otra = cancion.copy(ruta = "bookos-youtube://abcdefghijk", titulo = "Otra canción")
        estado.registrarRemotas(listOf(otra))
        check(estado.anadirALista("prueba", listOf(otra.ruta, otra.ruta)) == 1) { "El recuento de canciones añadidas es incorrecto" }
        estado.guardarCola(ColaGuardada(remotas = listOf(cancion), rutas = listOf(cancion.ruta), posicionMs = 1234))
        estado.guardarAhora()
        val restaurado = Estado(aislado, alcance)
        check(restaurado.remotas.value[cancion.ruta] == cancion) { "Se perdió la canción remota" }
        check(cancion.ruta in restaurado.favoritos.value) { "Se perdió el favorito remoto" }
        check(restaurado.listas.value.single { it.id == "prueba" }.rutas == listOf(cancion.ruta, otra.ruta)) { "Se perdió la lista remota" }
        check(restaurado.listas.value.single { it.id == "prueba" }.let { it.ultimaSincronizacionMs == 123456L && it.cancionesAnadidas == 2 }) { "Se perdió el resultado de sincronización" }
        check(restaurado.listas.value.single { it.id == "prueba" }.youtubeId == "PLprueba") { "Se perdió el vínculo con YouTube" }
        check(restaurado.cola.remotas.single() == cancion && restaurado.cola.posicionMs == 1234L) { "Se perdió la cola remota" }
        return "Canción, favorito, lista y posición remotos conservados tras recargar el estado"
    } finally {
        alcance.cancel()
        carpeta.deleteRecursively()
    }
}
