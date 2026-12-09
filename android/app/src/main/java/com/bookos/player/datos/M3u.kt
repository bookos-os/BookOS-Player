package com.bookos.player.datos

/** Listas M3U: el formato que exporta e importa el escritorio. */
object M3u {
    fun exportar(canciones: List<Cancion>): String = buildString {
        append("#EXTM3U\n")
        for (c in canciones) {
            val nombre = if (c.artista.isBlank()) c.titulo else "${c.artista} - ${c.titulo}"
            append("#EXTINF:").append(c.duracionMs / 1000).append(',').append(nombre).append('\n')
            append(c.ruta).append('\n')
        }
    }

    /** Lo que se encontró en la biblioteca, en el orden de la lista, y cuántas entradas no. */
    data class Importada(val canciones: List<Cancion>, val sinEncontrar: Int)

    /**
     * Una lista de otro equipo trae sus rutas, que aquí no existen: si la ruta
     * no está, se busca por nombre de archivo y después sin extensión (en
     * Android 8 y 9 los «.opus» del ordenador se guardan como «.ogg»). Lo
     * último es el «artista - título» de #EXTINF.
     */
    fun importar(texto: String, canciones: List<Cancion>): Importada {
        val porRuta = canciones.associateBy { it.ruta }
        val porNombre = canciones.groupBy { it.ruta.substringAfterLast('/').lowercase() }
        val porBase = canciones.groupBy { it.ruta.substringAfterLast('/').substringBeforeLast('.').lowercase() }
        val porEtiqueta = canciones.groupBy { "${it.artista} - ${it.titulo}".lowercase() }
        val encontradas = ArrayList<Cancion>()
        var sinEncontrar = 0
        var extinf: String? = null
        for (cruda in texto.lineSequence()) {
            val linea = cruda.trim().removePrefix("\uFEFF")
            when {
                linea.isEmpty() -> continue
                linea.startsWith("#EXTINF:") -> extinf = linea.substringAfter(',', "").trim().lowercase()
                linea.startsWith("#") -> continue
                else -> {
                    val ruta = linea.removePrefix("file://").replace('\\', '/')
                    val nombre = ruta.substringAfterLast('/').lowercase()
                    val c = porRuta[ruta]
                        ?: porNombre[nombre]?.firstOrNull()
                        ?: porBase[nombre.substringBeforeLast('.')]?.firstOrNull()
                        ?: extinf?.let { porEtiqueta[it]?.firstOrNull() }
                    if (c != null) encontradas += c else sinEncontrar++
                    extinf = null
                }
            }
        }
        return Importada(encontradas.distinctBy { it.ruta }, sinEncontrar)
    }
}
