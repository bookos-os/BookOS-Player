package com.bookos.player.youtube

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import com.bookos.player.MainActivity
import com.bookos.player.R
import com.bookos.player.app
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.isActive

/** El trabajo pertenece al servicio, no a la pantalla que lanzó la descarga. */
class ServicioDescargasYouTube : Service() {
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var trabajo: Job? = null
    private var ultimaNotificacion = 0L
    private var ultimoInicio = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == PAUSAR) { stopSelf(); return START_NOT_STICKY }
        val gestor = getSystemService(NotificationManager::class.java)
        gestor.createNotificationChannel(NotificationChannel(CANAL, getString(R.string.descargas), NotificationManager.IMPORTANCE_LOW))
        startForeground(ID, notificacion(app.descargasYouTube.estado.value))
        ultimoInicio = startId
        iniciarTrabajo()
        return START_REDELIVER_INTENT
    }

    private fun iniciarTrabajo() {
        if (trabajo?.isActive == true) return
        val gestor = getSystemService(NotificationManager::class.java)
        trabajo = ambito.launch {
            try {
                withContext(Dispatchers.IO) {
                    app.descargasYouTube.ejecutar { estado ->
                        val ahora = SystemClock.elapsedRealtime()
                        if (ahora - ultimaNotificacion >= 1000) {
                            gestor.notify(ID, notificacion(estado))
                            ultimaNotificacion = ahora
                        }
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                android.util.Log.e("BookOS.Descargas", "Se detuvo la cola de descargas", e)
                app.descargasYouTube.falloDeTrabajo()
            } finally {
                trabajo = null
                val estado = app.descargasYouTube.estado.value
                // Una petición nueva puede llegar justo cuando termina la última:
                // el hilo principal decide si sigue la cola o se cierra el servicio.
                if (ambito.isActive && estado.pendientes.isNotEmpty() && estado.aviso == null) iniciarTrabajo()
                else stopSelfResult(ultimoInicio)
            }
        }
    }

    override fun onDestroy() {
        ambito.cancel()
        app.descargasYouTube.interrumpir()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onTimeout(startId: Int, fgsType: Int) { stopSelf() }

    private fun notificacion(estado: EstadoDescargas): android.app.Notification {
        val abrir = PendingIntent.getActivity(this, 40,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_ABRIR_DESCARGAS, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val pausar = PendingIntent.getService(this, 41, Intent(this, ServicioDescargasYouTube::class.java).setAction(PAUSAR), PendingIntent.FLAG_IMMUTABLE)
        val actual = estado.actual
        val fraccion = if (actual != null && actual.total > 0) ((actual.bytes * 100) / actual.total).toInt().coerceIn(0, 100) else 0
        return NotificationCompat.Builder(this, CANAL)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(actual?.cancion?.titulo ?: getString(R.string.descargas))
            .setContentText(resources.getQuantityString(R.plurals.descargas_pendientes, estado.pendientes.size, estado.pendientes.size))
            .setContentIntent(abrir).setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setProgress(100, fraccion, actual == null || actual.total <= 0)
            .addAction(0, getString(R.string.pausar), pausar)
            .build()
    }

    companion object {
        private const val CANAL = "youtube-descargas"
        private const val ID = 40
        private const val PAUSAR = "com.bookos.player.PAUSAR_DESCARGAS"
    }
}
