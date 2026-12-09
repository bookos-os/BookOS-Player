package com.bookos.player.vinculo

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class Ordenador(val codigo: String, val nombre: String, val host: String, val puerto: Int)

/** Por qué no se pudo hablar con el ordenador; la interfaz lo traduce. */
class FalloVinculo(val motivo: Motivo) : Exception(motivo.name) {
    enum class Motivo {
        /** El código no tiene 16 caracteres válidos. */
        CODIGO,
        /** Ningún ordenador contesta: apagado, otra red o la app cerrada. */
        SIN_RESPUESTA,
        /** Contesta, pero con otro código: se renovó o se tecleó mal. */
        RECHAZADO,
    }
}

/**
 * Enlace con BookOS Player de escritorio por la red local (ver vinculo.rs).
 *
 * Todo lo que va y viene, salvo el audio, va cifrado con AES-256-GCM con la
 * clave que sale del código. Android lo trae de serie desde la API 19, así que
 * no hace falta ninguna biblioteca.
 */
class Vinculo(contexto: Context) {
    private val preferencias = contexto.getSharedPreferences("vinculo", Context.MODE_PRIVATE)
    private val _ordenador = MutableStateFlow(leer())
    val ordenador: StateFlow<Ordenador?> = _ordenador
    private val azar = SecureRandom()

    private fun leer(): Ordenador? {
        val codigo = preferencias.getString("codigo", null) ?: return null
        return Ordenador(
            codigo,
            preferencias.getString("nombre", null).orEmpty(),
            preferencias.getString("host", null).orEmpty(),
            preferencias.getInt("puerto", PUERTO),
        )
    }

    private fun guardar(o: Ordenador) {
        preferencias.edit()
            .putString("codigo", o.codigo)
            .putString("nombre", o.nombre)
            .putString("host", o.host)
            .putInt("puerto", o.puerto)
            .apply()
        _ordenador.value = o
    }

    fun desvincular() {
        preferencias.edit().clear().apply()
        _ordenador.value = null
    }

    /**
     * Prueba el código contra las direcciones del QR y, si no hay o no
     * contestan, contra los ordenadores que respondan al descubrimiento.
     */
    suspend fun vincular(codigoTecleado: String, hosts: List<String> = emptyList(), puerto: Int = PUERTO): Ordenador =
        withContext(Dispatchers.IO) {
            val codigo = normalizar(codigoTecleado) ?: throw FalloVinculo(FalloVinculo.Motivo.CODIGO)
            var rechazado = false
            for (host in (hosts + descubrir()).distinct()) {
                val provisional = Ordenador(codigo, "", host, puerto)
                try {
                    val hola = JSONObject(peticion(provisional, "hola", JSONObject()))
                    return@withContext provisional.copy(nombre = hola.optString("nombre")).also(::guardar)
                } catch (e: FalloVinculo) {
                    if (e.motivo == FalloVinculo.Motivo.RECHAZADO) rechazado = true
                }
            }
            throw FalloVinculo(if (rechazado) FalloVinculo.Motivo.RECHAZADO else FalloVinculo.Motivo.SIN_RESPUESTA)
        }

    /** Respuesta en claro (JSON) de una operación con el ordenador vinculado. */
    suspend fun pedir(operacion: String, parametros: JSONObject = JSONObject()): String = withContext(Dispatchers.IO) {
        conOrdenador { peticion(it, operacion, parametros) }
    }

    /** El audio llega en claro y se vuelca a [destino] sin pasar entero por memoria. */
    suspend fun descargar(nombre: String, destino: (InputStream) -> Unit) = withContext(Dispatchers.IO) {
        conOrdenador { o ->
            val conexion = abrir(o, "archivo", JSONObject().put("nombre", nombre), lectura = 60_000)
            try {
                conexion.inputStream.use(destino)
            } finally {
                conexion.disconnect()
            }
        }
    }

    /** La foto de un artista, en claro. Sin foto en el ordenador, FileNotFoundException. */
    suspend fun fotoArtista(nombre: String, idioma: String, destino: (InputStream) -> Unit) = withContext(Dispatchers.IO) {
        conOrdenador { o ->
            // Si el ordenador tiene que buscarla, tarda lo que su conexión a YouTube.
            val conexion = abrir(o, "foto_artista", JSONObject().put("nombre", nombre).put("idioma", idioma), lectura = 30_000)
            try {
                conexion.inputStream.use(destino)
            } finally {
                conexion.disconnect()
            }
        }
    }

    /**
     * Si la dirección guardada ya no contesta (el router dio otra IP al
     * ordenador), se busca de nuevo en la red antes de dar el error.
     */
    private fun <T> conOrdenador(accion: (Ordenador) -> T): T {
        val o = _ordenador.value ?: throw FalloVinculo(FalloVinculo.Motivo.SIN_RESPUESTA)
        try {
            return accion(o)
        } catch (e: FalloVinculo) {
            if (e.motivo != FalloVinculo.Motivo.SIN_RESPUESTA) throw e
        }
        for (host in descubrir().filter { it != o.host }) {
            val nuevo = o.copy(host = host)
            try {
                return accion(nuevo).also { guardar(nuevo) }
            } catch (_: FalloVinculo) {
            }
        }
        throw FalloVinculo(FalloVinculo.Motivo.SIN_RESPUESTA)
    }

    private fun peticion(o: Ordenador, operacion: String, parametros: JSONObject): String {
        val conexion = abrir(o, operacion, parametros, lectura = 20_000)
        try {
            val cifrada = conexion.inputStream.use { it.readBytes() }
            val clara = descifrar(clave(o.codigo), "respuesta:$operacion", cifrada)
                ?: throw FalloVinculo(FalloVinculo.Motivo.RECHAZADO)
            return String(clara, Charsets.UTF_8)
        } finally {
            conexion.disconnect()
        }
    }

    private fun abrir(o: Ordenador, operacion: String, parametros: JSONObject, lectura: Int): HttpURLConnection {
        val cuerpo = cifrar(
            clave(o.codigo),
            "peticion:$operacion",
            parametros.put("t", System.currentTimeMillis()).toString().toByteArray(),
        )
        val conexion = try {
            (URL("http", o.host, o.puerto, "/v1/$operacion").openConnection() as HttpURLConnection).apply {
                // En la red de casa contesta en milisegundos: esperar más solo
                // retrasa probar la siguiente dirección.
                connectTimeout = 3_000
                readTimeout = lectura
                requestMethod = "POST"
                doOutput = true
                setFixedLengthStreamingMode(cuerpo.size)
                outputStream.use { it.write(cuerpo) }
            }
        } catch (e: IOException) {
            Log.i(TAG, "${o.host}:${o.puerto} no contesta a $operacion: $e")
            throw FalloVinculo(FalloVinculo.Motivo.SIN_RESPUESTA)
        }
        val codigo = try {
            conexion.responseCode
        } catch (e: IOException) {
            Log.i(TAG, "${o.host}:${o.puerto} cortó $operacion: $e")
            conexion.disconnect()
            throw FalloVinculo(FalloVinculo.Motivo.SIN_RESPUESTA)
        }
        if (codigo == 403) {
            conexion.disconnect()
            throw FalloVinculo(FalloVinculo.Motivo.RECHAZADO)
        }
        if (codigo == 404) {
            conexion.disconnect()
            throw FileNotFoundException("El ordenador no tiene lo pedido en $operacion")
        }
        if (codigo != 200) {
            conexion.disconnect()
            throw IOException("El ordenador respondió $codigo a $operacion")
        }
        return conexion
    }

    /** Ordenadores con BookOS Player que contestan al saludo por difusión UDP. */
    private fun descubrir(): List<String> = try {
        DatagramSocket().use { socket ->
            socket.broadcast = true
            socket.soTimeout = 1_200
            socket.send(DatagramPacket(SALUDO, SALUDO.size, InetAddress.getByName("255.255.255.255"), PUERTO))
            val encontrados = mutableListOf<String>()
            val bufer = ByteArray(64)
            while (true) {
                val paquete = DatagramPacket(bufer, bufer.size)
                try {
                    socket.receive(paquete)
                } catch (_: SocketTimeoutException) {
                    break
                }
                if (String(paquete.data, 0, paquete.length).startsWith("BOOKOS1 ")) {
                    paquete.address.hostAddress?.let(encontrados::add)
                }
            }
            encontrados
        }
    } catch (e: IOException) {
        // Sin Wi-Fi no hay a quién preguntar.
        emptyList()
    }

    private fun cifrar(clave: SecretKeySpec, contexto: String, datos: ByteArray): ByteArray {
        val nonce = ByteArray(12).also(azar::nextBytes)
        val cifra = Cipher.getInstance("AES/GCM/NoPadding")
        cifra.init(Cipher.ENCRYPT_MODE, clave, GCMParameterSpec(128, nonce))
        cifra.updateAAD(contexto.toByteArray())
        return nonce + cifra.doFinal(datos)
    }

    private fun descifrar(clave: SecretKeySpec, contexto: String, datos: ByteArray): ByteArray? {
        if (datos.size < 12 + 16) return null
        val cifra = Cipher.getInstance("AES/GCM/NoPadding")
        cifra.init(Cipher.DECRYPT_MODE, clave, GCMParameterSpec(128, datos, 0, 12))
        cifra.updateAAD(contexto.toByteArray())
        return try {
            cifra.doFinal(datos, 12, datos.size - 12)
        } catch (_: AEADBadTagException) {
            null
        }
    }

    companion object {
        private const val TAG = "BookOS.Vinculo"
        const val PUERTO = 47833
        private val SALUDO = "BOOKOS1?".toByteArray()
        private const val ALFABETO = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

        /** Los datos del QR: `bookosplayer://vincular?c=…&h=…&p=…&n=…`. */
        fun desdeEnlace(uri: Uri): Triple<String, List<String>, Int>? {
            if (uri.scheme != "bookosplayer" || uri.host != "vincular") return null
            val codigo = uri.getQueryParameter("c") ?: return null
            val hosts = listOfNotNull(uri.getQueryParameter("h"))
            val puerto = uri.getQueryParameter("p")?.toIntOrNull() ?: PUERTO
            return Triple(codigo, hosts, puerto)
        }

        /**
         * Base32 de Crockford, como el escritorio: admite minúsculas, guiones
         * y espacios, y lee I/L como 1 y O como 0. Devuelve los 16 caracteres
         * canónicos o null si no es un código.
         */
        fun normalizar(codigo: String): String? {
            val limpio = codigo.uppercase().filterNot { it == '-' || it.isWhitespace() }
                .map { when (it) { 'I', 'L' -> '1'; 'O' -> '0'; else -> it } }
                .joinToString("")
            return limpio.takeIf { it.length == 16 && it.all { c -> c in ALFABETO } }
        }

        internal fun bytesDe(codigo: String): ByteArray {
            var bits = 0
            var cuantos = 0
            val salida = ByteArray(10)
            var i = 0
            for (c in codigo) {
                bits = (bits shl 5) or ALFABETO.indexOf(c)
                cuantos += 5
                if (cuantos >= 8) {
                    cuantos -= 8
                    salida[i++] = (bits shr cuantos).toByte()
                }
            }
            return salida
        }

        internal fun clave(codigo: String): SecretKeySpec {
            val resumen = MessageDigest.getInstance("SHA-256").run {
                update("BookOS Player vinculo 1".toByteArray())
                digest(bytesDe(codigo))
            }
            return SecretKeySpec(resumen, "AES")
        }
    }
}
