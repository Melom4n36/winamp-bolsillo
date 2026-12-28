package mx.isma.winampbolsillo

import java.util.Locale
import kotlin.math.roundToInt

/** Geometría de las franjas EXP 63/64. La vista nativa usa estos mismos márgenes para el toque. */
internal object FranjaProgresoSpec {
    const val ANCHO = 275
    const val ALTO = 26
    const val MARGEN = 13
    const val MEDIO_THUMB = 10
    const val ESCALA = 4
    const val ANCHO_ATLAS = ANCHO * ESCALA
    const val ALTO_FILA = ALTO * ESCALA
    const val ALTO_ATLAS = ALTO_FILA * 3
    const val ANCHO_THUMB = MEDIO_THUMB * 2 * ESCALA

    private fun normalizar(nombre: String) =
        nombre.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    fun recurso(nombre: String): String? =
        if (BarraProgreso.usaBarraExterna(nombre)) "franjas_exp63/${normalizar(nombre)}.png" else null

    /** Las dos franjas nuevas conservan el ancho original de 29px de su sprite; las diez previas no cambian. */
    fun medioThumb(nombre: String): Float = when (normalizar(nombre)) {
        "bionicav2classicgreen", "snessimcitybyhankola" -> 14.5f
        else -> MEDIO_THUMB.toFloat()
    }

    fun margenPx(ancho: Int, medioThumb: Float = MEDIO_THUMB.toFloat()): Int {
        val margen = if (medioThumb > MEDIO_THUMB) 17 else MARGEN
        return (ancho.coerceAtLeast(0) * margen.toFloat() / ANCHO).roundToInt()
    }

    /** x en píxeles, idéntico al recorrido que usa SeekBar con padding simétrico. */
    fun centroPx(ancho: Int, fraccion: Float, medioThumb: Float = MEDIO_THUMB.toFloat()): Float {
        val w = ancho.coerceAtLeast(0)
        val m = margenPx(w, medioThumb)
        return m + (w - 2 * m).coerceAtLeast(0) * fraccion.coerceIn(0f, 1f)
    }
}
