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

    // ---- Estéreo y modo en vivo ----

    @Test fun estereo_drain_conserva_entrelazado_y_sampleMono_promedia_canales() {
        val c = core(); c.configure(RATE, 2)
        // L(f)=f, R(f)=f+2 (canales distintos para comprobar el promedio y el entrelazado)
        val data = ShortArray(801 * 2) { idx -> if (idx % 2 == 0) (idx / 2).toShort() else (idx / 2 + 2).toShort() }
        c.addChunk(0, data, 801)
        prep(c, 100_000)                       // reloj en el cuadro 800
        val outP = ShortArray(2048)
        val frames = c.drain(outP)
        assertTrue(frames > 0)
        assertEquals("L del último cuadro emitido", 800.toShort(), outP[(frames - 1) * 2])
        assertEquals("R del último cuadro emitido", 802.toShort(), outP[(frames - 1) * 2 + 1])
        val mono = FloatArray(50)
        assertTrue(c.sampleMono(mono))
        assertEquals("promedio (L+R)/2 del cuadro 800 = 801", 801f / 32768f, mono[49], 1e-6f)
    }

    @Test fun modo_en_vivo_fija_el_reloj_y_entrega_audio_sin_setPlaying() {
        val c = core(); c.configure(RATE, 1)
        val nowUs = 500_000L
        val pts = nowUs - 99 * UPF               // 100 cuadros que terminan en nowUs
        c.addChunkLive(pts, rampa(100), 100, nowUs)   // fija el reloj a tiempo real y playing=true
        val out = FloatArray(50)
        assertTrue(c.sampleMono(out))
        assertEquals(99f / 32768f, out[49], 1e-6f)    // cuadro más nuevo
        assertTrue("drain entrega sin llamar setPlaying", c.drain(ShortArray(256)) > 0)
    }

    // ---- drain idéntico al comportamiento anterior (pausa y salto) ----
    // DrainReference replica el drain ORIGINAL (poda inmediata end<=now, sin cola ni fast-skip). La salida de drain
    // no debió cambiar con la corrección (solo cambió lo que se conserva para el analizador); esto lo comprueba.

    private fun feedAmbos(a: TapCore, b: DrainReference, pts: Long, data: ShortArray, frames: Int) {
        a.addChunk(pts, data.copyOf(), frames); b.addChunk(pts, data.copyOf(), frames)
    }
    private fun assertDrainIgual(a: TapCore, b: DrainReference, ch: Int, msg: String) {
        val oa = ShortArray(2048); val ob = ShortArray(2048)
        val ca = a.drain(oa); val cb = b.drain(ob)
        assertEquals("$msg: conteo", cb, ca)
        for (i in 0 until ca * ch) assertEquals("$msg: muestra $i", ob[i], oa[i])
    }

    @Test fun drain_coincide_con_el_comportamiento_anterior_en_pausa() {
        val a = core(); val b = DrainReference().apply { clock = { t } }
        a.configure(RATE, 1); b.configure(RATE, 1)
        for (k in 0 until 20) feedAmbos(a, b, k * 10_000L, rampa(80), 80)   // 0..200 ms
        a.setPlaying(true); b.setPlaying(true)
        a.updatePosition(60_000); b.updatePosition(60_000)
        assertDrainIgual(a, b, 1, "antes de pausa")
        a.setPlaying(false); b.setPlaying(false)                            // pausa: reloj congelado
        assertDrainIgual(a, b, 1, "en pausa (nada nuevo)")
        a.setPlaying(true); b.setPlaying(true)                              // reanuda sin salto
        a.updatePosition(60_000); b.updatePosition(60_000)
        assertDrainIgual(a, b, 1, "al reanudar")
        a.updatePosition(120_000); b.updatePosition(120_000)
        assertDrainIgual(a, b, 1, "tras avanzar")
    }

    @Test fun drain_coincide_con_el_comportamiento_anterior_en_salto() {
        val a = core(); val b = DrainReference().apply { clock = { t } }
        a.configure(RATE, 1); b.configure(RATE, 1)
        for (k in 0 until 20) feedAmbos(a, b, k * 10_000L, rampa(80), 80)
        a.setPlaying(true); b.setPlaying(true)
        a.updatePosition(80_000); b.updatePosition(80_000)
        assertDrainIgual(a, b, 1, "antes del salto")
        a.reset(); b.reset()                                               // salto: flush → reset
        assertDrainIgual(a, b, 1, "justo tras el salto (vacío)")
        // Audio nuevo tras el salto, en otra posición de la canción:
        for (k in 0 until 10) feedAmbos(a, b, 300_000L + k * 10_000L, rampa(80), 80)
        a.setPlaying(true); b.setPlaying(true)
        a.updatePosition(340_000); b.updatePosition(340_000)
        assertDrainIgual(a, b, 1, "tras el salto, audio nuevo")
    }
}

/** Réplica del drain ORIGINAL (poda inmediata, sin cola ni fast-skip) para comparar la salida con la corrección. */
private class DrainReference {
    private class Chunk(val ptsUs: Long, val data: ShortArray, val frames: Int)
    private val chunks = ArrayDeque<Chunk>()
    private var tmpBuf = ShortArray(8192)
    private var sampleRate = 44100
    private var channels = 2
    private var lastPosUs = Long.MIN_VALUE
    private var lastPosNanos = 0L
    private var playing = false
    private var emittedUntilUs = Long.MIN_VALUE
    var clock: () -> Long = { System.nanoTime() }

    fun configure(rate: Int, ch: Int) { sampleRate = rate.coerceAtLeast(8000); channels = if (ch >= 2) 2 else 1; clear() }
    fun reset() = clear()
    private fun clear() { chunks.clear(); lastPosUs = Long.MIN_VALUE; emittedUntilUs = Long.MIN_VALUE }
    fun setPlaying(p: Boolean) {
        if (p != playing && lastPosUs != Long.MIN_VALUE) { lastPosUs = cur(); lastPosNanos = clock() }
        playing = p
    }
    fun updatePosition(pos: Long) { lastPosUs = pos; lastPosNanos = clock() }
    private fun cur(): Long {
        if (lastPosUs == Long.MIN_VALUE) return Long.MIN_VALUE
        if (!playing) return lastPosUs
        val dt = (clock() - lastPosNanos) / 1000
        return lastPosUs + dt.coerceIn(0, 250_000)
    }
    fun addChunk(pts: Long, data: ShortArray, frames: Int) {
        if (frames == 0) return
        chunks.addLast(Chunk(pts, data, frames)); while (chunks.size > 400) chunks.removeFirst()
    }
    fun drain(out: ShortArray): Int {
        val now = cur()
        if (now == Long.MIN_VALUE || chunks.isEmpty()) return 0
        val ch = channels; val maxFrames = out.size / ch; if (maxFrames == 0) return 0
        val upf = 1_000_000.0 / sampleRate
        val from = maxOf(emittedUntilUs, now - 80_000)
        var count = 0
        if (tmpBuf.size < maxFrames * ch) tmpBuf = ShortArray(maxFrames * ch)
        val tmp = tmpBuf
        for (chunk in chunks) {
            if (chunk.ptsUs > now) break
            for (f in 0 until chunk.frames) {
                val tt = chunk.ptsUs + (f * upf).toLong()
                if (tt > now) break
                if (tt <= from) continue
                if (count == maxFrames) { System.arraycopy(tmp, ch, tmp, 0, (maxFrames - 1) * ch); count-- }
                for (c in 0 until ch) tmp[count * ch + c] = chunk.data[f * ch + c]
                count++
            }
        }
        while (chunks.isNotEmpty()) {
            val c = chunks.first()
            if (c.ptsUs + (c.frames * upf).toLong() <= now) chunks.removeFirst() else break
        }
        emittedUntilUs = now
        System.arraycopy(tmp, 0, out, 0, count * ch)
        return count
    }
}
