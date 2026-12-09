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
import androidx.compose.material3.LinearProgressIndicator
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
    AlertDialog(
        onDismissRequest = alCerrar,
        title = {
            Text(stringResource(when (estado) {
                is EstadoActualizacion.Descargando -> R.string.descargando_actualizacion
                EstadoActualizacion.Instalando -> R.string.instalando
                else -> R.string.actualizacion_titulo
            }))
        },
        text = {
            AnimatedContent(estado, Modifier.fillMaxWidth(), transitionSpec = { fadeIn() togetherWith fadeOut() }, contentKey = { it::class }, label = "estado") { e ->
                when (e) {
                    is EstadoActualizacion.Descargando -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (e.bytesTotales > 0) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                LinearProgressIndicator(progress = { e.fraccion }, modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(12.dp))
                                Text(stringResource(R.string.actualizacion_progreso, (e.fraccion * 100).toInt()), style = MaterialTheme.typography.labelLarge)
                            }
                            Text(
                                stringResource(R.string.actualizacion_bytes,
                                    Formatter.formatShortFileSize(contexto, e.bytesDescargados),
                                    Formatter.formatShortFileSize(contexto, e.bytesTotales)),
                                style = MaterialTheme.typography.bodySmall,
                                color = colores.onSurfaceVariant,
                            )
                        } else {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text(Formatter.formatShortFileSize(contexto, e.bytesDescargados), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    EstadoActualizacion.Instalando -> LinearProgressIndicator(Modifier.fillMaxWidth())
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
