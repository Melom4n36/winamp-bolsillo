package mx.isma.winampbolsillo

/**
 * Geometría del mapa de radio (lógica pura). Los contornos salen de Natural Earth (dominio público) vía world-atlas;
 * los genera tools/generar-mapa.js. Proyección plana: x = (longitud + 180) · 10, y = (90 − latitud) · 10.
 * Es solo para elegir país: no afirma fronteras ni coordenadas de ninguna emisora.
 */
class MapaMundi(val paises: List<Pais>) {

    class Pais(val codigo: String, val anillos: List<IntArray>) {
        /** Caja de cada anillo: izquierda, arriba, derecha, abajo. */
        val cajas: List<IntArray> = anillos.map { a ->
            var i = Int.MAX_VALUE; var t = Int.MAX_VALUE; var d = Int.MIN_VALUE; var b = Int.MIN_VALUE
            for (k in a.indices step 2) {
                i = minOf(i, a[k]); d = maxOf(d, a[k]); t = minOf(t, a[k + 1]); b = maxOf(b, a[k + 1])
            }
            intArrayOf(i, t, d, b)
        }
    }

    /**
     * El país tocado en ([x], [y]). Si hay varios (un país dentro del contorno de otro), gana el más pequeño. Si no cae
     * dentro de ninguno, se acepta el de contorno más cercano a menos de [margen] (costas e islas diminutas); null si no hay.
     */
    fun paisEn(x: Float, y: Float, margen: Float = 0f): String? {
        var mejor: String? = null; var area = Long.MAX_VALUE
        for (p in paises) for ((n, a) in p.anillos.withIndex()) {
            val c = p.cajas[n]
            if (x < c[0] || x > c[2] || y < c[1] || y > c[3] || !dentro(a, x, y)) continue
            val s = (c[2] - c[0]).toLong() * (c[3] - c[1])
            if (s < area) { area = s; mejor = p.codigo }
        }
        if (mejor != null || margen <= 0f) return mejor
        var distancia = margen * margen
        for (p in paises) for ((n, a) in p.anillos.withIndex()) {
            // La caja solo descarta: cubre mucho mar y parte de los vecinos, así que no sirve para elegir.
            val c = p.cajas[n]
            if (x < c[0] - margen || x > c[2] + margen || y < c[1] - margen || y > c[3] + margen) continue
            val d = alContorno(a, x, y)
            if (d <= distancia) { distancia = d; mejor = p.codigo }
        }
        return mejor
    }

    /** Distancia al cuadrado hasta el lado más cercano del anillo. */
    private fun alContorno(a: IntArray, x: Float, y: Float): Float {
        var menor = Float.MAX_VALUE
        var j = a.size - 2
        for (i in a.indices step 2) {
            val ax = a[j].toFloat(); val ay = a[j + 1].toFloat()
            val bx = a[i] - ax; val by = a[i + 1] - ay
            val largo = bx * bx + by * by
            val t = if (largo == 0f) 0f else (((x - ax) * bx + (y - ay) * by) / largo).coerceIn(0f, 1f)
            val dx = x - ax - t * bx; val dy = y - ay - t * by
            menor = minOf(menor, dx * dx + dy * dy)
            j = i
        }
        return menor
    }

    private fun dentro(a: IntArray, x: Float, y: Float): Boolean {
        var impar = false
        var j = a.size - 2
        for (i in a.indices step 2) {
            val yi = a[i + 1]; val yj = a[j + 1]
            if ((yi > y) != (yj > y) && x < (a[j] - a[i]) * (y - yi) / (yj - yi) + a[i]) impar = !impar
            j = i
        }
        return impar
    }

    companion object {
        const val ANCHO = 3600f
        const val ALTO = 1800f

        /** Una línea por país: «MX|x,y x,y …;x,y …». Las líneas o anillos mal formados se ignoran. */
        fun leer(texto: String) = MapaMundi(texto.lineSequence().mapNotNull { l ->
            val codigo = l.substringBefore('|', "")
            if (codigo.length != 2) return@mapNotNull null
            val anillos = l.substringAfter('|').split(';').mapNotNull { anillo ->
                val n = anillo.split(' ', ',').map { it.toIntOrNull() ?: return@mapNotNull null }
                if (n.size < 6 || n.size % 2 != 0) null else n.toIntArray()
            }
            if (anillos.isEmpty()) null else Pais(codigo, anillos)
        }.toList())
    }
}
