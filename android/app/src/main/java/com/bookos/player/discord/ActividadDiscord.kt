package com.bookos.player.discord

internal data class ActividadDiscord(
    val titulo: String, val artista: String, val album: String, val portada: String,
    val inicio: Long, val fin: Long,
) {
    companion object {
        fun de(
            titulo: String?, artista: String?, album: String?, portada: String?,
            ahoraMs: Long, posicionMs: Long, duracionMs: Long, velocidad: Float,
        ): ActividadDiscord? {
            val nombre = texto(titulo.orEmpty()).takeIf(String::isNotEmpty) ?: return null
            val velocidadValida = velocidad.toDouble().takeIf { it.isFinite() && it in 0.1..10.0 } ?: 1.0
            val duracion = duracionMs.takeIf { it in 1..604_800_000L }
            val posicion = posicionMs.coerceIn(0, duracion ?: 604_800_000L)
            val inicio = ((ahoraMs - (posicion / velocidadValida).toLong()) / 1000).coerceAtLeast(1)
            val fin = duracion?.let { inicio + (it / velocidadValida / 1000).toLong().coerceAtLeast(1) } ?: 0
            return ActividadDiscord(nombre, texto(artista.orEmpty()), texto(album.orEmpty()),
                portadaPublica(portada), inicio, fin)
        }

        private fun texto(valor: String): String {
            val limpio = valor.trim().replace("\u0000", "")
            if (limpio.isEmpty()) return ""
            val limitada = limpio.substring(0, limpio.offsetByCodePoints(0, limpio.codePointCount(0, limpio.length).coerceAtMost(128)))
            return if (limitada.codePointCount(0, limitada.length) == 1) "$limitada\u2800" else limitada
        }

        // Only URLs to public covers from our known source. Do not send a
        // local file, embeds, internal address, userinfo, or query credentials.
        private fun portadaPublica(valor: String?): String {
            if (valor == null || valor.length > 256) return ""
            val uri = runCatching { java.net.URI(valor) }.getOrNull() ?: return ""
            return if (uri.scheme == "https" && uri.host in fuentes &&
                uri.rawUserInfo == null && uri.port == -1 && uri.rawQuery == null &&
                uri.rawFragment == null && uri.rawPath?.startsWith("/") == true) valor else ""
        }

        private val fuentes = setOf("i.ytimg.com", "i1.ytimg.com", "i2.ytimg.com", "i3.ytimg.com", "i4.ytimg.com",
            "img.youtube.com", "lh3.googleusercontent.com")
    }
}
