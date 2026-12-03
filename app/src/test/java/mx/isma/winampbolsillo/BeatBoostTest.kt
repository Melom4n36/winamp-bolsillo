package mx.isma.winampbolsillo

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class BeatBoostTest {
    private val rate = 44100
    private val frames = 1470 // un cuadro a 30 cps

    private fun block(level: Int) = ShortArray(frames) { i -> (if (i % 2 == 0) level else -level).toShort() }
    private fun peak(a: ShortArray) = a.maxOf { abs(it.toInt()) }

    @Test fun apagadoNoTocaNada() {
        val b = BeatBoost()
        val x = block(5000); val copy = x.copyOf()
        b.process(x, frames, 1, rate)
        assertArrayEquals(copy, x)
    }

    @Test fun golpeDespuesDeCalmaSaleMasFuerte() {
        val b = BeatBoost().apply { amount = 1.2f }
        repeat(90) { b.process(block(2000), frames, 1, rate) } // 3 s de calma
        val hit = block(8000)
        b.process(hit, frames, 1, rate)
        assertTrue("el golpe debe crecer, salió ${peak(hit)}", peak(hit) > 8000)
    }

    @Test fun nivelConstanteQuedaIgual() {
        val b = BeatBoost().apply { amount = 1.2f }
        var x = block(4000)
        repeat(300) { x = block(4000); b.process(x, frames, 1, rate) }
        assertEquals(4000.0, peak(x).toDouble(), 120.0)
    }

    @Test fun nuncaSeDesborda() {
        val b = BeatBoost().apply { amount = 1.2f }
        repeat(90) { b.process(block(300), frames, 1, rate) }
        val x = block(32000)
        b.process(x, frames, 1, rate)
        assertTrue(x.all { it in -32768..32767 })
    }
}
