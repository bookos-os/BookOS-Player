package com.bookos.player.actualizacion

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.bookos.player.MainActivity
import com.bookos.player.BuildConfig
import com.bookos.player.R
import com.bookos.player.app
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.time.Instant

data class Actualizacion(
    val version: String,
    val notas: String,
    val url: String,
    val bytes: Long,
    /** sha256 en hexadecimal que publica GitHub para el adjunto, si lo da. */
    val sha256: String?,
)

data class Publicacion(val notas: String, val fecha: Instant?, val url: String)

sealed interface EstadoActualizacion {
    data object Inactivo : EstadoActualizacion
    data object Buscando : EstadoActualizacion
    data object AlDia : EstadoActualizacion
    data class Disponible(val info: Actualizacion) : EstadoActualizacion
    data class Descargando(val info: Actualizacion, val bytesDescargados: Long, val bytesTotales: Long) : EstadoActualizacion {
        val fraccion: Float get() = if (bytesTotales > 0) (bytesDescargados.toFloat() / bytesTotales).coerceIn(0f, 1f) else 0f
    }
    data object Instalando : EstadoActualizacion
    data class Error(val mensaje: String) : EstadoActualizacion
}

/**
 * Actualizaciones desde GitHub Releases, como la versión de Windows.
 *
 * Las releases de Android van con etiqueta «android-vX.Y.Z» y se publican sin
 * marcar como «latest»: el actualizador de Windows lee
 * releases/latest/download/latest.json y una release de Android marcada como
 * la última le dejaría sin manifiesto. Aquí se recorre la lista y se toma la
 * primera etiqueta de Android.
 *
 * No hace falta firma aparte como en Windows: Android rechaza instalar encima
 * un APK firmado con otra clave.
 */
class Actualizador(private val contexto: Context, private val ambito: CoroutineScope) {
    private val _estado = MutableStateFlow<EstadoActualizacion>(EstadoActualizacion.Inactivo)
    val estado: StateFlow<EstadoActualizacion> = _estado
    private val preferencias = contexto.getSharedPreferences("actualizacion", Context.MODE_PRIVATE)
    private val _aviso = MutableStateFlow<Actualizacion?>(null)
    /** La versión que la hoja de aviso enseña; null, cerrada. Aparte del estado para que Ajustes no la abra al buscar. */
    val aviso: StateFlow<Actualizacion?> = _aviso

    private var actividadVisible: Activity? = null

    fun alReanudar(actividad: Activity) {
        actividadVisible = actividad
        abrirConfirmacionPendiente()
    }

    fun alPausar(actividad: Activity) {
        if (actividadVisible === actividad) actividadVisible = null
    }

    internal fun confirmarInstalacion(intent: Intent) {
        // Android impide abrir el instalador desde un receptor cuando la app está en segundo plano.
        preferencias.edit().putString("confirmacion", intent.toUri(Intent.URI_INTENT_SCHEME)).apply()
        _estado.value = EstadoActualizacion.Inactivo
        val abrir = PendingIntent.getActivity(
            contexto, 0, Intent(contexto, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(contexto, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            NotificationManagerCompat.from(contexto).notify(
                ID_NOTIFICACION,
                NotificationCompat.Builder(contexto, CANAL)
                    .setSmallIcon(R.drawable.ic_system_update)
                    .setContentTitle(contexto.getString(R.string.descargar_e_instalar))
                    .setContentIntent(abrir)
                    .setAutoCancel(true)
                    .build(),
            )
        }
        abrirConfirmacionPendiente()
    }

    private fun abrirConfirmacionPendiente() {
        val actividad = actividadVisible ?: return
        val pendiente = preferencias.getString("confirmacion", null) ?: return
        actividad.startActivity(Intent.parseUri(pendiente, Intent.URI_INTENT_SCHEME))
        preferencias.edit().remove("confirmacion").apply()
        NotificationManagerCompat.from(contexto).cancel(ID_NOTIFICACION)
    }

    /** El aviso reaparece al abrir; la consulta a GitHub se limita a una al día por versión instalada. */
    fun comprobarSiToca() {
        val descarga = _estado.value as? EstadoActualizacion.Descargando
        if (descarga != null) {
            mostrarAviso(descarga.info)
            return
        }
        if (_estado.value is EstadoActualizacion.Buscando ||
            _estado.value == EstadoActualizacion.Instalando || preferencias.contains("confirmacion")
        ) return
        val ultima = preferencias.getLong("ultima", 0)
        val consultada = preferencias.getString("version_consultada", null)
        if (consultada != BuildConfig.VERSION_NAME || System.currentTimeMillis() - ultima >= 24 * 3600_000L) {
            comprobar(avisar = true)
            return
        }
        // «Más tarde» cierra esta hoja, pero no descarta la versión en la siguiente apertura.
        val version = preferencias.getString("disponible_version", null) ?: return
        if (!esMasNueva(version, BuildConfig.VERSION_NAME)) return
        val info = Actualizacion(
            version,
            preferencias.getString("disponible_notas", "").orEmpty(),
            preferencias.getString("disponible_url", "").orEmpty(),
            preferencias.getLong("disponible_bytes", 0),
            preferencias.getString("disponible_sha256", null),
        )
        _estado.value = EstadoActualizacion.Disponible(info)
        mostrarAviso(info)
    }

    fun mostrarAviso(info: Actualizacion) {
        _aviso.value = info
    }

    /** «Más tarde» cierra el aviso hasta la próxima apertura de la app. */
    fun cerrarAviso() {
        _aviso.value = null
    }

    fun comprobar(avisar: Boolean = false) {
        if (_estado.value is EstadoActualizacion.Buscando || _estado.value is EstadoActualizacion.Descargando ||
            _estado.value == EstadoActualizacion.Instalando
        ) return
        _estado.value = EstadoActualizacion.Buscando
        ambito.launch {
            _estado.value = try {
                val info = withContext(Dispatchers.IO) { buscar() }
                preferencias.edit()
                    .putLong("ultima", System.currentTimeMillis())
                    .putString("version_consultada", BuildConfig.VERSION_NAME)
                    .putString("disponible_version", info?.version)
                    .putString("disponible_notas", info?.notas)
                    .putString("disponible_url", info?.url)
                    .putLong("disponible_bytes", info?.bytes ?: 0)
                    .putString("disponible_sha256", info?.sha256)
                    .apply()
                if (avisar && info != null) _aviso.value = info
                if (info == null) EstadoActualizacion.AlDia else EstadoActualizacion.Disponible(info)
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo consultar GitHub", e)
                EstadoActualizacion.Error(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    private fun buscar(): Actualizacion? {
        val conexion = URL("https://api.github.com/repos/$REPO/releases?per_page=30").openConnection() as HttpURLConnection
        conexion.setRequestProperty("Accept", "application/vnd.github+json")
        conexion.setRequestProperty("User-Agent", "BookOS-Player-Android")
        conexion.connectTimeout = 15_000
        conexion.readTimeout = 15_000
        val releases = try {
            if (conexion.responseCode != 200) error("GitHub respondió ${conexion.responseCode}")
            JSONArray(conexion.inputStream.use { it.readBytes().decodeToString() })
        } finally {
            conexion.disconnect()
        }
        for (i in 0 until releases.length()) {
            val r = releases.getJSONObject(i)
            val etiqueta = r.optString("tag_name")
            if (r.optBoolean("draft") || r.optBoolean("prerelease") || !etiqueta.startsWith(PREFIJO)) continue
            val version = etiqueta.removePrefix(PREFIJO)
            if (!esMasNueva(version, BuildConfig.VERSION_NAME)) return null
            val adjuntos = r.getJSONArray("assets")
            val apk = (0 until adjuntos.length()).map(adjuntos::getJSONObject)
                .firstOrNull { it.optString("name").endsWith(".apk") } ?: continue
            return Actualizacion(
                version = version,
                notas = r.optString("body"),
                url = apk.getString("browser_download_url"),
                bytes = apk.optLong("size"),
                sha256 = apk.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"),
            )
        }
        return null
    }

    /**
     * Notas y fecha de la release de una versión concreta, para «Acerca de».
     * null si no está publicada (una build de depuración o una sin subir).
     */
    suspend fun publicacion(version: String): Publicacion? = withContext(Dispatchers.IO) {
        val conexion = URL("https://api.github.com/repos/$REPO/releases/tags/$PREFIJO$version").openConnection() as HttpURLConnection
        conexion.setRequestProperty("Accept", "application/vnd.github+json")
        conexion.setRequestProperty("User-Agent", "BookOS-Player-Android")
        conexion.connectTimeout = 15_000
        conexion.readTimeout = 15_000
        try {
            when (conexion.responseCode) {
                200 -> JSONObject(conexion.inputStream.use { it.readBytes().decodeToString() }).let { r ->
                    Publicacion(
                        notas = r.optString("body"),
                        fecha = r.optString("published_at").takeIf { it.isNotEmpty() }?.let(Instant::parse),
                        url = r.optString("html_url"),
                    )
                }
                404 -> null
                else -> throw IOException("GitHub respondió ${conexion.responseCode}")
            }
        } finally {
            conexion.disconnect()
        }
    }

    fun descargarEInstalar(info: Actualizacion) {
        if (_estado.value is EstadoActualizacion.Descargando || _estado.value == EstadoActualizacion.Instalando) return
        mostrarAviso(info)
        _estado.value = EstadoActualizacion.Descargando(info, 0, info.bytes)
        ambito.launch {
            try {
                val apk = withContext(Dispatchers.IO) { descargar(info) }
                _estado.value = EstadoActualizacion.Instalando
                notificar(info, null)
                withContext(Dispatchers.IO) { instalar(apk) }
            } catch (e: Exception) {
                Log.w(TAG, "Falló la actualización", e)
                NotificationManagerCompat.from(contexto).cancel(ID_NOTIFICACION)
                _estado.value = EstadoActualizacion.Error(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    private fun descargar(info: Actualizacion): File {
        val carpeta = File(contexto.cacheDir, "actualizacion").apply { deleteRecursively(); mkdirs() }
        val destino = File(carpeta, "BookOS-Player.apk")
        val resumen = MessageDigest.getInstance("SHA-256")
        val conexion = URL(info.url).openConnection() as HttpURLConnection
        conexion.setRequestProperty("User-Agent", "BookOS-Player-Android")
        conexion.connectTimeout = 15_000
        conexion.readTimeout = 30_000
        try {
            if (conexion.responseCode != 200) error("GitHub respondió ${conexion.responseCode}")
            val total = conexion.contentLengthLong.takeIf { it > 0 } ?: info.bytes
            var leidos = 0L
            var ultimoAviso = 0f
            var ultimoAvisoMs = SystemClock.elapsedRealtime()
            _estado.value = EstadoActualizacion.Descargando(info, 0, total)
            notificar(info, if (total > 0) 0f else null)
            conexion.inputStream.use { entrada ->
                destino.outputStream().use { salida ->
                    val bufer = ByteArray(64 * 1024)
                    while (true) {
                        val n = entrada.read(bufer)
                        if (n < 0) break
                        salida.write(bufer, 0, n)
                        resumen.update(bufer, 0, n)
                        leidos += n
                        val avance = EstadoActualizacion.Descargando(info, leidos, total)
                        _estado.value = avance
                        val ahora = SystemClock.elapsedRealtime()
                        // La interfaz sigue los bytes; las notificaciones se limitan para que Android no las descarte.
                        if ((total > 0 && (avance.fraccion - ultimoAviso >= 0.02f || leidos == total)) ||
                            (total <= 0 && ahora - ultimoAvisoMs >= 1_000)
                        ) {
                            ultimoAviso = avance.fraccion
                            ultimoAvisoMs = ahora
                            notificar(info, avance.fraccion.takeIf { total > 0 })
                        }
                    }
                }
            }
        } finally {
            conexion.disconnect()
        }
        val obtenido = resumen.digest().joinToString("") { "%02x".format(it) }
        if (info.sha256 != null && !obtenido.equals(info.sha256, ignoreCase = true)) {
            destino.delete()
            error(contexto.getString(R.string.actualizacion_danada))
        }
        return destino
    }

    private fun instalar(apk: File) {
        val instalador = contexto.packageManager.packageInstaller
        val parametros = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(contexto.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = instalador.createSession(parametros)
        instalador.openSession(id).use { sesion ->
            sesion.openWrite("BookOS-Player.apk", 0, apk.length()).use { salida ->
                apk.inputStream().use { it.copyTo(salida) }
                sesion.fsync(salida)
            }
            val respuesta = PendingIntent.getBroadcast(
                contexto, id, Intent(contexto, ReceptorInstalacion::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            sesion.commit(respuesta.intentSender)
        }
    }

    internal fun terminarConError(mensaje: String) {
        NotificationManagerCompat.from(contexto).cancel(ID_NOTIFICACION)
        _estado.value = EstadoActualizacion.Error(mensaje)
    }

    /** Live Update con el avance de la descarga, como el temporizador. */
    private fun notificar(info: Actualizacion, fraccion: Float?) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(contexto, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val gestor = contexto.getSystemService(NotificationManager::class.java)
        if (gestor.getNotificationChannel(CANAL) == null) {
            gestor.createNotificationChannel(
                NotificationChannel(CANAL, contexto.getString(R.string.actualizaciones), NotificationManager.IMPORTANCE_LOW),
            )
        }
        val estilo = NotificationCompat.ProgressStyle()
        if (fraccion == null) estilo.setProgressIndeterminate(true)
        else estilo.setProgressSegments(listOf(NotificationCompat.ProgressStyle.Segment(100)))
            .setProgress((fraccion * 100).toInt())
        val n = NotificationCompat.Builder(contexto, CANAL)
            .setSmallIcon(R.drawable.ic_system_update)
            .setContentTitle(contexto.getString(R.string.actualizacion_descargando, info.version))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setRequestPromotedOngoing(true)
            .setShortCriticalText(fraccion?.let { "${(it * 100).toInt()} %" } ?: "…")
            .setStyle(estilo)
            .build()
        NotificationManagerCompat.from(contexto).notify(ID_NOTIFICACION, n)
    }

    companion object {
        private const val TAG = "BookOS.Actualizador"
        const val REPO = "bookos-os/BookOS-Player"
        const val PREFIJO = "android-v"
        private const val CANAL = "actualizaciones"
        internal const val ID_NOTIFICACION = 30

        /** Compara «0.8.10» con «0.8.9» por números, no como texto. Lo que va tras un guion no cuenta. */
        fun esMasNueva(candidata: String, actual: String): Boolean {
            fun partes(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            val a = partes(candidata)
            val b = partes(actual)
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = a.getOrElse(i) { 0 }
                val y = b.getOrElse(i) { 0 }
                if (x != y) return x > y
            }
            return false
        }
    }
}

/** Respuesta del instalador: pide confirmación al usuario o informa del fallo. */
class ReceptorInstalacion : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (val estado = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                    ?.let { context.app.actualizador.confirmarInstalacion(it) }
            }
            PackageInstaller.STATUS_SUCCESS -> NotificationManagerCompat.from(context).cancel(Actualizador.ID_NOTIFICACION)
            else -> context.app.actualizador.terminarConError(
                intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Error $estado",
            )
        }
    }
}
