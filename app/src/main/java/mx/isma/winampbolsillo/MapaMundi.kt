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
     * dentro de ninguno, se acepta uno cuya caja quede a menos de [margen] (islas diminutas); null si no hay.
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
        for (p in paises) for (c in p.cajas) {
            val dx = maxOf(c[0] - x, 0f, x - c[2]); val dy = maxOf(c[1] - y, 0f, y - c[3])
            if (dx * dx + dy * dy <= distancia) { distancia = dx * dx + dy * dy; mejor = p.codigo }
        }
        return mejor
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
