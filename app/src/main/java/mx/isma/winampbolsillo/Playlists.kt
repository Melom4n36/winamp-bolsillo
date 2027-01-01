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
    fun fileName(context: Context, uri: String): String = if (ReferenciaM3u.es(uri)) ReferenciaM3u.etiqueta(uri) else names.getOrPut(uri) {
        runCatching {
            DocumentFile.fromSingleUri(context, Uri.parse(uri))?.name?.substringBeforeLast('.')
        }.getOrNull() ?: Uri.parse(uri).lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "Pista"
    }

    /** Pide la info; cuando esté lista llama a [onReady] en el hilo principal. */
    fun load(context: Context, uri: String, onReady: () -> Unit) {
        if (ReferenciaM3u.es(uri) || cache.containsKey(uri) || !pending.add(uri)) return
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
 * La lógica vive en [PlaylistRepo] (pura, probada en la JVM); aquí solo se añade Android y la compuerta de la cola.
 */
object PlaylistStore {
    private fun repo(context: Context) = PlaylistRepo(File(context.filesDir, "playlists"), context.filesDir)

    /** Archivos de lista visibles (sin la lista en curso), para respaldo y reconexión. */
    fun files(context: Context): List<File> = repo(context).files()

    fun names(context: Context): List<String> = repo(context).names()

    /** false = no se guardó porque hay una restauración en curso (la compuerta está cerrada). Quien llama debe decírselo a la persona. */
    fun save(context: Context, name: String, uris: List<String>, index: Int = 0, positionMs: Long = 0, pistas: List<TrackMeta>? = null,
             marca: Long? = ColaGuard.marca()): Boolean =
        ColaGuard.escribirVigente(marca) { repo(context).save(name, uris, index, positionMs, pistas) }

    /** Para quien guarda una copia que leyó antes (el editor). null = restauración en curso; false = cambió por fuera. */
    fun saveSiNoCambio(context: Context, name: String, base: List<String>, entradas: List<TrackMeta>, memoria: MemoriaReconocimiento): Boolean? {
        var guardada = false
        val ok = ColaGuard.intentarEscribir { guardada = repo(context).guardarEntradas(name, base, entradas, memoria) }
        return if (!ok) null else guardada
    }

    /** Crea una playlist vacía. Devuelve el texto del problema, o null si se creó. */
    fun create(context: Context, name: String): String? {
        var err: String? = null
        val ok = ColaGuard.intentarEscribir { err = repo(context).crear(name) }
        return if (!ok) RESTAURANDO else err
    }

    /** El motivo por el que [name] no sirve para una lista nueva, o null si sirve. */
    fun problemaDeNombre(context: Context, name: String): String? = repo(context).validarNombre(name).error

    /** Cambia el nombre de la lista guardada en [archivo]. Devuelve el texto del problema, o null si se cambió. */
    fun rename(context: Context, archivo: String, newName: String): String? {
        var err: String? = null
        val ok = ColaGuard.intentarEscribir { err = repo(context).renombrarArchivo(archivo, newName) }
        return if (!ok) RESTAURANDO else err
    }

    fun exists(context: Context, name: String): Boolean = repo(context).existe(name)
    /** El nombre de la playlist existente que coincide sin distinguir mayúsculas, o null. Para avisar antes de sobrescribir. */
    fun existing(context: Context, name: String): String? = repo(context).existente(name)

    class Loaded(val uris: List<String>, val index: Int, val positionMs: Long, val pistas: List<TrackMeta>? = null)

    /** El nombre de ARCHIVO de la lista que se ve como [name], o null. */
    fun archivo(context: Context, name: String): String? = repo(context).archivoDeNombre(name)

    fun load(context: Context, name: String): Loaded? = runCatching {
        val l = repo(context).load(name) ?: return null
        Loaded(l.uris, l.index, l.positionMs, l.pistas)
    }.getOrNull()

    /** La lista en curso, o null si no existe o no se puede leer. */
    fun loadCola(context: Context): Loaded? = runCatching {
        val l = repo(context).cargarCola() ?: return null
        Loaded(l.uris, l.index, l.positionMs, l.pistas)
    }.getOrNull()

    /** Borra la lista guardada en [archivo]. Devuelve el texto del problema, o null si de verdad se borró. */
    fun delete(context: Context, archivo: String): String? {
        var r = Borrado.FALLO
        val ok = ColaGuard.intentarEscribir { r = repo(context).borrarArchivo(archivo) }
        return when {
            !ok -> RESTAURANDO
            r == Borrado.FALLO -> "No pude borrar la playlist. Sigue en tu lista; inténtalo de nuevo."
            r == Borrado.NO_EXISTE -> "Esa playlist ya no existe"
            else -> null
        }
    }

    const val CURRENT = PlaylistRepo.CURRENT
    const val RESTAURANDO = ImportacionM3u.RESTAURANDO
}
