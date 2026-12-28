package mx.isma.winampbolsillo

import java.util.Locale
import kotlin.math.roundToInt

/**
 * Geometría de la barra de progreso de la ventana principal. Lógica pura (sin Android) para probar en la JVM.
 *
 * El sprite de la perilla mide 29×10 y se copia del posbar (x248 normal, x278 pulsado). Dos cosas no son constantes
 * entre skins y, si se ignoran, el indicador deja de coincidir con la pista o con el toque:
 *
 *  1. El TRAMO visible de pista dentro del fondo no siempre va de 0 a 248. En Music Forever la pista morada con
 *     ranura blanca empieza en x91; a su izquierda hay un panel gris decorativo. Si la perilla recorre todo el
 *     fondo, en el inicio cae sobre ese panel gris, fuera de la pista (lo que se vio en Android, EXP 60).
 *  2. La FIGURA visible dentro del sprite de 29px no siempre ocupa los 29 ni está centrada. La bola de fuego de
 *     Mario mide 8px pegada a la izquierda del sprite; una marca de recorrido centrada en el sprite queda despegada
 *     de la figura.
 *
 * Esta clase unifica DIBUJO, LÍNEA de recorrido y ZONA TÁCTIL en una sola geometría por skin, de modo que las tres
 * coincidan por construcción. Para las skins estándar (tramo completo, figura de 29px centrada) devuelve exactamente
 * la geometría anterior, así que no cambia su comportamiento.
 *
 * Coordenadas: "fondo" = 0..248 (ancho del posbar); la ventana añade [OFF]=16 a la izquierda. La perilla se dibuja a
 * y=72 dentro de la ventana.
 *
 * Valores por skin MEDIDOS sobre el recurso (evidencia: recurso leído, no probado aún en Android).
 */
internal object GeometriaBarra {
    const val OFF = 16            // x de ventana donde empieza el fondo del posbar
    const val ANCHO_FONDO = 248   // ancho del fondo del posbar
    const val ANCHO_SPRITE = 29   // ancho del sprite de la perilla

    // Zona que INICIA el gesto de búsqueda (coords de ventana). Por skin: acotada a la pista con una tolerancia
    // cómoda a cada lado, para que tocar fuera de la pista (p. ej. el panel gris de Music Forever) NO empiece una
    // búsqueda. Una vez iniciado el arrastre, el movimiento NO re-exige la zona (fraccionDeToque topa en 0/1), así
    // ambos extremos siguen siendo alcanzables aunque el dedo salga de la pista.
    const val TOQUE_Y = 68        // y de inicio de la zona (algo por encima del posbar: el dedo es grande)
    const val TOQUE_ALTO = 16
    const val TOQUE_MARGEN = 14   // tolerancia a cada lado de la pista
    const val TOQUE_X_MIN = 10    // límites generales para no invadir otros controles
    const val TOQUE_X_MAX = 270

    /** Tramo visible de pista dentro del fondo (izq..der, en 0..248). Por defecto, todo el fondo. */
    data class Tramo(val izq: Int, val der: Int)

    /** Figura visible de la perilla dentro del sprite de 29px: desplazamiento a la izquierda, ancho y centro vertical. */
    data class Figura(val offIzq: Int, val ancho: Int, val centroY: Float = 5f)

    // Solo skins cuya pista no ocupa todo el fondo (medido por color sobre el recurso).
    private val tramos = mapOf(
        "musicforever" to Tramo(96, 247), // ranura efectiva: ventana x112..263; no el borde del panel x107
        "newidea3alienmetalloid" to Tramo(3, 247), // carril metálico: ventana x19..263
        "sfcommandskin" to Tramo(4, 224) // campo despejado de POSBAR: ventana x20..240; deja fuera la galaxia
    )

    // Solo skins cuya figura de perilla no ocupa los 29px centrados (medido sobre el sprite del posbar).
    private val figuras = mapOf(
        "marioampdx" to Figura(1, 8, 5.5f), // bola de fuego: posbar x249..256 (offset 1, ancho 8)
        "musicforever" to Figura(0, 29, 4.5f), // ranura oscura en y76..78
        "newidea3alienmetalloid" to Figura(0, 29, 5.5f), // canal oscuro bajo el labio cromado
        "sfcommandskin" to Figura(0, 29, 5f)
    )

    private fun norm(n: String) = n.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    fun tramo(nombre: String): Tramo = tramos[norm(nombre)] ?: Tramo(0, ANCHO_FONDO)
    fun figura(nombre: String): Figura = figuras[norm(nombre)] ?: Figura(0, ANCHO_SPRITE)

    /**
     * Recorrido del sprite: su esquina izquierda va de `tramo.izq` a `tramo.izq + recorrido` conforme f va de 0 a 1.
     * Se mide con el ancho del SPRITE (29), no con el de la figura, para que el sprite nunca se salga del tramo ni se
     * pinte fuera de la ventana del posbar.
     */
    fun recorrido(nombre: String): Int {
        val t = tramo(nombre)
        return ((t.der - t.izq) - ANCHO_SPRITE).coerceAtLeast(0)
    }

    /** x de ventana de la esquina izquierda del sprite al dibujar, dado f. Dibujo y toque comparten esta geometría. */
    fun perillaX(nombre: String, f: Float): Int =
        OFF + tramo(nombre).izq + (f.coerceIn(0f, 1f) * recorrido(nombre)).roundToInt()

    /** Centro de la FIGURA visible, en coords de ventana, dado f (para centrar el hueco de la marca de recorrido). */
    fun centroFigura(nombre: String, f: Float): Float {
        val fig = figura(nombre)
        return OFF + tramo(nombre).izq + fig.offIzq + fig.ancho / 2f + f.coerceIn(0f, 1f) * recorrido(nombre)
    }

    /** Extremo izquierdo del recorrido del centro de la figura (f=0): inicio de la línea de recorrido. */
    fun centroIzq(nombre: String): Float = centroFigura(nombre, 0f)

    /** Extremo derecho del recorrido del centro de la figura (f=1): fin de la línea de recorrido. */
    fun centroDer(nombre: String): Float = centroFigura(nombre, 1f)

    /** Medio ancho del hueco de la marca: medio ancho de la figura + margen, para que la línea nunca toque la figura. */
    fun huecoMedio(nombre: String): Float = figura(nombre).ancho / 2f + 2.5f

    /** y de ventana del centro de la perilla (72 = inicio del posbar en la ventana). */
    fun centroY(nombre: String): Float = 72f + figura(nombre).centroY

    /**
     * Fracción (0..1) a partir de un toque en [sx] (coords de ventana). Invierte [centroFigura], de modo que el punto
     * tocado se mapea al mismo sitio donde se dibuja la figura: el dibujo coincide con el toque. Fuera del tramo, se
     * acota a 0/1 (toque cómodo a lo ancho de la barra, pero la perilla permanece dentro de la pista).
     */
    fun fraccionDeToque(nombre: String, sx: Float): Float {
        val r = recorrido(nombre)
        if (r <= 0) return 0f
        return ((sx - centroIzq(nombre)) / r).coerceIn(0f, 1f)
    }

    /** Los tres carriles reforzados tienen una zona acotada, sin invadir volumen/balance (terminan y=70). */
    private fun margen(nombre: String): Int = if (BarraProgreso.carrilReforzado(nombre) != null) 5 else TOQUE_MARGEN
    private fun inicioY(nombre: String): Int = if (BarraProgreso.carrilReforzado(nombre) != null) 70 else TOQUE_Y

    /** Borde izquierdo de la zona de inicio del gesto (ventana), acotado a los límites generales. */
    fun zonaX0(nombre: String): Int = (OFF + tramo(nombre).izq - margen(nombre)).coerceIn(TOQUE_X_MIN, TOQUE_X_MAX)
    /** Borde derecho (exclusivo) de la zona de inicio del gesto (ventana). */
    fun zonaX1(nombre: String): Int = (OFF + tramo(nombre).der + margen(nombre)).coerceIn(TOQUE_X_MIN, TOQUE_X_MAX)

    /** ¿Un toque en (sx,sy) de ventana debe INICIAR el gesto de búsqueda de esta skin? Zona acotada a la pista. */
    fun enZonaPos(nombre: String, sx: Float, sy: Float): Boolean =
        sx >= zonaX0(nombre) && sx < zonaX1(nombre) && sy >= inicioY(nombre) && sy < TOQUE_Y + TOQUE_ALTO
}
