package mx.isma.winampbolsillo

import java.io.InputStream
import java.text.Normalizer

/*
 * Listas en CSV (exportar e importar), lógica PURA. No exporta rutas ni direcciones internas: solo el nombre del archivo
 * y los datos que se conocen. Lo importado usa el mismo reconocedor que M3U ([ImportacionLista]).
 */

object CsvLista {
    val COLUMNAS = listOf("posicion", "archivo", "titulo", "artista", "duracion_ms", "tamano_bytes", "huella_parcial")

    /**
     * Una hoja de cálculo ejecuta como fórmula lo que empieza con estos signos. Se antepone un apóstrofo (y también a lo
     * que ya parecía protegido, para que la vuelta sea exacta). Los espacios delante no lo evitan: hay hojas que los
     * recortan al abrir.
     */
    private val FORMULA = Regex("^'*[ \u00A0\u2000-\u200B\u3000\uFEFF]*[=+\\-@\t\r\n\uFF1D\uFF0B\uFF0D\uFF20]")
    fun protegido(s: String) = if (FORMULA.containsMatchIn(s)) "'$s" else s
    fun desprotegido(s: String) = if (s.startsWith("'") && FORMULA.containsMatchIn(s)) s.substring(1) else s

    fun celda(s: String): String {
        val p = protegido(s)
        val comillas = p.any { it in ",;\"\n\r\t" } || p.startsWith(" ") || p.endsWith(" ")
        return if (comillas) "\"" + p.replace("\"", "\"\"") + "\"" else p
    }

    private fun texto(s: String?): String =
        s?.map { if (it.isISOControl() && it !in "\t\r\n") ' ' else it }?.joinToString("").orEmpty()

    fun preparar(doc: PlaylistDoc, nombreDe: (String) -> String? = { null }, conocidos: (String) -> TrackMeta? = { null }): ExportacionCsv {
        val s = StringBuilder("\uFEFF").append(COLUMNAS.joinToString(",")).append("\r\n")
        var sinNombre = 0
        for ((i, uri) in doc.uris.withIndex()) {
            val m = PlaylistCodec.metaAt(doc, i)
            val c = conocidos(uri)
            val nombre = m.nombre ?: if (uri.startsWith("content://")) nombreDe(uri) else null
            if (nombre == null) sinNombre++
            val celdas = listOf(
                (i + 1).toString(), celda(texto(nombre)), celda(texto(m.titulo ?: c?.titulo)), celda(texto(m.artista ?: c?.artista)),
                (m.duracionMs ?: c?.duracionMs)?.takeIf { it > 0 }?.toString().orEmpty(),
                m.bytes?.takeIf { it >= 0 }?.toString().orEmpty(), celda(texto(m.huella)),
            )
            s.append(celdas.joinToString(",")).append("\r\n")
        }
        val bytes = s.toString().toByteArray(Charsets.UTF_8)
        val problema = runCatching { LectorCsv.leer(bytes.inputStream()) }.exceptionOrNull()?.message
        return ExportacionCsv(bytes, doc.uris.size, sinNombre, problema)
    }
}

class ExportacionCsv(override val bytes: ByteArray, val total: Int, val sinNombre: Int, val noReimportable: String?) : ListaExportable {
    override fun resumen(): String {
        val s = StringBuilder("$total entradas, en su orden, con las repetidas y las que no se encuentran.\n")
        s.append("\nLleva nombre de archivo, título, artista, duración, tamaño y huella parcial cuando se conocen; lo demás queda vacío. No lleva rutas.")
        if (sinNombre > 0) s.append("\n\nSin nombre de archivo conocido: $sinNombre.")
        if (noReimportable != null) s.append("\n\nKosmofonic no podrá volver a importar este archivo: $noReimportable")
        return s.toString()
    }
}

class Csv(
    val entradas: List<EntradaImportada>,
    /** Encabezado del archivo → para qué se usa, en el orden del archivo. */
    val reconocidas: List<Pair<String, String>>,
    val ignoradas: List<String>,
    val separador: Char,
    val avisos: List<String>,
) {
    val repetidas: Int get() = entradas.size - entradas.map { it.original }.toSet().size

    /** Lo que se muestra ANTES de confirmar. */
    fun explicacion(): String {
        val s = StringBuilder("Separador: ").append(when (separador) { ';' -> "punto y coma"; '\t' -> "tabulador"; else -> "coma" })
        s.append("\n\nColumnas reconocidas:\n")
        for ((h, uso) in reconocidas) s.append("• «").append(InformeRestauracion.limpiar(h)).append("» → ").append(uso).append('\n')
        if (ignoradas.isNotEmpty()) s.append("Columnas que no se usan: ").append(ignoradas.joinToString { "«${InformeRestauracion.limpiar(it)}»" }).append('\n')
        s.append("\nEntradas: ").append(entradas.size)
        if (repetidas > 0) s.append("\nRepetidas (se conservan): ").append(repetidas)
        for (a in avisos) s.append('\n').append(a)
        return s.toString()
    }
}

object LectorCsv {
    const val MAX_BYTES = 4 * 1024 * 1024
    const val MAX_FILAS = LectorM3u.MAX_ENTRADAS
    const val MAX_COLUMNAS = 64
    const val MAX_CELDA = 2048

    private enum class Campo(val uso: String) {
        POSICION("orden en la lista"), ARCHIVO("nombre de archivo"), TITULO("título"), ARTISTA("artista"),
        DURACION_MS("duración (milisegundos)"), DURACION("duración (segundos o m:ss)"), BYTES("tamaño en bytes"), HUELLA("huella parcial"),
    }

    private val SINONIMOS: Map<String, Campo> = HashMap<String, Campo>().apply {
        fun de(c: Campo, vararg n: String) = n.forEach { put(it, c) }
        de(Campo.POSICION, "posicion", "position", "pos", "orden", "order", "index", "indice", "#")
        de(Campo.ARCHIVO, "archivo", "nombrearchivo", "nombredearchivo", "filename", "file", "filepath", "path", "ruta", "location", "ubicacion")
        de(Campo.TITULO, "titulo", "title", "cancion", "song", "songname", "trackname", "track", "nombre", "name")
        de(Campo.ARTISTA, "artista", "artistas", "artist", "artists", "artistname", "artistnames")
        de(Campo.DURACION_MS, "duracionms", "durationms", "trackdurationms")
        de(Campo.DURACION, "duracion", "duration", "length", "tiempo")
        de(Campo.BYTES, "tamanobytes", "bytes", "filesize", "sizebytes", "tamano", "size")
        de(Campo.HUELLA, "huellaparcial")
    }

    private fun clave(h: String): String {
        val t = h.trim().lowercase()
        if (t == "#") return t
        return Normalizer.normalize(t, Normalizer.Form.NFD).filter { it in 'a'..'z' || it in '0'..'9' }
    }

    private fun separadorDe(texto: String): Char {
        val cuenta = HashMap<Char, Int>(); var comillas = false
        for (c in texto) {
            if (c == '"') comillas = !comillas
            else if (!comillas && (c == '\n' || c == '\r')) break
            else if (!comillas && c in ",;\t") cuenta[c] = (cuenta[c] ?: 0) + 1
        }
        return cuenta.maxByOrNull { it.value }?.key ?: ','
    }

    private fun filas(texto: String, sep: Char): List<List<String>> {
        val out = ArrayList<List<String>>(); var fila = ArrayList<String>(); val celda = StringBuilder()
        var i = 0; var comillas = false; var cerrada = false
        fun malo(m: String): Nothing = throw M3uException("CSV mal formado en la fila ${out.size + 1}: $m")
        fun agrega(c: Char) { if (celda.length >= MAX_CELDA) malo("una celda pasa de $MAX_CELDA caracteres"); celda.append(c) }
        fun finCelda() { if (fila.size >= MAX_COLUMNAS) malo("más de $MAX_COLUMNAS columnas"); fila.add(celda.toString()); celda.setLength(0); cerrada = false }
        fun finFila() {
            finCelda()
            if (!(fila.size == 1 && fila[0].isEmpty())) {          // las líneas en blanco no son entradas
                if (out.size > MAX_FILAS) throw M3uException("El CSV tiene más de $MAX_FILAS entradas; no lo importo.")
                out.add(fila)
            }
            fila = ArrayList()
        }
        while (i < texto.length) {
            val c = texto[i]
            if (c.isISOControl() && c !in "\t\r\n") malo("tiene datos que no son texto")
            if (comillas) {
                if (c != '"') agrega(c)
                else if (texto.getOrNull(i + 1) == '"') { agrega('"'); i++ }
                else { comillas = false; cerrada = true }
            } else when {
                c == sep -> finCelda()
                c == '\r' || c == '\n' -> { finFila(); if (c == '\r' && texto.getOrNull(i + 1) == '\n') i++ }
                cerrada -> malo("hay texto después de cerrar las comillas")
                c == '"' -> if (celda.isEmpty()) comillas = true else malo("hay comillas en medio de una celda que no está entre comillas")
                else -> agrega(c)
            }
            i++
        }
        if (comillas) malo("quedaron comillas sin cerrar")
        if (celda.isNotEmpty() || cerrada || fila.isNotEmpty()) finFila()
        return out
    }

    private fun duracionEnMs(s: String): Long? {
        val partes = s.trim().split(':')
        if (partes.size > 3) return null
        var seg = 0.0
        for ((i, p) in partes.withIndex()) {
            val v = p.toDoubleOrNull() ?: return null
            if (v < 0 || (i > 0 && v >= 60)) return null
            seg = seg * 60 + v
        }
        return (seg * 1000).toLong().takeIf { it > 0 && seg < 1_000_000 }
    }

    fun leer(entrada: InputStream): Csv {
        val texto = TextoImportado.utf8(entrada, MAX_BYTES, "CSV UTF-8")
        val sep = separadorDe(texto)
        val todas = filas(texto, sep)
        if (todas.size < 2) throw M3uException("El CSV no tiene canciones (hace falta una fila de encabezados y al menos una entrada).")
        val encabezado = todas[0]
        val propio = encabezado == CsvLista.COLUMNAS
        val columna = LinkedHashMap<Campo, Int>()
        val reconocidas = ArrayList<Pair<String, String>>(); val ignoradas = ArrayList<String>()
        for ((i, h) in encabezado.withIndex()) {
            val campo = SINONIMOS[clave(h)]
            if (campo != null && campo !in columna) { columna[campo] = i; reconocidas.add(h to campo.uso) } else ignoradas.add(h)
        }
        if (Campo.ARCHIVO !in columna && Campo.TITULO !in columna)
            throw M3uException("No reconozco las columnas. Hace falta al menos una de «archivo» o «titulo» en la primera fila.")
        var dudosos = 0; var referencias = 0L
        val posiciones = ArrayList<Long?>()
        val out = ArrayList<EntradaImportada>()
        for (n in 1 until todas.size) {
            val f = todas[n]
            if (f.size != encabezado.size) throw M3uException("CSV mal formado: la fila ${n + 1} tiene ${f.size} columnas y el encabezado ${encabezado.size}.")
            fun dato(c: Campo): String? = columna[c]?.let { f[it] }?.let { if (propio) CsvLista.desprotegido(it) else it }?.takeIf { it.isNotBlank() }
            fun <T> entendido(c: Campo, convertir: (String) -> T?): T? = dato(c)?.let { t -> convertir(t.trim()).also { if (it == null) dudosos++ } }
            val archivo = dato(Campo.ARCHIVO)
            val titulo = dato(Campo.TITULO); val artista = dato(Campo.ARTISTA)
            val red = archivo != null && ReferenciaM3u.esDireccionDeRed(archivo)
            val original = archivo ?: listOfNotNull(artista, titulo).joinToString(" - ")
                .map { if (it == '/' || it == '\\') '\u2215' else if (it.isISOControl()) ' ' else it }.joinToString("")
                .ifBlank { "Entrada sin datos $n" }
            val largo = ReferenciaM3u.uri(original).length
            if (largo > ReferenciaM3u.MAX_URI) throw M3uException("La entrada de la fila ${n + 1} es demasiado larga para guardarla completa.")
            referencias += largo
            if (referencias > LectorM3u.MAX_REFERENCIAS) throw M3uException("Los datos de este CSV ocupan demasiado para guardarlos con seguridad. Divídelo en dos.")
            posiciones.add(entendido(Campo.POSICION) { it.toLongOrNull()?.takeIf { p -> p > 0 } })
            out.add(EntradaImportada(
                original, if (red) null else archivo?.let { ReferenciaM3u.nombreDeArchivo(it) }, titulo, artista,
                entendido(Campo.DURACION_MS) { it.toLongOrNull()?.takeIf { v -> v > 0 } } ?: entendido(Campo.DURACION) { duracionEnMs(it) },
                entendido(Campo.BYTES) { it.toLongOrNull()?.takeIf { v -> v >= 0 } },
                entendido(Campo.HUELLA) { h -> h.lowercase().takeIf { it.matches(Regex("[0-9a-f]{64}")) } }, red,
            ))
        }
        val avisos = ArrayList<String>()
        if (dudosos > 0) avisos.add("Valores que no entendí y dejé vacíos: $dudosos.")
        var ordenadas: List<EntradaImportada> = out
        if (Campo.POSICION in columna) {
            if (posiciones.all { it != null } && posiciones.toSet().size == posiciones.size) ordenadas = out.indices.sortedBy { posiciones[it]!! }.map { out[it] }
            else avisos.add("La columna de orden está incompleta o repetida: se usa el orden de las filas.")
        }
        return Csv(ordenadas, reconocidas, ignoradas, sep, avisos)
    }
}
