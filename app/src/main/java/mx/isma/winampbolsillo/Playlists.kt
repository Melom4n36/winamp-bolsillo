package mx.isma.winampbolsillo

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** Título, artista y duración de cada canción, leídos del archivo una sola vez (en segundo plano). */
object TrackInfo {
    data class Info(val title: String, val artist: String?, val durationMs: Long)

    private val cache = ConcurrentHashMap<String, Info>()
    private val pending = ConcurrentHashMap.newKeySet<String>()
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun peek(uri: String): Info? = cache[uri]

    /** Olvida lo que no se pudo leer (sin permiso, por ejemplo) para volver a intentarlo tras reconectar. */
    fun forgetUnreadable() { cache.entries.removeIf { it.value.durationMs <= 0L }; names.clear() }

    private val names = ConcurrentHashMap<String, String>()

    // Preguntarle a Android el nombre de un archivo es una consulta lenta: se recuerda la respuesta
    fun fileName(context: Context, uri: String): String = names.getOrPut(uri) {
        runCatching {
            DocumentFile.fromSingleUri(context, Uri.parse(uri))?.name?.substringBeforeLast('.')
        }.getOrNull() ?: Uri.parse(uri).lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "Pista"
    }

    /** Pide la info; cuando esté lista llama a [onReady] en el hilo principal. */
    fun load(context: Context, uri: String, onReady: () -> Unit) {
        if (cache.containsKey(uri) || !pending.add(uri)) return
        val app = context.applicationContext
        worker.execute {
            val r = MediaMetadataRetriever()
            val info = runCatching {
                r.setDataSource(app, Uri.parse(uri))
                val t = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
                val a = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }
                val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                Info(t ?: fileName(app, uri), a, d)
            }.getOrElse { Info(fileName(app, uri), null, 0L) }
            runCatching { r.release() }
            cache[uri] = info
            pending.remove(uri)
            main.post(onReady)
        }
    }

    fun label(context: Context, uri: String): String {
        val i = cache[uri] ?: return fileName(context, uri)
        return if (i.artist != null) "${i.artist} - ${i.title}" else i.title
    }
}

/**
 * Listas guardadas (JSON con las rutas de las canciones) y la lista en curso.
 * Cada escritura es atómica y deja una copia `.bak`; si el archivo se daña, se lee la copia y el dañado se aparta
 * (nunca se borra). El nombre original se guarda dentro del archivo para que «a/b» y «a:b» no se pisen.
 * Formato compatible hacia atrás: sigue incluyendo `uris`, `index` y `position`.
 */
object PlaylistStore {
    private fun dir(context: Context) = File(context.filesDir, "playlists").apply { mkdirs() }

    private fun candidates(context: Context): List<File> =
        dir(context).listFiles { f -> f.isFile && f.name.endsWith(".json") && !f.name.startsWith("_") }.orEmpty().toList()

    /** Nombre mostrado = el guardado dentro del archivo, o el del archivo en listas antiguas. */
    private fun displayOf(f: File): String =
        runCatching { AtomicFiles.read(f) { PlaylistCodec.parse(it) }?.valor?.nombre }.getOrNull() ?: f.name.removeSuffix(".json")

    private fun fileOf(context: Context, name: String): File? {
        if (name == CURRENT) return File(dir(context), CURRENT)
        val all = candidates(context)
        all.firstOrNull { displayOf(it) == name }?.let { return it }
        return all.firstOrNull { it.name == PlaylistNames.safe(name) + ".json" && runCatching { AtomicFiles.read(it) { x -> PlaylistCodec.parse(x) }?.valor?.nombre }.getOrNull() == null }
    }

    /** Archivos de lista visibles (sin la lista en curso), para respaldo y reconexión. */
    fun files(context: Context): List<File> = candidates(context)

    fun names(context: Context): List<String> = candidates(context).map { displayOf(it) }.sortedBy { it.lowercase() }

    /** false = no se guardó porque hay una restauración en curso (la compuerta está cerrada). Quien llama debe decírselo a la persona. */
    fun save(context: Context, name: String, uris: List<String>, index: Int = 0, positionMs: Long = 0): Boolean = ColaGuard.intentarEscribir {
        val d = dir(context)
        val existente = fileOf(context, name)
        val f = existente ?: File(d, if (name == CURRENT) CURRENT else PlaylistNames.fileFor(name, candidates(context).associate { it.name to (runCatching { AtomicFiles.read(it) { x -> PlaylistCodec.parse(x) }?.valor?.nombre }.getOrNull()) }))
        val previo = runCatching { AtomicFiles.read(f) { PlaylistCodec.parse(it) }?.valor }.getOrNull()
        // Se conservan los datos de reconocimiento (nombre, tamaño, huella) de las canciones que siguen en la lista
        val meta = previo?.pistas?.associateBy { it.uri }
        val pistas = if (meta.isNullOrEmpty()) null else uris.map { meta[it] ?: TrackMeta(it) }
        val doc = PlaylistDoc(if (name == CURRENT) null else name, uris, index, positionMs, pistas, previo?.extra.orEmpty())
        AtomicFiles.write(f, PlaylistCodec.write(doc), conCopia = true)
    }

    class Loaded(val uris: List<String>, val index: Int, val positionMs: Long)

    fun load(context: Context, name: String): Loaded? = runCatching {
        val f = fileOf(context, name) ?: return null
        val l = AtomicFiles.read(f) { PlaylistCodec.parse(it) } ?: return null
        val d = l.valor
        Loaded(d.uris, d.index, d.positionMs)
    }.getOrNull()

    fun delete(context: Context, name: String): Boolean = ColaGuard.intentarEscribir {
        val f = fileOf(context, name)
        if (f != null) { f.delete(); File(f.path + ".bak").delete() }
    }

    const val CURRENT = "_en_curso.json"
}
