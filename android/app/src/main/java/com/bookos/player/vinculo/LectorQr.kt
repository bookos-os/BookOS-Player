package com.bookos.player.vinculo

import com.google.zxing.BinaryBitmap
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

/**
 * Texto del QR que haya en un fotograma, o null. Recibe solo el plano de
 * luminancia (Y) tal como lo da la cámara: `paso` es el ancho de fila en
 * memoria, que puede ser mayor que `ancho` por relleno.
 *
 * La mayoría de fotogramas no traen un QR legible (movido, desenfocado,
 * todavía apuntando a otra cosa): para ZXing eso es una ReaderException y aquí
 * es el caso normal, no un error.
 */
fun leerQr(luminancia: ByteArray, paso: Int, ancho: Int, alto: Int): String? = try {
    val fuente = PlanarYUVLuminanceSource(luminancia, paso, alto, 0, 0, ancho, alto, false)
    QRCodeReader().decode(BinaryBitmap(HybridBinarizer(fuente))).text
} catch (_: ReaderException) {
    null
}
