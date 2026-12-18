package com.bookos.player.reproduccion

import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import java.io.IOException
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.DataSpec
import android.util.Log
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.session.CacheBitmapLoader
import com.bookos.player.datos.miniaturaGrande
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.bookos.player.MainActivity
import com.bookos.player.R
import com.bookos.player.app
import com.bookos.player.discord.ActividadDiscord
import com.bookos.player.datos.cancionDeYouTube
import com.bookos.player.datos.Cancion
import com.bookos.player.datos.ColaGuardada
import com.bookos.player.datos.EstadoBiblioteca
import com.bookos.player.datos.FinCola
import com.bookos.player.datos.ModoGanancia
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import kotlin.math.pow

private const val EN_COLA_MANUAL = "com.bookos.player.cola_manual"

internal val MediaItem.enColaManual: Boolean
    get() = mediaMetadata.extras?.getBoolean(EN_COLA_MANUAL) == true

private fun MediaItem.marcarColaManual(): MediaItem {
    val extras = Bundle(mediaMetadata.extras ?: Bundle()).apply { putBoolean(EN_COLA_MANUAL, true) }
    return buildUpon().setMediaMetadata(mediaMetadata.buildUpon().setExtras(extras).build()).build()
}

/** MediaItem de una canción. mediaId es la ruta: es la clave que entiende todo lo demás. */
fun Cancion.aMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(ruta)
    .setUri(uri)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(titulo)
            .setArtist(artista.ifBlank { null })
            .setAlbumTitle(album.ifBlank { null })
            .setAlbumArtist(artistaAlbum.ifBlank { null })
            .setTrackNumber(numeroPista % 1000)
            .setDurationMs(duracionMs)
            // La URI de la pista: el cargador de abajo sabe sacar de ahí la carátula.
            .setArtworkUri(miniaturaRemota?.let(Uri::parse) ?: uri)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .build(),
    )
    .build()

fun MediaItem.cancionRemota(): Cancion? {
    if (!mediaId.startsWith("bookos-youtube://")) return null
    val m = mediaMetadata
    return cancionDeYouTube(
        mediaId.substringAfter("://"), m.title?.toString().orEmpty(), m.artist?.toString().orEmpty(),
        m.albumTitle?.toString().orEmpty(), m.durationMs ?: 0, m.artworkUri?.toString(),
    )
}

@OptIn(UnstableApi::class)
class ServicioReproduccion : MediaSessionService() {
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val principal = Handler(Looper.getMainLooper())
    private lateinit var exo: ExoPlayer
    private lateinit var sesion: MediaSession

    private fun fuentes() = DefaultMediaSourceFactory(
        // Los archivos van directos; solo lo que llega por red pasa por la caché.
        ResolvingDataSource.Factory(DefaultDataSource.Factory(this, app.cacheAudio.fuente()), app.audioYouTube),
    )

    /** Volumen de ReplayGain; el fundido y el temporizador lo multiplican. */
    private var volumenBase = 1f
    private var factorFundido = 1f
    private var factorTemporizador = 1f
    /** Sube de 0 a 1 en la canción que entra durante el fundido cruzado. */
    private var factorCruce = 1f

    override fun onCreate() {
        super.onCreate()
        val app = app
        exo = ExoPlayer.Builder(this)
            .setMediaSourceFactory(fuentes())
            .setAudioAttributes(ATRIBUTOS, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            // El mismo límite sirve para archivos y red sin retener minutos de audio.
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(10_000, 20_000, 1_000, 2_000)
                    .build(),
            )
            .build()
        exo.addListener(oyente)

        val abrir = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_ABRIR_REPRODUCTOR, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        sesion = MediaSession.Builder(this, ReproductorConFundido(exo))
            .setSessionActivity(abrir)
            .setBitmapLoader(CacheBitmapLoader(CargadorCaratulas()))
            .setCallback(Llamadas())
            .build()
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(R.drawable.ic_monochrome) },
        )
        actualizarBotones()

        ambito.launch {
            app.estado.ajustes.collect {
                aplicarVolumen()
                if (it.fundidoCruzadoSeg == 0 && (entrante != null || saliente != null)) terminarCruce()
                else vigilarCruce()
            }
        }
        ambito.launch { app.biblioteca.flujo.filterIsInstance<EstadoBiblioteca.Lista>().collect(::refrescarCola) }
        ambito.launch { app.estado.favoritos.collect { actualizarBotones() } }
        ambito.launch { app.temporizador.modo.collect(::programarTemporizador) }
        ambito.launch { restaurarCola() }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = sesion

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Cerrar la app desde recientes con la música parada termina el
        // servicio; sonando, sigue como cualquier reproductor.
        if (!exo.playWhenReady || exo.mediaItemCount == 0) {
            pauseAllPlayersAndStopSelf()
        }
    }

    override fun onDestroy() {
        app.discord.reproduccion(null)
        guardarCola()
        cerrarEscucha()
        app.estadisticas.guardar()
        app.estado.guardarAhora()
        app.temporizador.cancelar()
        principal.removeCallbacksAndMessages(null)
        entrante?.release()
        saliente?.release()
        ambito.cancel()
        sesion.release()
        exo.release()
        super.onDestroy()
    }

    // ── Cola ──────────────────────────────────────────────────────────────
    private var colaRestaurada = false

    private suspend fun restaurarCola() {
        val app = app
        val guardada = app.estado.cola
        val biblioteca = if (guardada.rutas.any { !it.startsWith("bookos-youtube://") })
            (app.biblioteca.flujo.first { it !is EstadoBiblioteca.Cargando } as? EstadoBiblioteca.Lista) else null
        if (exo.mediaItemCount > 0) {
            colaRestaurada = true
            return
        }
        val disponibles = biblioteca?.porRuta.orEmpty() + app.estado.remotas.value + guardada.remotas.associateBy { it.ruta }
        val indices = guardada.rutas.indices.filter { guardada.rutas[it] in disponibles }
        val items = indices.map { i ->
            val item = disponibles.getValue(guardada.rutas[i]).aMediaItem()
            if (i in guardada.manuales) item.marcarColaManual() else item
        }
        if (items.isEmpty()) {
            colaRestaurada = true
            return
        }
        exo.shuffleModeEnabled = guardada.aleatorio
        exo.repeatMode = guardada.repetir
        exo.setMediaItems(items, indices.indexOf(guardada.indice).coerceAtLeast(0), guardada.posicionMs)
        barajarDesdeActual()
        exo.prepare()
        colaRestaurada = true
        if (app.estado.ajustes.value.reproducirAlAbrir) exo.play()
    }

    private fun guardarCola() {
        if (!::exo.isInitialized || (!colaRestaurada && exo.mediaItemCount == 0)) return
        app.estado.guardarCola(
            ColaGuardada(
                rutas = (0 until exo.mediaItemCount).map { exo.getMediaItemAt(it).mediaId },
                remotas = (0 until exo.mediaItemCount).mapNotNull { exo.getMediaItemAt(it).cancionRemota() },
                indice = exo.currentMediaItemIndex,
                posicionMs = exo.currentPosition,
                aleatorio = exo.shuffleModeEnabled,
                repetir = exo.repeatMode,
                manuales = (0 until exo.mediaItemCount).filterTo(mutableSetOf()) { exo.getMediaItemAt(it).enColaManual },
            ),
        )
    }

    /** «Al terminar la cola: seguir con canciones al azar» — 20 que no estuvieran ya. */
    private fun seguirAlAzar(): Boolean {
        val biblioteca = app.biblioteca.flujo.value as? EstadoBiblioteca.Lista ?: return false
        val enCola = (0 until exo.mediaItemCount).mapTo(HashSet()) { exo.getMediaItemAt(it).mediaId }
        val nuevas = biblioteca.canciones.filter { it.ruta !in enCola }.shuffled().take(20)
        if (nuevas.isEmpty()) return false
        val desde = exo.mediaItemCount
        exo.addMediaItems(nuevas.map { it.aMediaItem() })
        exo.seekTo(desde, 0)
        exo.play()
        return true
    }

    // ── Volumen: ReplayGain × fundido × temporizador ────────────────────────
    private fun aplicarVolumen() {
        val ajustes = app.estado.ajustes.value
        val info = app.infoPista.value
        val ganancia = when (ajustes.ganancia) {
            ModoGanancia.NO -> null
            ModoGanancia.PISTA -> info.gananciaPistaDb ?: info.gananciaAlbumDb
            ModoGanancia.ALBUM -> info.gananciaAlbumDb ?: info.gananciaPistaDb
        }
        // El reproductor solo atenúa (volumen ≤ 1): una ganancia positiva o una
        // preamplificación por encima de 0 dB se quedan en el nivel original.
        volumenBase = if (ganancia == null) 1f
        else 10f.pow((ganancia + ajustes.preampDb) / 20f).coerceIn(0f, 1f)
        exo.volume = volumenBase * factorFundido * factorTemporizador * factorCruce
    }

    /**
     * Etiquetas editadas en la app (o un cambio en MediaStore): la cola se
     * queda con los datos viejos hasta que se rehaga. Se sustituyen solo los
     * elementos que cambian; con la misma URI ExoPlayer no corta la canción.
     */
    private fun refrescarCola(biblioteca: EstadoBiblioteca.Lista) {
        for (i in 0 until exo.mediaItemCount) {
            val item = exo.getMediaItemAt(i)
            val c = biblioteca.porRuta[item.mediaId] ?: continue
            val m = item.mediaMetadata
            if (m.title?.toString() != c.titulo || m.artist?.toString().orEmpty() != c.artista ||
                m.albumTitle?.toString().orEmpty() != c.album || m.albumArtist?.toString().orEmpty() != c.artistaAlbum
            ) exo.replaceMediaItem(i, c.aMediaItem())
        }
    }

    // ── Fundido cruzado ──────────────────────────────────────────────────────
    // La saliente conserva su decodificador hasta completar la mezcla; la
    // sesión pasa a la entrante cuando ya reproduce, sin reiniciar ninguna.
    private var entrante: ExoPlayer? = null
    private var saliente: ExoPlayer? = null
    private var volumenSaliente = 1f
    private var indiceTrasCruce = C.INDEX_UNSET

    /** La pista cuya siguiente no abrió: sin esto se reintentaría en bucle. */
    private var cruceFallido: String? = null

    private val comprobarCruce = object : Runnable {
        override fun run() {
            principal.removeCallbacks(this)
            if (!exo.isPlaying || saliente != null) return
            val segundos = app.estado.ajustes.value.fundidoCruzadoSeg
            if (segundos == 0) return
            val duracion = exo.duration
            // Con canciones de menos del triple del fundido se solaparía media canción.
            if (duracion == C.TIME_UNSET || duracion < segundos * 3_000L || !exo.hasNextMediaItem() ||
                exo.repeatMode == Player.REPEAT_MODE_ONE || exo.pauseAtEndOfMediaItems ||
                exo.currentMediaItem?.mediaId == cruceFallido
            ) {
                principal.postDelayed(this, 1_000)
                return
            }
            val falta = duracion - exo.currentPosition - segundos * 1_000L
            val preparada = entrante
            val espera = when {
                falta > ANTELACION_CRUCE -> minOf(1_000L, falta - ANTELACION_CRUCE)
                // La entrante se abre con margen: pedirla a YouTube tarda entre
                // 2 y 6 s, y eso se comía el fundido o lo dejaba en un corte.
                preparada == null -> { prepararCruce(); 100L }
                falta > 0 -> minOf(1_000L, falta)
                else -> {
                    if (preparada.playbackState == Player.STATE_READY) preparada.play()
                    100L
                }
            }
            principal.postDelayed(this, espera.coerceAtLeast(20))
        }
    }

    private fun vigilarCruce() {
        principal.removeCallbacks(comprobarCruce)
        if (exo.isPlaying && app.estado.ajustes.value.fundidoCruzadoSeg > 0) comprobarCruce.run()
    }

    private fun prepararCruce() {
        val anterior = exo
        val siguiente = anterior.nextMediaItemIndex
        val nuevo = ExoPlayer.Builder(this)
            .setMediaSourceFactory(fuentes())
            .setAudioAttributes(ATRIBUTOS, false)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(10_000, 20_000, 1_000, 2_000).build())
            .build()
        entrante = nuevo
        nuevo.volume = 0f
        // Una intro muda dentro del fundido se oiría como un bajón de volumen.
        nuevo.skipSilenceEnabled = app.estado.ajustes.value.saltarSilencios
        nuevo.repeatMode = anterior.repeatMode
        nuevo.shuffleModeEnabled = anterior.shuffleModeEnabled
        nuevo.playbackParameters = anterior.playbackParameters
        nuevo.pauseAtEndOfMediaItems = anterior.pauseAtEndOfMediaItems
        nuevo.setMediaItems((0 until anterior.mediaItemCount).map(anterior::getMediaItemAt), siguiente, 0)
        if (anterior.shuffleModeEnabled) {
            val linea = anterior.currentTimeline
            val orden = ArrayList<Int>()
            var i = linea.getFirstWindowIndex(true)
            while (i != C.INDEX_UNSET) {
                orden += i
                i = linea.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true)
            }
            nuevo.setShuffleOrder(DefaultShuffleOrder(orden.toIntArray(), System.nanoTime()))
        }
        nuevo.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying || entrante !== nuevo) return
                nuevo.removeListener(this)
                entrante = null
                val fundido = app.estado.ajustes.value.fundidoCruzadoSeg * 1_000L
                val restante = (anterior.duration - anterior.currentPosition).coerceIn(1L, fundido.coerceAtLeast(1L))
                Log.i("BookOS.Cruce", "fundido de $restante ms sobre $fundido")
                cerrarEscucha()
                volumenSaliente = volumenBase
                anterior.removeListener(oyente)
                // La saliente conserva su decodificador y su posición. El foco
                // pasa a la entrante antes de publicar el nuevo Player a la sesión.
                anterior.setAudioAttributes(ATRIBUTOS, false)
                saliente = anterior
                exo = nuevo
                factorCruce = 0f
                indiceTrasCruce = siguiente
                nuevo.setAudioAttributes(ATRIBUTOS, true)
                nuevo.addListener(oyente)
                sesion.setPlayer(ReproductorConFundido(nuevo))
                oyente.onMediaItemTransition(nuevo.currentMediaItem, Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
                actualizarDiscord()
                animarCruce(restante)
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                if (entrante === nuevo) {
                    entrante = null
                    cruceFallido = anterior.currentMediaItem?.mediaId
                    nuevo.release()
                    // La cola principal seguirá por su camino normal y mostrará
                    // el error de la pista si tampoco puede abrirla al llegar a ella.
                }
            }
        })
        nuevo.prepare()
    }

    private fun animarCruce(duracionMs: Long) {
        val inicio = SystemClock.uptimeMillis()
        principal.post(object : Runnable {
            override fun run() {
                val s = saliente ?: return
                val t = ((SystemClock.uptimeMillis() - inicio) / duracionMs.toFloat()).coerceIn(0f, 1f)
                // Igual potencia: con rampas lineales el volumen total bajaba a
                // la mitad justo en el centro del fundido.
                // Cuarto de seno y coseno: la potencia se mantiene igual y, a
                // diferencia de la raíz cuadrada, la que entra no arranca de golpe.
                val angulo = t * (Math.PI / 2).toFloat()
                factorCruce = kotlin.math.sin(angulo)
                s.volume = volumenSaliente * factorTemporizador * kotlin.math.cos(angulo)
                aplicarVolumen()
                if (t < 1f) principal.postDelayed(this, 50) else terminarCruce()
            }
        })
    }

    private fun reiniciarPreparacion() {
        if (entrante == null) return
        entrante?.release()
        entrante = null
        vigilarCruce()
    }

    private fun terminarCruce() {
        entrante?.release()
        entrante = null
        saliente?.release()
        saliente = null
        indiceTrasCruce = C.INDEX_UNSET
        factorCruce = 1f
        aplicarVolumen()
        // Mientras había fundido no se vigilaba: toca empezar con la canción nueva.
        vigilarCruce()
    }

    /**
     * Fundido de 200 ms al pausar y reanudar, como en escritorio. Se hace en
     * un ForwardingPlayer para que también lo tengan la notificación, los
     * auriculares y la pantalla de bloqueo, que llegan por la sesión.
     */
    private inner class ReproductorConFundido(jugador: Player) : ForwardingPlayer(jugador) {
        override fun play() {
            if (!app.estado.ajustes.value.fundidoPausa || exo.isPlaying) {
                cancelarFundido(); super.play(); return
            }
            factorFundido = 0f
            aplicarVolumen()
            super.play()
            fundir(desde = 0f, hasta = 1f) {}
        }

        override fun setMediaItems(mediaItems: MutableList<MediaItem>) {
            super.setMediaItems(mediaItems)
            barajarDesdeActual()
        }

        override fun addMediaItems(index: Int, mediaItems: MutableList<MediaItem>) {
            val antes = exo.mediaItemCount
            super.addMediaItems(index, mediaItems.mapTo(mutableListOf()) { it.marcarColaManual() })
            colocarEnBarajado(index, mediaItems.size, alFinal = index >= antes)
        }

        override fun addMediaItem(index: Int, mediaItem: MediaItem) = addMediaItems(index, mutableListOf(mediaItem))

        override fun addMediaItem(mediaItem: MediaItem) = addMediaItems(mutableListOf(mediaItem))

        override fun addMediaItems(mediaItems: MutableList<MediaItem>) {
            val antes = exo.mediaItemCount
            super.addMediaItems(mediaItems.mapTo(mutableListOf()) { it.marcarColaManual() })
            colocarEnBarajado(antes, mediaItems.size, alFinal = true)
        }

        override fun setMediaItems(mediaItems: MutableList<MediaItem>, resetPosition: Boolean) {
            super.setMediaItems(mediaItems, resetPosition)
            barajarDesdeActual()
        }

        override fun setMediaItems(mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long) {
            super.setMediaItems(mediaItems, startIndex, startPositionMs)
            barajarDesdeActual()
        }

        override fun pause() {
            // La que se iba no tiene sentido reanudarla luego: se corta ya.
            terminarCruce()
            if (!app.estado.ajustes.value.fundidoPausa || !exo.isPlaying) {
                cancelarFundido(); super.pause(); return
            }
            fundir(desde = factorFundido, hasta = 0f) {
                super.pause()
                factorFundido = 1f
                aplicarVolumen()
            }
        }
    }

    /**
     * El barajado de ExoPlayer es una permutación cualquiera: al tocar una
     * canción con aleatorio activo, las que caían antes que ella en la
     * permutación no sonaban nunca. Se rehace con la actual en cabeza.
     */
    private fun barajarDesdeActual() {
        val n = exo.mediaItemCount
        if (!exo.shuffleModeEnabled || n < 2) return
        val actual = exo.currentMediaItemIndex.coerceIn(0, n - 1)
        // Las peticiones del usuario conservan su orden. El barajado solo
        // decide qué pista de la lista original suena después de ellas.
        val (manuales, resto) = (0 until n).filter { it != actual }
            .partition { exo.getMediaItemAt(it).enColaManual }
        val orden = listOf(actual) + manuales.filter { it > actual } + resto.shuffled() + manuales.filter { it < actual }
        exo.setShuffleOrder(DefaultShuffleOrder(orden.toIntArray(), System.nanoTime()))
    }

    /**
     * ExoPlayer mete cada elemento añadido en un punto al azar del barajado, y
     * con aleatorio activo «reproducir a continuación» acababa en cualquier
     * puesto de la cola (lo vi en el Redmi: séptimo). Lo insertado en medio va
     * justo detrás de su vecino anterior en el orden real, que es la actual o
     * la última «a continuación»; lo añadido al final, al final del barajado.
     */
    private fun colocarEnBarajado(desde: Int, cuantos: Int, alFinal: Boolean) {
        if (!exo.shuffleModeEnabled || cuantos == 0) return
        val nuevos = (desde until desde + cuantos).toList()
        val orden = ordenBarajado().apply { removeAll(nuevos.toSet()) }
        val tras = if (alFinal) orden.size else orden.indexOf(desde - 1) + 1
        orden.addAll(tras, nuevos)
        exo.setShuffleOrder(DefaultShuffleOrder(orden.toIntArray(), System.nanoTime()))
    }

    private fun ordenBarajado(): MutableList<Int> {
        val linea = exo.currentTimeline
        val orden = ArrayList<Int>()
        var i = linea.getFirstWindowIndex(true)
        while (i != C.INDEX_UNSET) {
            orden += i
            i = linea.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true)
        }
        return orden
    }

    /** Con aleatorio se reordena el barajado: la lista original no se toca. */
    private fun moverEnBarajado(desde: Int, hasta: Int) {
        val orden = ordenBarajado()
        val destino = orden.indexOf(hasta)
        if (destino < 0 || !orden.remove(desde)) return
        orden.add(destino, desde)
        exo.setShuffleOrder(DefaultShuffleOrder(orden.toIntArray(), System.nanoTime()))
        reiniciarPreparacion()
    }

    private var pasoFundido: Runnable? = null

    private fun cancelarFundido() {
        pasoFundido?.let(principal::removeCallbacks)
        pasoFundido = null
        factorFundido = 1f
        aplicarVolumen()
    }

    private fun fundir(desde: Float, hasta: Float, alTerminar: () -> Unit) {
        pasoFundido?.let(principal::removeCallbacks)
        val inicio = SystemClock.uptimeMillis()
        val paso = object : Runnable {
            override fun run() {
                val t = ((SystemClock.uptimeMillis() - inicio) / DURACION_FUNDIDO.toFloat()).coerceAtMost(1f)
                factorFundido = desde + (hasta - desde) * t
                aplicarVolumen()
                if (t < 1f) principal.postDelayed(this, 16) else { pasoFundido = null; alTerminar() }
            }
        }
        pasoFundido = paso
        paso.run()
    }

    // ── Temporizador ─────────────────────────────────────────────────────────
    private val pasoTemporizador = object : Runnable {
        override fun run() {
            val modo = app.temporizador.modo.value as? ModoTemporizador.Minutos ?: return
            val restante = modo.finMs - System.currentTimeMillis()
            if (restante <= 0) {
                exo.pause()
                factorTemporizador = 1f
                aplicarVolumen()
                app.temporizador.cancelar()
                return
            }
            // El último medio minuto baja el volumen poco a poco: un corte en
            // seco despierta justo a quien se estaba durmiendo.
            factorTemporizador = (restante / FUNDIDO_TEMPORIZADOR.toFloat()).coerceIn(0f, 1f)
            aplicarVolumen()
            if (restante > FUNDIDO_TEMPORIZADOR) {
                app.temporizador.notificar()
                // Fuera del fundido basta con despertar al minuto (la etiqueta
                // cuenta minutos) o justo cuando empieza el fundido.
                principal.postDelayed(this, minOf(60_000L, restante - FUNDIDO_TEMPORIZADOR + 10))
            } else {
                principal.postDelayed(this, 250)
            }
        }
    }

    private fun programarTemporizador(modo: ModoTemporizador) {
        principal.removeCallbacks(pasoTemporizador)
        exo.pauseAtEndOfMediaItems = modo == ModoTemporizador.FinPista
        factorTemporizador = 1f
        aplicarVolumen()
        if (modo is ModoTemporizador.Minutos) pasoTemporizador.run()
    }

    // ── Estadísticas ─────────────────────────────────────────────────────────
    // La escucha en curso: se cuenta como reproducción al pasar el umbral, una
    // sola vez por arranque de la pista.
    private var escuchaRuta: String? = null
    private var escuchaSegundos = 0
    private var escuchaContada = false
    private var ultimaPosicion = 0L
    private var ultimoReloj = 0L
    private var msPendientes = 0L
    private var ultimoGuardadoEstadisticas = 0L

    private fun empezarEscucha() {
        escuchaRuta = exo.currentMediaItem?.mediaId
        escuchaSegundos = 0
        escuchaContada = false
        msPendientes = 0
        ultimaPosicion = exo.currentPosition
        ultimoReloj = SystemClock.elapsedRealtime()
    }

    /**
     * Cada 5 s mientras suena (y al pausar o cambiar de pista). Solo cuenta el
     * avance normal: un salto con la barra da un delta negativo o mayor que el
     * tiempo transcurrido y se descarta.
     */
    private fun medirEscucha() {
        val ruta = escuchaRuta ?: return
        val posicion = exo.currentPosition
        val reloj = SystemClock.elapsedRealtime()
        val avance = posicion - ultimaPosicion
        val transcurrido = (reloj - ultimoReloj) * exo.playbackParameters.speed
        ultimaPosicion = posicion
        ultimoReloj = reloj
        if (avance <= 0 || avance > transcurrido + 750) return
        msPendientes += avance
        val enteros = (msPendientes / 1000).toInt()
        if (enteros == 0) return
        msPendientes -= enteros * 1000L
        escuchaSegundos += enteros
        val app = app
        app.estadisticas.sumar(ruta, enteros)
        // 30 s, o la mitad si la canción es más corta: el criterio de Spotify.
        val duracion = exo.duration.takeIf { it != C.TIME_UNSET } ?: 60_000
        if (!escuchaContada && escuchaSegundos >= minOf(30L, duracion / 2000)) {
            escuchaContada = true
            ((app.biblioteca.flujo.value as? EstadoBiblioteca.Lista)?.porRuta?.get(ruta)
                ?: app.estado.remotas.value[ruta])?.let(app.estadisticas::contar)
        }
        // Un guardado por minuto como mucho mientras suena.
        if (reloj - ultimoGuardadoEstadisticas > 60_000) {
            ultimoGuardadoEstadisticas = reloj
            app.estadisticas.guardar()
            guardarCola()
        }
    }

    private fun cerrarEscucha() {
        if (::exo.isInitialized) medirEscucha()
    }

    private val tic = object : Runnable {
        override fun run() {
            medirEscucha()
            principal.postDelayed(this, 5_000)
        }
    }

    // ── Eventos del reproductor ─────────────────────────────────────────────
    private fun actualizarDiscord() {
        val metadata = exo.mediaMetadata
        if (!exo.isPlaying) {
            // Buffering is transient; a real pause/stop removes the card.
            if (!exo.playWhenReady || exo.playbackState != Player.STATE_BUFFERING) app.discord.reproduccion(null)
            return
        }
        app.discord.reproduccion(ActividadDiscord.de(
            metadata.title?.toString(), metadata.artist?.toString(), metadata.albumTitle?.toString(),
            metadata.artworkUri?.toString(), System.currentTimeMillis(), exo.currentPosition,
            exo.duration, exo.playbackParameters.speed,
        ))
    }

    private val oyente = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (entrante != null) terminarCruce()
            // Un salto a mano en pleno fundido: la que se iba sobra.
            if (saliente != null && exo.currentMediaItemIndex != indiceTrasCruce) terminarCruce()
            cerrarEscucha()
            app.infoPista.value = InfoPista(ruta = mediaItem?.mediaId)
            aplicarVolumen()
            empezarEscucha()
            mediaItem?.cancionRemota()?.let { app.estado.registrarRemotas(listOf(it)) }
            mediaItem?.mediaId?.let(app.estado::registrarReproduccion)
            actualizarBotones()
            guardarCola()
        }

        override fun onPositionDiscontinuity(viejo: Player.PositionInfo, nuevo: Player.PositionInfo, reason: Int) {
            when (reason) {
                // «Repetir una»: sin esto, la misma canción en bucle contaba una sola vez.
                Player.DISCONTINUITY_REASON_AUTO_TRANSITION -> if (viejo.mediaItemIndex == nuevo.mediaItemIndex) {
                    cerrarEscucha()
                    empezarEscucha()
                    exo.currentMediaItem?.mediaId?.let(app.estado::registrarReproduccion)
                }
                Player.DISCONTINUITY_REASON_SEEK -> {
                    if (entrante != null || saliente != null) terminarCruce()
                    ultimaPosicion = exo.currentPosition
                    ultimoReloj = SystemClock.elapsedRealtime()
                }
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            val ruta = exo.currentMediaItem?.mediaId ?: return
            val formato = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
                ?.let { grupo -> (0 until grupo.length).firstOrNull(grupo::isTrackSelected)?.let(grupo::getTrackFormat) }
                ?: return
            app.infoPista.value = EtiquetasAudio.info(ruta, formato)
            aplicarVolumen()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            vigilarCruce()
            principal.removeCallbacks(tic)
            if (isPlaying) {
                ultimaPosicion = exo.currentPosition
                ultimoReloj = SystemClock.elapsedRealtime()
                principal.postDelayed(tic, 5_000)
            } else {
                medirEscucha()
                app.estadisticas.guardar()
                guardarCola()
            }
        }

        override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
            // La pérdida transitoria de foco conserva playWhenReady para reanudar tras la llamada.
            if (playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE && (saliente != null || entrante != null)) terminarCruce()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady && (saliente != null || entrante != null)) terminarCruce()
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM &&
                app.temporizador.modo.value == ModoTemporizador.FinPista
            ) {
                app.temporizador.cancelar()
            }
        }

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            terminarCruce()
            saltarFallida()
        }

        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_PLAY_WHEN_READY_CHANGED,
                    Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_MEDIA_METADATA_CHANGED, Player.EVENT_POSITION_DISCONTINUITY,
                    Player.EVENT_PLAYBACK_PARAMETERS_CHANGED)) actualizarDiscord()
            vigilanteSilencios.run()
            precargarSiguiente()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                reintentada = null
                fallosSeguidos = 0
            }
            if (playbackState != Player.STATE_ENDED) return
            if (app.estado.ajustes.value.finCola == FinCola.ALEATORIO && seguirAlAzar()) return
            // Parar: se vuelve al principio de la cola, en pausa, como en escritorio.
            if (exo.mediaItemCount > 0) {
                exo.seekTo(0, 0)
                exo.pause()
            }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            barajarDesdeActual()
            reiniciarPreparacion()
            actualizarBotones()
            guardarCola()
        }
        override fun onRepeatModeChanged(repeatMode: Int) {
            reiniciarPreparacion()
            guardarCola()
        }
        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                reiniciarPreparacion()
                guardarCola()
            }
        }
    }

    /**
     * ExoPlayer salta silencios en cualquier punto, así que solo se enciende
     * cerca de los bordes: las pausas de mitad de canción se respetan.
     */
    private val vigilanteSilencios = object : Runnable {
        override fun run() {
            principal.removeCallbacks(this)
            val posicion = exo.currentPosition
            val duracion = exo.duration
            // Con fundido cruzado el silencio del final lo tapa la que entra, y
            // saltarlo adelantaba la posición y acortaba el fundido en 2 s.
            val enBorde = posicion < BORDE_SILENCIO || app.estado.ajustes.value.fundidoCruzadoSeg == 0 &&
                duracion != C.TIME_UNSET && duracion - posicion < BORDE_SILENCIO
            val saltar = enBorde && app.estado.ajustes.value.saltarSilencios
            if (exo.skipSilenceEnabled != saltar) exo.skipSilenceEnabled = saltar
            if (exo.isPlaying) principal.postDelayed(this, 500)
        }
    }

    private var precargada: String? = null
    private var precarga: Job? = null
    @Volatile private var escritor: CacheWriter? = null

    /** La siguiente de YouTube se baja mientras suena esta: el cambio no espera a la red. */
    private fun precargarSiguiente() {
        val siguiente = exo.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET && exo.isPlaying }
            ?.let { exo.getMediaItemAt(it).mediaId }
            ?.takeIf { it.startsWith("bookos-youtube://") }
        if (siguiente == precargada) return
        precargada = siguiente
        precarga?.cancel()
        escritor?.cancel()
        if (siguiente == null) return
        precarga = ambito.launch(Dispatchers.IO) {
            // La que suena llena antes su búfer.
            delay(8_000)
            try {
                val pista = app.audioYouTube.resolveDataSpec(DataSpec(Uri.parse(siguiente)))
                if (pista.uri.scheme == "https") app.cacheAudio.precargar(pista) {
                    ensureActive()
                    escritor = it
                }
            } catch (e: IOException) {
                Log.w("BookOS.Precarga", "No se pudo adelantar $siguiente", e)
            }
        }
    }

    private var reintentada: String? = null
    private var fallosSeguidos = 0

    /**
     * Una pista que no abre no puede dejar la cola parada. A las de YouTube se
     * les da antes una URL nueva; el tope evita recorrer la cola entera sin red.
     */
    private fun saltarFallida() {
        val pista = exo.currentMediaItem ?: return
        if (pista.mediaId.startsWith("bookos-youtube://") && reintentada != pista.mediaId) {
            reintentada = pista.mediaId
            app.audioYouTube.olvidar(pista.mediaId.substringAfter("://"))
            exo.prepare()
            return
        }
        if (!exo.hasNextMediaItem() || ++fallosSeguidos > MAXIMO_FALLOS) return
        Toast.makeText(this, getString(R.string.cancion_saltada, pista.mediaMetadata.title), Toast.LENGTH_LONG).show()
        exo.seekToNextMediaItem()
        exo.prepare()
    }

    // ── Botones de la notificación y la pantalla de bloqueo ────────────────
    private fun actualizarBotones() {
        if (!::sesion.isInitialized) return
        val ruta = exo.currentMediaItem?.mediaId
        val favorita = ruta != null && app.estado.esFavorita(ruta)
        sesion.setMediaButtonPreferences(
            listOf(
                CommandButton.Builder(if (favorita) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
                    .setDisplayName(getString(if (favorita) R.string.quitar_me_gusta else R.string.me_gusta))
                    .setSessionCommand(SessionCommand(ORDEN_FAVORITA, Bundle.EMPTY))
                    .setEnabled(ruta != null)
                    .setSlots(CommandButton.SLOT_FORWARD_SECONDARY, CommandButton.SLOT_OVERFLOW)
                    .build(),
                CommandButton.Builder(if (exo.shuffleModeEnabled) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
                    .setDisplayName(getString(R.string.aleatorio))
                    .setSessionCommand(SessionCommand(ORDEN_ALEATORIO, Bundle.EMPTY))
                    .setSlots(CommandButton.SLOT_BACK_SECONDARY, CommandButton.SLOT_OVERFLOW)
                    .build(),
            ),
        )
    }

    private inner class Llamadas : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val ordenes = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(SessionCommand(ORDEN_FAVORITA, Bundle.EMPTY))
                .add(SessionCommand(ORDEN_ALEATORIO, Bundle.EMPTY))
                .add(SessionCommand(ORDEN_MOVER, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                .setAvailableSessionCommands(ordenes)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                ORDEN_FAVORITA -> exo.currentMediaItem?.mediaId?.let(app.estado::alternarFavorita)
                ORDEN_ALEATORIO -> exo.shuffleModeEnabled = !exo.shuffleModeEnabled
                ORDEN_MOVER -> moverEnBarajado(args.getInt("desde"), args.getInt("hasta"))
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        /**
         * La interfaz manda MediaItems con la ruta como id; las URIs no
         * siempre atraviesan la sesión, así que se reconstruyen aquí desde la
         * biblioteca.
         */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            val porRuta = (app.biblioteca.flujo.value as? EstadoBiblioteca.Lista)?.porRuta.orEmpty()
            return Futures.immediateFuture(
                mediaItems.mapNotNull { item ->
                    porRuta[item.mediaId]?.aMediaItem()
                        ?: app.estado.remotas.value[item.mediaId]?.aMediaItem()
                        ?: item.cancionRemota()?.aMediaItem()
                        ?: item.takeIf { it.localConfiguration != null }
                        // Un audio abierto desde otra app: el id es la propia URI.
                        ?: item.takeIf { it.mediaId.startsWith("content://") || it.mediaId.startsWith("file://") }
                            ?.let { MediaItem.fromUri(it.mediaId) }
                }.toMutableList(),
            )
        }

        /** Reanudar desde los controles del sistema tras reiniciar el teléfono (Android 13+). */
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val futuro = com.google.common.util.concurrent.SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            ambito.launch {
                val cola = app.estado.cola
                val biblioteca = if (cola.rutas.any { !it.startsWith("bookos-youtube://") })
                    (app.biblioteca.flujo.first { it !is EstadoBiblioteca.Cargando } as? EstadoBiblioteca.Lista) else null
                val disponibles = biblioteca?.porRuta.orEmpty() + cola.remotas.associateBy { it.ruta }
                val indices = cola.rutas.indices.filter { cola.rutas[it] in disponibles }
                val items = indices.map { i ->
                    val item = disponibles.getValue(cola.rutas[i]).aMediaItem()
                    if (i in cola.manuales) item.marcarColaManual() else item
                }
                futuro.set(
                    MediaSession.MediaItemsWithStartPosition(items, indices.indexOf(cola.indice).coerceAtLeast(0), cola.posicionMs),
                )
            }
            return futuro
        }
    }

    /**
     * Carátula para la notificación y la pantalla de bloqueo, sacada de la URI
     * de la pista con el mismo cargador que la interfaz (y su caché). El de
     * Media3 intentaría leer el audio como si fuera una imagen.
     */
    private inner class CargadorCaratulas : BitmapLoader {
        private val hilo = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())
        override fun supportsMimeType(mimeType: String) = true
        override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = hilo.submit<Bitmap> {
            android.graphics.BitmapFactory.decodeByteArray(data, 0, data.size) ?: error("Imagen ilegible")
        }
        override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> = hilo.submit<Bitmap> {
            val imagen = if (uri.scheme == "https") kotlinx.coroutines.runBlocking {
                // La URL de la pista suele ser la pequeña (120 px en YouTube
                // Music); maxresdefault no existe en todos los vídeos.
                val grande = miniaturaGrande(uri.toString())
                app.caratulas.cargar(grande, LADO_NOTIFICACION) ?: app.caratulas.cargar(uri.toString(), LADO_NOTIFICACION)
            } else app.caratulas.cargarSincrono(uri, LADO_NOTIFICACION)
            imagen ?: error("Sin carátula")
        }
    }

    companion object {
        const val ORDEN_FAVORITA = "bookos.favorita"
        const val ORDEN_ALEATORIO = "bookos.aleatorio"
        const val ORDEN_MOVER = "bookos.mover"
        private val ATRIBUTOS = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()
        private const val DURACION_FUNDIDO = 200L
        private const val MAXIMO_FALLOS = 5
        private const val BORDE_SILENCIO = 10_000L
        private const val ANTELACION_CRUCE = 12_000L
        private const val FUNDIDO_TEMPORIZADOR = 30_000L
        // La tarjeta en vivo y la pantalla de bloqueo la pintan a todo el ancho:
        // a 512 px se veía borrosa en 1080. El sistema la encoge si no cabe.
        private const val LADO_NOTIFICACION = 1080
    }
}
