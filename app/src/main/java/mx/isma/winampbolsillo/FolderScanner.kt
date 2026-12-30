package mx.isma.winampbolsillo

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

/**
 * Recorre una carpeta elegida con el selector de Android pidiendo de una vez el ID, el nombre y el tipo
 * de cada hijo: una consulta por carpeta, en vez de varias por archivo como DocumentFile.
 */
object FolderScanner {
    /** [ruta]: camino dentro del árbol elegido, con los nombres vistos al recorrerlo. */
    class Entry(val uri: Uri, val name: String, val mime: String, val size: Long? = null, val ruta: String = name)

    private val PROJ = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_SIZE,
    )

    /** Todos los archivos (no carpetas) bajo el árbol, hasta [maxDepth] niveles. */
    fun files(context: Context, tree: Uri, maxDepth: Int = 8): List<Entry> {
        val out = ArrayList<Entry>()
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        walk(context, tree, rootId, "", 0, maxDepth, out)
        return out
    }

    private fun walk(context: Context, tree: Uri, parentId: String, prefijo: String, depth: Int, maxDepth: Int, out: MutableList<Entry>) {
        if (depth > maxDepth) return
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        val dirs = ArrayList<Pair<String, String>>()
        for (attempt in 0..1) {
            val loading = context.contentResolver.query(children, PROJ, null, null, null)?.use { c ->
                val stillLoading = c.extras?.getBoolean(DocumentsContract.EXTRA_LOADING) == true
                if (stillLoading && attempt == 0) return@use true
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    val mime = c.getString(2) ?: ""
                    val size = if (c.isNull(3)) null else c.getLong(3).takeIf { it >= 0 }
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) dirs.add(id to "$prefijo$name/")
                    else out.add(Entry(DocumentsContract.buildDocumentUriUsingTree(tree, id), name, mime, size, prefijo + name))
                }
                false
            } ?: false
            if (!loading) break
            Thread.sleep(400) // el proveedor sigue cargando: un reintento
        }
        for ((d, p) in dirs) walk(context, tree, d, p, depth + 1, maxDepth, out)
    }
}
