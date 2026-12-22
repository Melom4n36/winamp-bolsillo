package mx.isma.winampbolsillo

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.text.Normalizer

/**
 * Biblioteca de música (Etapa 3): lee el índice que Android ya mantiene (MediaStore).
 * No consume permisos persistentes; solo pide "Música y audio" una vez.
 *
 * Esta parte no dibuja nada: solo lee y ordena. La pantalla llega en la siguiente pieza.
 */
data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    /** Carpeta relativa al almacenamiento, p. ej. "Music/Rock/" o "Download/". */
    val folder: String,
    /** Número de pista tal como lo da Android: disco × 1000 + pista. 0 si no tiene. */
    val track: Int,
) {
    // REN-07: claves normalizadas precalculadas UNA vez al construir la canción (en load(), fuera del hilo de pantalla).
    // Evitan recomputar norm() —NFD + 2 regex— dentro de los comparadores O(n log n) y del filtro de búsqueda. No forman
    // parte de equals/hashCode/copy (solo los parámetros del constructor), así que el comportamiento de igualdad no cambia.
    val tituloClave: String = LibraryIndex.norm(title)
    val artistaClave: String = LibraryIndex.norm(artist)
    val albumClave: String = LibraryIndex.norm(album)
    val busquedaClave: String = LibraryIndex.norm("$title $artist $album $folder")
}

class Group(val key: String, val name: String, val songs: List<Song>, val albums: Int = 0)

/** Agrupación, orden y búsqueda. Sin dependencias de Android para poder probarlo en la compilación. */
object LibraryIndex {

    const val UNKNOWN_ARTIST = "Artista desconocido"
    const val UNKNOWN_ALBUM = "Álbum desconocido"

    private val MARKS = Regex("\\p{Mn}+")
    private val SPACES = Regex("\\s+")

    /** Minúsculas, sin acentos ni espacios dobles: "Canción  Ñandú" → "cancion nandu". */
    fun norm(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(MARKS, "").lowercase().replace(SPACES, " ").trim()

    /** Android pone "<unknown>" cuando la canción no trae artista o álbum. */
    fun cleanTag(raw: String?, fallback: String): String {
        val t = raw?.trim().orEmpty()
        return if (t.isEmpty() || t == "<unknown>") fallback else t
    }

    private val bySong = compareBy<Song>({ it.tituloClave }, { it.artistaClave })

    fun songs(all: List<Song>): List<Song> = all.sortedWith(bySong)

    fun artists(all: List<Song>): List<Group> =
        all.groupBy { it.artistaClave }
            .map { (k, s) -> Group(k, s.first().artist, s.sortedWith(albumOrder), s.map { it.albumId }.distinct().size) }
            .sortedWith(compareBy<Group> { it.name == UNKNOWN_ARTIST }.thenBy { it.key })

    /** Un álbum se identifica por su id de Android; dentro, por disco y pista. */
    fun albums(all: List<Song>): List<Group> =
        all.groupBy { it.albumId }
            .map { (id, s) -> Group(id.toString(), s.first().album, s.sortedWith(trackOrder)) }
            .sortedWith(compareBy<Group> { it.name == UNKNOWN_ALBUM }.thenBy { norm(it.name) })

    fun folders(all: List<Song>): List<Group> =
        all.groupBy { it.folder }
            .map { (f, s) -> Group(f, folderName(f), s.sortedWith(trackOrder)) }
            .sortedBy { norm(it.key) }

    /** "Music/Rock/Clásicos/" → "Clásicos"; la raíz queda como "Almacenamiento". */
    fun folderName(path: String): String = path.trimEnd('/').substringAfterLast('/').ifEmpty { "Almacenamiento" }

    /** Cada palabra buscada debe aparecer en el título, artista, álbum o carpeta, sin importar acentos. */
    fun search(all: List<Song>, query: String): List<Song> {
        val words = norm(query).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return songs(all)
        return all.filter { s ->
            val hay = s.busquedaClave
            words.all { it in hay }
        }.sortedWith(bySong)
    }


    /** Antes de Android 10 solo hay ruta absoluta: "/storage/emulated/0/Music/a.mp3" → "Music/". */
    fun legacyFolder(data: String): String {
        val dir = data.substringBeforeLast('/', "")
        val rel = dir.substringAfter("/storage/emulated/0", dir).trimStart('/')
        return if (rel.isEmpty()) "" else "$rel/"
    }

    private val trackOrder = compareBy<Song>({ if (it.track > 0) it.track else Int.MAX_VALUE }, { it.tituloClave })
    private val albumOrder = compareBy<Song>({ it.albumClave }).then(trackOrder)
}

object MusicLibrary {

    val permission: String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    fun hasPermission(context: Context) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private val collection: Uri by lazy {
        if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    }

    /** Lee todas las canciones (sin tonos de llamada ni notas de voz). Llamar fuera del hilo de pantalla. */
    fun load(context: Context): List<Song> {
        val t0 = System.nanoTime()
        val songs = loadImpl(context)
        if (Diagnostics.on) Diagnostics.libraryLoaded(songs.size, (System.nanoTime() - t0) / 1e6f)
        return songs
    }

    private fun loadImpl(context: Context): List<Song> {
        if (!hasPermission(context)) return emptyList()
        @Suppress("DEPRECATION")
        val folderCol = if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.RELATIVE_PATH else MediaStore.Audio.Media.DATA
        val cols = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.TRACK, MediaStore.Audio.Media.DISPLAY_NAME, folderCol,
        )
        val out = ArrayList<Song>()
        runCatching {
            context.contentResolver.query(collection, cols, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, null)?.use { q ->
                val iId = q.getColumnIndexOrThrow(cols[0]); val iTitle = q.getColumnIndexOrThrow(cols[1])
                val iArtist = q.getColumnIndexOrThrow(cols[2]); val iAlbum = q.getColumnIndexOrThrow(cols[3])
                val iAlbumId = q.getColumnIndexOrThrow(cols[4]); val iDur = q.getColumnIndexOrThrow(cols[5])
                val iTrack = q.getColumnIndexOrThrow(cols[6]); val iName = q.getColumnIndexOrThrow(cols[7])
                val iFolder = q.getColumnIndexOrThrow(cols[8])
                while (q.moveToNext()) {
                    val id = q.getLong(iId)
                    val name = q.getString(iName).orEmpty()
                    val rawFolder = q.getString(iFolder).orEmpty()
                    val folder = if (Build.VERSION.SDK_INT >= 29) rawFolder else LibraryIndex.legacyFolder(rawFolder)
                    out += Song(
                        id = id,
                        title = q.getString(iTitle)?.takeIf { it.isNotBlank() } ?: name.substringBeforeLast('.'),
                        artist = LibraryIndex.cleanTag(q.getString(iArtist), LibraryIndex.UNKNOWN_ARTIST),
                        album = LibraryIndex.cleanTag(q.getString(iAlbum), LibraryIndex.UNKNOWN_ALBUM),
                        albumId = q.getLong(iAlbumId),
                        durationMs = q.getLong(iDur),
                        folder = folder,
                        track = q.getInt(iTrack),
                    )
                }
            }
        }
        return out
    }

    /** Ruta para reproducirla: content://media/... (no necesita permiso persistente). */
    fun uriOf(s: Song): Uri = ContentUris.withAppendedId(collection, s.id)
}

/**
 * Portadas en miniatura, una por álbum, con caché en memoria (hasta ~8 MB).
 * Android 10+ las saca de la propia canción; en versiones anteriores no se muestran.
 */
object Covers {
    private val NONE = android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ALPHA_8)
    private val cache = object : android.util.LruCache<Long, android.graphics.Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: Long, value: android.graphics.Bitmap) = value.byteCount.coerceAtLeast(1)
    }
    private val pool = java.util.concurrent.Executors.newFixedThreadPool(2)
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    fun load(context: Context, s: Song, sizePx: Int, done: (android.graphics.Bitmap?) -> Unit) {
        cache.get(s.albumId)?.let { done(it.takeIf { b -> b !== NONE }); return }
        if (Build.VERSION.SDK_INT < 29) { done(null); return }
        val app = context.applicationContext
        pool.execute {
            val b = runCatching {
                app.contentResolver.loadThumbnail(MusicLibrary.uriOf(s), android.util.Size(sizePx, sizePx), null)
            }.getOrNull()
            cache.put(s.albumId, b ?: NONE)
            main.post { done(b) }
        }
    }

    fun clear() = cache.evictAll()
}
