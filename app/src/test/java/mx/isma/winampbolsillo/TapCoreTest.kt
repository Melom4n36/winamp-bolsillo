package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Núcleo del grifo de audio. Reloj fijo e inyectado para deterministas. A 8000 Hz (mínimo que admite configure),
 * 1 cuadro = 125 µs. Punto clave (ADD-02 / REN-06): el analizador (sampleMono) recibe muestras SIN llamar a drain.
 */
class TapCoreTest {
    private val RATE = 8000          // configure sujeta a un mínimo de 8000
    private val UPF = 125L           // µs por cuadro a 8000 Hz
    private var t = 1_000_000_000L
    private fun core(): TapCore = TapCore().apply { clock = { t } }
    private fun rampa(n: Int) = ShortArray(n) { it.toShort() }   // data[f] = f
    private fun prep(c: TapCore, nowUs: Long) { c.setPlaying(true); c.updatePosition(nowUs) }

    @Test fun sin_datos_sampleMono_es_false() {
        assertFalse(core().sampleMono(FloatArray(50)))
    }

    @Test fun el_analizador_recibe_muestras_sin_llamar_a_drain() {
        // Regresión de ADD-02: con MilkDrop sin dibujar (nunca se llama drain), sampleMono sigue entregando audio.
        val c = core(); c.configure(RATE, 1)
        c.addChunk(0, rampa(801), 801)        // cuadros 0..800
        prep(c, 100_000)                      // reloj en 100 ms → cuadro 800
        val out = FloatArray(50)              // ventana de 50 cuadros → f=751..800
        assertTrue(c.sampleMono(out))
        // Más nueva al final: out[49] ↔ f=800, out[0] ↔ f=751.
        assertEquals(800f / 32768f, out[49], 1e-6f)
        assertEquals(751f / 32768f, out[0], 1e-6f)
    }

    @Test fun sampleMono_rellena_ceros_cuando_hay_menos_muestras() {
        val c = core(); c.configure(RATE, 1)
        c.addChunk(0, rampa(5), 5)            // solo 5 cuadros (0..4)
        prep(c, 4 * UPF)                      // reloj en el cuadro 4
        val out = FloatArray(50)
        assertTrue(c.sampleMono(out))
        for (i in 0 until 45) assertEquals("relleno al frente", 0f, out[i], 0f)
        assertEquals(4f / 32768f, out[49], 1e-6f)   // más nueva al final
        assertEquals(3f / 32768f, out[48], 1e-6f)
    }

    @Test fun el_analizador_sigue_vivo_mientras_drain_consume_y_la_memoria_queda_acotada() {
        // drain avanza el reloj y poda; con la cola conservada, sampleMono mantiene su ventana y los bloques no crecen.
        val c = core(); c.configure(RATE, 1)
        for (k in 0 until 40) c.addChunk(k * 10_000L, rampa(80), 80)   // 40 bloques de 10 ms → 0..400 ms
        c.setPlaying(true)
        val pcm = ShortArray(256)
        var now = 0L
        while (now <= 400_000) { c.updatePosition(now); c.drain(pcm); now += 10_000 }
        c.updatePosition(400_000)
        assertTrue("sampleMono sigue dando datos tras muchos drain", c.sampleMono(FloatArray(50)))
        assertTrue("memoria acotada por la cola, no se acumula", c.debugChunkCount() < 40)
    }

    @Test fun drain_entrega_una_vez_y_no_repite_lo_ya_entregado() {
        val c = core(); c.configure(RATE, 1)
        c.addChunk(0, rampa(1000), 1000)
        prep(c, 60_000)
        val pcm = ShortArray(256)
        assertTrue("primer drain entrega lo ya sonado", c.drain(pcm) > 0)
        assertEquals("segundo drain con el mismo reloj no repite", 0, c.drain(pcm))
    }

    @Test fun reset_limpia_el_estado() {
        val c = core(); c.configure(RATE, 1)
        c.addChunk(0, rampa(100), 100); prep(c, 5_000)
        assertTrue(c.sampleMono(FloatArray(20)))
        c.reset()
        assertFalse(c.sampleMono(FloatArray(20)))
        assertEquals(0, c.debugChunkCount())
    }
}
