package com.bookos.player

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import com.bookos.player.datos.Caratulas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

fun comprobarCaratulas(contexto: Context): String = runBlocking {
    val carpeta = File(contexto.cacheDir, "prueba-caratulas-${System.nanoTime()}").apply { mkdirs() }
    val aislado = object : ContextWrapper(contexto) { override fun getCacheDir() = carpeta }
    val bitmap = Bitmap.createBitmap(768, 768, Bitmap.Config.RGB_565).apply { eraseColor(Color.RED) }
    val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    bitmap.recycle()
    val solicitudes = AtomicInteger()
    val fallo = AtomicReference<Throwable?>()
    val servidor = ServerSocket(0)
    val atender = Thread {
        try {
            while (!servidor.isClosed) servidor.accept().use { socket ->
                val entrada = socket.getInputStream().bufferedReader()
                while (!entrada.readLine().isNullOrEmpty()) { }
                solicitudes.incrementAndGet()
                Thread.sleep(200)
                socket.getOutputStream().apply {
                    write("HTTP/1.1 200 OK\r\nContent-Type: image/png\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    write(bytes)
                    flush()
                }
            }
        } catch (e: java.net.SocketException) {
            if (!servidor.isClosed) fallo.set(e)
        } catch (e: Throwable) { fallo.set(e) }
    }.apply { start() }
    try {
        val url = "http://127.0.0.1:${servidor.localPort}/caratula.png"
        val caratulas = Caratulas(aislado)
        val inicio = SystemClock.elapsedRealtime()
        val imagenes = listOf(144, 384, 768, 512, 144, 768).map { lado ->
            async(Dispatchers.IO) { caratulas.cargar(url, lado) }
        }.awaitAll()
        val frio = SystemClock.elapsedRealtime() - inicio
        check(imagenes.all { it != null && Color.red(it.getPixel(0, 0)) > 240 }) { "Falta una carátula o se alteró la imagen" }
        check(solicitudes.get() == 1) { "Se repitió la descarga de la misma imagen: ${solicitudes.get()}" }
        check(caratulas.enCache(url, 384) != null) { "La carátula no se conserva en memoria" }
        val nuevaInstancia = Caratulas(aislado)
        val antes = SystemClock.elapsedRealtime()
        check(nuevaInstancia.cargar(url, 768) != null) { "No se recuperó la carátula del disco" }
        val disco = SystemClock.elapsedRealtime() - antes
        check(solicitudes.get() == 1) { "La reapertura volvió a pedir la imagen a Internet" }
        check(nuevaInstancia.enCache(url, 144) != null) { "Se ignoró la imagen grande al pedir una miniatura" }
        val urlRota = "http://127.0.0.1:${servidor.localPort}/reparada.png"
        val nombre = java.security.MessageDigest.getInstance("SHA-256").digest(urlRota.toByteArray()).joinToString("") { "%02x".format(it) }
        File(carpeta, "caratulas/$nombre").writeText("imagen incompleta")
        check(nuevaInstancia.cargar(urlRota, 144) != null && solicitudes.get() == 2) { "No se recuperó una carátula corrupta" }
        fallo.get()?.let { throw it }
        "6 cargas simultáneas: una petición; carga inicial=$frio ms; nueva instancia desde disco=$disco ms; miniatura reutilizada y caché corrupta recuperada"
    } finally {
        servidor.close()
        atender.join(1000)
        carpeta.deleteRecursively()
    }
}
