@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.bookos.player.ui

import android.net.Uri
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import com.bookos.player.R
import com.bookos.player.vinculo.Videoclip
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.delay
import kotlin.math.abs
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.text.style.TextAlign
import androidx.media3.common.PlaybackException
import com.bookos.player.datos.Cancion

/**
 * googlevideo frena la petición de un archivo entero (598 KB en 20,5 s) pero no
 * las de 1 MB (382 ms): ExoPlayer cree leer seguido y por debajo van bloques.
 */
private class FuentePorBloques(private val origen: DataSource) : DataSource by origen {
    private var pedido: DataSpec? = null
    private var posicion = 0L
    private var fin = 0L

    override fun open(dataSpec: DataSpec): Long {
        // Sin tamaño en la URL no se sabe dónde acaba el último bloque.
        val total = dataSpec.uri.getQueryParameter("clen")?.toLongOrNull() ?: return origen.open(dataSpec)
        pedido = dataSpec
        posicion = dataSpec.position
        fin = if (dataSpec.length == C.LENGTH_UNSET.toLong()) total else posicion + dataSpec.length
        abrirBloque(dataSpec)
        return fin - dataSpec.position
    }

    private fun abrirBloque(spec: DataSpec) {
        origen.open(spec.buildUpon().setPosition(posicion).setLength(minOf(1024 * 1024L, fin - posicion)).build())
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val spec = pedido ?: return origen.read(buffer, offset, length)
        if (posicion >= fin) return C.RESULT_END_OF_INPUT
        var leidos = origen.read(buffer, offset, length)
        if (leidos == C.RESULT_END_OF_INPUT) {
            origen.close()
            abrirBloque(spec)
            leidos = origen.read(buffer, offset, length)
        }
        if (leidos > 0) posicion += leidos
        return leidos
    }

    override fun close() {
        pedido = null
        origen.close()
    }
}

/** El reproductor del videoclip, mudo y a remolque de la canción; [proporcion] se conoce al cargar el vídeo. */
class VideoSincronizado(val exo: ExoPlayer, val remoto: Boolean) {
    var proporcion by mutableFloatStateOf(16f / 9f)
    var fallo by mutableStateOf(false)
}

/**
 * Solo existe mientras se ve el vídeo: un segundo decodificador encendido sin
 * mirarlo gasta batería para nada. La pista de audio del vídeo se descarta en
 * la selección de pistas, así ni se decodifica ni pide el foco de audio.
 */
@Composable
fun rememberVideo(clip: Videoclip, reproduciendo: Boolean, tramos: List<Pair<Double, Double>>): VideoSincronizado {
    val contexto = LocalContext.current
    val rep = LocalInterfaz.current.reproductor
    val video = remember(clip) {
        val remoto = clip.uri.scheme != "file"
        val constructor = ExoPlayer.Builder(contexto)
        if (remoto) constructor.setMediaSourceFactory(
            DefaultMediaSourceFactory(DataSource.Factory { FuentePorBloques(DefaultHttpDataSource.Factory().createDataSource()) }),
        )
        val exo = constructor.build().apply {
            trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
            repeatMode = Player.REPEAT_MODE_OFF
            setMediaItem(MediaItem.fromUri(clip.uri))
            prepare()
        }
        VideoSincronizado(exo, remoto)
    }
    DisposableEffect(video) {
        val oyente = object : Player.Listener {
            override fun onVideoSizeChanged(tamano: VideoSize) {
                if (tamano.width > 0 && tamano.height > 0) {
                    video.proporcion = tamano.width * tamano.pixelWidthHeightRatio / tamano.height
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.w("BookOS.Video", "Videoclip ilegible: ${clip.uri.lastPathSegment}", error)
                video.fallo = true
            }
        }
        video.exo.addListener(oyente)
        onDispose { video.exo.removeListener(oyente) }
    }
    val sonando by rememberUpdatedState(reproduciendo)
    val alineado by rememberUpdatedState(clip.copy(tramos = tramos))
    val ciclo = LocalLifecycleOwner.current.lifecycle
    // Se libera aquí y no en un DisposableEffect: al salir de la composición
    // Compose suelta los efectos antes de que esta corrutina cancelada llegue a
    // su finally, y la pausa iba a un reproductor ya liberado.
    LaunchedEffect(video) {
        try {
            ciclo.repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    while (true) {
                        val exo = video.exo
                        val objetivo = alineado.tiempoVideoMs(rep.posicionMs)
                        val duracion = exo.duration
                        val acabado = duracion != C.TIME_UNSET && objetivo >= duracion
                        // Mismo margen que escritorio (0,35 s): buscar a cada pequeño
                        // desvío hace que el vídeo dé saltitos al decodificar.
                        if (!acabado && abs(exo.currentPosition - objetivo) > 350) exo.seekTo(objetivo)
                        exo.playWhenReady = sonando && !acabado
                        delay(if (sonando) 250 else 500)
                    }
                } finally {
                    video.exo.pause()
                }
            }
        } finally {
            video.exo.release()
        }
    }
    return video
}

/** Superficie del vídeo; se puede componer en otro sitio (pantalla completa) sin recargarlo. */
@Composable
fun SuperficieVideo(video: VideoSincronizado, modifier: Modifier = Modifier) {
    key(video) {
        AndroidView(
            factory = { TextureView(it).also(video.exo::setVideoTextureView) },
            modifier = modifier.aspectRatio(video.proporcion),
            // clearVideoTextureView solo suelta si esta vista sigue siendo la del
            // reproductor: al cerrar la pantalla completa, la del panel ya lo tomó.
            onRelease = video.exo::clearVideoTextureView,
        )
    }
}

/** Pantalla completa sobre negro, sin barras del sistema. Gira con el móvil. */
@Composable
fun VideoPantallaCompleta(video: VideoSincronizado, alCerrar: () -> Unit) {
    Dialog(alCerrar, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val ventana = (LocalView.current.parent as DialogWindowProvider).window
        val vista = LocalView.current
        LaunchedEffect(ventana) {
            WindowCompat.setDecorFitsSystemWindows(ventana, false)
            WindowInsetsControllerCompat(ventana, vista).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            SuperficieVideo(video)
            FilledTonalIconButton(
                onClick = alCerrar,
                modifier = Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(8.dp),
            ) { Icono(R.drawable.ic_close, stringResource(R.string.cerrar)) }
        }
    }
}

/**
 * Panel del reproductor: el vídeo con las esquinas de la carátula y el botón
 * de ampliar. Si el móvil no puede decodificarlo, la carátula y el motivo, que
 * un recuadro negro no explica nada.
 */
@Composable
fun PanelVideo(video: VideoSincronizado, c: Cancion, modifier: Modifier = Modifier, alAmpliar: () -> Unit) {
    if (video.fallo) {
        Column(modifier, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Caratula(c.albumId, c.id, Modifier.fillMaxWidth(0.6f).aspectRatio(1f), LADO_GRANDE, RoundedCornerShape(32.dp))
            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(if (video.remoto) R.string.videoclip_error_descarga else R.string.video_no_compatible),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        return
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        Box {
            SuperficieVideo(video, Modifier.clip(RoundedCornerShape(32.dp)).background(Color.Black))
            FilledTonalIconButton(
                onClick = alAmpliar,
                modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp),
            ) { Icono(R.drawable.ic_fullscreen, stringResource(R.string.pantalla_completa)) }
        }
    }
}
