package com.bookos.player

import android.content.Context
import android.content.ContextWrapper
import android.os.SystemClock
import com.bookos.player.vinculo.Vinculo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import java.net.ServerSocket
import java.util.concurrent.Executors

/** Mide la espera de red con el descargador real, sin depender de un ordenador vinculado. */
fun medirTransferencia(contexto: Context): String = runBlocking {
    val servidor = ServerSocket(0)
    val conexiones = Executors.newFixedThreadPool(2)
    val aceptar = Thread {
        repeat(16) {
            val socket = servidor.accept()
            conexiones.submit {
                socket.use {
                    val entrada = it.getInputStream()
                    fun linea(): String = buildString {
                        while (true) {
                            val c = entrada.read()
                            if (c < 0 || c == 10) break
                            if (c != 13) append(c.toChar())
                        }
                    }
                    linea()
                    var longitud = 0
                    while (true) {
                        val cabecera = linea()
                        if (cabecera.isEmpty()) break
                        if (cabecera.startsWith("Content-Length:", true)) longitud = cabecera.substringAfter(':').trim().toInt()
                    }
                    repeat(longitud) { entrada.read() }
                    // La latencia fija permite comparar ambas estrategias con
                    // la misma red; no pretende medir el Wi-Fi del usuario.
                    Thread.sleep(150)
                    val salida = it.getOutputStream()
                    salida.write("HTTP/1.1 200 OK\r\nContent-Length: 8192\r\nConnection: close\r\n\r\n".toByteArray())
                    salida.write(ByteArray(8192) { 42 })
                    salida.flush()
                }
            }
        }
    }.apply { start() }
    val aislado = object : ContextWrapper(contexto) {
        override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences("prueba-$name", mode)
    }
    aislado.getSharedPreferences("vinculo", Context.MODE_PRIVATE).edit()
        .putString("codigo", "0123456789ABCDEF").putString("host", "127.0.0.1")
        .putInt("puerto", servidor.localPort).commit()
    val vinculo = Vinculo(aislado)
    suspend fun descargar(i: Int) = vinculo.descargar("$i.opus") { entrada ->
        val datos = entrada.readBytes()
        check(datos.size == 8192 && datos.all { it == 42.toByte() }) { "Transferencia incompleta" }
    }
    try {
        val antes = SystemClock.elapsedRealtime()
        repeat(8) { descargar(it) }
        val secuencial = SystemClock.elapsedRealtime() - antes
        val inicio = SystemClock.elapsedRealtime()
        coroutineScope {
            (0 until 8).chunked(2).forEach { lote -> lote.map { async(Dispatchers.IO) { descargar(it) } }.awaitAll() }
        }
        val paralelo = SystemClock.elapsedRealtime() - inicio
        "8 archivos, latencia controlada de 150 ms: secuencial=$secuencial ms; dos conexiones=$paralelo ms"
    } finally {
        servidor.close()
        conexiones.shutdownNow()
        aceptar.join(1000)
        aislado.getSharedPreferences("vinculo", Context.MODE_PRIVATE).edit().clear().commit()
    }
}
