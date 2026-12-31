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
        assertEquals(7f, EqSettings.preampDb, 0f); assertEquals(0.3f, EqSettings.balance, 0f); assertEquals(2.7f, EqSettings.gainsDb[0], 0f)   // primera banda de «Rock» de Kosmofonic (antes 3.4)
        EqSettings.save(c)
        EqSettings.protect = true
        EqSettings.load(c)
        assertTrue("se recupera lo elegido", !EqSettings.protect)
        assertEquals(7f, EqSettings.preampDb, 0f)
    }

    // ---- Diagnóstico: exceso previo, atenuación y recorte de salida son cosas distintas

    @Test fun el_diagnostico_separa_exceso_atenuacion_y_recorte() {
        eq("Plano", pre = 12f)
        val p = nuevo()
        val fuerte = seno(8000, 0.9)
        val suave = seno(2000, 0.05)

        p.valores(fuerte)                                   // exceso con protección activa
        assertTrue(ProtectionStatus.framesOver > 0 && ProtectionStatus.reductionDb > 0f)
        assertEquals(0L, ProtectionStatus.framesClipped)
        ProtectionStatus.describe(true, ProtectionStatus.updatedAt).let {
            assertTrue(it, "pasó del máximo" in it && "No se ha recortado" in it)
        }

        val antes = ProtectionStatus.framesOver
        repeat(200) { p.valores(suave) }                    // señal posterior sin exceso
        assertEquals("el acumulado no crece", antes, ProtectionStatus.framesOver)
        assertTrue(ProtectionStatus.reductionDb < 0.1f)

        EqSettings.setProtection(Context(), false)          // desactivada, sin haber recortado aún
        p.valores(suave)
        assertTrue("No se ha recortado" in ProtectionStatus.describe(false, ProtectionStatus.updatedAt))

        p.valores(fuerte); p.valores(fuerte)
        assertTrue(ProtectionStatus.framesClipped > 0)
        assertTrue("en los últimos 2 s" in ProtectionStatus.describe(false, ProtectionStatus.updatedAt))

        Thread.sleep(2100)
        p.valores(suave)                                    // sigue habiendo audio, ya sin recorte
        ProtectionStatus.describe(false, ProtectionStatus.updatedAt).let {
            assertTrue(it, "se recortó antes, no en los últimos 2 s" in it)
        }
    }

    // ---- ReplayGain al adelantar con la siguiente canción ya configurada
    // MODELO de la secuencia de llamadas leída en el código de Media3 1.11.1; NO ejecuta ExoPlayer ni DefaultAudioSink.

    /** Lo que hace TapAudioSink.configure: deja las etiquetas y la cadena configura el procesador. */
    private fun EqProcessor.configurarComoSink(tags: ReplayGain.Tags?, f: AudioProcessor.AudioFormat) {
        ReplayGain.incoming = tags; configure(f)
    }

    private val f44 = AudioProcessor.AudioFormat(44100, 2, C.ENCODING_PCM_16BIT)
    private val f48 = AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_16BIT)

    private fun referencia(tags: ReplayGain.Tags?, x: FloatArray): ByteArray {
        ReplayGain.incoming = tags
        return nuevo().bytes(x)
    }

    @Test fun adelantar_con_la_siguiente_preparada_vuelve_a_las_etiquetas_de_la_actual() {
        eq(on = false)
        val x = seno(2000, 0.4)
        val casos = listOf(
            Triple(etiquetas(-6f), etiquetas(-12f), f44),   // mismo formato
            Triple(etiquetas(-6f), etiquetas(-12f), f48),   // otro formato
            Triple(null, etiquetas(-12f), f44),             // la actual sin etiquetas
            Triple(etiquetas(-6f), null, f44),              // la siguiente sin etiquetas
            Triple(null, etiquetas(-12f), f48),
        )
        for ((a, b, formatoB) in casos) {
            val esperado = referencia(a, x)
            val p = EqProcessor()
            p.configurarComoSink(a, f44); p.flush()
            assertArrayEquals(esperado, p.bytes(x))
            p.configurarComoSink(b, formatoB)               // B preparada; A sigue
            assertArrayEquals(esperado, p.bytes(x))
            // Adelantar dentro de A: ExoPlayer apaga el renderer (flush del sink) y lo vuelve a encender,
            // y el códec nuevo vuelve a configurar A antes de su primer bloque.
            p.flush()
            p.configurarComoSink(a, f44)
            p.flush()
            assertArrayEquals(esperado, p.bytes(x))
        }
    }

    @Test fun la_correccion_depende_de_que_media3_vuelva_a_configurar_la_actual() {
        eq(on = false)
        val x = seno(2000, 0.4)
        val deB = referencia(etiquetas(-12f), x)
        val p = EqProcessor()
        p.configurarComoSink(etiquetas(-6f), f44); p.flush()
        p.configurarComoSink(etiquetas(-12f), f44)
        p.flush()                                           // sin reconfigurar A: el procesador tomaría las de B
        assertArrayEquals(deB, p.bytes(x))
    }
}
