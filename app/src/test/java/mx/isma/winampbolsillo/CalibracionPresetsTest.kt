package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/**
 * Respuesta tonal de los presets de fábrica, medida pasando señales de BAJO nivel por [CadenaEq] (la protección no
 * llega a actuar, así que no tapa la curva). No ejecuta Media3 ni mide lo que sale del teléfono.
 * El límite de ±6 dB es una decisión de diseño de Kosmofonic, no una norma de buen sonido.
 */
class CalibracionPresetsTest {

    private val limite = 6.0
    private val rejilla = DoubleArray(601) { 20.0 * 1000.0.pow(it / 600.0) }

    private fun cadena(g: FloatArray, fs: Int) = CadenaEq().also { it.configurar(fs, 1); it.ajustar(true, 0f, g, 0f, 1f, true) }

    private fun CadenaEq.pasar(x: FloatArray, flotante: Boolean = true, bloque: Int = 1024): FloatArray {
        val b = if (flotante) 4 else 2
        val y = FloatArray(x.size)
        var i = 0
        while (i < x.size) {
            val n = minOf(bloque, x.size - i)
            val e = ByteBuffer.allocateDirect(n * b).order(ByteOrder.nativeOrder())
            for (k in 0 until n) if (flotante) e.putFloat(x[i + k]) else e.putShort((x[i + k] * 32767).roundToInt().toShort())
            e.flip()
            val s = ByteBuffer.allocateDirect(n * b).order(ByteOrder.nativeOrder())
            procesar(e, s, flotante)
            s.flip()
            for (k in 0 until n) y[i + k] = if (flotante) s.float else s.short / 32767f
            i += n
        }
        return y
    }

    /** Respuesta al impulso de la cadena real, en dB sobre [rejilla]. */
    private fun respuesta(g: FloatArray, fs: Int): DoubleArray {
        val c = cadena(g, fs)
        val x = FloatArray(16384).also { it[0] = 0.01f }
        val h = c.pasar(x)
        assertEquals("la protección no debe intervenir al medir", 1f, c.gananciaMinima, 0f)
        return DoubleArray(rejilla.size) { k ->
            val w = 2 * PI * rejilla[k] / fs
            var re = 0.0; var im = 0.0
            for (n in h.indices) { re += h[n] * cos(w * n); im -= h[n] * sin(w * n) }
            20 * log10(hypot(re, im) / 0.01f)
        }
    }

    private fun preset(n: String) = EqSettings.PRESETS.first { it.first == n }.second

    @Test fun todos_los_presets_quedan_entre_menos_6_y_mas_6_dB() {
        val fuera = ArrayList<String>()
        for (fs in listOf(44100, 48000)) for ((nombre, g) in EqSettings.PRESETS) {
            val r = respuesta(g, fs)
            val alto = r.max(); val bajo = r.min()
            println("CURVA %d %-18s max %6.2f en %5.0f Hz   min %6.2f en %5.0f Hz".format(
                fs, nombre, alto, rejilla[r.indexOfFirst { it == alto }], bajo, rejilla[r.indexOfFirst { it == bajo }]))
            if (alto > limite || bajo < -limite) fuera.add("$nombre@$fs $bajo..$alto")
        }
        assertTrue(fuera.toString(), fuera.isEmpty())
    }

    @Test fun audifonos_rock_y_suave_con_tonos_en_16_bits_y_flotante() {
        for (fs in listOf(44100, 48000)) for (nombre in listOf("Audífonos", "Rock", "Suave")) {
            val curva = respuesta(preset(nombre), fs)
            val pico = curva.indices.maxByOrNull { curva[it] }!!
            for (k in listOf(pico, curva.indices.minByOrNull { curva[it] }!!, 340)) {
                val f = rejilla[k]
                val x = FloatArray(fs / 2) { (0.05 * sin(2 * PI * f * it / fs)).toFloat() }
                for (flotante in listOf(true, false)) for (bloque in listOf(7, 1024)) {
                    val y = cadena(preset(nombre), fs).pasar(x, flotante, bloque)
                    fun rms(a: FloatArray) = sqrt(a.drop(a.size / 2).sumOf { (it * it).toDouble() })
                    val db = 20 * log10(rms(y) / rms(x))
                    // 0.1 dB: media cola de una señal con un número no entero de ciclos y redondeo a 16 bits
                    assertEquals("$nombre $fs $f Hz flotante=$flotante bloque=$bloque", curva[k], db, 0.1)
                    assertTrue(db <= limite)
                }
            }
        }
    }

    /** Intención de cada curva: cada preset conserva hacia dónde empuja graves, voces y agudos. */
    @Test fun los_presets_conservan_su_caracter() {
        fun en(n: String, f: Double) = respuesta(preset(n), 44100)[rejilla.indices.minByOrNull { abs(rejilla[it] - f) }!!]
        assertTrue(en("Rock", 60.0) > 1 && en("Rock", 600.0) < -1 && en("Rock", 12000.0) > 2)
        assertTrue(en("Audífonos", 170.0) > 2 && en("Audífonos", 14000.0) > 2 && en("Audífonos", 800.0) < 0)
        assertTrue(en("Suave", 14000.0) > 2 && en("Suave", 600.0) < 0)
        assertTrue(en("Clásica", 12000.0) < -2 && abs(en("Clásica", 170.0)) < 0.5)
        assertTrue(en("Bajos completos", 170.0) > 2 && en("Bajos completos", 12000.0) < -2)
        assertTrue(en("Agudos completos", 170.0) < -2 && en("Agudos completos", 12000.0) > 2)
    }

    @Test fun plano_deja_bandas_y_preamp_en_cero_y_no_toca_nada_mas() {
        val antes = Triple(EqSettings.balance, EqSettings.protect, ReplayGain.mode)
        fun indice(n: String) = EqSettings.PRESETS.indexOfFirst { it.first == n }
        EqSettings.preampDb = 9f; EqSettings.balance = 0.4f
        EqSettings.aplicarPreset(indice("Rock"))
        assertEquals("los demás presets respetan el preamp", 9f, EqSettings.preampDb, 0f)
        val v = EqSettings.version
        EqSettings.aplicarPreset(indice("Plano"))
        assertEquals("una sola actualización", v + 1, EqSettings.version)
        assertEquals(0f, EqSettings.preampDb, 0f)
        assertTrue(EqSettings.enabled && EqSettings.gainsDb.all { it == 0f })
        assertEquals(0.4f, EqSettings.balance, 0f)
        assertEquals(antes.second, EqSettings.protect); assertEquals(antes.third, ReplayGain.mode)
        EqSettings.balance = antes.first; EqSettings.enabled = false
    }

    /** Con material fuerte (ruido y golpes graves, pico −1 dBFS) la protección no debe estar trabajando todo el tiempo. */
    @Test fun con_senal_fuerte_los_presets_casi_no_necesitan_la_proteccion() {
        val fs = 44100
        val r = java.util.Random(7)
        var b0 = 0.0; var b1 = 0.0; var b2 = 0.0
        val crudo = DoubleArray(fs * 5) { i ->
            val w = r.nextGaussian()
            b0 = 0.99765 * b0 + w * 0.0990460; b1 = 0.96300 * b1 + w * 0.2965164; b2 = 0.57000 * b2 + w * 1.0526913
            val t = (i % (fs / 2)).toDouble() / fs
            tanh(((b0 + b1 + b2 + w * 0.1848) * 0.25 + 1.5 * exp(-t * 18) * sin(2 * PI * 60 * t)) * 0.4)
        }
        val tope = crudo.maxOf { abs(it) }
        val x = FloatArray(crudo.size) { (crudo[it] / tope * 0.891).toFloat() }
        val rms = 10 * log10(x.sumOf { (it * it).toDouble() } / x.size)
        println("MARGEN señal RMS %.1f dB".format(rms))
        assertTrue("señal fuerte: $rms", rms > -14 && rms < -8)
        for ((nombre, g) in EqSettings.PRESETS) {
            val c = cadena(g, fs)
            var suma = 0.0; var bloques = 0
            for (i in 0 until x.size / 441) {
                c.pasar(x.copyOfRange(i * 441, (i + 1) * 441), bloque = 441)
                suma += -20 * log10(c.gananciaProteccion.toDouble()); bloques++
            }
            println("MARGEN %-18s reducción media %4.2f dB, máx %4.2f dB".format(nombre, suma / bloques, -20 * log10(c.gananciaMinima.toDouble())))
            assertTrue("$nombre: ${suma / bloques}", suma / bloques < 1.0)
        }
    }
}
