package mx.isma.winampbolsillo

import java.net.URI
import java.security.MessageDigest

/*
 * Radio: las reglas, sin Android ni red, para poder probarlas.
 * Una emisora NO es una canción: no entra a la cola guardada, ni a la biblioteca, ni a huellas ni a la reconexión.
 */

data class Emisora(
    val id: String,
    val nombre: String,
    val url: String,
    val pais: String = "",
    val codigoPais: String = "",
    val region: String = "",
    val generos: String = "",
    val idioma: String = "",
    val codec: String = "",
    val kbps: Int = 0,
    val hls: Boolean = false,
    /** La escribió la persona; no viene del directorio. */
    val manual: Boolean = false,
) {
    /** «México · Jalisco · pop, rock». Solo lo que se sabe. */
    fun detalle(): String = listOf(pais, region, generos.split(',').filter { it.isNotBlank() }.take(3).joinToString(", "))
        .filter { it.isNotBlank() }.joinToString(" · ")

    fun aMapa(): Map<String, Any?> = linkedMapOf(
        "id" to id, "nombre" to nombre, "url" to url, "pais" to pais, "codigoPais" to codigoPais, "region" to region,
        "generos" to generos, "idioma" to idioma, "codec" to codec, "kbps" to kbps, "hls" to hls, "manual" to manual,
    )
}

/** Cómo hay que abrir una dirección. */
enum class TipoStream { DIRECTO, HLS, LISTA }

object RadioReglas {
    const val PREFIJO = "radio:"
    const val MAX_URL = 2048
    private const val MAX_NOMBRE = 120
    private const val MAX_CAMPO = 200

    /** Nombres de parámetro que suelen llevar una clave o contraseña. */
    private val SECRETOS = setOf("password", "passwd", "pass", "pwd", "token", "access_token", "auth", "apikey", "api_key", "secret")

    fun esRadio(mediaId: String?): Boolean = mediaId?.startsWith(PREFIJO) == true
    fun contieneRadio(uris: List<String>): Boolean = uris.any { esRadio(it) }
    fun mediaId(e: Emisora): String = PREFIJO + e.id

    private fun uri(texto: String): URI? = runCatching { URI(texto) }.getOrNull()

    /** null = dirección aceptable. El motivo NUNCA repite la dirección. */
    fun motivoDireccionInvalida(texto: String): String? {
        val t = texto.trim()
        if (t.isEmpty()) return "Escribe una dirección"
        if (t.length > MAX_URL) return "La dirección es demasiado larga"
        if (t.any { it.isWhitespace() || it.isISOControl() }) return "La dirección no puede llevar espacios"
        val u = uri(t) ?: return "La dirección no está bien formada"
        val esquema = u.scheme?.lowercase()
        if (esquema != "http" && esquema != "https") return "Solo se admiten direcciones http o https"
        if (u.rawAuthority?.contains('@') == true) return "No se admiten direcciones con usuario o contraseña"
        if (u.host.isNullOrBlank()) return "La dirección no dice a qué servidor conectarse"
        val claves = u.rawQuery.orEmpty().split('&').map { it.substringBefore('=').lowercase() }
        if (claves.any { it in SECRETOS }) return "La dirección lleva una clave o contraseña: no se admite"
        return null
    }

    /** true si apunta a este teléfono o a la red local: una emisora del directorio no tiene por qué. */
    fun esServidorLocal(texto: String): Boolean {
        val h = uri(texto)?.host?.lowercase()?.trim('[', ']') ?: return false
        if (h == "localhost" || h.endsWith(".localhost") || h.endsWith(".local") || h == "::1" || h == "0.0.0.0") return true
        val p = h.split('.').map { it.toIntOrNull() }
        if (p.size != 4 || p.any { it == null }) return false
        val a = p[0]!!; val b = p[1]!!
        return a == 10 || a == 127 || a == 0 || (a == 192 && b == 168) || (a == 172 && b in 16..31) || (a == 169 && b == 254)
    }

    /**
     * La dirección que de verdad se abre. Esta versión solo reproduce por conexión cifrada: si la emisora anuncia http,
     * se intenta la misma dirección con https (a veces funciona); nunca se abre sin cifrar.
     */
    fun cifrada(texto: String): String {
        val t = texto.trim()
        if (!t.regionMatches(0, "http:", 0, 5, ignoreCase = true)) return t
        val resto = t.substring(5)
        val sin = Regex("^(//[^/?#]*):80(?=$|[/?#])").replace(resto, "$1")
        return "https:$sin"
    }

    fun eraSinCifrar(texto: String): Boolean = texto.trim().startsWith("http:", ignoreCase = true)

    fun tipo(url: String, marcadaHls: Boolean = false): TipoStream {
        val ruta = uri(url)?.path?.lowercase().orEmpty()
        return when {
            ruta.endsWith(".pls") -> TipoStream.LISTA
            ruta.endsWith(".m3u") -> TipoStream.LISTA
            ruta.endsWith(".m3u8") || marcadaHls -> TipoStream.HLS
            else -> TipoStream.DIRECTO
        }
    }

    /** Resultado de abrir una .pls o .m3u: o es HLS (se reproduce esa misma) o apunta a otra dirección. */
    class Lista(val esHls: Boolean, val destino: String?)

    fun leerLista(texto: String): Lista {
        if (texto.lineSequence().any { it.trim().startsWith("#EXT-X-") }) return Lista(true, null)
        val destino = texto.lineSequence().map { it.trim() }.mapNotNull { l ->
            val v = if (l.startsWith("File", ignoreCase = true) && '=' in l) l.substringAfter('=').trim() else l
            v.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
        }.firstOrNull { motivoDireccionInvalida(it) == null }
        return Lista(false, destino)
    }

    /** Quita de un texto lo que puede ser secreto en una dirección: usuario, contraseña y parámetros. */
    fun ocultarSecretos(texto: String): String = texto
        .replace(Regex("(?i)(https?://)[^/\\s\"'<>]*@"), "$1…@")
        .replace(Regex("(?i)(https?://[^\\s?\"'<>]+)\\?[^\\s\"'<>]*"), "$1?…")

    private fun limpio(t: Any?, max: Int = MAX_CAMPO): String =
        (t as? String).orEmpty().map { if (it.isISOControl()) ' ' else it }.joinToString("").trim().take(max)

    fun idManual(url: String): String = "m-" + MessageDigest.getInstance("SHA-256")
        .digest(url.toByteArray(Charsets.UTF_8)).take(8).joinToString("") { "%02x".format(it) }

    fun manual(direccion: String, nombre: String): Emisora {
        val url = direccion.trim()
        val n = limpio(nombre, MAX_NOMBRE).ifEmpty { uri(url)?.host ?: "Emisora" }
        return Emisora(idManual(url), n, url, manual = true)
    }

    /**
     * Una emisora guardada (favoritas, recientes, respaldo). null si no es de fiar: sin nombre, id raro o dirección no
     * admitida.
     */
    fun deMapa(m: Any?): Emisora? {
        val o = m as? Map<*, *> ?: return null
        val id = limpio(o["id"], 80)
        val nombre = limpio(o["nombre"], MAX_NOMBRE)
        val url = (o["url"] as? String)?.trim() ?: return null
        if (!Regex("^[A-Za-z0-9._-]{1,80}$").matches(id) || nombre.isEmpty() || motivoDireccionInvalida(url) != null) return null
        return Emisora(
            id, nombre, url, limpio(o["pais"]), limpio(o["codigoPais"], 2).uppercase(), limpio(o["region"]), limpio(o["generos"]),
            limpio(o["idioma"]), limpio(o["codec"], 20), (o["kbps"] as? Number)?.toInt()?.coerceIn(0, 10_000) ?: 0,
            o["hls"] == true, o["manual"] == true,
        )
    }

    /** Una fila del directorio comunitario. Los datos incompletos se aceptan si hay id, nombre y dirección válida. */
    fun deDirectorio(m: Any?): Emisora? {
        val o = m as? Map<*, *> ?: return null
        val url = listOf("url_resolved", "url").firstNotNullOfOrNull { k ->
            (o[k] as? String)?.trim()?.takeIf { it.isNotEmpty() && motivoDireccionInvalida(it) == null && !esServidorLocal(it) }
        } ?: return null
        fun entero(k: String) = (o[k] as? Number)?.toInt() ?: (o[k] as? String)?.toIntOrNull() ?: 0
        return deMapa(
            mapOf(
                "id" to o["stationuuid"], "nombre" to o["name"], "url" to url, "pais" to o["country"], "codigoPais" to o["countrycode"],
                "region" to o["state"], "generos" to o["tags"], "idioma" to o["language"], "codec" to o["codec"],
                "kbps" to entero("bitrate"), "hls" to (entero("hls") == 1),
            )
        )
    }
}

/** Favoritas y recientes. Inmutable: cada cambio devuelve un libro nuevo. */
data class LibroRadio(val favoritas: List<Emisora> = emptyList(), val recientes: List<Emisora> = emptyList()) {
    fun esFavorita(e: Emisora) = favoritas.any { it.id == e.id }

    /** null si ya no caben más. */
    fun alternarFavorita(e: Emisora): LibroRadio? = when {
        esFavorita(e) -> copy(favoritas = favoritas.filter { it.id != e.id })
        favoritas.size >= MAX_FAVORITAS -> null
        else -> copy(favoritas = favoritas + e)
    }

    fun anotarReciente(e: Emisora) = copy(recientes = (listOf(e) + recientes.filter { it.id != e.id }).take(MAX_RECIENTES))

    /** Lo del teléfono manda: de [otro] solo se añade lo que aquí no está (ni por id ni por dirección). */
    fun combinar(otro: LibroRadio): Combinacion {
        val ids = favoritas.map { it.id }.toMutableSet(); val urls = favoritas.map { it.url }.toMutableSet()
        val nuevas = ArrayList<Emisora>(); var sinLugar = 0; var repetidas = 0
        for (e in otro.favoritas) {
            if (!ids.add(e.id) || !urls.add(e.url)) { repetidas++; continue }
            if (favoritas.size + nuevas.size >= MAX_FAVORITAS) { sinLugar++; continue }
            nuevas.add(e)
        }
        val rec = (recientes + otro.recientes).distinctBy { it.id }.take(MAX_RECIENTES)
        return Combinacion(LibroRadio(favoritas + nuevas, rec), nuevas.size, repetidas, sinLugar)
    }

    class Combinacion(val libro: LibroRadio, val anadidas: Int, val yaEstaban: Int, val sinLugar: Int)

    fun aTexto(): String = MiniJson.write(
        linkedMapOf("version" to 1, "favoritas" to favoritas.map { it.aMapa() }, "recientes" to recientes.map { it.aMapa() })
    )

    companion object {
        const val CARPETA = "radio"
        const val ARCHIVO = "emisoras.json"
        const val RUTA = "$CARPETA/$ARCHIVO"
        const val MAX_FAVORITAS = 500
        const val MAX_RECIENTES = 30
        const val MAX_BYTES = 4L * 1024 * 1024

        class Leido(val libro: LibroRadio, val descartadas: Int)
        class Cambio(val libro: LibroRadio?, val problema: String?)

        /**
         * Aplica [cambio] sobre lo que haya en disco y lo guarda de forma atómica, con copia y respetando la compuerta de
         * restauración. [cambio] devuelve null si no cabe más. Bloqueante: usar fuera del hilo principal.
         */
        fun cambiarEnDisco(base: java.io.File, cambio: (LibroRadio) -> LibroRadio?): Cambio {
            var r = Cambio(null, "Hay una restauración en curso: inténtalo en un momento.")
            ColaGuard.intentarEscribir {
                r = try {
                    val actual = deDisco(base)
                    val nuevo = actual?.let(cambio)
                    when {
                        actual == null -> Cambio(null, "No pude leer tus emisoras guardadas; no las toqué.")
                        nuevo == null -> Cambio(actual, "Ya tienes $MAX_FAVORITAS favoritas: quita alguna primero.")
                        else -> {
                            // La copia solo se renueva si lo que hay ahora se puede leer: no se pisa una buena con una dañada.
                            val f = java.io.File(base, RUTA)
                            val sano = f.isFile && runCatching { leer(f.readText()) }.isSuccess
                            // Lo que no se puede leer no se pisa sin dejar sus bytes aparte (se está usando la copia).
                            if (f.isFile && !sano && !Rescate.apartarCopia(f)) return@intentarEscribir Unit.also {
                                r = Cambio(null, "No pude guardar aparte el archivo dañado, así que no lo toqué.")
                            }
                            AtomicFiles.write(f, nuevo.aTexto(), conCopia = sano)
                            Cambio(nuevo, null)
                        }
                    }
                } catch (_: Exception) { Cambio(null, "No pude guardar. Revisa el espacio libre.") }
            }
            return r
        }

        /**
         * El libro que hay en [base], sin cambiar nada en disco (sirve la copia si el principal está dañado).
         * Vacío si no hay archivo. null = hay algo y no se pudo leer: nadie debe escribir encima.
         */
        fun deDisco(base: java.io.File): LibroRadio? {
            val f = java.io.File(base, RUTA)
            val copia = java.io.File(f.path + ".bak")
            if (!f.exists() && !copia.exists()) return LibroRadio()
            for (x in listOf(f, copia)) {
                if (!x.isFile || x.length() > MAX_BYTES) continue
                val leido = runCatching { leer(x.readText()) }.getOrNull() ?: continue
                // Una lectura parcial no autoriza reescribir ni sustituir por una copia más antigua.
                if (leido.descartadas > 0) return null
                return leido.libro
            }
            return null
        }

        /** Lanza si el archivo no es un libro de emisoras; las entradas sueltas que no sirven se cuentan y se omiten. */
        fun leer(texto: String): Leido {
            val o = MiniJson.obj(texto)
            if (o["version"] !is Number) throw BackupException("radio", "No es un archivo de emisoras")
            var malas = 0
            fun lista(k: String, max: Int): List<Emisora> {
                val crudas = o[k] as? List<*> ?: throw BackupException("radio", "Falta «$k»")
                // Una repetición idéntica no pierde nada al quedar una sola. Mismo id con datos distintos sí: cuenta como ilegible.
                val leidas = crudas.mapNotNull { RadioReglas.deMapa(it).also { e -> if (e == null) malas++ } }.distinct()
                val buenas = leidas.distinctBy { it.id }
                malas += leidas.size - buenas.size
                malas += (buenas.size - max).coerceAtLeast(0)
                return buenas.take(max)
            }
            val libro = LibroRadio(lista("favoritas", MAX_FAVORITAS), lista("recientes", MAX_RECIENTES))
            return Leido(libro, malas)
        }
    }
}

/** Nombres de las emisoras que están en el reproductor, para que la pantalla no las trate como archivos. */
object NombresRadio {
    private val nombres = java.util.concurrent.ConcurrentHashMap<String, String>()
    fun anotar(e: Emisora) { nombres[RadioReglas.mediaId(e)] = e.nombre }
    fun de(mediaId: String): String = nombres[mediaId] ?: "Radio"
}
