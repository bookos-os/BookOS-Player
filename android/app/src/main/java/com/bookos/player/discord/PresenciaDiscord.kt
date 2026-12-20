package com.bookos.player.discord

import android.content.Context
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebStorage
import com.bookos.player.vinculo.FalloVinculo
import com.bookos.player.vinculo.Vinculo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.FileNotFoundException
import java.io.IOException
import java.security.KeyStore

/**
 * El móvil no habla con Discord: manda lo que suena al ordenador vinculado y es
 * BookOS de escritorio quien lo publica con la app de Discord abierta allí.
 */
internal class PresenciaDiscord(contexto: Context, private val vinculo: Vinculo) {
    enum class Estado { DESCONECTADO, LISTO, COMPARTIENDO, SIN_RESPUESTA, RECHAZADO, PC_ANTIGUO, APAGADO_EN_PC }

    private val preferencias = contexto.getSharedPreferences("presencia_discord", Context.MODE_PRIVATE)
    private val compartir = MutableStateFlow(preferencias.getBoolean("compartir", false))
    val habilitada = compartir.asStateFlow()
    private val carga = MutableStateFlow(if (compartir.value) Estado.LISTO else Estado.DESCONECTADO)
    val estado = carga.asStateFlow()
    private val sonando = MutableStateFlow<ActividadDiscord?>(null)

    init {
        borrarCuentaAntigua()
        CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
            // Solo hay algo que retirar si antes se llegó a enviar una canción.
            var enviada = false
            // collectLatest: una canción nueva cancela los latidos de la anterior.
            combine(compartir, sonando) { activo, actual -> actual.takeIf { activo } }.collectLatest { actual ->
                if (actual == null) {
                    if (enviada) enviar(null)
                    enviada = false
                    carga.value = if (compartir.value) Estado.LISTO else Estado.DESCONECTADO
                } else {
                    enviada = true
                    // El escritorio la da por perdida a los 45 s sin noticias.
                    while (true) {
                        enviar(actual)
                        delay(15_000)
                    }
                }
            }
        }
    }

    fun configurar(activo: Boolean) {
        compartir.value = activo
        preferencias.edit().putBoolean("compartir", activo).apply()
    }

    fun reproduccion(actual: ActividadDiscord?) {
        sonando.value = actual
    }

    private suspend fun enviar(actual: ActividadDiscord?) {
        val datos = JSONObject()
        if (actual != null) {
            // Posición y no instante de inicio: los relojes del móvil y del PC no tienen por qué coincidir.
            datos.put("titulo", actual.titulo)
                .put("artista", actual.artista)
                .put("album", actual.album)
                .put("portada", actual.portada)
                .put("posicion", (System.currentTimeMillis() - actual.inicio * 1000).coerceAtLeast(0))
                .put("duracion", if (actual.fin > 0) (actual.fin - actual.inicio) * 1000 else 0)
        }
        try {
            val activado = JSONObject(vinculo.pedir("actividad", datos)).optBoolean("discord")
            carga.value = when {
                !activado -> Estado.APAGADO_EN_PC
                actual == null -> Estado.LISTO
                else -> Estado.COMPARTIENDO
            }
        } catch (e: FalloVinculo) {
            carga.value = if (e.motivo == FalloVinculo.Motivo.RECHAZADO) Estado.RECHAZADO else Estado.SIN_RESPUESTA
        } catch (e: FileNotFoundException) {
            carga.value = Estado.PC_ANTIGUO
        } catch (e: IOException) {
            Log.w("BookOS.Discord", "El ordenador no aceptó la actividad", e)
            carga.value = Estado.SIN_RESPUESTA
        }
    }

    /**
     * Las compilaciones con inicio de sesión guardaban el token de la cuenta.
     * Se borra al actualizar, sin tocar las cookies de YouTube del mismo WebView.
     */
    private fun borrarCuentaAntigua() {
        if (!preferencias.contains("token")) return
        preferencias.edit().remove("token").apply()
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry("bookos_discord_token")
        WebStorage.getInstance().deleteOrigin("https://discord.com")
        val cookies = CookieManager.getInstance()
        cookies.getCookie("https://discord.com")?.split(";")?.forEach { cookie ->
            val vacia = cookie.substringBefore('=').trim() + "=; Max-Age=0; Path=/"
            cookies.setCookie("https://discord.com", vacia)
            cookies.setCookie("https://discord.com", "$vacia; Domain=.discord.com")
        }
    }
}
