package mx.isma.winampbolsillo

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/** Ajustes del ecualizador de 10 bandas de Winamp, del preamp y del balance (compartidos con el servicio). */
object EqSettings {
    val FREQS = floatArrayOf(60f, 170f, 310f, 600f, 1000f, 3000f, 6000f, 12000f, 14000f, 16000f)
    const val MAX_DB = 12f

    @Volatile var enabled = false
    @Volatile var preampDb = 0f
    val gainsDb = FloatArray(10)
    /** -1 = solo izquierda, 0 = centro, 1 = solo derecha */
    @Volatile var balance = 0f
    @Volatile var version = 0
        private set

    fun changed() { version++ }

    fun load(context: Context) {
        val p = context.getSharedPreferences("winamp", Context.MODE_PRIVATE)
        enabled = p.getBoolean("eqOn", false)
        preampDb = p.getFloat("eqPre", 0f)
        balance = p.getFloat("balance", 0f)
        for (i in 0 until 10) gainsDb[i] = p.getFloat("eq$i", 0f)
        changed()
    }

    fun save(context: Context) {
        val e = context.getSharedPreferences("winamp", Context.MODE_PRIVATE).edit()
        e.putBoolean("eqOn", enabled).putFloat("eqPre", preampDb).putFloat("balance", balance)
        for (i in 0 until 10) e.putFloat("eq$i", gainsDb[i])
        e.apply()
    }

    /** Presets clásicos (los mismos valores que traían Winamp/XMMS), en dB. */
    val PRESETS: List<Pair<String, FloatArray>> = listOf(
        "Plano" to floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        "Clásica" to floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, -7.2f, -7.2f, -7.2f, -9.6f),
        "Club" to floatArrayOf(0f, 0f, 8f, 5.6f, 5.6f, 5.6f, 3.2f, 0f, 0f, 0f),
        "Dance" to floatArrayOf(9.6f, 7.2f, 2.4f, 0f, 0f, -5.6f, -7.2f, -7.2f, 0f, 0f),
        "Bajos completos" to floatArrayOf(-8f, 9.6f, 9.6f, 5.6f, 1.6f, -4f, -8f, -10.4f, -11.2f, -11.2f),
        "Bajos y agudos" to floatArrayOf(7.2f, 5.6f, 0f, -7.2f, -4.8f, 1.6f, 8f, 11.2f, 12f, 12f),
        "Agudos completos" to floatArrayOf(-9.6f, -9.6f, -9.6f, -4f, 2.4f, 11.2f, 12f, 12f, 12f, 12f),
        "Audífonos" to floatArrayOf(4.8f, 11.2f, 5.6f, -3.2f, -2.4f, 1.6f, 4.8f, 9.6f, 12f, 12f),
        "En vivo" to floatArrayOf(-4.8f, 0f, 4f, 5.6f, 5.6f, 5.6f, 4f, 2.4f, 2.4f, 2.4f),
        "Fiesta" to floatArrayOf(7.2f, 7.2f, 0f, 0f, 0f, 0f, 0f, 0f, 7.2f, 7.2f),
        "Pop" to floatArrayOf(-1.6f, 4.8f, 7.2f, 8f, 5.6f, 0f, -2.4f, -2.4f, -1.6f, -1.6f),
        "Reggae" to floatArrayOf(0f, 0f, 0f, -5.6f, 0f, 6.4f, 6.4f, 0f, 0f, 0f),
        "Rock" to floatArrayOf(8f, 4.8f, -5.6f, -8f, -3.2f, 4f, 8.8f, 11.2f, 11.2f, 11.2f),
        "Ska" to floatArrayOf(-2.4f, -4.8f, -4f, 0f, 4f, 5.6f, 8.8f, 9.6f, 11.2f, 9.6f),
        "Suave" to floatArrayOf(4.8f, 1.6f, 0f, -2.4f, 0f, 4f, 8f, 9.6f, 11.2f, 12f),
        "Rock suave" to floatArrayOf(4f, 4f, 2.4f, 0f, -4f, -5.6f, -3.2f, 0f, 2.4f, 8.8f),
        "Techno" to floatArrayOf(8f, 5.6f, 0f, -5.6f, -4.8f, 0f, 8f, 9.6f, 9.6f, 8.8f),
    )
}

/**
 * Ecualizador de 10 bandas (filtros "peaking" de segundo orden), preamp y balance,
 * aplicado dentro de la cadena de audio de ExoPlayer. Si está apagado y el balance está
 * centrado, solo copia el audio (gasto casi nulo).
 */
@OptIn(UnstableApi::class)
class EqProcessor : BaseAudioProcessor() {
    private var rate = 44100
    private var ch = 2
    private var enc = C.ENCODING_PCM_16BIT
    private var seenVersion = -1

    // Coeficientes normalizados por banda: b0, b1, b2, a1, a2
    private val coef = Array(10) { FloatArray(5) }
    private val activeBand = BooleanArray(10)
    // Estado por canal y banda: x1, x2, y1, y2
    private var state = Array(2) { Array(10) { FloatArray(4) } }
    private var pre = 1f
    private var gl = 1f
    private var gr = 1f
    private var bypass = true
    // Volumen parejo: etiquetas de la canción que viene (al configurar) y de la que suena (al reiniciar)
    private var pendingTags: ReplayGain.Tags? = null
    private var activeTags: ReplayGain.Tags? = null
    private var seenRgVersion = -1
    private var rg = 1f

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        rate = inputAudioFormat.sampleRate
        ch = inputAudioFormat.channelCount
        enc = inputAudioFormat.encoding
        state = Array(ch.coerceAtLeast(1)) { Array(10) { FloatArray(4) } }
        seenVersion = -1
        pendingTags = ReplayGain.incoming
        return inputAudioFormat
    }

    private fun update() {
        val v = EqSettings.version
        val rv = ReplayGain.version
        if (v == seenVersion && rv == seenRgVersion) return
        seenVersion = v
        seenRgVersion = rv
        rg = ReplayGain.linear(activeTags)
        val on = EqSettings.enabled
        pre = (if (on) 10f.pow(EqSettings.preampDb / 20f) else 1f) * rg
        val b = EqSettings.balance.coerceIn(-1f, 1f)
        gl = if (b > 0) 1f - b else 1f
        gr = if (b < 0) 1f + b else 1f
        var anyBand = false
        for (i in 0 until 10) {
            val g = if (on) EqSettings.gainsDb[i] else 0f
            val f = EqSettings.FREQS[i]
            activeBand[i] = kotlin.math.abs(g) > 0.05f && f < rate * 0.45f
            if (!activeBand[i]) continue
            anyBand = true
            val a = 10.0.pow(g / 40.0)
            val w0 = 2 * PI * f / rate
            val alpha = sin(w0) / (2 * 1.41)
            val cw = cos(w0)
            val a0 = 1 + alpha / a
            val c = coef[i]
            c[0] = ((1 + alpha * a) / a0).toFloat()
            c[1] = (-2 * cw / a0).toFloat()
            c[2] = ((1 - alpha * a) / a0).toFloat()
            c[3] = (-2 * cw / a0).toFloat()
            c[4] = ((1 - alpha / a) / a0).toFloat()
        }
        bypass = !anyBand && pre == 1f && gl == 1f && gr == 1f
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        update()
        val out = replaceOutputBuffer(size)
        if (bypass) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        inputBuffer.order(ByteOrder.nativeOrder())
        val float = enc == C.ENCODING_PCM_FLOAT
        var c = 0
        while (inputBuffer.hasRemaining()) {
            var x = if (float) inputBuffer.float else inputBuffer.short / 32768f
            x *= pre
            val st = state[c.coerceAtMost(state.size - 1)]
            for (i in 0 until 10) {
                if (!activeBand[i]) continue
                val k = coef[i]
                val s = st[i]
                val y = k[0] * x + k[1] * s[0] + k[2] * s[1] - k[3] * s[2] - k[4] * s[3]
                s[1] = s[0]; s[0] = x; s[3] = s[2]; s[2] = y
                x = y
            }
            if (ch >= 2) x *= if (c == 0) gl else if (c == 1) gr else 1f
            x = x.coerceIn(-1f, 1f)
            if (float) out.putFloat(x) else out.putShort((x * 32767f).toInt().toShort())
            c = (c + 1) % ch
        }
        out.flip()
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        for (chState in state) for (s in chState) s.fill(0f)
        // Aquí empieza la canción configurada (o se reanuda tras adelantar): su ganancia entra ya
        activeTags = pendingTags
        seenRgVersion = -1
    }

    override fun onReset() {
        pendingTags = null
        activeTags = null
        seenRgVersion = -1
    }
}
