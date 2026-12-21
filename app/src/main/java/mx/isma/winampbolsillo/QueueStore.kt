package mx.isma.winampbolsillo

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/**
 * La lista en curso, guardada por el servicio de reproducción (su único dueño).
 * - El contenido (las rutas) se escribe solo cuando la lista cambia.
 * - La posición (canción y milisegundos) va en un archivo mínimo aparte, cada pocos segundos.
 * Todo se escribe en un hilo de fondo y de forma atómica (archivo temporal + renombrar), así que un
 * cierre a medio guardar no puede dejar la lista dañada.
 */
object QueueStore {
    private const val POS = "_posicion.json"
    private val io = Executors.newSingleThreadExecutor()

    private fun dir(c: Context) = File(c.filesDir, "playlists").apply { mkdirs() }

    private fun atomicWrite(f: File, text: String) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }

    /** Firma corta de la lista, para no aplicar una posición guardada de otra lista. */
    fun signature(uris: List<String>): String = "${uris.size}:${uris.firstOrNull().hashCode()}:${uris.lastOrNull().hashCode()}"

    fun saveContent(c: Context, uris: List<String>, index: Int, positionMs: Long) {
        val app = c.applicationContext
        val copy = uris.toList()
        io.execute {
            // Compuerta: durante una restauración (y hasta que la pantalla recargue la cola restaurada) no se escribe,
            // para no pisar la cola restaurada con la que el reproductor aún tiene en memoria.
            runCatching {
                ColaGuard.intentarEscribir {
                    val o = JSONObject().put("uris", JSONArray(copy)).put("index", index).put("position", positionMs)
                    atomicWrite(File(dir(app), PlaylistStore.CURRENT), o.toString())
                    writePos(app, copy, index, positionMs)
                }
            }
        }
    }

    fun savePosition(c: Context, uris: List<String>, index: Int, positionMs: Long) {
        val app = c.applicationContext
        val sig = signature(uris)
        io.execute { runCatching { ColaGuard.intentarEscribir { writePos(app, sig, index, positionMs) } } }
    }

    private fun writePos(c: Context, uris: List<String>, index: Int, positionMs: Long) = writePos(c, signature(uris), index, positionMs)

    private fun writePos(c: Context, sig: String, index: Int, positionMs: Long) {
        val o = JSONObject().put("sig", sig).put("index", index).put("position", positionMs)
        atomicWrite(File(dir(c), POS), o.toString())
    }

    /** La lista en curso con la posición más reciente que corresponda a esa misma lista. */
    fun load(c: Context): PlaylistStore.Loaded? {
        val l = PlaylistStore.load(c, PlaylistStore.CURRENT) ?: return null
        if (l.uris.isEmpty()) return l
        val p = runCatching { JSONObject(File(dir(c), POS).readText()) }.getOrNull()
        if (p != null && p.optString("sig") == signature(l.uris)) {
            return PlaylistStore.Loaded(l.uris, p.optInt("index", l.index).coerceIn(0, l.uris.size - 1), p.optLong("position", l.positionMs))
        }
        return l
    }
}
