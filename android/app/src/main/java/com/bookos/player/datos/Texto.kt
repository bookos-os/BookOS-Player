package com.bookos.player.datos

import java.text.Collator
import java.text.Normalizer

object Texto {
    /** Orden alfabético del idioma del sistema: «Álvaro» va con la A y no detrás de la Z. */
    private val COTEJO: Collator = Collator.getInstance().apply { strength = Collator.PRIMARY }
    val ORDEN: Comparator<String> = Comparator { a, b -> COTEJO.compare(a, b) }

    private val MARCAS = Regex("\\p{M}+")

    /** Sin tildes ni mayúsculas, para que «cancion» encuentre «Canción». */
    fun plegar(texto: String): String =
        MARCAS.replace(Normalizer.normalize(texto, Normalizer.Form.NFD), "").lowercase()

    // Lo que YouTube añade al título y no forma parte de la canción.
    private val EXTRA_TITULO = Regex(
        "\\s*[(\\[][^)\\]]*\\b(official|oficial|video|vídeo|audio|lyrics?|letra|visualizer|mv|hd|4k)\\b[^)\\]]*[)\\]]",
        RegexOption.IGNORE_CASE,
    )
    private val COLABORACION_TITULO = Regex("""\s*[\[(](?:feat\.?|ft\.?|con|with)\s[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
    private val SEPARADOR_ARTISTAS = Regex(",|&| feat\\.?| ft\\.?| x ", RegexOption.IGNORE_CASE)
    private val ESPACIOS = Regex("\\s+")

    /**
     * Mismo título y mismo artista principal: «A, B» y «A feat. B» son la misma
     * canción. No se compara el álbum porque lo bajado de YouTube no lo trae.
     */
    fun claveDuplicado(c: Cancion): String? {
        val titulo = plegar(EXTRA_TITULO.replace(COLABORACION_TITULO.replace(c.titulo, ""), "")).replace(ESPACIOS, " ").trim()
        if (titulo.isEmpty()) return null
        val artista = plegar(c.artista.split(SEPARADOR_ARTISTAS).first()).trim()
        return "$titulo\u0001$artista"
    }

    /**
     * Grupos de dos o más. Dentro de un mismo nombre se separa por duración: más
     * de 3 s de diferencia suele ser otra versión (en directo, remix sin marcar,
     * vídeo con intro) y no una copia. Misma regla que en escritorio.
     */
    fun gruposDuplicados(canciones: List<Cancion>): List<List<Cancion>> {
        val grupos = ArrayList<List<Cancion>>()
        canciones.groupBy { claveDuplicado(it) }
            .filterKeys { it != null }
            .values
            .filter { it.size > 1 }
            .forEach { pistas ->
                var grupo = ArrayList<Cancion>()
                for (pista in pistas.sortedBy { it.duracionMs }) {
                    if (grupo.isEmpty() || pista.duracionMs - grupo.last().duracionMs <= 3000) {
                        grupo += pista
                        continue
                    }
                    if (grupo.size > 1) grupos += grupo
                    grupo = arrayListOf(pista)
                }
                if (grupo.size > 1) grupos += grupo
            }
        return grupos.sortedWith(compareBy(ORDEN) { it.first().titulo })
    }

    /** Lo que distingue dos copias iguales: carpeta y formato. */
    fun origen(c: Cancion): String {
        val formato = c.ruta.substringAfterLast('.', "").uppercase()
        val carpeta = c.carpeta.substringAfterLast('/')
        return listOf(carpeta, formato).filter { it.isNotEmpty() }.joinToString(" · ")
    }

    fun duracion(ms: Long): String {
        val total = ms / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }
}
