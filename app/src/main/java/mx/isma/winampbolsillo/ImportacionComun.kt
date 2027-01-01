package mx.isma.winampbolsillo

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/*
 * Lo que comparten las listas importadas (M3U y CSV): lectura acotada y estricta, el modelo de una entrada y el ÚNICO
 * camino para buscarles archivo ([Reconectar.planificar]). Lógica pura.
 */

/** [original] es el texto con el que se recuerda la entrada mientras no tenga archivo. Lo desconocido queda en null. */
class EntradaImportada(
    val original: String, val nombre: String?, val titulo: String? = null, val artista: String? = null,
    val duracionMs: Long? = null, val bytes: Long? = null, val huella: String? = null, val red: Boolean = false,
)

object TextoImportado {
    /** Lee hasta [max] bytes de UTF-8 estricto; nunca convierte otra codificación a ciegas. */
    fun utf8(entrada: InputStream, max: Int, como: String): String {
        val o = ByteArrayOutputStream(); val b = ByteArray(16 * 1024)
        while (true) {
            val n = entrada.read(b)
            if (n < 0) break
            o.write(b, 0, n)
            if (o.size() > max) throw M3uException("El archivo pasa de ${max / (1024 * 1024)} MB; no lo importo.")
        }
        val bytes = o.toByteArray()
        fun empieza(a: Int, c: Int) = bytes.size >= 2 && bytes[0] == a.toByte() && bytes[1] == c.toByte()
        if (empieza(0xFF, 0xFE) || empieza(0xFE, 0xFF)) throw M3uException("El archivo está en UTF-16. Guárdalo como $como y vuelve a importarlo.")
        val d = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        return try { d.decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF") }
        catch (x: CharacterCodingException) {
            throw M3uException("El archivo no está en UTF-8 (puede ser ANSI/Windows-1252). No convierto caracteres a ciegas: guárdalo como $como y vuelve a importarlo.")
        }
    }
}

object ImportacionLista {
    /** [porNombre]: archivos de la carpeta elegida, por nombre en minúsculas. Nada se sustituye: solo se propone. */
    fun planificar(
        entradas: List<EntradaImportada>, porNombre: Map<String, List<Candidate>>, archivo: String = "",
        huella: (Candidate) -> String? = { null },
    ): PlanImportacion {
        val uris = entradas.map { ReferenciaM3u.uri(it.original) }
        val pistas = entradas.mapIndexed { i, e ->
            TrackMeta(uris[i], if (e.red) null else e.nombre, e.bytes, e.duracionMs, e.titulo, e.artista, e.huella)
        }
        val doc = PlaylistDoc(null, uris, 0, 0, pistas, emptyMap())
        val plan = Reconectar.planificar(archivo, doc, porNombre, legible = { false }, contradice = { _, _ -> false },
            huella = huella, nombreDe = { null })
        return PlanImportacion(doc, plan.pendientes)
    }
}
