package mx.isma.winampbolsillo

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.documentfile.provider.DocumentFile
import org.json.JSONArray
import org.json.JSONObject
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

/** Listas guardadas (JSON con las rutas de las canciones) y la lista en curso. */
object PlaylistStore {
    private fun dir(context: Context) = File(context.filesDir, "playlists").apply { mkdirs() }
    private fun safe(name: String) = name.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_").take(60)

    fun names(context: Context): List<String> =
        dir(context).listFiles { f -> f.name.endsWith(".json") && !f.name.startsWith("_") }.orEmpty()
            .map { it.name.removeSuffix(".json") }.sortedBy { it.lowercase() }

    fun save(context: Context, name: String, uris: List<String>, index: Int = 0, positionMs: Long = 0) {
        val o = JSONObject().put("uris", JSONArray(uris)).put("index", index).put("position", positionMs)
        File(dir(context), if (name == CURRENT) CURRENT else safe(name) + ".json").writeText(o.toString())
    }

    class Loaded(val uris: List<String>, val index: Int, val positionMs: Long)

    fun load(context: Context, name: String): Loaded? = runCatching {
        val f = File(dir(context), if (name == CURRENT) CURRENT else safe(name) + ".json")
        if (!f.exists()) return null
        val o = JSONObject(f.readText())
        val a = o.getJSONArray("uris")
        Loaded(List(a.length()) { a.getString(it) }, o.optInt("index", 0), o.optLong("position", 0))
    }.getOrNull()

    fun delete(context: Context, name: String) { File(dir(context), safe(name) + ".json").delete() }

    const val CURRENT = "_en_curso.json"
}
