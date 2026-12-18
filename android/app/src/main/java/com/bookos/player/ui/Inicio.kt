package com.bookos.player.ui

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.carousel.HorizontalCenteredHeroCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.Button
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bookos.player.R
import com.bookos.player.datos.Cancion
import com.bookos.player.datos.Estadisticas
import com.bookos.player.datos.Periodo
import com.bookos.player.datos.Texto
import java.text.NumberFormat
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PantallaInicio() = ConBiblioteca { bib ->
    val ui = LocalInterfaz.current
    val historial by ui.app.estado.historial.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    val actual by ui.reproductor.estado.collectAsStateWithLifecycle()

    val recientes = remember(historial, bib) { historial.mapNotNull(bib.porRuta::get).take(12) }
    val albumesRecientes = remember(historial, bib) {
        val porId = bib.albumes.associateBy { it.id }
        val escuchados = historial.mapNotNull { bib.porRuta[it]?.albumId }.distinct().mapNotNull(porId::get)
        (escuchados + bib.albumes.sortedByDescending { a -> a.canciones.maxOf { it.anadidaSeg } })
            .distinctBy { it.id }.take(8)
    }
    val cancionesInicio = remember(recientes, bib) {
        recientes.ifEmpty { bib.canciones.sortedByDescending { it.anadidaSeg } }.take(6)
    }
    PantallaBase(
        titulo = stringResource(R.string.inicio),
        compacta = true,
        conAtras = false,
        acciones = {
            BotonBuscar()
            Box {
                IconButton(onClick = { menu = true }) { Icono(R.drawable.ic_more_vert, stringResource(R.string.mas_opciones)) }
                // Agrupado como el menú de las canciones: filtros de la biblioteca,
                // lo demás de la app y, aparte, Ajustes.
                MenuAgrupado(menu, { menu = false }, listOf(
                    listOf(
                        OpcionMenu(R.drawable.ic_schedule, stringResource(R.string.anadidas)) { ui.ir(Pantalla.Canciones(Filtro.RECIENTES)) },
                        OpcionMenu(R.drawable.ic_headphones, stringResource(R.string.sin_escuchar)) { ui.ir(Pantalla.Canciones(Filtro.SIN_ESCUCHAR)) },
                        OpcionMenu(R.drawable.ic_trending_up, stringResource(R.string.mas_escuchadas)) { ui.ir(Pantalla.Canciones(Filtro.TOP_MES)) },
                    ),
                    listOf(
                        OpcionMenu(R.drawable.ic_download, stringResource(R.string.descargas)) { ui.ir(Pantalla.DescargasYouTube) },
                        OpcionMenu(R.drawable.ic_bar_chart, stringResource(R.string.estadisticas)) { ui.ir(Pantalla.Estadisticas) },
                    ),
                    listOf(OpcionMenu(R.drawable.ic_settings, stringResource(R.string.ajustes)) { ui.ir(Pantalla.Ajustes) }),
                ))
            }
        },
    ) { relleno ->
        LazyColumn(Modifier.fillMaxSize(), state = rememberListaRaiz(), contentPadding = PaddingValues(top = relleno.calculateTopPadding(), bottom = relleno.calculateBottomPadding() + 24.dp)) {
            if (bib.canciones.isEmpty()) {
                item { EstadoVacio(R.drawable.ic_library_music, stringResource(R.string.biblioteca_vacia), stringResource(R.string.biblioteca_vacia_detalle)) }
                return@LazyColumn
            }
            item(key = "albumes") {
                TituloSeccion(stringResource(R.string.albumes_recientes))
                CarruselAlbumes(albumesRecientes) { ui.ir(Pantalla.Album(it.id)) }
            }
            item(key = "historial") {
                TituloSeccion(stringResource(if (recientes.isEmpty()) R.string.anadidas_recientemente else R.string.escuchado_recientemente))
            }
            itemsIndexed(cancionesInicio, key = { _, c -> c.ruta }) { i, c ->
                FilaCancion(c, c.ruta == actual.ruta, { ui.reproductor.reproducir(cancionesInicio, i) }, huecoVideo = cancionesInicio.any { it.esVideo })
            }
        }
    }
}

@Composable
fun duracionEscuchada(segundos: Long): String {
    val minutos = segundos / 60
    if (minutos == 0L) return stringResource(R.string.menos_de_un_minuto)
    val horas = minutos / 60
    return if (horas == 0L) stringResource(R.string.n_min, minutos)
    else stringResource(R.string.n_h_min, NumberFormat.getInstance().format(horas), minutos % 60)
}

// ── Estadísticas ───────────────────────────────────────────────────────────
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PantallaEstadisticas() = ConBiblioteca { bib ->
    val ui = LocalInterfaz.current
    val version by ui.app.estadisticas.version.collectAsStateWithLifecycle()
    var periodo by rememberSaveable { mutableStateOf(Periodo.MES) }
    val resumen = remember(bib, version, periodo) { ui.app.estadisticas.resumen(periodo, bib.porRuta) }
    val numero = remember { NumberFormat.getInstance() }
    var verResumen by rememberSaveable { mutableStateOf(false) }
    if (verResumen && resumen != null) TuResumen(resumen, periodo) { verResumen = false }

    PantallaBase(titulo = stringResource(R.string.estadisticas)) { relleno ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = relleno.calculateTopPadding(), bottom = relleno.calculateBottomPadding() + 24.dp)) {
            item(key = "periodo") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                ) {
                    val periodos = Periodo.entries
                    periodos.forEachIndexed { i, p ->
                        ToggleButton(
                            checked = periodo == p,
                            onCheckedChange = { periodo = p },
                            modifier = Modifier.weight(1f),
                            shapes = when (i) {
                                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                periodos.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                            },
                        ) {
                            Text(
                                stringResource(when (p) {
                                    Periodo.SEMANA -> R.string.periodo_semana
                                    Periodo.MES -> R.string.periodo_mes
                                    Periodo.ANIO -> R.string.periodo_anio
                                    Periodo.SIEMPRE -> R.string.periodo_siempre
                                }),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            when {
                resumen == null -> item {
                    EstadoVacio(R.drawable.ic_error, stringResource(R.string.stats_error), stringResource(R.string.stats_error_detalle))
                }
                resumen.segundos == 0L -> item {
                    EstadoVacio(R.drawable.ic_bar_chart, stringResource(R.string.stats_vacio), stringResource(R.string.stats_vacio_detalle))
                }
                else -> {
                    item(key = "hero") {
                        Surface(
                            Modifier.fillMaxWidth().padding(16.dp),
                            shape = RoundedCornerShape(32.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Column(Modifier.padding(24.dp)) {
                                Text(stringResource(R.string.tu_experiencia), style = MaterialTheme.typography.labelLarge)
                                Text(
                                    numero.format(resumen.segundos / 60),
                                    style = MaterialTheme.typography.displayLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(stringResource(R.string.minutos_escuchados), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    pluralStringResource(R.plurals.n_reproducciones, resumen.reproducciones, numero.format(resumen.reproducciones)) +
                                        (resumen.desde?.let { " · " + stringResource(R.string.escuchando_desde, "%02d/%02d".format(it.monthValue, it.year % 100)) } ?: ""),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Spacer(Modifier.height(16.dp))
                                val reproducibles = resumen.canciones.mapNotNull { it.enBiblioteca }
                                Button(onClick = { verResumen = true }) {
                                    Icono(R.drawable.ic_bar_chart, null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.ver_resumen))
                                }
                                androidx.compose.material3.OutlinedButton(onClick = { ui.reproductor.reproducir(reproducibles.take(50)) }, enabled = reproducibles.isNotEmpty()) {
                                    Icono(R.drawable.ic_play_arrow_relleno, null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.reproducir_resumen))
                                }
                            }
                        }
                    }
                    item(key = "top-canciones") { TituloSeccion(stringResource(R.string.canciones_principales)) }
                    val reproducibles = resumen.canciones.mapNotNull { it.enBiblioteca }
                    itemsIndexed(resumen.canciones.take(PUESTOS), key = { _, f -> "c/" + f.ruta }) { i, f ->
                        FilaRanking(
                            puesto = i + 1,
                            titulo = f.titulo,
                            detalle = "${f.artista} · ${duracionEscuchada(f.segundos)}",
                            veces = f.veces,
                            cancion = f.enBiblioteca,
                            redonda = false,
                        ) { f.enBiblioteca?.let { ui.reproductor.reproducir(reproducibles, reproducibles.indexOf(it)) } }
                    }
                    if (resumen.artistas.isNotEmpty()) item(key = "top-artistas") { TituloSeccion(stringResource(R.string.artistas_principales)) }
                    itemsIndexed(resumen.artistas.take(PUESTOS), key = { _, g -> "a/" + g.nombre }) { i, g ->
                        FilaRanking(i + 1, g.nombre, duracionEscuchada(g.segundos), g.veces, g.muestra.enBiblioteca, redonda = true) {
                            if (bib.artistas.any { it.nombre == g.nombre }) ui.ir(Pantalla.Artista(g.nombre))
                        }
                    }
                    if (resumen.albumes.isNotEmpty()) item(key = "top-albumes") { TituloSeccion(stringResource(R.string.albumes_principales)) }
                    itemsIndexed(resumen.albumes.take(PUESTOS), key = { _, g -> "l/" + g.nombre + g.detalle }) { i, g ->
                        FilaRanking(i + 1, g.nombre, "${g.detalle} · ${duracionEscuchada(g.segundos)}", g.veces, g.muestra.enBiblioteca, redonda = false) {
                            g.muestra.enBiblioteca?.let { ui.ir(Pantalla.Album(it.albumId)) }
                        }
                    }
                    item(key = "habitos") {
                        TituloSeccion(stringResource(R.string.tus_habitos))
                        Surface(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                        ) {
                            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                val hora = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
                                val pico = Estadisticas.franjaPico(resumen.horas)
                                Text(stringResource(
                                    R.string.habito_horas,
                                    LocalTime.of(pico, 0).format(hora),
                                    LocalTime.of((pico + 3) % 24, 0).format(hora),
                                ))
                                resumen.diaTop?.let { (fecha, segundos) ->
                                    Text(stringResource(
                                        R.string.habito_dia,
                                        fecha.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)),
                                        duracionEscuchada(segundos),
                                    ))
                                }
                                if (resumen.racha >= 2) Text(stringResource(R.string.habito_racha, resumen.racha))
                                Row(Modifier.padding(top = 8.dp)) {
                                    Cifra(numero.format(resumen.canciones.size), stringResource(R.string.canciones), Modifier.weight(1f))
                                    Cifra(numero.format(resumen.artistas.size), stringResource(R.string.artistas), Modifier.weight(1f))
                                    Cifra(numero.format(resumen.albumes.size), stringResource(R.string.albumes), Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// Cinco por lista: con más, la vista se convertía en un listado que había que
// recorrer en vez de un resumen que se lee de un vistazo.
private const val PUESTOS = 5

@Composable
private fun Cifra(valor: String, etiqueta: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(valor, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(etiqueta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun FilaRanking(
    puesto: Int,
    titulo: String,
    detalle: String,
    veces: Int,
    cancion: Cancion?,
    redonda: Boolean,
    alPulsar: () -> Unit,
) {
    val colores = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = alPulsar).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // El nº 1 en el color de acento, como en la referencia de escritorio.
        Text(
            puesto.toString(),
            Modifier.width(28.dp),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (puesto == 1) colores.primary else colores.onSurfaceVariant,
        )
        val forma = if (redonda) CircleShape else FormaCaratula
        if (cancion != null) Caratula(cancion, Modifier.size(48.dp), LADO_LISTA, forma)
        else Surface(Modifier.size(48.dp), shape = forma, color = colores.surfaceContainerHighest) {
            Box(contentAlignment = Alignment.Center) { Text(titulo.take(1).uppercase(), style = MaterialTheme.typography.titleMedium) }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(titulo, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detalle, style = MaterialTheme.typography.bodyMedium, color = colores.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(NumberFormat.getInstance().format(veces), style = MaterialTheme.typography.titleMedium, color = colores.primary)
    }
}

// ── Búsqueda ───────────────────────────────────────────────────────────────
@Composable
fun PantallaBusqueda() = ConBiblioteca { bib ->
    val ui = LocalInterfaz.current
    val actual by ui.reproductor.estado.collectAsStateWithLifecycle()
    var consulta by rememberSaveable { mutableStateOf("") }
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { foco.requestFocus() }
    val plegada = Texto.plegar(consulta.trim())
    val canciones = remember(bib, plegada) {
        if (plegada.isEmpty()) emptyList()
        else bib.canciones.filter { c ->
            Texto.plegar(c.titulo).contains(plegada) || Texto.plegar(c.artista).contains(plegada) || Texto.plegar(c.album).contains(plegada)
        }
    }
    val albumes = remember(bib, plegada) { if (plegada.isEmpty()) emptyList() else bib.albumes.filter { Texto.plegar(it.nombre).contains(plegada) } }
    val artistas = remember(bib, plegada) { if (plegada.isEmpty()) emptyList() else bib.artistas.filter { Texto.plegar(it.nombre).contains(plegada) } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.statusBarsPadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { ui.atras() }) { Icono(R.drawable.ic_arrow_back, stringResource(R.string.atras)) }
            TextField(
                consulta, { consulta = it },
                Modifier.weight(1f).focusRequester(foco),
                placeholder = { Text(stringResource(R.string.buscar_en_biblioteca)) },
                singleLine = true,
                shape = CircleShape,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                trailingIcon = {
                    if (consulta.isNotEmpty()) IconButton(onClick = { consulta = "" }) { Icono(R.drawable.ic_close, stringResource(R.string.borrar_busqueda)) }
                },
            )
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalRellenoInferior.current + 24.dp)) {
            if (plegada.isNotEmpty() && canciones.isEmpty() && albumes.isEmpty() && artistas.isEmpty()) {
                item { EstadoVacio(R.drawable.ic_search, stringResource(R.string.sin_resultados), stringResource(R.string.sin_resultados_detalle, consulta.trim())) }
            }
            if (artistas.isNotEmpty()) {
                item(key = "t-artistas") { TituloSeccion(stringResource(R.string.artistas)) }
                item(key = "artistas") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        itemsIndexed(artistas.take(20), key = { _, a -> a.nombre }) { _, a ->
                            FichaRejilla(a.nombre, "", { ui.ir(Pantalla.Artista(a.nombre)) }, Modifier.width(112.dp), canciones = a.canciones) {
                                Caratula(a.canciones.first(), Modifier.matchParentSize(), LADO_REJILLA, CircleShape)
                            }
                        }
                    }
                }
            }
            if (albumes.isNotEmpty()) {
                item(key = "t-albumes") { TituloSeccion(stringResource(R.string.albumes)) }
                item(key = "albumes") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        itemsIndexed(albumes.take(20), key = { _, a -> a.id }) { _, a ->
                            FichaRejilla(a.nombre.ifBlank { stringResource(R.string.album_desconocido) }, a.artista, { ui.ir(Pantalla.Album(a.id)) }, Modifier.width(136.dp), canciones = a.canciones) {
                                Caratula(a.canciones.first(), Modifier.matchParentSize(), LADO_REJILLA, FormaFicha)
                            }
                        }
                    }
                }
            }
            if (canciones.isNotEmpty()) {
                item(key = "t-canciones") { TituloSeccion(stringResource(R.string.canciones)) }
                // Las 200 primeras: con una letra suelta salía media biblioteca
                // y componer miles de filas para nada daba tirones al teclear.
                val visibles = canciones.take(200)
                itemsIndexed(visibles, key = { _, c -> c.ruta }) { i, c ->
                    FilaCancion(c, c.ruta == actual.ruta, { ui.reproductor.reproducir(visibles, i) }, huecoVideo = visibles.any { it.esVideo })
                }
            }
        }
    }
}


/**
 * Álbumes recientes como el carrusel «hero» de Material 3 (el de SimpMusic):
 * una carátula grande en el centro y las vecinas estrechas. Tocar una vecina la
 * trae al centro; tocar la del centro abre el álbum.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CarruselAlbumes(albumes: List<com.bookos.player.datos.Album>, alAbrir: (com.bookos.player.datos.Album) -> Unit) {
    val estado = rememberCarouselState { albumes.size }
    val alcance = rememberCoroutineScope()
    val desconocido = stringResource(R.string.album_desconocido)
    HorizontalCenteredHeroCarousel(
        state = estado,
        modifier = Modifier.fillMaxWidth().height(280.dp),
        preferredItemWidth = 300.dp,
        itemSpacing = 8.dp,
        contentPadding = PaddingValues(horizontal = 16.dp),
    ) { i ->
        val a = albumes[i]
        val info = carouselItemDrawInfo
        Box(
            Modifier.fillMaxSize().maskClip(RoundedCornerShape(28.dp)).clickable {
                // La del centro es la que ocupa su tamaño máximo.
                if (info.size >= info.maxSize - 1f) alAbrir(a) else alcance.launch { estado.animateScrollToItem(i) }
            },
        ) {
            Caratula(a.canciones.first(), Modifier.fillMaxSize(), LADO_GRANDE, RectangleShape)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.65f))))
            Column(
                Modifier.align(Alignment.BottomStart).padding(16.dp).graphicsLayer {
                    // El texto solo se lee en la grande: en las estrechas se apaga.
                    alpha = ((info.size - info.minSize) / (info.maxSize - info.minSize).coerceAtLeast(1f)).coerceIn(0f, 1f)
                },
            ) {
                Text(a.nombre.ifBlank { desconocido }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(a.artista, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
