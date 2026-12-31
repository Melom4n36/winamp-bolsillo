package mx.isma.winampbolsillo

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Ajustes del ecualizador de 10 bandas de Winamp, del preamp y del balance (compartidos con el servicio). */
object EqSettings {
    val FREQS = floatArrayOf(60f, 170f, 310f, 600f, 1000f, 3000f, 6000f, 12000f, 14000f, 16000f)
    const val MAX_DB = 12f

    @Volatile var enabled = false
    @Volatile var preampDb = 0f
    val gainsDb = FloatArray(10)
    /** -1 = solo izquierda, 0 = centro, 1 = solo derecha */
    @Volatile var balance = 0f
    /** Protección contra recorte. La cambia Ajustes; no mueve ningún deslizante. */
    @Volatile var protect = true
    const val KEY_PROTECT = "eqProtect"
    @Volatile var version = 0
        private set

    fun changed() { version++ }

    fun load(context: Context) {
        val p = context.getSharedPreferences("winamp", Context.MODE_PRIVATE)
        enabled = p.getBoolean("eqOn", false)
        preampDb = p.getFloat("eqPre", 0f)
        balance = p.getFloat("balance", 0f)
        protect = p.getBoolean(KEY_PROTECT, true)
        for (i in 0 until 10) gainsDb[i] = p.getFloat("eq$i", 0f)
        changed()
    }

    fun setProtection(context: Context, on: Boolean) {
        protect = on
        context.getSharedPreferences("winamp", Context.MODE_PRIVATE).edit().putBoolean(KEY_PROTECT, on).apply()
        changed()
    }

    fun save(context: Context) {
        val e = context.getSharedPreferences("winamp", Context.MODE_PRIVATE).edit()
        e.putBoolean("eqOn", enabled).putFloat("eqPre", preampDb).putFloat("balance", balance)
        for (i in 0 until 10) e.putFloat("eq$i", gainsDb[i])
        e.apply()
    }

    /** Elige un preset de fábrica. «Plano» además deja el preamp en 0: es la referencia neutra del ecualizador. */
    fun aplicarPreset(indice: Int) {
        val (nombre, g) = PRESETS[indice]
        for (i in 0 until 10) gainsDb[i] = g[i].coerceIn(-MAX_DB, MAX_DB)
        if (nombre == "Plano") preampDb = 0f
        enabled = true
        changed()
    }

    /**
     * Presets de fábrica de Kosmofonic (ya no siguen las curvas de Winamp/XMMS). Cada uno tiene una intención sonora
     * propia, con realces Y recortes para que se note el timbre y no solo el volumen: respuesta conjunta dentro de
     * ±6 dB y volumen estimado cercano a «Plano». Intenciones, curvas y medidas en docs/calibracion-eq.md.
     */
    val PRESETS: List<Pair<String, FloatArray>> = listOf(
        "Plano" to floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        "Clásica" to floatArrayOf(1.2f, 1.1f, 0.6f, 0.1f, -0.1f, 0f, -3.7f, -3.1f, -1.8f, -2.8f),
        "Club" to floatArrayOf(-1.8f, 1.8f, 3.5f, 3.3f, 2f, -0.8f, -2f, -2.1f, -2f, -1.8f),
        "Dance" to floatArrayOf(2f, 4.8f, 3.7f, -2f, -4.1f, -1.5f, 0.7f, 1.6f, 1.8f, 1.7f),
        "Bajos completos" to floatArrayOf(5.2f, 2.9f, 0.8f, -1.1f, -2f, -1.9f, -1.8f, -1.5f, -1.3f, -1.1f),
        "Bajos y agudos" to floatArrayOf(4.9f, 0.4f, -2.3f, -3.4f, -3f, -1.2f, 2.1f, 2.9f, 2.4f, 2.2f),
        "Agudos completos" to floatArrayOf(-5.3f, -4.2f, -4f, -2.7f, -0.9f, 0.9f, 2.4f, 2.7f, 2.5f, 2.2f),
        "Audífonos" to floatArrayOf(4f, 1f, 0.3f, 1f, -0.4f, -4.4f, -1.5f, 1.4f, 2.4f, 2.5f),
        "En vivo" to floatArrayOf(-5.4f, -1.9f, 1f, 3.3f, 3.5f, 1.5f, -0.9f, -2.1f, -2.3f, -2.2f),
        "Fiesta" to floatArrayOf(3.1f, 2.4f, 0.4f, -2.3f, -3f, -1.1f, 1.2f, 2.4f, 2.6f, 2.4f),
        "Pop" to floatArrayOf(-1.5f, -3f, -2.4f, 0f, 2.2f, 4.2f, 1.7f, -0.5f, -1.3f, -1.4f),
        "Reggae" to floatArrayOf(5.7f, 0.7f, -2.8f, -3.8f, -2.1f, 2.5f, -0.1f, -2.3f, -2.7f, -2.6f),
        "Rock" to floatArrayOf(2.7f, 1.4f, -1.2f, -4.1f, -2.6f, 4.2f, 2.5f, -0.2f, -1.3f, -1.5f),
        "Ska" to floatArrayOf(-5.4f, -3.5f, -2.1f, -1.2f, 0.5f, 3.4f, 2.5f, 1.1f, 0.5f, 0.2f),
        "Suave" to floatArrayOf(0.1f, -0.4f, 0.3f, 1.6f, 0.3f, -4.3f, -3.2f, -1.3f, -0.4f, -0.1f),
        "Rock suave" to floatArrayOf(-0.4f, 2.8f, 3f, 0.7f, -1.2f, -2.5f, -0.8f, 0.7f, 1.2f, 1.3f),
        "Techno" to floatArrayOf(5.4f, -1.3f, -3f, -1.1f, -1.5f, -4.7f, 1.9f, 3.1f, 2.2f, 2.3f),
    )
}

/**
 * Lo que está haciendo la protección, para mostrarlo en Ajustes. Se mide dentro del ecualizador (tras preamp,
 * ReplayGain, bandas y balance); no incluye el volumen de la app ni del teléfono, ni la captura de otra app.
 */
object ProtectionStatus {
    @Volatile var reductionDb = 0f
    /** La mayor desde que empezó la canción o se adelantó. */
    @Volatile var maxReductionDb = 0f
    /** Cuadros en que la señal pasaba del máximo digital ANTES de la protección, desde el mismo punto. */
    @Volatile var framesOver = 0L
    /** Cuadros que se cortaron en la SALIDA, desde el mismo punto. */
    @Volatile var framesClipped = 0L
    /** [System.nanoTime] del último bloque con algún corte en la salida (0 = ninguno). */
    @Volatile var clippedAt = 0L
    /** [System.nanoTime] de la última medida. */
    @Volatile var updatedAt = 0L

    fun reset() { reductionDb = 0f; maxReductionDb = 0f; framesOver = 0; framesClipped = 0; clippedAt = 0; updatedAt = 0 }

    private const val RECIENTE_NS = 2_000_000_000L

    /**
     * Texto de Ajustes. [now] es [System.nanoTime]. Separa lo que pasó antes de proteger, lo que se atenuó y lo que
     * se recortó en la salida; lo acumulado nunca se presenta como algo que esté pasando ahora.
     */
    fun describe(active: Boolean, now: Long): String {
        val estado = if (active) "Activa" else "Desactivada"
        val t = updatedAt
        if (t == 0L || now - t > RECIENTE_NS) return "$estado. Ahora no hay audio de Kosmofonic que medir."
        val exceso = if (framesOver > 0) "Antes de proteger, la señal pasó del máximo." else "Antes de proteger, no se ha detectado exceso."
        val atenuacion = "Atenuación ahora: ${db(reductionDb)} · la mayor: ${db(maxReductionDb)}."
        val recorte = when {
            framesClipped == 0L -> "No se ha recortado la salida."
            now - clippedAt <= RECIENTE_NS -> "La salida se recortó en los últimos 2 s."
            else -> "La salida se recortó antes, no en los últimos 2 s."
        }
        return "$estado. $atenuacion $exceso $recorte Medido desde que empezó la canción o se adelantó."
    }

    private fun db(v: Float) = String.format(java.util.Locale.US, "%.1f dB", v)
}

/**
 * Ecualizador de 10 bandas (filtros "peaking" de segundo orden), preamp, balance y protección contra recorte,
 * aplicado dentro de la cadena de audio de ExoPlayer. El cálculo está en [CadenaEq]. Si no hay nada que hacer
 * (EQ apagado, balance centrado y ReplayGain sin ganancia), solo copia el audio.
 */
@OptIn(UnstableApi::class)
class EqProcessor : BaseAudioProcessor() {
    private val chain = CadenaEq()
    private var rate = 0
    private var ch = 0
    private var enc = C.ENCODING_PCM_16BIT
    private var seenVersion = -1
    // Volumen parejo: etiquetas de la canción que viene (al configurar) y de la que suena (al reiniciar)
    private var pendingTags: ReplayGain.Tags? = null
    private var activeTags: ReplayGain.Tags? = null
    private var seenRgVersion = -1

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        // El formato nuevo entra en onFlush: lo que quede de la canción anterior se procesa todavía con el suyo.
        pendingTags = ReplayGain.incoming
        return inputAudioFormat
    }

    private fun update() {
        val v = EqSettings.version
        val rv = ReplayGain.version
        if (v == seenVersion && rv == seenRgVersion) return
        seenVersion = v
        seenRgVersion = rv
        chain.ajustar(
            EqSettings.enabled, EqSettings.preampDb, EqSettings.gainsDb, EqSettings.balance,
            ReplayGain.linear(activeTags), EqSettings.protect,
        )
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        update()
        val out = replaceOutputBuffer(size)
        if (chain.neutra) {
            out.put(inputBuffer)
            chain.copiadoSinProcesar()
        } else {
            inputBuffer.order(ByteOrder.nativeOrder())
            chain.procesar(inputBuffer, out, enc == C.ENCODING_PCM_FLOAT)
        }
        out.flip()
        ProtectionStatus.reductionDb = chain.aDb(chain.gananciaProteccion)
        ProtectionStatus.maxReductionDb = chain.aDb(chain.gananciaMinima)
        ProtectionStatus.framesOver = chain.cuadrosSobreTope
        val ahora = System.nanoTime()
        if (chain.cuadrosRecortados > ProtectionStatus.framesClipped) ProtectionStatus.clippedAt = ahora
        ProtectionStatus.framesClipped = chain.cuadrosRecortados
        ProtectionStatus.updatedAt = ahora
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        val f = inputAudioFormat
        enc = f.encoding
        // Aquí empieza la canción configurada (o se reanuda tras adelantar): memoria limpia y su ganancia ya
        if (f.sampleRate != rate || f.channelCount != ch) {
            rate = f.sampleRate; ch = f.channelCount
            chain.configurar(rate, ch)
        } else chain.reiniciar()
        activeTags = pendingTags
        seenVersion = -1
        ProtectionStatus.reset()
    }

    override fun onReset() {
        pendingTags = null
        activeTags = null
        seenVersion = -1
        rate = 0; ch = 0
    }
}
