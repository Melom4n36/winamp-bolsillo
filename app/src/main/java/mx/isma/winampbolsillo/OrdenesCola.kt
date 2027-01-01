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
 */
class Orden(
    val como: ComoEntra,
    val items: List<Pair<String, String?>>,
    val inicio: Int = 0,
    val quitarExtension: Boolean = false,
    val marca: Long? = ColaGuard.marca(),
)

/**
 * Lo pedido mientras el reproductor todavía no conecta. Regla: se aplican en el orden en que se pidieron, igual que si ya
 * hubiera conexión; una de REEMPLAZAR descarta las anteriores, porque de todos modos las pisaría.
 */
class OrdenesPendientes {
    private val cola = ArrayList<Orden>()

    val hayReemplazo: Boolean get() = cola.any { it.como == ComoEntra.REEMPLAZAR }

    fun anotar(o: Orden) {
        if (o.como == ComoEntra.REEMPLAZAR) cola.clear()
        cola.add(o)
    }

    /** Entrega una sola vez. [descartadas]: pedidas antes de que la cola se restaurara; no se ejecutan sobre la nueva. */
    class Entrega(val vigentes: List<Orden>, val descartadas: Int)

    fun tomar(marcaActual: Long?): Entrega {
        val vigentes = cola.filter { it.marca == marcaActual }
        val r = Entrega(vigentes, cola.size - vigentes.size)
        cola.clear()
        return r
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
