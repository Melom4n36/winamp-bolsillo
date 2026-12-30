package mx.isma.winampbolsillo

import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin

/**
 * El cálculo del ecualizador, sin Android ni Media3: preamp y ReplayGain → 10 filtros → balance → protección → tope.
 *
 * PROTECCIÓN CONTRA RECORTE: limitador de pico sin anticipación (latencia cero). Mira la señal YA COMBINADA de cada
 * cuadro (todos los canales) y, solo si pasaría del máximo digital, baja la ganancia lo justo en ese mismo cuadro; la
 * sostiene mientras la señal siga llegando ahí y la devuelve poco a poco. Si nada pasa del máximo, la salida es
 * idéntica a la de sin protección. La ganancia es común a los canales para no mover la imagen estéreo.
 *
 * Límites: el primer frente de cada pico MÁS ALTO que los anteriores queda plano (como un recorte) porque no hay
 * anticipación; la ganancia que cambia puede oírse como «bombeo»; no mide picos entre muestras (true peak) ni nada
 * que ocurra después de este procesador.
 *
 * No asigna memoria en [procesar]. Los coeficientes se recalculan cada [TRAMO] cuadros solo mientras algo se mueve.
 */
class CadenaEq {
    companion object {
        const val BANDAS = 10
        private const val TRAMO = 32
        private const val RAMPA_S = 0.010f       // preamp, ReplayGain y balance al mover un control
        private const val RAMPA_BANDA_S = 0.020f // bandas (presets, EQ encendido/apagado)
        private const val SOSTEN_S = 0.050f
        private const val REGRESO_TAU_S = 1.000f
        private const val PASO_MINIMO = 0.000001f
        private const val APAGADO_S = 0.030f     // al desactivar la protección, la ganancia vuelve a 1
        private const val TOPE_ENTRADA = 16f     // una muestra flotante más allá de ±16 (+24 dB) no es audio válido
    }

    private var tasa = 44100
    private var canales = 2

    // Coeficientes normalizados por banda: b0, b1, b2, a1, a2
    private val coef = Array(BANDAS) { FloatArray(5) }
    private val activa = BooleanArray(BANDAS)
    private var estado = Array(2) { Array(BANDAS) { FloatArray(4) } } // x1, x2, y1, y2
    private var cuadro = FloatArray(2)

    private val dbMeta = FloatArray(BANDAS)
    private val dbAhora = FloatArray(BANDAS)
    private val dbPaso = FloatArray(BANDAS)
    private var tramosBanda = 0
    private var reloj = 0

    private var preMeta = 1f; private var glMeta = 1f; private var grMeta = 1f
    private var pre = 1f; private var gl = 1f; private var gr = 1f
    private var prePaso = 0f; private var glPaso = 0f; private var grPaso = 0f
    private var cuadrosRampa = 0

    private var proteger = true
    private var ganancia = 1f
    private var sosten = 0
    private var pasoApagado = 0f

    /** El siguiente [ajustar] entra de golpe (canción nueva o tras adelantar), sin rampa. */
    private var alInicio = true
    /** Tras copiar audio sin procesar, la memoria de los filtros no corresponde a la señal. */
    private var historiaVieja = false

    /** Ganancia que aplica ahora la protección (1 = nada). */
    val gananciaProteccion: Float get() = ganancia
    /** La menor desde el último [reiniciar]. */
    var gananciaMinima = 1f
        private set
    /** Cuadros desde el último [reiniciar] en los que la cadena pasaba del máximo (con o sin protección). */
    var cuadrosSobreTope = 0L
        private set
    /** Cuadros desde el último [reiniciar] que de verdad se cortaron al escribir la salida. */
    var cuadrosRecortados = 0L
        private set

    /** Nada que hacer: se puede copiar el audio tal cual. */
    val neutra: Boolean
        get() = preMeta == 1f && glMeta == 1f && grMeta == 1f && pre == 1f && gl == 1f && gr == 1f && ganancia == 1f &&
            tramosBanda == 0 && activa.none { it }

    fun configurar(tasaHz: Int, numCanales: Int) {
        tasa = tasaHz.coerceAtLeast(1)
        canales = numCanales.coerceAtLeast(1)
        estado = Array(canales) { Array(BANDAS) { FloatArray(4) } }
        cuadro = FloatArray(canales)
        reiniciar()
    }

    fun reiniciar() {
        for (c in estado) for (s in c) s.fill(0f)
        ganancia = 1f; sosten = 0; pasoApagado = 0f
        gananciaMinima = 1f; cuadrosSobreTope = 0; cuadrosRecortados = 0
        reloj = 0
        alInicio = true
        historiaVieja = false
    }

    /** Valores fuera de lo que permiten los controles (respaldo alterado, NaN) se acotan; no se guardan de vuelta. */
    private fun db(v: Float) = if (v.isFinite()) v.coerceIn(-EqSettings.MAX_DB, EqSettings.MAX_DB) else 0f

    fun ajustar(eqEncendido: Boolean, preampDb: Float, gananciasDb: FloatArray, balance: Float, replayGain: Float, proteccion: Boolean) {
        val rg = if (replayGain.isFinite() && replayGain >= 0f) replayGain else 1f
        val nPre = (if (eqEncendido) 10f.pow(db(preampDb) / 20f) else 1f) * rg
        val b = if (balance.isFinite()) balance.coerceIn(-1f, 1f) else 0f
        val nGl = if (b > 0) 1f - b else 1f
        val nGr = if (b < 0) 1f + b else 1f
        var cambianBandas = false
        for (i in 0 until BANDAS) {
            var g = if (eqEncendido) db(gananciasDb[i]) else 0f
            if (abs(g) <= 0.05f || EqSettings.FREQS[i] >= tasa * 0.45f) g = 0f
            if (g != dbMeta[i] || alInicio) { dbMeta[i] = g; cambianBandas = true }
        }
        val cambiaNivel = alInicio || nPre != preMeta || nGl != glMeta || nGr != grMeta
        preMeta = nPre; glMeta = nGl; grMeta = nGr
        if (proteccion != proteger || alInicio) {
            proteger = proteccion
            pasoApagado = if (proteccion) 0f else (1f - ganancia) / (APAGADO_S * tasa)
        }
        if (alInicio) {
            alInicio = false
            pre = preMeta; gl = glMeta; gr = grMeta; cuadrosRampa = 0
            tramosBanda = 0
            for (i in 0 until BANDAS) { dbAhora[i] = dbMeta[i]; activa[i] = dbAhora[i] != 0f; if (activa[i]) calcular(i) }
            return
        }
        if (cambiaNivel) {
            cuadrosRampa = (RAMPA_S * tasa).toInt().coerceAtLeast(1)
            prePaso = (preMeta - pre) / cuadrosRampa
            glPaso = (glMeta - gl) / cuadrosRampa
            grPaso = (grMeta - gr) / cuadrosRampa
        }
        if (cambianBandas) {
            tramosBanda = (RAMPA_BANDA_S * tasa / TRAMO).toInt().coerceAtLeast(1)
            for (i in 0 until BANDAS) dbPaso[i] = (dbMeta[i] - dbAhora[i]) / tramosBanda
            reloj = 0
        }
    }

    private fun calcular(i: Int) {
        val a = 10.0.pow(dbAhora[i] / 40.0)
        val w0 = 2 * PI * EqSettings.FREQS[i] / tasa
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

    private fun avanzarBandas() {
        tramosBanda--
        for (i in 0 until BANDAS) {
            if (dbPaso[i] == 0f) continue
            dbAhora[i] = if (tramosBanda == 0) dbMeta[i] else dbAhora[i] + dbPaso[i]
            if (tramosBanda == 0) dbPaso[i] = 0f
            // Una banda que llega a 0 dB sale de la cadena; en 0 dB el filtro ya no cambia la señal.
            activa[i] = tramosBanda > 0 || dbAhora[i] != 0f
            if (activa[i]) calcular(i)
        }
    }

    /** El audio se copió sin pasar por aquí. */
    fun copiadoSinProcesar() { historiaVieja = true }

    fun procesar(entrada: ByteBuffer, salida: ByteBuffer, flotante: Boolean) {
        val bytes = if (flotante) 4 else 2
        val sostenCuadros = (SOSTEN_S * tasa).toInt()
        val regreso = 1f - exp(-1f / (REGRESO_TAU_S * tasa))
        while (entrada.remaining() >= bytes) {
            if (tramosBanda > 0 && reloj++ % TRAMO == 0) avanzarBandas()
            if (cuadrosRampa > 0) {
                cuadrosRampa--
                if (cuadrosRampa == 0) { pre = preMeta; gl = glMeta; gr = grMeta }
                else { pre += prePaso; gl += glPaso; gr += grPaso }
            }
            var n = 0
            var pico = 0f
            while (n < canales && entrada.remaining() >= bytes) {
                var x = if (flotante) entrada.float else entrada.short / 32768f
                if (flotante && !(x > -TOPE_ENTRADA && x < TOPE_ENTRADA)) {
                    x = if (x.isNaN() || x.isInfinite()) 0f else if (x > 0) TOPE_ENTRADA else -TOPE_ENTRADA
                }
                x *= pre
                val st = estado[n]
                if (historiaVieja) for (s in st) s.fill(x)
                for (i in 0 until BANDAS) {
                    val s = st[i]
                    if (!activa[i]) {
                        // La banda apagada «ve pasar» la señal: al encenderse no arranca con memoria vieja ni en cero.
                        s[1] = s[0]; s[0] = x; s[3] = s[2]; s[2] = x
                        continue
                    }
                    val k = coef[i]
                    val y = k[0] * x + k[1] * s[0] + k[2] * s[1] - k[3] * s[2] - k[4] * s[3]
                    s[1] = s[0]; s[0] = x; s[3] = s[2]; s[2] = y
                    x = y
                }
                if (canales >= 2) x *= if (n == 0) gl else if (n == 1) gr else 1f
                cuadro[n] = x
                val m = abs(x)
                if (m > pico) pico = m
                n++
            }
            historiaVieja = false
            // Un par de millonésimas por encima es redondeo, no exceso.
            if (pico > 1.000002f) cuadrosSobreTope++
            if (proteger) {
                val necesaria = if (pico > 1f) 1f / pico else 1f
                if (necesaria < ganancia) { ganancia = necesaria; sosten = sostenCuadros }
                else if (pico > 1f && necesaria <= ganancia * 1.005f) sosten = sostenCuadros
                else if (sosten > 0) sosten--
                else if (ganancia < 1f) {
                    // Paso mínimo: cerca de 1 el incremento sería menor que la precisión de Float y nunca llegaría.
                    ganancia = minOf(necesaria, ganancia + maxOf((1f - ganancia) * regreso, PASO_MINIMO))
                    if (ganancia > 0.999f && necesaria == 1f) ganancia = 1f // 0.009 dB
                }
                if (ganancia < gananciaMinima) gananciaMinima = ganancia
            } else if (ganancia < 1f) {
                ganancia = if (pasoApagado > 0f) minOf(1f, ganancia + pasoApagado) else 1f
            }
            if (pico * ganancia > 1.000002f) cuadrosRecortados++
            for (c in 0 until n) {
                val x = (cuadro[c] * ganancia).coerceIn(-1f, 1f)
                if (flotante) salida.putFloat(x) else salida.putShort((x * 32767f).toInt().toShort())
            }
        }
    }

    /** Atenuación en dB (positiva) que representa una ganancia. */
    fun aDb(g: Float): Float = if (g >= 1f) 0f else -20f * log10(g.coerceAtLeast(1e-4f))
}
