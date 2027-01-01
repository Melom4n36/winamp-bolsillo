package mx.isma.winampbolsillo

import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Qué permisos de archivos sueltos se pueden soltar (KOS-18). Lógica pura. Soltar un permiso es irreversible, así que
 * ante la duda no se suelta ninguno: restauración en curso o sin resolver, o una lista que no se puede leer.
 */
object LiberacionPermisos {
    private val recientes: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Se llama ANTES de guardar un permiso: la lista que lo usa puede tardar en llegar al disco. */
    fun recienTomado(uri: String) { recientes.add(uri) }

    /** [persistidas] se consulta con la compuerta y el candado tomados. Devuelve cuántas se soltaron. */
    fun soltar(dirListas: File, base: File, persistidas: () -> List<String>, soltarUna: (String) -> Unit): Int {
        var n = 0
        ColaGuard.intentarEscribir {
            CandadoListas.con {
                val dadas = persistidas()
                val usadas = usadas(dirListas, base) ?: return@con
                for (u in dadas) if (u !in usadas && u !in recientes) { soltarUna(u); n++ }
            }
        }
        return n
    }

    /** Todo lo que alguna lista, su historial o un pendiente todavía nombra; null si algo no se puede leer. */
    private fun usadas(dirListas: File, base: File): Set<String>? {
        val todos = dirListas.listFiles()?.filter { it.isFile } ?: return null
        // Un archivo apartado por dañado y sin reemplazo: no se sabe qué canciones tenía.
        for (f in todos) {
            if (".danada-" !in f.name) continue
            val original = f.name.substringBefore(".danada-")
            if (original != "_posicion.json" && !File(dirListas, original).exists()) return null
        }
        val usadas = HashSet<String>()
        for (f in todos) {
            if (!f.name.endsWith(".json") || (f.name.startsWith("_") && f.name != PlaylistRepo.CURRENT)) continue
            val doc = runCatching { AtomicFiles.read(f) { PlaylistCodec.parse(it) } }.getOrNull()?.valor ?: return null
            usadas.addAll(doc.uris)
            doc.pistas?.forEach { m -> m.original?.let { usadas.add(it.uri) } }
        }
        runCatching { PendientesStore.cargar(base) }.getOrNull()?.forEach { p ->
            usadas.add(p.uriOriginal)
            p.solicitada?.let { usadas.add(it) }
            p.candidatas.forEach { usadas.add(it.uri) }
        }
        return usadas
    }
}
