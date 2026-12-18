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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.delay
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
 * la última le dejaría sin manifiesto. Aquí se elige la versión numérica
 * más nueva entre las publicaciones con un APK.
 *
 * No hace falta firma aparte como en Windows: Android rechaza instalar encima
 * un APK firmado con otra clave.
 */
class Actualizador(private val contexto: Context, private val ambito: CoroutineScope) {
    private val _estado = MutableStateFlow<EstadoActualizacion>(EstadoActualizacion.Inactivo)
    val estado: StateFlow<EstadoActualizacion> = _estado
    private val preferencias = contexto.getSharedPreferences("actualizacion", Context.MODE_PRIVATE)
    private val _aviso = MutableStateFlow<Actualizacion?>(null)
    /** La oferta visible. Buscar a mano puede abrirla, sin instalar nada automáticamente. */
    val aviso: StateFlow<Actualizacion?> = _aviso

    private var actividadVisible: Activity? = null
    private var confirmacionLocal: Intent? = null
    private var aplazadaEnEstaSesion: String? = null
    private var ultimoIntentoMs: Long? = null

    private val sesionGuardada get() = preferencias.getInt("sesion_instalador", -1)
    private fun ocupado() = when (estado.value) {
        EstadoActualizacion.Buscando, is EstadoActualizacion.Descargando, EstadoActualizacion.Instalando -> true
        else -> sesionGuardada >= 0
    }

    fun alReanudar(actividad: Activity) {
        actividadVisible = actividad
        abrirConfirmacionPendiente()
        val sesion = sesionGuardada
        if (sesion >= 0) {
            _estado.value = EstadoActualizacion.Instalando
            ambito.launch {
                // Dar tiempo a que llegue el resultado tras cerrar el instalador.
                delay(750)
                if (sesionGuardada == sesion && actividadVisible === actividad &&
                    contexto.packageManager.packageInstaller.getSessionInfo(sesion) == null
                ) terminarConError(contexto.getString(R.string.actualizacion_instalacion_interrumpida))
            }
        }
    }

    fun alPausar(actividad: Activity) {
        if (actividadVisible === actividad) actividadVisible = null
    }

    internal fun confirmarInstalacion(intent: Intent) {
        // Android impide abrir el instalador desde un receptor cuando la app está en segundo plano.
        confirmacionLocal = intent
        preferencias.edit().putString("confirmacion", intent.toUri(Intent.URI_INTENT_SCHEME)).apply()
        _estado.value = EstadoActualizacion.Instalando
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
        val actividad = actividadVisible?.takeUnless { it.isFinishing || it.isDestroyed } ?: return
        val pendiente = preferencias.getString("confirmacion", null) ?: return
        try {
            actividad.startActivity(confirmacionLocal ?: Intent.parseUri(pendiente, Intent.URI_INTENT_SCHEME))
            confirmacionLocal = null
            preferencias.edit().remove("confirmacion").apply()
            NotificationManagerCompat.from(contexto).cancel(ID_NOTIFICACION)
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo abrir la confirmación de Android", e)
            descartarSesion()
            terminarConError(contexto.getString(R.string.actualizacion_instalacion_interrumpida))
        }
    }

    /** La comprobación de inicio no es un sondeo en segundo plano. */
    fun comprobarSiToca() {
        if (ocupado() || preferencias.contains("confirmacion")) return
        val info = disponibleGuardada()
        if (PoliticaActualizacion.toca(preferencias.getString("version_consultada", null), BuildConfig.VERSION_NAME,
                preferencias.getLong("ultima", 0), System.currentTimeMillis(), info != null)) {
            if (ultimoIntentoMs?.let { SystemClock.elapsedRealtime() - it < PoliticaActualizacion.PAUSA_REINTENTO_MS } == true) return
            comprobar(automatico = true)
            return
        }
        if (info != null) {
            _estado.value = EstadoActualizacion.Disponible(info)
            ofrecer(info, automatico = true)
        } else {
            _estado.value = EstadoActualizacion.AlDia
        }
    }

    private fun disponibleGuardada(): Actualizacion? {
        val version = preferencias.getString("disponible_version", null) ?: return null
        if (!esMasNueva(version, BuildConfig.VERSION_NAME)) return null
        val url = preferencias.getString("disponible_url", null)?.takeUnless(String::isBlank) ?: return null
        return Actualizacion(
            version,
            preferencias.getString("disponible_notas", "").orEmpty(),
            url,
            preferencias.getLong("disponible_bytes", 0),
            preferencias.getString("disponible_sha256", null),
        )
    }

    private fun ofrecer(info: Actualizacion, automatico: Boolean) {
        if (!automatico || (contexto.app.estado.ajustes.value.buscarActualizaciones &&
                aplazadaEnEstaSesion != info.version)
        ) mostrarAviso(info)
    }

    fun mostrarAviso(info: Actualizacion) {
        _aviso.value = info
    }

    /** «Más tarde» no vuelve a interrumpir en cada giro/reanudación de esta sesión. */
    fun cerrarAviso() {
        _aviso.value?.let { aplazadaEnEstaSesion = it.version }
        _aviso.value = null
    }

    fun comprobar(automatico: Boolean = false) {
        if (ocupado() || preferencias.contains("confirmacion")) return
        ultimoIntentoMs = SystemClock.elapsedRealtime()
        _estado.value = EstadoActualizacion.Buscando
        ambito.launch {
            try {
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
                _estado.value = if (info == null) EstadoActualizacion.AlDia else EstadoActualizacion.Disponible(info)
                if (info == null) _aviso.value = null else ofrecer(info, automatico)
            } catch (e: CancellationException) {
                _estado.value = EstadoActualizacion.Inactivo
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo consultar GitHub", e)
                _estado.value = EstadoActualizacion.Error(e.message ?: e.javaClass.simpleName)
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
        val candidatas = mutableListOf<Actualizacion>()
        for (i in 0 until releases.length()) {
            val r = releases.getJSONObject(i)
            val etiqueta = r.optString("tag_name")
            if (r.optBoolean("draft") || r.optBoolean("prerelease") || !etiqueta.startsWith(PREFIJO)) continue
            val version = etiqueta.removePrefix(PREFIJO)
            val adjuntos = r.getJSONArray("assets")
            val apk = (0 until adjuntos.length()).map(adjuntos::getJSONObject)
                .firstOrNull { it.optString("name").endsWith(".apk") } ?: continue
            candidatas += Actualizacion(
                version = version,
                notas = r.optString("body"),
                url = apk.getString("browser_download_url"),
                bytes = apk.optLong("size"),
                sha256 = apk.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"),
            )
        }
        return PoliticaActualizacion.preferida(candidatas, BuildConfig.VERSION_NAME)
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
        if (ocupado() || preferencias.contains("confirmacion") ||
            !esMasNueva(info.version, BuildConfig.VERSION_NAME)
        ) return
        mostrarAviso(info)
        _estado.value = EstadoActualizacion.Descargando(info, 0, info.bytes)
        ambito.launch {
            try {
                val apk = withContext(Dispatchers.IO) { descargar(info) }
                _estado.value = EstadoActualizacion.Instalando
                notificar(info, null)
                withContext(Dispatchers.IO) { instalar(apk) }
            } catch (e: CancellationException) {
                descartarSesion()
                cerrarInstalacion()
                _estado.value = EstadoActualizacion.Disponible(info)
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Falló la actualización", e)
                descartarSesion()
                terminarConError(e.message ?: e.javaClass.simpleName)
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
        preferencias.edit().putInt("sesion_instalador", id).apply()
        instalador.openSession(id).use { sesion ->
            sesion.openWrite("BookOS-Player.apk", 0, apk.length()).use { salida ->
                apk.inputStream().use { it.copyTo(salida) }
                sesion.fsync(salida)
            }
            val respuesta = PendingIntent.getBroadcast(
                contexto, id, Intent(contexto, ReceptorInstalacion::class.java).putExtra(EXTRA_SESION, id),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            sesion.commit(respuesta.intentSender)
        }
    }

    internal fun coincideSesion(id: Int) = id >= 0 && id == sesionGuardada

    private fun descartarSesion() {
        val id = sesionGuardada
        if (id >= 0) runCatching { contexto.packageManager.packageInstaller.abandonSession(id) }
    }

    private fun cerrarInstalacion() {
        confirmacionLocal = null
        preferencias.edit().remove("confirmacion").remove("sesion_instalador").apply()
        NotificationManagerCompat.from(contexto).cancel(ID_NOTIFICACION)
    }

    internal fun terminarConError(mensaje: String) {
        cerrarInstalacion()
        _estado.value = EstadoActualizacion.Error(mensaje)
    }

    internal fun terminarInstalacion() {
        cerrarInstalacion()
        preferencias.edit().remove("disponible_version").remove("disponible_url").apply()
        _aviso.value = null
        _estado.value = EstadoActualizacion.AlDia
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
        internal const val EXTRA_SESION = "com.bookos.player.actualizacion.SESION"

        /** Compara «0.8.10» con «0.8.9» por números, no como texto. Lo que va tras un guion no cuenta. */
        fun esMasNueva(candidata: String, actual: String): Boolean =
            PoliticaActualizacion.comparar(candidata, actual) > 0
    }
}

/** Respuesta del instalador: pide confirmación al usuario o informa del fallo. */
class ReceptorInstalacion : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val actualizador = context.app.actualizador
        val id = intent.getIntExtra(Actualizador.EXTRA_SESION, -1)
        if (!actualizador.coincideSesion(id)) return
        when (val estado = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                    ?.let { actualizador.confirmarInstalacion(it) }
                    ?: actualizador.terminarConError(context.getString(R.string.actualizacion_instalacion_interrumpida))
            }
            PackageInstaller.STATUS_SUCCESS -> actualizador.terminarInstalacion()
            PackageInstaller.STATUS_FAILURE_ABORTED -> actualizador.terminarConError(
                context.getString(R.string.actualizacion_instalacion_cancelada),
            )
            else -> actualizador.terminarConError(
                intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Error $estado",
            )
        }
    }
}
