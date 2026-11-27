package mx.isma.winampbolsillo

/**
 * Lector mínimo de los reportes de cierre nativo ("tombstones") que Android entrega desde la
 * versión 12 a través de ApplicationExitInfo, en formato protobuf.
 *
 * No necesita el esquema: recorre el protobuf y saca los textos legibles en orden (señal,
 * mensaje de aborto, nombres de funciones y de bibliotecas de la pila). Es suficiente para saber
 * en qué parte de MilkDrop ocurrió el cierre. Código puro de Kotlin: se prueba sin Android.
 */
object Tombstone {

    /** Textos legibles del protobuf, sin repetir, en el orden en que aparecen. */
    fun strings(bytes: ByteArray, max: Int = 400): List<String> {
        val out = LinkedHashSet<String>()
        if (!walk(bytes, 0, bytes.size, 0, out, max) || out.isEmpty()) out.addAll(rawStrings(bytes, max))
        return out.toList()
    }

    /** Resumen de texto para el reporte que se comparte. */
    fun summary(bytes: ByteArray): String {
        val s = strings(bytes)
        if (s.isEmpty()) return "(el reporte nativo vino vacío o en un formato desconocido)"
        return s.joinToString("\n")
    }

    /** Respaldo si el protobuf no se pudo recorrer: tramos imprimibles de 4+ caracteres (como `strings`). */
    private fun rawStrings(b: ByteArray, max: Int): List<String> {
        val out = LinkedHashSet<String>()
        var start = -1
        for (i in 0..b.size) {
            val c = if (i < b.size) b[i].toInt() and 0xFF else 0
            val ok = c in 0x20..0x7E
            if (ok && start < 0) start = i
            if (!ok && start >= 0) {
                if (i - start >= 4) out.add(String(b, start, i - start, Charsets.US_ASCII))
                start = -1
                if (out.size >= max) break
            }
        }
        return out.toList()
    }

    // ---------- Recorrido del formato protobuf ----------

    /** Devuelve false si el bloque no es un mensaje protobuf válido. */
    private fun walk(b: ByteArray, from: Int, to: Int, depth: Int, out: MutableSet<String>, max: Int): Boolean {
        if (depth > 12) return false
        var p = from
        val found = ArrayList<String>()
        while (p < to) {
            val (key, p1) = varint(b, p, to) ?: return false
            p = p1
            val field = (key ushr 3).toInt()
            if (field == 0) return false
            when ((key and 7).toInt()) {
                0 -> p = varint(b, p, to)?.second ?: return false
                1 -> { p += 8; if (p > to) return false }
                5 -> { p += 4; if (p > to) return false }
                2 -> {
                    val (len, p2) = varint(b, p, to) ?: return false
                    if (len < 0 || p2 + len > to) return false
                    val start = p2
                    val end = (p2 + len).toInt()
                    // Primero se prueba como mensaje anidado; si no da textos, se lee como texto.
                    val inner = LinkedHashSet<String>()
                    if (walk(b, start, end, depth + 1, inner, max) && inner.isNotEmpty()) found.addAll(inner)
                    else asText(b, start, end)?.let { found.add(it) }
                    p = end
                }
                else -> return false
            }
        }
        for (s in found) { if (out.size >= max) break; out.add(s) }
        return true
    }

    private fun varint(b: ByteArray, start: Int, to: Int): Pair<Long, Int>? {
        var result = 0L
        var shift = 0
        var p = start
        while (p < to && shift < 64) {
            val v = b[p].toInt() and 0xFF
            result = result or ((v and 0x7F).toLong() shl shift)
            p++
            if (v and 0x80 == 0) return result to p
            shift += 7
        }
        return null
    }

    /** Texto si los bytes son UTF-8 imprimible (al menos 2 caracteres); si no, null. */
    private fun asText(b: ByteArray, start: Int, end: Int): String? {
        if (end - start < 2) return null
        for (i in start until end) {
            val c = b[i].toInt() and 0xFF
            if (c < 0x20 && c != 9 && c != 10 && c != 13) return null
            if (c == 0x7F) return null
        }
        val s = runCatching { String(b, start, end - start, Charsets.UTF_8) }.getOrNull() ?: return null
        if (s.contains('\uFFFD')) return null
        return s.trim().takeIf { it.length >= 2 }
    }
}
