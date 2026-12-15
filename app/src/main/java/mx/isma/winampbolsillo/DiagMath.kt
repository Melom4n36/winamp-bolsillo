package mx.isma.winampbolsillo

/**
 * Lógica pura del diagnóstico (sin Android): percentiles, anillo de muestras, histograma,
 * categorías del APK y un escritor de JSON. Todo esto se prueba en JVM (DiagMathTest).
 */
object DiagMath {

    /** Percentil por interpolación lineal. `sorted` debe venir ordenado de menor a mayor. Vacío → NaN. */
    fun percentile(sorted: FloatArray, p: Double): Float {
        if (sorted.isEmpty()) return Float.NaN
        if (sorted.size == 1) return sorted[0]
        val pos = (p / 100.0).coerceIn(0.0, 1.0) * (sorted.size - 1)
        val lo = pos.toInt()
        val hi = minOf(lo + 1, sorted.size - 1)
        val frac = (pos - lo).toFloat()
        return sorted[lo] + (sorted[hi] - sorted[lo]) * frac
    }

    /** Resumen estadístico de una lista de valores (no hace falta que venga ordenada). */
    fun summary(values: FloatArray): Map<String, Any?> {
        if (values.isEmpty()) return mapOf("n" to 0)
        val s = values.copyOf().also { it.sort() }
        var sum = 0.0
        for (v in s) sum += v
        return linkedMapOf(
            "n" to s.size,
            "min" to r2(s.first()),
            "media" to r2((sum / s.size).toFloat()),
            "p50" to r2(percentile(s, 50.0)),
            "p90" to r2(percentile(s, 90.0)),
            "p95" to r2(percentile(s, 95.0)),
            "p99" to r2(percentile(s, 99.0)),
            "max" to r2(s.last()),
        )
    }

    /** Redondea a 2 decimales (NaN e infinitos se quedan igual; el JSON los escribe como null). */
    fun r2(v: Float): Float = if (v.isNaN() || v.isInfinite()) v else Math.round(v * 100f) / 100f

    /**
     * Anillo de tamaño fijo con un solo escritor (el hilo que mide) y lectores ocasionales.
     * No usa candados: una lectura que coincida con una escritura puede ver una muestra a medias,
     * lo cual es aceptable para estadísticas.
     */
    class FloatRing(private val cap: Int) {
        private val buf = FloatArray(cap)
        @Volatile private var n = 0L
        fun add(v: Float) { val i = n; buf[(i % cap).toInt()] = v; n = i + 1 }
        val total: Long get() = n
        fun snapshot(): FloatArray = buf.copyOf(minOf(n, cap.toLong()).toInt())
        fun clear() { n = 0L }
    }

    /** Histograma con límites ascendentes: "<a", "a-b", …, ">=z". */
    class Histogram(private val bounds: FloatArray) {
        private val counts = LongArray(bounds.size + 1)
        fun add(v: Float) {
            var i = 0
            while (i < bounds.size && v >= bounds[i]) i++
            counts[i]++
        }
        fun clear() { java.util.Arrays.fill(counts, 0L) }
        fun toMap(): Map<String, Long> {
            val out = LinkedHashMap<String, Long>()
            for (i in counts.indices) {
                val label = when (i) {
                    0 -> "<" + fmt(bounds[0])
                    bounds.size -> ">=" + fmt(bounds[bounds.size - 1])
                    else -> fmt(bounds[i - 1]) + "-" + fmt(bounds[i])
                }
                out[label] = counts[i]
            }
            return out
        }
        private fun fmt(b: Float) = if (b == b.toInt().toFloat()) b.toInt().toString() else b.toString()
    }

    /** A qué categoría de peso pertenece un archivo del APK. */
    fun apkCategory(name: String): String = when {
        name.startsWith("lib/") -> "bibliotecas_nativas"
        name.startsWith("assets/skins_bundled/") -> "skins"
        name.startsWith("assets/presets") -> "presets_cream_of_the_crop"
        name.startsWith("assets/miwinamp") -> "presets_kosmofonic"
        name.startsWith("assets/textures/") -> "texturas"
        name.startsWith("assets/") -> "assets_otros"
        !name.contains('/') && name.endsWith(".dex") -> "codigo_dex"
        name.startsWith("res/") || name == "resources.arsc" -> "recursos"
        name.startsWith("META-INF/") -> "firma_y_metadatos"
        else -> "otros"
    }
}

/** Escritor de JSON mínimo (el de Android, org.json, no existe en las pruebas JVM). */
object Json {
    /** Texto que ya es JSON válido y se inserta tal cual. */
    class Raw(val text: String)

    fun quote(s: String): String {
        val sb = StringBuilder(s.length + 2).append('"')
        for (ch in s) when {
            ch == '"' -> sb.append("\\\"")
            ch == '\\' -> sb.append("\\\\")
            ch == '\n' -> sb.append("\\n")
            ch == '\r' -> sb.append("\\r")
            ch == '\t' -> sb.append("\\t")
            ch.code < 0x20 -> sb.append(String.format("\\u%04x", ch.code))
            else -> sb.append(ch)
        }
        return sb.append('"').toString()
    }

    fun toJson(v: Any?, pretty: Boolean = true): String = StringBuilder().also { write(it, v, pretty, 0) }.toString()

    private fun nl(sb: StringBuilder, pretty: Boolean, depth: Int) {
        if (!pretty) return
        sb.append('\n')
        repeat(depth) { sb.append("  ") }
    }

    private fun write(sb: StringBuilder, v: Any?, pretty: Boolean, depth: Int) {
        when (v) {
            null -> sb.append("null")
            is Raw -> sb.append(v.text)
            is String -> sb.append(quote(v))
            is Boolean -> sb.append(v.toString())
            is Float -> sb.append(if (v.isNaN() || v.isInfinite()) "null" else v.toString())
            is Double -> sb.append(if (v.isNaN() || v.isInfinite()) "null" else v.toString())
            is Number -> sb.append(v.toString())
            is FloatArray -> write(sb, v.toList(), pretty, depth)
            is Map<*, *> -> {
                if (v.isEmpty()) { sb.append("{}"); return }
                sb.append('{')
                var first = true
                for ((k, value) in v) {
                    if (!first) sb.append(',')
                    first = false
                    nl(sb, pretty, depth + 1)
                    sb.append(quote(k.toString())).append(if (pretty) ": " else ":")
                    write(sb, value, pretty, depth + 1)
                }
                nl(sb, pretty, depth)
                sb.append('}')
            }
            is Iterable<*> -> {
                val items = v.toList()
                if (items.isEmpty()) { sb.append("[]"); return }
                sb.append('[')
                var first = true
                for (it in items) {
                    if (!first) sb.append(',')
                    first = false
                    nl(sb, pretty, depth + 1)
                    write(sb, it, pretty, depth + 1)
                }
                nl(sb, pretty, depth)
                sb.append(']')
            }
            else -> sb.append(quote(v.toString()))
        }
    }
}
