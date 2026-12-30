package mx.isma.winampbolsillo

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/*
 * Importación de listas M3U/M3U8, lógica PURA (sin Android). No abre ninguna ruta ni dirección de las que trae la lista:
 * las guarda como texto. Las propuestas salen del mismo reconocedor que la reconexión ([Reconectar.planificar]).
 */

/**
 * Entrada de una lista importada que todavía no apunta a ningún archivo. Usa un esquema propio: no es una URI de Android
 * ni una dirección de red, y conserva el texto original tal como venía.
 */
object ReferenciaM3u {
    private const val ESQUEMA = "kosmofonic-m3u://"
    private const val RED = "${ESQUEMA}red/"
    private const val RUTA = "${ESQUEMA}ruta/"
    const val MAX_URI = PlaylistEditor.MAX_URI

    fun es(uri: String) = uri.startsWith(RUTA) || uri.startsWith(RED)
    fun esRed(uri: String) = uri.startsWith(RED)

    private fun cod(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    private fun dec(s: String) = URLDecoder.decode(s, "UTF-8")

    fun esDireccionDeRed(texto: String): Boolean {
        val m = Regex("^([A-Za-z][A-Za-z0-9+.\\-]+)://").find(texto) ?: return false
        return m.groupValues[1].lowercase() !in setOf("file", "content")
    }

    /** Nombre de archivo al final de una ruta de Windows, Android o relativa. */
    fun nombreDeArchivo(original: String): String {
        var t = original
        if (t.startsWith("file://", ignoreCase = true)) t = runCatching { dec(t.substring(7).replace("+", "%2B")) }.getOrDefault(t)
        if (esDireccionDeRed(t)) t = t.substringBefore('?').substringBefore('#')
        return t.trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\').ifEmpty { "entrada" }
    }

    /** El último tramo es el que se muestra. Nunca termina en una extensión de streaming (el reproductor la interpretaría). */
    fun uri(original: String): String {
        val red = esDireccionDeRed(original)
        var visible = nombreDeArchivo(original)
        if (red || Regex("(?i).*\\.(m3u8|m3u|mpd|ism|isml)$").matches(visible)) visible = "$visible (no compatible)"
        return (if (red) RED else RUTA) + cod(original) + "/" + cod(visible)
    }

    fun original(uri: String): String? =
        if (!es(uri)) null else runCatching { dec(uri.removePrefix(if (esRed(uri)) RED else RUTA).substringBefore('/')) }.getOrNull()

    fun etiqueta(uri: String): String {
        val nombre = nombreDeArchivo(original(uri) ?: uri)
        return if (esRed(uri)) "Red (no compatible): $nombre" else "Sin localizar: $nombre"
    }
}

class M3uException(mensaje: String) : Exception(mensaje)

class EntradaM3u(val original: String, val titulo: String?, val duracionMs: Long?) {
    val red: Boolean get() = ReferenciaM3u.esDireccionDeRed(original)
}

class M3u(val nombre: String?, val entradas: List<EntradaM3u>, val metadatosMalos: Int) {
    val deRed: Int get() = entradas.count { it.red }
    val deWindows: Int get() = entradas.count { !it.red && (Regex("^[A-Za-z]:[\\\\/].*").matches(it.original) || '\\' in it.original) }
    val repetidas: Int get() = entradas.size - entradas.map { it.original }.toSet().size
}

object LectorM3u {
    const val MAX_BYTES = 2 * 1024 * 1024
    const val MAX_LINEA = 2048
    const val MAX_ENTRADAS = 5000
    /** Suma de las referencias ya codificadas. Así la lista guardada queda muy por debajo del tope por JSON del respaldo. */
    const val MAX_REFERENCIAS = 4 * 1024 * 1024

    private fun leerAcotado(e: InputStream): ByteArray {
        val o = ByteArrayOutputStream(); val b = ByteArray(16 * 1024)
        while (true) {
            val n = e.read(b)
            if (n < 0) return o.toByteArray()
            o.write(b, 0, n)
            if (o.size() > MAX_BYTES) throw M3uException("El archivo pasa de ${MAX_BYTES / (1024 * 1024)} MB; no lo importo.")
        }
    }

    private fun texto(bytes: ByteArray): String {
        fun empieza(a: Int, b: Int) = bytes.size >= 2 && bytes[0] == a.toByte() && bytes[1] == b.toByte()
        if (empieza(0xFF, 0xFE) || empieza(0xFE, 0xFF)) throw M3uException("El archivo está en UTF-16. Guárdalo como UTF-8 (.m3u8) y vuelve a importarlo.")
        val d = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        return try { d.decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF") }
        catch (x: CharacterCodingException) {
            throw M3uException("El archivo no está en UTF-8 (puede ser ANSI/Windows-1252). No convierto caracteres a ciegas: guárdalo como UTF-8 (.m3u8) y vuelve a importarlo.")
        }
    }

    fun leer(entrada: InputStream): M3u {
        val lineas = texto(leerAcotado(entrada)).split("\r\n", "\n", "\r")
        var nombre: String? = null
        var titulo: String? = null; var duracion: Long? = null
        var malos = 0
        var referencias = 0L
        val out = ArrayList<EntradaM3u>()
        for ((i, cruda) in lineas.withIndex()) {
            if (cruda.length > MAX_LINEA) throw M3uException("La línea ${i + 1} pasa de $MAX_LINEA caracteres; no importo el archivo.")
            val l = cruda.trim()
            if (l.isEmpty()) continue
            if (l.any { it.isISOControl() && it != '\t' }) throw M3uException("La línea ${i + 1} tiene datos que no son texto. ¿Es de verdad una lista M3U?")
            if (l.startsWith("#")) {
                if (l.startsWith("#EXT-X-")) throw M3uException("Es un manifiesto de transmisión (HLS), no una lista de canciones. No es compatible.")
                if (l.startsWith("#PLAYLIST:")) nombre = l.substringAfter(':').trim().ifEmpty { null }
                if (l.startsWith("#EXTINF")) {
                    val cuerpo = l.substringAfter(':', "")
                    val coma = comaDelTitulo(cuerpo)
                    val seg = if (coma < 0) null else cuerpo.substring(0, coma).trim().substringBefore(' ').toDoubleOrNull()
                    if (seg == null) { malos++; titulo = null; duracion = null }
                    else {
                        duracion = if (seg > 0 && seg < 1_000_000) (seg * 1000).toLong() else null
                        titulo = cuerpo.substring(coma + 1).trim().ifEmpty { null }
                    }
                }
                continue
            }
            if (out.size >= MAX_ENTRADAS) throw M3uException("La lista tiene más de $MAX_ENTRADAS entradas; no la importo.")
            val largo = ReferenciaM3u.uri(l).length
            if (largo > ReferenciaM3u.MAX_URI) throw M3uException("La entrada de la línea ${i + 1} es demasiado larga para guardarla completa.")
            referencias += largo
            if (referencias > MAX_REFERENCIAS) throw M3uException("Las rutas de esta lista ocupan demasiado para guardarlas con seguridad en un respaldo. Divídela en dos.")
            out.add(EntradaM3u(l, titulo, duracion))
            titulo = null; duracion = null
        }
        if (out.isEmpty()) throw M3uException("El archivo no tiene ninguna canción.")
        return M3u(nombre, out, malos)
    }

    /** La coma que separa duración y título (las comas dentro de atributos entre comillas no cuentan). */
    private fun comaDelTitulo(s: String): Int {
        var comillas = false
        for ((i, c) in s.withIndex()) { if (c == '"') comillas = !comillas else if (c == ',' && !comillas) return i }
        return -1
    }
}

/** Lo que se guardaría: la lista completa (en orden, con repetidas y sin localizar) y sus propuestas por revisar. */
class PlanImportacion(val doc: PlaylistDoc, val pendientes: List<Pendiente>) {
    val conUna: Int get() = pendientes.count { it.candidatas.size == 1 }
    val conVarias: Int get() = pendientes.count { it.candidatas.size > 1 }
    val sinArchivo: Int get() = pendientes.count { it.candidatas.isEmpty() }
    val deRed: Int get() = doc.uris.count { ReferenciaM3u.esRed(it) }
}

sealed class ResultadoImportacion {
    class Creada(val nombre: String, val archivo: String, val porRevisar: Int) : ResultadoImportacion()
    class Fallo(val motivo: String) : ResultadoImportacion()
}

object ImportacionM3u {
    fun nombreSugerido(m: M3u, archivo: String?, existe: (String) -> Boolean): String {
        val base = (m.nombre ?: archivo?.substringBeforeLast('.'))?.filter { !it.isISOControl() }?.trim()
            ?.take(PlaylistRepo.MAX_NOMBRE - 6)?.ifEmpty { null } ?: "Lista importada"
        var n = 1; var s = base
        while (existe(s)) s = "$base (${++n})"
        return s
    }

    /** [porNombre]: archivos de la carpeta elegida, por nombre en minúsculas. Nada se sustituye: solo se propone. */
    fun planificar(m: M3u, porNombre: Map<String, List<Candidate>>, archivo: String = ""): PlanImportacion {
        val uris = m.entradas.map { ReferenciaM3u.uri(it.original) }
        val pistas = m.entradas.mapIndexed { i, e ->
            TrackMeta(uris[i], if (e.red) null else ReferenciaM3u.nombreDeArchivo(e.original), duracionMs = e.duracionMs, titulo = e.titulo)
        }
        val doc = PlaylistDoc(null, uris, 0, 0, pistas, emptyMap())
        val plan = Reconectar.planificar(archivo, doc, porNombre, legible = { false }, contradice = { _, _ -> false },
            huella = { null }, nombreDe = { null })
        return PlanImportacion(doc, plan.pendientes)
    }

    /**
     * Crea la lista NUEVA y sus pendientes como una sola operación: bajo la compuerta de restauración y el candado de
     * listas. Si los pendientes no se pueden guardar, la lista recién creada se borra.
     */
    fun guardar(dirListas: File, base: File, nombre: String, plan: PlanImportacion): ResultadoImportacion {
        var r: ResultadoImportacion = ResultadoImportacion.Fallo(RESTAURANDO)
        ColaGuard.intentarEscribir { r = CandadoListas.con { guardarConCandado(PlaylistRepo(dirListas), base, nombre, plan) } }
        return r
    }

    const val RESTAURANDO = "Hay una restauración en curso: espera a que termine y vuelve a intentarlo"

    private fun guardarConCandado(repo: PlaylistRepo, base: File, nombre: String, plan: PlanImportacion): ResultadoImportacion {
        val v = repo.validarNombre(nombre)
        val limpio = v.nombre ?: return ResultadoImportacion.Fallo(v.error ?: "Nombre no válido")
        val archivo = try { repo.crearNueva(limpio, plan.doc.uris, plan.doc.pistas.orEmpty()) }
        catch (e: Exception) { return ResultadoImportacion.Fallo("No pude guardar la playlist (${e.message}). No se creó nada.") }
        val pendientes = plan.pendientes.map { it.copy(lista = archivo.name) }
        return try {
            PendientesStore.mezclar(base, emptyList(), setOf(archivo.name))   // restos de una lista anterior con ese archivo
            PendientesStore.mezclar(base, pendientes, setOf(archivo.name))
            ResultadoImportacion.Creada(limpio, archivo.name, pendientes.size)
        } catch (e: Exception) {
            val borrada = archivo.delete()
            ResultadoImportacion.Fallo("No pude guardar la revisión de la importación (${e.message}). " +
                if (borrada) "La playlist no se creó." else "La playlist «$limpio» quedó incompleta: bórrala.")
        }
    }
}
