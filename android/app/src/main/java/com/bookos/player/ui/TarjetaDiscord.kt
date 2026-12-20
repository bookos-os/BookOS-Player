package com.bookos.player.ui

import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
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
    val habilitada by discord.habilitada.collectAsStateWithLifecycle()
    val ordenador by LocalInterfaz.current.app.vinculo.ordenador.collectAsStateWithLifecycle()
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
        if (ordenador == null) {
            Text(stringResource(R.string.discord_sin_ordenador), style = MaterialTheme.typography.bodyMedium)
        } else {
            Text(stringResource(when (estado) {
                Estado.DESCONECTADO -> R.string.discord_desconectado
                Estado.LISTO -> R.string.discord_listo
                Estado.COMPARTIENDO -> R.string.discord_compartiendo
                Estado.SIN_RESPUESTA -> R.string.discord_sin_respuesta
                Estado.RECHAZADO -> R.string.discord_rechazado
                Estado.PC_ANTIGUO -> R.string.discord_pc_antiguo
                Estado.APAGADO_EN_PC -> R.string.discord_apagado_en_pc
            }), style = MaterialTheme.typography.bodyMedium)
            Row(
                Modifier.fillMaxWidth().toggleable(habilitada, role = Role.Switch, onValueChange = discord::configurar),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.discord_interruptor))
                Switch(checked = habilitada, onCheckedChange = null)
            }
        }
    }
}
