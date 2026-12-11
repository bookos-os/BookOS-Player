package com.bookos.player.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bookos.player.R
import com.bookos.player.vinculo.EstadoSincronizacion
import com.bookos.player.vinculo.FalloVinculo
import com.bookos.player.vinculo.Vinculo
import com.bookos.player.youtube.SesionCaducada
import kotlinx.coroutines.launch

/**
 * Vincula con el ordenador (QR o código) y trae la sesión de YouTube Music en
 * el mismo paso: escanear el QR es lo que «inicia sesión» en el móvil.
 */
fun Interfaz.vincular(codigo: String, hosts: List<String> = emptyList(), puerto: Int = Vinculo.PUERTO) {
    if (vinculando) return
    conRedLocal { vincularYa(codigo, hosts, puerto) }
}

private fun Interfaz.vincularYa(codigo: String, hosts: List<String>, puerto: Int) {
    if (vinculando) return
    vinculando = true
    app.ambito.launch {
        try {
            val o = app.vinculo.vincular(codigo, hosts, puerto)
            // Lo que se espera de vincular es tener YouTube Music en el móvil:
            // si el ordenador no tiene sesión, se dice, para que no parezca que no hizo nada.
            val conSesion = app.sincronizador.traerSesion()
            avisar(app.getString(if (conSesion) R.string.vinculado_con_sesion else R.string.vinculado_sin_sesion, o.nombre))
        } catch (e: Exception) {
            avisar(app.textoDeFallo(e))
        } finally {
            vinculando = false
        }
    }
}

fun Context.textoDeFallo(e: Throwable): String = getString(
    when (e) {
        is FalloVinculo -> when (e.motivo) {
            FalloVinculo.Motivo.CODIGO -> R.string.codigo_invalido
            FalloVinculo.Motivo.SIN_RESPUESTA -> R.string.ordenador_sin_respuesta
            FalloVinculo.Motivo.RECHAZADO -> R.string.codigo_rechazado
        }
        is SesionCaducada -> R.string.sesion_caducada
        is SecurityException -> R.string.falta_permiso_almacenamiento
        else -> R.string.error_conexion
    },
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TarjetaOrdenador() {
    val ui = LocalInterfaz.current
    val conCamara = remember { ui.app.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    val ordenador by ui.app.vinculo.ordenador.collectAsStateWithLifecycle()
    val sincronizacion by ui.app.sincronizador.estado.collectAsStateWithLifecycle()
    // Sin superficie propia: va dentro de una sección de Ajustes, que pone el bloque.
    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val o = ordenador
        if (o == null) {
            Text(stringResource(R.string.vincular_ordenador), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.vincular_ordenador_detalle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (ui.vinculando) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (conCamara) {
                    Button(onClick = { ui.dialogoVinculo = DialogoVinculo.ESCANER }, enabled = !ui.vinculando) { Text(stringResource(R.string.escanear_qr)) }
                    OutlinedButton(onClick = { ui.dialogoVinculo = DialogoVinculo.CODIGO }, enabled = !ui.vinculando) { Text(stringResource(R.string.escribir_codigo)) }
                } else {
                    Button(onClick = { ui.dialogoVinculo = DialogoVinculo.CODIGO }, enabled = !ui.vinculando) { Text(stringResource(R.string.escribir_codigo)) }
                }
            }
            return@Column
        }
        Text(stringResource(R.string.vinculado_con, o.nombre), style = MaterialTheme.typography.titleMedium)
        // Copiar avisa canción a canción: sin suavizar, la barra iba a saltos.
        val progreso by animateFloatAsState(
            (sincronizacion as? EstadoSincronizacion.Copiando)?.let { it.hechas / it.total.coerceAtLeast(1).toFloat() } ?: 0f,
            MaterialTheme.motionScheme.slowEffectsSpec(),
            label = "progreso",
        )
        val movimiento = MaterialTheme.motionScheme
        // Una transición por fase (no por canción copiada): funde y cambia de alto
        // con la curva del sistema, en vez de saltar de tamaño la tarjeta.
        AnimatedContent(
            sincronizacion,
            Modifier.fillMaxWidth(),
            transitionSpec = {
                (fadeIn(movimiento.defaultEffectsSpec()) togetherWith fadeOut(movimiento.fastEffectsSpec()))
                    .using(SizeTransform(clip = false) { _, _ -> movimiento.defaultSpatialSpec() })
            },
            contentKey = { it::class },
            label = "sincronizacion",
        ) { s ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (s) {
                    EstadoSincronizacion.Inactiva -> Text(
                        stringResource(R.string.copiar_canciones_detalle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    EstadoSincronizacion.Conectando -> {
                        Text(stringResource(R.string.conectando))
                        LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                    }
                    is EstadoSincronizacion.Copiando -> {
                        // Cifras de ancho fijo: «9 de 40» → «10 de 40» no mueve la línea.
                        Text(stringResource(R.string.n_de_total, s.hechas, s.total), style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"))
                        LinearWavyProgressIndicator(progress = { progreso }, modifier = Modifier.fillMaxWidth())
                    }
                    EstadoSincronizacion.Completando -> {
                        Text(stringResource(R.string.completando_sincronizacion))
                        // La onda, como las otras fases: aquí quedaba la barra plana antigua.
                        LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                    }
                    is EstadoSincronizacion.Hecha -> FilaResultado(R.drawable.ic_check, MaterialTheme.colorScheme.primary,
                        if (s.nuevas == 0) stringResource(R.string.todo_copiado)
                        else pluralStringResource(R.plurals.n_copiadas, s.nuevas, s.nuevas))
                    is EstadoSincronizacion.Error -> FilaResultado(R.drawable.ic_error, MaterialTheme.colorScheme.error, ui.app.textoDeFallo(s.fallo))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val ocupado = sincronizacion is EstadoSincronizacion.Conectando || sincronizacion is EstadoSincronizacion.Copiando || sincronizacion is EstadoSincronizacion.Completando
            if (ocupado) {
                OutlinedButton(onClick = { ui.app.sincronizador.detener() }) { Text(stringResource(R.string.detener)) }
            } else {
                Button(onClick = {
                    // En Android 8 y 9 se escribe en Música con el permiso de
                    // almacenamiento; si falta, se pide antes de empezar.
                    ui.pedirPermiso()
                    ui.conRedLocal { ui.app.sincronizador.sincronizar() }
                }) { Text(stringResource(R.string.copiar_canciones)) }
            }
            TextButton(onClick = {
                ui.app.sincronizador.detener()
                ui.app.vinculo.desvincular()
                ui.app.youtube.cerrarSesion()
            }) { Text(stringResource(R.string.desvincular)) }
        }
    }
}

/** Fin de la copia: el icono entra con un rebote para que se note sin leer. */
@Composable
private fun FilaResultado(@androidx.annotation.DrawableRes icono: Int, color: androidx.compose.ui.graphics.Color, texto: String) {
    val escala = remember { Animatable(0.4f) }
    LaunchedEffect(Unit) { escala.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium)) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icono(icono, null, Modifier.size(20.dp).graphicsLayer { scaleX = escala.value; scaleY = escala.value }, color)
        Spacer(Modifier.width(8.dp))
        Text(texto, color = if (color == MaterialTheme.colorScheme.error) color else LocalContentColor.current)
    }
}

@Composable
fun DialogoCodigo(alCerrar: () -> Unit) {
    val ui = LocalInterfaz.current
    var codigo by remember { mutableStateOf("") }
    val valido = Vinculo.normalizar(codigo) != null
    fun enviar() {
        if (!valido) return
        ui.vincular(codigo)
        alCerrar()
    }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.vincular_ordenador)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.codigo_detalle), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = codigo,
                    onValueChange = { codigo = it.take(19) },
                    singleLine = true,
                    placeholder = { Text("XXXX-XXXX-XXXX-XXXX", fontFamily = FontFamily.Monospace) },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { enviar() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = ::enviar, enabled = valido) { Text(stringResource(R.string.vincular)) } },
        dismissButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cancelar)) } },
    )
}
