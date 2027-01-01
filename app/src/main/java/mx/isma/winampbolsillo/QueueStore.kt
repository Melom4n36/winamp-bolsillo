package mx.isma.winampbolsillo

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Una petición de guardar la cola, con la marca de la compuerta del momento en que se pidió. */
class PedidoCola(val uris: List<String>, val index: Int, val positionMs: Long, val marca: Long?)

/**
 * Qué falta por llegar al disco (KOS-03). Lógica pura; se usa desde un solo hilo.
 * Un fallo deja el pedido pendiente: el siguiente guardado (aunque sea de posición) escribe la cola completa.
 * [alFallar] avisa una sola vez por racha de fallos. Lo pedido antes de cerrarse la compuerta se descarta.
 */
class GuardadoCola(
    private val guardarTodo: (PedidoCola) -> Unit,
    private val guardarPosicion: (PedidoCola) -> Unit,
    private val alFallar: () -> Unit,
) {
    private var pendiente: PedidoCola? = null
    val hayPendiente: Boolean get() = pendiente != null

    fun contenido(p: PedidoCola) = escribir(p, guardarTodo)
    fun posicion(p: PedidoCola) = escribir(p, if (pendiente != null) guardarTodo else guardarPosicion)
    fun reintentar() { pendiente?.let { escribir(it, guardarTodo) } }

    private fun escribir(p: PedidoCola, como: (PedidoCola) -> Unit) {
        var fallo = false
        val corrio = ColaGuard.escribirVigente(p.marca) { try { como(p) } catch (_: Exception) { fallo = true } }
        if (!corrio) {
            if (pendiente?.marca != ColaGuard.marca()) pendiente = null     // la cola de antes de restaurar ya no se guarda
        } else if (!fallo) pendiente = null
        else {
            val primero = pendiente == null
            pendiente = p
            if (primero) alFallar()
        }
    }
}

/**
 * La lista en curso, guardada por el servicio de reproducción (su único dueño).
 * - El contenido (las rutas y los datos para reconocer cada canción) se escribe solo cuando la lista cambia.
 * - La posición (canción y milisegundos) va en un archivo mínimo aparte, cada pocos segundos.
 * Todo se escribe en un hilo de fondo y de forma atómica (archivo temporal + renombrar), así que un
 * cierre a medio guardar no puede dejar la lista dañada.
 */
object QueueStore {
    private const val POS = "_posicion.json"
    private const val REINTENTO_S = 30L
    private val io = Executors.newSingleThreadScheduledExecutor()
    private var reintentoAgendado = false          // solo se toca en el hilo de io
    private var guardado: GuardadoCola? = null

    /** Lo pone el servicio: avisa a la persona de que la cola no se está pudiendo guardar. Llega en el hilo de escritura. */
    @Volatile var avisoDeFallo: (() -> Unit)? = null

    private fun dir(c: Context) = File(c.filesDir, "playlists").apply { mkdirs() }

    /** Firma de la lista, para no aplicar una posición guardada de otra lista. Sensible a orden y a cambios en medio (AUD-01). */
    fun signature(uris: List<String>): String = ColaFirma.de(uris)

    private fun guardado(app: Context): GuardadoCola = guardado ?: GuardadoCola(
        guardarTodo = { p ->
            // Escritura durable y segura ante caídas: temporal + fsync + .bak, sin borrar el original en el
            // fallback (AtomicFiles, AUD-02). Se añade «pistas», que las versiones anteriores saben leer.
            val incompleta = ContenidoCola.guardar(dir(app), app.filesDir, p.uris, p.index, p.positionMs)
            writePos(app, p.uris, p.index, p.positionMs)
            // Los datos que falten se preguntan aparte, en otro hilo: no retrasan el guardado ni tocan el reproductor.
            if (incompleta) runCatching { Completado.pedir(app, PlaylistStore.CURRENT) }
        },
        guardarPosicion = { p -> writePos(app, p.uris, p.index, p.positionMs) },
        alFallar = { avisoDeFallo?.invoke() },
    ).also { guardado = it }

    private fun enDisco(app: Context, accion: (GuardadoCola) -> Unit, despues: (() -> Unit)? = null) {
        io.execute {
            runCatching { accion(guardado(app)) }
            agendarReintento(app)
            despues?.let { runCatching(it) }
        }
    }

    private fun agendarReintento(app: Context) {
        if (reintentoAgendado || guardado?.hayPendiente != true) return
        reintentoAgendado = true
        io.schedule({
            reintentoAgendado = false
            runCatching { guardado(app).reintentar() }
            agendarReintento(app)
        }, REINTENTO_S, TimeUnit.SECONDS)
    }

    /** [alTerminar] corre en el hilo de escritura cuando ESTE guardado terminó (bien o mal): quien lo pida relee el disco. */
    fun saveContent(c: Context, uris: List<String>, index: Int, positionMs: Long, alTerminar: (() -> Unit)? = null) {
        // Compuerta: durante una restauración (y hasta que el reproductor tenga la cola restaurada) no se escribe, ni
        // tampoco después lo que se pidió antes: la marca se toma AQUÍ, no cuando le toque al hilo de escritura.
        val p = PedidoCola(uris.toList(), index, positionMs, ColaGuard.marca())
        // Una emisora nunca se guarda como lista: la que hay en disco es la de canciones y así se queda.
        val radio = RadioReglas.contieneRadio(p.uris)
        enDisco(c.applicationContext, { if (!radio) it.contenido(p) }, alTerminar)
    }

    /**
     * Guarda la cola y COMPRUEBA releyéndola que quedó igual (canciones, orden, actual y posición). Antes de poner la
     * radio: solo si [listo] recibe true se puede cambiar lo que hay en el reproductor. [listo] llega en el hilo de escritura.
     */
    fun resguardar(c: Context, uris: List<String>, index: Int, positionMs: Long, listo: (Boolean) -> Unit) {
        val app = c.applicationContext
        val p = PedidoCola(uris.toList(), index, positionMs, ColaGuard.marca())
        io.execute {
            val ok = runCatching {
                if (p.marca == null || RadioReglas.contieneRadio(p.uris)) return@runCatching false
                val g = guardado(app)
                g.contenido(p)
                if (g.hayPendiente || p.marca != ColaGuard.marca()) return@runCatching false
                val l = load(app)
                l != null && l.uris == p.uris && l.index == p.index && l.positionMs == p.positionMs
            }.getOrDefault(false)
            agendarReintento(app)
            listo(ok)
        }
    }

    /** true si hay un archivo de cola, se pueda leer o no. */
    fun hayArchivo(c: Context): Boolean = File(dir(c), PlaylistStore.CURRENT).exists()

    fun savePosition(c: Context, uris: List<String>, index: Int, positionMs: Long) {
        if (RadioReglas.contieneRadio(uris)) return
        val p = PedidoCola(uris.toList(), index, positionMs, ColaGuard.marca())
        enDisco(c.applicationContext, { it.posicion(p) })
    }

    private fun writePos(c: Context, uris: List<String>, index: Int, positionMs: Long) {
        val o = JSONObject().put("sig", signature(uris)).put("index", index).put("position", positionMs)
        AtomicFiles.write(File(dir(c), POS), o.toString(), conCopia = true)   // durable + .bak (AUD-02)
    }

    /** La lista en curso con la posición más reciente que corresponda a esa misma lista. */
    fun load(c: Context): PlaylistStore.Loaded? {
        val l = PlaylistStore.loadCola(c) ?: return null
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
