package com.bookos.player.datos

enum class OrdenLista { ORIGINAL, TITULO, ARTISTA, DURACION, ULTIMAS }

fun cancionesDeLista(canciones: List<Cancion>, consulta: String, orden: OrdenLista): List<Cancion> {
    val texto = Texto.plegar(consulta.trim())
    val filtradas = if (texto.isEmpty()) canciones else canciones.filter { Texto.plegar("${it.titulo} ${it.artista}").contains(texto) }
    return when (orden) {
        OrdenLista.ORIGINAL -> filtradas
        OrdenLista.TITULO -> filtradas.sortedBy { Texto.plegar(it.titulo) }
        OrdenLista.ARTISTA -> filtradas.sortedWith(compareBy({ Texto.plegar(it.artista) }, { Texto.plegar(it.titulo) }))
        OrdenLista.DURACION -> filtradas.sortedByDescending { it.duracionMs }
        OrdenLista.ULTIMAS -> filtradas.reversed()
    }
}

/** Solo reinserta lo quitado: deshacer no borra canciones añadidas mientras se mostraba el aviso. */
fun restaurarEnLista(actuales: List<String>, originales: List<String>, quitadas: Set<String>): List<String> {
    val resultado = actuales.toMutableList()
    originales.forEachIndexed { indice, ruta ->
        if (ruta in quitadas && ruta !in resultado) resultado.add(indice.coerceAtMost(resultado.size), ruta)
    }
    return resultado
}
