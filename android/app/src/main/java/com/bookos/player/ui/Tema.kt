package com.bookos.player.ui

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.bookos.player.datos.Tema

// Esquinas de las carátulas, las mismas en todas las pantallas (antes había
// 12, 16 y 20 sueltos y cada pantalla parecía de una app distinta). Como en
// SimpMusic: pequeñas y discretas en listas, más redondas en las fichas.
val FormaCaratula = RoundedCornerShape(8.dp)
val FormaFicha = RoundedCornerShape(16.dp)

/**
 * Material 3 Expressive. Con Android 12+ el color sale del fondo de pantalla,
 * igual que en escritorio la paleta de BookOS sale del fondo. Sin color
 * dinámico (Android 8–11) queda la paleta base de Material, del mismo violeta
 * que el acento #7C5CFC de BookOS.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TemaBookOS(tema: Tema, colorDinamico: Boolean, contenido: @Composable () -> Unit) {
    val oscuro = when (tema) {
        Tema.SISTEMA -> isSystemInDarkTheme()
        Tema.CLARO -> false
        Tema.OSCURO -> true
    }
    val contexto = LocalContext.current
    val esquema: ColorScheme = when {
        colorDinamico && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (oscuro) dynamicDarkColorScheme(contexto) else dynamicLightColorScheme(contexto)
        oscuro -> darkColorScheme()
        else -> expressiveLightColorScheme()
    }
    MaterialExpressiveTheme(
        colorScheme = esquema,
        motionScheme = MotionScheme.expressive(),
        content = contenido,
    )
}

/**
 * Color de la carátula para teñir el reproductor, como el --dyn de escritorio.
 * Media de una miniatura de 16×16 pesada por saturación: la media simple de
 * una portada con mucho negro o blanco daba un gris sin carácter.
 */
fun colorDeCaratula(bitmap: Bitmap): Color {
    val chica = Bitmap.createScaledBitmap(bitmap, 16, 16, true)
    var r = 0f; var g = 0f; var b = 0f; var peso = 0f
    val hsv = FloatArray(3)
    for (y in 0 until 16) for (x in 0 until 16) {
        val p = chica.getPixel(x, y)
        android.graphics.Color.colorToHSV(p, hsv)
        val w = 0.05f + hsv[1] * hsv[2]
        r += android.graphics.Color.red(p) * w
        g += android.graphics.Color.green(p) * w
        b += android.graphics.Color.blue(p) * w
        peso += w
    }
    if (chica !== bitmap) chica.recycle()
    return Color(r / peso / 255f, g / peso / 255f, b / peso / 255f)
}

/**
 * Fondo difuminado del reproductor: la carátula a 48 px con tres pasadas de
 * desenfoque de caja (se aproxima a un gaussiano). Estirarla sin más desde
 * 24 px dejaba ver las celdas del filtrado bilineal a pantalla completa.
 */
fun caratulaDifusa(bitmap: Bitmap): Bitmap {
    val lado = 48
    val chica = Bitmap.createScaledBitmap(bitmap, lado, lado, true)
    var px = IntArray(lado * lado).also { chica.getPixels(it, 0, lado, 0, 0, lado, lado) }
    repeat(3) { px = cajaVertical(cajaHorizontal(px, lado), lado) }
    return Bitmap.createBitmap(px, lado, lado, Bitmap.Config.ARGB_8888)
}

private const val RADIO_CAJA = 2

private fun cajaHorizontal(px: IntArray, lado: Int) = IntArray(px.size) { i ->
    val y = i / lado
    val x = i % lado
    promedio((x - RADIO_CAJA..x + RADIO_CAJA).map { px[y * lado + it.coerceIn(0, lado - 1)] })
}

private fun cajaVertical(px: IntArray, lado: Int) = IntArray(px.size) { i ->
    val y = i / lado
    val x = i % lado
    promedio((y - RADIO_CAJA..y + RADIO_CAJA).map { px[it.coerceIn(0, lado - 1) * lado + x] })
}

private fun promedio(muestras: List<Int>): Int {
    val n = muestras.size
    val r = muestras.sumOf { (it shr 16) and 0xFF } / n
    val g = muestras.sumOf { (it shr 8) and 0xFF } / n
    val b = muestras.sumOf { it and 0xFF } / n
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}
