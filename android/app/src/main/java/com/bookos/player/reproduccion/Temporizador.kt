package com.bookos.player.reproduccion

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.bookos.player.MainActivity
import com.bookos.player.R
import com.bookos.player.app
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

sealed interface ModoTemporizador {
    data object Apagado : ModoTemporizador
    data class Minutos(val totalMs: Long, val finMs: Long) : ModoTemporizador
    data object FinPista : ModoTemporizador
}

/**
 * Temporizador de apagado. No se guarda: uno que sobreviviera a cerrar la app
 * pararía la música a destiempo la próxima vez. El servicio hace el fundido y
 * la pausa; aquí solo el estado y la notificación en vivo.
 */
class Temporizador(private val contexto: Context) {
    private val _modo = MutableStateFlow<ModoTemporizador>(ModoTemporizador.Apagado)
    val modo: StateFlow<ModoTemporizador> = _modo

    fun minutos(n: Int) {
        val total = n * 60_000L
        _modo.value = ModoTemporizador.Minutos(total, System.currentTimeMillis() + total)
        notificar()
    }

    fun finDePista() {
        _modo.value = ModoTemporizador.FinPista
        notificar()
    }

    fun cancelar() {
        _modo.value = ModoTemporizador.Apagado
        NotificationManagerCompat.from(contexto).cancel(ID_NOTIFICACION)
    }

    /**
     * Live Update de Android 16+: la cuenta atrás sale como chip en la barra de
     * estado y arriba del todo en la pantalla de bloqueo. En versiones
     * anteriores la misma notificación queda como una normal con barra de
     * progreso (NotificationCompat se encarga del estilo).
     */
    fun notificar() {
        val modo = _modo.value
        if (modo == ModoTemporizador.Apagado) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(contexto, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        crearCanal(contexto)
        val abrir = PendingIntent.getActivity(
            contexto, 0, Intent(contexto, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val cancelar = PendingIntent.getBroadcast(
            contexto, 0, Intent(contexto, ReceptorTemporizador::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(contexto, CANAL)
            .setSmallIcon(R.drawable.ic_bedtime)
            .setContentTitle(contexto.getString(R.string.temporizador))
            .setContentIntent(abrir)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setRequestPromotedOngoing(true)
            .addAction(0, contexto.getString(R.string.temporizador_desactivar), cancelar)
        when (modo) {
            is ModoTemporizador.Minutos -> {
                val restante = (modo.finMs - System.currentTimeMillis()).coerceAtLeast(0)
                val minutos = ((restante + 59_999) / 60_000).toInt()
                n.setContentText(contexto.getString(R.string.temporizador_para_en, minutos))
                    .setShortCriticalText(contexto.getString(R.string.temporizador_min_corto, minutos))
                    .setWhen(modo.finMs)
                    .setShowWhen(true)
                    .setUsesChronometer(true)
                    .setChronometerCountDown(true)
                    .setStyle(
                        NotificationCompat.ProgressStyle()
                            .setProgressSegments(listOf(NotificationCompat.ProgressStyle.Segment(1000)))
                            .setProgress((1000 * (modo.totalMs - restante) / modo.totalMs).toInt()),
                    )
            }
            ModoTemporizador.FinPista -> n.setContentText(contexto.getString(R.string.temporizador_al_terminar))
                .setShortCriticalText(contexto.getString(R.string.temporizador_pista_corto))
                .setStyle(NotificationCompat.ProgressStyle().setProgressIndeterminate(true))
            ModoTemporizador.Apagado -> return
        }
        NotificationManagerCompat.from(contexto).notify(ID_NOTIFICACION, n.build())
    }

    companion object {
        private const val CANAL = "temporizador"
        private const val ID_NOTIFICACION = 20

        fun crearCanal(contexto: Context) {
            val gestor = contexto.getSystemService(NotificationManager::class.java)
            if (gestor.getNotificationChannel(CANAL) != null) return
            // Importancia baja: los Live Updates solo excluyen la mínima, y el
            // temporizador no debe sonar ni vibrar a quien se está durmiendo.
            gestor.createNotificationChannel(
                NotificationChannel(CANAL, contexto.getString(R.string.temporizador), NotificationManager.IMPORTANCE_LOW),
            )
        }
    }
}

class ReceptorTemporizador : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = context.app.temporizador.cancelar()
}
