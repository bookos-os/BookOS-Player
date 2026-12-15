package com.bookos.player.ui

import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bookos.player.R

// Movimiento de los controles del reproductor. Las constantes vienen de
// BitChord (GPL-3.0, ui/player/ExpandedPlayPauseMotion.kt y PlayerSkipMotion.kt),
// que las ajustó fotograma a fotograma; el código es una versión reducida.

/** Disco translúcido tras el icono al pulsar, en vez de la onda de Material: no tapa el fondo. */
@Composable
private fun Modifier.discoPulsacion(pulsado: Boolean, tinte: Color, diametro: Dp): Modifier {
    // Entra en 45 ms y sale en 100: el dedo lo ve antes de levantarse.
    val opacidad by animateFloatAsState(
        if (pulsado) 1f else 0f,
        if (pulsado) tween(45, easing = LinearOutSlowInEasing) else tween(100),
        label = "disco",
    )
    return drawBehind {
        if (opacidad > 0f) {
            val radio = diametro.toPx() / 2f
            val relleno = tinte.copy(alpha = 0.08f)
            drawCircle(
                Brush.radialGradient(0f to relleno, 0.92f to relleno, 1f to tinte.copy(alpha = 0f), center = Offset(size.width / 2f, size.height / 2f), radius = radio),
                radius = radio,
                alpha = opacidad,
            )
        }
    }
}

/**
 * Reproducir/pausa: un solo muelle mueve los dos símbolos. El que se va encoge,
 * se apaga y se desenfoca mientras el otro crece, así nunca se ven dos iconos
 * nítidos a la vez. El desenfoque solo existe desde Android 12; antes quedan
 * escala y opacidad.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BotonReproducir(
    reproduciendo: Boolean,
    descripcion: String,
    alPulsar: () -> Unit,
    glifo: Dp = 64.dp,
    expresivo: Boolean = false,
    cargando: Boolean = false,
) {
    val fase = remember { Animatable(if (reproduciendo) 1f else 0f) }
    LaunchedEffect(reproduciendo) { fase.animateTo(if (reproduciendo) 1f else 0f, spring(dampingRatio = 0.68f, stiffness = 170f)) }
    val interaccion = remember { MutableInteractionSource() }
    val pulsado by interaccion.collectIsPressedAsState()
    val presion by animateFloatAsState(if (pulsado) 0.9f else 1f, tween(100, easing = LinearOutSlowInEasing), label = "presion")
    val simbolo: @Composable () -> Unit = {
        Box(Modifier.size(if (expresivo) glifo * 0.8f else glifo).graphicsLayer { scaleX = presion; scaleY = presion }) {
            for (pausa in listOf(false, true)) {
                Icono(
                    if (pausa) R.drawable.ic_pause_relleno else R.drawable.ic_play_arrow_relleno,
                    if (pausa == reproduciendo) descripcion else null,
                    Modifier.matchParentSize().graphicsLayer {
                        val peso = if (pausa) fase.value else 1f - fase.value
                        val w = peso.coerceIn(0f, 1f)
                        alpha = w * w * (3f - 2f * w)
                        val escala = peso.coerceIn(0.35f, 1.08f)
                        scaleX = escala; scaleY = escala
                        val radio = size.width * 0.16f * (1f - w)
                        renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && alpha > 0f && radio > 0f) BlurEffect(radio, radio, TileMode.Decal) else null
                    },
                )
            }
        }
    }
    val tamano = Modifier.size(glifo * 1.5f)
    if (expresivo) {
        val colores = MaterialTheme.colorScheme
        FilledIconToggleButton(
            checked = reproduciendo,
            onCheckedChange = { alPulsar() },
            shapes = IconButtonDefaults.toggleableShapes(),
            modifier = tamano,
            colors = IconButtonDefaults.filledIconToggleButtonColors(
                containerColor = colores.primaryContainer,
                contentColor = colores.onPrimaryContainer,
                checkedContainerColor = colores.primary,
                checkedContentColor = colores.onPrimary,
            ),
            interactionSource = interaccion,
        ) {
            if (cargando) {
                Box(Modifier.semantics { contentDescription = descripcion }) {
                    LoadingIndicator(Modifier.size(glifo * 0.72f), color = LocalContentColor.current)
                }
            } else simbolo()
        }
    } else Box(
        tamano
            .discoPulsacion(pulsado, LocalContentColor.current, glifo * 1.7f)
            .clickable(interaccion, indication = null, role = Role.Button, onClickLabel = descripcion, onClick = alPulsar),
        contentAlignment = Alignment.Center,
    ) { simbolo() }
}

/**
 * Anterior/siguiente: al tocar, el icono se adelanta un cuarto de su ancho en
 * su sentido y vuelve con muelle. Una versión reducida de la «cinta» de
 * BitChord, que parte el trazado del icono en dos flechas; aquí no hace falta
 * reescribir los vectores para que el toque se note.
 */
@Composable
fun BotonSalto(@DrawableRes icono: Int, descripcion: String, adelante: Boolean, alPulsar: () -> Unit, glifo: Dp = 44.dp) {
    val interaccion = remember { MutableInteractionSource() }
    val pulsado by interaccion.collectIsPressedAsState()
    var toques by remember { mutableIntStateOf(0) }
    val empuje = remember { Animatable(0f) }
    LaunchedEffect(toques) {
        if (toques == 0) return@LaunchedEffect
        empuje.animateTo(1f, tween(110, easing = LinearOutSlowInEasing))
        empuje.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 300f))
    }
    val tinte = LocalContentColor.current
    Box(
        Modifier
            .size(glifo * 1.6f)
            .discoPulsacion(pulsado, tinte, glifo * 1.7f)
            .clickable(interaccion, indication = null, role = Role.Button, onClickLabel = descripcion) { toques++; alPulsar() },
        contentAlignment = Alignment.Center,
    ) {
        Icono(
            icono,
            descripcion,
            Modifier.size(glifo).graphicsLayer {
                translationX = empuje.value * size.width * 0.25f * (if (adelante) 1f else -1f)
                val e = 1f - empuje.value * 0.08f
                scaleX = e; scaleY = e
            },
            tinte,
        )
    }
}
