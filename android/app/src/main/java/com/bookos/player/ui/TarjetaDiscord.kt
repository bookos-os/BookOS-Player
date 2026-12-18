package com.bookos.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bookos.player.R
import com.bookos.player.discord.PresenciaDiscord.Estado

@Composable
internal fun TarjetaDiscord() {
    val discord = LocalInterfaz.current.app.discord
    val estado by discord.estado.collectAsStateWithLifecycle()
    val vinculada by discord.vinculada.collectAsStateWithLifecycle()
    LaunchedEffect(discord) { discord.activar() }
    val color = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(color = color.tertiaryContainer, shape = RoundedCornerShape(14.dp)) {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_music_note), contentDescription = null, tint = color.onTertiaryContainer)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.discord_titulo), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.discord_detalle), style = MaterialTheme.typography.bodyMedium, color = color.onSurfaceVariant)
            }
        }
        Surface(color = color.secondaryContainer, shape = RoundedCornerShape(12.dp)) {
            Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_music_note), contentDescription = null, modifier = Modifier.size(16.dp))
                Text(stringResource(R.string.discord_actividad), style = MaterialTheme.typography.labelLarge)
            }
        }
        Text(stringResource(when (estado) {
            Estado.NO_DISPONIBLE -> R.string.discord_no_disponible
            Estado.COMPROBANDO -> R.string.discord_comprobando
            Estado.DESCONECTADO -> R.string.discord_desconectado
            Estado.AUTORIZANDO -> R.string.discord_autorizando
            Estado.CONECTANDO -> R.string.discord_conectando
            Estado.LISTO -> R.string.discord_listo
            Estado.COMPARTIENDO -> R.string.discord_compartiendo
            Estado.DESVINCULANDO -> R.string.discord_desvinculando
            Estado.ERROR -> R.string.discord_error
            Estado.ALMACEN -> R.string.discord_almacen
            Estado.REVOCACION -> R.string.discord_revocacion
            Estado.CADUCADO -> R.string.discord_caducado
        }), style = MaterialTheme.typography.bodyMedium)
        if (estado in setOf(Estado.DESCONECTADO, Estado.ERROR, Estado.CADUCADO)) {
            Button(onClick = discord::conectar, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (vinculada) R.string.discord_reintentar else R.string.discord_entrar))
            }
        }
        if (vinculada || estado in setOf(Estado.AUTORIZANDO, Estado.CONECTANDO, Estado.ALMACEN)) {
            TextButton(onClick = discord::desvincular, enabled = estado != Estado.DESVINCULANDO,
                modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (vinculada || estado == Estado.ALMACEN) R.string.discord_salir else R.string.discord_cancelar))
            }
        }
    }
}
