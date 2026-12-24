package com.bookos.player.youtube

import com.bookos.player.datos.miniaturaGrande
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.bookos.player.app
import com.bookos.player.datos.Cancion
import com.bookos.player.datos.aJsonRemoto
import com.bookos.player.datos.cancionesRemotasDesdeJson
import com.bookos.player.vinculo.Videoclip
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

data class ProgresoDescarga(val cancion: Cancion, val bytes: Long = 0, val total: Long = -1)
data class EstadoDescargas(
    val activa: Boolean = false,
    val actual: ProgresoDescarga? = null,
    val pendientes: List<Cancion> = emptyList(),
    val fallidas: Map<String, String> = emptyMap(),
    val aviso: String? = null,
)

/** Cola guardada en disco: cerrar la interfaz no elimina trabajo ni publica archivos parciales. */
class DescargasYouTube(private val contexto: Context, private val ambito: CoroutineScope) {
    private val carpeta = File(contexto.getExternalFilesDir(null) ?: contexto.filesDir, "youtube-audio")
    private val carpetaVideo = File(carpeta.parentFile, "youtube-video")
    private val cola = File(contexto.filesDir, "youtube-descargas.json")
    private val cerrojo = Any()
    private val ejecucion = Mutex()
    private val descargaVideo = Mutex()
    private val cambiosDeTrabajo = java.util.concurrent.atomic.AtomicLong()
    private val _estado = MutableStateFlow(leer())
    val estado: StateFlow<EstadoDescargas> = _estado
    private val _disponibles = MutableStateFlow(carpeta.listFiles().orEmpty()
        .filter { it.extension in EXTENSIONES && it.length() > 0 }.map { it.nameWithoutExtension }.toSet())
    val disponibles: StateFlow<Set<String>> = _disponibles
    private val _sincronizando = MutableStateFlow<Set<String>>(emptySet())
    val sincronizando: StateFlow<Set<String>> = _sincronizando
    private val _erroresListas = MutableStateFlow<Map<String, String>>(emptyMap())
    val erroresListas: StateFlow<Map<String, String>> = _erroresListas
    @Volatile private var conexion: HttpURLConnection? = null

    fun archivo(id: String): File? {
        if (!AudioYouTube.ID_VIDEO.matches(id)) return null
        return EXTENSIONES.asSequence().map { File(carpeta, "$id.$it") }.firstOrNull { it.isFile && it.length() > 0 }
    }

    /**
     * No espera a la descarga: si el videoclip no está guardado devuelve su URL
     * para verlo ya, y lo guarda por detrás para la próxima vez.
     */
    suspend fun prepararVideoclip(id: String): Videoclip? = withContext(Dispatchers.IO) {
        contexto.app.sincronizador.videoclipCopiado(id)?.let { return@withContext it }
        val destino = File(carpetaVideo, "$id.mp4")
        if (destino.isFile && destino.length() > 0) return@withContext Videoclip(Uri.fromFile(destino), emptyList())
        var uri = contexto.app.audioYouTube.fuenteVideo(id)?.uri ?: return@withContext null
        // YouTube rechaza con 403 algunas URL recién firmadas (pasó en 1 de cada
        // 3 pruebas): se comprueba con dos bytes antes de dársela al reproductor.
        if (!responde(uri)) uri = contexto.app.audioYouTube.fuenteVideo(id, nueva = true)?.uri ?: return@withContext null
        guardarVideoclip(uri, destino)
        Videoclip(uri, emptyList())
    }

    /**
     * Dónde va cada tramo de la canción dentro del videoclip. El oficial lleva
     * intro y escenas que la canción no tiene, y sin esto se ve desfasado. Tarda
     * más que abrir el vídeo, así que se pide aparte y se guarda junto a él.
     */
    suspend fun mapaVideoclip(id: String): List<Pair<Double, Double>> = withContext(Dispatchers.IO) {
        val guardado = File(carpetaVideo, "$id.tramos.json")
        if (guardado.isFile) {
            val a = JSONArray(guardado.readText())
            return@withContext List(a.length()) { i -> a.getJSONArray(i).let { it.getDouble(0) to it.getDouble(1) } }
        }
        val fuente = contexto.app.audioYouTube.fuenteVideo(id) ?: return@withContext emptyList()
        val tramos = fuente.referencia?.let { referencia ->
            val cancion = audioGuardado(id) ?: return@withContext emptyList()
            carpetaVideo.mkdirs()
            val temporal = File.createTempFile(id, ".referencia", carpetaVideo)
            try {
                try {
                    bajarVideo(referencia, temporal)
                } catch (e: IOException) {
                    // El mismo 403 ocasional que con el vídeo.
                    bajarVideo(contexto.app.audioYouTube.fuenteVideo(id, nueva = true)?.referencia ?: throw e, temporal)
                }
                coroutineScope {
                    val suya = async(Dispatchers.Default) { ataques(contexto, Uri.fromFile(temporal)) }
                    alinear(ataques(contexto, cancion), suya.await())
                }
            } finally {
                temporal.delete()
            }
        }.orEmpty()
        carpetaVideo.mkdirs()
        guardado.writeText(JSONArray(tramos.map { JSONArray(listOf(it.first, it.second)) }).toString())
        tramos
    }

    /** La canción tal como suena: la descarga del móvil o la copiada del ordenador. */
    private fun audioGuardado(id: String): Uri? {
        val biblioteca = (contexto.app.biblioteca.flujo.value as? com.bookos.player.datos.EstadoBiblioteca.Lista)?.porRuta.orEmpty()
        return archivo(id)?.let(Uri::fromFile)
            ?: contexto.app.sincronizador.rutasPosibles(id).firstNotNullOfOrNull(biblioteca::get)?.uri
    }

    private fun responde(uri: Uri): Boolean {
        val con = URL(uri.toString()).openConnection() as HttpURLConnection
        return try {
            con.connectTimeout = 15_000
            con.readTimeout = 20_000
            con.setRequestProperty("Range", "bytes=0-1")
            con.responseCode == HttpURLConnection.HTTP_PARTIAL
        } finally {
            con.disconnect()
        }
    }

    private fun guardarVideoclip(uri: Uri, destino: File) {
        ambito.launch(Dispatchers.IO) {
            descargaVideo.withLock {
                if (destino.isFile && destino.length() > 0) return@withLock
                val temporal = File(carpetaVideo, "${destino.nameWithoutExtension}.parcial")
                try {
                    carpetaVideo.mkdirs()
                    bajarVideo(uri, temporal)
                    if (!temporal.renameTo(destino)) throw IOException("No se pudo guardar el videoclip")
                } catch (e: IOException) {
                    android.util.Log.w("BookOS.Video", "El videoclip no quedó guardado", e)
                } finally {
                    temporal.delete()
                }
            }
        }
    }

    private fun guardada(cancion: Cancion): Boolean {
        val id = cancion.ruta.substringAfter("://")
        if (archivo(id) != null) return true
        val biblioteca = (contexto.app.biblioteca.flujo.value as? com.bookos.player.datos.EstadoBiblioteca.Lista)?.porRuta.orEmpty()
        return contexto.app.sincronizador.rutasPosibles(id).any { it in biblioteca }
    }

    fun portada(id: String): File? = if (AudioYouTube.ID_VIDEO.matches(id))
        File(carpeta, "$id.jpg").takeIf { it.isFile } else null

    fun encolar(canciones: List<Cancion>) {
        val remotas = canciones.filter { it.uriRemota != null }
        if (remotas.isEmpty()) return
        contexto.app.estado.registrarRemotas(remotas)
        ambito.launch(Dispatchers.IO) {
            try {
                contexto.app.estado.guardarAhora()
                var hayNuevas = false
                synchronized(cerrojo) {
                    val (guardadas, nuevas) = remotas.partition(::guardada)
                    val resueltas = guardadas.mapTo(HashSet()) { it.ruta }
                    _estado.value = _estado.value.copy(
                        pendientes = (_estado.value.pendientes + nuevas).filterNot { it.ruta in resueltas }.distinctBy { it.ruta },
                        fallidas = _estado.value.fallidas - remotas.map { it.ruta }.toSet(), aviso = null,
                    )
                    guardar()
                    hayNuevas = nuevas.isNotEmpty()
                }
                if (!hayNuevas) return@launch
            } catch (e: IOException) {
                android.util.Log.e("BookOS.Descargas", "No se pudo guardar la cola", e)
                falloDeTrabajo()
                return@launch
            }
            reanudar()
        }
    }

    fun sincronizarLista(id: String) {
        synchronized(cerrojo) {
            if (id in _sincronizando.value) return
            _sincronizando.update { it + id }
            _erroresListas.update { it - id }
        }
        ambito.launch(Dispatchers.IO) {
            try {
                val estado = contexto.app.estado
                val origen = estado.listas.value.firstOrNull { it.id == id }?.youtubeId ?: return@launch
                val canciones = contexto.app.youtube.canciones(origen).map { it.aCancion() }
                val actual = estado.listas.value.firstOrNull { it.id == id } ?: return@launch
                if (actual.youtubeId != origen) return@launch
                val biblioteca = (contexto.app.biblioteca.flujo.value as? com.bookos.player.datos.EstadoBiblioteca.Lista)?.porRuta.orEmpty()
                val conocidas = biblioteca + estado.remotas.value
                var incorporadas = emptyList<String>()
                estado.editarLista(id) { lista ->
                    if (lista.youtubeId != origen) return@editarLista lista
                    incorporarCancionesYouTube(lista.rutas, conocidas, canciones).let { rutas ->
                        incorporadas = rutas
                        lista.copy(rutas = rutas, ultimaSincronizacionMs = System.currentTimeMillis(), cancionesAnadidas = rutas.size - lista.rutas.size)
                    }
                }
                val pendientes = canciones.filter { it.ruta in incorporadas }
                estado.registrarRemotas(pendientes)
                encolar(pendientes)

                val enviar = actual.pendientesYouTube.orEmpty()
                val youtube = contexto.app.youtube
                if (enviar.isEmpty() || !youtube.conectado.value) return@launch
                val resueltas = enviar.mapNotNull { ruta ->
                    val video = if (ruta.startsWith("bookos-youtube://")) ruta.substringAfter("://")
                        else conocidas[ruta]?.let(youtube::buscarId)
                    video?.let { ruta to it }
                }.toMap()
                val vigente = estado.listas.value.firstOrNull { it.id == id && it.youtubeId == origen } ?: return@launch
                val actuales = resueltas.filterKeys { it in vigente.pendientesYouTube.orEmpty() }
                val videos = actuales.values.toSet() - canciones.map { it.ruta.substringAfter("://") }.toSet()
                if (videos.isNotEmpty()) youtube.anadir(origen, videos)
                estado.editarLista(id) {
                    if (it.youtubeId != origen) it else it.copy(pendientesYouTube = it.pendientesYouTube?.minus(actuales.keys))
                }
                if (resueltas.size < enviar.size) {
                    _erroresListas.update { it + (id to "Quedan canciones sin coincidencia única en YouTube Music") }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                android.util.Log.w("BookOS.Descargas", "No se pudo sincronizar la lista", e)
                _erroresListas.update { it + (id to "No se pudo sincronizar. Comprueba la conexión y el acceso a la lista") }
            } finally {
                _sincronizando.update { it - id }
            }
        }
    }

    fun reanudar() {
        cambiosDeTrabajo.incrementAndGet()
        if (_estado.value.pendientes.isEmpty()) return
        try {
            ContextCompat.startForegroundService(contexto, Intent(contexto, ServicioDescargasYouTube::class.java))
        } catch (e: IllegalStateException) {
            synchronized(cerrojo) { _estado.value = _estado.value.copy(aviso = "Abre la app para reanudar las descargas") }
        }
    }

    fun pausar() {
        cambiosDeTrabajo.incrementAndGet()
        contexto.stopService(Intent(contexto, ServicioDescargasYouTube::class.java))
    }

    fun reintentar() {
        val rutas = _estado.value.fallidas.keys
        encolar(rutas.mapNotNull(contexto.app.estado.remotas.value::get))
    }

    fun cancelar(ruta: String) {
        val continuar = _estado.value.activa
        val cambio = cambiosDeTrabajo.get()
        synchronized(cerrojo) {
            _estado.value = _estado.value.copy(pendientes = _estado.value.pendientes.filterNot { it.ruta == ruta }, fallidas = _estado.value.fallidas - ruta)
        }
        if (continuar) contexto.stopService(Intent(contexto, ServicioDescargasYouTube::class.java))
        ambito.launch(Dispatchers.IO) {
            try {
                ejecucion.withLock {
                    synchronized(cerrojo) { guardar() }
                    val id = ruta.substringAfter("://")
                    if (AudioYouTube.ID_VIDEO.matches(id)) {
                        File(carpeta, "$id.parcial").delete()
                        File(carpeta, "$id.origen").delete()
                    }
                }
                // Una pausa posterior del usuario prevalece sobre la continuidad de la cola.
                withContext(Dispatchers.Main) { if (continuar && cambiosDeTrabajo.get() == cambio) reanudar() }
            } catch (e: IOException) {
                android.util.Log.e("BookOS.Descargas", "No se pudo guardar la cancelación", e)
                falloDeTrabajo()
            }
        }
    }

    suspend fun ejecutar(notificar: (EstadoDescargas) -> Unit) = ejecucion.withLock {
        synchronized(cerrojo) { _estado.value = _estado.value.copy(activa = true, aviso = null) }
        try {
            while (true) {
                coroutineContext.ensureActive()
                val pista = synchronized(cerrojo) { _estado.value.pendientes.firstOrNull() } ?: break
                actualizar(ProgresoDescarga(pista), notificar)
                var fallo: IOException? = null
                try {
                    val avance = { bytes: Long, total: Long -> actualizar(ProgresoDescarga(pista, bytes, total), notificar) }
                    try {
                        descargar(pista, avance)
                    } catch (e: IOException) {
                        // YouTube rechaza URLs firmadas a ratos (403): una nueva suele pasar.
                        coroutineContext.ensureActive()
                        contexto.app.audioYouTube.olvidar(pista.ruta.substringAfter("://"))
                        descargar(pista, avance)
                    }
                    synchronized(cerrojo) { _disponibles.value = _disponibles.value + pista.ruta.substringAfter("://") }
                } catch (e: IOException) {
                    coroutineContext.ensureActive()
                    fallo = e
                    android.util.Log.w("BookOS.Descargas", "No se pudo descargar ${pista.ruta}", e)
                }
                synchronized(cerrojo) {
                    _estado.value = _estado.value.copy(
                        pendientes = _estado.value.pendientes.filterNot { it.ruta == pista.ruta },
                        fallidas = if (fallo != null) _estado.value.fallidas + (pista.ruta to (fallo.message ?: "Descarga fallida")) else _estado.value.fallidas - pista.ruta,
                    )
                    guardar()
                }
            }
        } finally {
            conexion?.disconnect()
            conexion = null
            synchronized(cerrojo) {
                _estado.value = _estado.value.copy(activa = false, actual = null)
                guardar()
            }
        }
    }

    fun falloDeTrabajo() {
        synchronized(cerrojo) { _estado.value = _estado.value.copy(aviso = "No se pudo continuar. Pulsa Reanudar para volver a intentarlo") }
    }

    fun interrumpir() {
        val actual = conexion
        ambito.launch(Dispatchers.IO) { actual?.disconnect() }
        synchronized(cerrojo) { _estado.value = _estado.value.copy(activa = false, actual = null) }
    }

    private fun actualizar(progreso: ProgresoDescarga, notificar: (EstadoDescargas) -> Unit) {
        val nuevo = synchronized(cerrojo) { _estado.value.copy(actual = progreso).also { _estado.value = it } }
        notificar(nuevo)
    }

    private suspend fun descargar(cancion: Cancion, progreso: (Long, Long) -> Unit) {
        val id = cancion.ruta.substringAfter("://")
        if (archivo(id) != null) return
        val fuente = contexto.app.audioYouTube.fuente(id)
        coroutineContext.ensureActive()
        if (fuente.extension !in EXTENSIONES) throw IOException("Formato de audio no compatible: ${fuente.extension}")
        carpeta.mkdirs()
        File(carpeta, ".nomedia").createNewFile()
        val temporal = File(carpeta, "$id.parcial")
        val destino = File(carpeta, "$id.${fuente.extension}")
        // La URL firmada caduca: estos campos identifican los mismos bytes
        // sin guardar credenciales ni unir dos codificaciones distintas.
        val origen = File(carpeta, "$id.origen")
        val partes = listOf("itag", "clen", "lmt").map { fuente.uri.getQueryParameter(it) }
        val identidad = partes.takeIf { it.all { valor -> !valor.isNullOrBlank() } }?.joinToString(":")
        val reanudar = identidad != null && origen.isFile && origen.readText() == identidad
        if (!reanudar) temporal.delete()
        if (identidad != null) origen.writeText(identidad) else origen.delete()
        try {
            transferirAudioYouTube(fuente.uri, temporal, { conexion = it }, progreso, reanudar)
            coroutineContext.ensureActive()
            if (!temporal.renameTo(destino)) throw IOException("No se pudo guardar la canción")
            origen.delete()
            cancion.miniaturaRemota?.let { url ->
                try {
                    // A 1200 px: a 512 se veía borrosa en la carátula a pantalla completa.
                    val imagen = contexto.app.caratulas.cargar(miniaturaGrande(url), 1200) ?: contexto.app.caratulas.cargar(url, 1200)
                    if (imagen != null) File(carpeta, "$id.jpg").outputStream().use {
                        imagen.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it)
                    }
                } catch (e: IOException) {
                    android.util.Log.w("BookOS.Descargas", "El audio se guardó sin carátula", e)
                }
            }
        } catch (e: IOException) {
            coroutineContext.ensureActive()
            temporal.delete()
            origen.delete()
            throw e
        }
    }

    private fun guardar() {
        val s = _estado.value
        val temporal = File(cola.parentFile, "${cola.name}.tmp")
        temporal.writeText(JSONObject().put("pendientes", JSONArray(s.pendientes.map { it.aJsonRemoto() }))
            .put("fallidas", JSONObject(s.fallidas)).toString())
        if (!temporal.renameTo(cola)) throw IOException("No se pudo guardar la cola de descargas")
    }

    private fun leer(): EstadoDescargas {
        if (!cola.isFile) return EstadoDescargas()
        return try {
            val json = JSONObject(cola.readText())
            val fallidas = json.optJSONObject("fallidas")
            EstadoDescargas(pendientes = cancionesRemotasDesdeJson(json.optJSONArray("pendientes")),
                fallidas = fallidas?.keys()?.asSequence()?.associateWith { fallidas.getString(it) }.orEmpty())
        } catch (e: Exception) {
            android.util.Log.e("BookOS.Descargas", "No se pudo recuperar la cola de descargas", e)
            EstadoDescargas(aviso = "No se pudo recuperar la cola de descargas")
        }
    }

    companion object {
        private val EXTENSIONES = listOf("m4a", "webm", "opus", "ogg", "mp3", "mp4")
    }
}

internal suspend fun transferirAudioYouTube(
    uri: Uri,
    temporal: File,
    alConectar: (HttpURLConnection?) -> Unit,
    progreso: (Long, Long) -> Unit,
    reanudar: Boolean = false,
    medio: String = "audio",
) {
    // En la misma URL, 1 MB por rango tardó 382 ms; sin rango solo llegaron
    // 598 KB en 20,5 s. Pedir bloques evita esa limitación de la respuesta completa.
    val bloque = 1024 * 1024L
    var total = uri.getQueryParameter("clen")?.toLongOrNull()?.takeIf { it > 0 } ?: -1L
    var bytes = if (reanudar) temporal.length() else 0L
    if (total > 0 && bytes == total) { progreso(bytes, total); return }
    if (total > 0 && bytes > total) bytes = 0L
    var ultimo = 0L
    val bufer = ByteArray(64 * 1024)
    java.io.FileOutputStream(temporal, bytes > 0).use { salida ->
        do {
            coroutineContext.ensureActive()
            val inicio = bytes
            val fin = if (total > 0) minOf(inicio + bloque - 1, total - 1) else inicio + bloque - 1
            val con = (URL(uri.toString()).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("Range", "bytes=$inicio-$fin")
                setRequestProperty("Accept-Encoding", "identity")
            }
            alConectar(con)
            try {
                val codigo = con.responseCode
                val esperado: Long
                when (codigo) {
                    HttpURLConnection.HTTP_PARTIAL -> {
                        val rango = Regex("bytes (\\d+)-(\\d+)/(\\d+)").matchEntire(con.getHeaderField("Content-Range").orEmpty())
                            ?: throw IOException("YouTube no indicó el rango de $medio")
                        val desde = rango.groupValues[1].toLongOrNull()
                        val hasta = rango.groupValues[2].toLongOrNull() ?: throw IOException("Rango de $medio inválido")
                        val longitud = rango.groupValues[3].toLongOrNull() ?: throw IOException("Tamaño de $medio inválido")
                        if (desde != inicio || longitud <= inicio || hasta != minOf(fin, longitud - 1) || (total > 0 && total != longitud))
                            throw IOException("YouTube devolvió otro rango de $medio")
                        total = longitud
                        esperado = hasta - inicio + 1
                    }
                    HttpURLConnection.HTTP_OK -> {
                        if (inicio != 0L) throw IOException("YouTube dejó de admitir rangos de $medio")
                        val longitud = con.contentLengthLong
                        if (total > 0 && longitud > 0 && total != longitud) throw IOException("Cambió el tamaño de $medio")
                        if (total <= 0) total = longitud
                        esperado = total
                    }
                    else -> throw IOException("YouTube respondió $codigo")
                }
                progreso(bytes, total)
                con.inputStream.use { entrada ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val leidos = entrada.read(bufer)
                        coroutineContext.ensureActive()
                        if (leidos < 0) break
                        if (esperado >= 0 && bytes - inicio + leidos > esperado) throw IOException("El rango de $medio contiene datos de más")
                        salida.write(bufer, 0, leidos)
                        bytes += leidos
                        val ahora = SystemClock.elapsedRealtime()
                        if (ahora - ultimo >= 150) { progreso(bytes, total); ultimo = ahora }
                    }
                }
                if (bytes == inicio || (esperado >= 0 && bytes - inicio != esperado)) throw IOException("La descarga de $medio llegó incompleta")
                if (codigo == HttpURLConnection.HTTP_OK) break
            } finally {
                con.disconnect()
                alConectar(null)
            }
        } while (bytes < total)
    }
    progreso(bytes, if (total > 0) total else bytes)
}

/**
 * El videoclip en bloques de 1 MB (más grandes, YouTube los frena) pedidos a la
 * vez, uno por núcleo. Sin tamaño en la URL no hay forma de repartirlos.
 */
private suspend fun bajarVideo(uri: Uri, temporal: File) {
    val total = uri.getQueryParameter("clen")?.toLongOrNull()?.takeIf { it > 0 }
        ?: return transferirAudioYouTube(uri, temporal, {}, { _, _ -> }, medio = "vídeo")
    val bloque = 1024 * 1024L
    val bloques = (total + bloque - 1) / bloque
    val siguiente = java.util.concurrent.atomic.AtomicLong()
    java.io.RandomAccessFile(temporal, "rw").use { archivo ->
        archivo.setLength(total)
        val canal = archivo.channel
        coroutineScope {
            List(Runtime.getRuntime().availableProcessors()) {
                async(Dispatchers.IO) {
                    val bufer = ByteArray(64 * 1024)
                    while (true) {
                        val n = siguiente.getAndIncrement()
                        if (n >= bloques) break
                        var posicion = n * bloque
                        val fin = minOf(posicion + bloque, total) - 1
                        val con = URL(uri.toString()).openConnection() as HttpURLConnection
                        try {
                            con.connectTimeout = 15_000
                            con.readTimeout = 20_000
                            con.setRequestProperty("Range", "bytes=$posicion-$fin")
                            con.setRequestProperty("Accept-Encoding", "identity")
                            if (con.responseCode != HttpURLConnection.HTTP_PARTIAL) throw IOException("YouTube respondió ${con.responseCode}")
                            con.inputStream.use { entrada ->
                                while (true) {
                                    ensureActive()
                                    val leidos = entrada.read(bufer)
                                    if (leidos < 0) break
                                    if (posicion + leidos > fin + 1) throw IOException("El rango de vídeo contiene datos de más")
                                    val trozo = java.nio.ByteBuffer.wrap(bufer, 0, leidos)
                                    while (trozo.hasRemaining()) posicion += canal.write(trozo, posicion)
                                }
                            }
                            if (posicion != fin + 1) throw IOException("La descarga de vídeo llegó incompleta")
                        } finally {
                            con.disconnect()
                        }
                    }
                }
            }.awaitAll()
        }
    }
}
