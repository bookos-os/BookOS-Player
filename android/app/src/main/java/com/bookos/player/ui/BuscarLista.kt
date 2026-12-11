package com.bookos.player.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bookos.player.R
import com.bookos.player.datos.OrdenLista

@Composable
fun MenuOrdenLista(orden: OrdenLista, alCambiar: (OrdenLista) -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    val etiquetas = mapOf(OrdenLista.ORIGINAL to R.string.orden_original, OrdenLista.TITULO to R.string.orden_titulo,
        OrdenLista.ARTISTA to R.string.orden_artista, OrdenLista.DURACION to R.string.orden_duracion, OrdenLista.ULTIMAS to R.string.orden_ultimas)
    Box {
        IconButton(onClick = { abierto = true }) { Icono(R.drawable.ic_tune, stringResource(R.string.orden_lista)) }
        DropdownMenu(abierto, { abierto = false }) {
            etiquetas.forEach { (opcion, etiqueta) ->
                DropdownMenuItem(text = { Text(stringResource(etiqueta)) }, onClick = { alCambiar(opcion); abierto = false },
                    trailingIcon = { if (opcion == orden) Icono(R.drawable.ic_check, null) })
            }
        }
    }
}

@Composable
fun CampoBusquedaLista(consulta: String, alCambiar: (String) -> Unit) {
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { foco.requestFocus() }
    OutlinedTextField(consulta, alCambiar, label = { Text(stringResource(R.string.buscar_en_lista)) },
        modifier = Modifier.fillMaxWidth().padding(16.dp).focusRequester(foco), singleLine = true,
        trailingIcon = { if (consulta.isNotEmpty()) IconButton(onClick = { alCambiar("") }) { Icono(R.drawable.ic_close, stringResource(R.string.borrar_busqueda)) } })
}
