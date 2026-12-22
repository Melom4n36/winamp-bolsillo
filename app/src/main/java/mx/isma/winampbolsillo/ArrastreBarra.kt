package mx.isma.winampbolsillo

/**
 * Gesto de la barra de posición. Lógica pura (sin Android) para probar en la JVM el inicio por zona, los límites y la
 * cancelación, además de la conversión de coordenadas (que vive en [GeometriaBarra]).
 *
 * La zona que INICIA el gesto es por skin y está acotada a la pista (ver [GeometriaBarra.enZonaPos]): tocar fuera de
 * la pista no busca. Una vez iniciado el arrastre, [mover] NO vuelve a exigir la zona y la fracción topa en 0/1, de
 * modo que **ambos extremos son alcanzables** aunque el dedo salga de la pista.
 */
class ArrastreBarra {
    /** Fracción actual del arrastre, o -1 si no hay arrastre en curso. */
    var fraccion = -1f
        private set

    val arrastrando: Boolean get() = fraccion >= 0f

    /** DOWN: inicia el gesto solo si (sx,sy) cae en la zona de la pista de la skin. Devuelve si inició. */
    fun inicio(nombre: String, sx: Float, sy: Float): Boolean {
        if (!GeometriaBarra.enZonaPos(nombre, sx, sy)) return false
        fraccion = GeometriaBarra.fraccionDeToque(nombre, sx)
        return true
    }

    /** MOVE: actualiza la fracción (con tope 0/1). No re-exige la zona, para poder arrastrar hasta los extremos. */
    fun mover(nombre: String, sx: Float) {
        if (arrastrando) fraccion = GeometriaBarra.fraccionDeToque(nombre, sx)
    }

    /** UP: devuelve la fracción final y termina el gesto (-1 si no había arrastre). */
    fun soltar(): Float {
        val f = fraccion
        fraccion = -1f
        return f
    }

    /** CANCEL: descarta el gesto sin buscar. */
    fun cancelar() {
        fraccion = -1f
    }
}
