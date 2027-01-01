package mx.isma.winampbolsillo

import java.io.OutputStream
import java.net.URLDecoder

/*
 * Exportación M3U8, lógica PURA. No abre canciones ni direcciones: escribe texto a partir de una copia de la lista ya leída.
 */

/** Un archivo ya preparado para guardar donde la persona elija. */
interface ListaExportable {
    val bytes: ByteArray
    fun resumen(): String
}

/** El archivo listo para guardar y cuántas referencias de cada tipo lleva. */
class ExportacionLista(
    override val bytes: ByteArray, val total: Int,
    val relativas: Int,        // relativas a la carpeta elegida
    val originales: Int,       // sin localizar: tal como venían en la lista importada
    val deRed: Int,
    val soloNombre: Int,       // canciones de Android sin relación con la carpeta: solo el nombre de archivo
    val internas: Int,         // ni el nombre se conoce: la referencia interna de Android
    val deEsteEquipo: Int,     // rutas completas de este teléfono
    /** Motivo por el que Kosmofonic no podría volver a importar este archivo, o null. */
    val noReimportable: String?,
    /** Canciones distintas que se habrían escrito igual: van con su referencia interna. */
    val homonimas: Int = 0,
) : ListaExportable {
    override fun resumen(): String {
        val s = StringBuilder("$total entradas, en su orden.\n")
        if (relativas > 0) s.append("\nCon ruta relativa: $relativas. Solo funcionan si guardas la lista DENTRO de la carpeta que elegiste (en su primer nivel).")
        if (soloNombre > 0) s.append("\nSolo con el nombre del archivo: $soloNombre. Otro reproductor las hallará únicamente si la lista está junto a esas canciones.")
        if (originales > 0) s.append("\nSin localizar, como venían: $originales. Pueden no abrir en otro equipo.")
        if (deRed > 0) s.append("\nDirecciones de red: $deRed. Se copian sin conectarse.")
        if (deEsteEquipo > 0) s.append("\nRutas de este teléfono: $deEsteEquipo. No sirven en otro equipo.")
        if (internas > 0) s.append("\nReferencias internas de Android: $internas. Otros reproductores NO las pueden abrir.")
        if (homonimas > 0) s.append("\nCon el mismo nombre que otra canción distinta: $homonimas. Para no confundirlas van con su referencia interna de Android: otros reproductores NO las abren y Kosmofonic las mantiene separadas, pero no les propondrá archivo al reimportar. Exportar eligiendo la carpeta que las contiene permite darles rutas relativas.")
        if (noReimportable != null) s.append("\n\nKosmofonic no podrá volver a importar este archivo: $noReimportable")
        s.append("\n\nNo garantizo que otro reproductor encuentre todas las canciones.")
        return s.toString()
    }
}

object ExportacionM3u {
    /** Identidad de un documento de Android (proveedor + ID), igual venga de una carpeta elegida o de otra; null si no es un documento. */
    fun claveDocumento(uri: String): String? {
        if (!uri.startsWith("content://") || "/document/" !in uri) return null
        val id = uri.substringAfterLast("/document/")
        return uri.removePrefix("content://").substringBefore('/') + "|" + runCatching { URLDecoder.decode(id.replace("+", "%2B"), "UTF-8") }.getOrDefault(id)
    }

    fun nombreArchivo(lista: String, extension: String = "m3u8"): String =
        PlaylistNames.safe(lista.filter { !it.isISOControl() }).ifEmpty { "playlist" } + ".$extension"

    private fun limpio(s: String) = s.map { if (it.isISOControl()) ' ' else it }.joinToString("").trim()
    /** Una línea que empiece con # sería un comentario. */
    private fun comoRuta(s: String) = if (s.startsWith("#")) "./$s" else s
    private fun valido(s: String?) = s?.takeIf { x -> x.isNotBlank() && x.none { it.isISOControl() } }

    private class Linea(val extinf: String?, var texto: String, val uri: String, val soloNombre: Boolean)

    /** La misma canción aunque se haya abierto desde otra carpeta. */
    private fun identidad(uri: String) = claveDocumento(uri) ?: uri

    /**
     * [rutaRelativa]: ruta de la canción DENTRO de la carpeta elegida, solo si se comprobó que está ahí.
     * [nombreDe]: nombre de archivo cuando la lista no lo recuerda. [sonando]: datos ya conocidos en memoria.
     */
    fun preparar(
        nombre: String, doc: PlaylistDoc, rutaRelativa: (String) -> String? = { null },
        nombreDe: (String) -> String? = { null }, conocidos: (String) -> TrackMeta? = { null },
    ): ExportacionLista {
        var rel = 0; var orig = 0; var red = 0; var solo = 0; var internas = 0; var equipo = 0
        val lineas = ArrayList<Linea>()
        for ((i, uri) in doc.uris.withIndex()) {
            val m = PlaylistCodec.metaAt(doc, i)
            val c = conocidos(uri)
            val tituloBase = (m.titulo ?: c?.titulo)?.let { limpio(it) }?.ifEmpty { null }
            val artista = (m.artista ?: c?.artista)?.let { limpio(it) }?.ifEmpty { null }
            val titulo = tituloBase?.let { if (artista != null) "$artista - $it" else it }
            val segundos = (m.duracionMs ?: c?.duracionMs)?.let { (it + 500) / 1000 }?.takeIf { it > 0 }
            var porNombre = false
            val linea: String = when {
                ReferenciaM3u.es(uri) -> (ReferenciaM3u.original(uri) ?: throw BackupException("lista", "La entrada ${i + 1} está dañada"))
                    .also { if (ReferenciaM3u.esRed(uri)) red++ else orig++ }
                uri.startsWith("content://") -> {
                    val r = valido(rutaRelativa(uri))
                    val n = valido(m.nombre) ?: valido(if (r == null) nombreDe(uri) else null)
                    when {
                        r != null -> { rel++; comoRuta(r) }
                        n != null -> { porNombre = true; comoRuta(n) }
                        else -> { internas++; uri }
                    }
                }
                ReferenciaM3u.esDireccionDeRed(uri) -> { red++; uri }
                uri.startsWith("file://") -> { equipo++; runCatching { URLDecoder.decode(uri.substring(7).replace("+", "%2B"), "UTF-8") }.getOrDefault(uri) }
                else -> { equipo++; uri }
            }
            if (linea.any { it == '\n' || it == '\r' }) throw BackupException("lista", "La entrada ${i + 1} no se puede escribir en una línea")
            val extinf = if (titulo != null || segundos != null) "#EXTINF:${segundos ?: -1},${titulo ?: ""}" else null
            lineas.add(Linea(extinf, linea, uri, porNombre))
        }
        // Un nombre suelto no puede representar a dos canciones: otros reproductores distinguen poco las mayúsculas.
        fun forma(t: String) = t.removePrefix("./").lowercase()
        val quienes = lineas.groupBy({ forma(it.texto) }, { identidad(it.uri) }).mapValues { it.value.toSet().size }
        var homonimas = 0
        val s = StringBuilder("#EXTM3U\n#PLAYLIST:").append(limpio(nombre)).append('\n')
        for (l in lineas) {
            if (l.soloNombre) {
                if ((quienes[forma(l.texto)] ?: 0) > 1) { homonimas++; l.texto = l.uri } else solo++
            }
            if (l.extinf != null) s.append(l.extinf).append('\n')
            s.append(l.texto).append('\n')
        }
        val bytes = s.toString().toByteArray(Charsets.UTF_8)
        val problema = runCatching { LectorM3u.leer(bytes.inputStream()) }.exceptionOrNull()?.message
        return ExportacionLista(bytes, doc.uris.size, rel, orig, red, solo, internas, equipo, problema, homonimas)
    }

    /** Copia coherente de una lista guardada (ningún otro escritor a medias), o null si ya no existe. */
    fun instantanea(repo: PlaylistRepo, archivo: String): PlaylistDoc? = CandadoListas.con { repo.documento(archivo) }

    /** Escribe en el destino que eligió la persona. null = completo; si no, el motivo. Nunca borra el destino. */
    fun escribir(bytes: ByteArray, abrir: () -> OutputStream?): String? = try {
        val o = abrir()
        if (o == null) "No pude abrir el destino. La exportación no se completó."
        else { o.use { it.write(bytes); it.flush() }; null }
    } catch (e: Exception) {
        "La exportación no se completó (${e.message}). El archivo de destino puede haber quedado incompleto; la playlist no cambió."
    }
}
