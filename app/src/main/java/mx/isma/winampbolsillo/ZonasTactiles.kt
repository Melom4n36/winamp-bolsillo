package mx.isma.winampbolsillo

/**
 * Zonas táctiles de EQ, PL, ON y PRESETS, en unidades del skin (275×116). Lógica pura, probada en la JVM.
 *
 * El dibujo no cambia: solo crece la zona que responde. Arriba de EQ y PL solo está el indicador mono/estéreo (no se
 * toca) y el título termina en y=36; a la izquierda termina el balance (x=218); abajo empieza la barra de posición
 * (y=68), que conserva la prioridad en las dos filas compartidas.
 */
object ZonasTactiles {
    data class Zona(val x: Int, val y: Int, val ancho: Int, val alto: Int) {
        fun contiene(px: Float, py: Float) = px >= x && px < x + ancho && py >= y && py < y + alto
        fun solapa(o: Zona) = x < o.x + o.ancho && o.x < x + ancho && y < o.y + o.alto && o.y < y + alto
    }

    val EQ = Zona(218, 36, 24, 34)
    val PL = Zona(242, 36, 33, 34)

    // Ventana del ecualizador. ON y PRESETS llegan hasta donde empieza el dibujo de los deslizadores (y=38) y
    // tienen prioridad sobre el margen superior de su zona (y=34..38): así un rótulo nunca mueve una banda.
    val EQ_ON = Zona(0, 14, 40, 24)
    val EQ_PRESETS = Zona(200, 14, 75, 24)
    val EQ_CERRAR = Zona(244, 0, 31, 14)

    /** Botón de la ventana del ecualizador bajo el dedo, o nulo. */
    fun botonEq(x: Float, y: Float): String? = when {
        EQ_ON.contiene(x, y) -> "on"
        EQ_PRESETS.contiene(x, y) -> "presets"
        EQ_CERRAR.contiene(x, y) -> "close"
        else -> null
    }
}
