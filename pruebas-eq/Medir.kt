// Medición del EqProcessor que se compile junto a este archivo (el de antes o el de ahora), con señales sintéticas.
package mx.isma.winampbolsillo

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

private const val FS = 44100
private const val N = FS * 2

private fun db(x: Double) = if (x <= 0) -999.0 else 20 * log10(x)

/** Pasa [x] (estéreo, mismo contenido en ambos canales, PCM flotante) por un EqProcessor nuevo y devuelve el canal izquierdo. */
private fun pasar(x: FloatArray, tags: ReplayGain.Tags?): FloatArray {
    ReplayGain.incoming = tags
    val p = EqProcessor()
    p.configure(AudioProcessor.AudioFormat(FS, 2, C.ENCODING_PCM_FLOAT))
    p.flush()
    val y = FloatArray(x.size)
    var i = 0
    while (i < x.size) {
        val n = minOf(512, x.size - i)
        val b = ByteBuffer.allocateDirect(n * 8).order(ByteOrder.nativeOrder())
        for (k in 0 until n) { b.putFloat(x[i + k]); b.putFloat(x[i + k]) }
        b.flip()
        p.queueInput(b)
        val o = p.getOutput().order(ByteOrder.nativeOrder())
        for (k in 0 until n) { y[i + k] = o.float; o.float }
        i += n
    }
    return y
}

private fun seno(f: Double, dbfs: Double) = FloatArray(N) { (10.0.pow(dbfs / 20) * sin(2 * PI * f * it / FS)).toFloat() }
private fun suma(dbfs: Double): FloatArray {
    val fr = doubleArrayOf(60.0, 170.0, 1000.0, 6000.0, 12000.0, 14000.0)
    val y = FloatArray(N) { i -> fr.indices.sumOf { k -> sin(2 * PI * fr[k] * i / FS + k * k) }.toFloat() }
    val m = y.maxOf { abs(it) }
    return FloatArray(N) { (y[it] / m * 10.0.pow(dbfs / 20)).toFloat() }
}

/** THD+ruido: potencia que queda al quitar la fundamental (ajuste por mínimos cuadrados) en el último medio segundo. */
private fun thdn(y: FloatArray, f: Double): Double {
    val desde = N - FS / 2
    var a = 0.0; var b = 0.0; val m = N - desde
    for (i in desde until N) { a += y[i] * sin(2 * PI * f * i / FS); b += y[i] * cos(2 * PI * f * i / FS) }
    a *= 2.0 / m; b *= 2.0 / m
    var resto = 0.0; var total = 0.0
    for (i in desde until N) {
        val e = y[i] - a * sin(2 * PI * f * i / FS) - b * cos(2 * PI * f * i / FS)
        resto += e * e; total += (y[i] * y[i]).toDouble()
    }
    return sqrt(resto / total) * 100
}

/** Distorsión en señales complejas: lo que no se explica como «la señal ideal sin recortar, más baja» (último segundo). */
private fun distorsion(y: FloatArray, ideal: FloatArray): Double {
    var ab = 0.0; var bb = 0.0
    for (i in N - FS until N) { ab += y[i].toDouble() * ideal[i]; bb += ideal[i].toDouble() * ideal[i] }
    if (bb == 0.0) return 0.0
    val g = ab / bb
    var e = 0.0; var t = 0.0
    for (i in N - FS until N) { val r = y[i] - g * ideal[i]; e += r * r; t += (g * ideal[i]) * (g * ideal[i]) }
    return sqrt(e / t) * 100
}

/** Golpes cortos y fuertes (bombo) sobre un fondo suave: el peor caso para un limitador sin anticipación. */
private fun golpes() = FloatArray(N) { i ->
    val t = (i % (FS / 2)).toDouble() / FS
    (0.9 * exp(-t / 0.05) * sin(2 * PI * 60 * t) + 0.1 * sin(2 * PI * 1000 * i / FS)).toFloat()
}

private class Caso(val nombre: String, val x: FloatArray, val f: Double? = null, val preset: String = "Plano", val pre: Float = 0f,
                   val banda: Int = -1, val tags: ReplayGain.Tags? = null)

fun main() {
    val casos = listOf(
        Caso("silencio, todo al máximo", FloatArray(N), preset = "Audífonos", pre = 12f),
        Caso("impulsos 0 dBFS, Rock", FloatArray(N) { if (it % 4410 == 0) 1f else 0f }, preset = "Rock"),
        Caso("seno 1k -30 dBFS, +12 dB en 1k", seno(1000.0, -30.0), 1000.0, banda = 4),
        Caso("seno 1k -1 dBFS, +12 dB en 1k", seno(1000.0, -1.0), 1000.0, banda = 4),
        Caso("seno 1k -1 dBFS, +3 dB preamp", seno(1000.0, -1.0), 1000.0, pre = 3f),
        Caso("seno 60 -3 dBFS, Bajos completos", seno(60.0, -3.0), 60.0, preset = "Bajos completos"),
        Caso("suma 6 tonos -12 dBFS, Audífonos", suma(-12.0), preset = "Audífonos"),
        Caso("suma 6 tonos -1 dBFS, Audífonos", suma(-1.0), preset = "Audífonos"),
        Caso("suma -1 dBFS, Audífonos, pre +12", suma(-1.0), preset = "Audífonos", pre = 12f),
        Caso("seno 1k -1 dBFS, RG +6 sin pico", seno(1000.0, -1.0), 1000.0, tags = ReplayGain.Tags(6f, null, null, null)),
        Caso("seno 1k -1 dBFS, RG +6 con pico .891", seno(1000.0, -1.0), 1000.0, tags = ReplayGain.Tags(6f, 0.891f, null, null)),
        Caso("igual, y además +12 dB en 1k", seno(1000.0, -1.0), 1000.0, banda = 4, tags = ReplayGain.Tags(6f, 0.891f, null, null)),
        Caso("golpes graves repetidos, Bajos completos, pre +6", golpes(), preset = "Bajos completos", pre = 6f),
    )
    println("caso | pico sin límite dBFS | muestras >1 | pico salida dBFS | muestras en el tope | RMS salida dBFS | THD+N % | distorsión vs ideal %")
    for (c in casos) {
        EqSettings.enabled = true; EqSettings.preampDb = c.pre; EqSettings.balance = 0f
        val g = EqSettings.PRESETS.first { it.first == c.preset }.second
        for (i in 0 until 10) EqSettings.gainsDb[i] = if (i == c.banda) 12f else g[i]
        EqSettings.changed()
        // Pico sin límite: la cadena es lineal por debajo del tope, así que se mide con la entrada a 1/256 y se reescala.
        val ideal = pasar(FloatArray(N) { c.x[it] / 256f }, c.tags)
        val pico = ideal.maxOf { abs(it) } * 256.0
        val fuera = ideal.count { abs(it) * 256f > 1f }
        val y = pasar(c.x, c.tags)
        val rms = sqrt(y.sumOf { (it * it).toDouble() } / N)
        println("%s | %.1f | %d | %.2f | %d | %.1f | %s | %.2f".format(c.nombre, db(pico), fuera, db(y.maxOf { abs(it) }.toDouble()),
            y.count { abs(it) >= 1f }, db(rms), c.f?.let { "%.2f".format(thdn(y, it)) } ?: "—", distorsion(y, FloatArray(N) { ideal[it] * 256f })))
    }
}
