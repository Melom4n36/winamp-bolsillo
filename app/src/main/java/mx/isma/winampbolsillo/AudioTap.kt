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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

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
    // Núcleo puro (búfer, reloj, drain y lector del analizador). AudioTap solo le da la cara de Media3.
    private val core = TapCore()

    val sampleRate: Int get() = core.sampleRate
    val channels: Int get() = core.channels

    fun configure(rate: Int, ch: Int) = core.configure(rate, ch)
    fun reset() = core.reset()
    fun setPlaying(p: Boolean) = core.setPlaying(p)

    fun updatePosition(posUs: Long) {
        if (posUs == AudioSink.CURRENT_POSITION_NOT_SET || live) return
        core.updatePosition(posUs)
    }

    /**
     * Solo para el render de MilkDrop. El PCM directo siempre gana; cuando está en cero,
     * la mezcla global puede aportar una ventana parcial, una sola vez y sin rellenar intervalos.
     */
    fun drain(out: ShortArray): Int {
        val frames = core.drain(out)
        val mix = currentLiveMix() ?: return frames
        val ch = channels
        for (i in 0 until frames * ch) {
            if (out[i].toInt() != 0) {
                mix.consumed.set(true)
                return frames
            }
        }
        if (!mix.consumed.compareAndSet(false, true)) return 0
        val count = minOf(out.size / ch, mix.samples.size)
        if (count == 0) return frames
        val from = mix.samples.size - count
        for (f in 0 until count) {
            val sample = (mix.samples[from + f] * 32768f).toInt().coerceIn(-32768, 32767).toShort()
            for (c in 0 until ch) out[f * ch + c] = sample
        }
        mixVisualBlocks.incrementAndGet()
        return count
    }

    // ---------- Modo "otra app": audio capturado en vivo, con reloj de tiempo real ----------
    // Visualizer(0) entrega ventanas mono de visualización; no son una captura PCM continua.
    // Solo se conserva la última ventana en memoria para el skin y el render, nunca para reproducción.
    private class MixFrame(
        val samples: FloatArray,
        val receivedNs: Long,
        val consumed: AtomicBoolean = AtomicBoolean(false),
    )
    @Volatile private var liveMixWaveform: MixFrame? = null
    private val mixVisualBlocks = AtomicLong(0L)
    val liveMixVisualBlocks: Long get() = mixVisualBlocks.get()

    private fun currentLiveMix(): MixFrame? {
        if (!live || !enabled) return null
        val mix = liveMixWaveform ?: return null
        return mix.takeIf { System.nanoTime() - it.receivedNs <= 250_000_000L }
    }

    fun setLiveMixWaveform(samples: ByteArray?) {
        if (samples == null || samples.isEmpty() || !live || !enabled) {
            liveMixWaveform = null
            return
        }
        val converted = FloatArray(samples.size)
        for (i in samples.indices) {
            converted[i] = ((samples[i].toInt() and 0xff) - 128) / 128f
        }
        liveMixWaveform = MixFrame(converted, System.nanoTime())
    }

    @Volatile var live = false
        private set

    fun startLive(rate: Int, ch: Int) {
        liveMixWaveform = null
        mixVisualBlocks.set(0L)
        configure(rate, ch)
        live = true
        core.setPlaying(true)
    }

    fun stopLive() {
        live = false
        liveMixWaveform = null
        reset()
    }

    /** Analizador de la ventana; lee la mezcla global sin consumirla para MilkDrop. */
    fun sampleMono(out: FloatArray): Boolean {
        val mix = currentLiveMix()?.samples
        if (mix != null && out.isNotEmpty()) {
            val count = minOf(out.size, mix.size)
            val from = mix.size - count
            val offset = out.size - count
            if (offset > 0) out.fill(0f, 0, offset)
            mix.copyInto(out, offset, from, from + count)
            return count > 0
        }
        return core.sampleMono(out)
    }

    fun pushLive(buf: ShortArray, frames: Int) {
        if (!live || !enabled) return
        val outCh = core.channels
        val data = ShortArray(frames * outCh)
        for (f in 0 until frames) for (c in 0 until outCh) data[f * outCh + c] = buf[f * 2 + c.coerceAtMost(1)]
        val nowUs = System.nanoTime() / 1000
        core.addChunkLive(nowUs - frames * 1_000_000L / core.sampleRate, data, frames, nowUs)
    }

    /** Solo se copia audio mientras la pantalla de la app está a la vista (ahorra CPU en segundo plano). */
    @Volatile var enabled = true
        set(v) { field = v; if (!v) { liveMixWaveform = null; core.reset() } }

    /** Guarda un bloque PCM (16 bits o float) con la marca de tiempo de su primera muestra. */
    fun push(buf: ByteBuffer, encoding: Int, inChannels: Int, ptsUs: Long) {
        if (!enabled) return
        val b = buf.duplicate().order(ByteOrder.nativeOrder())
        val outCh = core.channels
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
        core.addChunk(ptsUs, data, frames)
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
