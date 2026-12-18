package com.bookos.player.youtube

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.IOException
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

// Traducido de `ataques` y `alinear` de youtube.rs, con los mismos umbrales:
// el ordenador y el móvil tienen que sacar el mismo mapa de un videoclip.

private const val POR_SEGUNDO = 50
private const val HOLGURA = 5
private const val COSTE_SALTO = 0.5f

/**
 * Fuerza de los ataques (subidas de energía en escala logarítmica) a 50 Hz: es
 * lo que coincide entre la mezcla del disco y la del videoclip aunque cambien
 * el volumen o la ecualización.
 */
internal suspend fun ataques(contexto: Context, uri: Uri): FloatArray {
    val extractor = MediaExtractor()
    var decodificador: MediaCodec? = null
    try {
        extractor.setDataSource(contexto, uri, null)
        val pista = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")
        } ?: throw IOException("No hay audio que comparar")
        extractor.selectTrack(pista)
        var formato = extractor.getTrackFormat(pista)
        val codec = MediaCodec.createDecoderByType(formato.getString(MediaFormat.KEY_MIME)!!)
        decodificador = codec
        codec.configure(formato, null, null, 0)
        codec.start()

        var energia = FloatArray(POR_SEGUNDO * 300)
        var ventanas = 0
        var suma = 0.0
        var muestras = 0
        val info = MediaCodec.BufferInfo()
        var entradaAcabada = false
        while (true) {
            currentCoroutineContext().ensureActive()
            if (!entradaAcabada) {
                val i = codec.dequeueInputBuffer(5_000)
                if (i >= 0) {
                    val leidos = extractor.readSampleData(codec.getInputBuffer(i)!!, 0)
                    if (leidos < 0) {
                        codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        entradaAcabada = true
                    } else {
                        codec.queueInputBuffer(i, 0, leidos, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            val salida = codec.dequeueOutputBuffer(info, 5_000)
            if (salida == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) formato = codec.outputFormat
            if (salida < 0) continue
            // El formato de salida manda: con HE-AAC sale al doble de frecuencia.
            val real = codec.getOutputFormat(salida)
            val canales = real.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val porVentana = real.getInteger(MediaFormat.KEY_SAMPLE_RATE) / POR_SEGUNDO
            check(!real.containsKey(MediaFormat.KEY_PCM_ENCODING) || real.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_16BIT) {
                "El decodificador no entrega PCM de 16 bits"
            }
            val pcm = codec.getOutputBuffer(salida)!!.apply { position(info.offset); limit(info.offset + info.size) }
                .order(ByteOrder.nativeOrder()).asShortBuffer()
            while (pcm.remaining() >= canales) {
                var mono = 0f
                repeat(canales) { mono += pcm.get() }
                mono /= canales
                suma += mono * mono
                if (++muestras == porVentana) {
                    if (ventanas == energia.size) energia = energia.copyOf(ventanas * 2)
                    energia[ventanas++] = ln(sqrt(suma / muestras) + 1).toFloat()
                    suma = 0.0
                    muestras = 0
                }
            }
            codec.releaseOutputBuffer(salida, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
        }
        return FloatArray(max(ventanas - 1, 0)) { max(energia[it + 1] - energia[it], 0f) }
    } catch (e: IllegalStateException) {
        // MediaCodec falla así cuando el móvil no puede con el formato.
        throw IOException("No se pudo decodificar el audio para alinear", e)
    } finally {
        decodificador?.release()
        extractor.release()
    }
}

/**
 * Busca cada ventana de 10 s de la canción en todo el videoclip por correlación
 * normalizada y apunta un tramo cada vez que cambia el desfase. Devuelve
 * [segundo de la canción, desfase del vídeo desde ahí].
 */
internal suspend fun alinear(cancion: FloatArray, video: FloatArray): List<Pair<Double, Double>> = coroutineScope {
    val ventana = 10 * POR_SEGUNDO
    val paso = 5 * POR_SEGUNDO
    if (video.size < ventana) return@coroutineScope emptyList()
    val suma = DoubleArray(video.size + 1)
    val cuadrados = DoubleArray(video.size + 1)
    for (i in video.indices) {
        suma[i + 1] = suma[i] + video[i]
        cuadrados[i + 1] = cuadrados[i] + video[i].toDouble() * video[i]
    }
    val sobrante = max(video.size - cancion.size, 0).toDouble() / POR_SEGUNDO
    // El desfase solo crece (con 1 s de holgura) y como mucho lo que el vídeo
    // dura de más. Las correlaciones de cada ventana no dependen de las demás y
    // se calculan a la vez; elegir el tramo, que sí depende, va después.
    val menor = -POR_SEGUNDO
    val mayor = ((sobrante + 1) * POR_SEGUNDO).toInt()
    val inicios = (0 until max(cancion.size - ventana, 0) step paso).toList()
    val hilos = Runtime.getRuntime().availableProcessors()
    val correlaciones = arrayOfNulls<FloatArray>(inicios.size)
    (0 until hilos).map { hilo ->
        async(kotlinx.coroutines.Dispatchers.Default) {
            val centrado = FloatArray(ventana)
            for (n in hilo until inicios.size step hilos) {
                ensureActive()
                val inicio = inicios[n]
                var media = 0f
                for (i in 0 until ventana) media += cancion[inicio + i]
                media /= ventana
                var energia = 0f
                for (i in 0 until ventana) {
                    centrado[i] = cancion[inicio + i] - media
                    energia += centrado[i] * centrado[i]
                }
                val norma = sqrt(energia.toDouble())
                if (norma == 0.0) continue
                correlaciones[n] = FloatArray(mayor - menor + 1) { k ->
                    val posicion = inicio + menor + k
                    if (posicion < 0 || posicion > video.size - ventana) return@FloatArray -1f
                    var producto = 0f
                    for (i in 0 until ventana) producto += centrado[i] * video[posicion + i]
                    val s = suma[posicion + ventana] - suma[posicion]
                    val varianza = cuadrados[posicion + ventana] - cuadrados[posicion] - s * s / ventana
                    if (varianza > 0) (producto / (sqrt(varianza) * norma)).toFloat() else 0f
                }
            }
        }
    }.awaitAll()

    elegirTramos(inicios, correlaciones, menor)
}

/**
 * Elige a la vez el desfase de todas las ventanas: el que más correlación suma
 * pagando [COSTE_SALTO] cada vez que cambia. Quedarse con el mejor de cada una
 * saltaba entre pulsos vecinos (0,32, 0,78 y −0,58 s en un tema alineado) y el
 * vídeo daba tirones. Un corte de verdad gana de sobra en las ventanas
 * siguientes, donde el desfase viejo ya no correla.
 */
private fun elegirTramos(inicios: List<Int>, correlaciones: Array<FloatArray?>, menor: Int): List<Pair<Double, Double>> {
    // Con el audio correcto sale 0,6–0,9; con un desfase equivocado, < 0,3.
    val utiles = correlaciones.indices.filter { n -> correlaciones[n]?.any { it >= 0.45f } == true }
    if (utiles.isEmpty()) return emptyList()
    val ancho = correlaciones[utiles.first()]!!.size
    val vienede = Array(utiles.size) { IntArray(ancho) }
    var total = correlaciones[utiles.first()]!!.copyOf()
    for (v in 1 until utiles.size) {
        val fila = correlaciones[utiles[v]]!!
        val anterior = total
        var salto = 0
        var visto = 0
        total = FloatArray(ancho) { k ->
            // El desfase puede retroceder 1 s como mucho: el videoclip añade, no recorta.
            while (visto <= minOf(k + POR_SEGUNDO, ancho - 1)) {
                if (anterior[visto] > anterior[salto]) salto = visto
                visto++
            }
            var seguido = k
            for (j in max(k - HOLGURA, 0)..minOf(k + HOLGURA, ancho - 1)) if (anterior[j] > anterior[seguido]) seguido = j
            val elegido = if (anterior[salto] - COSTE_SALTO > anterior[seguido]) salto else seguido
            vienede[v][k] = elegido
            fila[k] + if (elegido == seguido) anterior[seguido] else anterior[salto] - COSTE_SALTO
        }
    }
    val camino = IntArray(utiles.size)
    camino[utiles.size - 1] = total.indices.maxBy { total[it] }
    for (v in utiles.size - 1 downTo 1) camino[v - 1] = vienede[v][camino[v]]

    val tramos = ArrayList<Pair<Double, Double>>()
    utiles.forEachIndexed { v, n ->
        val desfase = (camino[v] + menor).toDouble() / POR_SEGUNDO
        if (tramos.lastOrNull()?.let { abs(it.second - desfase) <= 0.1 } != true) {
            // El primer tramo vale desde el principio, aunque arranque en silencio.
            tramos += (if (tramos.isEmpty()) 0.0 else inicios[n].toDouble() / POR_SEGUNDO) to desfase
        }
    }
    return tramos
}
