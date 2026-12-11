package com.bookos.player.ui

import android.content.Intent
import android.net.Uri
import android.text.format.Formatter

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bookos.player.BuildConfig
import com.bookos.player.R
import com.bookos.player.actualizacion.Actualizacion
import com.bookos.player.actualizacion.Actualizador
import com.bookos.player.actualizacion.BloqueNotas
import com.bookos.player.actualizacion.EstadoActualizacion
import com.bookos.player.actualizacion.NotasVersion

/** Las notas completas quedan a un toque para que avisar de una versión no tape toda la app. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AvisoActualizacion(info: Actualizacion, alCerrar: () -> Unit) {
    val ui = LocalInterfaz.current
    val contexto = LocalContext.current
    val estado by ui.app.actualizador.estado.collectAsStateWithLifecycle()
    val colores = MaterialTheme.colorScheme
    val ocupado = estado is EstadoActualizacion.Descargando || estado == EstadoActualizacion.Instalando
    val resumen = remember(info.notas) {
        NotasVersion.bloques(info.notas).firstNotNullOfOrNull {
            when (it) {
                is BloqueNotas.Vineta -> it.texto
                is BloqueNotas.Parrafo -> it.texto
                else -> null
            }
        }.orEmpty()
    }
    val movimiento = MaterialTheme.motionScheme
    // La descarga llega a trozos: sin suavizar, la barra avanzaba a saltos.
    val fraccion by animateFloatAsState(
        (estado as? EstadoActualizacion.Descargando)?.fraccion ?: 0f,
        movimiento.slowEffectsSpec(),
        label = "fraccion",
    )
    // Lo que cambia entre estados funde y el cuadro cambia de alto con la curva
    // del sistema de movimiento, en vez de saltar de tamaño.
    val transicion: AnimatedContentTransitionScope<*>.() -> ContentTransform = {
        (fadeIn(movimiento.defaultEffectsSpec()) togetherWith fadeOut(movimiento.fastEffectsSpec()))
            .using(SizeTransform(clip = false) { _, _ -> movimiento.defaultSpatialSpec() })
    }
    AlertDialog(
        onDismissRequest = alCerrar,
        icon = {
            // El icono rebota al entrar: dice «hay algo nuevo» antes de leer nada.
            val escala = remember { Animatable(0.6f) }
            LaunchedEffect(Unit) { escala.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow)) }
            Icono(R.drawable.ic_system_update, null, Modifier.graphicsLayer { scaleX = escala.value; scaleY = escala.value })
        },
        title = {
            AnimatedContent(
                when (estado) {
                    is EstadoActualizacion.Descargando -> R.string.descargando_actualizacion
                    EstadoActualizacion.Instalando -> R.string.instalando
                    else -> R.string.actualizacion_titulo
                },
                transitionSpec = transicion,
                label = "titulo",
            ) { Text(stringResource(it), Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
        },
        text = {
            AnimatedContent(estado, Modifier.fillMaxWidth(), transitionSpec = transicion, contentKey = { it::class }, label = "estado") { e ->
                when (e) {
                    is EstadoActualizacion.Descargando -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (e.bytesTotales > 0) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                // La misma onda que la barra del reproductor: dice «en marcha».
                                LinearWavyProgressIndicator(progress = { fraccion }, modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(12.dp))
                                // Cifras de ancho fijo: si no, el porcentaje bailaba al subir.
                                Text(
                                    stringResource(R.string.actualizacion_progreso, (fraccion * 100).toInt()),
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                )
                            }
                            Text(
                                stringResource(R.string.actualizacion_bytes,
                                    Formatter.formatShortFileSize(contexto, e.bytesDescargados),
                                    Formatter.formatShortFileSize(contexto, e.bytesTotales)),
                                style = MaterialTheme.typography.bodySmall,
                                color = colores.onSurfaceVariant,
                            )
                        } else {
                            LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                            Text(Formatter.formatShortFileSize(contexto, e.bytesDescargados), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    EstadoActualizacion.Instalando -> Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
                    is EstadoActualizacion.Error -> Text(stringResource(R.string.error_actualizacion, e.mensaje), color = colores.error, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    else -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            "v${BuildConfig.VERSION_NAME} → v${info.version}",
                            style = MaterialTheme.typography.labelLarge,
                            color = colores.primary,
                        )
                        if (resumen.isNotEmpty()) {
                            Text(enriquecido(resumen, colores.surfaceContainerHighest), maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                        if (info.notas.isNotBlank()) {
                            TextButton(onClick = {
                                val url = "https://github.com/${Actualizador.REPO}/releases/tag/${Actualizador.PREFIJO}${Uri.encode(info.version)}"
                                contexto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            }) { Text(stringResource(R.string.ver_novedades)) }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (ocupado) {
                TextButton(onClick = alCerrar) { Text(stringResource(R.string.ocultar)) }
            } else {
                TextButton(onClick = { ui.app.actualizador.descargarEInstalar(info) }) {
                    Text(stringResource(if (estado is EstadoActualizacion.Error) R.string.reintentar else R.string.actualizar))
                }
            }
        },
        dismissButton = {
            if (!ocupado) {
                TextButton(onClick = alCerrar) { Text(stringResource(R.string.mas_tarde)) }
            }
        },
    )
}

@Composable
internal fun BloqueNota(b: BloqueNotas) {
    val colores = MaterialTheme.colorScheme
    val cuerpo = MaterialTheme.typography.bodyMedium
    when (b) {
        is BloqueNotas.Titulo -> Text(enriquecido(b.texto, colores.surfaceContainerHighest), style = MaterialTheme.typography.titleSmall)
        is BloqueNotas.Parrafo -> Text(enriquecido(b.texto, colores.surfaceContainerHighest), style = cuerpo, color = colores.onSurfaceVariant)
        is BloqueNotas.Cita -> Row {
            Box(Modifier.width(3.dp).heightIn(min = 20.dp).background(colores.outlineVariant, CircleShape))
            Spacer(Modifier.width(12.dp))
            Text(enriquecido(b.texto, colores.surfaceContainerHighest), style = cuerpo, fontStyle = FontStyle.Italic, color = colores.onSurfaceVariant)
        }
        BloqueNotas.Separador -> HorizontalDivider(color = colores.outlineVariant)
        is BloqueNotas.Vineta -> Row {
            Text(
                b.numero?.let { "$it." } ?: "•",
                Modifier.width(20.dp),
                style = cuerpo,
                color = colores.primary,
                fontWeight = FontWeight.Bold,
            )
            Text(enriquecido(b.texto, colores.surfaceContainerHighest), Modifier.weight(1f), style = cuerpo, color = colores.onSurface)
        }
    }
}

private val EN_LINEA = Regex("""\*\*(.+?)\*\*|`([^`]+)`|\[([^\]]+)]\([^)]*\)|(?<![\w*])[*_](\S(?:.*?\S)?)[*_](?![\w*])""")

/**
 * Negrita, cursiva y código en línea. Los enlaces se quedan en su texto,
 * como en Windows: abrirlos desde unas notas no aporta y el texto viene de la red.
 */
private fun enriquecido(texto: String, fondoCodigo: Color): AnnotatedString = buildAnnotatedString {
    var desde = 0
    for (m in EN_LINEA.findAll(texto)) {
        append(texto, desde, m.range.first)
        val (negrita, codigo, enlace, cursiva) = m.destructured
        when {
            negrita.isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(negrita) }
            codigo.isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = fondoCodigo)) { append(codigo) }
            enlace.isNotEmpty() -> append(enlace)
            else -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(cursiva) }
        }
        desde = m.range.last + 1
    }
    append(texto, desde, texto.length)
}
