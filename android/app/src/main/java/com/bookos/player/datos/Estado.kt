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

/** Lo que puede ir en la barra inferior. */
enum class Pestana { INICIO, CANCIONES, ALBUMES, ARTISTAS, BIBLIOTECA, FAVORITOS, YOUTUBE, BUSQUEDA, ESTADISTICAS, AJUSTES;

    companion object {
        val PREDETERMINADAS = listOf(INICIO, CANCIONES, ALBUMES, ARTISTAS, BIBLIOTECA)
        /** Con más de cinco las etiquetas ya no caben en un móvil de 360 dp. */
        const val MAXIMO = 5

        /**
         * Inicio siempre y la primera: lleva Buscar y Ajustes en su cabecera, y
         * quitarla dejaría la app sin salida a Ajustes. Lo demás, en el orden
         * elegido, sin repetir y hasta [MAXIMO].
         */
        fun normalizar(elegidas: List<Pestana>): List<Pestana> =
            (listOf(INICIO) + elegidas.filter { it != INICIO }).distinct().take(MAXIMO)
    }
}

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
    /** Segundos que se solapan dos canciones; 0 = sin fundido cruzado. De 0 a 12, como en escritorio. */
    val fundidoCruzadoSeg: Int = 0,
    val fotosArtistas: Boolean = true,
    val marcarExplicitas: Boolean = true,
    /** Los videoclips pesan decenas de MB cada uno: copiarlos es opcional. */
    val copiarVideoclips: Boolean = false,
    val pestanas: List<Pestana> = Pestana.PREDETERMINADAS,
    /** Solo al principio y al final: las pausas de dentro son parte de la canción. */
    val saltarSilencios: Boolean = true,
    /** Con red medida, el audio y el vídeo en streaming se piden en baja. */
    val ahorrarDatos: Boolean = true,
)

/**
 * Etiquetas cambiadas desde la app. Se guardan aparte y se aplican al leer la
 * biblioteca, sin reescribir el archivo: Android solo deja escribir en audios
 * ajenos con un permiso por archivo, y no hay escritor de etiquetas para todos
 * los formatos sin una biblioteca más. null = la etiqueta original.
 */
data class Edicion(
    val titulo: String? = null,
    val artista: String? = null,
    val album: String? = null,
    val artistaAlbum: String? = null,
    val anio: Int? = null,
)

data class ListaReproduccion(
    val id: String,
    val nombre: String,
    val descripcion: String,
    val rutas: List<String>,
    val fijada: Boolean,
    val youtubeId: String? = null,
    val pendientesYouTube: List<String>? = null,
    val youtubeTitulo: String? = null,
    val ultimaSincronizacionMs: Long = 0,
    val cancionesAnadidas: Int = 0,
)

/** La cola guardada para seguir donde se dejó. Solo la lee el servicio al arrancar. */
data class ColaGuardada(
    val remotas: List<Cancion> = emptyList(),
    val rutas: List<String> = emptyList(),
    val indice: Int = 0,
    val posicionMs: Long = 0,
    val aleatorio: Boolean = false,
    val repetir: Int = 0,
    val manuales: Set<Int> = emptySet(),
)

/**
 * Estado persistente en estado.json. Sin carátulas ni nada derivado de la
 * biblioteca: en escritorio el estado llegó a 157 MB por guardar portadas en
 * base64 y cada cambio de pista congelaba la app al reescribirlo.
 */
class Estado(contexto: Context, private val ambito: CoroutineScope) {
    private val archivo = File(contexto.filesDir, "estado.json")

    private val _remotas = MutableStateFlow<Map<String, Cancion>>(emptyMap())
    val remotas: StateFlow<Map<String, Cancion>> = _remotas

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
    private val _explicitas = MutableStateFlow<Set<String>>(emptySet())
    /** Rutas que YouTube Music marca como explícitas; llegan con la sincronización. */
    val explicitas: StateFlow<Set<String>> = _explicitas
    private val _ediciones = MutableStateFlow<Map<String, Edicion>>(emptyMap())
    val ediciones: StateFlow<Map<String, Edicion>> = _ediciones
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

    fun registrarRemotas(canciones: List<Cancion>) {
        val nuevas = canciones.filter { it.uriRemota != null }.associateBy { it.ruta }
        if (nuevas.isEmpty() || nuevas.all { (ruta, c) -> _remotas.value[ruta] == c }) return
        _remotas.update { it + nuevas }
        guardar()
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
        _listas.update { listas ->
            listas.map {
                if (it.id != id) it else {
                    val nueva = cambio(it)
                    val pendientes = nueva.pendientesYouTube
                    if (pendientes.isNullOrEmpty()) nueva
                    else nueva.copy(pendientesYouTube = pendientes.intersect(nueva.rutas.toSet()).toList())
                }
            }
        }
        guardar()
    }

    fun anadirALista(id: String, rutas: List<String>): Int {
        var anadidas = 0
        editarLista(id) { lista ->
            val nuevas = (lista.rutas + rutas).distinct()
            anadidas = nuevas.size - lista.rutas.size
            val pendientes = lista.pendientesYouTube?.plus(nuevas - lista.rutas.toSet())
            lista.copy(rutas = nuevas, pendientesYouTube = pendientes)
        }
        return anadidas
    }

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

    /** Las del ordenador se sustituyen enteras: lo que allí dejó de serlo deja de serlo aquí. */
    fun ponerExplicitas(delOrdenador: Collection<String>, explicitas: Set<String>) {
        _explicitas.update { (it - delOrdenador.toSet()) + explicitas }
        guardar()
    }

    fun editar(ruta: String, edicion: Edicion?) {
        _ediciones.update { if (edicion == null || edicion == Edicion()) it - ruta else it + (ruta to edicion) }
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
                .put("buscarActualizaciones", a.buscarActualizaciones)
                .put("fundidoCruzadoSeg", a.fundidoCruzadoSeg)
                .put("fotosArtistas", a.fotosArtistas)
                .put("marcarExplicitas", a.marcarExplicitas)
                .put("copiarVideoclips", a.copiarVideoclips)
                .put("saltarSilencios", a.saltarSilencios)
                .put("ahorrarDatos", a.ahorrarDatos)
                .put("pestanas", JSONArray(a.pestanas.map { it.name })))
            .put("favoritos", JSONArray(_favoritos.value))
            .put("listas", JSONArray(_listas.value.map { l ->
                JSONObject()
                    .put("id", l.id)
                    .put("nombre", l.nombre)
                    .put("descripcion", l.descripcion)
                    .put("rutas", JSONArray(l.rutas))
                    .put("fijada", l.fijada)
                    .putOpt("youtubeId", l.youtubeId)
                    .putOpt("pendientesYouTube", l.pendientesYouTube?.let { JSONArray(it) })
                    .putOpt("youtubeTitulo", l.youtubeTitulo)
                    .put("ultimaSincronizacionMs", l.ultimaSincronizacionMs)
                    .put("cancionesAnadidas", l.cancionesAnadidas)
            }))
            .put("explicitas", JSONArray(_explicitas.value.toList()))
            .put("ediciones", JSONObject().also { o ->
                _ediciones.value.forEach { (ruta, e) ->
                    o.put(ruta, JSONObject()
                        .putOpt("titulo", e.titulo)
                        .putOpt("artista", e.artista)
                        .putOpt("album", e.album)
                        .putOpt("artistaAlbum", e.artistaAlbum)
                        .putOpt("anio", e.anio))
                }
            })
            .put("historial", JSONArray(_historial.value))
            .put("escuchadas", JSONObject(_escuchadas.value as Map<*, *>))
            .put("remotas", JSONArray(_remotas.value.values.map { it.aJsonRemoto() }))
            .put("cola", JSONObject()
                .put("rutas", JSONArray(cola.rutas))
                .put("remotas", JSONArray(cola.remotas.map { it.aJsonRemoto() }))
                .put("indice", cola.indice)
                .put("posicionMs", cola.posicionMs)
                .put("aleatorio", cola.aleatorio)
                .put("repetir", cola.repetir)
                .put("manuales", JSONArray(cola.manuales.toList())))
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
                saltarSilencios = a.optBoolean("saltarSilencios", base.saltarSilencios),
                ahorrarDatos = a.optBoolean("ahorrarDatos", base.ahorrarDatos),
                reproducirAlAbrir = a.optBoolean("reproducirAlAbrir", base.reproducirAlAbrir),
                finCola = enumO(a.optString("finCola"), base.finCola),
                carpetasExcluidas = a.optJSONArray("carpetasExcluidas").textos().toSet(),
                letrasEnLinea = a.optBoolean("letrasEnLinea", base.letrasEnLinea),
                buscarActualizaciones = a.optBoolean("buscarActualizaciones", base.buscarActualizaciones),
                fundidoCruzadoSeg = a.optInt("fundidoCruzadoSeg", base.fundidoCruzadoSeg).coerceIn(0, 12),
                fotosArtistas = a.optBoolean("fotosArtistas", base.fotosArtistas),
                marcarExplicitas = a.optBoolean("marcarExplicitas", base.marcarExplicitas),
                copiarVideoclips = a.optBoolean("copiarVideoclips", base.copiarVideoclips),
                pestanas = a.optJSONArray("pestanas")?.textos()
                    ?.mapNotNull { n -> Pestana.entries.firstOrNull { it.name == n } }
                    ?.let(Pestana::normalizar) ?: base.pestanas,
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
                    youtubeId = l.optString("youtubeId").takeIf { it.isNotBlank() },
                    pendientesYouTube = l.optJSONArray("pendientesYouTube")?.textos(),
                    youtubeTitulo = l.optString("youtubeTitulo").takeIf { it.isNotBlank() },
                    ultimaSincronizacionMs = l.optLong("ultimaSincronizacionMs"),
                    cancionesAnadidas = l.optInt("cancionesAnadidas"),
                )
            }
        }.orEmpty()
        _explicitas.value = json.optJSONArray("explicitas").textos().toSet()
        _ediciones.value = json.optJSONObject("ediciones")?.let { o ->
            o.keys().asSequence().associateWith { ruta ->
                val e = o.getJSONObject(ruta)
                Edicion(
                    titulo = e.optString("titulo").takeIf { e.has("titulo") },
                    artista = e.optString("artista").takeIf { e.has("artista") },
                    album = e.optString("album").takeIf { e.has("album") },
                    artistaAlbum = e.optString("artistaAlbum").takeIf { e.has("artistaAlbum") },
                    anio = e.optInt("anio").takeIf { e.has("anio") },
                )
            }
        }.orEmpty()
        _historial.value = json.optJSONArray("historial").textos()
        _escuchadas.value = json.optJSONObject("escuchadas")?.let { o ->
            o.keys().asSequence().associateWith { o.getLong(it) }
        }.orEmpty()
        _remotas.value = cancionesRemotasDesdeJson(json.optJSONArray("remotas")).associateBy { it.ruta }
        json.optJSONObject("cola")?.let { c ->
            cola = ColaGuardada(
                rutas = c.optJSONArray("rutas").textos(),
                remotas = cancionesRemotasDesdeJson(c.optJSONArray("remotas")),
                indice = c.optInt("indice"),
                posicionMs = c.optLong("posicionMs"),
                aleatorio = c.optBoolean("aleatorio"),
                repetir = c.optInt("repetir"),
                manuales = c.optJSONArray("manuales")?.let { indices ->
                    (0 until indices.length()).mapTo(mutableSetOf()) { indices.optInt(it, -1) }.apply { remove(-1) }
                }.orEmpty(),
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
