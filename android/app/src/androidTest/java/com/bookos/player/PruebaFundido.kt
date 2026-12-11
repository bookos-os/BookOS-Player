package com.bookos.player

import android.app.Instrumentation
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.bookos.player.reproduccion.ServicioReproduccion
import com.bookos.player.reproduccion.aMediaItem
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit

/** Prueba real de los dos decodificadores; no necesita cuenta ni canciones externas. */
class PruebaFundido : Instrumentation() {
    private val principal = java.util.concurrent.Executor { tarea -> android.os.Handler(android.os.Looper.getMainLooper()).post(tarea) }
    private var modo: String? = null
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        modo = arguments?.getString("modo")
        start()
    }

    override fun onStart() {
        val contexto = targetContext
        val actividad = startActivitySync(Intent(contexto, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        if (modo == "cola_reversible") {
            try {
                finish(-1, Bundle().apply { putString("stream", comprobarColaReversible(this@PruebaFundido) + "\n") })
            } catch (e: Exception) {
                finish(0, Bundle().apply { putString("stream", e.stackTraceToString()) })
            }
            return
        }
        if (modo == "reanudacion_youtube") {
            try {
                finish(-1, Bundle().apply { putString("stream", comprobarReanudacionYouTube(contexto) + "\n") })
            } catch (e: Exception) {
                finish(0, Bundle().apply { putString("stream", e.stackTraceToString()) })
            }
            return
        }
        if (modo == "caratulas") {
            try {
                finish(-1, Bundle().apply { putString("stream", comprobarCaratulas(contexto) + "\n") })
            } catch (e: Exception) {
                finish(0, Bundle().apply { putString("stream", e.stackTraceToString()) })
            }
            return
        }
        if (modo in listOf("velocidad_youtube", "velocidad_rangos", "rangos")) {
            try {
                val resultado = if (modo == "rangos") comprobarRangosYouTube(contexto)
                    else medirDescargaYouTube(contexto, modo == "velocidad_youtube")
                finish(-1, Bundle().apply { putString("stream", resultado + "\n") })
            } catch (e: Exception) {
                finish(0, Bundle().apply { putString("stream", e.stackTraceToString()) })
            }
            return
        }
        if (modo == "descarga") {
            try {
                sendStatus(0, Bundle().apply { putString("stream", comprobarDescarga(this@PruebaFundido, actividad) + "\n") })
                probarRed()
            } catch (e: Exception) {
                finish(0, Bundle().apply { putString("stream", e.stackTraceToString()) })
            }
            return
        }
        if (modo == "lista_publica") {
            try {
                finish(-1, Bundle().apply { putString("stream", comprobarSincronizacionPublica(contexto) + "\n") })
            } catch (e: Exception) {
                finish(0, Bundle().apply { putString("stream", e.stackTraceToString()) })
            }
            return
        }
        if (modo == "cola_descargas") {
            try {
                finish(-1, Bundle().apply { putString("stream", comprobarColaPersistente(contexto) + "\n") })
            } catch (e: Exception) {
                finish(0, Bundle().apply { putString("stream", e.stackTraceToString()) })
            }
            return
        }
        if (modo == "red") { probarRed(); return }
        if (modo == "persistencia") {
            try {
                finish(-1, Bundle().apply { putString("stream", comprobarPersistenciaRemota(contexto) + "\n") })
            } catch (e: Exception) {
                finish(0, Bundle().apply { putString("stream", e.stackTraceToString()) })
            }
            return
        }
        if (modo == "transferencia") {
            try {
                finish(-1, Bundle().apply { putString("stream", medirTransferencia(contexto) + "\n") })
            } catch (e: Exception) {
                finish(0, Bundle().apply { putString("stream", e.stackTraceToString()) })
            }
            return
        }
        val archivos = listOf(440.0, 660.0).mapIndexed { i, frecuencia ->
            File(contexto.cacheDir, "fundido-$i.wav").apply {
                val n = 44_100 * 18
                val b = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN)
                b.put("RIFF".toByteArray()).putInt(36 + n * 2).put("WAVEfmt ".toByteArray())
                b.putInt(16).putShort(1).putShort(1).putInt(44_100).putInt(88_200).putShort(2).putShort(16)
                b.put("data".toByteArray()).putInt(n * 2)
                repeat(n) { b.putShort((kotlin.math.sin(it * frecuencia * 2 * Math.PI / 44_100) * 6000).toInt().toShort()) }
                writeBytes(b.array())
            }
        }
        val ajustes = contexto.app.estado.ajustes.value
        var controlador: MediaController? = null
        var inicioCorte = 0L
        var corteMs = 0L
        var cambiada = false
        runOnMainSync {
            contexto.app.estado.ajustar { it.copy(fundidoCruzadoSeg = 4, fundidoPausa = false) }
            val futuro = MediaController.Builder(contexto, SessionToken(contexto, ComponentName(contexto, ServicioReproduccion::class.java))).buildAsync()
            futuro.addListener({
                controlador = futuro.get().apply {
                    addListener(object : Player.Listener {
                        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                            if (mediaItem?.mediaId == "prueba-1") cambiada = true
                        }
                        override fun onIsPlayingChanged(isPlaying: Boolean) {
                            if (cambiada && !isPlaying) inicioCorte = SystemClock.elapsedRealtime()
                            if (isPlaying && inicioCorte > 0) {
                                corteMs += SystemClock.elapsedRealtime() - inicioCorte
                                inicioCorte = 0
                            }
                        }
                    })
                    setMediaItems(archivos.mapIndexed { i, f -> MediaItem.Builder().setMediaId("prueba-$i").setUri(f.toURI().toString()).build() })
                    prepare()
                    play()
                }
            }, principal)
        }
        Thread.sleep(TimeUnit.SECONDS.toMillis(if (modo == "pausa" || modo == "foco") 16 else 21))
        var silenciado = true
        var reanudado = true
        if (modo == "pausa" || modo == "foco") {
            val audio = contexto.getSystemService(android.media.AudioManager::class.java)
            val foco = android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_VOICE_COMMUNICATION).build())
                .setOnAudioFocusChangeListener {}.build()
            runOnMainSync {
                if (modo == "pausa") controlador?.pause() else audio.requestAudioFocus(foco)
            }
            Thread.sleep(1500)
            runOnMainSync { silenciado = controlador?.isPlaying == false && audio.activePlaybackConfigurations.isEmpty() }
            if (modo == "foco") {
                runOnMainSync { audio.abandonAudioFocusRequest(foco) }
                Thread.sleep(1000)
                runOnMainSync { reanudado = controlador?.isPlaying == true }
            }
        }
        runOnMainSync {
            controlador?.pause()
            controlador?.release()
            contexto.app.estado.ajustar { ajustes }
        }
        val resultado = Bundle().apply { putString("stream", "Cambio de pista=$cambiada; interrupción del principal=${corteMs} ms; modo=$modo; silenciado=$silenciado; reanudado=$reanudado\n") }
        finish(if (cambiada && (modo != null || corteMs == 0L) && silenciado && reanudado) -1 else 0, resultado)
    }
    private fun probarRed() {
        val final = java.util.concurrent.CountDownLatch(1)
        var controlador: MediaController? = null
        var fallo: String? = null
        var preparado = false
        val inicio = SystemClock.elapsedRealtime()
        runOnMainSync {
            val futuro = MediaController.Builder(targetContext, SessionToken(targetContext, ComponentName(targetContext, ServicioReproduccion::class.java))).buildAsync()
            futuro.addListener({
                controlador = futuro.get().apply {
                    addListener(object : Player.Listener {
                        override fun onIsPlayingChanged(isPlaying: Boolean) {
                            if (isPlaying) { preparado = true; final.countDown() }
                        }
                        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                            fallo = error.stackTraceToString()
                            final.countDown()
                        }
                    })
                    setMediaItem(com.bookos.player.datos.cancionDeYouTube("jNQXAC9IVRw", "Me at the zoo", "jawed", "YouTube", 19000,
                        "https://i.ytimg.com/vi/jNQXAC9IVRw/hqdefault.jpg").aMediaItem())
                    prepare()
                    play()
                }
            }, principal)
        }
        final.await(45, TimeUnit.SECONDS)
        val tiempo = SystemClock.elapsedRealtime() - inicio
        Thread.sleep(1500)
        var posicion = 0L
        runOnMainSync { posicion = controlador?.currentPosition ?: 0; controlador?.pause(); controlador?.release() }
        finish(if (preparado && posicion > 0) -1 else 0, Bundle().apply {
            putString("stream", "Audio de YouTube preparado=$preparado en $tiempo ms; posición=$posicion ms; error=$fallo\n")
        })
    }

}
