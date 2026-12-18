package com.bookos.player

import com.bookos.player.discord.ActividadDiscord
import org.junit.Assert.*
import org.junit.Test

class ActividadDiscordTest {
    @Test fun progresoUsaTiemposAbsolutosYAdmiteVelocidad() {
        val ahora = 1_700_000_000_000L
        val datos = ActividadDiscord.de("Tema", "Artista", "Disco",
            "https://i.ytimg.com/vi/ejemplo/hqdefault.jpg", ahora, 10_000, 30_000, 2f)!!
        assertEquals(1_699_999_995L, datos.inicio)
        assertEquals(1_700_000_010L, datos.fin)
        assertEquals("Artista", datos.artista)
        assertTrue(datos.portada.startsWith("https://"))
    }

    @Test fun noPublicaRutasNiCredencialesEnPortadas() {
        val dudosas = listOf("file:///música/secret.png", "contents://gallery/a.png", "https://192.168.1.1/c",
            "https://nobody@example.test/a", "https://i.ytimg.com/a?token=secreto", "https://i.ytimg.com:81/a",
            "https://i.ytimg.com.ejemplo.com/a", "https://i.ytimg.com/a#secret")
        dudosas.forEach {
            assertEquals("", ActividadDiscord.de("Tema", "", "", it, 1_700_000_000_000L, 0, 0, 1f)!!.portada)
        }
    }

    @Test fun sinDuracionNoInventaElFinalYRespetaUnicode() {
        val foto = ActividadDiscord.de("🎵", "🎼".repeat(150), null, null, 1_700_000_000_000L, 1000, -1, 1f)!!
        assertEquals(0L, foto.fin)
        assertEquals("🎵\u2800", foto.titulo)
        assertEquals("🎼".repeat(128), foto.artista)
        assertNull(ActividadDiscord.de(" ", null, null, null, 0, 0, 0, 1f))
    }
}
