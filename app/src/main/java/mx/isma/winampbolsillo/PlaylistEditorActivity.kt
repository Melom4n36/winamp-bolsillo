package mx.isma.winampbolsillo

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.util.concurrent.Executors

/**
 * Editor de UNA playlist guardada. Trabaja solo con el archivo de la playlist: no lee ni cambia la cola que suena.
 * Cada cambio se guarda enseguida (atómico, con copia); «Deshacer» deshace también en disco.
 * Elegir cuándo sonar es explícito: ▶ Reproducir (reemplaza la cola) o ⤵ Añadir a la cola (la conserva).
 */
class PlaylistEditorActivity : ComponentActivity() {

    companion object {
        private const val CAMBIO_AFUERA = "La playlist cambió fuera de esta pantalla. No guardé ese cambio; repítelo sobre la versión actual."
        /** Un solo hilo para todos los guardados: se escriben en el orden en que se hicieron, aunque se cambie de pantalla. */
        private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "playlist-guardar").apply { isDaemon = true } }
    }

    private lateinit var nombre: String
    private var editor = PlaylistEditor(emptyList())
    private var cargada = false
    private val coord = CoordinadorGuardado()
    private val ui = Handler(Looper.getMainLooper())

    private lateinit var list: ListView
    private lateinit var subtitulo: TextView
    private lateinit var vacio: TextView
    private lateinit var btnDeshacer: TextView
    private lateinit var btnRehacer: TextView

    private fun dp(v: Int) = K.dp(this, v)
    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    /** Canciones elegidas que llegaron antes de que la playlist terminara de cargar (p. ej. pantalla recreada): se aplican al cargar. */
    private var pendientesTrasCarga: List<String>? = null

    private val elegir = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val d = r.data
        if (r.resultCode != RESULT_OK || d == null) return@registerForActivityResult
        val uris = LibraryActivity.seleccion(this, d)?.uris
        if (uris == null) android.widget.Toast.makeText(this, "No pude recuperar la selección; vuelve a elegirla. La playlist no cambió.", android.widget.Toast.LENGTH_LONG).show()
        else if (uris.isNotEmpty()) { if (cargada) alElegir(uris) else pendientesTrasCarga = uris }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        nombre = intent.getStringExtra(PlaylistsActivity.EXTRA_PLAYLIST) ?: run { finish(); return }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = K.CREMA
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(K.CREMA) }
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            root.setPadding(dp(16) + b.left, dp(12) + b.top, dp(16) + b.right, b.bottom); ins
        }

        root.addView(TextView(this).apply { setText(R.string.pl_volver); textSize = 14f; setTextColor(K.TERRACOTA); setPadding(0, 0, 0, dp(4)); setOnClickListener { finish() } })
        root.addView(K.title(this, nombre, 22f))
        subtitulo = K.hint(this, getString(R.string.pl_leyendo)).apply { setOnClickListener { if (avance != null) Completado.cancelar() } }
        root.addView(subtitulo)
        root.addView(K.stripes(this), LinearLayout.LayoutParams(-1, dp(6)).apply { topMargin = dp(8); bottomMargin = dp(10) })

        val reproducir = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        reproducir.addView(K.button(this, "▶ Reproducir") { devolver(LibraryActivity.PLAY, 0, -1) }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(8) })
        reproducir.addView(K.button(this, "⤵ A la cola", primary = false) { devolver(LibraryActivity.APPEND, 0, -1) }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(reproducir)
        root.addView(K.hint(this, "▶ reemplaza la cola actual. «A la cola» la conserva y suma esta playlist al final.").apply { setPadding(0, dp(4), 0, dp(6)) })

        val edicion = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        edicion.addView(K.button(this, "+ Añadir canciones") { elegirCanciones() }, LinearLayout.LayoutParams(0, -2, 1f))
        btnDeshacer = textoBoton("↶ Deshacer") { if (editable() && editor.deshacer()) cambioHecho("Cambio deshecho") }
        btnRehacer = textoBoton("↷ Rehacer") { if (editable() && editor.rehacer()) cambioHecho("Cambio rehecho") }
        edicion.addView(btnDeshacer); edicion.addView(btnRehacer)
        root.addView(edicion, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })

        vacio = K.hint(this, "").apply { setPadding(0, dp(16), 0, dp(8)) }
        root.addView(vacio)
        list = ListView(this).apply {
            divider = null; clipToPadding = false; isFastScrollEnabled = true; adapter = filas
            setOnItemClickListener { _, v, i, _ -> menuFila(v, i) }
        }
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        refrescar()
        cargarDeDisco()
    }

    private fun textoBoton(t: String, f: () -> Unit) = TextView(this).apply {
        text = t; textSize = 13f; setTextColor(K.MARINO); setPadding(dp(10), dp(12), dp(10), dp(12)); setOnClickListener { f() }
    }

    override fun onTrimMemory(level: Int) { super.onTrimMemory(level); if (level >= TRIM_MEMORY_RUNNING_LOW) PlaylistCovers.vaciar() }

    /** Lo que se leyó o guardó por última vez. Solo se usa desde el hilo de [io]. */
    private var enDisco: List<String> = emptyList()
    /** Datos de reconocimiento vistos en esta sesión. Solo se usa desde el hilo de [io]. */
    private val memoria = MemoriaReconocimiento()
    private var avance: Completado.Avance? = null
    private val verAvance: (Completado.Avance?) -> Unit = { avance = it; titular() }

    override fun onResume() { super.onResume(); Completado.observador = verAvance }
    override fun onPause() {
        if (Completado.observador === verAvance) Completado.observador = null
        avance = null; titular()
        super.onPause()
    }

    /** Se puede editar cuando la playlist ya cargó y no se está recuperando de un fallo de guardado. */
    private fun editable() = cargada && coord.editable()

    // ------------------------------------------------------------------ disco

    /** [recuperacion] = relectura tras un fallo de guardado (fija una nueva línea base); si no, es la carga al abrir. */
    private fun cargarDeDisco(recuperacion: Boolean = false) {
        io.execute {
            val l = runCatching { PlaylistStore.load(this, nombre) }.getOrNull()
            if (l != null) { enDisco = l.uris; memoria.aprender(l.pistas) }
            ui.post {
                if (isDestroyed) return@post
                if (l == null) {
                    if (recuperacion) { coord.recuperacionFallo(); aviso("No pude releer la playlist; ciérrala y vuelve a abrirla"); refrescar() }
                    else { aviso("No pude abrir esa playlist"); finish() }
                    return@post
                }
                editor = PlaylistEditor(l.uris, l.pistas); cargada = true
                if (recuperacion) coord.recuperado() else coord.reiniciar()
                refrescar()
                pendientesTrasCarga?.let { pendientesTrasCarga = null; alElegir(it) }
            }
        }
    }

    /**
     * Aplica un cambio ya hecho en memoria y lo guarda en segundo plano. El texto de éxito solo se muestra cuando la
     * escritura de ESE cambio termina bien (y sigue siendo el más reciente). Si falla, se avisa de la causa y se
     * recupera releyendo el disco: el cambio NO se presenta como guardado.
     */
    private fun cambioHecho(exito: String? = null) {
        refrescar()
        val gen = coord.editar()
        val foto = editor.pistas
        io.execute {
            val res = runCatching { PlaylistStore.saveSiNoCambio(this, nombre, enDisco, foto, memoria) }
            val ok = res.getOrNull() == true
            if (ok) {
                enDisco = foto.map { it.uri }
                // Ya quedó guardada. Los datos que falten se anotan después, en otro hilo.
                if (foto.any { Reconocimiento.incompleta(it) }) runCatching { PlaylistStore.archivo(this, nombre)?.let { Completado.pedir(this, it) } }
            }
            val causa = when {
                res.isFailure -> res.exceptionOrNull()?.message ?: "error al escribir en el almacenamiento"
                res.getOrNull() == null -> PlaylistStore.RESTAURANDO
                res.getOrNull() == false -> CAMBIO_AFUERA
                else -> null
            }
            ui.post {
                if (isDestroyed) return@post      // la escritura, si salió bien, ya quedó en disco
                if (ok) {
                    if (coord.guardadoOk(gen) && exito != null) aviso(exito)
                } else {
                    aviso(if (causa == PlaylistStore.RESTAURANDO || causa == CAMBIO_AFUERA) causa!! else "No se pudo guardar el cambio: $causa")
                    if (coord.guardadoFallo()) { refrescar(); cargarDeDisco(recuperacion = true) }
                }
            }
        }
    }

    // ------------------------------------------------------------------ añadir

    private fun elegirCanciones() {
        if (!editable()) { if (coord.recuperando) aviso("Espera: estoy recuperando la playlist"); return }
        elegir.launch(Intent(this, LibraryActivity::class.java)
            .putExtra(LibraryActivity.EXTRA_PICK, true).putExtra(LibraryActivity.EXTRA_PICK_PLAYLIST, nombre))
    }

    private fun alElegir(uris: List<String>) {
        val ya = editor.yaEstan(uris)
        if (ya == 0) return aplicarAnadir(uris, Repetidas.CONSERVAR)
        val total = uris.toSet().size
        AlertDialog.Builder(this).setTitle("Canciones repetidas")
            .setMessage(if (ya == 1) "1 de las $total canciones ya está en esta playlist. ¿La quieres repetida?" else "$ya de las $total canciones ya están en esta playlist. ¿Las quieres repetidas?")
            .setPositiveButton("Añadir de todos modos") { _, _ -> aplicarAnadir(uris, Repetidas.CONSERVAR) }
            .setNegativeButton("Omitir las repetidas") { _, _ -> aplicarAnadir(uris, Repetidas.OMITIR) }
            .setNeutralButton("Cancelar", null)
            .show()
    }

    private fun aplicarAnadir(uris: List<String>, rep: Repetidas) {
        if (!editable()) return aviso("Espera: estoy recuperando la playlist")
        val r = try { editor.anadir(uris, rep) } catch (x: BackupException) { return aviso(x.message ?: "No se pudo añadir") }
        if (r.anadidas == 0) return aviso("No se añadió nada: todas estaban ya en la playlist")
        cambioHecho(buildString {
            append(if (r.anadidas == 1) "1 canción añadida" else "${r.anadidas} canciones añadidas")
            if (r.omitidas > 0) append(" (${r.omitidas} omitidas por repetidas)")
        })
        list.post { list.setSelection(editor.size - 1) }
    }

    // ------------------------------------------------------------------ reproducir (siempre explícito)

    /**
     * Reproducir es explícito. El chequeo se hace DESPUÉS de los guardados en vuelo (misma cola de un hilo): así, si
     * todos terminaron bien, se reproduce directo; si el último cambio no se guardó, NO se reproduce en silencio una
     * versión distinta de la que la persona ve: se avisa y se pide una decisión explícita. La pantalla principal lee
     * siempre la playlist del disco, así que lo que suena es exactamente lo que quedó guardado.
     */
    private fun devolver(how: String, start: Int, only: Int) {
        if (!cargada) return
        if (editor.size == 0) return aviso("La playlist está vacía: añade canciones primero")
        io.execute {
            ui.post {
                if (isDestroyed) return@post
                if (coord.sincronizada()) lanzarReproduccion(how, start, only)
                else confirmarReproducirSinGuardar(how, start, only)
            }
        }
    }

    private fun lanzarReproduccion(how: String, start: Int, only: Int) {
        setResult(RESULT_OK, Intent().putExtra(PlaylistsActivity.EXTRA_PLAYLIST, nombre).putExtra(LibraryActivity.EXTRA_HOW, how)
            .putExtra(LibraryActivity.EXTRA_START, start).putExtra(PlaylistsActivity.EXTRA_ONLY, only))
        finish()
    }

    private fun confirmarReproducirSinGuardar(how: String, start: Int, only: Int) {
        AlertDialog.Builder(this)
            .setTitle("Un cambio no se guardó")
            .setMessage("No pude guardar tu último cambio, así que reproduciría la versión que SÍ quedó guardada (sin ese cambio). ¿Continuar?")
            .setPositiveButton("Reproducir la guardada") { _, _ -> lanzarReproduccion(how, start, only) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // ------------------------------------------------------------------ quitar y reordenar

    private fun menuFila(anchor: View, i: Int) {
        if (i !in 0 until editor.size) return
        val m = PopupMenu(this, anchor)
        m.menu.add(0, 1, 0, "▶ Reproducir desde aquí (reemplaza la cola)")
        m.menu.add(0, 2, 1, "⤵ Sonará después de la actual")
        m.menu.add(0, 3, 2, "+ Añadir solo esta al final de la cola")
        if (i > 0) m.menu.add(0, 4, 3, "⇈ Mover al inicio")
        if (i < editor.size - 1) m.menu.add(0, 5, 4, "⇊ Mover al final")
        m.menu.add(0, 6, 5, "Mover a la posición…")
        m.menu.add(0, 7, 6, "✕ Quitar de la playlist")
        m.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> devolver(LibraryActivity.PLAY, i, -1)
                2 -> devolver(LibraryActivity.NEXT, 0, i)
                3 -> devolver(LibraryActivity.APPEND, 0, i)
                4 -> mover(i, 0)
                5 -> mover(i, editor.size - 1)
                6 -> preguntarPosicion(i)
                7 -> quitar(i)
            }
            true
        }
        m.show()
    }

    private fun mover(desde: Int, hasta: Int) { if (editable() && editor.mover(desde, hasta)) cambioHecho() }

    private fun quitar(i: Int) { if (editable() && editor.quitar(setOf(i)) > 0) cambioHecho("Canción quitada (puedes deshacer)") }

    private fun preguntarPosicion(i: Int) {
        val input = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER; hint = "1 a ${editor.size}"; setSingleLine() }
        AlertDialog.Builder(this).setTitle("Mover a la posición").setView(input)
            .setPositiveButton("Mover") { _, _ ->
                val n = input.text.toString().toIntOrNull()
                if (n == null || n !in 1..editor.size) aviso("Escribe un número del 1 al ${editor.size}") else mover(i, n - 1)
            }
            .setNegativeButton("Cancelar", null).show()
    }

    // ------------------------------------------------------------------ pantalla

    private fun titular() {
        val base = when {
            coord.recuperando -> "Recuperando la playlist…"
            !cargada -> getString(R.string.pl_leyendo)
            editor.size == 0 -> getString(R.string.pl_vacia)
            else -> resources.getQuantityString(R.plurals.pl_n_canciones, editor.size, editor.size)
        }
        subtitulo.text = avance?.let { "$base · anotando datos ${it.hechas} de ${it.total} (toca para cancelar)" } ?: base
    }

    private fun refrescar() {
        titular()
        vacio.text = getString(R.string.pl_editor_vacio)
        vacio.visibility = if (cargada && !coord.recuperando && editor.size == 0) View.VISIBLE else View.GONE
        btnDeshacer.alpha = if (editable() && editor.puedeDeshacer) 1f else 0.35f
        btnRehacer.alpha = if (editable() && editor.puedeRehacer) 1f else 0.35f
        filas.notifyDataSetChanged()
    }

    private var pendiente = false
    private fun refrescoSuave() {
        if (pendiente) return
        pendiente = true
        ui.postDelayed({ pendiente = false; if (!isDestroyed) filas.notifyDataSetChanged() }, 200)
    }

    private val filas = object : BaseAdapter() {
        override fun getCount() = editor.size
        override fun getItem(i: Int) = editor.uris[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, convert: View?, parent: ViewGroup?): View {
            val v = (convert as? LinearLayout) ?: LinearLayout(this@PlaylistEditorActivity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), dp(6), dp(4), dp(6))
                addView(TextView(context).apply { textSize = 12f; setTextColor(K.GRIS); gravity = Gravity.CENTER; minWidth = dp(30) })
                addView(ImageView(context), LinearLayout.LayoutParams(dp(44), dp(44)).apply { rightMargin = dp(10) })
                val t = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                t.addView(TextView(context).apply { textSize = 15f; setTextColor(K.TINTA); isSingleLine = true; ellipsize = android.text.TextUtils.TruncateAt.END })
                t.addView(TextView(context).apply { textSize = 12f; setTextColor(K.GRIS); isSingleLine = true; ellipsize = android.text.TextUtils.TruncateAt.END })
                addView(t, LinearLayout.LayoutParams(0, -2, 1f))
                addView(flecha("▲", "Subir"), LinearLayout.LayoutParams(dp(38), dp(44)))
                addView(flecha("▼", "Bajar"), LinearLayout.LayoutParams(dp(38), dp(44)))
            }
            val uri = editor.uris[i]
            (v.getChildAt(0) as TextView).text = getString(R.string.pl_posicion, i + 1)
            PlaylistCovers.enlazar(v.getChildAt(1) as ImageView, uri, dp(44) * 2)
            val t = v.getChildAt(2) as LinearLayout
            val info = TrackInfo.peek(uri)
            if (info == null) TrackInfo.load(this@PlaylistEditorActivity, uri) { refrescoSuave() }
            // Si el archivo no abre, se muestra lo que se recordaba de la canción en vez de su número interno.
            val dato = editor.pistas[i]
            val recordado = if (info != null && info.durationMs <= 0L) dato.titulo ?: dato.nombre?.substringBeforeLast('.') else null
            (t.getChildAt(0) as TextView).text = recordado ?: info?.title ?: TrackInfo.fileName(this@PlaylistEditorActivity, uri)
            val sub = t.getChildAt(1) as TextView
            sub.text = if (info == null) null else if (info.durationMs <= 0L) getString(R.string.pl_no_legible) else info.artist
            (v.getChildAt(3)).setOnClickListener { mover(i, i - 1) }
            (v.getChildAt(4)).setOnClickListener { mover(i, i + 1) }
            v.getChildAt(3).alpha = if (i > 0) 1f else 0.25f
            v.getChildAt(4).alpha = if (i < editor.size - 1) 1f else 0.25f
            return v
        }

        private fun flecha(t: String, desc: String) = TextView(this@PlaylistEditorActivity).apply {
            text = t; textSize = 16f; setTextColor(K.MARINO); gravity = Gravity.CENTER; contentDescription = desc
        }
    }
}
