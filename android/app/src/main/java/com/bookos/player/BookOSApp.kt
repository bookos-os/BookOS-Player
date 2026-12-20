package com.bookos.player

import android.app.Application
import com.bookos.player.actualizacion.Actualizador
import com.bookos.player.datos.Biblioteca
import com.bookos.player.datos.Caratulas
import com.bookos.player.datos.FotosArtistas
import com.bookos.player.datos.Estadisticas
import com.bookos.player.datos.Estado
import com.bookos.player.datos.Letras
import com.bookos.player.reproduccion.InfoPista
import com.bookos.player.reproduccion.Temporizador
import com.bookos.player.vinculo.Sincronizador
import com.bookos.player.vinculo.Vinculo
import com.bookos.player.youtube.AudioYouTube
import com.bookos.player.youtube.DescargasYouTube
import com.bookos.player.youtube.YouTubeMusic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Servicio e interfaz viven en el mismo proceso y comparten estos objetos sin
 * IPC: un segundo proceso para el servicio duplicaría el runtime (unos 20 MB)
 * en un teléfono que va justo de memoria.
 */
class BookOSApp : Application() {
    val ambito = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val estado by lazy { Estado(this, ambito) }
    val biblioteca by lazy { Biblioteca(this, ambito, estado) }
    val estadisticas by lazy { Estadisticas(this, ambito) }
    val caratulas by lazy { Caratulas(this) }
    val fotosArtistas by lazy { FotosArtistas(this) }
    val letras by lazy { Letras(this) }
    val temporizador by lazy { Temporizador(this) }
    val actualizador by lazy { Actualizador(this, ambito) }
    val vinculo by lazy { Vinculo(this) }
    val sincronizador by lazy { Sincronizador(this, ambito) }
    val youtube by lazy { YouTubeMusic(this) }
    val audioYouTube by lazy { AudioYouTube(this) }
    val cacheAudio by lazy { com.bookos.player.reproduccion.CacheAudio(this) }
    val descargasYouTube by lazy { DescargasYouTube(this, ambito) }

    /** Lo que el servicio sabe de la pista en curso y la interfaz no puede leer por la sesión. */
    val infoPista = MutableStateFlow(InfoPista())
    internal val discord by lazy { com.bookos.player.discord.PresenciaDiscord(this, vinculo) }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        caratulas.recortar(level)
    }
}

val android.content.Context.app: BookOSApp get() = applicationContext as BookOSApp
