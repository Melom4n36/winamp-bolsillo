package mx.isma.winampbolsillo

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * La parte de Android de [CompletarReconocimiento]: pregunta los datos de cada canción en un hilo propio, de baja
 * prioridad, avisa del avance y se puede cancelar. No calcula huellas, no toca el reproductor y no cambia direcciones.
 */
object Completado {
    class Avance(val hechas: Int, val total: Int)

    private val hilo = Executors.newSingleThreadExecutor { r ->
        Thread(r, "reconocimiento").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }
    }
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private val enCola = ConcurrentHashMap.newKeySet<String>()
    private val cancelaciones = AtomicInteger()

    /** La persona canceló: no se vuelve a recorrer todo solo hasta reabrir la app. Lo que añada después sí se anota. */
    @Volatile var barridoCancelado = false
        private set

    /** La pantalla visible, si quiere ver el avance (null = terminó). Se asigna y se llama en el hilo principal. */
    var observador: ((Avance?) -> Unit)? = null

    private fun avisar(a: Avance?) { main.post { observador?.invoke(a) } }

    /** Pide completar el archivo de lista [archivo] (o la cola). Repetir la petición antes de que empiece no la duplica. */
    fun pedir(context: Context, archivo: String) {
        if (!enCola.add(archivo)) return
        val app = context.applicationContext
        val turno = cancelaciones.get()
        hilo.execute {
            enCola.remove(archivo)
            if (turno != cancelaciones.get()) return@execute
            var avisado = false
            runCatching {
                if (!Backup.restauracionBloquea(app)) {
                    CompletarReconocimiento(File(app.filesDir, "playlists"), { consultar(app, it) }).archivo(
                        archivo, cancelado = { turno != cancelaciones.get() },
                        progreso = { hechas, total ->
                            // Con pocas canciones termina antes de poder leer el aviso: solo se muestra en listas largas.
                            if (total > 20 && hechas % 10 == 0) { avisado = true; avisar(Avance(hechas, total)) }
                        },
                    )
                }
            }
            if (avisado) avisar(null)
        }
    }

    /** Recorre todas las listas y la cola. Llamar fuera del hilo principal. */
    fun barrer(context: Context) {
        if (barridoCancelado) return
        for (f in PlaylistStore.files(context)) pedir(context, f.name)
        pedir(context, PlaylistStore.CURRENT)
    }

    fun cancelar() {
        barridoCancelado = true
        cancelaciones.incrementAndGet()
        enCola.clear()
        avisar(null)
    }

    /** Lo que se puede saber HOY de [uri], o null si no se puede consultar (se reintenta otro día). */
    private fun consultar(context: Context, uri: String): TrackMeta? {
        val u = Uri.parse(uri)
        val medios = u.authority == MediaStore.AUTHORITY
        val columnas = arrayListOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        if (medios) columnas += listOf(MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.DURATION)
        val dato = context.contentResolver.query(u, columnas.toTypedArray(), null, null, null)?.use { c ->
            if (!c.moveToFirst()) return@use null
            fun texto(i: Int) = if (i >= c.columnCount || c.isNull(i)) null else c.getString(i)?.takeIf { it.isNotBlank() && it != "<unknown>" }
            fun numero(i: Int) = if (i >= c.columnCount || c.isNull(i)) null else c.getLong(i).takeIf { it > 0 }
            val nombre = texto(0) ?: return@use null
            TrackMeta(uri, nombre, numero(1), if (medios) numero(4) else null, if (medios) texto(2) else null, if (medios) texto(3) else null)
        } ?: return null
        return if (medios) dato else conEtiquetas(context, u, dato)
    }

    /** Las carpetas y archivos sueltos no dan duración ni etiquetas en la consulta: se leen del propio archivo. */
    private fun conEtiquetas(context: Context, u: Uri, dato: TrackMeta): TrackMeta {
        TrackInfo.peek(dato.uri)?.takeIf { it.durationMs > 0 }?.let {
            return dato.copy(duracionMs = it.durationMs, titulo = it.title, artista = it.artist)
        }
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, u)
            fun etiqueta(k: Int) = r.extractMetadata(k)?.takeIf { it.isNotBlank() }
            dato.copy(
                duracionMs = etiqueta(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.takeIf { it > 0 },
                titulo = etiqueta(MediaMetadataRetriever.METADATA_KEY_TITLE), artista = etiqueta(MediaMetadataRetriever.METADATA_KEY_ARTIST),
            )
        } catch (_: Exception) {
            dato
        } finally {
            runCatching { r.release() }
        }
    }
}
