package com.bookos.player

import com.bookos.player.actualizacion.Actualizador
import com.bookos.player.datos.Cancion
import com.bookos.player.datos.Letra
import com.bookos.player.datos.Letras
import com.bookos.player.datos.Lrclib
import com.bookos.player.datos.M3u
import com.bookos.player.actualizacion.BloqueNotas
import com.bookos.player.actualizacion.NotasVersion
import com.bookos.player.datos.Texto
import com.bookos.player.reproduccion.EtiquetasAudio
import com.bookos.player.vinculo.Vinculo
import com.bookos.player.vinculo.leerQr
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicaTest {
    private fun cancion(titulo: String, artista: String, ms: Long, ruta: String = "/m/$titulo-$ms.flac") =
        Cancion(0, ruta, titulo, artista, "", "", 0, ms, 0, 0, 0, "")

    @Test
    fun lrc_ordena_versos_y_aplica_desfase() {
        val letra = Letras.analizar("[offset:+500]\n[00:05.00]Segundo\n[00:01.50]Primero\n") as Letra.Sincronizada
        val conTexto = letra.versos.filterNot { it.pausa }
        assertEquals(listOf("Primero", "Segundo"), conTexto.map { it.texto })
        assertEquals(1000L, conTexto[0].inicioMs)
        assertEquals(4500L, conTexto[1].inicioMs)
    }

    @Test
    fun lrc_repite_verso_con_varias_marcas_y_quita_marcas_de_palabra() {
        val letra = Letras.analizar("[00:01.00][00:10.00]<00:01.00>Hola <00:01.50>mundo") as Letra.Sincronizada
        val versos = letra.versos.filterNot { it.pausa }
        assertEquals(2, versos.size)
        assertTrue(versos.all { it.texto == "Hola mundo" })
    }

    @Test
    fun lrc_marca_pausa_en_intro_larga() {
        val letra = Letras.analizar("[00:12.00]Empieza tarde") as Letra.Sincronizada
        assertTrue(letra.versos.first().pausa)
        assertEquals(12_000L, letra.versos.first().finMs)
    }

    @Test
    fun texto_sin_marcas_es_letra_plana_sin_cabeceras() {
        val letra = Letras.analizar("[ar:Alguien]\nLínea uno\n\nLínea dos") as Letra.Plana
        assertEquals(listOf("Línea uno", "Línea dos"), letra.lineas)
    }

    @Test
    fun verso_activo_por_busqueda_binaria() {
        val versos = (Letras.analizar("[00:00.00]a\n[00:02.00]b\n[00:04.00]c") as Letra.Sincronizada).versos
        assertEquals(0, Letras.versoActivo(versos, 1999))
        assertEquals(1, Letras.versoActivo(versos, 2000))
        assertEquals(2, Letras.versoActivo(versos, 99_000))
    }

    @Test
    fun lrclib_limpia_adornos_y_artista_del_titulo() {
        assertEquals("Canción", Lrclib.limpiarTitulo("Artista - Canción (Official Video)", listOf("Artista")))
        assertEquals("Tema", Lrclib.limpiarTitulo("Tema [SFM] | (The Coffin of Andy)", listOf("Otro")))
    }

    @Test
    fun duplicados_agrupan_por_titulo_artista_y_duracion() {
        val grupos = Texto.gruposDuplicados(listOf(
            cancion("Canción (Official Video)", "Ana feat. Luis", 180_000, "/a/1.opus"),
            cancion("cancion", "Ana", 182_000, "/a/2.flac"),
            cancion("Canción", "Ana", 240_000, "/a/3.flac"), // otra versión: más de 3 s
            cancion("Otra", "Ana", 180_000, "/a/4.flac"),
        ))
        assertEquals(1, grupos.size)
        assertEquals(setOf("/a/1.opus", "/a/2.flac"), grupos[0].map { it.ruta }.toSet())
    }

    @Test
    fun plegar_quita_tildes_y_mayusculas() {
        assertEquals("cancion", Texto.plegar("Canción"))
    }

    @Test
    fun versiones_se_comparan_por_numeros() {
        assertTrue(Actualizador.esMasNueva("0.8.10", "0.8.9"))
        assertTrue(Actualizador.esMasNueva("1.0", "0.9.9"))
        assertFalse(Actualizador.esMasNueva("0.8.0", "0.8.0"))
        assertFalse(Actualizador.esMasNueva("0.8.0-beta", "0.8.0"))
    }

    @Test
    fun uslt_utf8_salta_idioma_y_descriptor() {
        val datos = byteArrayOf(3) + "spa".toByteArray() + "desc".toByteArray() + byteArrayOf(0) + "[00:01.00]Hola".toByteArray()
        assertEquals("[00:01.00]Hola", EtiquetasAudio.usltId3(datos))
    }

    @Test
    fun uslt_utf16_con_descriptor_vacio() {
        val texto = "Letra".toByteArray(Charsets.UTF_16)
        val datos = byteArrayOf(1) + "eng".toByteArray() + byteArrayOf(-1, -2, 0, 0) + texto
        assertEquals("Letra", EtiquetasAudio.usltId3(datos))
        assertNull(EtiquetasAudio.usltId3(byteArrayOf(3, 1)))
    }

    @Test
    fun codigo_de_vinculo_tecleado_se_normaliza_como_en_escritorio() {
        assertEquals("0123456789ABCDEF", Vinculo.normalizar("o123-4567-89ab-cdef"))
        assertEquals("0123456789ABCDEF", Vinculo.normalizar("0L23 4567 89AB CDEF"))
        assertNull(Vinculo.normalizar("0123"))
        assertNull(Vinculo.normalizar("0123456789ABCDEU"))
    }

    @Test
    fun clave_de_vinculo_coincide_con_la_de_escritorio() {
        // Vector calculado aparte en Python con la misma derivación que vinculo.rs.
        val hex = { b: ByteArray -> b.joinToString("") { "%02x".format(it) } }
        assertEquals("00443214c74254b635cf", hex(Vinculo.bytesDe("0123456789ABCDEF")))
        assertEquals(
            "3fc266953dbfe737a6ed96e71a1611a5b51d1cf38349b5bc3f98ed7c885bd746",
            hex(Vinculo.clave("0123456789ABCDEF").encoded),
        )
    }

    @Test
    fun qr_del_escritorio_se_lee_de_un_fotograma_con_relleno_de_fila() {
        // Mismo enlace que pinta el escritorio, en un fotograma de 640×480 como
        // el que da CameraX para análisis, con filas de 704 bytes (relleno) y
        // el QR pequeño y descentrado, en gris sobre gris como en una pantalla.
        val enlace = "bookosplayer://vincular?c=GA38MYRR8HRRTQXV&p=47833&n=book5-pro&h=192.168.18.24"
        val matriz = QRCodeWriter().encode(enlace, BarcodeFormat.QR_CODE, 0, 0)
        val (ancho, alto, paso, modulo) = listOf(640, 480, 704, 4)
        val fotograma = ByteArray(paso * alto) { 190.toByte() }
        for (y in 0 until matriz.height * modulo) for (x in 0 until matriz.width * modulo) {
            if (matriz[x / modulo, y / modulo]) fotograma[(60 + y) * paso + 300 + x] = 40
        }
        assertEquals(enlace, leerQr(fotograma, paso, ancho, alto))
        assertNull(leerQr(ByteArray(paso * alto) { 190.toByte() }, paso, ancho, alto))
    }

    private fun pista(ruta: String, titulo: String, artista: String) =
        Cancion(0, ruta, titulo, artista, "", "", 0, 200_000, 0, 0, 0, "")

    @Test
    fun m3u_del_ordenador_encuentra_por_nombre_por_base_y_por_etiqueta() {
        val biblioteca = listOf(
            pista("/storage/emulated/0/Music/BookOS Player/abcdefghijk.ogg", "Uno", "Ana"),
            pista("/storage/emulated/0/Music/Disco/02 Dos.flac", "Dos", "Beto"),
            pista("/storage/emulated/0/Music/Otra/tres.mp3", "Tres", "Cris"),
        )
        val texto = """
            #EXTM3U
            #EXTINF:200,Ana - Uno
            /home/eve/.local/share/bookos-player/youtube/abcdefghijk.opus
            #EXTINF:200,Beto - Dos
            C:\Users\eve\Music\Disco\02 Dos.flac
            #EXTINF:200,Cris - Tres
            /no/existe/tres-renombrada.mp3
            #EXTINF:200,Nadie - Nada
            /no/existe/nada.mp3
        """.trimIndent()
        val r = M3u.importar(texto, biblioteca)
        assertEquals(listOf("Uno", "Dos", "Tres"), r.canciones.map { it.titulo })
        assertEquals(1, r.sinEncontrar)
    }

    @Test
    fun m3u_exportada_se_vuelve_a_importar_igual() {
        val biblioteca = listOf(pista("/a/b/uno.mp3", "Uno", "Ana"), pista("/a/c/dos.mp3", "Dos", ""))
        val r = M3u.importar(M3u.exportar(biblioteca.reversed()), biblioteca)
        assertEquals(listOf("Dos", "Uno"), r.canciones.map { it.titulo })
        assertEquals(0, r.sinEncontrar)
    }

    @Test
    fun notas_en_markdown_se_separan_en_bloques() {
        val b = NotasVersion.bloques("## Novedades\n- Uno\n- Dos\n\nTexto que\nsigue\n---\n> cita\n1. Primero")
        assertEquals(
            listOf(
                BloqueNotas.Titulo("Novedades"), BloqueNotas.Vineta("Uno", null), BloqueNotas.Vineta("Dos", null),
                BloqueNotas.Parrafo("Texto que sigue"), BloqueNotas.Separador, BloqueNotas.Cita("cita"), BloqueNotas.Vineta("Primero", 1),
            ),
            b,
        )
    }

    @Test
    fun notas_antiguas_sin_marcas_se_leen_como_lista() {
        assertEquals(
            listOf(BloqueNotas.Vineta("Una cosa", null), BloqueNotas.Vineta("Otra", null)),
            NotasVersion.bloques("Una cosa\n\n  Otra  \n"),
        )
    }
}
