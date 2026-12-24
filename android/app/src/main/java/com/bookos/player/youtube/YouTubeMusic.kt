package com.bookos.player.youtube

import android.content.Context
import com.bookos.player.app
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class ListaYouTube(val id: String, val titulo: String, val detalle: String, val miniatura: String?)

data class PistaYouTube(
    val id: String,
    val titulo: String,
    val artista: String,
    val album: String,
    val duracion: String,
    val miniatura: String?,
)

/** La cookie ya no vale: hay que iniciar sesión de nuevo. */
class SesionCaducada : Exception()

/** Biblioteca de YouTube Music con la sesión iniciada en el móvil o importada. */
class YouTubeMusic(private val contexto: Context) {
    private val archivo = File(contexto.filesDir, "youtube-sesion.json")
    private val _conectado = MutableStateFlow(archivo.isFile)
    val conectado: StateFlow<Boolean> = _conectado
    private val _versionSesion = MutableStateFlow(0)
    val versionSesion: StateFlow<Int> = _versionSesion

    fun guardarSesion(cookie: String, authuser: String) {
        val temporal = File(archivo.parentFile, "youtube-sesion.json.tmp")
        temporal.writeText(JSONObject().put("cookie", cookie).put("authuser", authuser).toString())
        temporal.renameTo(archivo)
        _conectado.value = true
        _versionSesion.update { it + 1 }
    }

    fun cerrarSesion() {
        archivo.delete()
        _conectado.value = false
        _versionSesion.update { it + 1 }
    }

    suspend fun listas(): List<ListaYouTube> = withContext(Dispatchers.IO) {
        val listas = mutableListOf<ListaYouTube>()
        val vistos = mutableSetOf<String>()
        val esLista = { o: JSONObject -> o.has("musicTwoRowItemRenderer") }
        var respuesta = browse(JSONObject().put("browseId", "FEmusic_liked_playlists"))
        while (true) {
            val items = buscarLista(respuesta, "items", esLista)
                ?: buscarLista(respuesta, "continuationItems", esLista) ?: break
            items.objetos().mapNotNullTo(listas) { o -> o.optJSONObject("musicTwoRowItemRenderer")?.let(::lista) }
            // Dos formatos de paginación conviven: el token al final de la
            // tanda (2025) y el «ctoken» antiguo de la rejilla.
            val nuevo = continuacion(items)
            val viejo = respuesta.buscar("nextContinuationData")?.optString("continuation")?.takeIf { it.isNotEmpty() }
            respuesta = when {
                nuevo != null && vistos.add(nuevo) -> browse(JSONObject().put("continuation", nuevo))
                viejo != null && vistos.add(viejo) -> URLEncoder.encode(viejo, "UTF-8").let { t ->
                    browse(JSONObject(), "&ctoken=$t&continuation=$t&type=next")
                }
                else -> break
            }
        }
        listas.distinctBy { it.id }
    }

    suspend fun canciones(idLista: String): List<PistaYouTube> = withContext(Dispatchers.IO) {
        if (!conectado.value) return@withContext cancionesPublicas(idLista)
        val pistas = mutableListOf<PistaYouTube>()
        var respuesta = browse(JSONObject().put("browseId", "VL$idLista"))
        // Solo la estantería de la lista y sus continuaciones: la página
        // también trae sugerencias con el mismo tipo de fila.
        var items = respuesta.buscar("musicPlaylistShelfRenderer")?.optJSONArray("contents")
        while (items != null) {
            items.objetos().mapNotNullTo(pistas) { o -> o.optJSONObject("musicResponsiveListItemRenderer")?.let(::pista) }
            val token = continuacion(items) ?: break
            respuesta = browse(JSONObject().put("continuation", token))
            items = respuesta.optJSONArray("onResponseReceivedActions")?.optJSONObject(0)
                ?.optJSONObject("appendContinuationItemsAction")?.optJSONArray("continuationItems")
        }
        pistas
    }

    private fun cancionesPublicas(idLista: String): List<PistaYouTube> {
        contexto.app.audioYouTube // NewPipe usa el mismo descargador global para audio y listas.
        try {
            val url = "https://www.youtube.com/playlist?list=$idLista"
            val info = org.schabi.newpipe.extractor.playlist.PlaylistInfo.getInfo(url)
            val elementos = info.relatedItems.toMutableList()
            var pagina = info.nextPage
            while (org.schabi.newpipe.extractor.Page.isValid(pagina)) {
                val siguiente = org.schabi.newpipe.extractor.playlist.PlaylistInfo.getMoreItems(
                    org.schabi.newpipe.extractor.ServiceList.YouTube, url, pagina)
                elementos += siguiente.items
                pagina = siguiente.nextPage
            }
            return elementos.mapNotNull { p ->
                val id = android.net.Uri.parse(p.url).getQueryParameter("v") ?: return@mapNotNull null
                PistaYouTube(id, p.name, p.uploaderName.orEmpty(), "", if (p.duration > 0) com.bookos.player.datos.Texto.duracion(p.duration * 1000) else "",
                    p.thumbnails.maxByOrNull { it.height }?.url)
            }
        } catch (e: org.schabi.newpipe.extractor.exceptions.ExtractionException) {
            throw IOException("No se pudo leer la lista. Si es privada, inicia sesión en YouTube Music", e)
        }
    }

    private fun lista(o: JSONObject): ListaYouTube? {
        val browseId = o.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")
        // La primera ficha de la biblioteca es «Nueva lista» y no lleva browseId.
        if (browseId == null || !browseId.startsWith("VL")) return null
        return ListaYouTube(
            id = browseId.removePrefix("VL"),
            titulo = o.optJSONObject("title").textoRuns(),
            detalle = o.optJSONObject("subtitle").textoRuns(),
            miniatura = miniatura(o.optJSONObject("thumbnailRenderer")),
        )
    }

    private fun pista(o: JSONObject): PistaYouTube? {
        val columnas = o.optJSONArray("flexColumns")?.objetos()?.map {
            it.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text")
        }.orEmpty()
        val id = o.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.isNotEmpty() }
            ?: columnas.firstOrNull()?.optJSONArray("runs")?.optJSONObject(0)?.optJSONObject("navigationEndpoint")
                ?.optJSONObject("watchEndpoint")?.optString("videoId")?.takeIf { it.isNotEmpty() }
            // Sin vídeo: canción retirada o no disponible en tu país.
            ?: return null
        val duracion = o.optJSONArray("fixedColumns")?.optJSONObject(0)
            ?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")?.optJSONObject("text").textoRuns()
        return PistaYouTube(
            id = id,
            titulo = columnas.getOrNull(0).textoRuns(),
            artista = columnas.getOrNull(1).textoRuns(),
            album = columnas.getOrNull(2).textoRuns(),
            duracion = duracion,
            miniatura = miniatura(o.optJSONObject("thumbnail")),
        )
    }

    internal fun buscarId(cancion: com.bookos.player.datos.Cancion): String? {
        if (cancion.titulo.isBlank() || cancion.artista.isBlank()) return null
        val consulta = JSONObject().put("query", "${cancion.titulo} ${cancion.artista}")
            .put("params", "EgWKAQIIAWoMEA4QChADEAQQCRAF")
        val filas = browse(consulta, ruta = "search").buscar("musicShelfRenderer")
            ?.optJSONArray("contents") ?: return null
        return filas.objetos().mapNotNull { it.optJSONObject("musicResponsiveListItemRenderer")?.let(::pista) }
            .filter { it.titulo.equals(cancion.titulo, true) && it.artista.substringBefore(" • ").equals(cancion.artista, true) }
            .map { it.id }.distinct().singleOrNull()
    }

    internal fun anadir(lista: String, videos: Set<String>) {
        val acciones = JSONArray()
        videos.forEach { acciones.put(JSONObject().put("action", "ACTION_ADD_VIDEO").put("addedVideoId", it)) }
        val pedido = JSONObject().put("playlistId", lista).put("actions", acciones)
        if (browse(pedido, ruta = "browse/edit_playlist").optString("status") != "STATUS_SUCCEEDED") {
            throw IOException("YouTube Music no confirmó los cambios")
        }
    }

    private fun browse(cuerpo: JSONObject, parametros: String = "", ruta: String = "browse"): JSONObject {
        val sesion = JSONObject(archivo.takeIf { it.isFile }?.readText() ?: throw SesionCaducada())
        val cookie = sesion.getString("cookie")
        val sapisid = cookie.split(';').map { it.trim() }
            .firstOrNull { it.startsWith("__Secure-3PAPISID=") }?.substringAfter('=')
            ?: throw SesionCaducada()
        val ahora = (System.currentTimeMillis() / 1000).toString()
        val hash = MessageDigest.getInstance("SHA-1").digest("$ahora $sapisid $ORIGEN".toByteArray())
            .joinToString("") { "%02x".format(it) }
        val fecha = SimpleDateFormat("yyyyMMdd", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())
        cuerpo.put("context", JSONObject().put("client", JSONObject()
            .put("clientName", "WEB_REMIX")
            .put("clientVersion", "1.$fecha.01.00")
            .put("hl", Locale.getDefault().language)))
        val datos = cuerpo.toString().toByteArray()
        val conexion = (URL("$ORIGEN/youtubei/v1/$ruta?prettyPrint=false$parametros").openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 20_000
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Cookie", cookie)
            setRequestProperty("Authorization", "SAPISIDHASH ${ahora}_$hash")
            setRequestProperty("Origin", ORIGEN)
            setRequestProperty("X-Origin", ORIGEN)
            setRequestProperty("X-Goog-AuthUser", sesion.optString("authuser", "0"))
            setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0")
        }
        try {
            conexion.outputStream.use { it.write(datos) }
            when (conexion.responseCode) {
                200 -> {}
                401, 403 -> throw SesionCaducada()
                else -> throw IOException("YouTube Music respondió ${conexion.responseCode}")
            }
            val respuesta = JSONObject(conexion.inputStream.bufferedReader().use { it.readText() })
            // Con la cookie caducada YouTube no da error: contesta como a
            // alguien sin sesión, y la biblioteca sale vacía sin avisar.
            val logueado = respuesta.optJSONObject("responseContext")?.optJSONArray("serviceTrackingParams")
                ?.objetos()?.flatMap { it.optJSONArray("params")?.objetos().orEmpty() }
                ?.firstOrNull { it.optString("key") == "logged_in" }?.optString("value")
            if (logueado == "0") throw SesionCaducada()
            return respuesta
        } finally {
            conexion.disconnect()
        }
    }

    private companion object {
        const val ORIGEN = "https://music.youtube.com"

        fun JSONArray.objetos(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }

        fun JSONObject?.textoRuns(): String =
            this?.optJSONArray("runs")?.objetos()?.joinToString("") { it.optString("text") }.orEmpty()

        /** La mayor que ofrece; las de YouTube Music son cuadradas y pequeñas (≤ 544 px). */
        fun miniatura(o: JSONObject?): String? =
            o?.optJSONObject("musicThumbnailRenderer")?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                ?.objetos()?.maxByOrNull { it.optInt("width") }?.optString("url")

        /** El token del final de una tanda: viene en el último elemento, con dos formas posibles. */
        fun continuacion(items: JSONArray): String? {
            val ultimo = items.optJSONObject(items.length() - 1)?.optJSONObject("continuationItemRenderer")
                ?.optJSONObject("continuationEndpoint") ?: return null
            ultimo.optJSONObject("continuationCommand")?.optString("token")?.takeIf { it.isNotEmpty() }?.let { return it }
            return ultimo.optJSONObject("commandExecutorCommand")?.optJSONArray("commands")?.objetos()
                ?.firstNotNullOfOrNull { it.optJSONObject("continuationCommand")?.optString("token")?.takeIf { t -> t.isNotEmpty() } }
        }

        /** Primer objeto con esa clave en cualquier nivel: la estructura de las respuestas cambia a menudo. */
        fun JSONObject.buscar(clave: String): JSONObject? {
            optJSONObject(clave)?.let { return it }
            for (k in keys()) {
                when (val v = opt(k)) {
                    is JSONObject -> v.buscar(clave)?.let { return it }
                    is JSONArray -> v.objetos().firstNotNullOfOrNull { it.buscar(clave) }?.let { return it }
                }
            }
            return null
        }

        /** Primer array con esa clave cuyo contenido cumple [cumple]. */
        fun buscarLista(o: JSONObject, clave: String, cumple: (JSONObject) -> Boolean): JSONArray? {
            o.optJSONArray(clave)?.takeIf { it.objetos().any(cumple) }?.let { return it }
            for (k in o.keys()) {
                when (val v = o.opt(k)) {
                    is JSONObject -> buscarLista(v, clave, cumple)?.let { return it }
                    is JSONArray -> v.objetos().firstNotNullOfOrNull { buscarLista(it, clave, cumple) }?.let { return it }
                }
            }
            return null
        }
    }
}

fun PistaYouTube.aCancion(): com.bookos.player.datos.Cancion = com.bookos.player.datos.cancionDeYouTube(
    id, titulo, artista, album,
    duracion.split(':').fold(0L) { segundos, parte -> segundos * 60 + (parte.toLongOrNull() ?: 0) } * 1000,
    miniatura,
)
