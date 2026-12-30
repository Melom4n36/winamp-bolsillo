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
        val cubiertas = todos.map { PendientesStore.clave(it) }.toHashSet()
        val sin = repo.files().filter { f ->
            val doc = repo.documento(f.name) ?: return@filter false
            doc.uris.indices.any { i -> sinLocalizar(doc.uris[i]) && "${f.name}|$i|${doc.uris[i]}" !in cubiertas }
        }.map { it.name }.toSet()
        return Resumen(todos.groupingBy { it.lista }.eachCount(), sin)
    }

    private fun sinLocalizar(uri: String) = ReferenciaM3u.es(uri) && !ReferenciaM3u.esRed(uri)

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
                fun vigente(p: Pendiente) = doc.uris.getOrNull(p.indice) == p.uriOriginal
                val cubiertas = deLista.filter { vigente(it) }.map { it.indice }.toHashSet()
                val obsoletos = deLista.filterNot { vigente(it) }
                val usados = HashSet<String>()
                val firma = ColaFirma.de(doc.uris)
                val nuevos = ArrayList<Pendiente>()
                for ((i, uri) in doc.uris.withIndex()) {
                    if (!sinLocalizar(uri) || i in cubiertas) continue
                    val meta = PlaylistCodec.metaAt(doc, i).let { m -> if (m.nombre != null) m else m.copy(nombre = ReferenciaM3u.nombreDeArchivo(ReferenciaM3u.original(uri) ?: uri)) }
                    val previo = obsoletos.firstOrNull { it.uriOriginal == uri }
                    val copias = doc.uris.count { it == uri }
                    if (previo != null) { usados.add(uri); nuevos.add(previo.copy(indice = i, firma = firma, copias = copias, solicitada = null)) }
                    else nuevos.add(Pendiente(archivo, i, uri, meta.nombre, Veredicto.PERDIDA, emptyList(),
                        "Todavía no se ha buscado en ninguna carpeta", referencia = meta, firma = firma, copias = copias))
                }
                if (nuevos.isNotEmpty()) {
                    val quedan = todos.filterNot { it.lista == archivo && !vigente(it) && it.uriOriginal in usados }
                    val ocupadas = nuevos.map { PendientesStore.clave(it) }.toHashSet()
                    PendientesStore.guardar(base, quedan.filterNot { PendientesStore.clave(it) in ocupadas } + nuevos)
                }
                nuevos.size
            } }
        }
        return r
    }
}
