package mx.isma.winampbolsillo

import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.MessageDigest
import java.util.zip.ZipException
import java.util.zip.ZipFile

/*
 * Núcleo PURO (sin Context ni org.json) de respaldos, listas y restauración. Todo lo de aquí se prueba en JVM
 * (BackupCoreTest). Backup.kt y Playlists.kt solo lo conectan con Android.
 *
 * Lo que este archivo garantiza:
 *  - Un respaldo se VALIDA completo (estructura, límites, sumas SHA-256, tipos de ajustes) antes de tocar nada.
 *  - La restauración es por pasos con un diario; si se interrumpe, recover() devuelve todo al estado anterior.
 *  - Una canción nunca se sustituye por otra en silencio: TrackMatcher solo autoriza sustituir sola con evidencia
 *    fuerte y única; lo demás queda por confirmar. La huella parcial es una PISTA, no una identidad.
 */

/** En qué estado quedaron los datos de la persona tras un fallo. Nunca se debe afirmar más de lo que se sabe. */
enum class EstadoDatos {
    INTACTOS,     // el fallo ocurrió antes de tocar nada (validación, lectura)
    REVERTIDOS,   // se alcanzó a cambiar algo, la reversión terminó y los ajustes se devolvieron
    INCIERTOS,    // la reversión falló, o no se pudo confirmar: los datos pueden estar a medias
}

class BackupException(val codigo: String, mensaje: String, val estadoDatos: EstadoDatos = EstadoDatos.INTACTOS) : Exception(mensaje)

// ---------------------------------------------------------------------------------------------- JSON mínimo

/** JSON estricto y pequeño: sin dependencias de Android, con límite de profundidad. Números → Long o Double. */
object MiniJson {
    private const val MAX_DEPTH = 32

    fun parse(text: String): Any? {
        val p = Parser(text)
        p.ws()
        val v = p.value(0)
        p.ws()
        if (p.i != text.length) throw BackupException("json", "Texto sobrante después del JSON (posición ${p.i})")
        return v
    }

    @Suppress("UNCHECKED_CAST")
    fun obj(text: String): Map<String, Any?> =
        parse(text) as? Map<String, Any?> ?: throw BackupException("json", "Se esperaba un objeto JSON")

    private class Parser(val s: String) {
        var i = 0
        fun fail(m: String): Nothing = throw BackupException("json", "JSON inválido: $m (posición $i)")
        fun ws() { while (i < s.length && s[i] in " \t\r\n") i++ }
        fun value(d: Int): Any? {
            if (d > MAX_DEPTH) fail("demasiado anidado")
            if (i >= s.length) fail("terminó antes de tiempo")
            return when (val c = s[i]) {
                '{' -> {
                    i++; val m = LinkedHashMap<String, Any?>(); ws()
                    if (i < s.length && s[i] == '}') { i++; return m }
                    while (true) {
                        ws(); if (i >= s.length || s[i] != '"') fail("se esperaba una clave")
                        val k = str(); ws()
                        if (i >= s.length || s[i] != ':') fail("se esperaba ':'"); i++
                        ws(); m[k] = value(d + 1); ws()
                        if (i >= s.length) fail("terminó antes de tiempo")
                        if (s[i] == ',') { i++; continue }
                        if (s[i] == '}') { i++; return m }
                        fail("se esperaba ',' o '}'")
                    }
                    @Suppress("UNREACHABLE_CODE") m
                }
                '[' -> {
                    i++; val l = ArrayList<Any?>(); ws()
                    if (i < s.length && s[i] == ']') { i++; return l }
                    while (true) {
                        ws(); l.add(value(d + 1)); ws()
                        if (i >= s.length) fail("terminó antes de tiempo")
                        if (s[i] == ',') { i++; continue }
                        if (s[i] == ']') { i++; return l }
                        fail("se esperaba ',' o ']'")
                    }
                    @Suppress("UNREACHABLE_CODE") l
                }
                '"' -> str()
                't' -> lit("true", true)
                'f' -> lit("false", false)
                'n' -> lit("null", null)
                else -> if (c == '-' || c in '0'..'9') num() else fail("carácter inesperado '$c'")
            }
        }
        fun lit(w: String, v: Any?): Any? { if (!s.startsWith(w, i)) fail("se esperaba $w"); i += w.length; return v }
        fun num(): Any {
            val st = i
            if (s[i] == '-') i++
            while (i < s.length && (s[i] in '0'..'9' || s[i] in ".eE+-")) i++
            val t = s.substring(st, i)
            return t.toLongOrNull() ?: t.toDoubleOrNull() ?: fail("número inválido '$t'")
        }
        fun str(): String {
            i++ // comilla de apertura
            val sb = StringBuilder()
            while (true) {
                if (i >= s.length) fail("cadena sin cerrar")
                val c = s[i++]
                when {
                    c == '"' -> return sb.toString()
                    c == '\\' -> {
                        if (i >= s.length) fail("escape incompleto")
                        when (val e = s[i++]) {
                            '"' -> sb.append('"'); '\\' -> sb.append('\\'); '/' -> sb.append('/')
                            'b' -> sb.append('\b'); 'f' -> sb.append('\u000c'); 'n' -> sb.append('\n')
                            'r' -> sb.append('\r'); 't' -> sb.append('\t')
                            'u' -> {
                                if (i + 4 > s.length) fail("\\u incompleto")
                                sb.append(s.substring(i, i + 4).toIntOrNull(16)?.toChar() ?: fail("\\u inválido")); i += 4
                            }
                            else -> fail("escape desconocido \\$e")
                        }
                    }
                    c < ' ' -> fail("carácter de control en una cadena")
                    else -> sb.append(c)
                }
            }
        }
    }

    fun write(v: Any?, indent: Boolean = false): String = StringBuilder().also { put(it, v, if (indent) 0 else -1) }.toString()

    private fun nl(sb: StringBuilder, lvl: Int) { if (lvl >= 0) { sb.append('\n'); repeat(lvl) { sb.append("  ") } } }

    private fun put(sb: StringBuilder, v: Any?, lvl: Int) {
        when (v) {
            null -> sb.append("null")
            is Boolean, is Int, is Long -> sb.append(v.toString())
            is Float -> sb.append(if (v.isNaN() || v.isInfinite()) "0" else v.toString())
            is Double -> sb.append(if (v.isNaN() || v.isInfinite()) "0" else v.toString())
            is String -> quote(sb, v)
            is Map<*, *> -> {
                sb.append('{')
                var first = true
                for ((k, x) in v) {
                    if (!first) sb.append(','); first = false
                    if (lvl >= 0) nl(sb, lvl + 1)
                    quote(sb, k.toString()); sb.append(':'); if (lvl >= 0) sb.append(' ')
                    put(sb, x, if (lvl >= 0) lvl + 1 else -1)
                }
                if (!first && lvl >= 0) nl(sb, lvl)
                sb.append('}')
            }
            is Iterable<*> -> {
                sb.append('[')
                var first = true
                for (x in v) {
                    if (!first) sb.append(','); first = false
                    if (lvl >= 0) nl(sb, lvl + 1)
                    put(sb, x, if (lvl >= 0) lvl + 1 else -1)
                }
                if (!first && lvl >= 0) nl(sb, lvl)
                sb.append(']')
            }
            else -> quote(sb, v.toString())
        }
    }

    private fun quote(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) when {
            c == '"' -> sb.append("\\\""); c == '\\' -> sb.append("\\\\")
            c == '\n' -> sb.append("\\n"); c == '\r' -> sb.append("\\r"); c == '\t' -> sb.append("\\t")
            c < ' ' -> sb.append(String.format("\\u%04x", c.code))
            else -> sb.append(c)
        }
        sb.append('"')
    }
}

// ---------------------------------------------------------------------------------------------- Archivos atómicos

/** Movimiento de un archivo sobre otro. Se inyecta en las pruebas para simular sistemas que lo rechazan. */
fun interface Movedor {
    fun mover(origen: File, destino: File, atomico: Boolean)
}

object AtomicFiles {
    val MOVEDOR = Movedor { origen, destino, atomico ->
        if (atomico) Files.move(origen.toPath(), destino.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        else Files.move(origen.toPath(), destino.toPath(), REPLACE_EXISTING)
    }

    /**
     * Pone [origen] en el lugar de [destino] aunque ya exista (`File.renameTo` no lo garantiza: en Windows falla).
     * Si el movimiento atómico no se puede, el segundo intento puede borrar [destino] antes de colocar el nuevo:
     * úsalo solo cuando el contenido de [origen] también esté guardado en otra parte.
     */
    fun reemplazar(origen: File, destino: File, movedor: Movedor = MOVEDOR) {
        try { movedor.mover(origen, destino, true) }
        catch (e: java.io.IOException) { movedor.mover(origen, destino, false) }
    }

    fun sha256(bytes: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(bytes))
    fun hex(b: ByteArray): String = b.joinToString("") { "%02x".format(it) }

    /** Escribe en un temporal, fuerza el disco y renombra. Si [conCopia], deja la versión anterior en `.bak`. */
    fun write(f: File, text: String, conCopia: Boolean = false) {
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, f.name + ".tmp")
        FileOutputStream(tmp).use { o -> o.write(text.toByteArray(Charsets.UTF_8)); o.flush(); o.fd.sync() }
        if (conCopia && f.exists()) runCatching { f.copyTo(File(f.parentFile, f.name + ".bak"), overwrite = true) }
        if (!tmp.renameTo(f)) {
            // Algunos sistemas de archivos no reemplazan al renombrar: se hace en dos pasos, sin perder el original.
            val old = File(f.parentFile, f.name + ".old")
            if (f.exists()) { old.delete(); if (!f.renameTo(old)) throw BackupException("io", "No pude reemplazar ${f.name}") }
            if (!tmp.renameTo(f)) { if (old.exists()) old.renameTo(f); throw BackupException("io", "No pude escribir ${f.name}") }
            old.delete()
        }
    }

    class Leido<T>(val valor: T, val origen: String)   // origen: "principal" | "copia"

    /** Lee y valida [f]; si está dañado intenta `.bak`; si ambos fallan aparta el dañado (no lo borra) y devuelve null. */
    fun <T> read(f: File, parse: (String) -> T): Leido<T>? {
        if (!f.exists()) return null
        runCatching { return Leido(parse(f.readText(Charsets.UTF_8)), "principal") }
        val bak = File(f.parentFile, f.name + ".bak")
        if (bak.exists()) runCatching { return Leido(parse(bak.readText(Charsets.UTF_8)), "copia") }
        runCatching { f.renameTo(File(f.parentFile, f.name + ".danada-" + System.currentTimeMillis())) }
        return null
    }
}

// ---------------------------------------------------------------------------------------------- Ajustes

sealed class Pref {
    data class B(val v: Boolean) : Pref()
    data class I(val v: Int) : Pref()
    data class L(val v: Long) : Pref()
    data class F(val v: Float) : Pref()
    data class S(val v: String) : Pref()
    data class SET(val v: Set<String>) : Pref()
}

object SettingsCodec {
    /** Claves que describen ESTE proceso o esta instalación y no se llevan de un respaldo a otro. */
    fun excluida(k: String) = k.startsWith("diag") || k in setOf("bundledSkinsVersion", "failedTracks", "crashSeen", "exitSeen")

    /** Por qué una clave local no se lleva de un respaldo a otro (texto para la persona; nunca incluye el valor). */
    fun motivoExcluida(k: String): String = when {
        k.startsWith("diag") -> "ajuste del diagnóstico de esta instalación; no se lleva de un respaldo a otro"
        k == "bundledSkinsVersion" -> "marca de los skins incluidos; se recalcula en cada instalación"
        k == "failedTracks" -> "canciones que fallaron en este teléfono; no aplica a otro"
        else -> "marca de cierre de esta instalación; no se lleva de un respaldo a otro"
    }

    /** Tipos de las claves que la app lee con getX(): un tipo equivocado haría fallar la app (ClassCastException). */
    val TIPOS: Map<String, String> = mapOf(
        "autoSaver" to "b", "beatBoost" to "f", "collection" to "s", "firstMusicAsked" to "b", "hardCuts" to "b",
        "keepScreen" to "b", "needReconnect" to "b", "presetSeconds" to "f", "quality" to "s", "remaining" to "b",
        "showViz" to "b", "shuffle" to "b", "skin" to "s", "stopOnSwipe" to "b", "favorites" to "set",
        "eqProtect" to "b", "modo" to "s", "deckEscena" to "s", "eqOn" to "b", "eqPre" to "f", "balance" to "f", "rgMode" to "s",
        "eq0" to "f", "eq1" to "f", "eq2" to "f", "eq3" to "f", "eq4" to "f", "eq5" to "f", "eq6" to "f", "eq7" to "f", "eq8" to "f", "eq9" to "f",
        "audioShuffle" to "b", "audioRepeatAll" to "b", "audioVolumen" to "f", "radioAviso" to "b", "welcomeVersion" to "i", "skinsFavoritos" to "set",
    )

    private val CLAVE = Regex("[A-Za-z0-9_.\\-]{1,100}")
    const val MAX_CLAVES = 2000
    const val MAX_TEXTO = 1_000_000
    const val MAX_CONJUNTO = 50_000

    /** [omitidas]: claves locales que NO se restauran a propósito. [rechazadas]: «clave: motivo» de las que no eran válidas. [totalClaves] = lo que traía ajustes.json. */
    class Parsed(val valores: Map<String, Pref>, val omitidas: List<String>, val rechazadas: List<String>) {
        val totalClaves: Int get() = valores.size + omitidas.size + rechazadas.size
    }

    fun encode(all: Map<String, Pref>): Map<String, Any?> {
        val o = LinkedHashMap<String, Any?>()
        for ((k, v) in all.toSortedMap()) {
            if (excluida(k)) continue
            o[k] = when (v) {
                is Pref.B -> mapOf("t" to "b", "v" to v.v)
                is Pref.I -> mapOf("t" to "i", "v" to v.v)
                is Pref.L -> mapOf("t" to "l", "v" to v.v)
                is Pref.F -> mapOf("t" to "f", "v" to v.v.toDouble())
                is Pref.S -> mapOf("t" to "s", "v" to v.v)
                is Pref.SET -> mapOf("t" to "set", "v" to v.v.sorted())
            }
        }
        return o
    }

    /** `ajustes.json` completo (mismo formato que v1: `{app, version, prefs}`), legible por versiones anteriores. */
    fun file(all: Map<String, Pref>, version: Int): String =
        MiniJson.write(mapOf("app" to "Kosmofonic", "version" to version, "prefs" to encode(all)), indent = true)

    @Suppress("UNCHECKED_CAST")
    fun parse(text: String): Parsed {
        val root = MiniJson.obj(text)
        val pj = root["prefs"] as? Map<String, Any?> ?: throw BackupException("ajustes", "ajustes.json no tiene la sección «prefs»")
        if (pj.size > MAX_CLAVES) throw BackupException("ajustes", "Demasiados ajustes (${pj.size})")
        val ok = LinkedHashMap<String, Pref>(); val om = ArrayList<String>(); val rech = ArrayList<String>()
        for ((k, raw) in pj) {
            if (!CLAVE.matches(k)) { rech.add("$k: nombre no válido"); continue }
            if (excluida(k)) { om.add(k); continue }
            val o = raw as? Map<String, Any?>
            val t = o?.get("t") as? String; val v = o?.get("v")
            val p: Pref? = when (t) {
                "b" -> (v as? Boolean)?.let { Pref.B(it) }
                "i" -> (v as? Long)?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.let { Pref.I(it.toInt()) }
                "l" -> (v as? Long)?.let { Pref.L(it) }
                "f" -> (v as? Number)?.toDouble()?.takeIf { it.isFinite() && Math.abs(it) < 3.0e38 }?.let { Pref.F(it.toFloat()) }
                "s" -> (v as? String)?.takeIf { it.length <= MAX_TEXTO }?.let { Pref.S(it) }
                "set" -> (v as? List<*>)?.takeIf { it.size <= MAX_CONJUNTO && it.all { x -> x is String && x.length <= 4096 } }
                    ?.let { l -> Pref.SET(l.map { it as String }.toSet()) }
                else -> null
            }
            if (p == null) { rech.add("$k: valor o tipo no válido"); continue }
            val esperado = TIPOS[k]
            val real = when (p) { is Pref.B -> "b"; is Pref.I -> "i"; is Pref.L -> "l"; is Pref.F -> "f"; is Pref.S -> "s"; is Pref.SET -> "set" }
            // Un número entero puede venir donde se espera decimal (p. ej. 8 en lugar de 8.0): se acepta y se convierte.
            val conv = if (esperado == "f" && p is Pref.I) Pref.F(p.v.toFloat()) else p
            if (esperado != null && esperado != real && !(esperado == "f" && p is Pref.I)) { rech.add("$k: se esperaba «$esperado» y llegó «$real»"); continue }
            ok[k] = conv
        }
        return Parsed(ok, om, rech)
    }
}

// ---------------------------------------------------------------------------------------------- Listas

data class TrackMeta(
    val uri: String,
    val nombre: String? = null,      // nombre de archivo con extensión
    val bytes: Long? = null,
    val duracionMs: Long? = null,
    val titulo: String? = null,
    val artista: String? = null,
    val huella: String? = null,      // huella PARCIAL (ver Fingerprint): una pista, no una identidad
    /** Lo que se recordaba antes de que la persona eligiera OTRO archivo para esta entrada. Solo se conserva. */
    val original: TrackMeta? = null,
)

class PlaylistDoc(
    val nombre: String?, val uris: List<String>, val index: Int, val positionMs: Long,
    val pistas: List<TrackMeta>?, val extra: Map<String, Any?>,
)

object PlaylistCodec {
    const val MAX_PISTAS = 100_000
    private val CONOCIDAS = setOf("version", "nombre", "uris", "index", "position", "pistas")

    @Suppress("UNCHECKED_CAST")
    fun parse(text: String): PlaylistDoc {
        val o = MiniJson.obj(text)
        val a = o["uris"] as? List<*> ?: throw BackupException("lista", "La lista no tiene «uris»")
        if (a.size > MAX_PISTAS) throw BackupException("lista", "Lista demasiado grande (${a.size})")
        val uris = a.map { (it as? String)?.takeIf { s -> s.isNotEmpty() && s.length <= 4096 } ?: throw BackupException("lista", "Entrada de lista no válida") }
        val index = ((o["index"] as? Number)?.toInt() ?: 0).let { if (uris.isEmpty()) 0 else it.coerceIn(0, uris.size - 1) }
        val pos = ((o["position"] as? Number)?.toLong() ?: 0L).coerceAtLeast(0L)
        var pistas: List<TrackMeta>? = null
        val pj = o["pistas"] as? List<*>
        if (pj != null && pj.size == uris.size) {
            pistas = pj.mapIndexed { i, x ->
                val m = x as? Map<String, Any?>
                // La URI de «uris» manda; si «pistas» trae otra, esa metadata no corresponde y se ignora (solo queda la URI).
                if (m == null || m["uri"] != uris[i]) TrackMeta(uris[i]) else meta(uris[i], m,
                    (m["original"] as? Map<String, Any?>)?.let { o -> meta(o["uri"] as? String ?: uris[i], o, null) })
            }
        }
        val extra = o.filterKeys { it !in CONOCIDAS }
        return PlaylistDoc((o["nombre"] as? String)?.take(200), uris, index, pos, pistas, extra)
    }

    private fun meta(uri: String, m: Map<String, Any?>, original: TrackMeta?) = TrackMeta(
        uri, m["nombre"] as? String, (m["bytes"] as? Number)?.toLong(), (m["duracionMs"] as? Number)?.toLong(),
        m["titulo"] as? String, m["artista"] as? String, m["huella"] as? String, original)

    private fun mapa(t: TrackMeta): Map<String, Any?> = LinkedHashMap<String, Any?>().apply {
        put("uri", t.uri); t.nombre?.let { put("nombre", it) }; t.bytes?.let { put("bytes", it) }
        t.duracionMs?.let { put("duracionMs", it) }; t.titulo?.let { put("titulo", it) }
        t.artista?.let { put("artista", it) }; t.huella?.let { put("huella", it) }
        t.original?.let { put("original", mapa(it.copy(original = null))) }
    }

    /** Siempre incluye «uris» (formato v1) para que versiones anteriores sigan leyendo la lista. */
    fun write(d: PlaylistDoc): String {
        val o = LinkedHashMap<String, Any?>()
        o["version"] = 2
        d.nombre?.let { o["nombre"] = it }
        o["uris"] = d.uris
        o["index"] = d.index
        o["position"] = d.positionMs
        d.pistas?.let { p -> o["pistas"] = p.map { mapa(it) } }
        o.putAll(d.extra)
        return MiniJson.write(o)
    }

    fun metaAt(d: PlaylistDoc, i: Int): TrackMeta = d.pistas?.getOrNull(i) ?: TrackMeta(d.uris[i])
}

/** Nombres de archivo de listas: «a/b» y «a:b» no deben pisarse, y «_x» no debe quedar oculta. */
object PlaylistNames {
    private val PROHIBIDOS = Regex("[\\\\/:*?\"<>|]")
    fun safe(name: String): String = name.trim().replace(PROHIBIDOS, "_").take(60).let { if (it.startsWith("_")) "-" + it.drop(1) else it }

    /** [existentes]: nombre de archivo → nombre original guardado dentro (null si la lista es antigua y no lo guarda). */
    fun fileFor(wanted: String, existentes: Map<String, String?>): String {
        val base = safe(wanted)
        var n = 1
        while (true) {
            val f = (if (n == 1) base else "$base ($n)") + ".json"
            if (!existentes.containsKey(f)) return f
            val dueño = existentes[f]
            if (dueño == null || dueño == wanted) return f   // misma lista (o lista antigua con ese nombre): se actualiza
            n++
        }
    }
}

// ---------------------------------------------------------------------------------------------- Huella parcial

/**
 * Huella PARCIAL: SHA-256 de los primeros 64 KB, los últimos 64 KB y el tamaño. Es barata, pero NO es identidad:
 * dos archivos distintos con los mismos extremos y tamaño dan la misma huella (p. ej. una edición en el centro),
 * y reetiquetar un MP3 (ID3 al inicio) cambia la huella aunque el audio sea igual. Solo sirve como evidencia.
 */
object Fingerprint {
    const val BLOQUE = 64 * 1024

    fun compute(size: Long, readAt: (offset: Long, len: Int) -> ByteArray?): String? {
        if (size <= 0) return null
        val md = MessageDigest.getInstance("SHA-256")
        val head = readAt(0, minOf(size, BLOQUE.toLong()).toInt()) ?: return null
        md.update(head)
        if (size > BLOQUE) {
            val tailLen = minOf(size - BLOQUE, BLOQUE.toLong()).toInt()
            md.update(readAt(size - tailLen, tailLen) ?: return null)
        }
        md.update(size.toString().toByteArray())
        return AtomicFiles.hex(md.digest())
    }

    fun ofBytes(b: ByteArray): String? = compute(b.size.toLong()) { off, len -> if (off + len > b.size) null else b.copyOfRange(off.toInt(), off.toInt() + len) }
}

// ---------------------------------------------------------------------------------------------- Reconocer canciones

data class Candidate(val uri: String, val nombre: String, val bytes: Long? = null, val duracionMs: Long? = null, val huella: String? = null)

enum class Nivel { FUERTE, PROBABLE, DUDOSA, DESCARTADA }
/** Ya no existe «AUTO»: con la evidencia disponible (nombre, tamaño, huella PARCIAL) nunca se sustituye una canción sin que la persona confirme. */
enum class Veredicto { CONFIRMAR, AMBIGUA, PERDIDA }

class Resultado(val veredicto: Veredicto, val elegida: Candidate?, val candidatas: List<Candidate>, val motivo: String, val nivel: Nivel? = null)

object TrackMatcher {
    const val TOLERANCIA_DURACION_MS = 1500L

    fun norm(s: String?) = s?.trim()?.lowercase()

    /** ¿Hay un dato que CONTRADICE que [c] sea la pista esperada? (tamaño, huella o duración distintos) */
    fun contradice(e: TrackMeta, c: Candidate): Boolean =
        (e.bytes != null && c.bytes != null && e.bytes != c.bytes) ||
            (e.huella != null && c.huella != null && e.huella != c.huella) ||
            (e.duracionMs != null && c.duracionMs != null && Math.abs(e.duracionMs - c.duracionMs) > TOLERANCIA_DURACION_MS)

    fun nivel(e: TrackMeta, c: Candidate): Nivel {
        if (contradice(e, c)) return Nivel.DESCARTADA
        val nombre = e.nombre != null && norm(e.nombre) == norm(c.nombre)
        val tam = e.bytes != null && c.bytes != null && e.bytes == c.bytes
        val hue = e.huella != null && c.huella != null && e.huella == c.huella
        val dur = e.duracionMs != null && c.duracionMs != null
        return when {
            nombre && tam && hue -> Nivel.FUERTE      // «fuerte» no es «exacta»: la huella es parcial
            (nombre && (tam || hue || dur)) || (!nombre && tam && hue) -> Nivel.PROBABLE
            else -> Nivel.DUDOSA                      // p. ej. solo coincide el nombre
        }
    }

    fun evaluar(e: TrackMeta, candidatas: List<Candidate>): Resultado {
        val niveles = candidatas.map { it to nivel(e, it) }
        val vivas = niveles.filter { it.second != Nivel.DESCARTADA }.sortedBy { it.second.ordinal }
        if (vivas.isEmpty()) {
            val m = if (candidatas.isEmpty()) "no hay archivos con ese nombre" else "hay archivos con ese nombre pero su tamaño, duración o huella no coinciden"
            return Resultado(Veredicto.PERDIDA, null, emptyList(), m)
        }
        if (vivas.size > 1) return Resultado(Veredicto.AMBIGUA, null, vivas.map { it.first }, "${vivas.size} archivos podrían ser esta canción")
        val (c, n) = vivas[0]
        // Ni siquiera la evidencia «fuerte» autoriza a sustituir sola: la huella es parcial. Solo la propone.
        val motivo = when (n) {
            Nivel.FUERTE -> "nombre, tamaño y huella parcial coinciden; la huella es parcial, así que falta tu confirmación"
            Nivel.PROBABLE -> "coincide en parte; falta evidencia"
            else -> "solo coincide el nombre"
        }
        return Resultado(Veredicto.CONFIRMAR, c, listOf(c), motivo, n)
    }
}

// ---------------------------------------------------------------------------------------------- Validar el .zip

object BackupLimits {
    const val MAX_ENTRADAS = 5000
    const val MAX_TOTAL = 512L * 1024 * 1024
    const val MAX_ENTRADA = 256L * 1024 * 1024
    const val MAX_JSON = 16 * 1024 * 1024
    const val MAX_RAZON = 100            // descomprimido : comprimido
    const val RAZON_LIBRE_HASTA = 1024L * 1024   // por debajo de 1 MB no se exige razón (JSON pequeños comprimen mucho)
    val DIRS = listOf("playlists", "skins", "miwinamp", "textures", "radio")
    const val FORMATO = "kosmofonic-respaldo"
    const val MANIFIESTO_ACTUAL = 3
    const val MAX_ZIP = MAX_TOTAL + 32L * 1024 * 1024   // lo que se acepta copiar antes de validar
}

class EntryInfo(val bytes: Long, val sha256: String)

class ValidatedBackup(
    val version: Int,                          // 1 = sin manifiesto; 2 = manifiesto que NO cubría ajustes.json; 3 = manifiesto que cubre todo
    val verificado: Boolean,                   // true solo si TODO (incluido ajustes.json) coincidió con el manifiesto: solo en v3
    val entradas: Map<String, EntryInfo>,      // rutas normalizadas «dir/archivo» de datos
    val ajustes: SettingsCodec.Parsed,
    val ignoradas: List<String>,
    val totalBytes: Long,
    val advertencias: List<String>,
    val ajustesTexto: String,                  // el texto EXACTO de ajustes.json que se validó (se usa tal cual: no se vuelve a leer del zip)
    val ajustesSha256: String,
    /** Entradas de «playlists/» que NO se restauran (ruta → motivo): nunca llegan a pisar lo vivo (KOS-27). */
    val invalidas: Map<String, String> = emptyMap(),
    /** Lo que ya faltaba, o venía de una copia anterior, cuando se creó el respaldo (KOS-33). */
    val alCrear: List<Pair<String, String>> = emptyList(),
    val alCrearTotal: Int = 0,
)

/**
 * Un respaldo creado con omisiones lo dice en su manifiesto, para que al restaurarlo no parezca completo (KOS-33).
 * Va dentro de «conteos»: las versiones anteriores no lo miran. Es informativo y no cambia qué se restaura, así que
 * un dato raro se ignora en vez de rechazar el respaldo.
 */
object IncidenciasRespaldo {
    const val MAX = 500
    private const val LISTA = "incidencias"
    private const val TOTAL = "incidencias_total"

    fun conteos(fuera: List<Omision>): Map<String, Any?> = if (fuera.isEmpty()) emptyMap() else mapOf(
        LISTA to fuera.take(MAX).map { linkedMapOf("nombre" to InformeRestauracion.limpiar(it.nombre), "motivo" to InformeRestauracion.limpiar(it.motivo)) },
        TOTAL to fuera.size,
    )

    /** (detalle, total). Los respaldos anteriores no traen nada. */
    fun leer(manifiesto: String): Pair<List<Pair<String, String>>, Int> {
        val c = MiniJson.obj(manifiesto)["conteos"] as? Map<*, *> ?: return emptyList<Pair<String, String>>() to 0
        val lista = (c[LISTA] as? List<*>).orEmpty().take(MAX).mapNotNull { x ->
            val o = x as? Map<*, *> ?: return@mapNotNull null
            val n = o["nombre"] as? String ?: return@mapNotNull null
            InformeRestauracion.limpiar(n) to InformeRestauracion.limpiar(o["motivo"] as? String ?: "sin detalle")
        }
        val total = (c[TOTAL] as? Number)?.toInt() ?: 0
        return lista to maxOf(total, lista.size)
    }
}

/** Qué tiene que ser lo que viene en «radio/»: solo el archivo de favoritas y recientes, legible y acotado. */
object ContenidoRadio {
    const val CARPETA = LibroRadio.CARPETA + "/"

    fun motivoInvalido(ruta: String, bytes: ByteArray?): String? = when {
        ruta != LibroRadio.RUTA -> "no es un archivo de emisoras que esta versión restaure"
        bytes == null -> "demasiado grande para leerse con seguridad"
        runCatching { LibroRadio.leer(bytes.toString(Charsets.UTF_8)) }.isFailure -> "las emisoras guardadas están dañadas o mal formadas"
        else -> null
    }
}

/** Qué tiene que ser cada archivo de «playlists/» de un respaldo. La misma regla al exportar y al restaurar. */
object ContenidoRespaldo {
    const val CARPETA = "playlists/"
    const val POSICION = "_posicion.json"

    /** null = se puede restaurar. [bytes] es null cuando pasa de [BackupLimits.MAX_JSON] (no se llegó a guardar en memoria). */
    fun motivoInvalido(archivo: String, bytes: ByteArray?): String? {
        if (!archivo.endsWith(".json")) return "no es una lista"
        if (bytes == null) return "demasiado grande para leerse con seguridad"
        return try {
            val t = bytes.toString(Charsets.UTF_8)
            when (archivo) {
                POSICION -> MiniJson.obj(t).let { if (it["index"] !is Number || it["position"] !is Number) throw BackupException("lista", "posición") }
                PendientesRespaldo.ARCHIVO -> PendientesStore.deTextoEstricto(t)
                else -> PlaylistCodec.parse(t)
            }
            null
        } catch (e: Exception) { "está dañada o mal formada" }
    }
}

object BackupValidator {
    /** Nombre normalizado: «ajustes.json», «manifest.json» o «dir/archivo» (dir permitido). null = entrada que se ignora. */
    fun limpiarNombre(raw: String): String? {
        val n = raw.replace('\\', '/')
        if (n.isEmpty() || n.contains('\u0000') || n.startsWith("/") || n.contains(":") || n.split('/').any { it == ".." || it == "." })
            throw BackupException("ruta", "Ruta peligrosa dentro del respaldo: «$raw»")
        if (n.endsWith("/")) return null
        if (n == "ajustes.json" || n == "manifest.json") return n
        val partes = n.split('/')
        if (partes.size != 2 || partes[0] !in BackupLimits.DIRS) return null   // otras carpetas: se ignoran, como antes
        val f = partes[1]
        if (f.isEmpty() || f.startsWith(".") || f.length > 200 || f.endsWith(".tmp")) throw BackupException("ruta", "Nombre de archivo no válido dentro del respaldo: «$raw»")
        return n
    }

    /** Motivo (para la persona) de una entrada que [limpiarNombre] ignora. No incluye contenido, solo la ruta dentro del zip. */
    fun motivoIgnorada(raw: String): String {
        val partes = raw.replace('\\', '/').split('/')
        return when {
            partes.size == 1 -> "archivo suelto fuera de las carpetas que usa la app"
            partes[0] !in BackupLimits.DIRS -> "carpeta «${partes[0].take(40)}» que esta versión no restaura"
            else -> "está dentro de una subcarpeta; solo se restauran los archivos directos de «${partes[0]}»"
        }
    }

    /** Abre el .zip; un archivo truncado o que no es zip da un error claro en vez de una excepción técnica. */
    fun abrir(f: File): ZipFile = try { ZipFile(f) } catch (x: java.io.IOException) {
        throw BackupException("dañado", "No es un respaldo válido: el archivo está incompleto o dañado (${x.message})")
    }

    fun validar(zip: ZipFile): ValidatedBackup {
        val lista = zip.entries().toList()
        if (lista.size > BackupLimits.MAX_ENTRADAS) throw BackupException("limite", "El respaldo tiene demasiadas entradas (${lista.size})")
        val datos = LinkedHashMap<String, EntryInfo>(); val ignoradas = ArrayList<String>()
        val vistos = HashSet<String>(); var total = 0L
        var ajustesTxt: String? = null; var manifestTxt: String? = null; var ajustesInfo: EntryInfo? = null
        val invalidas = LinkedHashMap<String, String>()
        for (e in lista) {
            val nombre = limpiarNombre(e.name)
            if (nombre == null) { if (!e.isDirectory) ignoradas.add(e.name); continue }
            if (!vistos.add(nombre.lowercase())) throw BackupException("duplicado", "El respaldo repite la entrada «$nombre»")
            val esJson = nombre == "ajustes.json" || nombre == "manifest.json"
            val esLista = nombre.startsWith(ContenidoRespaldo.CARPETA)
            val esRadio = nombre.startsWith(ContenidoRadio.CARPETA)
            var buf = if (esJson || esLista || esRadio) java.io.ByteArrayOutputStream() else null
            val md = MessageDigest.getInstance("SHA-256")
            val crc = java.util.zip.CRC32()
            var n = 0L
            try {
                zip.getInputStream(e).use { ins ->
                    val b = ByteArray(64 * 1024)
                    while (true) {
                        val r = ins.read(b); if (r < 0) break
                        n += r
                        if (n > BackupLimits.MAX_ENTRADA || (esJson && n > BackupLimits.MAX_JSON)) throw BackupException("limite", "«$nombre» es demasiado grande")
                        if (total + n > BackupLimits.MAX_TOTAL) throw BackupException("limite", "El respaldo descomprimido supera el límite")
                        if (esLista && n > BackupLimits.MAX_JSON) buf = null          // no se acumula en memoria
                        if (esRadio && n > LibroRadio.MAX_BYTES) buf = null
                        md.update(b, 0, r); crc.update(b, 0, r); buf?.write(b, 0, r)
                    }
                }
            } catch (x: ZipException) { throw BackupException("dañado", "El archivo está dañado o incompleto («$nombre»: ${x.message})") }
            catch (x: java.io.EOFException) { throw BackupException("dañado", "El archivo está incompleto («$nombre»)") }
            // ZipFile no comprueba el CRC de las entradas «stored»: se comprueba aquí, para que un byte alterado no pase.
            if (e.crc != -1L && crc.value != e.crc) throw BackupException("dañado", "«$nombre» está dañado (su suma CRC no coincide)")
            val comp = e.compressedSize
            if (n > BackupLimits.RAZON_LIBRE_HASTA && comp > 0 && n / comp > BackupLimits.MAX_RAZON)
                throw BackupException("limite", "«$nombre» tiene una razón de compresión sospechosa (posible zip bomba)")
            total += n
            when (nombre) {
                "ajustes.json" -> { ajustesTxt = buf!!.toString("UTF-8"); ajustesInfo = EntryInfo(n, AtomicFiles.hex(md.digest())) }
                "manifest.json" -> manifestTxt = buf!!.toString("UTF-8")
                else -> {
                    datos[nombre] = EntryInfo(n, AtomicFiles.hex(md.digest()))
                    if (esLista) ContenidoRespaldo.motivoInvalido(nombre.removePrefix(ContenidoRespaldo.CARPETA), buf?.toByteArray())
                        ?.let { invalidas[nombre] = it }
                    if (esRadio) ContenidoRadio.motivoInvalido(nombre, buf?.toByteArray())?.let { invalidas[nombre] = it }
                }
            }
        }
        // La posición es de la cola: si la cola no entra, tampoco su posición.
        val posicion = ContenidoRespaldo.CARPETA + ContenidoRespaldo.POSICION
        if (ContenidoRespaldo.CARPETA + PlaylistRepo.CURRENT in invalidas && posicion in datos) invalidas[posicion] = "pertenece a una cola que no se restaura"
        val aj = ajustesTxt ?: throw BackupException("estructura", "No es un respaldo de Kosmofonic: falta ajustes.json")
        val ajustes = SettingsCodec.parse(aj)
        val adv = ArrayList<String>()
        for (r in ajustes.rechazadas) adv.add("Ajuste no restaurado — $r")
        // Las listas del respaldo deben ser legibles ANTES de tocar nada.
        val ai = ajustesInfo!!
        return if (manifestTxt != null) {
            val mv = verificarManifiesto(manifestTxt, datos, ai)
            val (alCrear, alCrearTotal) = IncidenciasRespaldo.leer(manifestTxt)
            if (mv < 3) adv.add("Respaldo con formato 2 anterior: sus archivos se comprobaron con sumas, pero ajustes.json no estaba incluido en ellas; los ajustes solo se validaron por tipo y límites.")
            ValidatedBackup(mv, mv >= 3, datos, ajustes, ignoradas, total, adv, aj, ai.sha256, invalidas, alCrear, alCrearTotal)
        } else {
            adv.add("Respaldo anterior sin manifiesto: no se pueden comprobar sumas de verificación (solo estructura y límites).")
            ValidatedBackup(1, false, datos, ajustes, ignoradas, total, adv, aj, ai.sha256, invalidas)
        }
    }

    @Suppress("UNCHECKED_CAST")
    /** Devuelve la versión del manifiesto (2 o 3). En v3 «ajustes.json» DEBE estar declarado y coincidir ([ajustes]). */
    fun verificarManifiesto(txt: String, datos: Map<String, EntryInfo>, ajustes: EntryInfo? = null): Int {
        val m = MiniJson.obj(txt)
        if (m["formato"] != BackupLimits.FORMATO) throw BackupException("manifiesto", "El manifiesto no es de Kosmofonic")
        val v = (m["version"] as? Number)?.toInt() ?: throw BackupException("manifiesto", "El manifiesto no indica versión")
        if (v > BackupLimits.MANIFIESTO_ACTUAL) throw BackupException("version", "Este respaldo es de una versión más nueva de Kosmofonic (v$v); actualiza la app para restaurarlo")
        if (v < 2) throw BackupException("manifiesto", "Versión de manifiesto no válida (v$v)")
        val arch = m["archivos"] as? List<*> ?: throw BackupException("manifiesto", "El manifiesto no lista archivos")
        val declarados = HashMap<String, EntryInfo>()
        for (x in arch) {
            val o = x as? Map<String, Any?> ?: throw BackupException("manifiesto", "Entrada de manifiesto no válida")
            val ruta = o["ruta"] as? String; val b = (o["bytes"] as? Number)?.toLong(); val s = o["sha256"] as? String
            if (ruta == null || b == null || s == null) throw BackupException("manifiesto", "Entrada de manifiesto incompleta")
            if (declarados.put(ruta, EntryInfo(b, s)) != null) throw BackupException("duplicado", "El manifiesto repite «$ruta»")
        }
        val reales: Map<String, EntryInfo> = if (v >= 3) {
            val aj = ajustes ?: throw BackupException("manifiesto", "Falta el dato de ajustes.json para verificarlo")
            if ("ajustes.json" !in declarados) throw BackupException("faltante", "El manifiesto (v$v) no incluye ajustes.json: no se puede comprobar su integridad")
            datos + ("ajustes.json" to aj)
        } else datos
        for ((ruta, d) in declarados) {
            val real = reales[ruta] ?: throw BackupException("faltante", "Falta en el respaldo: «$ruta»")
            if (real.bytes != d.bytes || real.sha256 != d.sha256) throw BackupException("suma", "El archivo «$ruta» no coincide con su suma de verificación (dañado o modificado)")
        }
        for (ruta in reales.keys) if (ruta !in declarados) throw BackupException("sobrante", "El respaldo contiene «$ruta», que el manifiesto no declara")
        val esperado = huellaManifiesto(declarados)
        val dado = m["sha256_manifiesto"] as? String
        if (dado != null && dado != esperado) throw BackupException("suma", "La suma global del manifiesto no coincide")
        if (v >= 3 && dado == null) throw BackupException("manifiesto", "El manifiesto v$v no trae su suma global")
        return v
    }

    fun huellaManifiesto(d: Map<String, EntryInfo>): String =
        AtomicFiles.sha256(d.toSortedMap().entries.joinToString("\n") { "${it.key}|${it.value.bytes}|${it.value.sha256}" }.toByteArray())

    /** [datos] debe incluir «ajustes.json» cuando [version] = 3 (el formato actual). La versión 2 solo existe para pruebas de compatibilidad. */
    fun manifiesto(datos: Map<String, EntryInfo>, appVersion: String, conteos: Map<String, Any?>, version: Int = BackupLimits.MANIFIESTO_ACTUAL): String = MiniJson.write(
        linkedMapOf(
            "formato" to BackupLimits.FORMATO, "version" to version, "creado" to System.currentTimeMillis(), "app" to appVersion,
            "conteos" to conteos,
            "archivos" to datos.toSortedMap().map { linkedMapOf("ruta" to it.key, "bytes" to it.value.bytes, "sha256" to it.value.sha256) },
            "sha256_manifiesto" to huellaManifiesto(datos),
        ), indent = true,
    )
}

// ---------------------------------------------------------------------------------------------- Restauración con diario

interface PrefsPort {
    fun snapshot(): Map<String, Pref>
    /** Aplica TODO en una sola operación atómica (commit). Devuelve false si no se pudo. */
    fun reemplazar(valores: Map<String, Pref>, quitar: Set<String>): Boolean
}

/** Solo para pruebas: simula que el proceso muere en un punto (no la atrapa ningún rollback propio). */
class SimulatedCrash(m: String) : Error(m)

/** Nunca cuenta más bytes que los libres físicamente ni que los asignables a la app. */
internal fun espacioConservador(disponible: Long, asignable: Long): Long =
    minOf(disponible, asignable).coerceAtLeast(0L)

class RestoreEngine(
    private val base: File,
    private val prefs: PrefsPort,
    private val espacioLibre: () -> Long,          // plataforma o prueba: inyectar bytes efectivamente disponibles
    private val punto: (String) -> Unit = {},      // gancho de pasos (pruebas de interrupción)
    private val ahora: () -> Long = { System.currentTimeMillis() },
    private val movedor: Movedor = AtomicFiles.MOVEDOR,
) {
    companion object {
        const val RETENCION_MS = 7L * 24 * 3600 * 1000
        private const val PREVIOS = "pendientes-previos.json"
        private const val DEL_RESPALDO = "pendientes-del-respaldo.json"
    }

    private val raiz get() = File(base, "restauracion")
    private val diarioF get() = File(raiz, "diario.json")
    private fun staging(id: String) = File(File(raiz, "staging"), id)
    private fun merge(id: String) = File(File(raiz, "merge"), id)
    private fun previo(id: String) = File(File(raiz, "previo"), id)

    class Resumen(val id: String, val archivos: Int, val ajustes: Int, val previo: File, val avisos: List<String> = emptyList())
    /** [fallida] = había algo por deshacer y NO se pudo: nunca debe mostrarse como éxito ni permitir otra restauración. */
    class Recuperacion(val huboInterrupcion: Boolean, val revertida: Boolean, val detalle: String, val fallida: Boolean = false)

    private fun leerDiario(): MutableMap<String, Any?>? =
        if (!diarioF.exists()) null else runCatching { MiniJson.obj(diarioF.readText()).toMutableMap() }.getOrNull()
    private fun guardarDiario(d: Map<String, Any?>) = AtomicFiles.write(diarioF, MiniJson.write(d, indent = true))

    // ----- Fase 1: extraer a una carpeta aparte (no toca nada vivo)
    fun preparar(zipFile: File, v: ValidatedBackup, ajustesTxt: String = v.ajustesTexto): String {
        pendienteSinResolver()?.let { throw BackupException("recuperacion", it) }
        if (AtomicFiles.sha256(ajustesTxt.toByteArray(Charsets.UTF_8)) != v.ajustesSha256) throw BackupException("suma", "Los ajustes que se iban a aplicar no son los que se validaron")
        val necesario = v.totalBytes * 2 + 16L * 1024 * 1024
        if (espacioLibre() < necesario) throw BackupException("espacio", "No hay espacio suficiente para restaurar con seguridad (hacen falta ${necesario / 1048576} MB libres)")
        var id = ahora().toString(); var n = 1
        while (staging(id).exists() || previo(id).exists()) id = "${ahora()}-${n++}"   // nunca se reutiliza una carpeta anterior
        val st = staging(id)
        try {
            st.mkdirs()
            ZipFile(zipFile).use { z ->
                for (e in z.entries()) {
                    val n = BackupValidator.limpiarNombre(e.name) ?: continue
                    if (n == "ajustes.json" || n == "manifest.json") continue
                    val dest = File(File(st, n.substringBefore('/')).apply { mkdirs() }, n.substringAfter('/'))
                    val md = MessageDigest.getInstance("SHA-256"); var cnt = 0L
                    FileOutputStream(dest).use { o ->
                        z.getInputStream(e).use { ins -> val b = ByteArray(64 * 1024); while (true) { val r = ins.read(b); if (r < 0) break; o.write(b, 0, r); md.update(b, 0, r); cnt += r } }
                        o.flush(); o.fd.sync()
                    }
                    val esperado = v.entradas[n]
                    if (esperado == null || esperado.bytes != cnt || esperado.sha256 != AtomicFiles.hex(md.digest()))
                        throw BackupException("suma", "«$n» cambió mientras se extraía (¿se modificó el archivo?)")
                }
            }
            File(st, "ajustes.json").writeText(ajustesTxt)
            punto("extraido")
            guardarDiario(linkedMapOf("id" to id, "estado" to "preparado", "creado" to ahora(), "dirs" to emptyList<String>(), "hecho" to emptyList<String>()))
        } catch (x: Exception) { runCatching { st.deleteRecursively() }; throw x }
        return id
    }

    // ----- Fase 2: aplicar con diario; si algo falla (excepción) se revierte solo
    fun aplicar(id: String, v: ValidatedBackup): Resumen {
        val st = staging(id)
        try { return aplicarInterno(id, v, st) }
        catch (x: Exception) {
            val fallo = try { revertir(id); null } catch (y: Exception) { y }
            val causa = x.message ?: x.javaClass.simpleName
            if (fallo != null) throw BackupException("reversion_fallida",
                "La restauración falló ($causa) y NO se pudo deshacer por completo (${fallo.message}).", EstadoDatos.INCIERTOS)
            // Los mensajes no afirman nada sobre los datos: eso lo dice [EstadoDatos], que aquí es REVERTIDOS porque revertir() terminó sin error.
            throw BackupException(if (x is BackupException) x.codigo else "aplicar", causa, EstadoDatos.REVERTIDOS)
        }
    }

    private fun aplicarInterno(id: String, v: ValidatedBackup, st: File): Resumen {
        val pv = previo(id).apply { mkdirs() }
        // 1) foto de los ajustes actuales (para poder volver)
        val previos = prefs.snapshot()
        // Foto completa (incluidas las claves locales): es lo que se usa para volver atrás.
        AtomicFiles.write(File(pv, "ajustes-previos-completo.json"), MiniJson.write(rawEncode(previos)))
        punto("foto_ajustes")
        // Las revisiones pendientes no son una lista: se sacan del montaje y se combinan aparte.
        val pendientesF = File(st, PendientesRespaldo.RUTA)
        var pendientesTxt: String? = null
        val avisos = ArrayList<String>()
        // Lo que no pasó la revisión se quita del montaje ANTES de mezclar: lo vivo con ese nombre queda como está.
        for (ruta in v.invalidas.keys) File(st, ruta).delete()
        if (pendientesF.isFile) {
            if (pendientesF.length() <= BackupLimits.MAX_JSON) pendientesTxt = pendientesF.readText()
            else avisos.add("Las revisiones pendientes del respaldo son demasiado grandes: no se restauraron.")
            pendientesF.delete()
        }
        // Las emisoras tampoco se copian encima: lo del montaje pasa a ser la combinación con lo que ya hay.
        combinarRadio(st, avisos)
        val dirs = BackupLimits.DIRS.filter { File(st, it).isDirectory }
        val existia = dirs.filter { File(base, it).isDirectory }
        val d = leerDiario() ?: linkedMapOf<String, Any?>("id" to id)
        d["estado"] = "aplicando"; d["dirs"] = dirs; d["existia"] = existia; d["hecho"] = emptyList<String>(); d["en_curso"] = null
        guardarDiario(d)
        punto("diario_aplicando")
        // 2) por carpeta: mezcla (copia de lo vivo + lo del respaldo) y dos renombrados
        val hecho = ArrayList<String>()
        for (dir in dirs) {
            val vivo = File(base, dir); val mz = File(merge(id), dir)
            mz.deleteRecursively(); mz.mkdirs()
            if (vivo.isDirectory) vivo.copyRecursively(mz, overwrite = true)
            File(st, dir).copyRecursively(mz, overwrite = true)
            punto("mezcla:$dir")
            d["en_curso"] = dir; guardarDiario(d)
            punto("en_curso:$dir")
            if (vivo.exists() && !vivo.renameTo(File(pv, dir))) throw BackupException("io", "No pude apartar «$dir» antes de reemplazarla")
            punto("apartada:$dir")
            if (!mz.renameTo(vivo)) throw BackupException("io", "No pude colocar «$dir» restaurada")
            punto("colocada:$dir")
            hecho.add(dir); d["hecho"] = hecho.toList(); d["en_curso"] = null; guardarDiario(d)
        }
        // 3) ajustes (una sola operación)
        val nuevos = v.ajustes.valores
        // Como en v1, solo se sobrescribe: no se borran ajustes que el respaldo no menciona ni las claves locales.
        if (!prefs.reemplazar(nuevos, emptySet())) throw BackupException("ajustes", "No pude guardar los ajustes")
        punto("ajustes_aplicados")
        if (pendientesTxt != null) combinarPendientes(pendientesTxt, v, d, pv, avisos)
        // 4) verificar lo colocado contra lo validado
        for ((ruta, info) in v.entradas) {
            if (ruta == PendientesRespaldo.RUTA || ruta == LibroRadio.RUTA || ruta in v.invalidas) continue
            val f = File(base, ruta)
            if (!f.isFile || f.length() != info.bytes) throw BackupException("verificacion", "Después de restaurar, «$ruta» no coincide")
            if (v.verificado) {
                val md = MessageDigest.getInstance("SHA-256")
                f.inputStream().use { ins: InputStream -> val b = ByteArray(64 * 1024); while (true) { val r = ins.read(b); if (r < 0) break; md.update(b, 0, r) } }
                if (AtomicFiles.hex(md.digest()) != info.sha256) throw BackupException("verificacion", "Después de restaurar, la suma de «$ruta» no coincide")
            }
        }
        punto("verificado")
        d["estado"] = "terminado"; d["terminado"] = ahora(); guardarDiario(d)
        punto("terminado")
        runCatching { st.deleteRecursively() }; runCatching { merge(id).deleteRecursively() }
        return Resumen(id, v.entradas.size - v.invalidas.size, nuevos.size, pv, avisos)
    }

    /**
     * Favoritas y recientes: las del teléfono se conservan y del respaldo se añaden las que faltan. Si las del teléfono
     * no se pueden leer, no se tocan. Deja en el montaje el archivo ya combinado: la mezcla por carpetas (y su reversión)
     * hace lo demás.
     */
    private fun combinarRadio(st: File, avisos: MutableList<String>) {
        val montado = File(st, LibroRadio.RUTA)
        fun quitar() {
            montado.delete()
            val carpeta = File(st, LibroRadio.CARPETA)
            if (carpeta.list()?.isEmpty() == true) carpeta.delete()
        }
        if (!montado.isFile) return quitar()
        val delRespaldo = runCatching { LibroRadio.leer(montado.readText()) }.getOrNull()
        if (delRespaldo == null) { avisos.add("Las emisoras del respaldo no se pudieron leer: no se restauraron."); return quitar() }
        val local = LibroRadio.deDisco(base)
        if (local == null) {
            avisos.add("Las emisoras guardadas en este teléfono no se pudieron leer: se dejaron como estaban y no se combinaron.")
            return quitar()
        }
        val c = local.combinar(delRespaldo.libro)
        if (delRespaldo.descartadas > 0) avisos.add("${delRespaldo.descartadas} emisoras del respaldo no son válidas: no se restauraron.")
        if (c.sinLugar > 0) avisos.add("${c.sinLugar} emisoras favoritas del respaldo no caben (máximo ${LibroRadio.MAX_FAVORITAS}).")
        montado.writeText(c.libro.aTexto())
    }

    /**
     * Combina solo si es seguro (KOS-28). Si lo del teléfono no se puede leer completo, no se toca. Antes de escribir se
     * guardan el archivo principal Y su copia, para que una reversión devuelva los dos.
     */
    private fun combinarPendientes(texto: String, v: ValidatedBackup, d: MutableMap<String, Any?>, pv: File, avisos: MutableList<String>) {
        fun apartarDelRespaldo() { File(pv, DEL_RESPALDO).writeText(texto) }
        val delRespaldo = runCatching { PendientesStore.deTextoEstricto(texto) }.getOrNull()
        if (delRespaldo == null) { apartarDelRespaldo(); avisos.add("Las revisiones pendientes del respaldo no se pudieron leer: no se restauraron."); return }
        if (delRespaldo.descartadas > 0) {
            apartarDelRespaldo()
            avisos.add("${delRespaldo.descartadas} revisiones pendientes del respaldo no son válidas: no se restauraron.")
        }
        val locales = PendientesStore.cargarCompletos(base)
        if (locales == null) {
            apartarDelRespaldo()
            avisos.add("Las revisiones pendientes de este teléfono no se pudieron leer completas: se dejaron como estaban y no se combinaron con las del respaldo.")
            return
        }
        val vivo = PendientesStore.archivo(base); val copia = File(vivo.path + ".bak")
        val habia = ArrayList<String>()
        if (vivo.exists()) { vivo.copyTo(File(pv, PREVIOS), overwrite = true); habia.add("principal") }
        if (copia.exists()) { copia.copyTo(File(pv, "$PREVIOS.bak"), overwrite = true); habia.add("copia") }
        d["pendientes"] = true; d["pendientes_habia"] = habia; guardarDiario(d)
        punto("pendientes_copiados")
        val listas = HashMap<String, List<String>>()
        for (f in File(base, "playlists").listFiles()?.filter { it.isFile && it.name.endsWith(".json") && it.length() <= BackupLimits.MAX_JSON }.orEmpty())
            runCatching { PlaylistCodec.parse(f.readText()).uris }.getOrNull()?.let { listas[f.name] = it }
        val restauradas = v.entradas.keys.filter { it.startsWith("playlists/") && it !in v.invalidas }.map { it.removePrefix("playlists/") }.toSet()
        PendientesStore.guardar(base, PendientesRespaldo.combinar(locales, delRespaldo.lista, restauradas, listas))
        punto("pendientes_aplicados")
    }

    /** Deja [destino] como estaba antes: con el contenido de [copia] o, si no existía, sin archivo. Se puede repetir. */
    private fun devolver(destino: File, copia: File, existia: Boolean) {
        if (!existia) { if (destino.exists() && !destino.delete()) throw BackupException("io", "No pude quitar «${destino.name}»"); return }
        if (!copia.isFile) throw BackupException("io", "Falta la copia anterior de «${destino.name}»")
        destino.parentFile?.mkdirs()
        val tmp = File(destino.parentFile, destino.name + ".tmp")
        FileOutputStream(tmp).use { o -> copia.inputStream().use { it.copyTo(o) }; o.flush(); o.fd.sync() }
        try { AtomicFiles.reemplazar(tmp, destino, movedor) }
        catch (e: java.io.IOException) { throw BackupException("io", "No pude devolver «${destino.name}»") }
        // No se da por devuelto sin comprobarlo. La copia anterior se conserva para reintentar.
        if (!destino.isFile || !destino.readBytes().contentEquals(copia.readBytes()))
            throw BackupException("io", "«${destino.name}» no quedó como estaba")
    }

    private fun rawEncode(m: Map<String, Pref>): Map<String, Any?> = m.toSortedMap().mapValues { (_, v) ->
        when (v) {
            is Pref.B -> mapOf("t" to "b", "v" to v.v); is Pref.I -> mapOf("t" to "i", "v" to v.v); is Pref.L -> mapOf("t" to "l", "v" to v.v)
            is Pref.F -> mapOf("t" to "f", "v" to v.v.toDouble()); is Pref.S -> mapOf("t" to "s", "v" to v.v); is Pref.SET -> mapOf("t" to "set", "v" to v.v.sorted())
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun leerRaw(f: File): Map<String, Pref> {
        val o = MiniJson.obj(f.readText())
        val out = LinkedHashMap<String, Pref>()
        for ((k, raw) in o) {
            val m = raw as Map<String, Any?>; val v = m["v"]
            out[k] = when (m["t"]) {
                "b" -> Pref.B(v as Boolean); "i" -> Pref.I((v as Number).toInt()); "l" -> Pref.L((v as Number).toLong())
                "f" -> Pref.F((v as Number).toFloat()); "s" -> Pref.S(v as String)
                else -> Pref.SET((v as List<*>).map { it as String }.toSet())
            }
        }
        return out
    }

    /** Devuelve todo al estado anterior. Idempotente: se puede repetir tras una caída durante la reversión. */
    private fun revertir(id: String) {
        val d = leerDiario() ?: linkedMapOf<String, Any?>("id" to id)
        val dirs = (d["dirs"] as? List<*>)?.map { it.toString() } ?: emptyList()
        val existia = (d["existia"] as? List<*>)?.map { it.toString() }?.toSet() ?: emptySet()
        val hecho = (d["hecho"] as? List<*>)?.map { it.toString() }?.toSet() ?: emptySet()
        val enCurso = d["en_curso"] as? String
        val pv = previo(id)
        for (dir in dirs.reversed()) {
            if (dir !in hecho && dir != enCurso) continue
            val vivo = File(base, dir); val apartada = File(pv, dir)
            if (apartada.exists()) { vivo.deleteRecursively(); if (!apartada.renameTo(vivo)) throw BackupException("io", "No pude devolver «$dir» a su lugar") }
            else if (dir !in existia) vivo.deleteRecursively()    // no existía antes: lo que haya es lo restaurado
            // si existía y no está apartada: el renombrado nunca ocurrió, lo vivo es lo original
            punto("revertida:$dir")
        }
        if (d["pendientes"] == true) {
            val vivo = PendientesStore.archivo(base); val copia = File(pv, PREVIOS)
            val habia = (d["pendientes_habia"] as? List<*>)?.map { it.toString() }
            if (habia == null) {                 // registro escrito por una versión anterior: solo guardaba el principal
                devolver(vivo, copia, copia.exists())
                val bak = File(vivo.path + ".bak")
                if (bak.exists() && !bak.delete()) throw BackupException("io", "No pude quitar «${bak.name}»")
            } else {
                devolver(vivo, copia, "principal" in habia)
                punto("devuelto:principal")
                devolver(File(vivo.path + ".bak"), File(pv, "$PREVIOS.bak"), "copia" in habia)
                punto("devuelto:copia")
            }
        }
        val fotoCompleta = File(pv, "ajustes-previos-completo.json")
        if (fotoCompleta.exists()) {
            val foto = leerRaw(fotoCompleta)
            val actuales = prefs.snapshot().keys
            if (!prefs.reemplazar(foto, actuales.filter { it !in foto && !SettingsCodec.excluida(it) }.toSet())) throw BackupException("ajustes", "No pude devolver los ajustes")
        }
        d["estado"] = "revertido"; d["revertido"] = ahora(); guardarDiario(d)
        runCatching { staging(id).deleteRecursively() }; runCatching { merge(id).deleteRecursively() }
    }

    /**
     * Si hay algo sin deshacer (restauración interrumpida cuya reversión falló, o un registro ilegible con restos),
     * devuelve el texto que explica por qué no se debe restaurar, respaldar ni confirmar nada más. null = todo en orden.
     */
    fun pendienteSinResolver(): String? {
        if (diarioF.exists()) {
            val d = leerDiario() ?: return if (hayRestos()) MSG_ILEGIBLE else null
            if (d["estado"] == "aplicando") return "Hay una restauración interrumpida que todavía no se pudo deshacer. Abre de nuevo la app para reintentarlo antes de restaurar o respaldar."
        }
        return null
    }

    private fun hayRestos(): Boolean = listOf("previo", "staging", "merge").any { n -> File(raiz, n).listFiles()?.isNotEmpty() == true }
    private val MSG_ILEGIBLE = "El registro de la última restauración está dañado y hay datos anteriores guardados en restauracion/previo. No se puede saber si quedó algo a medias."

    /** Al arrancar la app: si una restauración quedó a medias, se revierte; limpia lo antiguo. NUNCA lanza: un fallo se devuelve como [Recuperacion.fallida]. */
    fun recuperar(): Recuperacion = try { recuperarInterno() } catch (x: Exception) {
        Recuperacion(true, false, "No se pudo deshacer una restauración interrumpida (${x.message}). Tus datos pueden estar a medias.", fallida = true)
    }

    private fun recuperarInterno(): Recuperacion {
        if (diarioF.exists() && leerDiario() == null) {
            if (hayRestos()) return Recuperacion(true, false, MSG_ILEGIBLE, fallida = true)
            diarioF.delete()
        }
        val d = leerDiario()
        if (d == null) { runCatching { File(raiz, "staging").deleteRecursively(); File(raiz, "merge").deleteRecursively() }; return Recuperacion(false, false, "sin restauraciones pendientes") }
        val id = d["id"]?.toString() ?: return Recuperacion(true, false, "El registro de restauración no tiene identificador", fallida = true)
        return when (d["estado"]) {
            "preparado" -> { runCatching { staging(id).deleteRecursively() }; guardarDiario(d.apply { put("estado", "cancelado") }); Recuperacion(true, false, "se canceló una restauración que no había empezado a aplicarse; tus datos no cambiaron") }
            "aplicando" -> { revertir(id); Recuperacion(true, true, "una restauración se interrumpió y se revirtió; tus datos anteriores están como antes") }
            "terminado" -> {
                val t = (d["terminado"] as? Number)?.toLong() ?: 0L
                if (ahora() - t > RETENCION_MS) runCatching { previo(id).deleteRecursively() }
                Recuperacion(false, false, "última restauración completa")
            }
            else -> Recuperacion(false, false, "estado ${d["estado"]}")
        }
    }

    /** Carpeta con los datos anteriores de la última restauración (para rescatarlos a mano si hace falta). */
    fun ultimoPrevio(): File? = leerDiario()?.get("id")?.toString()?.let { previo(it) }?.takeIf { it.exists() }
}

// ---------------------------------------------------------------------------------------------- Reconexión de listas

/** Una canción que NO se sustituyó sola y espera decisión de la persona. */
data class Pendiente(
    val lista: String,                 // nombre de archivo de la lista («Rock.json»)
    val indice: Int,
    val uriOriginal: String,
    val nombre: String?,
    val veredicto: Veredicto,          // CONFIRMAR (una candidata) o AMBIGUA (varias)
    val candidatas: List<Candidate>,
    val motivo: String,
    val nivel: Nivel = Nivel.DUDOSA,   // cuánta evidencia respalda a la candidata (FUERTE = nombre + tamaño + huella parcial)
    /** Lo que el respaldo recordaba de la canción original (puede faltar en respaldos antiguos: se muestra como «desconocido»). */
    val referencia: TrackMeta? = null,
    /** Propuestas de revisiones ANTERIORES que ya no son vigentes: se muestran como historia y NO se pueden elegir. */
    val anteriores: List<Candidate> = emptyList(),
    /** Cambio pedido a la cola en curso cuyo guardado aún no se confirma (URI elegida). */
    val solicitada: String? = null,
    /** Firma (orden y contenido) de la lista cuando se analizó, y cuántas veces estaba [uriOriginal] en ella. */
    val firma: String? = null,
    val copias: Int = 1,
)

/** Resultado de revisar una lista: NO trae una lista modificada, porque reconectar ya no cambia ninguna entrada por sí solo. */
class PlanReconexion(val perdidas: Int, val sospechosas: Int, val pendientes: List<Pendiente>)

object Reconectar {
    /**
     * Revisa cada canción de [doc]. NUNCA elimina entradas y NUNCA cambia una por otra: la entrada conserva su URI
     * anterior y, si hay candidatas, se anota como pendiente de confirmación (con su nivel de evidencia).
     *
     * [porNombre]: archivos de la carpeta elegida, por nombre en minúsculas. [legible]: ¿la URI se abre hoy?
     * [contradice]: ¿la URI legible apunta hoy a algo distinto de lo que el respaldo recuerda? [huella]: huella parcial
     * de un candidato (solo se pide cuando la canción esperada tiene huella). [nombreDe]: nombre deducido de una URI antigua.
     */
    fun planificar(
        lista: String, doc: PlaylistDoc, porNombre: Map<String, List<Candidate>>,
        legible: (String) -> Boolean, contradice: (TrackMeta, String) -> Boolean,
        huella: (Candidate) -> String?, nombreDe: (String) -> String?,
        previa: (Int, String) -> TrackMeta? = { _, _ -> null },
    ): PlanReconexion {
        val pistas = doc.pistas ?: doc.uris.map { TrackMeta(it) }
        var perdidas = 0; var sospechosas = 0
        val pend = ArrayList<Pendiente>()
        for (i in doc.uris.indices) {
            val uri = doc.uris[i]
            if (ReferenciaM3u.esRed(uri)) continue          // entrada de red importada: no compatible, no se le busca archivo
            // Una entrada puede no tener datos (lista o cola antigua): entonces valen los que ya recordaba el pendiente.
            val meta0 = pistas[i].takeIf { it.nombre != null || it.bytes != null } ?: previa(i, uri) ?: pistas[i]
            val ok = legible(uri)
            val choca = ok && contradice(meta0, uri)
            if (ok && !choca) continue
            val meta = if (meta0.nombre != null) meta0 else meta0.copy(nombre = nombreDe(uri))
            val nom = TrackMatcher.norm(meta.nombre)
            val cands = (if (nom == null) emptyList() else porNombre[nom].orEmpty()).map { c ->
                if (meta.huella != null && c.huella == null && (meta.bytes == null || c.bytes == null || meta.bytes == c.bytes)) c.copy(huella = huella(c)) else c
            }
            val r = TrackMatcher.evaluar(meta, cands)
            if (r.veredicto == Veredicto.PERDIDA) { if (choca) sospechosas++ else perdidas++ }
            // También las que no tienen candidatas quedan en la revisión: aplazar no las hace desaparecer.
            pend.add(Pendiente(lista, i, uri, meta.nombre, r.veredicto, r.candidatas, r.motivo, r.nivel ?: Nivel.DUDOSA, referencia = meta,
                firma = ColaFirma.de(doc.uris), copias = doc.uris.count { it == uri }))
        }
        return PlanReconexion(perdidas, sospechosas, pend)
    }

    /** Aplica UNA decisión de la persona. Si la lista cambió desde entonces (otra URI en ese lugar) no hace nada: devuelve null. */
    fun aplicar(doc: PlaylistDoc, p: Pendiente, elegida: Candidate): PlaylistDoc? {
        if (p.indice !in doc.uris.indices || doc.uris[p.indice] != p.uriOriginal) return null
        if (p.candidatas.none { it.uri == elegida.uri }) return null     // solo se puede elegir entre lo que se propuso
        val uris = doc.uris.toMutableList(); uris[p.indice] = elegida.uri
        val pistas = (doc.pistas ?: doc.uris.map { TrackMeta(it) }).toMutableList()
        pistas[p.indice] = metaElegida(pistas[p.indice], elegida)
        return PlaylistDoc(doc.nombre, uris, doc.index, doc.positionMs, pistas, doc.extra)
    }

    /**
     * Los datos de la entrada después de que la persona eligió [elegida]. Si es el mismo archivo según nombre y tamaño,
     * se conservan duración y huella. Si es otro, lo vigente describe el ELEGIDO (conservar tamaño o huella del viejo
     * haría que la siguiente revisión lo marcara como contradictorio) y lo anterior se guarda íntegro en «original».
     */
    fun metaElegida(m: TrackMeta, elegida: Candidate): TrackMeta {
        val nombre = elegida.nombre.ifEmpty { null }
        val mismo = m.nombre != null && m.bytes != null && TrackMatcher.norm(m.nombre) == TrackMatcher.norm(nombre) &&
            m.bytes == elegida.bytes && (m.huella == null || elegida.huella == null || m.huella == elegida.huella)
        return if (mismo) m.copy(uri = elegida.uri, nombre = nombre, bytes = elegida.bytes,
            duracionMs = elegida.duracionMs ?: m.duracionMs, huella = elegida.huella ?: m.huella)
        else m.copy(uri = elegida.uri, nombre = nombre, bytes = elegida.bytes, duracionMs = elegida.duracionMs, huella = elegida.huella,
            titulo = null, artista = null,      // son de la canción anterior; quedan en «original»
            original = m.original ?: m.takeIf { !Reconocimiento.vacia(it) })
    }
}

/** Pendientes guardados en `restauracion/pendientes.json`; sobreviven al cierre de la app. */
object PendientesStore {
    private fun f(base: File) = File(File(base, "restauracion"), "pendientes.json")
    fun clave(p: Pendiente) = "${p.lista}|${p.indice}|${p.uriOriginal}"

    private fun candidata(y: Any?): Candidate? {
        @Suppress("UNCHECKED_CAST") val c = y as? Map<String, Any?> ?: return null
        return Candidate(c["uri"] as? String ?: return null, c["nombre"] as? String ?: "", (c["bytes"] as? Number)?.toLong(),
            (c["duracionMs"] as? Number)?.toLong(), c["huella"] as? String)
    }

    private fun mapa(c: Candidate) = linkedMapOf<String, Any?>("uri" to c.uri, "nombre" to c.nombre, "bytes" to c.bytes, "duracionMs" to c.duracionMs, "huella" to c.huella)

    /** Los campos añadidos son todos opcionales: un archivo anterior se lee igual, y uno nuevo lo puede leer la versión anterior. */
    @Synchronized fun cargar(base: File): List<Pendiente> =
        AtomicFiles.read(f(base)) { t -> crudos(t) }?.valor?.let { interpretar(it) } ?: emptyList()

    fun archivo(base: File): File = f(base)
    private fun crudos(t: String): List<*> = MiniJson.obj(t)["pendientes"] as? List<*> ?: throw BackupException("pendientes", "formato")
    fun deTexto(t: String): List<Pendiente> = interpretar(crudos(t))

    /** Lo importado: las entradas válidas y cuántas no lo eran. Lanza si el archivo no tiene el formato. */
    class Importados(val lista: List<Pendiente>, val descartadas: Int)

    fun deTextoEstricto(t: String): Importados {
        val crudas = crudos(t)
        val buenas = crudas.mapNotNull { x -> interpretar(listOf(x)).singleOrNull()?.takeIf { entera(x) && valida(it) } }
        return Importados(buenas, crudas.size - buenas.size)
    }

    /** La entrada apunta a una lista y una posición posibles (se exige a lo que viene de fuera). */
    private fun valida(p: Pendiente): Boolean =
        p.lista.endsWith(".json") && '/' !in p.lista && '\\' !in p.lista && p.indice >= 0 && p.copias >= 1 &&
            p.uriOriginal.isNotEmpty() && p.uriOriginal.length <= PlaylistEditor.MAX_URI

    /**
     * ¿Convertir esta entrada la conserva entera? (KOS-31). Cada campo conocido, si viene, debe ser del tipo que
     * [interpretar] sabe leer, y cada candidata debe tener su «uri». Un campo ausente o nulo es válido: así son los
     * formatos anteriores. Las claves desconocidas no se juzgan (las puede haber escrito una versión más nueva).
     */
    private fun entera(crudo: Any?): Boolean {
        val o = crudo as? Map<*, *> ?: return false
        fun texto(m: Map<*, *>, vararg ks: String) = ks.all { m[it] == null || m[it] is String }
        fun entero(v: Any?) = v == null || v is Long || v is Int || (v is Double && v % 1.0 == 0.0 && kotlin.math.abs(v) < 9e15)
        fun enteroChico(v: Any?) = entero(v) && (v == null || (v as Number).toLong() in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong())
        fun candidatas(v: Any?) = v == null || (v is List<*> && v.all { x ->
            val c = x as? Map<*, *> ?: return@all false
            c["uri"] is String && texto(c, "nombre", "huella") && entero(c["bytes"]) && entero(c["duracionMs"])
        })
        val r = o["referencia"]
        return interpretar(listOf(crudo)).size == 1 &&
            texto(o, "nombre", "motivo", "solicitada", "firma") &&
            (o["nivel"] == null || Nivel.entries.any { it.name == o["nivel"] }) &&
            enteroChico(o["indice"]) && enteroChico(o["copias"]) &&
            candidatas(o["candidatas"]) && candidatas(o["anteriores"]) &&
            (r == null || (r is Map<*, *> && texto(r, "nombre", "titulo", "artista", "huella") && entero(r["bytes"]) && entero(r["duracionMs"])))
    }

    /** ¿El archivo se lee entero, sin descartar ni alterar nada? */
    private fun integro(f: File): Boolean = runCatching { crudos(f.readText()).all { entera(it) } }.getOrDefault(false)

    private fun interpretar(l: List<*>): List<Pendiente> {
        return l.mapNotNull { x ->
            @Suppress("UNCHECKED_CAST") val o = x as? Map<String, Any?> ?: return@mapNotNull null
            val v = runCatching { Veredicto.valueOf(o["veredicto"] as String) }.getOrNull() ?: return@mapNotNull null
            val uri = o["uriOriginal"] as? String ?: return@mapNotNull null
            @Suppress("UNCHECKED_CAST") val r = o["referencia"] as? Map<String, Any?>
            val ref = r?.let { m -> TrackMeta(uri, m["nombre"] as? String, (m["bytes"] as? Number)?.toLong(),
                (m["duracionMs"] as? Number)?.toLong(), m["titulo"] as? String, m["artista"] as? String, m["huella"] as? String) }
            Pendiente(o["lista"] as? String ?: return@mapNotNull null, (o["indice"] as? Number)?.toInt() ?: return@mapNotNull null,
                uri, o["nombre"] as? String, v, (o["candidatas"] as? List<*>).orEmpty().mapNotNull { candidata(it) }, o["motivo"] as? String ?: "",
                runCatching { Nivel.valueOf(o["nivel"] as String) }.getOrDefault(Nivel.DUDOSA), ref,
                anteriores = (o["anteriores"] as? List<*>).orEmpty().mapNotNull { candidata(it) },
                solicitada = o["solicitada"] as? String, firma = o["firma"] as? String,
                copias = (o["copias"] as? Number)?.toInt() ?: 1)
        }
    }

    /**
     * Para quien necesita saber que NO falta ninguno: null si el archivo no se puede leer, si alguna entrada no se
     * entiende, si pasa de [max] bytes o si quedó apartado por dañado sin reemplazo. Lista vacía = de verdad no hay
     * pendientes.
     */
    @Synchronized fun cargarCompletos(base: File, max: Long = Long.MAX_VALUE): List<Pendiente>? {
        val archivo = f(base)
        if (!archivo.exists()) {
            val restos = archivo.parentFile?.listFiles()?.any { it.name == archivo.name + ".bak" || it.name.startsWith(archivo.name + ".danada-") } == true
            return if (restos) null else emptyList()
        }
        if (archivo.length() > max) return null
        val leido = AtomicFiles.read(archivo) { t -> crudos(t) } ?: return null
        if (leido.origen != "principal") return null            // la copia puede ser anterior y callar algo reciente
        return if (leido.valor.all { entera(it) }) interpretar(leido.valor) else null
    }

    @Synchronized fun guardar(base: File, l: List<Pendiente>) {
        val archivo = f(base)
        // Antes de sustituir algo que no se entiende entero, se apartan el principal Y su copia: la escritura siguiente
        // rota la copia, así que sin esto se acabaría perdiendo (KOS-28, KOS-31).
        val copia = File(archivo.path + ".bak")
        val sano = if (archivo.exists()) integro(archivo) else !copia.isFile     // una copia huérfana tampoco se borra
        if (!sano) {
            var n = System.currentTimeMillis()
            while (File(archivo.path + ".danada-$n").exists() || File(archivo.path + ".danada-$n.bak").exists()) n++
            if (archivo.exists()) archivo.copyTo(File(archivo.path + ".danada-$n"))
            if (copia.isFile) copia.copyTo(File(archivo.path + ".danada-$n.bak"))
        }
        // Vacía sobre algo dañado: se escribe una lista vacía (completa) en vez de borrar principal y copia.
        if (l.isEmpty() && sano) { archivo.delete(); copia.delete(); return }
        AtomicFiles.write(archivo, aTexto(l), conCopia = sano)          // un principal dañado no pisa la copia buena
    }

    fun aTexto(l: List<Pendiente>): String {
        val arr = l.map { p ->
            linkedMapOf<String, Any?>("lista" to p.lista, "indice" to p.indice, "uriOriginal" to p.uriOriginal, "nombre" to p.nombre,
                "veredicto" to p.veredicto.name, "motivo" to p.motivo, "nivel" to p.nivel.name,
                "candidatas" to p.candidatas.map { mapa(it) },
                "referencia" to p.referencia?.let { r -> linkedMapOf<String, Any?>("nombre" to r.nombre, "bytes" to r.bytes, "duracionMs" to r.duracionMs,
                    "titulo" to r.titulo, "artista" to r.artista, "huella" to r.huella) },
                "anteriores" to p.anteriores.map { mapa(it) }, "solicitada" to p.solicitada, "firma" to p.firma, "copias" to p.copias)
        }
        return MiniJson.write(mapOf("version" to 1, "pendientes" to arr), indent = true)
    }

    /**
     * Une una revisión nueva con lo guardado. Solo la MISMA entrada (lista, posición, URI original) hereda datos: las
     * propuestas anteriores pasan a «anteriores» (no vigentes), se conserva lo que ya se recordaba de la canción original
     * y el cambio sin confirmar. Las entradas de listas revisadas que ya no aparecen (porque la canción volvió a abrirse
     * o la lista cambió) salen de la revisión; nunca se trasladan a otra posición. Las listas no revisadas se conservan.
     */
    @Synchronized fun mezclar(base: File, nuevos: List<Pendiente>, listasRevisadas: Set<String>) {
        val todos = cargar(base)
        val previos = todos.associateBy { clave(it) }
        val unidos = nuevos.map { n ->
            val v = previos[clave(n)] ?: return@map n
            val vigentes = n.candidatas.map { it.uri }.toSet()
            val ref = n.referencia?.let { a -> v.referencia?.let { b ->
                a.copy(nombre = a.nombre ?: b.nombre, bytes = a.bytes ?: b.bytes, duracionMs = a.duracionMs ?: b.duracionMs,
                    titulo = a.titulo ?: b.titulo, artista = a.artista ?: b.artista, huella = a.huella ?: b.huella) } ?: a } ?: v.referencia
            n.copy(referencia = ref, solicitada = v.solicitada,
                anteriores = (v.candidatas + v.anteriores).distinctBy { it.uri }.filter { it.uri !in vigentes })
        }
        guardar(base, todos.filter { it.lista !in listasRevisadas } + unidos)
    }

    /** Reemplaza el pendiente de esa entrada (si ya no existe, no lo vuelve a crear). false = no se pudo guardar. */
    @Synchronized fun actualizar(base: File, p: Pendiente): Boolean = runCatching {
        val todos = cargar(base)
        val k = clave(p)
        if (todos.none { clave(it) == k }) return false
        guardar(base, todos.map { if (clave(it) == k) p else it })
        true
    }.getOrDefault(false)

    /**
     * La entrada [p] quedó cambiada y confirmada: sale de la revisión y las demás de la MISMA lista que tenían la firma
     * anterior a este cambio se ponen al día (el cambio fue nuestro, no una modificación que las invalide).
     */
    @Synchronized fun resuelto(base: File, p: Pendiente, urisDespues: List<String>) {
        if (p.indice !in urisDespues.indices) { quitar(base, listOf(p)); return }
        val antes = ColaFirma.de(urisDespues.toMutableList().also { it[p.indice] = p.uriOriginal })
        val despues = ColaFirma.de(urisDespues)
        guardar(base, cargar(base).filter { clave(it) != clave(p) }
            .map { if (it.lista == p.lista && it.firma == antes) it.copy(firma = despues) else it })
    }

    @Synchronized fun quitar(base: File, resueltos: Collection<Pendiente>) {
        val k = resueltos.map { clave(it) }.toSet()
        guardar(base, cargar(base).filter { clave(it) !in k })
    }
}

// ---------------------------------------------------------------------------------------------- Mensajes de fallo

enum class FaseRestauracion { ANTES_DE_APLICAR, APLICANDO }

// ---------------------------------------------------------------------------------------------- Informe de la restauración

enum class TipoOmision { ARCHIVO, AJUSTE_LOCAL, AJUSTE_RECHAZADO, LISTA_DANADA, AL_CREAR }

/** Un elemento del respaldo que NO se restauró. [nombre] es una ruta del zip o una clave de ajuste; nunca un valor. */
class Omitido(val tipo: TipoOmision, val nombre: String, val motivo: String)

/**
 * Cuentas de una restauración, separadas por causa. Cada elemento del respaldo cae en una sola categoría:
 *  - ajustes: [ajustesEnRespaldo] = [ajustesAplicados] + locales omitidos a propósito + rechazados por no ser válidos;
 *  - archivos: [entradasEnZip] = [archivosRestaurados] + entradas ignoradas + ajustes.json (+ manifest.json si lo había).
 * Así «9 elementos» nunca mezcla cosas distintas sin decir de cuáles.
 */
class InformeRestauracion(
    val archivosRestaurados: Int, val ajustesAplicados: Int, val ajustesEnRespaldo: Int,
    val entradasEnZip: Int, val omitidos: List<Omitido>,
    /** Incidencias anotadas al crear el respaldo; puede ser mayor que las que se detallan. */
    val incidenciasAlCrear: Int = 0,
) {
    fun cuantos(t: TipoOmision) = omitidos.count { it.tipo == t }
    val total: Int get() = omitidos.size
    /** Algo no se recuperó (o venía incompleto), aparte de lo propio de cada instalación, que se omite a propósito. */
    val conAvisos: Boolean get() = incidenciasAlCrear > 0 || omitidos.any { it.tipo != TipoOmision.AJUSTE_LOCAL }
    val ajustesNoRestaurados: Int get() = ajustesEnRespaldo - ajustesAplicados

    companion object {
        const val MAX_DETALLE = 60
        private const val MAX_NOMBRE = 70

        /** Sin saltos ni caracteres de control (una ruta o clave hostil no debe romper el diálogo) y con largo acotado. */
        fun limpiar(t: String): String {
            val c = t.map { if (it.isISOControl()) '?' else it }.joinToString("")
            return if (c.length > MAX_NOMBRE) c.take(MAX_NOMBRE - 1) + "…" else c
        }

        fun de(v: ValidatedBackup, archivosAplicados: Int, ajustesAplicados: Int): InformeRestauracion {
            val om = ArrayList<Omitido>()
            for (r in v.ignoradas) om.add(Omitido(TipoOmision.ARCHIVO, limpiar(r), BackupValidator.motivoIgnorada(r)))
            for ((r, motivo) in v.invalidas) om.add(Omitido(TipoOmision.LISTA_DANADA, limpiar(r), motivo))
            for (k in v.ajustes.omitidas) om.add(Omitido(TipoOmision.AJUSTE_LOCAL, limpiar(k), SettingsCodec.motivoExcluida(k)))
            for (r in v.ajustes.rechazadas) {
                val i = r.indexOf(": ")
                om.add(Omitido(TipoOmision.AJUSTE_RECHAZADO, limpiar(if (i > 0) r.substring(0, i) else r), if (i > 0) limpiar(r.substring(i + 2)) else "no válido"))
            }
            for ((n, motivo) in v.alCrear) om.add(Omitido(TipoOmision.AL_CREAR, n, motivo))
            val entradas = v.entradas.size + v.ignoradas.size + 1 + (if (v.version >= 2) 1 else 0)
            return InformeRestauracion(archivosAplicados, ajustesAplicados, v.ajustes.totalClaves, entradas, om, v.alCrearTotal)
        }
    }

    /** Resumen corto que se muestra siempre: cuántos y por qué, sin listar. */
    fun resumen(): String {
        val sb = StringBuilder("Se restauraron $ajustesAplicados de $ajustesEnRespaldo ajustes y $archivosRestaurados archivos.\n")
        if (incidenciasAlCrear > 0) sb.append("Este respaldo se creó con $incidenciasAlCrear incidencia(s): NO es una copia completa (algo faltó o se guardó desde una copia anterior).\n")
        val aqui = total - cuantos(TipoOmision.AL_CREAR)
        if (aqui == 0) return sb.toString()
        sb.append("No se restauraron $aqui elementos:\n")
        val loc = cuantos(TipoOmision.AJUSTE_LOCAL); val rec = cuantos(TipoOmision.AJUSTE_RECHAZADO); val arc = cuantos(TipoOmision.ARCHIVO)
        if (loc > 0) sb.append("• $loc ajustes propios de la instalación (se omiten a propósito, no es un error)\n")
        if (rec > 0) sb.append("• $rec ajustes con nombre o valor no válido (rechazados)\n")
        if (arc > 0) sb.append("• $arc archivos del respaldo fuera de lo que esta versión restaura\n")
        val dan = cuantos(TipoOmision.LISTA_DANADA)
        if (dan > 0) sb.append("• $dan listas o datos de listas dañados dentro del respaldo (los tuyos no se tocaron)\n")
        return sb.toString()
    }

    /** Detalle por elemento: nombre y motivo, nunca el valor del ajuste ni el contenido del archivo. */
    fun detalle(): String {
        if (omitidos.isEmpty()) return "No se omitió nada."
        val sb = StringBuilder()
        val titulos = listOf(TipoOmision.AL_CREAR to "Incidencias de cuando se creó el respaldo", TipoOmision.AJUSTE_LOCAL to "Ajustes propios de la instalación", TipoOmision.AJUSTE_RECHAZADO to "Ajustes rechazados", TipoOmision.ARCHIVO to "Archivos no restaurados", TipoOmision.LISTA_DANADA to "Listas dañadas del respaldo")
        var mostrados = 0
        for ((t, titulo) in titulos) {
            val l = omitidos.filter { it.tipo == t }
            if (l.isEmpty()) continue
            sb.append(titulo).append(" (").append(l.size).append(")\n")
            for (o in l) {
                if (mostrados >= MAX_DETALLE) break
                sb.append("• ").append(o.nombre).append(" — ").append(o.motivo).append('\n'); mostrados++
            }
        }
        if (total > mostrados) sb.append("… y ${total - mostrados} más (la cuenta de arriba incluye todos).\n")
        return sb.toString()
    }
}

object FalloRestauracion {
    /**
     * Convierte cualquier fallo de restaurar en un [BackupException] con el estado de los datos más prudente que se pueda afirmar.
     * [pendiente]: lo que devolvió `pendienteSinResolver()` DESPUÉS del fallo (null = el registro no muestra nada sin deshacer);
     * [noSePudoComprobar]: ni siquiera se pudo consultar el registro. Cualquiera de los dos hace INCIERTOS los datos.
     */
    fun clasificar(x: Throwable, fase: FaseRestauracion, pendiente: String?, noSePudoComprobar: Boolean): BackupException {
        val base = x as? BackupException
        val causa = x.message ?: x.javaClass.simpleName
        val estado = when {
            pendiente != null || noSePudoComprobar -> EstadoDatos.INCIERTOS
            base != null && base.estadoDatos != EstadoDatos.INTACTOS -> base.estadoDatos
            fase == FaseRestauracion.APLICANDO -> EstadoDatos.INCIERTOS   // algo inesperado mientras se aplicaba: no se afirma nada
            else -> EstadoDatos.INTACTOS
        }
        return BackupException(base?.codigo ?: "restaurar", causa, estado)
    }

    /** Título y texto para la persona. En INCIERTOS NUNCA dice que los datos siguen como estaban ni que se revirtieron. */
    fun mensaje(x: Throwable): Pair<String, String> {
        val e = x as? BackupException
        val estado = e?.estadoDatos ?: EstadoDatos.INCIERTOS     // un fallo desconocido se trata con la mayor cautela
        val causa = x.message ?: x.javaClass.simpleName
        return when (estado) {
            EstadoDatos.INTACTOS -> "No se restauró el respaldo" to
                "No se cambió nada: tus datos siguen como estaban.\n\nMotivo: $causa"
            EstadoDatos.REVERTIDOS -> "La restauración falló y se deshizo" to
                "Se alcanzó a cambiar algo y se devolvió a como estaba (la reversión terminó sin errores).\n\nMotivo: $causa"
            EstadoDatos.INCIERTOS -> "ATENCIÓN: no se puede confirmar que tus datos estén bien" to
                "La restauración no terminó y NO se pudo confirmar que tus listas y ajustes se hayan recuperado; pueden estar a medias.\n\n" +
                "Mientras no se resuelva, la app no restaurará ni respaldará nada más. Lo anterior sigue guardado dentro de la app. " +
                "Toca «Reintentar deshacer»; si vuelve a fallar, mándame este texto.\n\nMotivo: $causa"
        }
    }
}

// ---------------------------------------------------------------------------------------------- Compuerta de escritura de la cola

/**
 * Evita que algo escriba en `playlists/` mientras se intercambia esa carpeta, y que después de restaurar la cola
 * EN MEMORIA del reproductor (la vieja) pise la cola restaurada. Quien escribe pregunta aquí; si está cerrada, NO escribe.
 *
 * Estados: ABIERTA → [congelar] (restaurando, con candado exclusivo) → ESPERANDO_RECARGA (la restauración terminó, la
 * compuerta SIGUE cerrada) → [completarRecarga] (la pantalla cargó la cola restaurada en el reproductor) → ABIERTA.
 * No hay válvula por tiempo: abrirla sola dejaría que una cola vieja pisara la restaurada. Si la restauración falla, quien
 * llama decide con [liberar] (restauración que no cambió nada) o deja cerrada (datos inciertos).
 * Solo vale dentro de un mismo proceso (el servicio de reproducción y la pantalla comparten proceso en esta app). Si el
 * proceso muere, el estado desaparece junto con la cola vieja en memoria.
 */
object ColaGuard {
    private val lock = java.util.concurrent.locks.ReentrantReadWriteLock()
    @Volatile private var cerrada = false
    @Volatile private var esperandoRecarga = false
    @Volatile var omitidas = 0
        private set
    /** Sube cada vez que la compuerta se cierra: lo pedido antes del cierre ya no vale después (KOS-17). */
    @Volatile private var generacion = 0L

    /** Marca para una escritura que se pide ahora y se ejecutará después; null si ya está cerrada (esa no se escribirá). */
    fun marca(): Long? { val g = generacion; return if (cerrada) null else g }

    /** Como [intentarEscribir], pero solo si desde que se tomó [marca] la compuerta no se cerró ni una vez. */
    fun escribirVigente(marca: Long?, bloque: () -> Unit): Boolean {
        var hecha = false
        intentarEscribir { if (marca != null && marca == generacion) { bloque(); hecha = true } else omitidas++ }
        return hecha
    }

    /** Datos que quizá estén a medias: cerrada hasta que una recuperación termine bien (KOS-01). */
    fun bloquear() { cerrada = true; esperandoRecarga = false; generacion++ }

    /**
     * Resultado de intentar recuperar una restauración interrumpida. Si falló, se bloquea. Si se logró después de haber
     * estado cerrada, sigue cerrada hasta que la cola recuperada esté en el reproductor ([completarRecarga]).
     */
    fun trasRecuperar(fallida: Boolean) {
        if (fallida) bloquear() else if (cerrada) esperandoRecarga = true
    }

    fun congelada(): Boolean = cerrada

    /** true solo cuando la restauración YA terminó y falta cargar la cola restaurada en el reproductor. */
    fun recargaPendiente(): Boolean = cerrada && esperandoRecarga

    /** Ejecuta [bloque] solo si la compuerta está abierta y no hay una restauración tomando el candado. Devuelve false si se omitió. */
    fun intentarEscribir(bloque: () -> Unit): Boolean {
        if (cerrada) { omitidas++; return false }
        if (!lock.readLock().tryLock()) { omitidas++; return false }
        try {
            if (cerrada) { omitidas++; return false }
            bloque()
            return true
        } finally { lock.readLock().unlock() }
    }

    /** Cierra, espera a los escritores y ejecuta [bloque]. A diferencia de [congelar], SIGUE cerrada sin recarga pendiente. */
    fun <T> exclusivo(bloque: () -> T): T {
        bloquear()
        lock.writeLock().lock()
        try { return bloque() } finally { lock.writeLock().unlock() }
    }

    fun <T> congelar(bloque: () -> T): T {
        cerrada = true; esperandoRecarga = false          // primero se cierra la puerta: los escritores nuevos ya no entran
        generacion++
        lock.writeLock().lock()                           // luego se espera a los que ya estaban dentro
        try { val r = bloque(); esperandoRecarga = true; return r } finally { lock.writeLock().unlock() }
    }

    /**
     * Para la pantalla (al terminar el diálogo, al CANCELAR el selector de carpeta, o al conectarse el controlador).
     * Si hay una recarga pendiente llama a [recargar]; solo si devuelve true (la cola restaurada ya está en el reproductor)
     * abre la compuerta. Si no hay controlador, si [recargar] falla o lanza, la compuerta sigue cerrada y se puede reintentar.
     * No hace nada durante la restauración ni cuando no hay nada pendiente. Seguro de llamar varias veces y desde varios hilos.
     */
    @Synchronized fun completarRecarga(recargar: () -> Boolean): Boolean {
        if (!recargaPendiente()) return false
        val ok = try { recargar() } catch (_: Exception) { false }
        if (ok) liberar()
        return ok
    }

    fun liberar() { cerrada = false; esperandoRecarga = false }

    /** Solo para pruebas. */
    fun reiniciar() { liberar(); omitidas = 0 }
}
