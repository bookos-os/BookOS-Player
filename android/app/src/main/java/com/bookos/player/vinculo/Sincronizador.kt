package com.bookos.player.vinculo

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.bookos.player.R
import com.bookos.player.app
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

sealed interface EstadoSincronizacion {
    data object Inactiva : EstadoSincronizacion
    data object Conectando : EstadoSincronizacion
    data class Copiando(val hechas: Int, val total: Int) : EstadoSincronizacion
    data class Hecha(val nuevas: Int, val listas: Int) : EstadoSincronizacion
    data class Error(val fallo: Throwable) : EstadoSincronizacion
}

/**
 * Trae al móvil lo que el escritorio ya descargó de YouTube Music: el audio a
 * Música/BookOS Player (donde lo ve cualquier reproductor), la carátula y la
 * letra a la app, y las listas tal cual están en el ordenador.
 *
 * Se puede cortar en cualquier momento: lo copiado se queda y la próxima vez
 * solo se baja lo que falte.
 */
class Sincronizador(private val contexto: Context, private val ambito: CoroutineScope) {
    private val _estado = MutableStateFlow<EstadoSincronizacion>(EstadoSincronizacion.Inactiva)
    val estado: StateFlow<EstadoSincronizacion> = _estado
    private var trabajo: Job? = null

    private val carpeta = File(
        @Suppress("DEPRECATION") Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
        CARPETA,
    )
    private val portadas = File(contexto.filesDir, "portadas")

    fun sincronizar() {
        if (trabajo?.isActive == true) return
        trabajo = ambito.launch(Dispatchers.IO) {
            _estado.value = EstadoSincronizacion.Conectando
            _estado.value = try {
                copiar()
            } catch (e: CancellationException) {
                _estado.value = EstadoSincronizacion.Inactiva
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Sincronización con el ordenador fallida", e)
                EstadoSincronizacion.Error(e)
            } finally {
                NotificationManagerCompat.from(contexto).cancel(ID_NOTIFICACION)
            }
        }
    }

    fun detener() {
        trabajo?.cancel()
    }

    /** La sesión de YouTube Music del ordenador; si allí no hay, se deja la que hubiera aquí. */
    suspend fun traerSesion() {
        val sesion = contexto.app.vinculo.pedir("sesion")
        if (sesion != "null") JSONObject(sesion).let { s ->
            contexto.app.youtube.guardarSesion(s.getString("cookie"), s.optString("authuser", "0"))
        }
    }

    /** Dónde estaría en el móvil la canción de YouTube con ese id si se copió del ordenador. */
    fun rutasPosibles(idVideo: String): List<String> = listOf("opus", "ogg", "m4a").map { File(carpeta, "$idVideo.$it").absolutePath }

    /**
     * Dónde queda en el móvil un archivo del ordenador. En Android 8 y 9 el
     * escáner no conoce «.opus» (llegó en Android 10) y lo deja como archivo
     * sin tipo, fuera de la biblioteca; el contenedor es Ogg, así que con
     * «.ogg» lo indexa con sus etiquetas. Comprobado en el emulador de API 26.
     */
    private fun local(archivo: String): File =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && archivo.endsWith(".opus"))
            File(carpeta, archivo.removeSuffix(".opus") + ".ogg")
        else File(carpeta, archivo)

    private suspend fun copiar(): EstadoSincronizacion {
        val app = contexto.app
        val vinculo = app.vinculo
        // La sesión primero: aunque luego falle la copia, YouTube Music ya
        // funciona en el móvil.
        traerSesion()
        val listas = JSONArray(vinculo.pedir("listas")).objetos()
        val pistas = listas.flatMap { it.optJSONArray("pistas")?.objetos().orEmpty() }.distinctBy { it.getString("archivo") }
        val pendientes = pistas.filter { local(it.getString("archivo")).length() != it.optLong("bytes") }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && pendientes.isNotEmpty() &&
            ContextCompat.checkSelfPermission(contexto, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) throw SecurityException("Falta el permiso de almacenamiento")

        pendientes.forEachIndexed { i, p ->
            _estado.value = EstadoSincronizacion.Copiando(i, pendientes.size)
            notificar(i, pendientes.size)
            copiarAudio(p.getString("archivo"))
        }
        // Carátulas y letras también para lo que ya estaba: pudieron llegar
        // al ordenador después que el audio. Si una falla, se sigue: la
        // canción ya está y la carátula se intentará la próxima vez.
        for (p in pistas) {
            val archivo = p.getString("archivo")
            try {
                val base = archivo.substringBeforeLast('.')
                if (portadaDe(archivo) == null) {
                    val delOrdenador = p.texto("portada")
                    val miniatura = p.texto("miniatura")
                    when {
                        delOrdenador != null -> guardarPortada(delOrdenador) { destino ->
                            vinculo.descargar(delOrdenador) { entrada -> destino.outputStream().use { entrada.copyTo(it) } }
                        }
                        miniatura != null -> guardarPortada("$base.jpg") { destino ->
                            descargarImagen(ampliada(miniatura), destino)
                        }
                    }
                }
                p.texto("letra")?.let { nombre ->
                    vinculo.descargar(nombre) { entrada ->
                        app.letras.guardar(local(archivo).absolutePath, entrada.bufferedReader().readText())
                    }
                }
            } catch (e: IOException) {
                Log.w(TAG, "Sin carátula o letra para $archivo", e)
            }
        }
        app.caratulas.vaciar()

        var hechas = 0
        for (l in listas) {
            val rutas = l.optJSONArray("pistas")?.objetos().orEmpty()
                .map { local(it.getString("archivo")) }
                .filter { it.isFile }
                .map { it.absolutePath }
            if (rutas.isEmpty()) continue
            app.estado.ponerLista(ID_PREFIJO + l.getString("id"), l.optString("nombre"), rutas)
            hechas++
        }
        app.biblioteca.recargar()
        return EstadoSincronizacion.Hecha(pendientes.size, hechas)
    }

    private suspend fun copiarAudio(nombre: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = contexto.contentResolver
            // Sin MIME: MediaStore lo deduce de la extensión (.opus, .m4a) y
            // así no cambia el nombre del archivo por su cuenta.
            val valores = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, nombre)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/$CARPETA")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), valores)
                ?: throw IOException("MediaStore no creó $nombre")
            try {
                vinculo().descargar(nombre) { entrada ->
                    val salida = resolver.openOutputStream(uri) ?: throw IOException("Sin salida para $nombre")
                    salida.use { entrada.copyTo(it) }
                }
                resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            } catch (e: Throwable) {
                resolver.delete(uri, null, null)
                throw e
            }
        } else {
            carpeta.mkdirs()
            val destino = local(nombre)
            val temporal = File(carpeta, ".${destino.name}.parcial")
            try {
                vinculo().descargar(nombre) { entrada -> temporal.outputStream().use { entrada.copyTo(it) } }
                if (!temporal.renameTo(destino)) throw IOException("No se pudo guardar $nombre")
                MediaScannerConnection.scanFile(contexto, arrayOf(destino.absolutePath), null, null)
            } finally {
                temporal.delete()
            }
        }
    }

    private fun vinculo() = contexto.app.vinculo

    private suspend fun guardarPortada(nombre: String, escribir: suspend (File) -> Unit) {
        portadas.mkdirs()
        val temporal = File(portadas, "$nombre.tmp")
        try {
            escribir(temporal)
            temporal.renameTo(File(portadas, nombre))
        } finally {
            temporal.delete()
        }
    }

    private fun descargarImagen(url: String, destino: File) {
        val conexion = URL(url).openConnection() as HttpURLConnection
        try {
            conexion.connectTimeout = 10_000
            conexion.readTimeout = 15_000
            if (conexion.responseCode != 200) throw IOException("Miniatura: ${conexion.responseCode}")
            conexion.inputStream.use { entrada -> destino.outputStream().use { entrada.copyTo(it) } }
        } finally {
            conexion.disconnect()
        }
    }

    /** Carátula copiada del ordenador para un archivo de Música/BookOS Player, si la hay. */
    fun portadaDe(nombreArchivo: String): File? {
        val base = nombreArchivo.substringBeforeLast('.')
        return EXTENSIONES_PORTADA.map { File(portadas, "$base.$it") }.firstOrNull { it.isFile }
    }

    /** Live Update con lo que queda, como la descarga de una actualización. */
    private fun notificar(hechas: Int, total: Int) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(contexto, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val gestor = contexto.getSystemService(NotificationManager::class.java)
        if (gestor.getNotificationChannel(CANAL) == null) {
            gestor.createNotificationChannel(
                NotificationChannel(CANAL, contexto.getString(R.string.sincronizacion), NotificationManager.IMPORTANCE_LOW),
            )
        }
        val n = NotificationCompat.Builder(contexto, CANAL)
            .setSmallIcon(R.drawable.ic_computer)
            .setContentTitle(contexto.getString(R.string.copiando_del_ordenador))
            .setContentText(contexto.getString(R.string.n_de_total, hechas, total))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setRequestPromotedOngoing(true)
            .setShortCriticalText("$hechas/$total")
            .setStyle(
                NotificationCompat.ProgressStyle()
                    .setProgressSegments(listOf(NotificationCompat.ProgressStyle.Segment(total.coerceAtLeast(1))))
                    .setProgress(hechas),
            )
            .build()
        NotificationManagerCompat.from(contexto).notify(ID_NOTIFICACION, n)
    }

    companion object {
        private const val TAG = "BookOS.Sincronizador"
        const val CARPETA = "BookOS Player"
        /** Las listas del ordenador llevan este prefijo para reconocerlas y sustituirlas al volver a sincronizar. */
        const val ID_PREFIJO = "pc:"
        private const val CANAL = "sincronizacion"
        private const val ID_NOTIFICACION = 31
        private val EXTENSIONES_PORTADA = listOf("jpg", "webp", "png")

        /**
         * Las miniaturas de YouTube Music llevan el tamaño al final («=w120-h120…»).
         * Se piden a 800 px: basta para la portada grande y pesa la mitad que las
         * de 1200 que guarda el escritorio.
         */
        internal fun ampliada(url: String): String {
            val uri = android.net.Uri.parse(url)
            if (uri.host !in setOf("lh3.googleusercontent.com", "yt3.googleusercontent.com")) return url
            val ruta = uri.path ?: return url
            val corte = ruta.lastIndexOf('=')
            if (corte < 0 || !Regex("w\\d+-h\\d+.*").matches(ruta.substring(corte + 1))) return url
            return uri.buildUpon().path(ruta.substring(0, corte) + "=w800-h800-l90-rj").build().toString()
        }

        private fun JSONArray.objetos(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }

        /** optString da el texto «null» para un null de JSON. */
        private fun JSONObject.texto(clave: String): String? =
            if (isNull(clave)) null else optString(clave).takeIf { it.isNotEmpty() }
    }
}
