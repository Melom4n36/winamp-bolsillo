package mx.isma.winampbolsillo

import java.io.File

/*
 * Volver a la revisión de canciones desde Mis playlists (lógica pura). La identidad de una lista es su ARCHIVO, que no
 * cambia al renombrarla. Retomar la revisión no escribe nada; «rehacer» solo toca la lista pedida.
 */
object AccesoPendientes {
    class Resumen(
        /** Por revisar, por archivo de lista (incluye la cola en curso si tiene). Las listas borradas no cuentan. */
        val porArchivo: Map<String, Int>,
        /** Listas con entradas importadas sin localizar que no tienen registro de revisión en su posición actual. */
        val sinRegistro: Set<String>,
    ) { val total: Int get() = porArchivo.values.sum() }

    fun nombreVisible(repo: PlaylistRepo, archivo: String): String =
        if (archivo == PlaylistRepo.CURRENT) "Cola actual" else repo.nombreDeArchivo(archivo) ?: "${archivo.removeSuffix(".json")} (lista borrada)"

    private fun existe(repo: PlaylistRepo, archivo: String) = archivo == PlaylistRepo.CURRENT || repo.nombreDeArchivo(archivo) != null

    /** Pendientes de listas que siguen existiendo; con [soloArchivo], solo los de esa. */
    fun vigentes(todos: List<Pendiente>, repo: PlaylistRepo, soloArchivo: String? = null): List<Pendiente> {
        val hay = HashMap<String, Boolean>()
        return todos.filter { (soloArchivo == null || it.lista == soloArchivo) && hay.getOrPut(it.lista) { existe(repo, it.lista) } }
            .sortedWith(compareBy({ it.lista }, { it.indice }))
    }

    fun resumen(repo: PlaylistRepo, base: File): Resumen {
        val todos = vigentes(PendientesStore.cargar(base), repo)
        val porLista = todos.groupBy { it.lista }
        val sin = repo.files().filter { f ->
            val doc = repo.documento(f.name) ?: return@filter false
            val cubiertas = cubiertas(porLista[f.name].orEmpty(), doc.uris)
            doc.uris.indices.any { i -> sinLocalizar(doc.uris[i]) && i !in cubiertas }
        }.map { it.name }.toSet()
        return Resumen(todos.groupingBy { it.lista }.eachCount(), sin)
    }

    private fun sinLocalizar(uri: String) = ReferenciaM3u.es(uri) && !ReferenciaM3u.esRed(uri)

    /** Posiciones con un registro que todavía se puede aplicar: la MISMA regla que confirmar ([RevisionPendientes.vigente]). */
    private fun cubiertas(deLista: List<Pendiente>, uris: List<String>): Set<Int> =
        deLista.filter { RevisionPendientes.vigente(it, uris) }.map { it.indice }.toHashSet()

    /**
     * Registro nuevo para la posición [i] a partir de los [viejos] de la misma referencia. Si era única antes y sigue
     * siéndolo, es la misma entrada y conserva todo. Con repetidas no se sabe qué copia es cuál: solo quedan elegibles las
     * candidatas que valían para TODOS esos registros; el resto pasa a «anteriores» y la evidencia baja a dudosa.
     */
    private fun reconstruir(viejos: List<Pendiente>, i: Int, firma: String, copias: Int): Pendiente {
        val uno = viejos.singleOrNull()
        if (uno != null && uno.copias == 1 && copias == 1) return uno.copy(indice = i, firma = firma, solicitada = null)
        val comunes = viejos.map { v -> v.candidatas.map { it.uri }.toSet() }.reduce { a, b -> a intersect b }
        val candidatas = viejos.first().candidatas.filter { c -> c.uri in comunes && viejos.all { v -> c in v.candidatas } }
        val vigentes = candidatas.map { it.uri }.toSet()
        val anteriores = viejos.flatMap { it.candidatas + it.anteriores }.distinctBy { it.uri }.filter { it.uri !in vigentes }
        val (veredicto, motivo) = when (candidatas.size) {
            0 -> Veredicto.PERDIDA to "La lista cambió: vuelve a buscar en la carpeta"
            1 -> Veredicto.CONFIRMAR to "La lista cambió: revisa esta propuesta"
            else -> Veredicto.AMBIGUA to "La lista cambió: hay varios archivos posibles"
        }
        return viejos.first().copy(indice = i, firma = firma, copias = copias, candidatas = candidatas, anteriores = anteriores,
            veredicto = veredicto, motivo = motivo, nivel = Nivel.DUDOSA, solicitada = null)
    }

    /**
     * Rehace SIN carpeta el registro de las entradas importadas sin localizar de una lista guardada (un cierre del proceso
     * entre guardar la lista y sus pendientes, o una lista editada). Lo vigente se queda igual; lo que cambió de posición
     * conserva sus candidatas. Devuelve cuántas se añadieron, o null si no se pudo (restauración en curso o sin la lista).
     */
    fun rehacer(dirListas: File, base: File, archivo: String): Int? {
        var r: Int? = null
        ColaGuard.intentarEscribir {
            r = CandadoListas.con { synchronized(PendientesStore) {
                val doc = PlaylistRepo(dirListas).documento(archivo) ?: return@synchronized null
                val todos = PendientesStore.cargar(base)
                val deLista = todos.filter { it.lista == archivo }
                val cubiertas = cubiertas(deLista, doc.uris)
                // Registros de entradas sin localizar que ya no se pueden aplicar: se sustituyen o sobran.
                val obsoletos = deLista.filter { sinLocalizar(it.uriOriginal) && !RevisionPendientes.vigente(it, doc.uris) }
                val firma = ColaFirma.de(doc.uris)
                val nuevos = ArrayList<Pendiente>()
                for ((i, uri) in doc.uris.withIndex()) {
                    if (!sinLocalizar(uri) || i in cubiertas) continue
                    val copias = doc.uris.count { it == uri }
                    val viejos = obsoletos.filter { it.uriOriginal == uri }
                    if (viejos.isNotEmpty()) { nuevos.add(reconstruir(viejos, i, firma, copias)); continue }
                    val meta = PlaylistCodec.metaAt(doc, i).let { m -> if (m.nombre != null) m else m.copy(nombre = ReferenciaM3u.nombreDeArchivo(ReferenciaM3u.original(uri) ?: uri)) }
                    nuevos.add(Pendiente(archivo, i, uri, meta.nombre, Veredicto.PERDIDA, emptyList(),
                        "Todavía no se ha buscado en ninguna carpeta", referencia = meta, firma = firma, copias = copias))
                }
                if (nuevos.isNotEmpty() || obsoletos.isNotEmpty()) {
                    val fuera = (obsoletos + nuevos).map { PendientesStore.clave(it) }.toHashSet()
                    PendientesStore.guardar(base, todos.filterNot { PendientesStore.clave(it) in fuera } + nuevos)
                }
                nuevos.size
            } }
        }
        return r
    }
}
