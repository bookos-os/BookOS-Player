package com.bookos.player.reproduccion

import androidx.media3.common.Format
import androidx.media3.common.Metadata
import androidx.media3.common.MimeTypes
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.BinaryFrame
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import java.nio.charset.Charset

data class FormatoAudio(
    val codec: String,
    val muestreoHz: Int,
    val canales: Int,
    val bitrate: Int,
    val sinPerdida: Boolean,
)

data class InfoPista(
    val ruta: String? = null,
    val letraIncrustada: String? = null,
    val gananciaPistaDb: Float? = null,
    val gananciaAlbumDb: Float? = null,
    val formato: FormatoAudio? = null,
)

/** Lee de las etiquetas que ya extrajo Media3 lo que la sesión no transmite. */
@OptIn(UnstableApi::class)
object EtiquetasAudio {
    fun info(ruta: String, formato: Format): InfoPista {
        val entradas = formato.metadata?.let { m -> (0 until m.length()).map(m::get) }.orEmpty()
        return InfoPista(
            ruta = ruta,
            letraIncrustada = entradas.firstNotNullOfOrNull(::letra),
            gananciaPistaDb = entradas.firstNotNullOfOrNull { ganancia(it, "REPLAYGAIN_TRACK_GAIN") },
            gananciaAlbumDb = entradas.firstNotNullOfOrNull { ganancia(it, "REPLAYGAIN_ALBUM_GAIN") },
            formato = FormatoAudio(
                codec = formato.sampleMimeType?.let(::nombreCodec).orEmpty(),
                muestreoHz = formato.sampleRate.takeIf { it > 0 } ?: 0,
                canales = formato.channelCount.takeIf { it > 0 } ?: 0,
                bitrate = formato.bitrate.takeIf { it > 0 } ?: formato.averageBitrate.takeIf { it > 0 } ?: 0,
                sinPerdida = formato.sampleMimeType in SIN_PERDIDA,
            ),
        )
    }

    private val SIN_PERDIDA = setOf(MimeTypes.AUDIO_FLAC, MimeTypes.AUDIO_ALAC, MimeTypes.AUDIO_WAV, MimeTypes.AUDIO_RAW)

    private fun nombreCodec(mime: String) = when (mime) {
        MimeTypes.AUDIO_MPEG -> "MP3"
        MimeTypes.AUDIO_FLAC -> "FLAC"
        MimeTypes.AUDIO_AAC -> "AAC"
        MimeTypes.AUDIO_OPUS -> "Opus"
        MimeTypes.AUDIO_VORBIS -> "Vorbis"
        MimeTypes.AUDIO_ALAC -> "ALAC"
        MimeTypes.AUDIO_WAV, MimeTypes.AUDIO_RAW -> "PCM"
        else -> mime.substringAfter('/').uppercase()
    }

    private fun letra(e: Metadata.Entry): String? = when {
        e is VorbisComment && (e.key.equals("LYRICS", true) || e.key.equals("UNSYNCEDLYRICS", true)) -> e.value
        // MP4: Media3 ya lo convierte en un USLT de texto.
        e is TextInformationFrame && e.id == "USLT" -> e.values.firstOrNull()
        // ffmpeg (y con él yt-dlp) guarda la letra en un TXXX con descripción
        // «USLT» o «lyrics», no en un marco USLT de verdad.
        e is TextInformationFrame && e.id == "TXXX" &&
            e.description?.uppercase() in setOf("USLT", "LYRICS", "UNSYNCEDLYRICS") -> e.values.firstOrNull()
        e is BinaryFrame && e.id == "USLT" -> usltId3(e.data)
        else -> null
    }?.takeIf { it.isNotBlank() }

    /**
     * Media3 no decodifica USLT y lo deja en bruto: codificación (1 byte),
     * idioma (3), descriptor terminado en nulo y el texto.
     */
    internal fun usltId3(datos: ByteArray): String? {
        if (datos.size < 5) return null
        val (juego, nulo) = when (datos[0].toInt()) {
            1 -> Charsets.UTF_16 to 2
            2 -> Charsets.UTF_16BE to 2
            3 -> Charsets.UTF_8 to 1
            else -> Charset.forName("ISO-8859-1") to 1
        }
        var i = 4
        // Salta el descriptor: en UTF-16 el terminador son dos ceros alineados.
        while (i + nulo <= datos.size) {
            if ((0 until nulo).all { datos[i + it].toInt() == 0 }) break
            i += nulo
        }
        i += nulo
        if (i >= datos.size) return null
        return String(datos, i, datos.size - i, juego).trimEnd('\u0000')
    }

    private fun ganancia(e: Metadata.Entry, clave: String): Float? {
        val texto = when (e) {
            is VorbisComment -> e.value.takeIf { e.key.equals(clave, true) }
            is TextInformationFrame -> e.values.firstOrNull().takeIf { e.id == "TXXX" && e.description.equals(clave, true) }
            is InternalFrame -> e.text.takeIf { e.description.equals(clave, true) }
            else -> null
        } ?: return null
        // «-6.52 dB», con o sin unidad y con coma en algunos etiquetadores.
        return texto.replace(',', '.').trim().substringBefore(' ').toFloatOrNull()
    }
}
