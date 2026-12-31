package mx.isma.winampbolsillo

import java.util.Locale
import kotlin.math.abs

/**
 * Qué preset muestra el selector como elegido. No se guarda una marca aparte: se comparan los ajustes que están
 * sonando con los de fábrica, así un deslizador movido a mano deja de contar como preset. No cambia nada del EQ.
 */
object PresetActual {
    private const val TOLERANCIA = 0.01f

    /** Índice en [EqSettings.PRESETS], o -1 si las bandas no coinciden con ninguno (ajuste manual). */
    fun indice(bandas: FloatArray, preampDb: Float): Int = EqSettings.PRESETS.indexOfFirst { (nombre, g) ->
        g.indices.all { abs(bandas[it] - g[it]) < TOLERANCIA } &&
            // «Plano» también fija el preamp en 0: con el preamp movido ya no es la referencia neutra.
            (nombre != "Plano" || abs(preampDb) < TOLERANCIA)
    }

    /** Título del selector: el estado real, incluidos el preamp movido y el EQ apagado. */
    fun titulo(bandas: FloatArray, preampDb: Float, activado: Boolean): String {
        val i = indice(bandas, preampDb)
        val partes = mutableListOf(if (i >= 0) "Preset: ${EqSettings.PRESETS[i].first}" else "Ajuste manual")
        if (abs(preampDb) >= 0.05f) partes += String.format(Locale.US, "preamp %+.1f dB", preampDb)
        if (!activado) partes += "EQ apagado"
        return partes.joinToString(" · ")
    }
}
