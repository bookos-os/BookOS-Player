package com.bookos.player.actualizacion

data class Actualizacion(
    val version: String,
    val notas: String,
    val url: String,
    val bytes: Long,
    /** sha256 en hexadecimal que publica GitHub para el adjunto, si lo da. */
    val sha256: String?,
)

internal object PoliticaActualizacion {
    private const val HORA = 3_600_000L
    const val PAUSA_REINTENTO_MS = 5 * 60_000L
    private val VERSION_PUBLICADA = Regex("[0-9]{1,9}\\.[0-9]{1,9}\\.[0-9]{1,9}")

    fun toca(consultada: String?, instalada: String, ultimoExito: Long, ahora: Long, tieneActualizacion: Boolean): Boolean {
        val vigencia = if (tieneActualizacion) 24 * HORA else HORA
        return consultada != instalada || ultimoExito <= 0 || ahora < ultimoExito || ahora - ultimoExito >= vigencia
    }

    /** GitHub ordena publicaciones, no números de versión. Nunca anuncia una versión igual o anterior. */
    fun preferida(candidatas: Iterable<Actualizacion>, actual: String): Actualizacion? = candidatas
        .filter { VERSION_PUBLICADA.matches(it.version) && comparar(it.version, actual) > 0 }
        .maxWithOrNull { a, b -> comparar(a.version, b.version) }

    fun comparar(a: String, b: String): Int {
        fun partes(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val aa = partes(a)
        val bb = partes(b)
        for (i in 0 until maxOf(aa.size, bb.size)) {
            val n = aa.getOrElse(i) { 0 }.compareTo(bb.getOrElse(i) { 0 })
            if (n != 0) return n
        }
        return 0
    }
}
