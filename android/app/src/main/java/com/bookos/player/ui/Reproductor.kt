package com.bookos.player.ui

import com.bookos.player.reproduccion.enColaManual

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.bookos.player.app
import com.bookos.player.datos.Cancion
import com.bookos.player.reproduccion.ServicioReproduccion
import com.bookos.player.reproduccion.cancionRemota
import com.bookos.player.reproduccion.aMediaItem
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class EntradaCola(val indice: Int, val ruta: String, val manual: Boolean = false)

data class EstadoReproductor(
    val remotas: Map<String, Cancion> = emptyMap(),
    val error: String? = null,
    val ruta: String? = null,
    val reproduciendo: Boolean = false,
    val cargando: Boolean = false,
    val aleatorio: Boolean = false,
    val repetir: Int = Player.REPEAT_MODE_OFF,
    val duracionMs: Long = 0,
    val indice: Int = C.INDEX_UNSET,
    /** La cola en el orden en que va a sonar (con aleatorio, el barajado). */
    val cola: List<EntradaCola> = emptyList(),
)

/**
 * La interfaz habla con el servicio por un MediaController: así el servicio
 * arranca y pasa a primer plano cuando hace falta, y la notificación, los
 * auriculares y la pantalla de bloqueo ven exactamente lo mismo.
 */
class Reproductor(private val contexto: Context) {
    private var controlador: MediaController? = null
    private val _estado = MutableStateFlow(EstadoReproductor())
    val estado: StateFlow<EstadoReproductor> = _estado

    /** Órdenes que llegan antes de terminar la conexión (abrir un archivo al arrancar). */
    private val pendientes = ArrayList<(MediaController) -> Unit>()

    val posicionMs: Long get() = controlador?.currentPosition ?: 0

    fun conectar() {
        if (controlador != null) return
        val token = SessionToken(contexto, ComponentName(contexto, ServicioReproduccion::class.java))
        val futuro = MediaController.Builder(contexto, token).buildAsync()
        futuro.addListener({
            val c = runCatching { futuro.get() }.getOrNull() ?: return@addListener
            controlador = c
            c.addListener(oyente)
            refrescar(c, conCola = true)
            pendientes.forEach { it(c) }
            pendientes.clear()
        }, MoreExecutors.directExecutor())
    }

    fun desconectar() {
        controlador?.run {
            removeListener(oyente)
            release()
        }
        controlador = null
    }

    private fun con(accion: (MediaController) -> Unit) {
        controlador?.let(accion) ?: pendientes.add(accion)
    }

    private val oyente = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            // Reconstruir la cola recorre todos sus elementos: solo cuando cambia.
            val conCola = events.containsAny(
                Player.EVENT_TIMELINE_CHANGED,
                Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                Player.EVENT_MEDIA_ITEM_TRANSITION,
            )
            refrescar(player, conCola)
        }
    }

    private fun refrescar(p: Player, conCola: Boolean) {
        val anterior = _estado.value
        _estado.value = EstadoReproductor(
            remotas = if (conCola) (0 until p.mediaItemCount).mapNotNull { p.getMediaItemAt(it).cancionRemota() }
                .associateBy { it.ruta } else anterior.remotas,
            error = p.playerError?.let { contexto.getString(com.bookos.player.R.string.audio_no_disponible) },
            ruta = p.currentMediaItem?.mediaId,
            reproduciendo = p.isPlaying || (p.playWhenReady && p.playbackState == Player.STATE_BUFFERING),
            cargando = p.playbackState == Player.STATE_BUFFERING,
            aleatorio = p.shuffleModeEnabled,
            repetir = p.repeatMode,
            duracionMs = p.duration.takeIf { it != C.TIME_UNSET } ?: 0,
            indice = p.currentMediaItemIndex,
            cola = if (conCola) colaEnOrden(p) else anterior.cola,
        )
    }

    private fun colaEnOrden(p: Player): List<EntradaCola> {
        val linea = p.currentTimeline
        if (linea.isEmpty) return emptyList()
        val salida = ArrayList<EntradaCola>(linea.windowCount)
        var i = linea.getFirstWindowIndex(p.shuffleModeEnabled)
        while (i != C.INDEX_UNSET && salida.size < linea.windowCount) {
            val pista = p.getMediaItemAt(i)
            salida += EntradaCola(i, pista.mediaId, pista.enColaManual)
            i = linea.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, p.shuffleModeEnabled)
        }
        return salida
    }

    // ── Órdenes ─────────────────────────────────────────────────────────────
    fun reproducir(canciones: List<Cancion>, desde: Int = 0, aleatorio: Boolean = false) {
        if (canciones.isEmpty()) return
        contexto.app.estado.registrarRemotas(canciones)
        con { c ->
            // El servicio rehace el barajado con la primera canción en cabeza.
            // El aleatorio solo lo quita su botón: «Reproducir» y tocar una canción lo respetan.
            if (aleatorio) c.shuffleModeEnabled = true
            c.setMediaItems(canciones.map { it.aMediaItem() }, if (aleatorio) canciones.indices.random() else desde, 0)
            c.prepare()
            c.play()
        }
    }

    fun reproducirItem(item: MediaItem) = con { c ->
        c.setMediaItem(item)
        c.prepare()
        c.play()
    }

    fun alternar() = con { c ->
        if (c.isPlaying) c.pause()
        else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    fun siguiente() = con { it.seekToNext() }
    fun anterior() = con { it.seekToPrevious() }
    /** La canción anterior siempre, sin reiniciar la actual: lo que espera el gesto sobre la carátula. */
    fun cancionAnterior() = con { it.seekToPreviousMediaItem() }
    fun buscar(ms: Long) = con { it.seekTo(ms) }
    fun saltarA(indice: Int) = con { c ->
        c.seekTo(indice, 0)
        c.play()
    }
    fun alternarAleatorio() = con { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun cicloRepetir() = con { c ->
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    /**
     * «Reproducir a continuación» en orden de llegada: la segunda canción
     * elegida va detrás de la primera y no delante, como en escritorio.
     */
    private var finDeSiguientes = C.INDEX_UNSET
    private var siguientesDe: String? = null

    fun reproducirDespues(canciones: List<Cancion>) = con { c ->
        if (c.mediaItemCount == 0) {
            reproducir(canciones)
            return@con
        }
        val actual = c.currentMediaItem?.mediaId
        val base = c.currentMediaItemIndex + 1
        val destino = if (siguientesDe == actual && finDeSiguientes in base..c.mediaItemCount) finDeSiguientes else base
        c.addMediaItems(destino, canciones.map { it.aMediaItem() })
        siguientesDe = actual
        finDeSiguientes = destino + canciones.size
    }

    fun anadirACola(canciones: List<Cancion>) = con { c ->
        if (c.mediaItemCount == 0) reproducir(canciones)
        else c.addMediaItems(canciones.map { it.aMediaItem() })
    }

    fun quitarDeCola(indice: Int): (() -> Unit)? {
        val c = controlador ?: return null
        if (indice !in 0 until c.mediaItemCount || indice == c.currentMediaItemIndex) return null
        val item = c.getMediaItemAt(indice)
        c.removeMediaItem(indice)
        return { con { it.addMediaItem(indice.coerceIn((it.currentMediaItemIndex + 1).coerceAtLeast(0), it.mediaItemCount), item) } }
    }

    fun vaciarPendientes(): (() -> Unit)? {
        val c = controlador ?: return null
        val orden = colaEnOrden(c)
        val posicion = orden.indexOfFirst { it.indice == c.currentMediaItemIndex }
        val siguientes = if (posicion >= 0) orden.drop(posicion + 1) else orden
        if (siguientes.isEmpty()) return null
        val quitadas = siguientes.map { it.indice to c.getMediaItemAt(it.indice) }.sortedBy { it.first }
        quitadas.asReversed().forEach { c.removeMediaItem(it.first) }
        return { con { actual ->
            var minimo = (actual.currentMediaItemIndex + 1).coerceAtLeast(0)
            quitadas.forEach { (indice, item) ->
                val destino = indice.coerceIn(minimo, actual.mediaItemCount)
                actual.addMediaItem(destino, item)
                minimo = destino + 1
            }
        } }
    }
    fun mover(desde: Int, hasta: Int): (() -> Unit)? {
        val c = controlador ?: return null
        if (desde !in 0 until c.mediaItemCount || hasta !in 0 until c.mediaItemCount || desde == hasta || desde == c.currentMediaItemIndex || hasta == c.currentMediaItemIndex) return null
        if (c.shuffleModeEnabled) {
            val orden = colaEnOrden(c).map { it.indice }
            val antes = orden.indexOf(desde)
            // Para deshacer: el vecino junto al que estaba, del lado contrario al movimiento.
            val vecino = orden.getOrNull(if (orden.indexOf(hasta) > antes) antes + 1 else antes - 1) ?: return null
            moverEnBarajado(c, desde, hasta)
            return { con { moverEnBarajado(it, desde, vecino) } }
        }
        val item = c.getMediaItemAt(desde)
        c.moveMediaItem(desde, hasta)
        return { con { actual ->
            val pendientes = (actual.currentMediaItemIndex + 1).coerceAtLeast(0) until actual.mediaItemCount
            // La sesión puede reconstruir los metadatos; mediaId conserva la identidad de la canción.
            val posicion = hasta.takeIf { it in pendientes && actual.getMediaItemAt(it).mediaId == item.mediaId }
                ?: pendientes.firstOrNull { actual.getMediaItemAt(it).mediaId == item.mediaId }
            if (posicion != null) actual.moveMediaItem(posicion, desde.coerceIn(pendientes.first, pendientes.last))
        } }
    }
    private fun moverEnBarajado(c: MediaController, desde: Int, hasta: Int) {
        val args = Bundle().apply { putInt("desde", desde); putInt("hasta", hasta) }
        c.sendCustomCommand(SessionCommand(ServicioReproduccion.ORDEN_MOVER, Bundle.EMPTY), args)
    }

    fun vaciarCola() = con { it.clearMediaItems() }

    fun alternarFavoritaActual() = con {
        it.sendCustomCommand(SessionCommand(ServicioReproduccion.ORDEN_FAVORITA, Bundle.EMPTY), Bundle.EMPTY)
    }
}
