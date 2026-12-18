package com.bookos.player.discord

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class PresenciaDiscord(contexto: Context, private val ambito: CoroutineScope) {
    enum class Estado { NO_DISPONIBLE, COMPROBANDO, DESCONECTADO, AUTORIZANDO, CONECTANDO, LISTO, COMPARTIENDO, DESVINCULANDO, ERROR, ALMACEN, REVOCACION, CADUCADO }
    private val sdk = DiscordSdkPlatform
    private val boveda by lazy { BovedaDiscord(contexto, sdk.application) }
    private val hilo = Handler(Looper.getMainLooper())
    private val carga = MutableStateFlow(if (sdk.available) Estado.COMPROBANDO else Estado.NO_DISPONIBLE)
    val estado = carga.asStateFlow()
    private val enlace = MutableStateFlow(false)
    val vinculada = enlace.asStateFlow()
    private var iniciado = false
    private var actividad: ActividadDiscord? = null
    private var enviada: ActividadDiscord? = null
    private var handle = 0L
    private var lista = false
    private var persistiendo = false
    private var revocando = false
    private var identidad = 0
    private var proximo = 0L
    private var limite = 0L
    private var cerrarInactiva = 0L
    private val eventos = ArrayDeque<Pair<Int, String>>()

    init {
        if (sdk.available) sdk.callback = { id, dato -> eventos.addLast(id to dato) }
    }

    fun preparar(activity: Activity) {
        sdk.prepare(activity)
    }

    fun activar() {
        if (iniciado || !sdk.available) return
        iniciado = true
        ambito.launch {
            val guardado = withContext(almacen) { runCatching { boveda.leer() } }
            guardado.getOrNull()?.fill(0)
            enlace.value = guardado.getOrNull() != null
            carga.value = when {
                guardado.isFailure -> Estado.ALMACEN
                enlace.value -> Estado.LISTO
                else -> Estado.DESCONECTADO
            }
            restaurar()
        }
    }

    fun conectar() {
        if (carga.value !in setOf(Estado.DESCONECTADO, Estado.ERROR, Estado.CADUCADO)) return
        if (enlace.value) {
            if (lista && handle != 0L) {
                enviada = null
                proximo = 0L
                carga.value = Estado.LISTO
            } else recuperar()
        } else if (abrir(Estado.AUTORIZANDO)) {
            sdk.login(handle)
            bombear()
        }
    }

    fun desvincular() {
        if (!sdk.available || carga.value in setOf(Estado.DESVINCULANDO, Estado.COMPROBANDO)) return
        // Do not wait for local storage to clear a card or stop publishing.
        carga.value = Estado.DESVINCULANDO
        lista = false
        if (handle != 0L) sdk.clear(handle)
        val espera = ++identidad
        ambito.launch {
            val token = withContext(almacen) {
                val guardado = runCatching { boveda.leer() }
                val borrado = runCatching { boveda.borrar() }.isSuccess
                Triple(guardado.getOrNull(), borrado, guardado.isFailure)
            }
            if (identidad != espera) { token.first?.fill(0); return@launch }
            enlace.value = false
            persistiendo = false
            borrado = token.second
            if (handle != 0L || token.first != null && abrir(Estado.DESVINCULANDO)) {
                revocando = true
                sdk.revoke(handle, token.first)
                limite = SystemClock.elapsedRealtime() + 8_000
                bombear()
            } else carga.value = when {
                !borrado -> Estado.ALMACEN
                token.third -> Estado.REVOCACION
                else -> Estado.DESCONECTADO
            }
            token.first?.fill(0)
        }
    }

    fun reproduccion(actual: ActividadDiscord?) {
        if (!sdk.available) return
        actividad = actual
        if (actual == null) {
            if (lista && enviada != null && handle != 0L) sdk.clear(handle)
            enviada = null
            if (lista && carga.value != Estado.DESVINCULANDO) {
                carga.value = Estado.LISTO
                cerrarInactiva = SystemClock.elapsedRealtime() + 15_000
            }
        } else {
            cerrarInactiva = 0L
            activar()
            restaurar()
        }
    }

    private fun restaurar() {
        if (enlace.value && actividad != null && carga.value == Estado.LISTO && handle == 0L) recuperar()
    }

    private fun recuperar() {
        if (!abrir(Estado.CONECTANDO)) return
        val espera = identidad
        ambito.launch {
            val guardado = withContext(almacen) { runCatching { boveda.leer() } }
            val refresh = guardado.getOrNull()
            if (identidad == espera && handle != 0L) {
                if (refresh == null) {
                    cerrar()
                    carga.value = if (guardado.isFailure) Estado.ALMACEN else Estado.DESCONECTADO
                    enlace.value = false
                } else {
                    sdk.restore(handle, refresh)
                    bombear()
                }
            }
            refresh?.fill(0)
        }
    }

    private fun abrir(estado: Estado): Boolean {
        if (handle != 0L || !sdk.available) return false
        val id = sdk.application.toULongOrNull() ?: return false
        handle = runCatching { sdk.create(id.toLong()) }.getOrDefault(0L)
        if (handle == 0L) { carga.value = Estado.ERROR; return false }
        identidad++
        limite = SystemClock.elapsedRealtime() + 120_000
        carga.value = estado
        return true
    }

    private var borrado = true
    private fun callback(tipo: Int, dato: String) {
        if (carga.value == Estado.DESVINCULANDO) {
            // Callbacks already in the queue before revoke must not re-save a token.
            if (revocando && (tipo == 4 || tipo == 5 && dato == "revoke_unconfirmed")) {
                cerrar()
                carga.value = if (!borrado) Estado.ALMACEN else if (tipo == 4) Estado.DESCONECTADO else Estado.REVOCACION
            }
            return
        }
        when (tipo) {
            1 -> carga.value = Estado.AUTORIZANDO
            2 -> { lista = false; carga.value = Estado.CONECTANDO; limite = SystemClock.elapsedRealtime() + 120_000 }
            3 -> {
                lista = true; enviada = null; proximo = 0L
                carga.value = Estado.LISTO
                if (actividad == null) {
                    sdk.clear(handle)
                    cerrarInactiva = SystemClock.elapsedRealtime() + 15_000
                }
            }
            4 -> {
                cerrar()
                if (enlace.value) carga.value = Estado.ERROR else carga.value = Estado.DESCONECTADO
            }
            5 -> {
                if (dato == "presence_failed") {
                    enviada = null
                    carga.value = Estado.ERROR // streaming may retry; credentials stay linked
                } else {
                    cerrar(); carga.value = Estado.ERROR
                }
            }
            6 -> {
                val token = dato.toByteArray()
                if (!BovedaDiscord.valida(token)) { token.fill(0); cerrar(); carga.value = Estado.ALMACEN; return }
                persistiendo = true
                val espera = identidad
                ambito.launch {
                    // Ordered on the storage dispatcher so unlink cannot be
                    // followed by a late/canceled token write.
                    val ok = withContext(almacen) {
                        runCatching { boveda.guardar(token) }.isSuccess.also {
                            if (!it) runCatching { boveda.borrar() }
                        }
                    }
                    token.fill(0)
                    if (espera != identidad) return@launch
                    persistiendo = false
                    enlace.value = ok
                    if (!ok) {
                        sdk.clear(handle)
                        carga.value = Estado.DESVINCULANDO
                        revocando = true
                        sdk.revoke(handle, null)
                        limite = SystemClock.elapsedRealtime() + 8_000
                        borrado = false
                    }
                }
            }
            7 -> {
                cerrar()
                enlace.value = false
                carga.value = Estado.CADUCADO
                ambito.launch { withContext(almacen) { runCatching { boveda.borrar() } } }
            }
            8 -> if (lista && actividad != null) carga.value = Estado.COMPARTIENDO
        }
    }

    private val almacen = Dispatchers.IO.limitedParallelism(1)
    private fun bombear() {
        hilo.removeCallbacks(pulso)
        if (handle != 0L) hilo.post(pulso)
    }

    private val pulso = object : Runnable {
        override fun run() {
            if (handle == 0L) return
            sdk.pump(handle)
            while (handle != 0L && eventos.isNotEmpty()) {
                val (tipo, dato) = eventos.removeFirst()
                callback(tipo, dato)
            }
            if (handle == 0L) return
            val hoy = SystemClock.elapsedRealtime()
            if (carga.value == Estado.DESVINCULANDO) {
                if (revocando && limite != 0L && hoy >= limite) {
                    cerrar()
                    carga.value = if (borrado) Estado.REVOCACION else Estado.ALMACEN
                    return
                }
            } else {
                if (!lista && hoy >= limite) { cerrar(); carga.value = Estado.ERROR; return }
                if (lista && cerrarInactiva != 0L && hoy >= cerrarInactiva && !persistiendo) {
                    cerrar(); carga.value = if (enlace.value) Estado.LISTO else Estado.DESCONECTADO
                    return
                }
                val datos = actividad
                if (lista && enlace.value && !persistiendo && datos != null && datos != enviada && hoy >= proximo) {
                    enviada = datos
                    proximo = hoy + 4_000
                    sdk.activity(handle, datos.titulo.toByteArray(), datos.artista.toByteArray(),
                        datos.album.toByteArray(), datos.portada.toByteArray(), datos.inicio, datos.fin)
                }
            }
            // Only while authenticating or a playback session is active.
            hilo.postDelayed(this, 250)
        }
    }

    private fun cerrar() {
        identidad++
        if (handle != 0L) { sdk.destroy(handle); handle = 0L }
        hilo.removeCallbacks(pulso)
        eventos.clear()
        lista = false
        revocando = false
        enviada = null
        persistiendo = false
        cerrarInactiva = 0L
    }
}
