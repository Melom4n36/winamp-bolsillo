package mx.isma.winampbolsillo

import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.util.zip.ZipInputStream

/*
 * Importar presets .milk y texturas desde un origen no confiable (KOS-05). Lógica pura.
 * Nunca reemplaza un archivo existente: cada uno se prepara en un temporal y entra solo si su nombre está libre.
 */

class LimitesImportacion(
    val entradas: Int = 5000,                      // archivos y carpetas recorridos
    val preset: Long = 1L * 1024 * 1024,
    val textura: Long = 32L * 1024 * 1024,
    val total: Long = 256L * 1024 * 1024,          // bytes leídos en total, también de lo que se ignora
    val profundidad: Int = 6,
)

class InformeImportacion(
    val presets: Int, val texturas: Int,
    val duplicados: List<String>,                  // ya estaba, idéntico
    val omitidos: List<String>,                    // con su motivo
    val errores: List<String>,
    /** Por qué no se revisó todo, o null si se revisó completo. */
    val incompleta: String?,
) {
    val limpia: Boolean get() = duplicados.isEmpty() && omitidos.isEmpty() && errores.isEmpty() && incompleta == null

    fun resumen(): String {
        val s = StringBuilder("$presets preset(s) y $texturas textura(s) importados.\n")
        if (incompleta != null) s.append("\nLa importación quedó INCOMPLETA: ").append(incompleta).append('\n')
        for ((titulo, l) in listOf("Ya estaban (idénticos)" to duplicados, "Omitidos" to omitidos, "Con error" to errores)) {
            if (l.isEmpty()) continue
            s.append('\n').append(titulo).append(": ").append(l.size).append('\n')
            for (x in l.take(MAX_DETALLE)) s.append("• ").append(x).append('\n')
            if (l.size > MAX_DETALLE) s.append("… y ${l.size - MAX_DETALLE} más.\n")
        }
        return s.toString()
    }

    private companion object { const val MAX_DETALLE = 20 }
}

class ImportadorRecursos(
    private val dirPresets: File, private val dirTexturas: File,
    private val limites: LimitesImportacion = LimitesImportacion(),
) {
    /** Se alcanzó un tope general: no se sigue leyendo. */
    private class Tope(m: String) : Exception(m)

    private var presets = 0; private var texturas = 0; private var vistas = 0; private var leidos = 0L
    private var incompleta: String? = null
    private val duplicados = ArrayList<String>(); private val omitidos = ArrayList<String>(); private val errores = ArrayList<String>()
    private var temporales = 0

    fun informe() = InformeImportacion(presets, texturas, duplicados, omitidos, errores, incompleta)

    private fun contarEntrada() { if (++vistas > limites.entradas) throw Tope("hay más de ${limites.entradas} elementos") }

    private fun contar(n: Int) { leidos += n; if (leidos > limites.total) throw Tope("los archivos pasan de ${limites.total / 1048576} MB en total") }

    /** Lee y descarta: también lo que no se importa cuenta para el tope. */
    private fun drenar(e: InputStream) { val b = ByteArray(64 * 1024); while (true) { val r = e.read(b); if (r < 0) return; contar(r) } }

    private fun mostrar(n: String) = InformeRestauracion.limpiar(n)

    /** null = no es un preset ni una textura. */
    private fun destinoDe(nombre: String): Pair<File, Long>? = when {
        nombre.endsWith(".milk", true) -> dirPresets to limites.preset
        TEXTURA.containsMatchIn(nombre) -> dirTexturas to limites.textura
        else -> null
    }

    private fun nombreValido(n: String) = n.isNotEmpty() && n.length <= MAX_NOMBRE && !n.startsWith(".") &&
        n.none { it.isISOControl() || it in "/\\:*?\"<>|" }

    /** [abrir] solo se llama si el nombre sirve. Devuelve sin lanzar salvo al llegar a un tope general. */
    private fun agregar(nombre: String, abrir: () -> InputStream?) {
        val (dir, max) = destinoDe(nombre) ?: return
        if (!nombreValido(nombre)) { omitidos.add("${mostrar(nombre)} — nombre no admitido"); return }
        var temporal: File? = null
        try {
            if (!dir.isDirectory && !dir.mkdirs()) { errores.add("${mostrar(nombre)} — no pude crear la carpeta"); return }
            val t = File(dir, "importando-${System.nanoTime()}-${temporales++}.tmp"); temporal = t
            var n = 0L; var grande = false
            val entrada = abrir() ?: run { errores.add("${mostrar(nombre)} — no se pudo abrir"); return }
            entrada.use { e ->
                t.outputStream().use { o ->
                    val b = ByteArray(64 * 1024)
                    while (true) {
                        val r = e.read(b); if (r < 0) break
                        contar(r); n += r
                        if (n > max) { grande = true; break }
                        o.write(b, 0, r)
                    }
                }
                if (grande) drenar(e)
            }
            if (grande) { omitidos.add("${mostrar(nombre)} — pasa de ${max / 1048576} MB"); return }
            if (n == 0L) { omitidos.add("${mostrar(nombre)} — está vacío"); return }
            incorporar(t, dir, nombre)
        } catch (x: Tope) { throw x }
        catch (x: Exception) { errores.add("${mostrar(nombre)} — ${x.message ?: "no se pudo copiar"}") }
        finally { temporal?.delete() }
    }

    private fun incorporar(t: File, dir: File, nombre: String) {
        val existente = dir.listFiles()?.firstOrNull { it.name.equals(nombre, ignoreCase = true) }
        if (existente != null) {
            if (iguales(existente, t)) duplicados.add(mostrar(nombre))
            else omitidos.add("${mostrar(nombre)} — ya hay uno distinto llamado «${mostrar(existente.name)}»; no se reemplazó")
            return
        }
        try { Files.move(t.toPath(), File(dir, nombre).toPath()) }          // sin REPLACE_EXISTING: nunca pisa
        catch (_: FileAlreadyExistsException) { omitidos.add("${mostrar(nombre)} — apareció otro con ese nombre; no se reemplazó"); return }
        if (dir == dirPresets) presets++ else texturas++
    }

    private fun iguales(a: File, b: File): Boolean {
        if (a.length() != b.length()) return false
        a.inputStream().buffered().use { x -> b.inputStream().buffered().use { y ->
            while (true) { val c = x.read(); if (c != y.read()) return false; if (c < 0) return true }
        } }
    }

    fun zip(entrada: InputStream) {
        // El propio .zip también está acotado: se corta si el comprimido pasa del tope total.
        val acotada = object : FilterInputStream(entrada) {
            var n = 0L
            fun suma(r: Int) { if (r > 0) { n += r; if (n > limites.total) throw Tope("el .zip pasa de ${limites.total / 1048576} MB") } }
            override fun read(): Int = super.read().also { if (it >= 0) suma(1) }
            override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { suma(it) }
        }
        var abiertas = 0
        try {
            ZipInputStream(acotada.buffered()).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    abiertas++; contarEntrada()
                    val base = e.name.replace('\\', '/').substringAfterLast('/')
                    if (!e.isDirectory && destinoDe(base) != null && !base.startsWith(".")) {
                        var usada = false
                        agregar(base) { usada = true; SinCerrar(z) }
                        if (!usada) drenar(z)
                    } else drenar(z)
                }
            }
            if (abiertas == 0) errores.add("El archivo no es un .zip o está vacío")
        } catch (x: Tope) { incompleta = x.message }
        catch (x: Exception) { incompleta = "el .zip está dañado o no se pudo leer (${x.message})" }
    }

    private class SinCerrar(e: InputStream) : FilterInputStream(e) { override fun close() {} }

    /** Un archivo o carpeta del origen elegido. [hijos] lanza si no se puede listar. */
    class Nodo(val nombre: String, val esCarpeta: Boolean, val hijos: () -> List<Nodo>, val abrir: () -> InputStream?)

    fun carpeta(raiz: Nodo) {
        fun recorrer(d: Nodo, nivel: Int) {
            val hijos = try { d.hijos() } catch (x: Exception) { errores.add("${mostrar(d.nombre)} — no pude leer la carpeta"); return }
            for (h in hijos) {
                contarEntrada()
                if (h.esCarpeta) {
                    if (nivel < limites.profundidad) recorrer(h, nivel + 1)
                    else omitidos.add("${mostrar(h.nombre)} — carpeta demasiado profunda")
                } else if (!h.nombre.startsWith(".")) agregar(h.nombre, h.abrir)
            }
        }
        try { recorrer(raiz, 0) } catch (x: Tope) { incompleta = x.message }
    }

    private companion object {
        const val MAX_NOMBRE = 150
        val TEXTURA = Regex("\\.(jpg|jpeg|png|tga|bmp|dds)$", RegexOption.IGNORE_CASE)
    }
}
