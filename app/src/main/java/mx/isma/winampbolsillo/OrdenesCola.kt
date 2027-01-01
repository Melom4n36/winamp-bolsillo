package mx.isma.winampbolsillo

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.UUID

/** Qué hacer con unas canciones elegidas. */
enum class ComoEntra { REEMPLAZAR, AL_FINAL, SIGUIENTE }

/**
 * Una orden completa de reproducción (KOS-10): no basta con las canciones. [items] son (ruta, nombre o null si se debe
 * averiguar al aplicarla). [marca] es la de [ColaGuard] al PEDIRLA: si la cola se restauró después, la orden ya no vale.
 * Una marca nula (pedida con la cola cerrada) no vale nunca (KOS-32).
 */
class Orden(
    val como: ComoEntra,
    val items: List<Pair<String, String?>>,
    val inicio: Int = 0,
    val quitarExtension: Boolean = false,
    val marca: Long? = ColaGuard.marca(),
    val pedida: Long = System.currentTimeMillis(),
)

/**
 * Lo pedido mientras el reproductor todavía no conecta. Regla: se aplican en el orden en que se pidieron, igual que si ya
 * hubiera conexión; una de REEMPLAZAR descarta las anteriores, porque de todos modos las pisaría.
 */
class OrdenesPendientes(private val ahora: () -> Long = { System.currentTimeMillis() }) {
    companion object {
        /** Un pedido que no se pudo aplicar en este plazo ya no se aplica: sorprendería a quien lo hizo. */
        const val VIGENCIA_MS = 2 * 60 * 1000L
    }

    private val cola = ArrayList<Orden>()

    /** ¿Alguna orden que todavía vale va a reemplazar la cola? Entonces la pantalla no restaura la guardada. */
    fun hayReemplazo(marcaActual: Long?): Boolean = cola.any { it.como == ComoEntra.REEMPLAZAR && vale(it, marcaActual) }

    /** false = no se anotó: se pidió con la cola cerrada y no se podría guardar. No toca las anteriores. */
    fun anotar(o: Orden): Boolean {
        if (o.marca == null) return false
        if (o.como == ComoEntra.REEMPLAZAR) cola.clear()
        cola.add(o)
        return true
    }

    /** Entrega una sola vez. [descartadas]: ya no valen (hubo una restauración después, o la cola está cerrada). */
    class Entrega(val vigentes: List<Orden>, val descartadas: Int)

    fun tomar(marcaActual: Long?): Entrega {
        val vigentes = cola.filter { vale(it, marcaActual) }
        val r = Entrega(vigentes, cola.size - vigentes.size)
        cola.clear()
        return r
    }

    private fun vale(o: Orden, marcaActual: Long?) =
        o.marca != null && o.marca == marcaActual && ahora() - o.pedida <= VIGENCIA_MS
}

/**
 * La pantalla pregunta aquí antes de cambiar la cola (KOS-32): con la compuerta de [ColaGuard] cerrada, lo que se cambiara
 * en el reproductor no se guardaría, o lo pisaría la recarga de lo restaurado.
 */
object PuertaCola {
    const val CERRADA = "Hay una restauración en curso o sin terminar: no cambié la lista. Lo que suena sigue igual."
    const val SIN_CARGAR = "Todavía no cargo la lista restaurada, así que no cambié nada. Inténtalo otra vez; " +
        "si sigue igual, cierra y vuelve a abrir Kosmofonic."
    const val RECIEN_CARGADA = "Acabo de cargar la lista restaurada. Vuelve a pedirlo."

    /**
     * null = se puede cambiar. Si falta cargar lo restaurado intenta [completarRecarga], pero esa vez no deja cambiar nada
     * aunque salga bien: la persona pidió el cambio mirando la lista anterior.
     */
    fun motivoParaNoCambiar(completarRecarga: () -> Unit): String? {
        if (!ColaGuard.congelada()) return null
        if (!ColaGuard.recargaPendiente()) return CERRADA
        completarRecarga()
        return if (ColaGuard.congelada()) SIN_CARGAR else RECIEN_CARGADA
    }
}

/**
 * Lo que había en la cola al abrir un menú sobre una posición (KOS-12). Si la lista cambió, la posición ya podría ser de
 * otra canción y no se actúa. Con canciones repetidas la comparación es de la lista entera, no de la ruta elegida.
 */
class SeleccionCola(private val uris: List<String>, val indice: Int) {
    fun vigente(actual: List<String>): Boolean = indice in uris.indices && actual == uris
}

/** No se pudo pasar la selección de una pantalla a otra. */
class TraspasoException(m: String) : Exception(m)

/**
 * Pasa selecciones de canciones entre pantallas por un archivo temporal (KOS-21): los extras de un Intent tienen un tope
 * de tamaño que una biblioteca grande rebasa. Solo viaja el nombre del archivo. Nunca recorta: o pasa todo o falla.
 */
class Traspaso(private val dir: File, private val maxElementos: Int = MAX_ELEMENTOS, private val maxBytes: Long = MAX_BYTES) {
    class Seleccion(val uris: List<String>, val nombres: List<String>)

    /** [nombres] vacío o del mismo tamaño que [uris]. */
    fun guardar(uris: List<String>, nombres: List<String> = emptyList()): String {
        require(nombres.isEmpty() || nombres.size == uris.size)
        if (uris.size > maxElementos) throw TraspasoException("Son ${uris.size} canciones y el máximo por vez es $maxElementos")
        val total = uris.sumOf { 4L + it.toByteArray().size } + nombres.sumOf { 4L + it.toByteArray().size } + 8
        if (total > maxBytes) throw TraspasoException("La selección es demasiado grande para pasarla de una vez")
        dir.mkdirs()
        dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > CADUCA_MS }?.forEach { it.delete() }
        val token = UUID.randomUUID().toString()
        try {
            DataOutputStream(File(dir, token).outputStream().buffered()).use { s ->
                fun lista(l: List<String>) {
                    s.writeInt(l.size)
                    for (t in l) { val b = t.toByteArray(); s.writeInt(b.size); s.write(b) }
                }
                lista(uris); lista(nombres)
            }
        } catch (e: java.io.IOException) {
            File(dir, token).delete()
            throw TraspasoException("No hay espacio para pasar la selección")
        }
        return token
    }

    /** Lee y borra. null si no existe, caducó o está incompleto. */
    fun tomar(token: String): Seleccion? {
        if (!NOMBRE.matches(token)) return null
        val f = File(dir, token)
        if (!f.isFile || f.length() > maxBytes) return null
        return try {
            DataInputStream(f.inputStream().buffered()).use { s ->
                fun lista(): List<String> {
                    val n = s.readInt()
                    require(n in 0..maxElementos)
                    return List(n) {
                        val largo = s.readInt()
                        require(largo >= 0 && largo <= f.length())
                        ByteArray(largo).also(s::readFully).toString(Charsets.UTF_8)
                    }
                }
                val uris = lista(); val nombres = lista()
                Seleccion(uris, nombres)
            }
        } catch (_: Exception) { null } finally { f.delete() }
    }

    companion object {
        const val MAX_ELEMENTOS = 100_000
        const val MAX_BYTES = 32L * 1024 * 1024
        private const val CADUCA_MS = 24L * 3600 * 1000
        private val NOMBRE = Regex("^[0-9a-f-]{36}$")
    }
}
