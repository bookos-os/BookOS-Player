package com.bookos.player.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.bookos.player.R
import com.bookos.player.vinculo.Vinculo
import com.bookos.player.vinculo.leerQr
import kotlinx.coroutines.awaitCancellation
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Escanea el QR del escritorio y vincula. Existe porque la cámara del sistema
 * lee el QR pero no siempre ofrece abrir un enlace bookosplayer:// (la de
 * LineageOS no lo hace).
 */
@Composable
fun EscanerQr(alCerrar: () -> Unit) {
    val ui = LocalInterfaz.current
    val contexto = LocalContext.current
    var permiso by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(contexto, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val sinPermiso = stringResource(R.string.falta_permiso_camara)
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { concedido ->
        if (concedido) permiso = true
        else {
            ui.avisar(sinPermiso)
            alCerrar()
        }
    }
    LaunchedEffect(Unit) { if (!permiso) pedir.launch(Manifest.permission.CAMERA) }
    var ajeno by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = alCerrar,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (permiso) VistaCamara { texto ->
                val (codigo, hosts, puerto) = Vinculo.desdeEnlace(texto.toUri()) ?: run {
                    ajeno = true
                    return@VistaCamara false
                }
                alCerrar()
                ui.vincular(codigo, hosts, puerto)
                true
            }
            Box(
                Modifier.align(Alignment.Center).size(264.dp)
                    .border(4.dp, Color.White, RoundedCornerShape(32.dp)),
            )
            Row(
                Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = alCerrar) { Icono(R.drawable.ic_close, stringResource(R.string.cerrar), tinte = Color.White) }
                Text(stringResource(R.string.escanear_qr), style = MaterialTheme.typography.titleLarge, color = Color.White)
            }
            Surface(
                Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp),
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Text(
                    stringResource(if (ajeno) R.string.qr_ajeno else R.string.escanear_qr_ayuda),
                    Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}

/** [alLeer] devuelve true cuando el QR le vale: entonces se deja de analizar. */
@Composable
private fun VistaCamara(alLeer: (String) -> Boolean) {
    val contexto = LocalContext.current
    val ciclo = LocalLifecycleOwner.current
    val vista = remember { PreviewView(contexto) }
    val alLeerActual by rememberUpdatedState(alLeer)
    LaunchedEffect(Unit) {
        val proveedor = ProcessCameraProvider.awaitInstance(contexto)
        val camara = if (proveedor.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) CameraSelector.DEFAULT_BACK_CAMERA
        else CameraSelector.DEFAULT_FRONT_CAMERA
        val previa = Preview.Builder().build().apply { setSurfaceProvider(vista.surfaceProvider) }
        // Resolución por defecto del análisis (640×480): en el emulador leyó el
        // QR del escritorio (póster de 0,5 m a 1 m en la escena virtual) en
        // menos de 4 s. Más resolución es más CPU por fotograma en un Redmi 9.
        val analisis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
        val hilo = Executors.newSingleThreadExecutor()
        val hecho = AtomicBoolean(false)
        val principal = ContextCompat.getMainExecutor(contexto)
        analisis.setAnalyzer(hilo) { imagen ->
            imagen.use {
                if (hecho.get()) return@use
                val plano = it.planes[0]
                val luminancia = ByteArray(plano.buffer.remaining()).also(plano.buffer::get)
                val texto = leerQr(luminancia, plano.rowStride, it.width, it.height) ?: return@use
                principal.execute { if (!hecho.get() && alLeerActual(texto)) hecho.set(true) }
            }
        }
        try {
            proveedor.bindToLifecycle(ciclo, camara, previa, analisis)
            awaitCancellation()
        } finally {
            proveedor.unbind(previa, analisis)
            hilo.shutdown()
        }
    }
    AndroidView({ vista }, Modifier.fillMaxSize())
}
