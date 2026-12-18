package com.bookos.player.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bookos.player.R

@Composable
fun BarraSeleccion(modifier: Modifier = Modifier) {
    val ui = LocalInterfaz.current
    val canciones = ui.seleccion.values.toList()
    Surface(modifier, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = ui::salirSeleccion) { Icono(R.drawable.ic_close, stringResource(R.string.cancelar)) }
            Text(canciones.size.toString(), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            IconButton(onClick = { ui.elegirLista(canciones); ui.salirSeleccion() }) { Icono(R.drawable.ic_playlist_add, stringResource(R.string.anadir_a_lista)) }
            IconButton(onClick = {
                ui.app.estado.registrarRemotas(canciones)
                ui.reproductor.anadirACola(canciones)
                ui.salirSeleccion()
                ui.avisarBreve(ui.app.getString(R.string.aviso_en_cola))
            }) { Icono(R.drawable.ic_queue_music, stringResource(R.string.anadir_a_cola)) }
            if (canciones.any { it.uriRemota != null }) IconButton(onClick = {
                ui.app.descargasYouTube.encolar(canciones)
                ui.salirSeleccion()
                ui.ir(Pantalla.DescargasYouTube)
            }) { Icono(R.drawable.ic_download, stringResource(R.string.descargar)) }
            val lista = ui.actual as? Pantalla.Lista
            if (lista != null) IconButton(onClick = {
                ui.quitarDeLista(lista.id, ui.seleccion.keys)
                ui.salirSeleccion()
            }) { Icono(R.drawable.ic_playlist_remove, stringResource(R.string.quitar_de_lista)) }
        }
    }
}
