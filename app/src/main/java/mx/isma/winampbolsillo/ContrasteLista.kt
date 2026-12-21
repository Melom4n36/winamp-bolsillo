package mx.isma.winampbolsillo

import kotlin.math.pow

/** Ajusta solamente los colores de texto que no se distinguen sobre su fondo. */
internal object ContrasteLista {
    private fun channel(c: Int): Double {
        val x = c / 255.0
        return if (x <= 0.04045) x / 12.92 else ((x + 0.055) / 1.055).pow(2.4)
    }

    private fun luminancia(c: Int) = 0.2126 * channel(c ushr 16 and 255) +
        0.7152 * channel(c ushr 8 and 255) + 0.0722 * channel(c and 255)

    fun relacion(texto: Int, fondo: Int): Double {
        val a = luminancia(texto)
        val b = luminancia(fondo)
        return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
    }

    fun legible(texto: Int, fondo: Int, minimo: Double = 4.5): Int {
        val original = texto or 0xff000000.toInt()
        if (relacion(original, fondo) >= minimo) return original
        val blanco = 0xffffffff.toInt()
        val negro = 0xff000000.toInt()
        val destino = if (relacion(blanco, fondo) >= relacion(negro, fondo)) blanco else negro
        var bajo = 0
        var alto = 255
        fun mezclar(paso: Int): Int {
            fun c(desplazamiento: Int): Int {
                val a = original ushr desplazamiento and 255
                val b = destino ushr desplazamiento and 255
                return (a * (255 - paso) + b * paso + 127) / 255
            }
            return 0xff000000.toInt() or (c(16) shl 16) or (c(8) shl 8) or c(0)
        }
        while (bajo < alto) {
            val medio = (bajo + alto) / 2
            if (relacion(mezclar(medio), fondo) >= minimo) alto = medio else bajo = medio + 1
        }
        return mezclar(alto)
    }
}
