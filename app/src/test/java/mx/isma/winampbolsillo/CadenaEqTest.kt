package mx.isma.winampbolsillo

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/** El cálculo del ecualizador y su protección. No ejecuta Media3 ni nada de Android. */
class CadenaEqTest {

    private val plano = FloatArray(10)
    private fun preset(n: String) = EqSettings.PRESETS.first { it.first == n }.second
    private fun banda(i: Int, db: Float) = FloatArray(10).also { it[i] = db }

    private class Ajuste(val g: FloatArray, val pre: Float = 0f, val eq: Boolean = true, val bal: Float = 0f, val rg: Float = 1f, val prot: Boolean = true)
    private fun CadenaEq.poner(a: Ajuste) = ajustar(a.eq, a.pre, a.g, a.bal, a.rg, a.prot)

    private fun cadena(a: Ajuste, fs: Int = 44100, ch: Int = 2) = CadenaEq().also { it.configurar(fs, ch); it.poner(a) }

    /** [x] intercalado; devuelve la salida intercalada. */
    private fun CadenaEq.pasar(x: FloatArray, flotante: Boolean = true, bloque: Int = 1024, canales: Int = 2): FloatArray {
        val bytes = if (flotante) 4 else 2
        val y = FloatArray(x.size)
        var i = 0
        while (i < x.size) {
            val n = minOf(bloque * canales, x.size - i)
            val e = ByteBuffer.allocateDirect(n * bytes).order(ByteOrder.nativeOrder())
            for (k in 0 until n) if (flotante) e.putFloat(x[i + k]) else e.putShort((x[i + k] * 32767).toInt().toShort())
            e.flip()
            val s = ByteBuffer.allocateDirect(n * bytes).order(ByteOrder.nativeOrder())
            procesar(e, s, flotante)
            s.flip()
            for (k in 0 until n) y[i + k] = if (flotante) s.float else s.short / 32767f
            i += n
        }
        return y
    }

    private fun seno(f: Double, amp: Double, fs: Int = 44100, ch: Int = 2, segundos: Double = 1.0) =
        FloatArray((fs * segundos).toInt() * ch) { (amp * sin(2 * PI * f * (it / ch) / fs)).toFloat() }

    private fun mezcla(amp: Double, fs: Int = 44100, ch: Int = 2): FloatArray {
        val fr = doubleArrayOf(60.0, 170.0, 1000.0, 6000.0, 12000.0)
        val y = FloatArray(fs * ch) { i -> fr.indices.sumOf { k -> sin(2 * PI * fr[k] * (i / ch) / fs + k * k + (i % ch)) }.toFloat() }
        val m = y.maxOf { abs(it) }
        return FloatArray(y.size) { (y[it] / m * amp).toFloat() }
    }

    /** El procesador anterior (7c4d10b) en PCM flotante, para comparar: mismas fórmulas y recorte duro al final. */
    private fun anterior(x: FloatArray, a: Ajuste, fs: Int = 44100, ch: Int = 2): FloatArray {
        val pre = (if (a.eq) 10f.pow(a.pre / 20f) else 1f) * a.rg
        val gl = if (a.bal > 0) 1f - a.bal else 1f
        val gr = if (a.bal < 0) 1f + a.bal else 1f
        val coef = Array(10) { i ->
            val g = if (a.eq) a.g[i] else 0f
            val f = EqSettings.FREQS[i]
            if (!(abs(g) > 0.05f && f < fs * 0.45f)) null else {
                val amp = 10.0.pow(g / 40.0); val w0 = 2 * PI * f / fs; val al = sin(w0) / (2 * 1.41); val cw = cos(w0); val a0 = 1 + al / amp
                floatArrayOf(((1 + al * amp) / a0).toFloat(), (-2 * cw / a0).toFloat(), ((1 - al * amp) / a0).toFloat(), (-2 * cw / a0).toFloat(), ((1 - al / amp) / a0).toFloat())
            }
        }
        val st = Array(ch) { Array(10) { FloatArray(4) } }
        return FloatArray(x.size) { n ->
            val c = n % ch
            var v = x[n] * pre
            for (i in 0 until 10) {
                val k = coef[i] ?: continue
                val s = st[c][i]
                val y = k[0] * v + k[1] * s[0] + k[2] * s[1] - k[3] * s[2] - k[4] * s[3]
                s[1] = s[0]; s[0] = v; s[3] = s[2]; s[2] = y
                v = y
            }
            if (ch >= 2) v *= if (c == 0) gl else if (c == 1) gr else 1f
            v.coerceIn(-1f, 1f)
        }
    }

    /** Lo que no es la fundamental en el último cuarto, respecto al total (canal 0). */
    private fun thd(y: FloatArray, f: Double, fs: Int = 44100, ch: Int = 2): Double {
        val n = y.size / ch; val desde = n - fs / 4; val m = n - desde
        var a = 0.0; var b = 0.0
        for (i in desde until n) { a += y[i * ch] * sin(2 * PI * f * i / fs); b += y[i * ch] * cos(2 * PI * f * i / fs) }
        a *= 2.0 / m; b *= 2.0 / m
        var r = 0.0; var t = 0.0
        for (i in desde until n) { val e = y[i * ch] - a * sin(2 * PI * f * i / fs) - b * cos(2 * PI * f * i / fs); r += e * e; t += y[i * ch].toDouble().pow(2) }
        return sqrt(r / t)
    }

    // ------------------------------------------------------------ cuando no hace falta, no cambia nada

    @Test fun sin_exceso_la_salida_es_identica_a_la_anterior() {
        for (fs in listOf(44100, 48000, 96000)) for (ch in listOf(1, 2)) for ((nombre, g) in EqSettings.PRESETS) {
            val a = Ajuste(g, pre = -3f, bal = 0.25f)
            val x = mezcla(0.05, fs, ch)
            assertArrayEquals("$nombre $fs/$ch", anterior(x, a, fs, ch), cadena(a, fs, ch).pasar(x, canales = ch), 0f)
        }
    }

    @Test fun con_la_proteccion_apagada_es_identica_aunque_recorte() {
        for ((nombre, g) in EqSettings.PRESETS) {
            val a = Ajuste(g, pre = 12f, prot = false)
            val x = mezcla(0.9)
            assertArrayEquals(nombre, anterior(x, a), cadena(a).pasar(x), 0f)
        }
    }

    @Test fun en_16_bits_tambien_es_identica_apagada_o_sin_exceso() {
        for ((nombre, g) in EqSettings.PRESETS) for ((amp, prot) in listOf(0.9 to false, 0.05 to true)) {
            val a = Ajuste(g, pre = if (prot) -3f else 12f, prot = prot)
            val x = mezcla(amp)
            val leido = FloatArray(x.size) { (x[it] * 32767).toInt() / 32768f }   // así lo lee el procesador
            val antes = anterior(leido, a).let { y -> FloatArray(y.size) { (y[it] * 32767f).toInt() / 32767f } }
            assertArrayEquals(nombre, antes, cadena(a).pasar(x, flotante = false), 0f)
        }
    }

    // ------------------------------------------------------------ protección

    @Test fun un_tono_reforzado_sale_mas_bajo_en_vez_de_recortado() {
        for (fs in listOf(44100, 48000, 96000)) for ((f, i) in listOf(60.0 to 0, 1000.0 to 4, 12000.0 to 7)) {
            val a = Ajuste(banda(i, 12f))
            val x = seno(f, 0.9, fs)
            val y = cadena(a, fs).pasar(x)
            assertTrue("antes distorsionaba $f", thd(anterior(x, a, fs), f, fs) > 0.05 || f > fs / 5)
            assertTrue("ahora $f a $fs: ${thd(y, f, fs)}", thd(y, f, fs) < 0.001)
            val pico = y.takeLast(fs / 2).maxOf { abs(it) }
            assertTrue("no se baja de más: $pico", pico > 0.98f)
        }
    }

    @Test fun en_cualquier_preset_casi_ninguna_muestra_queda_en_el_tope() {
        for ((nombre, g) in EqSettings.PRESETS) for (rg in listOf(1f, 3f)) {
            val a = Ajuste(g, pre = 12f, rg = rg)
            val c = cadena(a)
            val y = c.pasar(mezcla(0.9))
            assertTrue(nombre, y.all { it.isFinite() && abs(it) <= 1f })
            assertTrue("$nombre: ${y.count { abs(it) >= 1f }}", y.count { abs(it) >= 1f } < y.size / 200)
            assertTrue(c.gananciaMinima < 1f && c.cuadrosSobreTope > 0)
        }
    }

    @Test fun tras_un_golpe_la_ganancia_regresa_poco_a_poco() {
        val c = cadena(Ajuste(plano, pre = 6f))
        c.pasar(seno(1000.0, 0.9, segundos = 0.1))
        val baja = c.gananciaProteccion
        assertTrue(baja < 0.6f)
        c.pasar(seno(1000.0, 0.05, segundos = 0.04))
        assertEquals("sostiene 50 ms", baja, c.gananciaProteccion, 0.001f)
        c.pasar(seno(1000.0, 0.05, segundos = 1.0))
        assertTrue(c.gananciaProteccion > baja + 0.2f && c.gananciaProteccion < 1f)
        assertTrue("mientras regresa no se copia directo", !c.neutra)
        c.pasar(seno(1000.0, 0.05, segundos = 9.0))
        assertEquals(1f, c.gananciaProteccion, 0f)
    }

    // ------------------------------------------------------------ estabilidad

    @Test fun el_tamano_de_bloque_no_cambia_el_resultado_tampoco_con_rampas() {
        val x = mezcla(0.8)
        fun correr(bloques: Int): FloatArray {
            val c = cadena(Ajuste(plano))
            val a = c.pasar(x, bloque = bloques)
            c.poner(Ajuste(preset("Rock"), pre = 6f))
            return a + c.pasar(x, bloque = bloques)
        }
        val ref = correr(4096)
        for (b in listOf(1, 7, 31, 32, 33, 1000)) assertArrayEquals("bloque $b", ref, correr(b), 0f)
    }

    @Test fun los_canales_no_se_mezclan_y_comparten_la_ganancia() {
        val x = seno(1000.0, 0.9)
        for (i in 1 until x.size step 2) x[i] = 0f
        val y = cadena(Ajuste(banda(4, 12f))).pasar(x)
        assertTrue((1 until y.size step 2).all { y[it] == 0f })
        val z = seno(1000.0, 0.9)
        for (i in 1 until z.size step 2) z[i] *= 0.1f
        val w = cadena(Ajuste(banda(4, 12f))).pasar(z)
        val n = w.size - 2000
        for (i in n until w.size step 2) assertEquals("la imagen estéreo se conserva", w[i] * 0.1f, w[i + 1], 0.0005f)
    }

    @Test fun nan_e_infinitos_no_envenenan_los_filtros() {
        val c = cadena(Ajuste(preset("Rock")))
        val x = seno(100.0, 0.2, segundos = 0.2)
        x[100] = Float.NaN; x[101] = Float.POSITIVE_INFINITY; x[102] = Float.NEGATIVE_INFINITY; x[103] = 1e30f
        val y = c.pasar(x)
        assertTrue(y.all { it.isFinite() && abs(it) <= 1f })
        assertTrue(c.pasar(seno(100.0, 0.2, segundos = 0.5)).takeLast(2000).any { abs(it) > 0.01f })
    }

    @Test fun ajustes_fuera_de_rango_se_acotan_sin_modificarlos() {
        val g = FloatArray(10) { 100f }.also { it[0] = Float.NaN }
        val c = cadena(Ajuste(g, pre = Float.NaN, bal = Float.NaN, rg = Float.POSITIVE_INFINITY))
        val y = c.pasar(mezcla(0.5))
        assertTrue(y.all { it.isFinite() && abs(it) <= 1f })
        assertTrue(y.any { abs(it) > 0.1f })
        assertTrue(g[0].isNaN() && g[1] == 100f)
    }

    @Test fun reiniciar_deja_la_cadena_como_nueva() {
        val a = Ajuste(preset("Audífonos"), pre = 6f)
        val c = cadena(a)
        c.pasar(mezcla(0.9))
        c.reiniciar(); c.poner(a)
        assertEquals(1f, c.gananciaProteccion, 0f); assertEquals(0L, c.cuadrosSobreTope)
        val x = mezcla(0.4)
        assertArrayEquals(cadena(a).pasar(x), c.pasar(x), 0f)
    }

    // ------------------------------------------------------------ transiciones

    private fun salto(y: FloatArray) = (2 until y.size step 2).maxOf { abs(y[it] - y[it - 2]) }

    @Test fun encender_apagar_y_cambiar_preset_no_da_saltos() {
        val x = seno(100.0, 0.1, segundos = 0.3)
        val fuerte = Ajuste(preset("Bajos completos"), pre = 6f)
        val c = cadena(Ajuste(plano, eq = false))
        var y = c.pasar(x)
        val estable = cadena(fuerte).pasar(x).let { salto(it.copyOfRange(it.size / 2, it.size)) }
        for (a in listOf(fuerte, Ajuste(preset("Rock"), pre = -6f), Ajuste(plano, eq = false), fuerte, Ajuste(fuerte.g, pre = 6f, bal = 0.8f))) {
            c.poner(a); y = y + c.pasar(x)
        }
        assertTrue("salto ${salto(y)} frente a ${estable} estable", salto(y) < estable * 1.5f)
    }

    @Test fun apagar_la_proteccion_no_cambia_el_nivel_de_golpe() {
        val c = cadena(Ajuste(plano, pre = 12f))
        c.pasar(seno(1000.0, 0.9, segundos = 0.2))
        val antes = c.gananciaProteccion
        c.poner(Ajuste(plano, pre = 12f, prot = false))
        c.pasar(seno(1000.0, 0.9, segundos = 0.005))
        assertTrue(c.gananciaProteccion > antes && c.gananciaProteccion < 0.6f)
        c.pasar(seno(1000.0, 0.9, segundos = 0.05))
        assertEquals(1f, c.gananciaProteccion, 0f)
    }

    @Test fun volver_a_neutro_termina_en_copia_directa() {
        val c = cadena(Ajuste(preset("Rock"), pre = 6f))
        c.pasar(mezcla(0.9))
        c.poner(Ajuste(plano, eq = false))
        assertTrue(!c.neutra)
        c.pasar(seno(1000.0, 0.05, segundos = 10.0))
        assertTrue(c.neutra)
    }

    // ------------------------------------------------------------ diagnóstico

    @Test fun el_recorte_de_salida_se_cuenta_aparte_del_exceso_previo() {
        val fuerte = seno(1000.0, 0.9, segundos = 0.2)
        val c = cadena(Ajuste(plano, pre = 12f))
        c.pasar(fuerte)
        assertTrue(c.cuadrosSobreTope > 0)
        assertEquals("protegida no corta", 0L, c.cuadrosRecortados)

        val d = cadena(Ajuste(plano, pre = 12f, prot = false))
        d.pasar(fuerte)
        assertTrue(d.cuadrosRecortados > 0)
        val hasta = d.cuadrosRecortados
        d.pasar(seno(1000.0, 0.05, segundos = 0.2))
        assertEquals("sin exceso no crece", hasta, d.cuadrosRecortados)
        d.reiniciar()
        assertEquals(0L, d.cuadrosRecortados)
    }

    @Test fun el_texto_no_presenta_lo_acumulado_como_actual() {
        ProtectionStatus.reset()
        ProtectionStatus.updatedAt = 10_000_000_000L
        ProtectionStatus.framesOver = 5; ProtectionStatus.framesClipped = 5; ProtectionStatus.clippedAt = 1_000_000_000L
        val viejo = ProtectionStatus.describe(false, 10_000_000_000L)
        assertTrue(viejo, "se recortó antes" in viejo && "en los últimos 2 s." !in viejo.substringBefore("antes"))
        ProtectionStatus.clippedAt = 9_500_000_000L
        assertTrue("La salida se recortó en los últimos 2 s." in ProtectionStatus.describe(false, 10_000_000_000L))
        ProtectionStatus.framesClipped = 0
        assertTrue("No se ha recortado" in ProtectionStatus.describe(false, 10_000_000_000L))
        ProtectionStatus.reset()
    }
}
