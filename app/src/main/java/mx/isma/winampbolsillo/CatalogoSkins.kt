package mx.isma.winampbolsillo

enum class FiltroSkins(val etiqueta: String) { TODAS("Todas"), INCLUIDAS("Incluidas"), IMPORTADAS("Importadas"), FAVORITAS("Favoritas") }

/** [archivo] null = el skin clásico de base. */
data class EntradaSkin(val archivo: String?, val titulo: String, val incluida: Boolean, val actual: Boolean, val favorita: Boolean = false)

/** Qué muestra el selector de skins (lógica pura). No instala, borra ni cambia ningún skin. */
object CatalogoSkins {
    const val BASE = "Skin clásico (base)"
    /** Preferencia con los skins marcados; «» es el de base. */
    const val CLAVE_FAVORITOS = "skinsFavoritos"

    fun titulo(archivo: String): String = archivo.substringBeforeLast('.').replace('_', ' ')

    /**
     * [archivos] en el orden en que se listan; [incluidos] los que trae la app; [actual] el nombre guardado («» = base).
     * La búsqueda ignora acentos y mayúsculas y pide todas las palabras.
     */
    fun lista(archivos: List<String>, incluidos: Set<String>, actual: String, consulta: String, filtro: FiltroSkins,
              favoritas: Set<String> = emptySet()): List<EntradaSkin> {
        val palabras = LibraryIndex.norm(consulta).split(' ').filter { it.isNotEmpty() }
        val todas = listOf(EntradaSkin(null, BASE, true, actual.isEmpty(), "" in favoritas)) +
            archivos.map { EntradaSkin(it, titulo(it), it in incluidos, it == actual, it in favoritas) }
        return todas.filter { e ->
            when (filtro) {
                FiltroSkins.TODAS -> true
                FiltroSkins.FAVORITAS -> e.favorita
                else -> e.incluida == (filtro == FiltroSkins.INCLUIDAS)
            } &&
                LibraryIndex.norm(e.titulo).let { t -> palabras.all { it in t } }
        }
    }
}
