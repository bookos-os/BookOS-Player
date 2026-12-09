package com.bookos.player.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bookos.player.BuildConfig
import com.bookos.player.R
import com.bookos.player.actualizacion.Actualizador
import com.bookos.player.actualizacion.NotasVersion
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * La versión instalada con lo que trajo: las notas de su release en GitHub,
 * que son las mismas que enseñó el aviso de actualización.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PantallaAcercaDe() {
    val ui = LocalInterfaz.current
    val contexto = LocalContext.current
    val version = BuildConfig.VERSION_NAME
    var reintento by rememberSaveable { mutableIntStateOf(0) }
    val carga = rememberCarga("publicacion-$version", reintento) { ui.app.actualizador.publicacion(version) }
    val colores = MaterialTheme.colorScheme
    fun abrir(url: String) = contexto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

    PantallaBase(stringResource(R.string.acerca_de)) { relleno ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = relleno.calculateTopPadding(), bottom = relleno.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "cabecera") {
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    // El icono de verdad: fondo y primer plano del adaptativo, en la forma de galleta de Expressive.
                    // El fondo del adaptativo no es vectorial y painterResource no lo acepta (cerraba la app).
                    Box(Modifier.size(112.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(colores.primaryContainer)) {
                        Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.fillMaxSize())
                    }
                    Text(
                        stringResource(R.string.app_name),
                        Modifier.padding(top = 16.dp),
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    Text(
                        stringResource(R.string.version, version),
                        Modifier.padding(top = 8.dp).clip(CircleShape).background(colores.secondaryContainer)
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = colores.onSecondaryContainer,
                    )
                    val fecha = ((carga as? Carga.Lista)?.valor)?.fecha
                    if (fecha != null) {
                        val formato = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG) }
                        Text(
                            stringResource(R.string.publicada_el, fecha.atZone(ZoneId.systemDefault()).format(formato)),
                            Modifier.padding(top = 8.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colores.onSurfaceVariant,
                        )
                    }
                }
            }
            item(key = "novedades") {
                Surface(color = colores.surfaceContainer, shape = RoundedCornerShape(24.dp)) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.novedades_version, version), style = MaterialTheme.typography.titleMedium, color = colores.primary)
                        when (val c = carga) {
                            Carga.Cargando -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
                            is Carga.Fallo -> {
                                Text(c.texto, style = MaterialTheme.typography.bodyMedium, color = colores.onSurfaceVariant)
                                Button(onClick = { reintento++ }) { Text(stringResource(R.string.reintentar)) }
                            }
                            is Carga.Lista -> {
                                val p = c.valor
                                val bloques = remember(p) { p?.let { NotasVersion.bloques(it.notas) }.orEmpty() }
                                if (bloques.isEmpty()) {
                                    Text(stringResource(R.string.version_sin_publicar), style = MaterialTheme.typography.bodyMedium, color = colores.onSurfaceVariant)
                                } else {
                                    bloques.forEach { BloqueNota(it) }
                                }
                            }
                        }
                    }
                }
            }
            item(key = "enlaces") {
                Surface(color = colores.surfaceContainer, shape = RoundedCornerShape(24.dp)) {
                    Column(Modifier.padding(vertical = 8.dp)) {
                        Opcion(R.drawable.ic_new_releases, stringResource(R.string.todas_las_versiones), stringResource(R.string.todas_las_versiones_detalle), navega = true) {
                            abrir("https://github.com/${Actualizador.REPO}/releases")
                        }
                        Opcion(R.drawable.ic_open_in_new, stringResource(R.string.codigo_fuente), "github.com/${Actualizador.REPO}", navega = true) {
                            abrir("https://github.com/${Actualizador.REPO}")
                        }
                        Opcion(R.drawable.ic_error, stringResource(R.string.informar_fallo), stringResource(R.string.informar_fallo_detalle), navega = true) {
                            abrir("https://github.com/${Actualizador.REPO}/issues/new")
                        }
                    }
                }
            }
            item(key = "dispositivo") {
                // Lo primero que hace falta para un informe de fallo, a la vista.
                Text(
                    "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                    Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colores.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
