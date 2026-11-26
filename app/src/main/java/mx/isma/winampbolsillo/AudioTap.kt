package mx.isma.winampbolsillo

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Copia el audio que está sonando (PCM) para que MilkDrop lo dibuje.
 * Lo llena el hilo de audio de ExoPlayer; lo vacía el hilo de OpenGL en cada cuadro.
 * No necesita permiso de micrófono: el audio sale directo del reproductor.
 */
@OptIn(UnstableApi::class)
object AudioTap : TeeAudioProcessor.AudioBufferSink {
    private const val CAPACITY = 48000 * 2 // ~0.5 s estéreo
    private val ring = ShortArray(CAPACITY)
    private var writePos = 0
    private var available = 0
    private val lock = Any()

    @Volatile var channels: Int = 2
        private set
    @Volatile private var encoding: Int = C.ENCODING_PCM_16BIT

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        synchronized(lock) {
            channels = if (channelCount >= 2) 2 else 1
            this.encoding = encoding
            channelsIn = channelCount
            writePos = 0
            available = 0
        }
    }

    @Volatile private var channelsIn: Int = 2

    override fun handleBuffer(buffer: ByteBuffer) {
        val b = buffer.duplicate().order(ByteOrder.nativeOrder())
        val inCh = channelsIn.coerceAtLeast(1)
        val outCh = channels
        synchronized(lock) {
            when (encoding) {
                C.ENCODING_PCM_16BIT -> {
                    val sb = b.asShortBuffer()
                    val frames = sb.remaining() / inCh
                    for (f in 0 until frames) {
                        for (c in 0 until outCh) put(sb.get(f * inCh + c))
                    }
                }
                C.ENCODING_PCM_FLOAT -> {
                    val fb = b.asFloatBuffer()
                    val frames = fb.remaining() / inCh
                    for (f in 0 until frames) {
                        for (c in 0 until outCh) {
                            val v = (fb.get(f * inCh + c) * 32767f).coerceIn(-32768f, 32767f)
                            put(v.toInt().toShort())
                        }
                    }
                }
                else -> Unit // otros formatos: MilkDrop se queda sin datos, no truena
            }
        }
    }

    private fun put(s: Short) {
        ring[writePos] = s
        writePos = (writePos + 1) % CAPACITY
        if (available < CAPACITY) available++
    }

    /** Copia hasta out.size muestras (intercaladas) a out. Devuelve el número de cuadros. */
    fun drain(out: ShortArray): Int {
        synchronized(lock) {
            val ch = channels
            val n = minOf(available, out.size) / ch * ch
            if (n == 0) return 0
            var read = (writePos - available + CAPACITY) % CAPACITY
            for (i in 0 until n) {
                out[i] = ring[read]
                read = (read + 1) % CAPACITY
            }
            available -= n
            return n / ch
        }
    }
}
