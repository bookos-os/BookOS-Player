package com.bookos.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bookos.player.R
import com.bookos.player.datos.Cancion
import com.bookos.player.datos.Edicion

/**
 * Editar título, artista, álbum y año. En escritorio se escriben en el
 * archivo; aquí se guardan en la app (ver [Edicion]) y lo dice la propia hoja.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HojaEditar(c: Cancion, alCerrar: () -> Unit) {
    val ui = LocalInterfaz.current
    val ediciones by ui.app.estado.ediciones.collectAsStateWithLifecycle()
    val previa = ediciones[c.ruta]
    var titulo by rememberSaveable { mutableStateOf(c.titulo) }
    var artista by rememberSaveable { mutableStateOf(c.artista) }
    var album by rememberSaveable { mutableStateOf(c.album) }
    var artistaAlbum by rememberSaveable { mutableStateOf(c.artistaAlbum) }
    var anio by rememberSaveable { mutableStateOf(c.anio.takeIf { it > 0 }?.toString().orEmpty()) }
    val anioValido = anio.isEmpty() || anio.toIntOrNull()?.let { it in 1..9999 } == true
    val guardados = stringResource(R.string.detalles_guardados)

    fun guardar() {
        // Lo que no se tocó conserva la edición anterior, si la había: así una
        // segunda edición no deshace la primera.
        fun campo(nuevo: String, actual: String, antes: String?) = if (nuevo.trim() != actual) nuevo.trim() else antes
        ui.app.estado.editar(
            c.ruta,
            Edicion(
                titulo = campo(titulo, c.titulo, previa?.titulo)?.ifBlank { null },
                artista = campo(artista, c.artista, previa?.artista),
                album = campo(album, c.album, previa?.album),
                artistaAlbum = campo(artistaAlbum, c.artistaAlbum, previa?.artistaAlbum),
                anio = if (anio != (c.anio.takeIf { it > 0 }?.toString().orEmpty())) anio.toIntOrNull() ?: 0 else previa?.anio,
            ),
        )
        ui.app.biblioteca.recargar()
        ui.avisar(guardados)
        alCerrar()
    }

    ModalBottomSheet(onDismissRequest = alCerrar, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding()
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Caratula(c.albumId, c.id, Modifier.size(56.dp))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.editar_detalles), style = MaterialTheme.typography.titleLarge)
                    Text(
                        c.ruta.substringAfterLast('/'),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Campo(stringResource(R.string.titulo), titulo) { titulo = it }
            Campo(stringResource(R.string.orden_artista), artista) { artista = it }
            Campo(stringResource(R.string.orden_album), album) { album = it }
            Campo(stringResource(R.string.artista_album), artistaAlbum) { artistaAlbum = it }
            OutlinedTextField(
                value = anio,
                onValueChange = { anio = it.filter(Char::isDigit).take(4) },
                label = { Text(stringResource(R.string.anio)) },
                isError = !anioValido,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                stringResource(R.string.edicion_nota),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                if (previa != null) {
                    FilledTonalButton(onClick = {
                        ui.app.estado.editar(c.ruta, null)
                        ui.app.biblioteca.recargar()
                        alCerrar()
                    }) { Text(stringResource(R.string.restaurar_originales)) }
                }
                Button(onClick = ::guardar, enabled = titulo.isNotBlank() && anioValido) { Text(stringResource(R.string.guardar)) }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun Campo(etiqueta: String, valor: String, alCambiar: (String) -> Unit) {
    OutlinedTextField(
        value = valor,
        onValueChange = alCambiar,
        label = { Text(etiqueta) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth(),
    )
}
