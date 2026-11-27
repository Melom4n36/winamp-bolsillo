package mx.isma.winampbolsillo

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Le pasa a MilkDrop el audio que está SONANDO en este instante, no el que el decodificador
 * acaba de preparar. Android guarda en su búfer de salida entre 0.2 y 0.5 s de audio por
 * adelantado; si el visual leyera el audio al decodificarse, reaccionaría antes que la bocina.
 *
 * Cada bloque de audio se guarda con su marca de tiempo, y el hilo de OpenGL solo entrega a
 * projectM las muestras cuya hora ya pasó según el reloj real de reproducción.
 */
@OptIn(UnstableApi::class)
object AudioTap {
    private class Chunk(val ptsUs: Long, val data: ShortArray, val frames: Int)

    private val lock = Any()
    private val chunks = ArrayDeque<Chunk>()
    private var tmpBuf = ShortArray(8192)
    @Volatile var sampleRate = 44100
        private set

    // Últimas muestras (mono) que ya sonaron, para el analizador de espectro de la ventana principal
    private val recent = FloatArray(1024)
    private var recentPos = 0

    /** Copia las últimas recent.size muestras mono a [out] (mismo tamaño). */
    fun latest(out: FloatArray): Unit = synchronized(lock) {
        val n = recent.size
        for (i in 0 until minOf(out.size, n)) out[i] = recent[(recentPos + i) % n]
    }
    @Volatile var channels = 2
        private set

    // Reloj de reproducción (lo actualiza el hilo de audio)
    private var lastPosUs = Long.MIN_VALUE
    private var lastPosNanos = 0L
    private var playing = false
    private var emittedUntilUs = Long.MIN_VALUE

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
            // congelar/reanudar el reloj sin saltos
            lastPosUs = currentPosLocked()
            lastPosNanos = System.nanoTime()
        }
        playing = p
    }

    fun updatePosition(posUs: Long) {
        if (posUs == AudioSink.CURRENT_POSITION_NOT_SET || live) return
        synchronized(lock) {
            lastPosUs = posUs
            lastPosNanos = System.nanoTime()
        }
    }

    private fun currentPosLocked(): Long {
        if (lastPosUs == Long.MIN_VALUE) return Long.MIN_VALUE
        if (!playing) return lastPosUs
        val dt = (System.nanoTime() - lastPosNanos) / 1000
        return lastPosUs + dt.coerceIn(0, 250_000)
    }

    // ---------- Modo "otra app": audio capturado en vivo, con reloj de tiempo real ----------
    @Volatile var live = false
        private set

    fun startLive(rate: Int, ch: Int) {
        configure(rate, ch)
        live = true
        synchronized(lock) { playing = true }
    }

    fun stopLive() {
        live = false
        reset()
    }

    fun pushLive(buf: ShortArray, frames: Int) {
        if (!live || !enabled) return
        val outCh = channels
        val data = ShortArray(frames * outCh)
        for (f in 0 until frames) for (c in 0 until outCh) data[f * outCh + c] = buf[f * 2 + c.coerceAtMost(1)]
        val nowUs = System.nanoTime() / 1000
        synchronized(lock) {
            chunks.addLast(Chunk(nowUs - frames * 1_000_000L / sampleRate, data, frames))
            while (chunks.size > 400) chunks.removeFirst()
            lastPosUs = nowUs
            lastPosNanos = System.nanoTime()
            playing = true
        }
    }

    /** Solo se copia audio mientras la pantalla de la app está a la vista (ahorra CPU en segundo plano). */
    @Volatile var enabled = true
        set(v) { field = v; if (!v) reset() }

    /** Guarda un bloque PCM (16 bits o float) con la marca de tiempo de su primera muestra. */
    fun push(buf: ByteBuffer, encoding: Int, inChannels: Int, ptsUs: Long) {
        if (!enabled) return
        val b = buf.duplicate().order(ByteOrder.nativeOrder())
        val outCh = channels
        val data: ShortArray
        val frames: Int
        when (encoding) {
            C.ENCODING_PCM_16BIT -> {
                val sb = b.asShortBuffer()
                frames = sb.remaining() / inChannels
                data = ShortArray(frames * outCh)
                for (f in 0 until frames) for (c in 0 until outCh) data[f * outCh + c] = sb.get(f * inChannels + c)
            }
            C.ENCODING_PCM_FLOAT -> {
                val fb = b.asFloatBuffer()
                frames = fb.remaining() / inChannels
                data = ShortArray(frames * outCh)
                for (f in 0 until frames) for (c in 0 until outCh) {
                    data[f * outCh + c] = (fb.get(f * inChannels + c) * 32767f).coerceIn(-32768f, 32767f).toInt().toShort()
                }
            }
            else -> return
        }
        if (frames == 0) return
        synchronized(lock) {
            chunks.addLast(Chunk(ptsUs, data, frames))
            while (chunks.size > 400) chunks.removeFirst() // tope de seguridad (~varios segundos)
        }
    }

    /**
     * Entrega en [out] las muestras que ya sonaron desde la última llamada (máximo out.size).
     * Devuelve el número de cuadros (muestras por canal).
     */
    fun drain(out: ShortArray): Int {
        synchronized(lock) { return drainLocked(out) }
    }

    private fun drainLocked(out: ShortArray): Int {
        val now = currentPosLocked()
        if (now == Long.MIN_VALUE || chunks.isEmpty()) return 0
        val ch = channels
        val maxFrames = out.size / ch
        val usPerFrame = 1_000_000.0 / sampleRate
        // No más de ~80 ms hacia atrás: si el visual se atrasó, se salta lo viejo
        val from = maxOf(emittedUntilUs, now - 80_000)

        // Recolectar en orden; si hay más de lo que cabe, conservar lo más reciente
        var count = 0
        if (tmpBuf.size < maxFrames * ch) tmpBuf = ShortArray(maxFrames * ch)
        val tmp = tmpBuf
        for (chunk in chunks) {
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
        // Tirar los bloques que ya sonaron por completo
        while (chunks.isNotEmpty()) {
            val c = chunks.first()
            if (c.ptsUs + (c.frames * usPerFrame).toLong() <= now) chunks.removeFirst() else break
        }
        emittedUntilUs = now
        for (f in 0 until count) {
            var v = 0f
            for (c in 0 until ch) v += tmp[f * ch + c]
            recent[recentPos] = v / (ch * 32768f)
            recentPos = (recentPos + 1) % recent.size
        }
        System.arraycopy(tmp, 0, out, 0, count * ch)
        return count
    }
}

/** Envuelve la salida de audio de ExoPlayer para copiar el PCM con su marca de tiempo. */
@OptIn(UnstableApi::class)
class TapAudioSink(sink: AudioSink) : ForwardingAudioSink(sink) {
    private var enabled = false
    private var encoding = C.ENCODING_PCM_16BIT
    private var inChannels = 2
    private var sampleRate = 44100
    private var bytesPerFrame = 4
    private var curPts = Long.MIN_VALUE
    private var consumedBytes = 0L

    // Media3 1.11: la configuración llega en un solo objeto (la versión con 3 parámetros ya es final)
    override fun configure(config: AudioSink.AudioSinkConfig) {
        val inputFormat = config.format
        enabled = inputFormat.sampleMimeType == MimeTypes.AUDIO_RAW &&
            (inputFormat.pcmEncoding == C.ENCODING_PCM_16BIT || inputFormat.pcmEncoding == C.ENCODING_PCM_FLOAT)
        if (enabled) {
            encoding = inputFormat.pcmEncoding
            inChannels = inputFormat.channelCount.coerceAtLeast(1)
            sampleRate = inputFormat.sampleRate
            bytesPerFrame = inChannels * (if (encoding == C.ENCODING_PCM_FLOAT) 4 else 2)
            if (!AudioTap.live) AudioTap.configure(sampleRate, inChannels)
        }
        curPts = Long.MIN_VALUE
        // Etiquetas de volumen parejo de la canción que llega; el ecualizador las toma al configurarse
        ReplayGain.incoming = ReplayGain.parse(inputFormat.metadata)
        super.configure(config)
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        if (!enabled || !AudioTap.enabled || AudioTap.live) return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        if (presentationTimeUs != curPts) {
            curPts = presentationTimeUs
            consumedBytes = 0
        }
        val start = buffer.position()
        val copy = buffer.duplicate()
        val done = super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        val end = buffer.position()
        if (end > start) {
            copy.position(start)
            copy.limit(end)
            val chunkPts = curPts + consumedBytes / bytesPerFrame * 1_000_000L / sampleRate
            AudioTap.push(copy.slice(), encoding, inChannels, chunkPts)
            consumedBytes += (end - start)
        }
        AudioTap.updatePosition(super.getCurrentPositionUs(false))
        return done
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val p = super.getCurrentPositionUs(sourceEnded)
        AudioTap.updatePosition(p)
        return p
    }

    override fun play() { super.play(); if (!AudioTap.live) AudioTap.setPlaying(true) }
    override fun pause() { super.pause(); if (!AudioTap.live) AudioTap.setPlaying(false) }
    override fun flush() { super.flush(); curPts = Long.MIN_VALUE; if (!AudioTap.live) AudioTap.reset() }
    override fun reset() { super.reset(); if (!AudioTap.live) AudioTap.reset() }
}
