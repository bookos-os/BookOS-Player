package com.bookos.player

import com.bookos.player.youtube.alinear
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

class AlinearVideoTest {
    private val azar = Random(1)
    private fun ruido(segundos: Int) = FloatArray(segundos * 50) { azar.nextFloat() }

    @Test
    fun `detecta la intro y la escena añadida a mitad del videoclip`() = runBlocking {
        val cancion = ruido(60)
        val video = ruido(8) + cancion.copyOfRange(0, 30 * 50) + ruido(12) + cancion.copyOfRange(30 * 50, cancion.size)
        val tramos = alinear(cancion, video)
        assertEquals(listOf(8.0, 20.0), tramos.map { it.second })
        assertEquals(0.0, tramos.first().first, 0.0)
    }
}
