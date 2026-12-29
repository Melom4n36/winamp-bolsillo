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

    /** MilkDrop: muestras que ya sonaron desde la última llamada (consume). */
    fun drain(out: ShortArray): Int = core.drain(out)

    /** Analizador de la ventana (barras del skin): últimas out.size muestras mono, sin consumir ni depender de drain. */
    fun sampleMono(out: FloatArray): Boolean = core.sampleMono(out)

    // ---------- Modo "otra app": audio capturado en vivo, con reloj de tiempo real ----------
    // Fallback oficial de Visualizer(0): solo se ofrece al analizador de barras del skin.
    // Nunca se entrega a drain()/MilkDrop ni se persiste.
    @Volatile private var liveMixWaveform: FloatArray? = null

    fun setLiveMixWaveform(samples: ByteArray?) {
        if (samples == null) {
            liveMixWaveform = null
            return
        }
        val converted = FloatArray(samples.size)
        for (i in samples.indices) {
            converted[i] = ((samples[i].toInt() and 0xff) - 128) / 128f
        }
        liveMixWaveform = converted
    }

    @Volatile var live = false
        private set

    fun startLive(rate: Int, ch: Int) {
        liveMixWaveform = null
        configure(rate, ch)
        live = true
        core.setPlaying(true)
    }

    fun stopLive() {
        live = false
        liveMixWaveform = null
        reset()
    }

    /** sampleMono es exclusivo de las barras del skin; MilkDrop sigue leyendo PCM únicamente desde drain(). */
    fun sampleMono(out: FloatArray): Boolean {
        val mix = if (live && enabled) liveMixWaveform else null
        if (mix != null && out.isNotEmpty()) {
            val count = minOf(out.size, mix.size)
            val from = mix.size - count
            mix.copyInto(out, 0, from, from + count)
            if (count < out.size) out.fill(0f, count, out.size)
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
        set(v) { field = v; if (!v) core.reset() }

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
