package com.bookos.player.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bookos.player.R
import com.bookos.player.datos.Cancion
import com.bookos.player.datos.ListaReproduccion
import com.bookos.player.datos.Texto

@Composable
fun DialogoAgregarCanciones(lista: ListaReproduccion, canciones: List<Cancion>, alCerrar: () -> Unit) {
    val ui = LocalInterfaz.current
    var consulta by remember { mutableStateOf("") }
    var seleccion by remember { mutableStateOf(emptySet<String>()) }
    val visibles = remember(canciones, consulta) {
        val texto = Texto.plegar(consulta)
        canciones.distinctBy { it.ruta }.filter { Texto.plegar("${it.titulo} ${it.artista}").contains(texto) }.sortedBy { it.titulo }
    }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.anadir_canciones)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(consulta, { consulta = it }, label = { Text(stringResource(R.string.buscar)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 340.dp)) {
                    if (visibles.isEmpty()) item { Text(stringResource(R.string.listas_sin_resultados)) }
                    items(visibles, key = { it.ruta }) { c ->
                        val incluida = c.ruta in lista.rutas
                        Row(Modifier.fillMaxWidth().clickable(enabled = !incluida) {
                            seleccion = if (c.ruta in seleccion) seleccion - c.ruta else seleccion + c.ruta
                        }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = incluida || c.ruta in seleccion, onCheckedChange = null, enabled = !incluida)
                            Spacer(Modifier.width(8.dp))
                            Caratula(c, Modifier.size(40.dp))
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(c.titulo, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                                Text(if (incluida) stringResource(R.string.ya_en_lista) else c.artista, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = seleccion.isNotEmpty(), onClick = {
                val elegidas = canciones.filter { it.ruta in seleccion }
                ui.app.estado.registrarRemotas(elegidas)
                val nuevas = ui.app.estado.anadirALista(lista.id, elegidas.map { it.ruta })
                ui.avisar(if (nuevas > 0) ui.app.resources.getQuantityString(R.plurals.canciones_anadidas, nuevas, nuevas) else ui.app.getString(R.string.sin_canciones_nuevas))
                alCerrar()
            }) { Text(stringResource(R.string.anadir_seleccion, seleccion.size)) }
        },
        dismissButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cancelar)) } },
    )
}
