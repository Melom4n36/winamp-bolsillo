package mx.isma.winampbolsillo

import android.graphics.Canvas
import android.graphics.Paint
import mx.isma.winampbolsillo.AyudaControles.Ayuda
import mx.isma.winampbolsillo.AyudaControles.Etiqueta
import mx.isma.winampbolsillo.AyudaControles.Principal

/**
 * Dibuja las ayudas de [AyudaControles] sobre el lienzo de la ventana, en unidades del skin por la escala k.
 * Todo son rectángulos con una letra de 3×5 propia, así queda nítido a cualquier escala.
 */
class DibujoAyudas {
    private val p = Paint().apply { isAntiAlias = false }

    private fun caja(c: Canvas, k: Int, x: Float, y: Float, ancho: Float, alto: Float, color: Int) {
        p.color = color
        c.drawRect(x * k, y * k, (x + ancho) * k, (y + alto) * k, p)
    }

    /** Caja con borde de 0.75 unidades. */
    private fun placa(c: Canvas, k: Int, x: Float, y: Float, ancho: Float, alto: Float, fondo: Int, borde: Int) {
        caja(c, k, x, y, ancho, alto, borde)
        caja(c, k, x + 0.75f, y + 0.75f, ancho - 1.5f, alto - 1.5f, fondo)
    }

    private fun columnas(ch: Char) = (LETRAS[ch]?.length ?: 15) / 5

    /** Ancho de [s] con puntos de lado [px]; entre letras queda un punto. */
    private fun ancho(s: String, px: Float) = (s.sumOf { columnas(it) + 1 } - 1) * px

    private fun texto(c: Canvas, k: Int, s: String, x: Float, y: Float, color: Int, px: Float = 1f) {
        var cx = x
        for (ch in s) {
            val n = columnas(ch)
            LETRAS[ch]?.forEachIndexed { i, punto ->
                if (punto == '#') caja(c, k, cx + (i % n) * px, y + (i / n) * px, px, px, color)
            }
            cx += (n + 1) * px
        }
    }

    private fun centrado(c: Canvas, k: Int, s: String, cx: Float, y: Float, color: Int, px: Float = 1f) =
        texto(c, k, s, cx - ancho(s, px) / 2f, y, color, px)

    // ---------- Ventana principal ----------
    fun principal(c: Canvas, k: Int, a: Ayuda, eqAbierto: Boolean, plAbierta: Boolean, pulsado: String?) {
        boton(c, k, a, "EQ", 219, eqAbierto, pulsado == "eq")
        boton(c, k, a, "PL", 242, plAbierta, pulsado == "pl")
    }

    /** Botón de 23×12 en (x, 58). */
    private fun boton(c: Canvas, k: Int, a: Ayuda, rotulo: String, x: Int, activo: Boolean, pulsado: Boolean) {
        val cx = x + 11.5f
        when (a.principal) {
            Principal.NADA -> return
            Principal.CHIPS -> chip(c, k, a, rotulo, cx, activo, pulsado)
            Principal.CHIP_PL_ACTIVO -> if (rotulo == "PL" && activo) chip(c, k, a, rotulo, cx, true, pulsado)
            Principal.TEXTO_SI_APAGADO ->
                if (!activo && !pulsado) centrado(c, k, rotulo, cx, 61.5f, atenuar(a.acento))
            Principal.SUBRAYADO -> if (activo) {
                caja(c, k, x + 4f, 68.6f, 15f, 2.4f, a.fondo)
                caja(c, k, x + 5f, 69.1f, 13f, 1.4f, a.acento)
            }
            Principal.LINEA_AMBAR -> when {
                pulsado -> linea(c, k, x + 1.5f, 20f, AMBAR_CLARO, a.fondo)
                activo -> linea(c, k, x + 4f, 15f, AMBAR, a.fondo)
            }
        }
    }

    /** Raya de estado dentro del botón, bajo el rótulo, con borde oscuro para que no se funda con el arte. */
    private fun linea(c: Canvas, k: Int, x: Float, ancho: Float, color: Int, borde: Int) {
        caja(c, k, x, 66.6f, ancho, 2.8f, borde)
        caja(c, k, x + 0.7f, 67.2f, ancho - 1.4f, 1.6f, color)
    }

    private fun chip(c: Canvas, k: Int, a: Ayuda, rotulo: String, cx: Float, activo: Boolean, pulsado: Boolean) {
        val fondo = if (pulsado) a.acento else a.fondo
        val borde = if (activo || pulsado) a.acento else GRIS
        placa(c, k, cx - 7.5f, 59.5f, 15f, 9f, fondo, borde)
        val tinta = if (pulsado) a.fondo else if (activo) BLANCO else GRIS_CLARO
        centrado(c, k, rotulo, cx, 61.5f, tinta)
    }

    // ---------- Ventana del ecualizador ----------
    /** Panel de la gráfica; va antes de la línea del preamp y de la curva. */
    fun panelGrafica(c: Canvas, k: Int, a: Ayuda) {
        placa(c, k, 84.5f, 15.5f, 116f, 22f, a.fondo, atenuar(a.acento))
        caja(c, k, 86f, 26.25f, 113f, 0.5f, atenuar(a.acento)) // 0 dB
    }

    /** Carril del deslizador cuyo dibujo empieza en x (14×63 desde y=38). */
    fun guia(c: Canvas, k: Int, a: Ayuda, x: Int) {
        caja(c, k, x + 5.75f, 38.5f, 2.5f, 62f, a.fondo)
        caja(c, k, x + 6.5f, 39f, 1f, 61f, atenuar(a.acento))
    }

    /** Marca sobre la perilla (11×11 en x+1, y). */
    fun marca(c: Canvas, k: Int, a: Ayuda, x: Int, y: Int, arrastrando: Boolean) {
        placa(c, k, x + 0.5f, y + 2.75f, 12f, 5.5f, if (arrastrando) BLANCO else a.acento, a.fondo)
    }

    /** Contorno redondo alrededor de la perilla original (11×11 en x+1, y): conserva su forma y le da contraste. */
    fun aro(c: Canvas, k: Int, a: Ayuda, x: Int, y: Int, arrastrando: Boolean) {
        p.isAntiAlias = true
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.2f * k
        p.color = if (arrastrando) BLANCO else a.fondo
        c.drawCircle((x + 6.5f) * k, (y + 5.5f) * k, 5.2f * k, p)
        p.strokeWidth = 0.5f * k
        p.color = a.acento
        c.drawCircle((x + 6.5f) * k, (y + 5.5f) * k, 4.3f * k, p)
        p.style = Paint.Style.FILL
        p.isAntiAlias = false
    }

    /** Corchetes donde empieza y termina el recorrido, punto a punto entre ambos y una raya en 0 dB. */
    fun topes(c: Canvas, k: Int, a: Ayuda, x: Int) {
        corchete(c, k, a, x, 36f, 37.5f)   // +12 dB
        // −12 dB: por encima de la línea de suelo del dibujo (y≈101), para que no se confunda con ella.
        corchete(c, k, a, x, 98.5f, 96.5f)
        var y = 42f
        while (y < 96f) { caja(c, k, x + 6.5f, y, 1f, 1f, a.acento); y += 6f }
        caja(c, k, x + 4f, 69f, 6f, 1f, a.acento)   // 0 dB
    }

    private fun corchete(c: Canvas, k: Int, a: Ayuda, x: Int, barra: Float, patas: Float) {
        caja(c, k, x + 2f, barra, 10f, 1.5f, a.acento)
        caja(c, k, x + 2f, patas, 1f, 2f, a.acento)
        caja(c, k, x + 11f, patas, 1f, 2f, a.acento)
    }

    /** hp49g: las teclas con funciones de calculadora quedan de fondo; «+», «0» y «−» siguen como escala. */
    fun atenuarTeclas(c: Canvas, k: Int, x: Int) {
        caja(c, k, x.toFloat(), 50.5f, 14f, 12f, VELO_HP)
        caja(c, k, x.toFloat(), 75.5f, 14f, 12f, VELO_HP)
    }

    /** Tiñe y contornea la tecla que se mueve, para no confundirla con las fijas. */
    fun resaltar(c: Canvas, k: Int, a: Ayuda, x: Int, y: Int, arrastrando: Boolean) {
        caja(c, k, x + 1f, y.toFloat(), 11f, 11f, (a.acento and 0x00FFFFFF) or (0x66 shl 24))
        contorno(c, k, x + 0.25f, y - 0.75f, 12.5f, 12.5f, if (arrastrando) BLANCO else a.acento)
    }

    /** Necromech: baja la textura de la columna sin borrarla. */
    fun velo(c: Canvas, k: Int, a: Ayuda, x: Int) {
        caja(c, k, x.toFloat(), 38f, 14f, 63f, (a.fondo and 0x00FFFFFF) or (0x70 shl 24))
    }

    /** Aro fino alrededor de la perilla de Necromech: redondo, para no formar una cuadrícula sobre el dibujo orgánico. */
    fun contornoPerilla(c: Canvas, k: Int, x: Int, y: Int, arrastrando: Boolean) {
        p.isAntiAlias = true
        p.style = Paint.Style.STROKE
        p.strokeWidth = 0.9f * k
        p.color = if (arrastrando) BLANCO else METAL
        c.drawCircle((x + 6.5f) * k, (y + 5.5f) * k, 5.8f * k, p)
        p.style = Paint.Style.FILL
        p.isAntiAlias = false
    }

    /** Marca de 0 dB a ambos lados de la pista (centro de la perilla en posición neutra). */
    fun neutro(c: Canvas, k: Int, a: Ayuda, x: Int) {
        caja(c, k, x - 2f, 69f, 4f, 1f, a.acento)
        caja(c, k, x + 12f, 69f, 4f, 1f, a.acento)
    }

    fun contornoChip(c: Canvas, k: Int, a: Ayuda, x: Int, y: Int, arrastrando: Boolean) {
        contorno(c, k, x + 0.5f, y - 0.5f, 12f, 12f, if (arrastrando) BLANCO else a.acento)
    }

    private fun contorno(c: Canvas, k: Int, x: Float, y: Float, ancho: Float, alto: Float, color: Int) {
        caja(c, k, x, y, ancho, 1f, color)
        caja(c, k, x, y + alto - 1f, ancho, 1f, color)
        caja(c, k, x, y + 1f, 1f, alto - 2f, color)
        caja(c, k, x + ancho - 1f, y + 1f, 1f, alto - 2f, color)
    }

    fun bandas(c: Canvas, k: Int, a: Ayuda) {
        if (a.tira) caja(c, k, 80f, 105.5f, 192f, 7f, a.fondo) // tapa texto del arte que se cruzaría
        rotuloBanda(c, k, a, "PRE", 28f)
        BANDAS.forEachIndexed { i, s -> rotuloBanda(c, k, a, s, 85f + i * 18f) }
    }

    private fun rotuloBanda(c: Canvas, k: Int, a: Ayuda, s: String, cx: Float) {
        caja(c, k, cx - ancho(s, 1f) / 2f - 1f, 105.5f, ancho(s, 1f) + 2f, 7f, a.fondo)
        centrado(c, k, s, cx, 106.5f, BLANCO)
    }

    /** ON: dice si el ecualizador está procesando el sonido (no si la ventana está abierta). */
    fun botonOn(c: Canvas, k: Int, a: Ayuda, activo: Boolean, pulsado: Boolean) {
        val fondo = if (pulsado) atenuar(a.acento) else a.fondo
        val borde = if (activo) a.acento else GRIS
        val rotulo = if (activo) "ON" else "OFF"
        val luz = if (!activo) APAGADO else if (a.ledPropio) a.acento else VERDE
        val tinta = if (activo) BLANCO else GRIS_CLARO
        when (a.on) {
            Etiqueta.NINGUNA, Etiqueta.LEYENDA -> return
            Etiqueta.DEBAJO -> {
                placa(c, k, 15f, 30f, 24f, 8f, fondo, borde)
                caja(c, k, 17.5f, 32.5f, 3f, 3f, luz)
                texto(c, k, rotulo, 23f, 31.5f, tinta)
            }
            Etiqueta.ENCIMA -> {
                placa(c, k, 13f, 17f, 29f, 14f, fondo, borde)
                caja(c, k, 16f, 21.5f, 5f, 5f, luz)
                texto(c, k, rotulo, 23.5f, 20.75f, tinta, 1.3f)
            }
        }
    }

    fun botonPresets(c: Canvas, k: Int, a: Ayuda, pulsado: Boolean) {
        val fondo = if (pulsado) a.acento else a.fondo
        val tinta = if (pulsado) a.tintaPulsada ?: a.fondo else BLANCO
        val borde = if (pulsado) a.tintaPulsada ?: a.acento else a.acento
        when (a.presets) {
            Etiqueta.NINGUNA -> return
            Etiqueta.DEBAJO -> {
                placa(c, k, 223f, 30f, 32f, 8f, fondo, borde)
                centrado(c, k, "PRESETS", 239f, 31.5f, tinta)
            }
            Etiqueta.ENCIMA -> {
                placa(c, k, 216f, 17f, 46f, 14f, fondo, borde)
                centrado(c, k, "PRESETS", 239f, 20.75f, tinta, 1.3f)
            }
            // Leyenda sobre la tecla, como las funciones de una calculadora.
            Etiqueta.LEYENDA -> centrado(c, k, "PRESETS", 239f, 8.5f, if (pulsado) BLANCO else a.fondo)
        }
    }

    private fun atenuar(color: Int): Int {
        fun canal(d: Int) = (((color shr d) and 0xFF) * 6 / 10) shl d
        return (0xFF shl 24) or canal(16) or canal(8) or canal(0)
    }

    private companion object {
        val BLANCO = 0xFFFFFFFF.toInt()
        val GRIS = 0xFF8A8A8A.toInt()
        val AMBAR = 0xFFFFB01E.toInt()
        val AMBAR_CLARO = 0xFFFFE6A0.toInt()
        val GRIS_CLARO = 0xFFC4C4C4.toInt()
        val VERDE = 0xFF35F05A.toInt()
        val APAGADO = 0xFF3C4440.toInt()
        val METAL = 0xFFF2DCEC.toInt()
        const val VELO_HP = 0xB87A93AD.toInt() // azul grisáceo de la carcasa
        val BANDAS = listOf("60", "170", "310", "600", "1K", "3K", "6K", "12K", "14K", "16K")

        /** Cinco filas por letra, de tres puntos de ancho (la N usa cuatro para no verse como una U invertida). */
        val LETRAS: Map<Char, String> = mapOf(
            '0' to "####.##.##.####", '1' to ".#.##..#..#.###", '2' to "###..#####..###",
            '3' to "###..####..####", '4' to "#.##.####..#..#", '6' to "####..####.####",
            '7' to "###..#..#..#..#", 'E' to "####..##.#..###", 'F' to "####..##.#..#..",
            'K' to "#.##.###.#.##.#", 'L' to "#..#..#..#..###", 'N' to "#..###.##.###..##..#",
            'O' to "####.##.##.####", 'P' to "####.#####..#..", 'Q' to "####.##.####..#",
            'R' to "##.#.###.#.##.#", 'S' to "####..###..####", 'T' to "###.#..#..#..#.",
        )
    }
}
