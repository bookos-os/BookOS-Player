package com.bookos.player

import android.app.Activity
import android.app.Instrumentation
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.SystemClock
import androidx.media3.datasource.DataSpec
import com.bookos.player.datos.cancionDeYouTube
import com.bookos.player.youtube.DescargasYouTube
import com.bookos.player.youtube.transferirAudioYouTube
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import kotlinx.coroutines.delay
import java.io.IOException
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicReference
import java.io.File

fun comprobarReanudacionYouTube(contexto: Context): String = runBlocking {
    val carpeta = File(contexto.cacheDir, "prueba-reanudacion-${System.nanoTime()}").apply { mkdirs() }
    val aislado = object : ContextWrapper(contexto) {
        override fun getFilesDir() = carpeta
        override fun getExternalFilesDir(type: String?) = carpeta
        override fun startForegroundService(intent: Intent) = ComponentName(contexto, MainActivity::class.java)
    }
    val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    try {
        val fuente = contexto.app.audioYouTube.fuente("dQw4w9WgXcQ")
        check(listOf("itag", "clen", "lmt").all { !fuente.uri.getQueryParameter(it).isNullOrBlank() }) { "El origen no permite identificar la copia parcial" }
        val pista = cancionDeYouTube("dQw4w9WgXcQ", "Prueba de reanudación", "Artista", "Álbum", 213000, null)
        val gestor = DescargasYouTube(aislado, alcance)
        gestor.encolar(listOf(pista))
        repeat(100) { if (gestor.estado.value.pendientes.isEmpty()) delay(50) }
        check(gestor.estado.value.pendientes.isNotEmpty()) { "No se guardó la cola de prueba" }
        val trabajo = launch(Dispatchers.IO) {
            gestor.ejecutar { e -> if ((e.actual?.bytes ?: 0) >= 256 * 1024) cancel() }
        }
        trabajo.join()
        val parcial = File(carpeta, "youtube-audio/dQw4w9WgXcQ.parcial").length()
        check(trabajo.isCancelled && parcial > 0 && parcial < fuente.uri.getQueryParameter("clen")!!.toLong()) { "La pausa no conservó un archivo parcial" }
        val restaurada = DescargasYouTube(aislado, alcance)
        var primerAvance = 0L
        restaurada.ejecutar { e ->
            val bytes = e.actual?.bytes ?: 0
            if (primerAvance == 0L && bytes > 0) primerAvance = bytes
        }
        check(primerAvance == parcial && restaurada.archivo("dQw4w9WgXcQ") != null && restaurada.estado.value.pendientes.isEmpty()) { "La descarga empezó desde cero o no terminó" }
        val pendiente = pista.copy(ruta = "bookos-youtube://abcdefghijk", uriRemota = "bookos-youtube://abcdefghijk")
        restaurada.encolar(listOf(pendiente))
        repeat(100) { if (restaurada.estado.value.pendientes.isEmpty()) delay(50) }
        restaurada.cancelar(pendiente.ruta)
        repeat(100) { if (org.json.JSONObject(File(carpeta, "youtube-descargas.json").readText()).getJSONArray("pendientes").length() > 0) delay(50) }
        check(restaurada.estado.value.pendientes.isEmpty()) { "La descarga cancelada sigue en la cola" }
        "Pausa real: $parcial bytes conservados; cola restaurada; reanudación desde ese byte; audio completo y cancelación de pendiente comprobados"
    } finally {
        alcance.cancel()
        carpeta.deleteRecursively()
    }
}

fun medirDescargaYouTube(contexto: Context, comparar: Boolean): String {
    val inicio = SystemClock.elapsedRealtime()
    val fuente = contexto.app.audioYouTube.fuente("dQw4w9WgXcQ")
    val extraccion = SystemClock.elapsedRealtime() - inicio
    val resultados = mutableListOf("Extracción: $extraccion ms")
    var referencia: ByteArray? = null
    for (rango in if (comparar) listOf(false, true, true, false) else emptyList()) {
        val con = java.net.URL(fuente.uri.toString()).openConnection() as java.net.HttpURLConnection
        con.connectTimeout = 15000
        con.readTimeout = 20000
        if (rango) con.setRequestProperty("Range", "bytes=0-1048575")
        val antes = SystemClock.elapsedRealtime()
        try {
            val codigo = con.responseCode
            check(codigo in 200..299) { "Respuesta HTTP $codigo" }
            val cabeceras = SystemClock.elapsedRealtime() - antes
            val salida = java.io.ByteArrayOutputStream()
            con.inputStream.use { entrada ->
                val bufer = ByteArray(64 * 1024)
                while (salida.size() < 1048576 && SystemClock.elapsedRealtime() - antes < 20000) {
                    val n = entrada.read(bufer, 0, minOf(bufer.size, 1048576 - salida.size()))
                    if (n < 0) break
                    salida.write(bufer, 0, n)
                }
            }
            val datos = salida.toByteArray()
            val comparada = referencia
            if (comparada == null) referencia = datos else check(datos.copyOf(minOf(datos.size, comparada.size)).contentEquals(comparada.copyOf(minOf(datos.size, comparada.size)))) { "Los rangos cambiaron el contenido" }
            resultados += "Rango=$rango; HTTP=$codigo; cabeceras=$cabeceras ms; bytes=${datos.size}; total=${SystemClock.elapsedRealtime() - antes} ms"
        } finally { con.disconnect() }
    }
    val archivo = File(contexto.cacheDir, "prueba-velocidad-youtube.parcial")
    try {
        val antes = SystemClock.elapsedRealtime()
        runBlocking { transferirAudioYouTube(fuente.uri, archivo, {}, { _, _ -> }) }
        val primeros = referencia
        if (primeros != null) check(archivo.readBytes().copyOf(primeros.size).contentEquals(primeros)) { "El descargador cambió el contenido" }
        resultados += "Descargador por bloques: ${archivo.length()} bytes en ${SystemClock.elapsedRealtime() - antes} ms"
    } finally { archivo.delete() }
    return resultados.joinToString("\n")
}

fun comprobarRangosYouTube(contexto: Context): String = runBlocking {
    val datos = ByteArray(2 * 1024 * 1024 + 123) { (it * 31 + it / 257).toByte() }
    val servidor = ServerSocket(0)
    val falloServidor = AtomicReference<Throwable?>()
    val atender = Thread {
        try {
            while (!servidor.isClosed) servidor.accept().use { socket ->
                val entrada = socket.getInputStream().bufferedReader()
                val ruta = entrada.readLine().split(' ')[1]
                var rango = ""
                while (true) {
                    val linea = entrada.readLine() ?: break
                    if (linea.isEmpty()) break
                    if (linea.startsWith("Range:", true)) rango = linea.substringAfter(':').trim()
                }
                check(rango.startsWith("bytes=")) { "No se solicitó un rango" }
                val desde = rango.substringAfter('=').substringBefore('-').toInt()
                val hasta = minOf(rango.substringAfter('-').toInt(), datos.lastIndex)
                val completo = ruta == "/ignora" || (ruta == "/abandona" && desde > 0)
                val salida = socket.getOutputStream()
                if (completo) {
                    salida.write("HTTP/1.1 200 OK\r\nContent-Length: ${datos.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    if (ruta != "/abandona") salida.write(datos)
                } else {
                    val inicioCabecera = if (ruta == "/desplazado") desde + 1 else desde
                    val total = datos.size + if (ruta == "/cambia" && desde > 0) 1 else 0
                    salida.write("HTTP/1.1 206 Partial Content\r\nContent-Range: bytes $inicioCabecera-$hasta/$total\r\nContent-Length: ${hasta - desde + 1}\r\nConnection: close\r\n\r\n".toByteArray())
                    if (ruta != "/desplazado" && !(ruta == "/cambia" && desde > 0))
                        salida.write(datos, desde, hasta - desde + 1 - if (ruta == "/truncado") 17 else 0)
                }
                salida.flush()
            }
        } catch (e: java.net.SocketException) {
            if (!servidor.isClosed) falloServidor.set(e)
        } catch (e: Throwable) { falloServidor.set(e) }
    }.apply { start() }
    val archivo = File(contexto.cacheDir, "prueba-rangos.parcial")
    try {
        for (caso in listOf("normal", "ignora", "desplazado", "truncado", "cambia", "abandona")) {
            var ultimo = 0L
            var rechazado = false
            try {
                transferirAudioYouTube(android.net.Uri.parse("http://127.0.0.1:${servidor.localPort}/$caso"), archivo, {}, { bytes, total ->
                    check(bytes >= ultimo && total == datos.size.toLong()) { "Progreso incoherente" }
                    ultimo = bytes
                })
            } catch (_: IOException) { rechazado = true }
            if (caso in listOf("normal", "ignora")) {
                check(!rechazado && archivo.readBytes().contentEquals(datos) && ultimo == datos.size.toLong()) { "El audio no coincide: $caso" }
            } else check(rechazado) { "Se aceptó una respuesta incorrecta: $caso" }
        }
        archivo.writeBytes(datos.copyOf(1024 * 1024 + 17))
        var primerByte = -1L
        transferirAudioYouTube(android.net.Uri.parse("http://127.0.0.1:${servidor.localPort}/normal"), archivo, {}, { bytes, _ ->
            if (primerByte < 0) primerByte = bytes
        }, reanudar = true)
        check(primerByte == 1024 * 1024 + 17L && archivo.readBytes().contentEquals(datos)) { "La reanudación repitió o perdió bytes" }
        var completado = false
        val trabajo = launch {
            transferirAudioYouTube(android.net.Uri.parse("http://127.0.0.1:${servidor.localPort}/normal"), archivo, {}, { bytes, _ ->
                if (bytes >= 1024 * 1024) cancel()
            })
            completado = true
        }
        yield()
        trabajo.join()
        check(trabajo.isCancelled && !completado) { "La descarga ignoró la pausa" }
        falloServidor.get()?.let { throw it }
        "Rangos: audio íntegro de 3 bloques, servidor sin rangos, rechazo de rangos desplazados, incompletos o cambiantes y cancelación comprobados"
    } finally {
        servidor.close()
        atender.join(1000)
        archivo.delete()
    }
}

fun comprobarDescarga(instrumentacion: Instrumentation, actividad: Activity): String {
    val contexto = instrumentacion.targetContext
    val descargas = contexto.app.descargasYouTube
    val pista = cancionDeYouTube("jNQXAC9IVRw", "Me at the zoo", "jawed", "YouTube", 19000,
        "https://i.ytimg.com/vi/jNQXAC9IVRw/hqdefault.jpg")
    instrumentacion.runOnMainSync { descargas.encolar(listOf(pista)) }
    val inicio = SystemClock.elapsedRealtime()
    var enviadaAlFondo = false
    while (SystemClock.elapsedRealtime() - inicio < 90000) {
        if (descargas.estado.value.activa && !enviadaAlFondo) {
            instrumentacion.runOnMainSync { actividad.moveTaskToBack(true) }
            enviadaAlFondo = true
        }
        if (pista.ruta.substringAfter("://") in descargas.disponibles.value) break
        if (descargas.estado.value.fallidas.isNotEmpty()) error("La descarga falló: ${descargas.estado.value.fallidas.values}")
        Thread.sleep(100)
    }
    val archivo = descargas.archivo("jNQXAC9IVRw") ?: error("No apareció el audio descargado")
    check(archivo.length() > 0) { "El audio está vacío" }
    val resuelta = contexto.app.audioYouTube.resolveDataSpec(DataSpec(android.net.Uri.parse(pista.ruta)))
    check(resuelta.uri.scheme == "file") { "El reproductor sigue pidiendo la canción a la red" }
    val modificada = archivo.lastModified()
    val colaPausada = descargas.estado.value.takeIf { !it.activa }?.pendientes
    instrumentacion.runOnMainSync { descargas.encolar(listOf(pista, pista)) }
    Thread.sleep(500)
    if (colaPausada != null) check(!descargas.estado.value.activa && descargas.estado.value.pendientes == colaPausada) { "Se reanudó una cola pausada al pedir una copia ya guardada" }
    check(descargas.estado.value.pendientes.none { it.ruta == pista.ruta } && archivo.lastModified() == modificada) { "Se volvió a descargar un audio ya guardado" }
    contexto.startActivity(Intent(contexto, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    instrumentacion.waitForIdleSync()
    Thread.sleep(500)
    return "Audio guardado: ${archivo.length()} bytes; URI local; copia repetida omitida; trabajo en segundo plano=$enviadaAlFondo"
}

fun comprobarColaPersistente(contexto: Context): String {
    val carpeta = File(contexto.cacheDir, "prueba-cola-descargas").apply { mkdirs() }
    val aislado = object : ContextWrapper(contexto) {
        override fun getFilesDir() = carpeta
        override fun getExternalFilesDir(type: String?) = carpeta
        override fun startForegroundService(intent: Intent): ComponentName = ComponentName(contexto, MainActivity::class.java)
    }
    val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    try {
        val pista = cancionDeYouTube("abcdefghijk", "Pendiente", "Artista", "Álbum", 100000, null)
        val cola = DescargasYouTube(aislado, alcance)
        cola.encolar(listOf(pista, pista))
        val inicio = SystemClock.elapsedRealtime()
        while (!File(carpeta, "youtube-descargas.json").isFile && SystemClock.elapsedRealtime() - inicio < 5000) Thread.sleep(50)
        val restaurada = DescargasYouTube(aislado, alcance)
        check(restaurada.estado.value.pendientes == listOf(pista)) { "La cola no se conserva o contiene duplicados" }
        check(!restaurada.estado.value.activa) { "Una cola restaurada aparece como activa sin servicio" }
        return "Cola pendiente conservada sin duplicados al reconstruir el gestor"
    } finally {
        alcance.cancel()
        carpeta.deleteRecursively()
    }
}

fun comprobarSincronizacionPublica(contexto: Context): String {
    val carpeta = File(contexto.cacheDir, "prueba-lista-youtube").apply { mkdirs() }
    val aislado = object : ContextWrapper(contexto) {
        override fun getFilesDir() = carpeta
        override fun getExternalFilesDir(type: String?) = carpeta
        override fun startForegroundService(intent: Intent): ComponentName = ComponentName(contexto, MainActivity::class.java)
    }
    val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val estado = contexto.app.estado
    val propia = cancionDeYouTube("jNQXAC9IVRw", "Me at the zoo", "jawed", "YouTube", 19000, null)
    estado.registrarRemotas(listOf(propia))
    val id = estado.crearLista("Prueba de vínculo público", listOf(propia.ruta))
    estado.editarLista(id) { it.copy(youtubeId = "PL8dPuuaLjXtOAKed_MxxWBNaPno5h3Zs8", youtubeTitulo = "Origen público") }
    try {
        val gestor = DescargasYouTube(aislado, alcance)
        gestor.sincronizarLista(id)
        val inicio = SystemClock.elapsedRealtime()
        while (id in gestor.sincronizando.value && SystemClock.elapsedRealtime() - inicio < 60000) Thread.sleep(100)
        check(gestor.erroresListas.value[id] == null) { "No se pudo leer la lista pública: ${gestor.erroresListas.value[id]}" }
        val lista = estado.listas.value.single { it.id == id }
        check(lista.rutas.first() == propia.ruta && lista.rutas.size > 1) { "Se perdió la canción propia o no llegaron novedades" }
        val nuevas = lista.rutas.size - 1
        return "Vínculo público leído sin sesión; añadidas=$nuevas; canción propia conservada"
    } finally {
        alcance.cancel()
        estado.borrarLista(id)
        carpeta.deleteRecursively()
    }
}
