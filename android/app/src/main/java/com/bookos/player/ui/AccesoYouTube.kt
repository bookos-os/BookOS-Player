package com.bookos.player.ui

import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.bookos.player.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Las credenciales se escriben en Google; la app solo conserva su propia sesión. */
@Composable
fun PantallaAccesoYouTube() {
    val ui = LocalInterfaz.current
    val alcance = rememberCoroutineScope()
    var navegador by remember { mutableStateOf<WebView?>(null) }
    var progreso by remember { mutableFloatStateOf(0f) }
    var confirmable by remember { mutableStateOf(false) }
    var guardando by remember { mutableStateOf(false) }
    var puedeVolver by remember { mutableStateOf(false) }
    val fallo = stringResource(R.string.youtube_acceso_fallido)
    BackHandler(puedeVolver) { navegador?.goBack() }
    PantallaBase(titulo = stringResource(R.string.youtube_iniciar_sesion), compacta = true) { relleno ->
        Column(Modifier.fillMaxSize().padding(relleno)) {
            if (progreso < 1f) LinearProgressIndicator(progress = { progreso }, modifier = Modifier.fillMaxWidth())
            AndroidView(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                factory = { contexto -> WebView(contexto).apply {
                    navegador = this
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    // Como en Windows, se conserva el agente del motor real:
                    // anunciar Firefox dentro de Chromium provoca el rechazo de Google.
                    CookieManager.getInstance().setAcceptCookie(true)
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView, newProgress: Int) { progreso = newProgress / 100f }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = request.url.scheme != "https"
                        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) { confirmable = false }
                        override fun onPageFinished(view: WebView, url: String?) {
                            puedeVolver = view.canGoBack()
                            if (android.net.Uri.parse(url.orEmpty()).host == "music.youtube.com") {
                                view.evaluateJavascript("Boolean(window.ytcfg && ytcfg.get('LOGGED_IN'))") { confirmable = it == "true" }
                            }
                        }
                    }
                    loadUrl("https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fmusic.youtube.com%2F")
                } },
                onRelease = { navegador = null; it.destroy() },
            )
            Button(
                enabled = confirmable && !guardando,
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                onClick = {
                    val vista = navegador ?: return@Button
                    val cookies = CookieManager.getInstance().getCookie("https://music.youtube.com").orEmpty()
                    if (!cookies.split(';').any { it.trim().startsWith("__Secure-3PAPISID=") }) {
                        ui.avisar(fallo)
                        return@Button
                    }
                    guardando = true
                    vista.evaluateJavascript("JSON.stringify({authuser:String(ytcfg.get('SESSION_INDEX') || '0')})") { dato ->
                        alcance.launch {
                            try {
                                val json = JSONObject(org.json.JSONTokener(dato).nextValue() as String)
                                CookieManager.getInstance().flush()
                                withContext(Dispatchers.IO) { ui.app.youtube.guardarSesion(cookies, json.getString("authuser")) }
                                ui.atras()
                            } catch (e: Exception) {
                                if (e is kotlinx.coroutines.CancellationException) throw e
                                guardando = false
                                ui.avisar(fallo)
                            }
                        }
                    }
                },
            ) { Text(stringResource(R.string.youtube_usar_cuenta)) }
        }
    }
}
