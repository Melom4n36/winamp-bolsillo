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

    /**
     * Mueve el registro dañado y los datos anteriores a `restauracion/archivado-<fecha>/`. No deshace nada: los datos
     * actuales se quedan como están. Solo se usa si el registro es ilegible y la persona lo confirma.
     */
    fun archivarDiario(base: File, ahora: Long = System.currentTimeMillis()): String? {
        if (!diarioIlegible(base)) return "El registro se puede leer: no hay que archivarlo."
        val raiz = File(base, "restauracion"); val archivo = File(raiz, "archivado-$ahora")
        if (!archivo.mkdirs()) return "No pude crear la carpeta de archivo."
        // El registro se copia primero y se quita al final: si algo falla a medias, no se pierde.
        runCatching { diario(base).copyTo(File(archivo, "diario.json")) }.getOrNull() ?: return "No pude copiar el registro."
        for (n in listOf("previo", "staging", "merge")) {
            val d = File(raiz, n)
            if (d.exists() && !d.renameTo(File(archivo, n))) return "No pude archivar «$n». No quité el registro."
        }
        return if (diario(base).delete()) null else "No pude quitar el registro dañado."
    }
}
