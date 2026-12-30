package androidx.media3.common.audio

import java.nio.ByteBuffer
import java.nio.ByteOrder

interface AudioProcessor {
    class AudioFormat(val sampleRate: Int, val channelCount: Int, val encoding: Int)
    class StreamMetadata
    class UnhandledAudioFormatException(f: AudioFormat) : Exception("formato no admitido")
}

abstract class BaseAudioProcessor : AudioProcessor {
    private var pendiente = AudioProcessor.AudioFormat(0, 0, 0)
    protected var inputAudioFormat = AudioProcessor.AudioFormat(0, 0, 0)
        private set
    private var buffer: ByteBuffer = ByteBuffer.allocateDirect(0)
    private var salida: ByteBuffer = buffer

    fun configure(f: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat { pendiente = f; return onConfigure(f) }
    fun flush(m: AudioProcessor.StreamMetadata = AudioProcessor.StreamMetadata()) { salida = ByteBuffer.allocateDirect(0); inputAudioFormat = pendiente; onFlush(m) }
    fun reset() { flush(); buffer = ByteBuffer.allocateDirect(0); onReset() }
    fun getOutput(): ByteBuffer { val o = salida; salida = ByteBuffer.allocateDirect(0); return o }
    protected fun replaceOutputBuffer(n: Int): ByteBuffer {
        if (buffer.capacity() < n) buffer = ByteBuffer.allocateDirect(n).order(ByteOrder.nativeOrder()) else buffer.clear()
        salida = buffer
        return buffer
    }
    abstract fun queueInput(inputBuffer: ByteBuffer)
    protected open fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat = inputAudioFormat
    protected open fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {}
    protected open fun onReset() {}
}
