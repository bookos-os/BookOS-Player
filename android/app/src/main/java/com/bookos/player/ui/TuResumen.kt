package com.bookos.player.ui

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.bookos.player.R
import com.bookos.player.datos.Estadisticas
import com.bookos.player.datos.FilaCancion
import com.bookos.player.datos.Periodo
import com.bookos.player.datos.Resumen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

// La imagen sale siempre a 1080 × 1920 (historia vertical), sea cual sea la
// pantalla y el tamaño de letra del sistema: se maqueta en 360 × 640 dp a 3×.
private const val ANCHO = 1080
private const val ALTO = 1920

private enum class Tarjeta { MINUTOS, CANCION, CANCIONES, ARTISTAS, HABITOS, TODO }

/** Las escuchas del periodo como tarjetas a pantalla completa que se guardan o se comparten. */
@Composable
fun TuResumen(resumen: Resumen, periodo: Periodo, alCerrar: () -> Unit) {
    val tarjetas = Tarjeta.entries.filter {
        when (it) {
            Tarjeta.CANCION, Tarjeta.CANCIONES -> resumen.canciones.isNotEmpty()
            Tarjeta.ARTISTAS -> resumen.artistas.isNotEmpty()
            else -> true
        }
    }
    val paginas = rememberPagerState { tarjetas.size }
    val capas = tarjetas.associateWith { rememberGraphicsLayer() }
    val alcance = rememberCoroutineScope()
    val contexto = LocalContext.current
    var aviso by remember(paginas.currentPage) { mutableStateOf<Int?>(null) }
    var pendiente by remember { mutableStateOf<Bitmap?>(null) }
    // Antes de Android 10 escribir en la galería pide permiso de almacenamiento;
    // con el selector de documentos no hace falta.
    val elegirDestino = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { destino ->
        val imagen = pendiente
        pendiente = null
        if (destino != null && imagen != null) alcance.launch { aviso = guardarEn(contexto, destino, imagen) }
    }
    val nombre = "BookOS-resumen-${LocalDate.now()}-${paginas.currentPage + 1}.png"
    val tituloCompartir = stringResource(R.string.compartir)

    suspend fun imagen(): Bitmap {
        val capa: GraphicsLayer = capas.getValue(tarjetas[paginas.currentPage])
        return capa.toImageBitmap().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
    }

    Dialog(alCerrar, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.safeDrawingPadding().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        repeat(tarjetas.size) { i ->
                            val color = MaterialTheme.colorScheme.run { if (i <= paginas.currentPage) primary else surfaceContainerHighest }
                            Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(color))
                        }
                    }
                    IconButton(alCerrar) { Icono(R.drawable.ic_close, stringResource(R.string.cerrar)) }
                }
                HorizontalPager(paginas, Modifier.weight(1f).fillMaxWidth(), pageSpacing = 16.dp) { i ->
                    val tarjeta = tarjetas[i]
                    Lienzo(
                        capas.getValue(tarjeta),
                        // Tocar pasa a la siguiente, como en las historias; también se desliza.
                        Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp).clickable(
                            remember { MutableInteractionSource() }, indication = null,
                        ) { alcance.launch { paginas.animateScrollToPage((i + 1).coerceAtMost(tarjetas.lastIndex)) } },
                    ) { Contenido(tarjeta, resumen, periodo) }
                }
                Text(
                    aviso?.let { stringResource(it) }.orEmpty(),
                    Modifier.heightIn(min = 20.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            alcance.launch {
                                val bitmap = imagen()
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) aviso = guardarEnGaleria(contexto, nombre, bitmap)
                                else {
                                    pendiente = bitmap
                                    elegirDestino.launch(nombre)
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icono(R.drawable.ic_download, null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.guardar_imagen), maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = {
                            alcance.launch {
                                val bitmap = imagen()
                                val archivo = withContext(Dispatchers.IO) {
                                    File(contexto.cacheDir, "resumen").apply { mkdirs() }.resolve(nombre)
                                        .also { f -> f.outputStream().use { escribir(bitmap, it) } }
                                }
                                val uri = FileProvider.getUriForFile(contexto, "${contexto.packageName}.compartir", archivo)
                                val envio = Intent(Intent.ACTION_SEND).setType("image/png")
                                    .putExtra(Intent.EXTRA_STREAM, uri)
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                envio.clipData = ClipData.newRawUri(null, uri)
                                contexto.startActivity(Intent.createChooser(envio, tituloCompartir))
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icono(R.drawable.ic_share, null)
                        Spacer(Modifier.width(8.dp))
                        Text(tituloCompartir, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Maqueta a 1080 × 1920, lo graba en [capa] y lo encoge hasta que quepa. */
@Composable
private fun Lienzo(capa: GraphicsLayer, modifier: Modifier, contenido: @Composable () -> Unit) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier.fillMaxSize().layout { medible, limites ->
                val hijo = medible.measure(Constraints.fixed(ANCHO, ALTO))
                val escala = minOf(limites.maxWidth.toFloat() / ANCHO, limites.maxHeight.toFloat() / ALTO)
                layout(limites.maxWidth, limites.maxHeight) {
                    hijo.placeWithLayer((limites.maxWidth - ANCHO) / 2, (limites.maxHeight - ALTO) / 2) {
                        scaleX = escala
                        scaleY = escala
                        shape = RoundedCornerShape(72f)
                        clip = true
                    }
                }
            }.drawWithContent {
                capa.record { this@drawWithContent.drawContent() }
                drawLayer(capa)
            },
        ) {
            CompositionLocalProvider(LocalDensity provides Density(3f, 1f), content = contenido)
        }
    }
}

@Composable
private fun Contenido(tarjeta: Tarjeta, r: Resumen, periodo: Periodo) {
    val colores = MaterialTheme.colorScheme
    val fondo: Color = when (tarjeta) {
        Tarjeta.MINUTOS, Tarjeta.TODO -> colores.primaryContainer
        Tarjeta.CANCION, Tarjeta.HABITOS -> colores.tertiaryContainer
        Tarjeta.CANCIONES, Tarjeta.ARTISTAS -> colores.secondaryContainer
    }
    val sobre: Color = when (tarjeta) {
        Tarjeta.MINUTOS, Tarjeta.TODO -> colores.onPrimaryContainer
        Tarjeta.CANCION, Tarjeta.HABITOS -> colores.onTertiaryContainer
        Tarjeta.CANCIONES, Tarjeta.ARTISTAS -> colores.onSecondaryContainer
    }
    val numero = remember { NumberFormat.getInstance() }
    val minutos = numero.format(r.segundos / 60)
    Surface(Modifier.fillMaxSize(), color = fondo, contentColor = sobre) {
        Column(Modifier.padding(32.dp)) {
            Text(stringResource(R.string.tu_resumen), style = MaterialTheme.typography.titleMedium)
            Text(nombrePeriodo(periodo), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center) {
                when (tarjeta) {
                    Tarjeta.MINUTOS -> {
                        Text(minutos, fontSize = if (minutos.length > 6) 64.sp else 88.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(stringResource(R.string.minutos_escuchados), style = MaterialTheme.typography.headlineSmall)
                        Spacer(Modifier.height(24.dp))
                        Text(
                            pluralStringResource(R.plurals.n_reproducciones, r.reproducciones, numero.format(r.reproducciones)),
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }
                    Tarjeta.CANCION -> {
                        val f = r.canciones.first()
                        Text(stringResource(R.string.tu_cancion), style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(16.dp))
                        Portada(f, Modifier.fillMaxWidth(0.88f).aspectRatio(1f), RoundedCornerShape(32.dp))
                        Spacer(Modifier.height(20.dp))
                        Text(f.titulo, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(f.artista, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(8.dp))
                        Text(pluralStringResource(R.plurals.n_reproducciones, f.veces, numero.format(f.veces)), style = MaterialTheme.typography.titleMedium)
                    }
                    Tarjeta.CANCIONES -> Ranking(R.string.canciones_principales, r.canciones.take(5).map { Triple(it.titulo, it.artista, it) }, false)
                    Tarjeta.ARTISTAS -> Ranking(
                        R.string.artistas_principales,
                        r.artistas.take(5).map { Triple(it.nombre, duracionEscuchada(it.segundos), it.muestra) },
                        true,
                    )
                    Tarjeta.HABITOS -> {
                        val hora = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
                        val pico = Estadisticas.franjaPico(r.horas)
                        val frases = buildList {
                            add(stringResource(R.string.habito_horas, LocalTime.of(pico, 0).format(hora), LocalTime.of((pico + 3) % 24, 0).format(hora)))
                            r.diaTop?.let { (fecha, segundos) ->
                                add(stringResource(R.string.habito_dia, fecha.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)), duracionEscuchada(segundos)))
                            }
                            if (r.racha >= 2) add(stringResource(R.string.habito_racha, r.racha))
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(32.dp)) {
                            frases.forEach { Text(it, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold) }
                        }
                    }
                    Tarjeta.TODO -> {
                        Text(minutos, style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.minutos_escuchados), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(12.dp))
                        if (r.canciones.isNotEmpty()) Ranking(R.string.canciones_principales, r.canciones.take(3).map { Triple(it.titulo, it.artista, it) }, false)
                        Spacer(Modifier.height(12.dp))
                        if (r.artistas.isNotEmpty()) Ranking(
                            R.string.artistas_principales,
                            r.artistas.take(2).map { Triple(it.nombre, duracionEscuchada(it.segundos), it.muestra) },
                            true,
                        )
                    }
                }
            }
            Text("BookOS Player", Modifier.fillMaxWidth(), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun Ranking(titulo: Int, filas: List<Triple<String, String, FilaCancion>>, redondas: Boolean) {
    Text(stringResource(titulo), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    filas.forEachIndexed { i, (nombre, detalle, muestra) ->
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${i + 1}", Modifier.width(28.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Portada(muestra, Modifier.size(52.dp), if (redondas) CircleShape else RoundedCornerShape(12.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(nombre, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(detalle, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** La carátula, o un hueco si la canción ya no está en la biblioteca. */
@Composable
private fun Portada(f: FilaCancion, modifier: Modifier, forma: androidx.compose.ui.graphics.Shape) {
    val c = f.enBiblioteca
    if (c != null) Caratula(c, modifier, LADO_GRANDE, forma)
    else Box(modifier.clip(forma).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
        Icono(R.drawable.ic_music_note, null, tinte = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun nombrePeriodo(periodo: Periodo): String {
    val hoy = LocalDate.now()
    return when (periodo) {
        Periodo.SEMANA -> stringResource(R.string.ultimos_siete_dias)
        Periodo.MES -> hoy.format(DateTimeFormatter.ofPattern("LLLL yyyy")).replaceFirstChar { it.uppercase() }
        Periodo.ANIO -> hoy.year.toString()
        Periodo.SIEMPRE -> stringResource(R.string.periodo_siempre)
    }
}

private fun escribir(imagen: Bitmap, salida: OutputStream) {
    if (!imagen.compress(Bitmap.CompressFormat.PNG, 100, salida)) throw IOException("No se pudo codificar el resumen")
}

/** Devuelve el aviso que hay que enseñar. */
private suspend fun guardarEn(contexto: Context, destino: Uri, imagen: Bitmap): Int = withContext(Dispatchers.IO) {
    try {
        contexto.contentResolver.openOutputStream(destino)!!.use { escribir(imagen, it) }
        R.string.imagen_guardada
    } catch (e: IOException) {
        android.util.Log.w("BookOS.Resumen", "No se pudo guardar", e)
        R.string.imagen_no_guardada
    }
}

@androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
private suspend fun guardarEnGaleria(contexto: Context, nombre: String, imagen: Bitmap): Int = withContext(Dispatchers.IO) {
    val datos = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, nombre)
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/BookOS")
    }
    val destino = contexto.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, datos)
        ?: return@withContext R.string.imagen_no_guardada
    guardarEn(contexto, destino, imagen).also {
        if (it == R.string.imagen_no_guardada) contexto.contentResolver.delete(destino, null, null)
    }
}
