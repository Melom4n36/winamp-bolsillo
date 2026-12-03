package mx.isma.winampbolsillo

import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * "Reacción al ritmo" de MilkDrop.
 *
 * projectM no mira el volumen absoluto: los presets reaccionan a qué tan fuerte suena el momento
 * comparado con el promedio de los últimos segundos. Subir el volumen no cambia nada, y su ajuste
 * de "sensibilidad" (beat_sensitivity) en la 4.1.8 se guarda pero ningún cálculo lo usa.
 *
 * Esto exagera esa diferencia antes de dársela a projectM: los golpes salen más fuertes y los huecos
 * más suaves. Solo afecta lo que ve MilkDrop; lo que escuchas no pasa por aquí.
 */
class BeatBoost {
    /** 0 = como siempre; 0.6 = más; 1.2 = mucho. */
    @Volatile var amount = 0f

    private var longEnv = -1f
    private var lastGain = 1f

    fun reset() { longEnv = -1f; lastGain = 1f }

    fun process(pcm: ShortArray, frames: Int, channels: Int, rate: Int) {
        val k = amount
        val n = frames * channels
        if (n <= 0) return
        var sum = 0.0
        for (i in 0 until n) { val v = pcm[i].toDouble(); sum += v * v }
        val rms = sqrt(sum / n).toFloat()
        // Promedio largo (~1.5 s), como el de projectM: es la referencia de "normal".
        val dt = frames.toFloat() / rate.coerceAtLeast(8000)
        longEnv = if (longEnv < 0f) rms else longEnv + (rms - longEnv) * (1f - exp(-dt / 1.5f))
        if (k <= 0f) { lastGain = 1f; return }
        val target = if (longEnv < 30f) 1f else ((rms + 1f) / (longEnv + 1f)).pow(k).coerceIn(0.25f, 4f)
        // La ganancia cambia poco a poco dentro del bloque, para no crear saltos bruscos en la onda.
        val g0 = lastGain
        for (f in 0 until frames) {
            val g = g0 + (target - g0) * (f + 1) / frames
            for (c in 0 until channels) {
                val i = f * channels + c
                pcm[i] = (pcm[i] * g).toInt().coerceIn(-32768, 32767).toShort()
            }
        }
        lastGain = target
    }
}
