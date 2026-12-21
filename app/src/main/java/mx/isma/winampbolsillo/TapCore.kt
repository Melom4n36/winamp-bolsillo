package mx.isma.winampbolsillo

/**
 * Núcleo puro del grifo de audio (sin Android ni Media3, probable en JVM).
 *
 * Guarda bloques PCM entrelazados con su marca de tiempo y un reloj de reproducción, y ofrece DOS lectores
 * sobre el mismo búfer:
 *  - [drain]: entrega a MilkDrop las muestras que ya sonaron desde la última llamada (consume y avanza).
 *  - [sampleMono]: para el analizador de la ventana (barras del skin) las últimas `out.size` muestras mono
 *    hasta el reloj, SIN consumir ni depender de [drain]. Así las barras siguen vivas aunque MilkDrop no
 *    esté dibujando (lista abierta, visual apagado), conservando la sincronía con lo que realmente suena.
 *
 * Para que [sampleMono] disponga de su ventana aun cuando [drain] está consumiendo, se conserva una cola corta
 * de bloques ya sonados ([ANALYZER_TAIL_US]); como [drain] solo retrocede [DRAIN_BACK_US] (< tail), conservar esa
 * cola no realimenta a MilkDrop ni altera su entrega. Si MilkDrop no corre, [sampleMono] también poda esa cola,
 * de modo que la memoria queda acotada igual que con [drain].
 */
class TapCore {
    private class Chunk(val ptsUs: Long, val data: ShortArray, val frames: Int)

    private val lock = Any()
    private val chunks = ArrayDeque<Chunk>()
    private var tmpBuf = ShortArray(8192)
    private var tmpMono = FloatArray(1024)

    @Volatile var sampleRate = 44100
        private set
    @Volatile var channels = 2
        private set

    private var lastPosUs = Long.MIN_VALUE
    private var lastPosNanos = 0L
    private var playing = false
    private var emittedUntilUs = Long.MIN_VALUE

    private fun nanos(): Long = clock()

    /** Reloj monótono en ns, inyectable para pruebas deterministas. */
    var clock: () -> Long = { System.nanoTime() }

    companion object {
        const val MAX_CHUNKS = 400
        const val ANALYZER_TAIL_US = 150_000L   // bloques ya sonados que se conservan para el analizador
        const val DRAIN_BACK_US = 80_000L        // drain no retrocede más de 80 ms (< tail)
    }

    fun configure(rate: Int, ch: Int): Unit = synchronized(lock) {
        sampleRate = rate.coerceAtLeast(8000)
        channels = if (ch >= 2) 2 else 1
        clearLocked()
    }

    fun reset(): Unit = synchronized(lock) { clearLocked() }

    private fun clearLocked() {
        chunks.clear()
        lastPosUs = Long.MIN_VALUE
        emittedUntilUs = Long.MIN_VALUE
    }

    fun setPlaying(p: Boolean): Unit = synchronized(lock) {
        if (p != playing && lastPosUs != Long.MIN_VALUE) {
            lastPosUs = currentPosLocked()
            lastPosNanos = nanos()
        }
        playing = p
    }

    fun updatePosition(posUs: Long): Unit = synchronized(lock) {
        lastPosUs = posUs
        lastPosNanos = nanos()
    }

    private fun currentPosLocked(): Long {
        if (lastPosUs == Long.MIN_VALUE) return Long.MIN_VALUE
        if (!playing) return lastPosUs
        val dt = (nanos() - lastPosNanos) / 1000
        return lastPosUs + dt.coerceIn(0, 250_000)
    }

    /** Añade un bloque ya convertido a PCM entrelazado [channels]. */
    fun addChunk(ptsUs: Long, data: ShortArray, frames: Int): Unit = synchronized(lock) {
        if (frames == 0) return
        chunks.addLast(Chunk(ptsUs, data, frames))
        while (chunks.size > MAX_CHUNKS) chunks.removeFirst()
    }

    /** Variante en vivo ("otra app"): añade el bloque y fija el reloj de tiempo real. */
    fun addChunkLive(ptsUs: Long, data: ShortArray, frames: Int, nowUs: Long): Unit = synchronized(lock) {
        if (frames == 0) return
        chunks.addLast(Chunk(ptsUs, data, frames))
        while (chunks.size > MAX_CHUNKS) chunks.removeFirst()
        lastPosUs = nowUs
        lastPosNanos = nanos()
        playing = true
    }

    /** Entrega en [out] las muestras que ya sonaron desde la última llamada. Devuelve cuadros (muestras/canal). */
    fun drain(out: ShortArray): Int = synchronized(lock) { drainLocked(out) }

    private fun drainLocked(out: ShortArray): Int {
        val now = currentPosLocked()
        if (now == Long.MIN_VALUE || chunks.isEmpty()) return 0
        val ch = channels
        val maxFrames = out.size / ch
        if (maxFrames == 0) return 0
        val usPerFrame = 1_000_000.0 / sampleRate
        val from = maxOf(emittedUntilUs, now - DRAIN_BACK_US)
        var count = 0
        if (tmpBuf.size < maxFrames * ch) tmpBuf = ShortArray(maxFrames * ch)
        val tmp = tmpBuf
        for (chunk in chunks) {
            val cEnd = chunk.ptsUs + (chunk.frames * usPerFrame).toLong()
            if (cEnd <= from) continue                 // cola conservada: anterior a la ventana de emisión
            if (chunk.ptsUs > now) break
            for (f in 0 until chunk.frames) {
                val t = chunk.ptsUs + (f * usPerFrame).toLong()
                if (t > now) break
                if (t <= from) continue
                if (count == maxFrames) {
                    System.arraycopy(tmp, ch, tmp, 0, (maxFrames - 1) * ch)
                    count--
                }
                for (c in 0 until ch) tmp[count * ch + c] = chunk.data[f * ch + c]
                count++
            }
        }
        trimTailLocked(now, usPerFrame)
        emittedUntilUs = now
        System.arraycopy(tmp, 0, out, 0, count * ch)
        return count
    }

    /**
     * Últimas [out].size muestras mono hasta el reloj, sin consumir. Rellena con ceros al frente si hay menos;
     * la muestra más nueva queda al final (como espera el analizador FFT). Devuelve false si no hay datos.
     */
    fun sampleMono(out: FloatArray): Boolean = synchronized(lock) {
        val now = currentPosLocked()
        val n = out.size
        if (now == Long.MIN_VALUE || chunks.isEmpty() || n == 0) return false
        val ch = channels
        if (tmpMono.size < n) tmpMono = FloatArray(n)
        val tmp = tmpMono
        val usPerFrame = 1_000_000.0 / sampleRate
        val fromUs = now - (n * usPerFrame).toLong()    // ventana de n muestras hasta 'now'
        var count = 0
        for (chunk in chunks) {
            val cEnd = chunk.ptsUs + (chunk.frames * usPerFrame).toLong()
            if (cEnd <= fromUs) continue
            if (chunk.ptsUs > now) break
            for (f in 0 until chunk.frames) {
                val t = chunk.ptsUs + (f * usPerFrame).toLong()
                if (t > now) break
                if (t <= fromUs) continue
                var v = 0f
                for (c in 0 until ch) v += chunk.data[f * ch + c]
                if (count == n) { System.arraycopy(tmp, 1, tmp, 0, n - 1); count-- }
                tmp[count++] = v / (ch * 32768f)
            }
        }
        if (count == 0) return false
        val pad = n - count
        for (i in 0 until pad) out[i] = 0f
        System.arraycopy(tmp, 0, out, pad, count)
        trimTailLocked(now, usPerFrame)   // acota memoria aunque drain no corra
        true
    }

    /** Quita los bloques totalmente sonados más viejos que la cola del analizador. */
    private fun trimTailLocked(now: Long, usPerFrame: Double) {
        while (chunks.isNotEmpty()) {
            val c = chunks.first()
            val cEnd = c.ptsUs + (c.frames * usPerFrame).toLong()
            if (cEnd <= now - ANALYZER_TAIL_US) chunks.removeFirst() else break
        }
    }

    /** Solo para pruebas: número de bloques retenidos. */
    fun debugChunkCount(): Int = synchronized(lock) { chunks.size }
}
