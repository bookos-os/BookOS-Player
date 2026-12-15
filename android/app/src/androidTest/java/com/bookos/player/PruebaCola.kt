package com.bookos.player

import android.app.Instrumentation
import android.content.ComponentName
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.bookos.player.reproduccion.ServicioReproduccion
import com.bookos.player.ui.Reproductor
import com.google.common.util.concurrent.ListenableFuture
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit

fun comprobarColaReversible(instrumentacion: Instrumentation): String {
    fun principal(accion: () -> Unit) {
        var fallo: Throwable? = null
        instrumentacion.runOnMainSync { try { accion() } catch (e: Throwable) { fallo = e } }
        fallo?.let { throw it }
    }
    val contexto = instrumentacion.targetContext
    val archivo = File(contexto.cacheDir, "prueba-cola-reversible.wav")
    val datos = ByteBuffer.allocate(44 + 16000).order(ByteOrder.LITTLE_ENDIAN)
    datos.put("RIFF".toByteArray()).putInt(36 + 16000).put("WAVEfmt ".toByteArray())
    datos.putInt(16).putShort(1).putShort(1).putInt(8000).putInt(16000).putShort(2).putShort(16)
    datos.put("data".toByteArray()).putInt(16000)
    archivo.writeBytes(datos.array())
    lateinit var futuro: ListenableFuture<MediaController>
    principal {
        futuro = MediaController.Builder(contexto, SessionToken(contexto, ComponentName(contexto, ServicioReproduccion::class.java))).buildAsync()
    }
    val controlador = futuro.get(15, TimeUnit.SECONDS)
    val reproductor = Reproductor(contexto)
    var originales = emptyList<MediaItem>()
    var indice = 0
    var posicion = 0L
    var sonaba = false
    var aleatorio = false
    val archivos = (0..3).map { File(contexto.cacheDir, "prueba-cola-reversible-$it.wav").also { destino -> archivo.copyTo(destino, overwrite = true) } }
    // MediaSession puede omitir localConfiguration: el id debe permitir reconstruir la URI.
    val items = archivos.map { android.net.Uri.fromFile(it).toString() }.map { MediaItem.Builder().setMediaId(it).setUri(it).build() }
    try {
        principal {
            originales = (0 until controlador.mediaItemCount).map(controlador::getMediaItemAt)
            indice = controlador.currentMediaItemIndex.coerceAtLeast(0)
            posicion = controlador.currentPosition
            sonaba = controlador.playWhenReady
            aleatorio = controlador.shuffleModeEnabled
            controlador.shuffleModeEnabled = false
            controlador.setMediaItems(items.take(3))
            controlador.prepare()
            controlador.pause()
            reproductor.conectar()
        }
        repeat(100) { if (reproductor.estado.value.cola.size != 3) Thread.sleep(50) }
        check(reproductor.estado.value.cola.size == 3) { "El controlador no recibió la cola: ${reproductor.estado.value}" }
        instrumentacion.sendStatus(0, android.os.Bundle().apply { putString("stream", "Cola inicial: ${reproductor.estado.value.cola}; índice=${reproductor.estado.value.indice}\n") })
        var deshacer: (() -> Unit)? = null
        principal { deshacer = reproductor.quitarDeCola(1) }
        instrumentacion.waitForIdleSync()
        Thread.sleep(200)
        principal {
            check(controlador.mediaItemCount == 2) { "No se quitó la canción de la cola: recibida=${controlador.mediaItemCount}; función=${deshacer != null}; estado=${reproductor.estado.value.cola}" }
            controlador.addMediaItem(items[3])
            checkNotNull(deshacer) { "Falta la restauración de la canción" }.invoke()
        }
        instrumentacion.waitForIdleSync()
        Thread.sleep(200)
        principal {
            check((0 until controlador.mediaItemCount).map { controlador.getMediaItemAt(it).mediaId } == items.map { it.mediaId }) { "Deshacer perdió una canción añadida después" }
            deshacer = reproductor.mover(1, 2)
        }
        instrumentacion.waitForIdleSync()
        Thread.sleep(200)
        principal {
            check(controlador.getMediaItemAt(2).mediaId == items[1].mediaId) { "No cambió el orden de la cola" }
            checkNotNull(deshacer) { "Falta la restauración del orden" }.invoke()
        }
        instrumentacion.waitForIdleSync()
        Thread.sleep(200)
        principal {
            check(controlador.getMediaItemAt(1).mediaId == items[1].mediaId) { "No se recuperó el orden" }
            deshacer = reproductor.vaciarPendientes()
        }
        instrumentacion.waitForIdleSync()
        Thread.sleep(200)
        principal {
            check(controlador.mediaItemCount == 1 && controlador.currentMediaItem?.mediaId == items[0].mediaId) { "Vaciar interrumpió la canción actual" }
            checkNotNull(deshacer) { "Falta la restauración de la cola" }.invoke()
        }
        instrumentacion.waitForIdleSync()
        Thread.sleep(200)
        principal {
            check((0 until controlador.mediaItemCount).map { controlador.getMediaItemAt(it).mediaId } == items.map { it.mediaId }) { "No se recuperaron las canciones pendientes" }
            check(!controlador.playWhenReady) { "Editar la cola empezó a reproducir música" }
            controlador.setMediaItems(items.take(2))
            controlador.addMediaItems(1, mutableListOf(items[2]))
            controlador.addMediaItems(2, mutableListOf(items[3]))
            reproductor.alternarAleatorio()
        }
        instrumentacion.waitForIdleSync()
        Thread.sleep(200)
        principal {
            check(controlador.shuffleModeEnabled && controlador.currentMediaItem?.mediaId == items[0].mediaId) {
                "Activar el aleatorio cambió la canción actual"
            }
            check(reproductor.estado.value.cola.map { it.ruta } == listOf(0, 2, 3, 1).map { items[it].mediaId }) {
                "El aleatorio cambió el orden de las canciones añadidas a continuación"
            }
            reproductor.alternarAleatorio()
        }
        instrumentacion.waitForIdleSync()
        Thread.sleep(200)
        principal {
            check(!controlador.shuffleModeEnabled &&
                reproductor.estado.value.cola.map { it.ruta } == listOf(0, 2, 3, 1).map { items[it].mediaId }
            ) { "Desactivar el aleatorio cambió la cola manual" }
        }
        return "Cola real: deshacer, orden de llegada y canción actual conservados al alternar el aleatorio"
    } finally {
        principal {
            controlador.shuffleModeEnabled = aleatorio
            if (originales.isEmpty()) controlador.clearMediaItems() else controlador.setMediaItems(originales, indice, posicion)
            controlador.playWhenReady = sonaba
            reproductor.desconectar()
            controlador.release()
        }
        archivo.delete()
        archivos.forEach { it.delete() }
    }
}
