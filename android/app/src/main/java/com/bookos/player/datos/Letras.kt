package com.bookos.player.datos

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.Normalizer
import kotlin.math.abs

data class Verso(val inicioMs: Long, val finMs: Long, val texto: String, val pausa: Boolean = false)

sealed interface Letra {
    data class Sincronizada(val versos: List<Verso>) : Letra
    data class Plana(val lineas: List<String>) : Letra
}

/**
 * Letras: .lrc junto al audio, la incrustada en el archivo (USLT / LYRICS, la
 * lee el servicio al abrir la pista) y, si se permite, LRCLIB. Lo descargado se
 * guarda en la app porque desde Android 11 no se puede escribir junto al audio.
 */
class Letras(contexto: Context) {
    private val carpeta = File(contexto.filesDir, "letras")

    suspend fun local(c: Cancion, incrustada: String?): Letra? = withContext(Dispatchers.IO) {
        cacheDe(c).takeIf { it.isFile }?.readText()?.let(::analizar)
            ?: lrcJunto(c)?.let(::analizar)
            ?: incrustada?.takeIf { it.isNotBlank() }?.let(::analizar)
    }

    // En Android 8–10 se lee el .lrc de al lado. Desde 11 el permiso de audio
    // no deja abrir archivos que no son multimedia: canRead() da false y se
    // sigue con la incrustada o la de internet.
    private fun lrcJunto(c: Cancion): String? {
        val lrc = File(c.ruta.substringBeforeLast('.') + ".lrc")
        return runCatching { lrc.takeIf { it.canRead() }?.readText() }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    suspend fun descargar(c: Cancion): Letra? = withContext(Dispatchers.IO) {
        val texto = try {
            Lrclib.descargar(c.titulo, c.artista, c.album, c.duracionMs / 1000)
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo consultar LRCLIB", e)
            throw e
        }
        if (texto.isBlank()) return@withContext null
        carpeta.mkdirs()
        cacheDe(c).writeText(texto)
        analizar(texto)
    }

    /** Letra que llega del ordenador junto a la canción. */
    fun guardar(ruta: String, texto: String) {
        carpeta.mkdirs()
        cacheDe(ruta).writeText(texto)
    }

    fun borrarCache() {
        carpeta.deleteRecursively()
    }

    fun ocupado(): Long = carpeta.walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    private fun cacheDe(c: Cancion): File = cacheDe(c.ruta)

    private fun cacheDe(ruta: String): File {
        val hash = MessageDigest.getInstance("SHA-1").digest(ruta.toByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(carpeta, "$hash.lrc")
    }

    companion object {
        private const val TAG = "BookOS.Letras"
        private val MARCA_VERSO = Regex("\\[(\\d+):(\\d{2})(?:[.:](\\d{1,3}))?]")
        private val MARCA_PALABRA = Regex("<\\d+:\\d{2}(?:[.:]\\d{1,3})?>")
        private val DESFASE = Regex("\\[offset:([+-]?\\d+)]", RegexOption.IGNORE_CASE)
        private val CABECERA = Regex("^\\[(?:ti|ar|al|au|by|offset|re|ve|length):[^]]*]$", RegexOption.IGNORE_CASE)

        private fun ms(min: String, seg: String, fraccion: String?): Long {
            val f = fraccion.orEmpty()
            val milis = if (f.isEmpty()) 0 else ("0.$f".toDouble() * 1000).toLong()
            return min.toLong() * 60_000 + seg.toLong() * 1000 + milis
        }

        fun analizar(contenido: String): Letra? {
            val desfase = DESFASE.find(contenido)?.groupValues?.get(1)?.toLongOrNull() ?: 0
            val versos = ArrayList<Verso>()
            for (linea in contenido.lineSequence()) {
                val tiempos = MARCA_VERSO.findAll(linea).toList()
                val ultimo = tiempos.lastOrNull() ?: continue
                // Las marcas <mm:ss> del LRC mejorado son por palabra; aquí se
                // resalta el verso entero y solo estorbarían en el texto.
                val texto = MARCA_PALABRA.replace(linea.substring(ultimo.range.last + 1), "").trim()
                for (t in tiempos) {
                    val (min, seg, fraccion) = t.destructured
                    versos += Verso(ms(min, seg, fraccion) - desfase, Long.MAX_VALUE, texto)
                }
            }
            if (versos.isNotEmpty()) {
                versos.sortBy { it.inicioMs }
                val conFin = versos.mapIndexed { i, v -> v.copy(finMs = versos.getOrNull(i + 1)?.inicioMs ?: Long.MAX_VALUE) }
                return Letra.Sincronizada(conPausas(conFin))
            }
            // Sin marcas de tiempo (USLT plano o texto): legible, sin seguimiento.
            val lineas = contenido.lineSequence().map { it.trim() }
                .filter { it.isNotEmpty() && !CABECERA.matches(it) }.toList()
            return lineas.takeIf { it.isNotEmpty() }?.let(Letra::Plana)
        }

        /**
         * Los tramos sin voz se marcan como pausa: la intro, las líneas vacías
         * del LRC y los huecos largos. Por debajo de 4 s (3 s si el LRC ya
         * marca la pausa) apenas se veían antes del verso siguiente y solo
         * hacían saltar la lista. Mismos umbrales que en escritorio.
         */
        private fun conPausas(lista: List<Verso>): List<Verso> {
            val salida = ArrayList<Verso>(lista.size + 8)
            if (lista.first().inicioMs >= 4000) salida += Verso(0, lista.first().inicioMs, "", pausa = true)
            lista.forEachIndexed { i, verso ->
                if (verso.texto.isEmpty()) {
                    if (verso.finMs - verso.inicioMs >= 3000) salida += verso.copy(pausa = true)
                    return@forEachIndexed
                }
                val siguiente = lista.getOrNull(i + 1)
                if (siguiente == null || siguiente.texto.isEmpty()) {
                    salida += verso
                    return@forEachIndexed
                }
                // Sin el final real del verso se estima: 1 s más 0,2 s por carácter.
                val finCantado = verso.inicioMs + 1000 + verso.texto.length * 200L
                if (siguiente.inicioMs - finCantado >= 4000) {
                    salida += verso.copy(finMs = finCantado)
                    salida += Verso(finCantado, siguiente.inicioMs, "", pausa = true)
                } else {
                    salida += verso
                }
            }
            return salida
        }

        /** Índice del verso que suena en [posicionMs], o -1 antes del primero. */
        fun versoActivo(versos: List<Verso>, posicionMs: Long): Int {
            var bajo = 0
            var alto = versos.size - 1
            var encontrado = -1
            while (bajo <= alto) {
                val medio = (bajo + alto) ushr 1
                if (versos[medio].inicioMs <= posicionMs) {
                    encontrado = medio
                    bajo = medio + 1
                } else {
                    alto = medio - 1
                }
            }
            return encontrado
        }
    }
}

/** Cliente de LRCLIB, traducido de descargar_letra.py con la misma búsqueda. */
object Lrclib {
    private const val AGENTE = "BookOS Player (https://github.com/bookos-os/BookOS-Player)"

    // Adornos de los títulos de YouTube que LRCLIB nunca tiene: «(Official Video)»,
    // «[SFM]», «(feat. …)», «| (The Coffin of …)», «~».
    private val ADORNOS = Regex(
        "\\s*(?:[(\\[][^)\\]]*(?:official|video|audio|lyric|letra|visuali[sz]er|feat\\.?|ft\\.|sfm|mv|hd|4k)[^)\\]]*[)\\]]" +
            "|\\[[^]]*]|\\|.*$|~+\\s*$)",
        RegexOption.IGNORE_CASE,
    )

    private fun consultar(ruta: String, parametros: Map<String, String>): Any? {
        val consulta = parametros.entries.joinToString("&") { (k, v) ->
            "$k=" + URLEncoder.encode(v, "UTF-8")
        }
        val conexion = URL("https://lrclib.net/api/$ruta?$consulta").openConnection() as HttpURLConnection
        conexion.setRequestProperty("User-Agent", AGENTE)
        conexion.connectTimeout = 15_000
        conexion.readTimeout = 15_000
        return try {
            val texto = conexion.inputStream.use { it.readBytes().decodeToString() }
            if (texto.trimStart().startsWith("[")) JSONArray(texto) else JSONObject(texto)
        } catch (_: FileNotFoundException) {
            null // 404: no hay letra
        } finally {
            conexion.disconnect()
        }
    }

    internal fun normalizado(texto: String) =
        Normalizer.normalize(texto, Normalizer.Form.NFKC).lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")

    internal fun limpiarTitulo(titulo: String, artistas: List<String>): String {
        var limpio = ADORNOS.replace(titulo, "").trim()
        // «Artista - Canción» en el título de muchos vídeos.
        if (" - " in limpio) {
            val delante = limpio.substringBefore(" - ")
            val detras = limpio.substringAfter(" - ")
            if (artistas.any { normalizado(it) in normalizado(delante) || normalizado(delante) in normalizado(it) }) {
                limpio = detras
            }
        }
        return ADORNOS.replace(limpio, "").trim().ifEmpty { titulo }
    }

    // La coincidencia exacta de /api/get falla con títulos de YouTube y con
    // varios artistas en uno («A, B, C»): se busca por el título limpio y el
    // primer artista, se exige que algún artista coincida y que la duración no
    // se aleje más de 3 s (con más margen entraban remix y slowed desfasados).
    private fun buscar(titulo: String, artista: String, duracion: Long): String {
        val artistas = artista.split(",").map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf(artista) }
        val nombre = limpiarTitulo(titulo, artistas)
        fun lista(p: Map<String, String>) = consultar("search", p) as? JSONArray
        var resultados = lista(mapOf("track_name" to nombre, "artist_name" to artistas[0]))
        if (resultados == null || resultados.length() == 0) resultados = lista(mapOf("q" to "${artistas[0]} $nombre"))
        // «FNAF: The Ultimate Fright»: el prefijo es la franquicia, no el título.
        if ((resultados == null || resultados.length() == 0) && ":" in nombre) {
            resultados = lista(mapOf("track_name" to nombre.substringAfterLast(":").trim(), "artist_name" to artistas[0]))
        }
        resultados ?: return ""
        val buscados = artistas.map(::normalizado)
        for (i in 0 until resultados.length()) {
            val r = resultados.getJSONObject(i)
            val letra = r.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" } ?: continue
            val suyo = normalizado(r.optString("artistName"))
            if (suyo.isEmpty() || buscados.none { it.isNotEmpty() && (it in suyo || suyo in it) }) continue
            if (duracion > 0 && abs(r.optDouble("duration", 0.0) - duracion) > 3) continue
            return letra.trim()
        }
        return ""
    }

    fun descargar(titulo: String, artista: String, album: String, duracion: Long): String {
        val parametros = buildMap {
            put("track_name", titulo)
            put("artist_name", artista)
            if (album.isNotBlank()) put("album_name", album)
            if (duracion > 0) put("duration", duracion.toString())
        }
        val exacta = consultar("get", parametros) as? JSONObject
        val letra = exacta?.optString("syncedLyrics")?.takeIf { it.isNotBlank() && it != "null" }
        return letra?.trim() ?: buscar(titulo, artista, duracion)
    }
}
