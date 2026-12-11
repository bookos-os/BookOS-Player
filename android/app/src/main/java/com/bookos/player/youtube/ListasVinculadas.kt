package com.bookos.player.youtube

import com.bookos.player.datos.Cancion
import com.bookos.player.datos.Texto
import java.net.URI
import java.net.URLDecoder

/** Como en escritorio: añade novedades, conserva lo local y no duplica otra copia del mismo tema. */
fun incorporarCancionesYouTube(rutas: List<String>, conocidas: Map<String, Cancion>, nuevas: List<Cancion>): List<String> {
    val resultado = rutas.toMutableList()
    val vistas = rutas.toMutableSet()
    val claves = rutas.mapNotNull { conocidas[it]?.let(Texto::claveDuplicado) }.toMutableSet()
    for (pista in nuevas) {
        val clave = Texto.claveDuplicado(pista)
        if (pista.ruta in vistas || (clave != null && clave in claves)) continue
        resultado += pista.ruta
        vistas += pista.ruta
        if (clave != null) claves += clave
    }
    return resultado
}

fun idListaYouTube(texto: String): String? {
    val limpio = texto.trim()
    if (Regex("[A-Za-z0-9_-]{2,100}").matches(limpio)) return limpio
    val uri = try { URI(limpio) } catch (_: java.net.URISyntaxException) { return null }
    if (uri.scheme != "https" || uri.host !in setOf("music.youtube.com", "www.youtube.com", "youtube.com", "m.youtube.com")) return null
    val id = uri.rawQuery?.split('&')?.firstOrNull { it.substringBefore('=') == "list" }
        ?.substringAfter('=')?.let { URLDecoder.decode(it, "UTF-8") } ?: return null
    return id.takeIf { Regex("[A-Za-z0-9_-]{2,100}").matches(it) }
}
