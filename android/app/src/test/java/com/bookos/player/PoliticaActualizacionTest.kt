package com.bookos.player

import com.bookos.player.actualizacion.Actualizacion
import com.bookos.player.actualizacion.PoliticaActualizacion
import org.junit.Assert.*
import org.junit.Test

class PoliticaActualizacionTest {
    private fun release(v: String) = Actualizacion(v, "notas", "https://example.test/BookOS-$v.apk", 100, null)

    @Test fun noAnunciaVersionIgualOAnterior() {
        assertNull(PoliticaActualizacion.preferida(listOf(release("0.8.5"), release("0.8.6")), "0.8.6"))
        assertNull(PoliticaActualizacion.preferida(emptyList(), "0.8.6"))
    }

    @Test fun encuentraLaMayorAunqueGitHubDevuelvaUnaViejaPrimero() {
        val versiones = listOf("0.8.5", "0.8.9", "0.8.10", "0.8.6").map(::release)
        assertEquals("0.8.10", PoliticaActualizacion.preferida(versiones, "0.8.6")?.version)
    }

    @Test fun identificadoresInvalidosODePruebasNoDanUnaOferta() {
        val versiones = listOf("0.8.7-beta", "0.8.9+nightly", "300", "0.ocho.10", "0.8.99999999999").map(::release)
        assertNull(PoliticaActualizacion.preferida(versiones, "0.8.6"))
        assertEquals("0.8.6", PoliticaActualizacion.preferida(listOf(release("0.8.6")), "0.8.5-dev")?.version)
    }

    @Test fun laUltimaVersionDetectadaAntesDuraPeroElResultadoNegativoNo() {
        val hora = 3_600_000L
        val ultima = hora
        assertFalse(PoliticaActualizacion.toca("0.8.5", "0.8.5", ultima, ultima + hora - 1, false))
        assertTrue(PoliticaActualizacion.toca("0.8.5", "0.8.5", ultima, ultima + hora, false))
        assertFalse(PoliticaActualizacion.toca("0.8.5", "0.8.5", ultima, ultima + hora, true))
        assertTrue(PoliticaActualizacion.toca("0.8.5", "0.8.5", ultima, ultima + 24 * hora, true))
    }

    @Test fun noReutilizaUnaConsultaDeOtraVersionNiDelFuturo() {
        assertTrue(PoliticaActualizacion.toca("0.8.5", "0.8.6", 100, 100, false))
        assertTrue(PoliticaActualizacion.toca("0.8.6", "0.8.6", 200, 100, false))
        assertTrue(PoliticaActualizacion.toca(null, "0.8.6", 0, 100, false))
    }
}
