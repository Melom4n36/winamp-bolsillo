package mx.isma.winampbolsillo

import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Salidas para lo que la app no pudo leer. Nada se borra: antes de reemplazar algo, el original queda aparte
 * (`.danada-<fecha>` o `restauracion/archivado-<fecha>/`). Núcleo puro, se prueba en JVM.
 */
object Rescate {
    private val CARPETAS = listOf("playlists", "restauracion", "radio")

    /** Guarda los bytes actuales de [f] junto a él y comprueba la copia. */
    fun apartarCopia(f: File, ahora: Long = System.currentTimeMillis()): Boolean = runCatching {
        var destino = File(f.parentFile, "${f.name}.danada-$ahora"); var n = 1
        while (destino.exists()) destino = File(f.parentFile, "${f.name}.danada-$ahora-${n++}")
        f.copyTo(destino)
        destino.readBytes().contentEquals(f.readBytes())
    }.getOrDefault(false)

    private fun bajo(base: File, carpeta: String) = File(base, carpeta).walkTopDown().filter { it.isFile }.toList()
    private fun ruta(base: File, f: File) = f.relativeTo(base).path.replace(File.separatorChar, '/')

    /** Archivos que se dejaron aparte porque no se pudieron leer. */
    fun apartados(base: File): List<String> =
        CARPETAS.flatMap { bajo(base, it) }.filter { ".danada-" in it.name }.map { ruta(base, it) }.sorted()

    /** Copia en un .zip lo apartado, los datos de restauración y las emisoras guardadas. No cambia nada. */
    fun exportar(base: File, destino: OutputStream): Int {
        val archivos = (CARPETAS.flatMap { bajo(base, it) }.filter {
            ".danada-" in it.name || ruta(base, it).let { r -> r.startsWith("restauracion/") || r.startsWith("radio/") }
        }).distinct()
        ZipOutputStream(destino).use { zip ->
            for (f in archivos) {
                zip.putNextEntry(ZipEntry(ruta(base, f)))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        return archivos.size
    }

    // ---- Emisoras guardadas

    /** [origen]: "copia", "principal" o "vacio". [perdidas]: entradas que no se pueden leer y quedarían fuera. */
    class OpcionRadio(val origen: String, val favoritas: Int, val recientes: Int, val perdidas: Int)

    private fun archivoRadio(base: File, origen: String) =
        File(base, if (origen == "copia") LibroRadio.RUTA + ".bak" else LibroRadio.RUTA)

    private fun leerRadio(f: File) =
        if (f.isFile && f.length() <= LibroRadio.MAX_BYTES) runCatching { LibroRadio.leer(f.readText()) }.getOrNull() else null

    /** Vacío = las emisoras se leen bien y no hay nada que reparar. La primera opción es la que menos pierde. */
    fun opcionesRadio(base: File): List<OpcionRadio> {
        if (LibroRadio.deDisco(base) != null) return emptyList()
        val opciones = listOf("principal", "copia").mapNotNull { origen ->
            leerRadio(archivoRadio(base, origen))?.let { OpcionRadio(origen, it.libro.favoritas.size, it.libro.recientes.size, it.descartadas) }
        }.sortedBy { it.perdidas }
        return opciones.ifEmpty { listOf(OpcionRadio("vacio", 0, 0, 0)) }
    }

    /** Deja como principal lo que dice [origen], después de guardar aparte lo que había. null = bien. */
    fun repararRadio(base: File, origen: String): String? {
        var problema: String? = "Hay una restauración en curso: inténtalo en un momento."
        ColaGuard.intentarEscribir {
            problema = runCatching {
                val libro = if (origen == "vacio") LibroRadio() else leerRadio(archivoRadio(base, origen))?.libro
                if (libro == null) "Ese archivo ya no se puede leer; no cambié nada."
                else if (listOf("principal", "copia").map { archivoRadio(base, it) }.any { it.isFile && !apartarCopia(it) })
                    "No pude guardar aparte los originales; no cambié nada."
                else { AtomicFiles.write(archivoRadio(base, "principal"), libro.aTexto()); null }
            }.getOrDefault("No pude guardar. Revisa el espacio libre.")
        }
        return problema
    }

    // ---- Registro de restauración

    private fun diario(base: File) = File(File(base, "restauracion"), "diario.json")

    /** El registro existe pero está dañado: la app no puede saber si quedó algo a medias. */
    fun diarioIlegible(base: File): Boolean =
        diario(base).isFile && runCatching { MiniJson.obj(diario(base).readText()) }.isFailure

    class Archivado(val terminado: Boolean, val mensaje: String)

    /**
     * Archiva el registro ilegible y da por terminado SOLO si la comprobación posterior lo confirma. No deshace ninguna
     * restauración. El registro no se quita aquí: lo retira el motor ([recuperar]) cuando ya no quedan restos.
     * Si algo falla, la compuerta queda cerrada y se puede repetir.
     */
    fun archivarYConfirmar(
        base: File,
        recuperar: () -> RestoreEngine.Recuperacion,
        ahora: Long = System.currentTimeMillis(),
        punto: (String) -> Unit = {},
        copiar: (File, File) -> Unit = ::copiarFirme,
        borrar: (File) -> Boolean = { it.deleteRecursively() },
    ): Archivado {
        if (!diarioIlegible(base)) return Archivado(false, "El registro se puede leer: no hay que archivarlo.")
        ColaGuard.exclusivo { archivarDiario(base, ahora, punto, copiar, borrar) }?.let { return Archivado(false, it) }
        punto("por_confirmar")
        val problema = try {
            val r = recuperar()
            if (r.fallida) r.detalle else if (diario(base).exists()) "El registro dañado sigue ahí." else null
        } catch (x: Exception) { x.message ?: "error desconocido" }
        if (problema != null) {
            ColaGuard.bloquear()
            return Archivado(false, "La copia de archivo está guardada, pero no pude confirmar que todo quedara en orden: $problema " +
                "La app sigue protegida. Puedes reintentar.")
        }
        return Archivado(true, "Archivé el registro dañado y los datos anteriores. No se deshizo ninguna restauración: " +
            "revisa tus listas y ajustes. Cierra y vuelve a abrir Kosmofonic.")
    }

    /**
     * Copia el registro y los datos anteriores a `restauracion/archivado-<fecha>.parcial`, compara cada archivo y solo con
     * la copia completa (ya sin «.parcial») retira los originales. El registro se queda. Devuelve null o el problema.
     * Una copia «.parcial» que dejó un cierre a medias no se toca: sus originales nunca se retiraron.
     */
    private fun archivarDiario(
        base: File, ahora: Long, punto: (String) -> Unit, copiar: (File, File) -> Unit, borrar: (File) -> Boolean,
    ): String? {
        val raiz = File(base, "restauracion")
        var nombre = "archivado-$ahora"; var n = 0
        while (File(raiz, nombre).exists() || File(raiz, "$nombre.parcial").exists()) nombre = "archivado-$ahora-${++n}"
        val parcial = File(raiz, "$nombre.parcial")
        val origenes = listOf("diario.json", "previo", "staging", "merge").map { File(raiz, it) }.filter { it.exists() }
        try {
            if (!parcial.mkdirs()) return "No pude crear la carpeta de archivo. No quité nada."
            punto("creada")
            for (o in origenes) { copiarArbol(o, File(parcial, o.name), copiar); punto("copiado:${o.name}") }
            for (o in origenes) if (!iguales(o, File(parcial, o.name))) throw java.io.IOException("la copia de «${o.name}» no coincide")
            punto("verificada")
            if (!parcial.renameTo(File(raiz, nombre))) throw java.io.IOException("no pude cerrar la copia")
        } catch (x: Exception) {
            parcial.deleteRecursively()          // es la copia de este intento; los originales siguen completos
            return "No pude hacer la copia completa (${x.message}). No quité nada; puedes reintentar."
        }
        punto("publicada")
        for (o in origenes) {
            if (o.name == "diario.json") continue
            if (!runCatching { borrar(o) }.getOrDefault(false) || o.exists())
                return "La copia completa está guardada, pero no pude retirar «${o.name}». La protección sigue puesta; puedes reintentar."
            punto("retirado:${o.name}")
        }
        return null
    }

    private fun copiarFirme(origen: File, destino: File) {
        java.io.FileOutputStream(destino).use { o -> origen.inputStream().use { it.copyTo(o) }; o.flush(); o.fd.sync() }
    }

    private fun copiarArbol(origen: File, destino: File, copiar: (File, File) -> Unit) {
        if (!origen.isDirectory) { copiar(origen, destino); return }
        if (!destino.isDirectory && !destino.mkdirs()) throw java.io.IOException("no pude crear «${destino.name}»")
        val hijos = origen.listFiles() ?: throw java.io.IOException("no pude leer «${origen.name}»")
        for (h in hijos) copiarArbol(h, File(destino, h.name), copiar)
    }

    private fun iguales(a: File, b: File): Boolean {
        if (a.isDirectory) {
            val ha = a.list()?.sorted() ?: return false
            return b.isDirectory && ha == b.list()?.sorted() && ha.all { iguales(File(a, it), File(b, it)) }
        }
        return b.isFile && a.length() == b.length() && huella(a).contentEquals(huella(b))
    }

    private fun huella(f: File): ByteArray {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i ->
            val buf = ByteArray(64 * 1024)
            while (true) { val n = i.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest()
    }
}
