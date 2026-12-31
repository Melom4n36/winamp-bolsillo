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

    // ---- Intención y diferencias, medidas sobre la respuesta real de la cadena

    private val regiones = listOf(40.0 to 100.0, 100.0 to 400.0, 400.0 to 2000.0, 2000.0 to 5000.0, 5000.0 to 16000.0)
    private val curvas by lazy { EqSettings.PRESETS.associate { (n, g) -> n to respuesta(g, 48000) } }
    /** Media en dB de graves, medio-graves, voces, presencia y agudos. */
    private fun zonas(n: String) = DoubleArray(regiones.size) { z ->
        val (a, b) = regiones[z]
        curvas.getValue(n).filterIndexed { i, _ -> rejilla[i] >= a && rejilla[i] < b }.average()
    }

    @Test fun cada_preset_se_distingue_de_plano_y_de_todos_los_demas() {
        val z = EqSettings.PRESETS.map { it.first to zonas(it.first) }
        for ((n, v) in z) println("ZONAS %-18s %s".format(n, v.joinToString { "%5.1f".format(it) }))
        for ((n, v) in z.drop(1)) assertTrue("$n se parece a Plano", v.maxOf { abs(it) } >= 2.5)
        for (i in z.indices) for (j in i + 1 until z.size) {
            val (a, va) = z[i]; val (b, vb) = z[j]
            val dif = va.indices.maxOf { abs(va[it] - vb[it]) }
            assertTrue("$a y $b difieren solo $dif dB", dif >= 1.8)
        }
    }

    @Test fun cada_preset_hace_lo_que_promete() {
        val (graves, medioGraves, voces, presencia, agudos) = listOf(0, 1, 2, 3, 4)
        fun z(n: String, i: Int) = zonas(n)[i]
        fun sube(n: String, i: Int, db: Double = 1.0) = assertTrue("$n zona $i = ${z(n, i)}", z(n, i) >= db)
        fun baja(n: String, i: Int, db: Double = 1.0) = assertTrue("$n zona $i = ${z(n, i)}", z(n, i) <= -db)
        baja("Clásica", agudos, 3.0); sube("Club", medioGraves, 2.0); sube("Club", voces, 2.0)
        sube("Dance", medioGraves, 3.0); baja("Dance", voces, 1.5)
        sube("Bajos completos", graves, 3.5); sube("Bajos completos", medioGraves, 2.0)
        sube("Bajos y agudos", graves, 2.5); sube("Bajos y agudos", agudos, 2.5); baja("Bajos y agudos", voces, 2.5)
        baja("Agudos completos", graves, 3.0); sube("Agudos completos", agudos, 3.0)
        sube("Audífonos", graves, 2.0); baja("Audífonos", presencia, 2.5)
        baja("En vivo", graves, 3.0); sube("En vivo", voces, 2.5)
        sube("Fiesta", graves, 1.5); sube("Fiesta", agudos, 1.5)
        sube("Pop", presencia, 2.5); baja("Pop", medioGraves, 1.5)
        sube("Reggae", graves, 3.0); baja("Reggae", voces, 2.0)
        sube("Rock", presencia, 2.5); baja("Rock", voces, 2.0)
        baja("Ska", graves, 3.0); sube("Ska", presencia, 2.0)
        baja("Suave", presencia, 3.0); baja("Suave", agudos, 1.5)
        sube("Rock suave", medioGraves, 2.0); baja("Rock suave", presencia, 1.0)
        sube("Techno", graves, 3.0); sube("Techno", agudos, 2.5); baja("Techno", presencia, 2.0)
        assertTrue(respuesta(preset("Bajos completos"), 44100)[rejilla.indices.minByOrNull { abs(rejilla[it] - 60.0) }!!] >= 5.0)
    }

    /**
     * Para que al comparar se oiga timbre y no volumen: energía estimada sobre ruido rosa, ponderada con el filtro K
     * de ITU-R BS.1770, cercana a «Plano». Es una estimación sintética, no la sonoridad de una canción concreta.
     */
    @Test fun el_volumen_estimado_queda_cerca_de_plano() {
        fun pot(b: DoubleArray, a: DoubleArray, f: Double): Double {
            val w = 2 * PI * f / 48000
            fun m(c: DoubleArray) = hypot(c[0] + c[1] * cos(w) + c[2] * cos(2 * w), c[1] * sin(w) + c[2] * sin(2 * w))
            return (m(b) / m(a)).pow(2)
        }
        val k = DoubleArray(rejilla.size) {
            if (rejilla[it] < 30 || rejilla[it] > 16000) 0.0 else
                pot(doubleArrayOf(1.53512485958697, -2.69169618940638, 1.19839281085285), doubleArrayOf(1.0, -1.69065929318241, 0.73248077421585), rejilla[it]) *
                    pot(doubleArrayOf(1.0, -2.0, 1.0), doubleArrayOf(1.0, -1.99004745483398, 0.99007225036621), rejilla[it])
        }
        for ((n, r) in curvas) {
            val db = 10 * log10(rejilla.indices.sumOf { k[it] * 10.0.pow(r[it] / 10) } / k.sum())
            println("VOLUMEN %-18s %5.2f dB".format(n, db))
            assertTrue("$n: $db", abs(db) <= 1.5)
        }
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
        val excesos = ArrayList<String>()
        for ((nombre, g) in EqSettings.PRESETS) {
            val c = cadena(g, fs)
            var suma = 0.0; var bloques = 0
            for (i in 0 until x.size / 441) {
                c.pasar(x.copyOfRange(i * 441, (i + 1) * 441), bloque = 441)
                suma += -20 * log10(c.gananciaProteccion.toDouble()); bloques++
            }
            println("MARGEN %-18s reducción media %4.2f dB, máx %4.2f dB".format(nombre, suma / bloques, -20 * log10(c.gananciaMinima.toDouble())))
            if (suma / bloques >= 1.0) excesos.add("$nombre: ${suma / bloques}")
        }
        assertTrue(excesos.toString(), excesos.isEmpty())
    }
}
