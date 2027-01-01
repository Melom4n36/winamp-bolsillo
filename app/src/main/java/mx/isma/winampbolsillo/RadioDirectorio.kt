package mx.isma.winampbolsillo

import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.net.URLEncoder

/*
 * El directorio comunitario Radio Browser (https://api.radio-browser.info): gratuito y sin cuenta.
 * Como pide su guía: se descubren los servidores disponibles, se prueban en orden aleatorio, se manda un User-Agent que
 * identifica a la app, se pide el «clic» al escuchar y las emisoras se identifican por su stationuuid.
 */

/** Lo que se busca. Los campos vacíos no filtran. */
data class BusquedaRadio(
    val nombre: String = "",
    val codigoPais: String = "",
    val region: String = "",
    val genero: String = "",
    val idioma: String = "",
    val orden: Orden = Orden.POPULARES,
    val desde: Int = 0,
) {
    enum class Orden { POPULARES, VARIADAS, NOMBRE }

    fun consulta(limite: Int = LIMITE): String {
        val p = ArrayList<Pair<String, String>>()
        fun si(k: String, v: String) { if (v.isNotBlank()) p.add(k to v.trim().take(80)) }
        si("name", nombre); si("countrycode", codigoPais.uppercase()); si("state", region)
        // Sin esto el directorio pagina también «Estado de México» al pedir «México», y las páginas llegan medio vacías.
        if (region.isNotBlank()) p.add("stateExact" to "true")
        si("tag", genero.lowercase()); si("language", idioma.lowercase())
        when (orden) {
            Orden.POPULARES -> { p.add("order" to "clickcount"); p.add("reverse" to "true") }
            Orden.VARIADAS -> p.add("order" to "random")
            Orden.NOMBRE -> p.add("order" to "name")
        }
        p.add("hidebroken" to "true"); p.add("is_https" to "true")
        p.add("offset" to desde.coerceAtLeast(0).toString()); p.add("limit" to limite.coerceIn(1, 200).toString())
        return p.joinToString("&") { (k, v) -> "$k=" + URLEncoder.encode(v, "UTF-8") }
    }

    companion object { const val LIMITE = 50 }
}

class PaisRadio(val codigo: String, val nombre: String, val emisoras: Int)
class GrupoRadio(val nombre: String, val emisoras: Int)
class MuestraRegiones(val grupos: List<GrupoRadio>, val recibidas: Int) {
    val llena: Boolean get() = recibidas >= DirectorioRadio.MUESTRA_REGIONES
}

/** [recibidas] es cuántas filas mandó el servidor: si llenó la página, puede haber más. */
class PaginaRadio(val emisoras: List<Emisora>, val recibidas: Int, val sinCifrar: Int)

class RadioSinConexion(mensaje: String) : Exception(mensaje)

/** Para descartar una búsqueda que ya no interesa. */
class Turno(val numero: Int, private val actual: () -> Int) {
    val vigente: Boolean get() = numero == actual()
}

class Turnos {
    @Volatile private var n = 0
    @Synchronized fun nuevo(): Turno { n++; return Turno(n) { n } }
    @Synchronized fun cancelar() { n++ }
}

class DirectorioRadio(
    private val agente: String,
    /** Trae el texto de una dirección; lanza IOException si falla. Sustituible en pruebas. */
    private val traer: (url: String, agente: String) -> String = { u, a -> traerPorRed(u, a, MAX_RESPUESTA) },
    private val descubrir: () -> List<String> = ::servidoresPorDns,
    private val barajar: (List<String>) -> List<String> = { it.shuffled() },
) {
    private var servidores: List<String>? = null

    private fun lista(): List<String> = synchronized(this) {
        servidores ?: run {
            val hallados = runCatching { descubrir() }.getOrDefault(emptyList()).map { it.lowercase().trimEnd('.') }.filter { esDelDirectorio(it) }.distinct()
            // Si el DNS inverso no da nombres, queda el nombre común del directorio (reparte entre servidores).
            barajar(hallados).ifEmpty { listOf(COMUN) }.also { servidores = it }
        }
    }

    /** Prueba hasta [INTENTOS] servidores; el que falla pasa al final para la próxima vez. */
    private fun pedir(ruta: String, turno: Turno?): String {
        var ultimo: Exception? = null
        for (servidor in lista().take(INTENTOS)) {
            if (turno?.vigente == false) throw RadioSinConexion("Cancelado")
            try {
                return traer("https://$servidor$ruta", agente)
            } catch (e: IOException) {
                ultimo = e
                synchronized(this) { servidores?.let { l -> if (servidor in l) servidores = l - servidor + servidor } }
            }
        }
        synchronized(this) { servidores = null }       // la próxima vez se vuelven a descubrir
        throw RadioSinConexion(if (ultimo is java.net.UnknownHostException) "Sin conexión a internet" else "El directorio de radio no responde")
    }

    private fun filas(texto: String): List<*> = runCatching { MiniJson.parse(texto) as? List<*> }.getOrNull()
        ?: throw RadioSinConexion("El directorio respondió algo que no entiendo")

    fun buscar(b: BusquedaRadio, turno: Turno? = null): PaginaRadio {
        val crudas = filas(pedir("/json/stations/search?" + b.consulta(), turno))
        // «state» del directorio busca por parte del nombre («México» también traería «Estado de México»).
        val todas = crudas.mapNotNull { RadioReglas.deDirectorio(it) }.distinctBy { it.id }
            .filter { b.region.isBlank() || it.region.equals(b.region.trim(), ignoreCase = true) }
        // El filtro se repite aquí: si un servidor no hiciera caso a is_https, las emisoras sin cifrar se apartan igual.
        val cifradas = todas.filter { !RadioReglas.eraSinCifrar(it.url) }
        return PaginaRadio(cifradas, crudas.size, todas.size - cifradas.size)
    }

    private fun grupos(ruta: String, turno: Turno?, clave: (Map<*, *>) -> Pair<String, String>?): List<Triple<String, String, Int>> =
        filas(pedir(ruta, turno)).mapNotNull { x ->
            val o = x as? Map<*, *> ?: return@mapNotNull null
            val (c, n) = clave(o) ?: return@mapNotNull null
            val total = (o["stationcount"] as? Number)?.toInt() ?: (o["stationcount"] as? String)?.toIntOrNull() ?: 0
            if (total <= 0) null else Triple(c, n, total)
        }

    private fun texto(o: Map<*, *>, k: String) = (o[k] as? String)?.trim()?.takeIf { it.isNotEmpty() && it.length <= 100 }

    fun paises(turno: Turno? = null): List<PaisRadio> = grupos("/json/countries", turno) { o ->
        val c = texto(o, "iso_3166_1")?.uppercase()?.takeIf { it.length == 2 } ?: return@grupos null
        c to (texto(o, "name") ?: c)
    }.map { PaisRadio(it.first, it.second, it.third) }.distinctBy { it.codigo }

    /**
     * Regiones que aparecen entre las emisoras de un país. El directorio no ofrece la lista completa por código: se
     * leen tandas de [MUESTRA_REGIONES], de más a menos escuchadas, y [MuestraRegiones.recibidas] dice si puede haber más.
     * Las escribe la comunidad: puede haber variantes del mismo nombre.
     */
    fun muestraRegiones(codigoPais: String, desde: Int = 0, turno: Turno? = null): MuestraRegiones {
        val codigo = codigoPais.uppercase()
        val filas = filas(pedir("/json/stations/search?countrycode=${URLEncoder.encode(codigo, "UTF-8")}&hidebroken=true&is_https=true&order=clickcount&reverse=true&offset=${desde.coerceAtLeast(0)}&limit=$MUESTRA_REGIONES", turno))
        val grupos = filas.mapNotNull { RadioReglas.deDirectorio(it) }
            .filter { it.region.isNotBlank() && !RadioReglas.eraSinCifrar(it.url) }
            .groupingBy { it.region }.eachCount()
            .map { GrupoRadio(it.key, it.value) }.sortedBy { it.nombre.lowercase() }
        return MuestraRegiones(grupos, filas.size)
    }

    fun regiones(codigoPais: String, turno: Turno? = null): List<GrupoRadio> = muestraRegiones(codigoPais, 0, turno).grupos

    fun generos(turno: Turno? = null): List<GrupoRadio> = grupos("/json/tags?order=stationcount&reverse=true&limit=120&hidebroken=true", turno) { o ->
        texto(o, "name")?.let { it to it }
    }.map { GrupoRadio(it.second, it.third) }

    fun idiomas(turno: Turno? = null): List<GrupoRadio> = grupos("/json/languages?order=stationcount&reverse=true&limit=80&hidebroken=true", turno) { o ->
        texto(o, "name")?.let { it to it }
    }.map { GrupoRadio(it.second, it.third) }

    /** Avisa al directorio que esta emisora se escuchó (alimenta «populares»). Si falla, no importa. */
    fun anotarClic(e: Emisora) {
        if (e.manual || !Regex("^[0-9a-fA-F-]{36}$").matches(e.id)) return
        runCatching { pedir("/json/url/${e.id}", null) }
    }

    /**
     * La dirección que se le da al reproductor: cifrada y, si la emisora publica una .pls o .m3u, la primera entrada de
     * esa lista. Lanza [RadioSinConexion] con un texto que no repite la dirección.
     */
    fun resolver(e: Emisora, turno: Turno? = null): Resuelta {
        var url = RadioReglas.cifrada(e.url)
        var tipo = RadioReglas.tipo(url, e.hls)
        var vueltas = 0
        while (tipo == TipoStream.LISTA) {
            if (turno?.vigente == false) throw RadioSinConexion("Cancelado")
            if (++vueltas > 2) throw RadioSinConexion("La lista de la emisora no lleva a ningún audio")
            val texto = try { traer(url, agente) } catch (x: IOException) { throw RadioSinConexion(noAbre(e.url)) }
            if (texto.length > MAX_LISTA) throw RadioSinConexion("La lista de la emisora es demasiado grande")
            val l = RadioReglas.leerLista(texto)
            if (l.esHls) { tipo = TipoStream.HLS; break }
            val destino = l.destino ?: throw RadioSinConexion("La lista de la emisora no trae una dirección que se pueda usar")
            if (!e.manual && RadioReglas.esServidorLocal(destino)) throw RadioSinConexion("La lista de la emisora apunta a una red local")
            url = RadioReglas.cifrada(destino)
            tipo = RadioReglas.tipo(url)
        }
        return Resuelta(url, tipo == TipoStream.HLS)
    }

    class Resuelta(val url: String, val hls: Boolean)

    companion object {
        const val COMUN = "all.api.radio-browser.info"
        private const val INTENTOS = 3
        private const val MAX_RESPUESTA = 4 * 1024 * 1024
        private const val MAX_LISTA = 64 * 1024
        const val MUESTRA_REGIONES = 200
        private const val ESPERA_MS = 8_000

        fun noAbre(urlOriginal: String): String =
            if (RadioReglas.eraSinCifrar(urlOriginal)) "Esta dirección es sin cifrar (http) y no respondió por https; esta versión no la reproduce"
            else "No pude abrir la emisora"

        fun esDelDirectorio(host: String): Boolean = Regex("^[a-z0-9-]+\\.api\\.radio-browser\\.info$").matches(host)

        /** Descubre los servidores: todas las direcciones del nombre común y el nombre de cada una (DNS inverso). */
        fun servidoresPorDns(): List<String> = InetAddress.getAllByName(COMUN).map { it.canonicalHostName }

        fun leerAcotado(s: InputStream, max: Int): String {
            val out = java.io.ByteArrayOutputStream()
            val b = ByteArray(16 * 1024)
            while (true) {
                val n = s.read(b)
                if (n < 0) break
                if (out.size() + n > max) throw IOException("respuesta demasiado grande")
                out.write(b, 0, n)
            }
            return out.toString("UTF-8")
        }

        /** Solo https, con tiempos de espera; las redirecciones las sigue HttpURLConnection sin bajar a http. */
        fun traerPorRed(direccion: String, agente: String, max: Int): String {
            if (!direccion.startsWith("https://", ignoreCase = true)) throw IOException("solo https")
            val c = URL(direccion).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = ESPERA_MS; c.readTimeout = ESPERA_MS
                c.setRequestProperty("User-Agent", agente)
                val codigo = c.responseCode
                if (codigo !in 200..299) throw IOException("HTTP $codigo")
                val inicio = System.currentTimeMillis()
                return c.inputStream.use { entrada ->
                    // Un audio sin fin no es una respuesta: se corta por tamaño o por tiempo.
                    leerAcotado(object : java.io.FilterInputStream(entrada) {
                        override fun read(b: ByteArray, off: Int, len: Int): Int {
                            if (System.currentTimeMillis() - inicio > 3L * ESPERA_MS) throw IOException("tardó demasiado")
                            return super.read(b, off, len)
                        }
                        override fun read(b: ByteArray): Int = read(b, 0, b.size)
                    }, max)
                }
            } finally { c.disconnect() }
        }
    }
}
