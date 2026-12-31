package mx.isma.winampbolsillo
/** SUSTITUTO: señal sintética fija para que el analizador dibuje barras. */
object AudioTap {
    fun sampleMono(out: FloatArray): Boolean {
        for (i in out.indices) out[i] = (0.25 * Math.sin(i * 0.05) + 0.12 * Math.sin(i * 0.4) + 0.06 * Math.sin(i * 1.7)).toFloat()
        return true
    }
}
