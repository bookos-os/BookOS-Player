package com.bookos.player.ui

import android.os.Build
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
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
    val escuchadas by ui.app.estado.escuchadas.collectAsStateWithLifecycle()
    val versionStats by ui.app.estadisticas.version.collectAsStateWithLifecycle()
    val actual by ui.reproductor.estado.collectAsStateWithLifecycle()

    val recientes = remember(historial, bib) { historial.mapNotNull(bib.porRuta::get).take(12) }
    val reanudar = bib.porRuta[actual.ruta] ?: recientes.firstOrNull()
    val semana = System.currentTimeMillis() / 1000 - 7 * 24 * 3600
    val nRecientes = remember(bib) { bib.canciones.count { it.anadidaSeg >= semana } }
    val nSinEscuchar = remember(bib, escuchadas) { bib.canciones.count { it.ruta !in escuchadas } }
    val resumenMes = remember(bib, versionStats) { ui.app.estadisticas.resumen(Periodo.MES, bib.porRuta) }
    val nTopMes = resumenMes?.canciones?.count { it.enBiblioteca != null } ?: 0

    PantallaBase(
        titulo = stringResource(R.string.inicio),
        conAtras = false,
        acciones = {
            BotonBuscar()
            IconButton(onClick = { ui.ir(Pantalla.Ajustes) }) { Icono(R.drawable.ic_settings, stringResource(R.string.ajustes)) }
        },
    ) { relleno ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = relleno.calculateTopPadding(), bottom = 24.dp)) {
            if (bib.canciones.isEmpty()) {
                item { EstadoVacio(R.drawable.ic_library_music, stringResource(R.string.biblioteca_vacia), stringResource(R.string.biblioteca_vacia_detalle)) }
                return@LazyColumn
            }
            if (reanudar != null) {
                item(key = "reanudar") { TarjetaReanudar(reanudar, sonando = actual.ruta == reanudar.ruta) }
            }
            item(key = "fichas") {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FichaInicio(
                            R.drawable.ic_schedule, stringResource(R.string.anadidas_recientemente),
                            pluralStringResource(R.plurals.n_canciones, nRecientes, nRecientes),
                            MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer,
                            Modifier.weight(1f),
                        ) { ui.ir(Pantalla.Canciones(Filtro.RECIENTES)) }
                        FichaInicio(
                            R.drawable.ic_headphones, stringResource(R.string.sin_escuchar),
                            pluralStringResource(R.plurals.n_canciones, nSinEscuchar, nSinEscuchar),
                            MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer,
                            Modifier.weight(1f),
                        ) { ui.ir(Pantalla.Canciones(Filtro.SIN_ESCUCHAR)) }
                    }
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FichaInicio(
                            R.drawable.ic_trending_up, stringResource(R.string.mas_escuchadas_mes),
                            pluralStringResource(R.plurals.n_canciones, nTopMes, nTopMes),
                            MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer,
                            Modifier.weight(1f),
                        ) { ui.ir(Pantalla.Canciones(Filtro.TOP_MES)) }
                        FichaInicio(
                            R.drawable.ic_bar_chart, stringResource(R.string.tus_estadisticas),
                            resumenMes?.segundos?.takeIf { it > 0 }?.let { stringResource(R.string.este_mes, duracionEscuchada(it)) }
                                ?: stringResource(R.string.sin_escuchas_mes),
                            MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface,
                            Modifier.weight(1f),
                        ) { ui.ir(Pantalla.Estadisticas) }
                    }
                }
            }
            item(key = "historial") {
                TituloSeccion(stringResource(R.string.escuchado_recientemente))
                if (recientes.isEmpty()) {
                    Text(
                        stringResource(R.string.historial_vacio),
                        Modifier.padding(horizontal = 16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        itemsIndexed(recientes, key = { _, c -> c.ruta }) { i, c ->
                            FichaRejilla(c.titulo, c.artista, { ui.reproductor.reproducir(recientes, i) }, Modifier.width(136.dp)) {
                                Caratula(c.albumId, c.id, Modifier.matchParentSize(), LADO_REJILLA, RoundedCornerShape(20.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TarjetaReanudar(c: Cancion, sonando: Boolean) {
    val ui = LocalInterfaz.current
    val estado by ui.reproductor.estado.collectAsStateWithLifecycle()
    Surface(
        onClick = { if (sonando) ui.reproductorAbierto = true else ui.reproductor.reproducir(listOf(c)) },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Box {
            // La portada difuminada de fondo, como en escritorio. Sin RenderEffect
            // (Android < 12) blur no hace nada y la imagen nítida taparía el texto.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Caratula(c.albumId, c.id, Modifier.matchParentSize().blur(48.dp).alpha(0.45f), LADO_LISTA, RoundedCornerShape(0.dp))
            }
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Caratula(c.albumId, c.id, Modifier.size(72.dp), LADO_LISTA, RoundedCornerShape(16.dp))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.continuar_escuchando),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(c.titulo, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        c.artista,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val reproduciendo = sonando && estado.reproduciendo
                FilledIconButton(
                    onClick = { if (sonando) ui.reproductor.alternar() else ui.reproductor.reproducir(listOf(c)) },
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(IconButtonDefaults.mediumContainerSize()),
                ) {
                    Icono(
                        if (reproduciendo) R.drawable.ic_pause_relleno else R.drawable.ic_play_arrow_relleno,
                        stringResource(if (reproduciendo) R.string.pausa else R.string.reproducir),
                    )
                }
            }
        }
    }
}

@Composable
private fun FichaInicio(
    icono: Int,
    titulo: String,
    detalle: String,
    fondo: Color,
    texto: Color,
    modifier: Modifier,
    alPulsar: () -> Unit,
) {
    // Las dos fichas de una fila miden lo mismo aunque un título ocupe dos
    // líneas: la fila se mide por la más alta y el hueco va entre icono y texto.
    Surface(onClick = alPulsar, modifier = modifier.fillMaxHeight().heightIn(min = 112.dp), shape = RoundedCornerShape(24.dp), color = fondo, contentColor = texto) {
        Column(Modifier.padding(16.dp)) {
            Icono(icono, null, Modifier.size(28.dp))
            Spacer(Modifier.weight(1f).heightIn(min = 16.dp))
            Text(titulo, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2)
            Text(detalle, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

    PantallaBase(titulo = stringResource(R.string.estadisticas)) { relleno ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = relleno.calculateTopPadding(), bottom = 24.dp)) {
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
                                Button(onClick = { ui.reproductor.reproducir(reproducibles.take(50)) }, enabled = reproducibles.isNotEmpty()) {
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
        val forma = if (redonda) CircleShape else RoundedCornerShape(12.dp)
        if (cancion != null) Caratula(cancion.albumId, cancion.id, Modifier.size(48.dp), LADO_LISTA, forma)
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
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (plegada.isNotEmpty() && canciones.isEmpty() && albumes.isEmpty() && artistas.isEmpty()) {
                item { EstadoVacio(R.drawable.ic_search, stringResource(R.string.sin_resultados), stringResource(R.string.sin_resultados_detalle, consulta.trim())) }
            }
            if (artistas.isNotEmpty()) {
                item(key = "t-artistas") { TituloSeccion(stringResource(R.string.artistas)) }
                item(key = "artistas") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        itemsIndexed(artistas.take(20), key = { _, a -> a.nombre }) { _, a ->
                            FichaRejilla(a.nombre, "", { ui.ir(Pantalla.Artista(a.nombre)) }, Modifier.width(112.dp)) {
                                Caratula(a.canciones.first().albumId, a.canciones.first().id, Modifier.matchParentSize(), LADO_REJILLA, CircleShape)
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
                            FichaRejilla(a.nombre, a.artista, { ui.ir(Pantalla.Album(a.id)) }, Modifier.width(136.dp)) {
                                Caratula(a.id, a.canciones.first().id, Modifier.matchParentSize(), LADO_REJILLA, RoundedCornerShape(16.dp))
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
                    FilaCancion(c, c.ruta == actual.ruta, { ui.reproductor.reproducir(visibles, i) })
                }
            }
        }
    }
}
