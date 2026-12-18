package com.bookos.player.youtube

import android.net.ConnectivityManager
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import android.content.Context
import com.bookos.player.app
import android.net.Uri
import android.util.LruCache
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import com.bookos.player.datos.Texto
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory.MUSIC_VIDEOS
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Resuelve al abrir la pista: las URL firmadas caducan y no sirven como cola guardada. */
@OptIn(UnstableApi::class)
class AudioYouTube(private val contexto: Context) : ResolvingDataSource.Resolver {
    data class Fuente(val uri: Uri, val extension: String, val creadoMs: Long)
    private val cache = LruCache<String, Fuente>(32)

    init {
        NewPipe.init(object : Downloader() {
            override fun execute(request: Request): Response {
                val conexion = (URL(request.url()).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 20_000
                    requestMethod = request.httpMethod()
                    setRequestProperty("User-Agent", "Mozilla/5.0")
                    request.headers().forEach { (nombre, valores) -> setRequestProperty(nombre, valores.joinToString(", ")) }
                }
                try {
                    request.dataToSend()?.let { datos ->
                        conexion.doOutput = true
                        conexion.outputStream.use { it.write(datos) }
                    }
                    val codigo = conexion.responseCode
                    val cuerpo = (if (codigo < 400) conexion.inputStream else conexion.errorStream)
                        ?.bufferedReader()?.use { it.readText() }.orEmpty()
                    return Response(codigo, conexion.responseMessage, conexion.headerFields.filterKeys { it != null }, cuerpo, conexion.url.toString())
                } finally {
                    conexion.disconnect()
                }
            }
        })
    }

    /** Si toca pedir calidad baja: lo quiere así y la red es de las que se pagan. */
    private fun ahorrando(): Boolean = contexto.app.estado.ajustes.value.ahorrarDatos &&
        contexto.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered

    fun fuente(id: String, ahorro: Boolean = false): Fuente {
        if (!ID_VIDEO.matches(id)) throw IOException("Identificador de YouTube inválido")
        cache.get("$id:$ahorro")?.takeIf { System.currentTimeMillis() - it.creadoMs < 30 * 60_000 }?.let { return it }
        val pista = try {
            StreamInfo.getInfo("https://www.youtube.com/watch?v=$id").audioStreams
                .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.format != null }
                .let { pistas ->
                    // Unos 70 kbps en Opus: la mitad de datos que la mejor.
                    val tope = if (ahorro) 80 else Int.MAX_VALUE
                    pistas.filter { it.averageBitrate <= tope }.maxByOrNull { it.averageBitrate }
                        ?: pistas.minByOrNull { it.averageBitrate }
                }
                ?: throw IOException("YouTube no ofrece audio reproducible para esta canción")
        } catch (e: org.schabi.newpipe.extractor.exceptions.ExtractionException) {
            throw IOException("No se pudo obtener el audio de YouTube: ${e.message}", e)
        }
        val formato = pista.format ?: throw IOException("El audio no indica su formato")
        return Fuente(Uri.parse(pista.content), formato.suffix, System.currentTimeMillis()).also { cache.put("$id:$ahorro", it) }
    }

    /** Para volver a pedir la URL cuando YouTube rechaza la guardada. */
    fun olvidar(id: String) {
        cache.remove("$id:true")
        cache.remove("$id:false")
    }

    /** [referencia] es el audio del videoclip cuando no es la propia pista y hay que alinearlos. */
    data class FuenteVideo(val uri: Uri, val referencia: Uri?, val creadoMs: Long)
    private val cacheVideo = LruCache<String, FuenteVideo>(8)

    /** [nueva] descarta la guardada: es para cuando YouTube la rechaza. */
    fun fuenteVideo(id: String, nueva: Boolean = false): FuenteVideo? {
        require(ID_VIDEO.matches(id))
        if (!nueva) cacheVideo.get(id)?.takeIf { System.currentTimeMillis() - it.creadoMs < 30 * 60_000 }?.let { return it }
        try {
            val original = StreamInfo.getInfo("https://www.youtube.com/watch?v=$id")
            val clip = if (original.esPistaDeAlbum()) {
                val url = buscarVideoclip(original) ?: return null
                StreamInfo.getInfo(url)
            } else original
            // AVC tiene decodificación por hardware también en los Android antiguos.
            val pista = (clip.videoOnlyStreams + clip.videoStreams).asSequence()
                .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP &&
                    it.height in 1..(if (ahorrando()) 360 else 720) && it.format == MediaFormat.MPEG_4 && it.codec.orEmpty().startsWith("avc1") }
                .maxWithOrNull(compareBy({ it.height }, { it.isVideoOnly() }, { it.bitrate }))
                ?: return null
            val referencia = if (clip === original) null else clip.audioStreams
                .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.format == MediaFormat.M4A }
                .minByOrNull { it.averageBitrate }?.let { Uri.parse(it.content) }
            return FuenteVideo(Uri.parse(pista.content), referencia, System.currentTimeMillis()).also { cacheVideo.put(id, it) }
        } catch (e: ExtractionException) {
            throw IOException("No se pudo obtener el videoclip de YouTube", e)
        }
    }

    private fun StreamInfo.esPistaDeAlbum(): Boolean =
        uploaderName.orEmpty().endsWith(" - Topic") ||
            description?.content().orEmpty().contains("Auto-generated by YouTube.")

    private fun buscarVideoclip(original: StreamInfo): String? {
        val titulo = original.name.trim()
        val artista = original.uploaderName.orEmpty().removeSuffix(" - Topic").trim()
        if (titulo.isEmpty() || artista.isEmpty()) return null
        val youtube = ServiceList.YouTube
        val consulta = youtube.searchQHFactory.fromQuery("$artista $titulo", listOf(MUSIC_VIDEOS), "")
        val tituloBuscado = Texto.plegar(titulo)
        val artistaBuscado = Texto.plegar(artista)
        return SearchInfo.getInfo(youtube, consulta).relatedItems.asSequence()
            .filterIsInstance<StreamInfoItem>()
            .take(5)
            .firstOrNull {
                val autor = Texto.plegar(it.uploaderName.orEmpty().trim())
                Uri.parse(it.url).getQueryParameter("v") != original.id &&
                    tituloBuscado in Texto.plegar(it.name) &&
                    autor.isNotEmpty() && (autor in artistaBuscado || artistaBuscado in autor)
            }?.url
    }

    override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
        if (dataSpec.uri.scheme != "bookos-youtube") return dataSpec
        val id = dataSpec.uri.host ?: throw IOException("La canción de YouTube no tiene identificador")
        val archivo = contexto.app.descargasYouTube.archivo(id)
        val biblioteca = (contexto.app.biblioteca.flujo.value as? com.bookos.player.datos.EstadoBiblioteca.Lista)?.porRuta.orEmpty()
        val copiada = contexto.app.sincronizador.rutasPosibles(id).firstNotNullOfOrNull(biblioteca::get)
        (archivo?.let(Uri::fromFile) ?: copiada?.uri)?.let { return dataSpec.withUri(it) }
        val cacheAudio = contexto.app.cacheAudio
        val ahorro = ahorrando()
        // Lo que ya está entero suena sin preguntar nada a YouTube, también sin red.
        cacheAudio.completa(id, ahorro)?.let {
            return dataSpec.buildUpon().setUri(Uri.parse("https://cache.invalid/$id")).setKey(it).build()
        }
        val uri = fuente(id, ahorro).uri
        return dataSpec.buildUpon().setUri(uri).setKey(cacheAudio.clave(id, ahorro, uri)).build()
    }

    companion object {
        val ID_VIDEO = Regex("[a-zA-Z0-9_-]{11}")
    }
}
