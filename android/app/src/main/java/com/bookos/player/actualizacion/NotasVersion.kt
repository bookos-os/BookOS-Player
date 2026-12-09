package com.bookos.player.actualizacion

/**
 * Las notas son la descripción de la release en GitHub, escrita en Markdown.
 * Se interpreta el mismo subconjunto que pinta el aviso de Windows
 * (actualizador.js): títulos, listas, citas, separadores y párrafos.
 */
sealed interface BloqueNotas {
    data class Titulo(val texto: String) : BloqueNotas
    data class Vineta(val texto: String, val numero: Int?) : BloqueNotas
    data class Cita(val texto: String) : BloqueNotas
    data object Separador : BloqueNotas
    data class Parrafo(val texto: String) : BloqueNotas
}

object NotasVersion {
    private val MARCA_BLOQUE = Regex("""^\s*(#{1,3}\s|[-*•]\s|\d+[.)]\s|>|---+\s*$)""")
    private val TITULO = Regex("""^#{1,3}\s+(.*)$""")
    private val VINETA = Regex("""^[-*•]\s+(.*)$""")
    private val NUMERO = Regex("""^(\d+)[.)]\s+(.*)$""")
    private val SEPARADOR = Regex("---+")

    fun bloques(texto: String): List<BloqueNotas> {
        val lineas = texto.replace("\r", "").split('\n')
        // Las notas antiguas eran una novedad por línea sin marcas: se pintan
        // como lista, que es como se escribieron (igual que en Windows).
        if (lineas.none { MARCA_BLOQUE.containsMatchIn(it) }) {
            return lineas.map(String::trim).filter(String::isNotEmpty).map { BloqueNotas.Vineta(it, null) }
        }
        val salida = ArrayList<BloqueNotas>()
        val parrafo = ArrayList<String>()
        fun cerrar() {
            if (parrafo.isNotEmpty()) salida += BloqueNotas.Parrafo(parrafo.joinToString(" "))
            parrafo.clear()
        }
        for (cruda in lineas) {
            val linea = cruda.trim()
            val titulo = TITULO.matchEntire(linea)
            val vineta = VINETA.matchEntire(linea)
            val numero = NUMERO.matchEntire(linea)
            val bloque = when {
                linea.isEmpty() -> null
                linea.matches(SEPARADOR) -> BloqueNotas.Separador
                titulo != null -> BloqueNotas.Titulo(titulo.groupValues[1])
                linea.startsWith(">") -> BloqueNotas.Cita(linea.removePrefix(">").trim())
                vineta != null -> BloqueNotas.Vineta(vineta.groupValues[1], null)
                numero != null -> BloqueNotas.Vineta(numero.groupValues[2], numero.groupValues[1].toInt())
                else -> {
                    parrafo += linea
                    continue
                }
            }
            cerrar()
            if (bloque != null) salida += bloque
        }
        cerrar()
        return salida
    }
}
