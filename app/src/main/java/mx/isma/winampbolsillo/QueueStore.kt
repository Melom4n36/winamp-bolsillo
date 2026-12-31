package mx.isma.winampbolsillo

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/**
 * La lista en curso, guardada por el servicio de reproducción (su único dueño).
 * - El contenido (las rutas y los datos para reconocer cada canción) se escribe solo cuando la lista cambia.
 * - La posición (canción y milisegundos) va en un archivo mínimo aparte, cada pocos segundos.
 * Todo se escribe en un hilo de fondo y de forma atómica (archivo temporal + renombrar), así que un
 * cierre a medio guardar no puede dejar la lista dañada.
 */
object QueueStore {
    private const val POS = "_posicion.json"
    private val io = Executors.newSingleThreadExecutor()

    private fun dir(c: Context) = File(c.filesDir, "playlists").apply { mkdirs() }

    /** Firma de la lista, para no aplicar una posición guardada de otra lista. Sensible a orden y a cambios en medio (AUD-01). */
    fun signature(uris: List<String>): String = ColaFirma.de(uris)

    /** [alTerminar] corre en el hilo de escritura cuando ESTE guardado terminó (bien o mal): quien lo pida relee el disco. */
    fun saveContent(c: Context, uris: List<String>, index: Int, positionMs: Long, alTerminar: (() -> Unit)? = null) {
        val app = c.applicationContext
        val copy = uris.toList()
        io.execute {
            // Compuerta: durante una restauración (y hasta que la pantalla recargue la cola restaurada) no se escribe,
            // para no pisar la cola restaurada con la que el reproductor aún tiene en memoria.
            var incompleta = false
            runCatching {
                ColaGuard.intentarEscribir {
                    // Escritura durable y segura ante caídas: temporal + fsync + .bak, sin borrar el original en el
                    // fallback (AtomicFiles, AUD-02). Se añade «pistas», que las versiones anteriores saben leer.
                    incompleta = ContenidoCola.guardar(dir(app), app.filesDir, copy, index, positionMs)
                    writePos(app, copy, index, positionMs)
                }
            }
            // Los datos que falten se preguntan aparte, en otro hilo: no retrasan el guardado ni tocan el reproductor.
            if (incompleta) runCatching { Completado.pedir(app, PlaylistStore.CURRENT) }
            alTerminar?.let { runCatching(it) }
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
        AtomicFiles.write(File(dir(c), POS), o.toString(), conCopia = true)   // durable + .bak (AUD-02)
    }

    /** La lista en curso con la posición más reciente que corresponda a esa misma lista. */
    fun load(c: Context): PlaylistStore.Loaded? {
        val l = PlaylistStore.load(c, PlaylistStore.CURRENT) ?: return null
        if (l.uris.isEmpty()) return l
        // Lectura tolerante: si el POS principal está dañado, se recupera de .bak (AtomicFiles); si ambos fallan,
        // se aparta y se cae a la posición del archivo de contenido. (AUD-02)
        val p = AtomicFiles.read(File(dir(c), POS)) { JSONObject(it) }?.valor
        // Acepta la firma nueva y, al actualizar, la del formato anterior (ver ColaFirma.coincide): así no se pierde la
        // posición reciente. El siguiente guardado de posición reescribe el POS con la firma robusta.
        if (p != null && ColaFirma.coincide(p.optString("sig"), l.uris)) {
            return PlaylistStore.Loaded(l.uris, p.optInt("index", l.index).coerceIn(0, l.uris.size - 1), p.optLong("position", l.positionMs), l.pistas)
        }
        return l
    }
}
