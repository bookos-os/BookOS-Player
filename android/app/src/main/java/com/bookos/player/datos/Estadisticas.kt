package com.bookos.player.datos

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

enum class Periodo { SEMANA, MES, ANIO, SIEMPRE }

data class FilaCancion(
    val ruta: String,
    val veces: Int,
    val segundos: Long,
    val titulo: String,
    val artista: String,
    val album: String,
    val artistaAlbum: String,
    val enBiblioteca: Cancion?,
)

data class Grupo(val nombre: String, val detalle: String, val veces: Int, val segundos: Long, val muestra: FilaCancion)

data class Resumen(
    val segundos: Long,
    val reproducciones: Int,
    val canciones: List<FilaCancion>,
    val artistas: List<Grupo>,
    val albumes: List<Grupo>,
    val horas: LongArray,
    val diaTop: Pair<LocalDate, Long>?,
    val racha: Int,
    val desde: YearMonth?,
)

/**
 * Estadísticas de escucha con el mismo formato que stats.json de escritorio,
 * agregadas por mes y no como registro de cada escucha (el registro crecía sin
 * límite):
 *
 *   meses:  { "AAAA-MM": { pistas: { ruta: [veces, segundos] }, dias: { día: s }, horas: [24 × s] } }
 *   meta:   { ruta: [título, artista, álbum, artista del álbum, ""] }
 *   diario: { "AAAA-MM-DD": { pistas: {…}, horas: [24 × s] } }   ← solo los últimos 7 días
 *
 * meta existe para que una canción borrada siga saliendo con su nombre.
 */
class Estadisticas(contexto: Context, private val ambito: CoroutineScope) {
    private val archivo = File(contexto.filesDir, "stats.json")

    /**
     * null si el archivo existe pero no se pudo leer: con null no se registra
     * nada, porque guardar encima de un archivo ilegible lo borraría.
     */
    private val datos: JSONObject? = cargar()
    val legibles: Boolean get() = datos != null

    private val _version = MutableStateFlow(0)
    /** Cambia cada vez que se cuenta una reproducción: la interfaz recalcula con ello. */
    val version: StateFlow<Int> = _version
    private var sucias = false

    private fun cargar(): JSONObject? {
        if (!archivo.isFile) return nuevo()
        return runCatching {
            JSONObject(archivo.readText()).also { if (!it.has("diario")) it.put("diario", JSONObject()) }
        }.onFailure { Log.e(TAG, "stats.json ilegible: no se registrarán escuchas", it) }.getOrNull()
    }

    private fun nuevo() = JSONObject().put("meses", JSONObject()).put("meta", JSONObject()).put("diario", JSONObject())

    @Synchronized
    fun sumar(ruta: String, segundos: Int, ahora: LocalDateTime = LocalDateTime.now()) {
        val d = datos ?: return
        val mes = bloqueMes(d, YearMonth.from(ahora))
        val cuenta = cuenta(mes.getJSONObject("pistas"), ruta)
        cuenta.put(1, cuenta.getLong(1) + segundos)
        val dias = mes.getJSONObject("dias")
        val dia = ahora.dayOfMonth.toString()
        dias.put(dia, dias.optLong(dia) + segundos)
        val horas = mes.getJSONArray("horas")
        horas.put(ahora.hour, horas.getLong(ahora.hour) + segundos)

        val diario = bloqueDia(d, ahora.toLocalDate())
        val cuentaDia = cuenta(diario.getJSONObject("pistas"), ruta)
        cuentaDia.put(1, cuentaDia.getLong(1) + segundos)
        val horasDia = diario.getJSONArray("horas")
        horasDia.put(ahora.hour, horasDia.getLong(ahora.hour) + segundos)
        sucias = true
    }

    @Synchronized
    fun contar(c: Cancion, ahora: LocalDateTime = LocalDateTime.now()) {
        val d = datos ?: return
        val cuenta = cuenta(bloqueMes(d, YearMonth.from(ahora)).getJSONObject("pistas"), c.ruta)
        cuenta.put(0, cuenta.getInt(0) + 1)
        val cuentaDia = cuenta(bloqueDia(d, ahora.toLocalDate()).getJSONObject("pistas"), c.ruta)
        cuentaDia.put(0, cuentaDia.getInt(0) + 1)
        d.getJSONObject("meta").put(
            c.ruta, JSONArray(listOf(c.titulo, c.artista, c.album, c.artistaAlbum, "")),
        )
        sucias = true
        guardar()
        _version.value++
    }

    private fun cuenta(pistas: JSONObject, ruta: String): JSONArray =
        pistas.optJSONArray(ruta) ?: JSONArray(listOf(0, 0)).also { pistas.put(ruta, it) }

    private fun horasVacias() = JSONArray(List(24) { 0 })

    private fun bloqueMes(d: JSONObject, mes: YearMonth): JSONObject {
        val meses = d.getJSONObject("meses")
        val clave = mes.toString()
        return meses.optJSONObject(clave) ?: JSONObject()
            .put("pistas", JSONObject()).put("dias", JSONObject()).put("horas", horasVacias())
            .also { meses.put(clave, it) }
    }

    // Detalle por día solo de la última semana: guardarlo siempre haría crecer
    // el archivo con cada día escuchado.
    private fun bloqueDia(d: JSONObject, dia: LocalDate): JSONObject {
        val diario = d.getJSONObject("diario")
        val clave = dia.toString()
        diario.optJSONObject(clave)?.let { return it }
        val limite = dia.minusDays(DIAS_DIARIO - 1L).toString()
        // Las claves AAAA-MM-DD ordenan igual como texto que como fecha.
        diario.keys().asSequence().toList().filter { it < limite }.forEach(diario::remove)
        return JSONObject().put("pistas", JSONObject()).put("horas", horasVacias()).also { diario.put(clave, it) }
    }

    fun guardar() {
        val texto = synchronized(this) {
            if (datos == null || !sucias) return
            sucias = false
            datos.toString()
        }
        ambito.launch(Dispatchers.IO) {
            synchronized(archivo) {
                val temporal = File(archivo.parentFile, "stats.json.tmp")
                temporal.writeText(texto)
                temporal.renameTo(archivo)
            }
        }
    }

    // ── Agregados ──────────────────────────────────────────────────────────
    private class Bloque(val mes: YearMonth, val pistas: JSONObject, val horas: JSONArray, val dias: Map<Int, Long>)

    private fun bloques(d: JSONObject, periodo: Periodo, hoy: LocalDate): List<Bloque> {
        if (periodo == Periodo.SEMANA) {
            val diario = d.getJSONObject("diario")
            return (0 until DIAS_DIARIO).mapNotNull { atras ->
                val fecha = hoy.minusDays(atras.toLong())
                diario.optJSONObject(fecha.toString())?.let { dia ->
                    val horas = dia.getJSONArray("horas")
                    val total = (0 until 24).sumOf { horas.getLong(it) }
                    Bloque(YearMonth.from(fecha), dia.getJSONObject("pistas"), horas, mapOf(fecha.dayOfMonth to total))
                }
            }
        }
        val meses = d.getJSONObject("meses")
        val esteMes = YearMonth.from(hoy)
        return meses.keys().asSequence().sorted().map(YearMonth::parse).filter {
            when (periodo) {
                Periodo.MES -> it == esteMes
                Periodo.ANIO -> it.year == hoy.year
                else -> true
            }
        }.map { mes ->
            val m = meses.getJSONObject(mes.toString())
            val dias = m.getJSONObject("dias")
            Bloque(mes, m.getJSONObject("pistas"), m.getJSONArray("horas"),
                dias.keys().asSequence().associate { it.toInt() to dias.getLong(it) })
        }.toList()
    }

    @Synchronized
    fun resumen(periodo: Periodo, porRuta: Map<String, Cancion>, hoy: LocalDate = LocalDate.now()): Resumen? {
        val d = datos ?: return null
        val bloques = bloques(d, periodo, hoy)
        val totales = HashMap<String, LongArray>()
        val horas = LongArray(24)
        for (b in bloques) {
            for (ruta in b.pistas.keys()) {
                val par = b.pistas.getJSONArray(ruta)
                val t = totales.getOrPut(ruta) { LongArray(2) }
                t[0] += par.getLong(0)
                t[1] += par.getLong(1)
            }
            for (h in 0 until 24) horas[h] += b.horas.getLong(h)
        }
        val meta = d.getJSONObject("meta")
        val filas = totales.map { (ruta, t) ->
            val m = meta.optJSONArray(ruta)
            val c = porRuta[ruta]
            FilaCancion(
                ruta = ruta,
                veces = t[0].toInt(),
                segundos = t[1],
                titulo = c?.titulo ?: m?.optString(0)?.ifEmpty { null } ?: ruta.substringAfterLast('/'),
                artista = c?.artista ?: m?.optString(1).orEmpty(),
                album = c?.album ?: m?.optString(2).orEmpty(),
                artistaAlbum = c?.artistaPrincipal ?: m?.optString(3)?.ifEmpty { null } ?: m?.optString(1).orEmpty(),
                enBiblioteca = c,
            )
        }
        val porVeces = compareByDescending<Grupo> { it.veces }.thenByDescending { it.segundos }
        fun agrupar(clave: (FilaCancion) -> String?, detalle: (FilaCancion) -> String) =
            filas.groupBy(clave).filterKeys { !it.isNullOrBlank() }.map { (nombre, grupo) ->
                Grupo(
                    nombre = nombre!!.substringBefore('\u0001'),
                    detalle = detalle(grupo.first()),
                    veces = grupo.sumOf { it.veces },
                    segundos = grupo.sumOf { it.segundos },
                    muestra = grupo.maxBy { it.veces },
                )
            }.sortedWith(porVeces)

        val diaTop = bloques.flatMap { b -> b.dias.map { (dia, s) -> b.mes.atDay(dia) to s } }
            .maxByOrNull { it.second }
        return Resumen(
            segundos = filas.sumOf { it.segundos },
            reproducciones = filas.sumOf { it.veces },
            canciones = filas.filter { it.veces > 0 }
                .sortedWith(compareByDescending<FilaCancion> { it.veces }.thenByDescending { it.segundos }),
            artistas = agrupar({ it.artista }) { "" },
            albumes = agrupar({ it.album.takeIf(String::isNotBlank)?.let { a -> "$a\u0001${it.artistaAlbum}" } }) { it.artistaAlbum },
            horas = horas,
            diaTop = diaTop,
            racha = racha(d, hoy),
            desde = d.getJSONObject("meses").keys().asSequence().minOrNull()?.let(YearMonth::parse),
        )
    }

    /**
     * Días seguidos con algo escuchado hasta hoy. Si hoy aún no ha sonado nada
     * la racha sigue viva desde ayer: a primera hora no se rompe.
     */
    private fun racha(d: JSONObject, hoy: LocalDate): Int {
        val meses = d.getJSONObject("meses")
        fun segundos(f: LocalDate) =
            meses.optJSONObject(YearMonth.from(f).toString())?.getJSONObject("dias")?.optLong(f.dayOfMonth.toString()) ?: 0L
        var dia = if (segundos(hoy) > 0) hoy else hoy.minusDays(1)
        var racha = 0
        while (segundos(dia) > 0) {
            racha++
            dia = dia.minusDays(1)
        }
        return racha
    }

    /** Rutas más escuchadas del periodo, para la ficha de Inicio. */
    fun masEscuchadas(periodo: Periodo, porRuta: Map<String, Cancion>): List<Cancion> =
        resumen(periodo, porRuta)?.canciones?.mapNotNull { it.enBiblioteca }.orEmpty()

    companion object {
        private const val TAG = "BookOS.Estadisticas"
        const val DIAS_DIARIO = 7

        /** La franja de tres horas con más escucha: una hora suelta es demasiado ruidosa con pocos datos. */
        fun franjaPico(horas: LongArray): Int {
            fun suma(h: Int) = horas[h] + horas[(h + 1) % 24] + horas[(h + 2) % 24]
            return (0 until 24).maxBy { suma(it) }
        }
    }
}
