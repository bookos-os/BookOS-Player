package com.bookos.player.datos

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

enum class Tema { SISTEMA, CLARO, OSCURO }
enum class ModoGanancia { NO, PISTA, ALBUM }
enum class FinCola { PARAR, ALEATORIO }

data class Ajustes(
    val tema: Tema = Tema.SISTEMA,
    val colorDinamico: Boolean = true,
    val ganancia: ModoGanancia = ModoGanancia.NO,
    val preampDb: Int = 0,
    val fundidoPausa: Boolean = true,
    val reproducirAlAbrir: Boolean = false,
    val finCola: FinCola = FinCola.PARAR,
    val carpetasExcluidas: Set<String> = emptySet(),
    val letrasEnLinea: Boolean = true,
    val buscarActualizaciones: Boolean = true,
)

data class ListaReproduccion(
    val id: String,
    val nombre: String,
    val descripcion: String,
    val rutas: List<String>,
    val fijada: Boolean,
)

/** La cola guardada para seguir donde se dejó. Solo la lee el servicio al arrancar. */
data class ColaGuardada(
    val rutas: List<String> = emptyList(),
    val indice: Int = 0,
    val posicionMs: Long = 0,
    val aleatorio: Boolean = false,
    val repetir: Int = 0,
)

/**
 * Estado persistente en estado.json. Sin carátulas ni nada derivado de la
 * biblioteca: en escritorio el estado llegó a 157 MB por guardar portadas en
 * base64 y cada cambio de pista congelaba la app al reescribirlo.
 */
class Estado(contexto: Context, private val ambito: CoroutineScope) {
    private val archivo = File(contexto.filesDir, "estado.json")

    private val _ajustes = MutableStateFlow(Ajustes())
    val ajustes: StateFlow<Ajustes> = _ajustes
    private val _favoritos = MutableStateFlow<List<String>>(emptyList())
    /** Rutas, la última marcada primero. */
    val favoritos: StateFlow<List<String>> = _favoritos
    private val _listas = MutableStateFlow<List<ListaReproduccion>>(emptyList())
    val listas: StateFlow<List<ListaReproduccion>> = _listas
    private val _historial = MutableStateFlow<List<String>>(emptyList())
    val historial: StateFlow<List<String>> = _historial
    private val _escuchadas = MutableStateFlow<Map<String, Long>>(emptyMap())
    /** Ruta → última vez que sonó; «Sin escuchar» en Inicio son las que no están. */
    val escuchadas: StateFlow<Map<String, Long>> = _escuchadas
    @Volatile var cola = ColaGuardada()
        private set

    private var guardado: Job? = null

    init {
        // Lectura síncrona: es un archivo pequeño y el servicio y la interfaz
        // necesitan los ajustes antes del primer fotograma.
        if (archivo.isFile) {
            runCatching { leer(JSONObject(archivo.readText())) }
                .onFailure { Log.e(TAG, "estado.json ilegible; se arranca con valores por defecto", it) }
        }
    }

    fun ajustar(cambio: (Ajustes) -> Ajustes) {
        _ajustes.update(cambio)
        guardar()
    }

    fun esFavorita(ruta: String) = ruta in _favoritos.value

    fun alternarFavorita(ruta: String) {
        _favoritos.update { if (ruta in it) it - ruta else listOf(ruta) + it }
        guardar()
    }

    fun crearLista(nombre: String, rutas: List<String> = emptyList()): String {
        val id = UUID.randomUUID().toString()
        _listas.update { it + ListaReproduccion(id, nombre.trim(), "", rutas.distinct(), false) }
        guardar()
        return id
    }

    fun editarLista(id: String, cambio: (ListaReproduccion) -> ListaReproduccion) {
        _listas.update { listas -> listas.map { if (it.id == id) cambio(it) else it } }
        guardar()
    }

    fun anadirALista(id: String, rutas: List<String>) =
        editarLista(id) { lista -> lista.copy(rutas = (lista.rutas + rutas).distinct()) }

    /** Las listas que vienen del ordenador se sustituyen enteras en cada sincronización. */
    fun ponerLista(id: String, nombre: String, rutas: List<String>) {
        _listas.update { listas ->
            if (listas.any { it.id == id }) listas.map { if (it.id == id) it.copy(nombre = nombre, rutas = rutas) else it }
            else listas + ListaReproduccion(id, nombre, "", rutas, false)
        }
        guardar()
    }

    fun borrarLista(id: String) {
        _listas.update { listas -> listas.filterNot { it.id == id } }
        guardar()
    }

    fun registrarReproduccion(ruta: String) {
        _historial.update { (listOf(ruta) + (it - ruta)).take(MAX_HISTORIAL) }
        _escuchadas.update { it + (ruta to System.currentTimeMillis()) }
        guardar()
    }

    fun guardarCola(nueva: ColaGuardada) {
        if (nueva == cola) return
        cola = nueva
        guardar()
    }

    /**
     * Se agrupan los cambios seguidos (marcar varias favoritas, avanzar pistas)
     * en una sola escritura medio segundo después del último.
     */
    private fun guardar() {
        guardado?.cancel()
        guardado = ambito.launch(Dispatchers.IO) {
            delay(500)
            escribir()
        }
    }

    /** Para el cierre del servicio: lo pendiente se escribe ya. */
    fun guardarAhora() {
        guardado?.cancel()
        escribir()
    }

    @Synchronized
    private fun escribir() {
        val json = serializar().toString()
        // Escritura atómica: un corte a mitad dejaría un estado.json truncado
        // y con él se perderían listas y favoritos.
        val temporal = File(archivo.parentFile, "estado.json.tmp")
        temporal.writeText(json)
        if (!temporal.renameTo(archivo)) Log.e(TAG, "No se pudo reemplazar estado.json")
    }

    private fun serializar(): JSONObject {
        val a = _ajustes.value
        return JSONObject()
            .put("version", 1)
            .put("ajustes", JSONObject()
                .put("tema", a.tema.name)
                .put("colorDinamico", a.colorDinamico)
                .put("ganancia", a.ganancia.name)
                .put("preampDb", a.preampDb)
                .put("fundidoPausa", a.fundidoPausa)
                .put("reproducirAlAbrir", a.reproducirAlAbrir)
                .put("finCola", a.finCola.name)
                .put("carpetasExcluidas", JSONArray(a.carpetasExcluidas.toList()))
                .put("letrasEnLinea", a.letrasEnLinea)
                .put("buscarActualizaciones", a.buscarActualizaciones))
            .put("favoritos", JSONArray(_favoritos.value))
            .put("listas", JSONArray(_listas.value.map { l ->
                JSONObject()
                    .put("id", l.id)
                    .put("nombre", l.nombre)
                    .put("descripcion", l.descripcion)
                    .put("rutas", JSONArray(l.rutas))
                    .put("fijada", l.fijada)
            }))
            .put("historial", JSONArray(_historial.value))
            .put("escuchadas", JSONObject(_escuchadas.value as Map<*, *>))
            .put("cola", JSONObject()
                .put("rutas", JSONArray(cola.rutas))
                .put("indice", cola.indice)
                .put("posicionMs", cola.posicionMs)
                .put("aleatorio", cola.aleatorio)
                .put("repetir", cola.repetir))
    }

    private fun leer(json: JSONObject) {
        json.optJSONObject("ajustes")?.let { a ->
            val base = Ajustes()
            _ajustes.value = Ajustes(
                tema = enumO(a.optString("tema"), base.tema),
                colorDinamico = a.optBoolean("colorDinamico", base.colorDinamico),
                ganancia = enumO(a.optString("ganancia"), base.ganancia),
                preampDb = a.optInt("preampDb", base.preampDb).coerceIn(-6, 6),
                fundidoPausa = a.optBoolean("fundidoPausa", base.fundidoPausa),
                reproducirAlAbrir = a.optBoolean("reproducirAlAbrir", base.reproducirAlAbrir),
                finCola = enumO(a.optString("finCola"), base.finCola),
                carpetasExcluidas = a.optJSONArray("carpetasExcluidas").textos().toSet(),
                letrasEnLinea = a.optBoolean("letrasEnLinea", base.letrasEnLinea),
                buscarActualizaciones = a.optBoolean("buscarActualizaciones", base.buscarActualizaciones),
            )
        }
        _favoritos.value = json.optJSONArray("favoritos").textos()
        _listas.value = json.optJSONArray("listas")?.let { arr ->
            (0 until arr.length()).map { i ->
                val l = arr.getJSONObject(i)
                ListaReproduccion(
                    id = l.getString("id"),
                    nombre = l.optString("nombre"),
                    descripcion = l.optString("descripcion"),
                    rutas = l.optJSONArray("rutas").textos(),
                    fijada = l.optBoolean("fijada"),
                )
            }
        }.orEmpty()
        _historial.value = json.optJSONArray("historial").textos()
        _escuchadas.value = json.optJSONObject("escuchadas")?.let { o ->
            o.keys().asSequence().associateWith { o.getLong(it) }
        }.orEmpty()
        json.optJSONObject("cola")?.let { c ->
            cola = ColaGuardada(
                rutas = c.optJSONArray("rutas").textos(),
                indice = c.optInt("indice"),
                posicionMs = c.optLong("posicionMs"),
                aleatorio = c.optBoolean("aleatorio"),
                repetir = c.optInt("repetir"),
            )
        }
    }

    private companion object {
        const val TAG = "BookOS.Estado"
        const val MAX_HISTORIAL = 50

        fun JSONArray?.textos(): List<String> =
            if (this == null) emptyList() else (0 until length()).map { getString(it) }

        inline fun <reified E : Enum<E>> enumO(nombre: String, porDefecto: E): E =
            enumValues<E>().firstOrNull { it.name == nombre } ?: porDefecto
    }
}
