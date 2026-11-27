package mx.isma.winampbolsillo

/**
 * Lector de los reportes de cierre nativo ("tombstones") que Android entrega desde la versión 12
 * a través de ApplicationExitInfo, en formato protobuf.
 *
 * Sigue el esquema oficial (AOSP system/core/debuggerd/proto/tombstone.proto) para quedarse solo
 * con lo útil: la señal, el hilo que falló con su pila numerada, un resumen de los demás hilos y
 * las últimas líneas del registro. Si el reporte no tiene la forma esperada, saca los textos
 * legibles que encuentre. Código puro de Kotlin: se prueba sin Android.
 */
object Tombstone {

    // Números de campo del esquema oficial
    private const val T_FINGERPRINT = 2
    private const val T_TIMESTAMP = 4
    private const val T_TID = 6
    private const val T_SIGNAL = 10
    private const val T_ABORT = 14
    private const val T_CAUSES = 15
    private const val T_THREADS = 16
    private const val T_LOGS = 18
    private const val SIG_NUMBER = 1
    private const val SIG_NAME = 2
    private const val SIG_CODE_NAME = 4
    private const val SIG_HAS_ADDR = 8
    private const val SIG_ADDR = 9
    private const val TH_ID = 1
    private const val TH_NAME = 2
    private const val TH_FRAMES = 4
    private const val FR_REL_PC = 1
    private const val FR_FUNCTION = 4
    private const val FR_OFFSET = 5
    private const val FR_FILE = 6
    private const val LOG_MESSAGES = 2
    private const val LM_PRIORITY = 4
    private const val LM_TAG = 5
    private const val LM_TEXT = 6

    /** Hilos de los que vale la pena ver la pila aunque no sean los que fallaron. */
    private val INTERESTING = listOf("GLThread", "ExoPlayer:Playb", "AudioTrack")

    /** Resumen de texto para el reporte que se comparte. */
    fun summary(bytes: ByteArray): String {
        if (bytes.isEmpty()) return "(el reporte nativo vino vacío)"
        return runCatching { structured(bytes) }.getOrNull()
            ?: ("(formato no reconocido; textos encontrados)\n" + strings(bytes).joinToString("\n"))
    }

    private fun structured(b: ByteArray): String? {
        val t = Msg.parse(b) ?: return null
        val tid = t.long(T_TID)?.toInt() ?: return null
        val threads = t.messages(T_THREADS).mapNotNull { it.message(2) } // map<uint32, Thread>: clave 1, valor 2
        val crashed = threads.firstOrNull { it.long(TH_ID)?.toInt() == tid } ?: return null

        val sb = StringBuilder()
        t.string(T_FINGERPRINT)?.let { sb.append("Sistema: ").append(it).append('\n') }
        t.string(T_TIMESTAMP)?.let { sb.append("Hora: ").append(it).append('\n') }
        t.message(T_SIGNAL)?.let { s ->
            sb.append("Señal: ").append(s.string(SIG_NAME) ?: "?")
                .append(" (").append(s.long(SIG_NUMBER) ?: "?").append(")")
            s.string(SIG_CODE_NAME)?.let { sb.append(", ").append(it) }
            if (s.long(SIG_HAS_ADDR) == 1L) sb.append(", dirección 0x").append(java.lang.Long.toHexString(s.long(SIG_ADDR) ?: 0))
            sb.append('\n')
        }
        t.string(T_ABORT)?.let { sb.append("Mensaje de aborto: ").append(it).append('\n') }
        t.messages(T_CAUSES).mapNotNull { it.string(1) }.forEach { sb.append("Causa probable: ").append(it).append('\n') }

        sb.append("\nHilo que falló: ").append(crashed.string(TH_NAME) ?: "?").append(" (").append(tid).append(")\n")
        appendFrames(sb, crashed, 40)

        val others = threads.filter { it !== crashed }
        for (th in others.filter { o -> INTERESTING.any { (o.string(TH_NAME) ?: "").startsWith(it) } }) {
            sb.append("\nHilo ").append(th.string(TH_NAME)).append(" en ese momento:\n")
            appendFrames(sb, th, 8)
        }
        sb.append("\nOtros hilos (").append(others.size).append("): ")
            .append(others.mapNotNull { it.string(TH_NAME) }.joinToString(", ")).append('\n')

        val logs = t.messages(T_LOGS).flatMap { it.messages(LOG_MESSAGES) }
        if (logs.isNotEmpty()) {
            sb.append("\nÚltimas líneas del registro:\n")
            for (m in logs.takeLast(40)) {
                val p = when (m.long(LM_PRIORITY)?.toInt()) { 2 -> "V"; 3 -> "D"; 4 -> "I"; 5 -> "W"; 6 -> "E"; 7 -> "F"; else -> "?" }
                sb.append(p).append('/').append(m.string(LM_TAG) ?: "").append(": ").append(m.string(LM_TEXT)?.trim() ?: "").append('\n')
            }
        }
        return sb.toString()
    }

    private fun appendFrames(sb: StringBuilder, thread: Msg, max: Int) {
        val frames = thread.messages(TH_FRAMES)
        frames.take(max).forEachIndexed { i, f ->
            val file = f.string(FR_FILE)?.let { shortFile(it) } ?: "?"
            val fn = f.string(FR_FUNCTION)
            sb.append("  #").append(i.toString().padStart(2, '0'))
                .append(" pc ").append(java.lang.Long.toHexString(f.long(FR_REL_PC) ?: 0).padStart(8, '0'))
                .append("  ").append(file)
            if (!fn.isNullOrEmpty()) sb.append(" (").append(fn).append('+').append(f.long(FR_OFFSET) ?: 0).append(')')
            sb.append('\n')
        }
        if (frames.size > max) sb.append("  … ").append(frames.size - max).append(" marcos más\n")
    }

    /** "/data/app/~~x==/com.kosmofonic.app-y==/base.apk!libpmbridge.so" → "libpmbridge.so (Kosmofonic)" */
    private fun shortFile(path: String): String {
        val name = path.substringAfterLast('!').substringAfterLast('/')
        return if (path.contains("com.kosmofonic.app")) "$name (Kosmofonic)" else name
    }

    // ---------- Respaldo: textos legibles sin esquema ----------

    /** Textos legibles del protobuf, sin repetir, en el orden en que aparecen. */
    fun strings(bytes: ByteArray, max: Int = 400): List<String> {
        val out = LinkedHashSet<String>()
        fun visit(m: Msg, depth: Int) {
            for ((_, v) in m.fields) {
                if (out.size >= max) return
                if (v !is ByteArray) continue
                val inner = if (depth < 12) Msg.parse(v) else null
                val before = out.size
                if (inner != null) visit(inner, depth + 1)
                if (out.size == before) asText(v)?.let { out.add(it) }
            }
        }
        Msg.parse(bytes)?.let { visit(it, 0) }
        if (out.isEmpty()) out.addAll(rawStrings(bytes, max))
        return out.toList()
    }

    private fun asText(b: ByteArray): String? {
        if (b.size < 2) return null
        for (x in b) {
            val c = x.toInt() and 0xFF
            if ((c < 0x20 && c != 9 && c != 10 && c != 13) || c == 0x7F) return null
        }
        val s = String(b, Charsets.UTF_8)
        if (s.contains('�')) return null
        return s.trim().takeIf { it.length >= 2 }
    }

    private fun rawStrings(b: ByteArray, max: Int): List<String> {
        val out = LinkedHashSet<String>()
        var start = -1
        for (i in 0..b.size) {
            val ok = i < b.size && (b[i].toInt() and 0xFF) in 0x20..0x7E
            if (ok && start < 0) start = i
            if (!ok && start >= 0) {
                if (i - start >= 4) out.add(String(b, start, i - start, Charsets.US_ASCII))
                start = -1
                if (out.size >= max) break
            }
        }
        return out.toList()
    }

    // ---------- Lector genérico del formato protobuf ----------

    /** Un mensaje: lista ordenada de (número de campo, valor). Valor = Long o ByteArray. */
    class Msg(val fields: List<Pair<Int, Any>>) {
        fun long(f: Int): Long? = fields.firstOrNull { it.first == f && it.second is Long }?.second as Long?
        fun bytes(f: Int): ByteArray? = fields.firstOrNull { it.first == f && it.second is ByteArray }?.second as ByteArray?
        fun string(f: Int): String? = bytes(f)?.let { String(it, Charsets.UTF_8) }?.takeIf { it.isNotEmpty() }
        fun message(f: Int): Msg? = bytes(f)?.let { parse(it) }
        fun messages(f: Int): List<Msg> = fields.filter { it.first == f && it.second is ByteArray }.mapNotNull { parse(it.second as ByteArray) }

        companion object {
            /** null si los bytes no forman un mensaje protobuf válido. */
            fun parse(b: ByteArray): Msg? {
                val out = ArrayList<Pair<Int, Any>>()
                var p = 0
                while (p < b.size) {
                    val (key, p1) = varint(b, p) ?: return null
                    val field = (key ushr 3).toInt()
                    if (field <= 0) return null
                    p = p1
                    when ((key and 7).toInt()) {
                        0 -> { val (v, p2) = varint(b, p) ?: return null; out.add(field to v); p = p2 }
                        1 -> { if (p + 8 > b.size) return null; out.add(field to le(b, p, 8)); p += 8 }
                        5 -> { if (p + 4 > b.size) return null; out.add(field to le(b, p, 4)); p += 4 }
                        2 -> {
                            val (len, p2) = varint(b, p) ?: return null
                            if (len < 0 || p2 + len > b.size) return null
                            out.add(field to b.copyOfRange(p2, (p2 + len).toInt()))
                            p = (p2 + len).toInt()
                        }
                        else -> return null
                    }
                }
                return Msg(out)
            }

            private fun varint(b: ByteArray, start: Int): Pair<Long, Int>? {
                var result = 0L
                var shift = 0
                var p = start
                while (p < b.size && shift < 64) {
                    val v = b[p].toInt() and 0xFF
                    result = result or ((v and 0x7F).toLong() shl shift)
                    p++
                    if (v and 0x80 == 0) return result to p
                    shift += 7
                }
                return null
            }

            private fun le(b: ByteArray, p: Int, n: Int): Long {
                var v = 0L
                for (i in n - 1 downTo 0) v = (v shl 8) or (b[p + i].toLong() and 0xFF)
                return v
            }
        }
    }
}
