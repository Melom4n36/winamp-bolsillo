package mx.isma.winampbolsillo

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/** El EqProcessor REAL y sus buffers, con SUSTITUTOS de Media3 y de Context. No valida ExoPlayer en el teléfono. */
class EqProcessorTest {

    private fun limpiar() {
        EqSettings.load(Context()); ReplayGain.changeMode(ReplayGain.Mode.TRACK); ReplayGain.incoming = null; ProtectionStatus.reset()
    }
    @Before fun antes() = limpiar()
    @After fun despues() = limpiar()

    private fun eq(preset: String = "Plano", pre: Float = 0f, on: Boolean = true, bal: Float = 0f) {
        EqSettings.enabled = on; EqSettings.preampDb = pre; EqSettings.balance = bal
        EqSettings.PRESETS.first { it.first == preset }.second.copyInto(EqSettings.gainsDb)
        EqSettings.changed()
    }

    private fun nuevo(fs: Int = 44100, ch: Int = 2, enc: Int = C.ENCODING_PCM_16BIT) = EqProcessor().also {
        it.configure(AudioProcessor.AudioFormat(fs, ch, enc)); it.flush()
    }

    private fun entrada(x: FloatArray, enc: Int): ByteBuffer {
        val f = enc == C.ENCODING_PCM_FLOAT
        val b = ByteBuffer.allocateDirect(x.size * if (f) 4 else 2).order(ByteOrder.nativeOrder())
        for (v in x) if (f) b.putFloat(v) else b.putShort((v * 32767).toInt().coerceIn(-32768, 32767).toShort())
        b.flip(); return b
    }

    private fun EqProcessor.bytes(x: FloatArray, enc: Int = C.ENCODING_PCM_16BIT): ByteArray {
        val e = entrada(x, enc)
        val n = e.remaining()
        queueInput(e)
        val s = getOutput()
        assertEquals("sin latencia: sale lo mismo que entra", n, s.remaining())
        assertEquals(0, e.remaining())
        return ByteArray(s.remaining()).also { s.get(it) }
    }

    private fun EqProcessor.valores(x: FloatArray, enc: Int = C.ENCODING_PCM_16BIT): FloatArray {
        val b = ByteBuffer.wrap(bytes(x, enc)).order(ByteOrder.nativeOrder())
        return FloatArray(x.size) { if (enc == C.ENCODING_PCM_FLOAT) b.float else b.short / 32767f }
    }

    private fun seno(n: Int, amp: Double, ch: Int = 2, fs: Int = 44100, f: Double = 1000.0) =
        FloatArray(n * ch) { (amp * sin(2 * PI * f * (it / ch) / fs)).toFloat() }

    private fun etiquetas(db: Float, pico: Float? = null) = ReplayGain.Tags(db, pico, db - 2f, pico)

    @Test fun neutro_copia_los_bytes_tal_cual() {
        eq(on = false)
        for (enc in listOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT)) {
            val x = seno(500, 0.9).also { if (enc == C.ENCODING_PCM_FLOAT) { it[3] = 1.7f; it[4] = -3f } }
            val e = entrada(x, enc)
            val original = ByteArray(e.remaining()).also { e.duplicate().get(it) }
            assertArrayEquals(original, nuevo(enc = enc).bytes(x, enc))
        }
    }

    @Test fun formatos_tasas_canales_y_modos_salen_validos() {
        for (enc in listOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT)) for (fs in listOf(44100, 48000, 96000)) for (ch in listOf(1, 2, 6))
            for (modo in ReplayGain.Mode.values()) for (pico in listOf(null, 0.95f)) {
                ReplayGain.changeMode(modo)
                ReplayGain.incoming = etiquetas(9f, pico)
                eq("Audífonos", pre = 12f, bal = -0.4f)
                val p = nuevo(fs, ch, enc)
                val y = p.valores(seno(fs / 4, 0.9, ch, fs), enc)
                assertTrue(y.all { it.isFinite() && abs(it) <= 1f })
                assertTrue("$enc $fs $ch $modo", y.count { abs(it) >= 1f } < y.size / 100)
                assertTrue(ProtectionStatus.maxReductionDb > 0f)
            }
    }

    @Test fun replaygain_solo_tambien_queda_protegido() {
        eq(on = false)
        ReplayGain.incoming = etiquetas(12f)          // sin etiqueta de pico
        val y = nuevo().valores(seno(8000, 0.9))
        assertTrue(y.count { abs(it) >= 1f } < y.size / 100)
        assertTrue(ProtectionStatus.reductionDb > 5f)
    }

    @Test fun la_ganancia_cambia_en_la_frontera_de_cancion_no_antes() {
        eq(on = false)
        ReplayGain.incoming = etiquetas(-6f)
        val p = nuevo()
        val x = seno(400, 0.5)
        val primera = p.valores(x).maxOf { abs(it) }
        ReplayGain.incoming = etiquetas(-12f)         // se configura la siguiente mientras suena la actual
        p.configure(AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_16BIT))
        assertEquals(primera, p.valores(x).maxOf { abs(it) }, 0.001f)
        p.flush()
        assertEquals(primera / 2, p.valores(x).maxOf { abs(it) }, 0.003f)
    }

    @Test fun adelantar_cambiar_de_cancion_y_reset_limpian_la_proteccion() {
        eq("Rock", pre = 12f)
        val p = nuevo()
        p.valores(seno(8000, 0.9))
        assertTrue(ProtectionStatus.maxReductionDb > 0f && ProtectionStatus.framesOver > 0)
        p.flush()
        assertEquals(0f, ProtectionStatus.maxReductionDb, 0f); assertEquals(0L, ProtectionStatus.framesOver)
        val x = seno(2000, 0.2)
        assertArrayEquals(nuevo().bytes(x), p.bytes(x))
        p.reset()
        p.configure(AudioProcessor.AudioFormat(48000, 1, C.ENCODING_PCM_FLOAT)); p.flush()
        assertTrue(p.valores(seno(100, 0.5, 1), C.ENCODING_PCM_FLOAT).all { it.isFinite() })
    }

    @Test fun cambiar_ajustes_durante_la_reproduccion() {
        eq(on = false)
        val p = nuevo()
        val x = seno(2000, 0.5)
        p.valores(x)
        for ((preset, pre) in listOf("Rock" to 6f, "Audífonos" to 12f, "Plano" to -12f)) {
            eq(preset, pre)
            assertTrue(p.valores(x).all { abs(it) <= 1f })
        }
        EqSettings.setProtection(Context(), false)
        eq("Rock", 12f)
        p.valores(seno(8000, 0.9)); val y = p.valores(seno(8000, 0.9))
        assertTrue("apagada vuelve a recortar como antes", y.count { abs(it) >= 0.9999f } > 1000)
        assertEquals(0f, ProtectionStatus.reductionDb, 0f)
        assertTrue(ProtectionStatus.framesOver > 0)
    }

    @Test fun el_texto_de_ajustes_dice_solo_lo_que_se_midio() {
        assertTrue(ProtectionStatus.describe(true, 5).contains("no hay audio"))
        eq("Plano", pre = 12f)
        nuevo().valores(seno(8000, 0.9))
        val ahora = ProtectionStatus.updatedAt
        assertTrue(ProtectionStatus.describe(true, ahora).matches(Regex("Activa\\. Atenuación ahora: \\d+\\.\\d dB.*")))
        assertTrue(ProtectionStatus.describe(false, ahora).startsWith("Desactivada."))
        assertTrue(ProtectionStatus.describe(true, ahora + 3_000_000_000L).contains("no hay audio"))
    }

    @Test fun la_preferencia_nace_activada_se_guarda_y_no_mueve_deslizantes() {
        val c = Context()
        EqSettings.load(c)
        assertTrue(EqSettings.protect)
        eq("Rock", pre = 7f, bal = 0.3f)
        EqSettings.save(c)
        val guardado = HashMap(c.prefs.mapa)
        EqSettings.setProtection(c, false)
        assertEquals(guardado + (EqSettings.KEY_PROTECT to false), c.prefs.mapa)
        assertEquals(7f, EqSettings.preampDb, 0f); assertEquals(0.3f, EqSettings.balance, 0f); assertEquals(8f, EqSettings.gainsDb[0], 0f)
        EqSettings.save(c)
        EqSettings.protect = true
        EqSettings.load(c)
        assertTrue("se recupera lo elegido", !EqSettings.protect)
        assertEquals(7f, EqSettings.preampDb, 0f)
    }
}
