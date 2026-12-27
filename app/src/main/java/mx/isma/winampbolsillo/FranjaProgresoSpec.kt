package mx.isma.winampbolsillo

import java.util.Locale
import kotlin.math.roundToInt

/** Geometría de las diez franjas EXP 63. La vista nativa usa estos mismos márgenes para el toque. */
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

    fun margenPx(ancho: Int): Int =
        (ancho.coerceAtLeast(0) * MARGEN.toFloat() / ANCHO).roundToInt()

    /** x en píxeles, idéntico al recorrido que usa SeekBar con padding simétrico. */
    fun centroPx(ancho: Int, fraccion: Float): Float {
        val w = ancho.coerceAtLeast(0)
        val m = margenPx(w)
        return m + (w - 2 * m).coerceAtLeast(0) * fraccion.coerceIn(0f, 1f)
    }
}
