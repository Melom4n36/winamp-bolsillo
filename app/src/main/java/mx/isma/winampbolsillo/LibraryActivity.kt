package mx.isma.winampbolsillo

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ImageView
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Biblioteca (Etapa 3, pieza 2): tu música por canción, artista, álbum y carpeta, con búsqueda sin acentos.
 * No reproduce por su cuenta: devuelve a la pantalla principal qué canciones poner y cómo
 * (reproducir ya, reproducir después o sumar al final), y la pantalla usa el mismo camino de siempre.
 */
class LibraryActivity : ComponentActivity() {

    companion object {
        /** Las canciones elegidas no viajan en el Intent: va el nombre de un archivo temporal ([Traspaso], KOS-21). */
        const val EXTRA_TOKEN = "seleccion"
        const val EXTRA_START = "start"
        const val EXTRA_HOW = "how"
        const val PLAY = "play"
        const val NEXT = "next"
        const val APPEND = "append"
        /** Modo «elegir canciones» para una playlist: selección múltiple; no reproduce nada. Devuelve [EXTRA_TOKEN]. */
        const val EXTRA_PICK = "pick"
        const val EXTRA_PICK_PLAYLIST = "pick_playlist"
        const val PICK = "pick"
        /** Tope por selección: el resultado viaja por un Intent (límite de ~1 MB). */
        const val MAX_SELECCION = 3000

        private fun traspaso(c: android.content.Context) = Traspaso(java.io.File(c.cacheDir, "traspaso"))

        /** Lo que devolvió esta pantalla (una sola vez); null si no se pudo recuperar completo. */
        fun seleccion(c: android.content.Context, d: Intent): Traspaso.Seleccion? = d.getStringExtra(EXTRA_TOKEN)?.let { traspaso(c).tomar(it) }
    }

    private enum class Tab(val label: String) { SONGS("Canciones"), ARTISTS("Artistas"), ALBUMS("Álbumes"), FOLDERS("Carpetas") }

    /** Una fila: o una canción, o un grupo (artista, álbum o carpeta) que se abre. */
    private class Row(val song: Song?, val group: Group?)

    private var all: List<Song> = emptyList()
    private var tab = Tab.SONGS
    private var opened: Group? = null
    private var query = ""
    private var rows: List<Row> = emptyList()

    // Modo «elegir canciones»: lo elegido se conserva (en orden de elección) al cambiar de pestaña, buscar o abrir grupos.
    private var pick = false
    private val elegidas = LinkedHashSet<Long>()
    private var yaEnLista: Set<String> = emptySet()
    private lateinit var pickBar: LinearLayout
    private lateinit var pickCount: TextView
    private lateinit var pickAdd: android.widget.Button

    private lateinit var list: ListView
    private lateinit var search: EditText
    private lateinit var status: TextView
    private lateinit var header: LinearLayout
    private val tabViews = HashMap<Tab, TextView>()

    private val askPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) load() else showStatus(
            "Sin el permiso \"Música y audio\" no puedo ver tu biblioteca. Puedes darlo aquí abajo, " +
                "o seguir usando \"Canciones sueltas\" y \"Una carpeta completa\" como hasta ahora.", askAgain = true)
    }

    private fun dp(v: Int) = K.dp(this, v)

    /** Música nueva o borrada: Android avisa y la lista se actualiza sola (espera 1.5 s a que termine de indexar). */
    private val ui = Handler(Looper.getMainLooper())
    private val reload = Runnable { if (MusicLibrary.hasPermission(this)) load(quiet = true) }
    private val observer = object : ContentObserver(ui) {
        override fun onChange(selfChange: Boolean) { ui.removeCallbacks(reload); ui.postDelayed(reload, 1500) }
    }

    override fun onStart() {
        super.onStart()
        runCatching { contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer) }
    }

    override fun onStop() {
        super.onStop()
        runCatching { contentResolver.unregisterContentObserver(observer) }
        ui.removeCallbacks(reload)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = K.CREMA
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(K.CREMA) }
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            root.setPadding(dp(16) + b.left, dp(12) + b.top, dp(16) + b.right, b.bottom); ins
        }

        pick = intent.getBooleanExtra(EXTRA_PICK, false)
        root.addView(K.title(this, if (pick) "Elegir canciones" else "Biblioteca", 22f))
        if (pick) root.addView(K.hint(this, "Toca las canciones para marcarlas; puedes cambiar de pestaña y buscar sin perder lo marcado. Aún no se añade nada."))
        root.addView(K.stripes(this), LinearLayout.LayoutParams(-1, dp(6)).apply { topMargin = dp(8); bottomMargin = dp(10) })

        search = EditText(this).apply {
            hint = "Buscar canción, artista, álbum o carpeta"; textSize = 15f; isSingleLine = true
            setTextColor(K.TINTA); setHintTextColor(K.GRIS)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(K.PAPEL); setStroke(dp(1), Color.rgb(222, 218, 208)) }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { query = s?.toString().orEmpty(); refresh() }
            })
        }
        root.addView(search, LinearLayout.LayoutParams(-1, -2))

        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (t in Tab.values()) {
            val v = TextView(this).apply {
                text = t.label; textSize = 14f; gravity = Gravity.CENTER; setPadding(0, dp(10), 0, dp(10))
                setOnClickListener { tab = t; opened = null; refresh() }
            }
            tabViews[t] = v
            tabs.addView(v, LinearLayout.LayoutParams(0, -2, 1f))
        }
        root.addView(tabs, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })

        // Encabezado del grupo abierto: "‹ Volver · Nombre" con Reproducir todo / Sumar todo
        header = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        root.addView(header, LinearLayout.LayoutParams(-1, -2))

        status = K.hint(this, "").apply { setPadding(0, dp(12), 0, dp(12)) }
        root.addView(status)

        list = ListView(this).apply {
            divider = null; isFastScrollEnabled = true; clipToPadding = false
            adapter = rowsAdapter
            setOnItemClickListener { _, _, i, _ -> onRow(i) }
            setOnItemLongClickListener { _, v, i, _ -> if (!pick) rows.getOrNull(i)?.song?.let { songMenu(v, i) }; true }
        }
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))

        if (pick) {
            pickBar = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, dp(8)) }
            pickCount = K.hint(this, "").apply { setPadding(0, 0, 0, dp(6)) }
            pickBar.addView(pickCount)
            val fila = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            fila.addView(K.button(this, "Cancelar", primary = false) { cancelarElegir() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(8) })
            pickAdd = K.button(this, "Añadir") { enviarElegidas() }
            fila.addView(pickAdd, LinearLayout.LayoutParams(0, -2, 1.4f))
            pickBar.addView(K.button(this, "☑ Marcar todas las que se ven", primary = false) { marcarVisibles() }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
            pickBar.addView(fila)
            root.addView(pickBar, LinearLayout.LayoutParams(-1, -2))
            actualizarPick()
            intent.getStringExtra(EXTRA_PICK_PLAYLIST)?.let { n -> Thread { val u = PlaylistStore.load(this, n)?.uris.orEmpty().toHashSet(); runOnUiThread { yaEnLista = u; rowsAdapter.notifyDataSetChanged() } }.start() }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (opened != null) { opened = null; refresh() } else if (pick) cancelarElegir() else finish() }
        })

        if (MusicLibrary.hasPermission(this)) load() else askPermission.launch(MusicLibrary.permission)
    }

    private fun load(quiet: Boolean = false) {
        if (!quiet) showStatus("Leyendo tu música…")
        Thread {
            val songs = MusicLibrary.load(this)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                all = songs
                // Si había un artista, álbum o carpeta abierto, se vuelve a abrir con sus canciones nuevas.
                opened = opened?.let { o -> regroup().firstOrNull { it.key == o.key } }
                if (quiet) Covers.clear()
                val keep = list.firstVisiblePosition
                if (songs.isEmpty()) showStatus(
                    "Android no tiene canciones indexadas. Si tu música está en una carpeta que Android no revisa, " +
                        "usa \"Una carpeta completa\" en el botón + de la lista.")
                refresh()
                if (quiet) list.setSelection(keep)
            }
        }.start()
    }

    private fun showStatus(text: String, askAgain: Boolean = false) {
        status.text = text
        status.visibility = View.VISIBLE
        if (askAgain) status.setOnClickListener { askPermission.launch(MusicLibrary.permission) }
        else status.setOnClickListener(null)
    }

    private fun refresh() {
        val diagT0 = System.nanoTime()
        for ((t, v) in tabViews) {
            val on = t == tab
            v.setTextColor(if (on) Color.WHITE else K.MARINO)
            v.typeface = if (on) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            v.background = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(if (on) K.MARINO else Color.TRANSPARENT) }
        }
        val g = opened
        rows = when {
            g != null -> filtered(g.songs).map { Row(it, null) }
            query.isNotBlank() && tab == Tab.SONGS -> LibraryIndex.search(all, query).map { Row(it, null) }
            else -> {
                val groups = when (tab) {
                    Tab.SONGS -> null
                    Tab.ARTISTS -> LibraryIndex.artists(all)
                    Tab.ALBUMS -> LibraryIndex.albums(all)
                    Tab.FOLDERS -> LibraryIndex.folders(all)
                }
                groups?.filter { query.isBlank() || matchesGroup(it) }?.map { Row(null, it) }
                    ?: LibraryIndex.songs(all).map { Row(it, null) }
            }
        }
        drawHeader()
        if (all.isNotEmpty()) {
            status.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
            if (rows.isEmpty()) status.text = "Nada coincide con \"$query\"."
        }
        rowsAdapter.notifyDataSetChanged()
        list.setSelection(0)
        if (Diagnostics.on) Diagnostics.libraryRefresh(query.isNotBlank(), rows.size, (System.nanoTime() - diagT0) / 1e6f)
    }

    private fun regroup(): List<Group> = when (tab) {
        Tab.ARTISTS -> LibraryIndex.artists(all)
        Tab.ALBUMS -> LibraryIndex.albums(all)
        Tab.FOLDERS -> LibraryIndex.folders(all)
        Tab.SONGS -> emptyList()
    }

    private fun filtered(songs: List<Song>): List<Song> =
        if (query.isBlank()) songs else LibraryIndex.search(songs, query).toSet().let { hit -> songs.filter { it in hit } }

    private fun matchesGroup(g: Group): Boolean {
        val words = LibraryIndex.norm(query).split(' ').filter { it.isNotEmpty() }
        val hay = LibraryIndex.norm(g.name + " " + g.key)
        return words.all { it in hay } || LibraryIndex.search(g.songs, query).isNotEmpty()
    }

    private fun drawHeader() {
        header.removeAllViews()
        val g = opened ?: run { header.visibility = View.GONE; return }
        header.visibility = View.VISIBLE
        val back = TextView(this).apply {
            text = "‹ ${tab.label}"; textSize = 14f; setTextColor(K.TERRACOTA); setPadding(0, dp(10), 0, dp(2))
            setOnClickListener { opened = null; refresh() }
        }
        header.addView(back)
        header.addView(K.title(this, g.name, 18f))
        header.addView(K.hint(this, groupSubtitle(g)))
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        if (pick) {
            val todas = filtered(g.songs)
            val marcadas = todas.isNotEmpty() && todas.all { it.id in elegidas }
            buttons.addView(K.button(this, if (marcadas) "Quitar las ${todas.size} marcadas" else "☑ Marcar las ${todas.size}", primary = false) { alternar(todas, !marcadas) },
                LinearLayout.LayoutParams(-1, -2))
        } else {
            buttons.addView(K.button(this, "▶ Reproducir todo") { send(PLAY, filtered(g.songs), 0) },
                LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(8) })
            buttons.addView(K.button(this, "+ Sumar a la lista", primary = false) { send(APPEND, filtered(g.songs), 0) },
                LinearLayout.LayoutParams(0, -2, 1f))
        }
        header.addView(buttons, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8); bottomMargin = dp(6) })
    }

    private fun groupSubtitle(g: Group): String {
        val n = g.songs.size
        val songs = "$n canci${if (n == 1) "ón" else "ones"}"
        return when (tab) {
            Tab.ARTISTS -> "$songs · ${g.albums} álbum${if (g.albums == 1) "" else "es"}"
            Tab.ALBUMS -> "${g.songs.first().artist} · $songs"
            Tab.FOLDERS -> "${g.key.ifEmpty { "/" }} · $songs"
            Tab.SONGS -> songs
        }
    }

    private fun onRow(i: Int) {
        val r = rows.getOrNull(i) ?: return
        r.group?.let { opened = it; search.setText(""); refresh(); return }
        if (pick) { r.song?.let { alternar(listOf(it), it.id !in elegidas) }; return }
        // Tocar una canción: suena esa y las de su lista siguen después (como en el Winamp de escritorio).
        val songs = rows.mapNotNull { it.song }
        send(PLAY, songs, songs.indexOf(r.song).coerceAtLeast(0))
    }

    // ---------------- modo «elegir canciones»

    private fun alternar(songs: List<Song>, marcar: Boolean) {
        if (marcar) {
            for (s in songs) {
                if (s.id in elegidas) continue
                if (elegidas.size >= MAX_SELECCION) { android.widget.Toast.makeText(this, "Máximo $MAX_SELECCION canciones por vez; añade estas y luego elige más.", android.widget.Toast.LENGTH_LONG).show(); break }
                elegidas.add(s.id)
            }
        } else songs.forEach { elegidas.remove(it.id) }
        actualizarPick()
        if (opened != null) drawHeader()
        rowsAdapter.notifyDataSetChanged()
    }

    private fun marcarVisibles() { alternar(rows.mapNotNull { it.song }, true) }

    private fun actualizarPick() {
        val n = elegidas.size
        pickCount.text = if (n == 0) getString(R.string.pl_nada_marcado)
            else resources.getQuantityString(R.plurals.pl_n_marcadas, n, n)
        pickAdd.text = if (n == 0) getString(R.string.pl_anadir) else getString(R.string.pl_anadir_n, n)
        pickAdd.isEnabled = n > 0; pickAdd.alpha = if (n > 0) 1f else 0.4f
    }

    private fun enviarElegidas() {
        if (elegidas.isEmpty()) return
        val porId = all.associateBy { it.id }
        val uris = elegidas.mapNotNull { porId[it] }.map { MusicLibrary.uriOf(it).toString() }
        if (uris.isEmpty()) { finish(); return }
        entregar(PICK, uris)
    }

    private fun cancelarElegir() {
        if (elegidas.isEmpty()) { finish(); return }
        android.app.AlertDialog.Builder(this).setMessage("¿Descartar las ${elegidas.size} canciones marcadas? No se añadirá nada.")
            .setPositiveButton("Descartar") { _, _ -> finish() }.setNegativeButton("Seguir eligiendo", null).show()
    }

    private fun songMenu(anchor: View, i: Int) {
        val s = rows[i].song ?: return
        val m = PopupMenu(this, anchor)
        m.menu.add(0, 1, 0, "▶ Reproducir ahora")
        m.menu.add(0, 2, 1, "⤵ Reproducir después de la actual")
        m.menu.add(0, 3, 2, "+ Sumar al final de la lista")
        m.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> send(PLAY, listOf(s), 0)
                2 -> send(NEXT, listOf(s), 0)
                3 -> send(APPEND, listOf(s), 0)
            }
            true
        }
        m.show()
    }

    private fun send(how: String, songs: List<Song>, start: Int) {
        if (songs.isEmpty()) return
        entregar(how, songs.map { MusicLibrary.uriOf(it).toString() }, songs.map { it.title }, start)
    }

    private fun entregar(how: String, uris: List<String>, nombres: List<String> = emptyList(), start: Int = 0) {
        val token = try { traspaso(this).guardar(uris, nombres) } catch (e: TraspasoException) {
            android.widget.Toast.makeText(this, "${e.message}. No cambié nada.", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        setResult(RESULT_OK, Intent().putExtra(EXTRA_HOW, how).putExtra(EXTRA_START, start).putExtra(EXTRA_TOKEN, token))
        finish()
    }

    private fun time(ms: Long): String { val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60) }

    private val rowsAdapter = object : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(i: Int) = rows[i]
        override fun getItemId(i: Int) = i.toLong()

        override fun getView(i: Int, convert: View?, parent: ViewGroup?): View {
            val v = (convert as? LinearLayout) ?: LinearLayout(this@LibraryActivity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(8), dp(4), dp(8))
                addView(ImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true
                    outlineProvider = object : android.view.ViewOutlineProvider() {
                        override fun getOutline(view: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, view.width, view.height, dp(6).toFloat())
                    }
                }, LinearLayout.LayoutParams(dp(44), dp(44)).apply { rightMargin = dp(12) })
                val texts = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                texts.addView(TextView(context).apply { textSize = 15f; setTextColor(K.TINTA); isSingleLine = true; ellipsize = android.text.TextUtils.TruncateAt.END })
                texts.addView(TextView(context).apply { textSize = 12f; setTextColor(K.GRIS); isSingleLine = true; ellipsize = android.text.TextUtils.TruncateAt.END })
                addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
                addView(TextView(context).apply { textSize = 12f; setTextColor(K.GRIS); setPadding(dp(8), 0, 0, 0) })
            }
            val cover = v.getChildAt(0) as ImageView
            val texts = v.getChildAt(1) as LinearLayout
            val main = texts.getChildAt(0) as TextView
            val sub = texts.getChildAt(1) as TextView
            val right = v.getChildAt(2) as TextView
            val r = rows[i]
            val s = r.song
            v.setBackgroundColor(Color.TRANSPARENT)
            if (s != null) {
                main.text = s.title
                val base = if (opened != null && tab == Tab.ALBUMS) s.artist else "${s.artist} · ${s.album}"
                val repetida = pick && MusicLibrary.uriOf(s).toString() in yaEnLista
                sub.text = if (repetida) getString(R.string.pl_ya_esta, base) else base
                val marcada = pick && s.id in elegidas
                right.text = if (marcada) getString(R.string.pl_marcada_tiempo, time(s.durationMs)) else time(s.durationMs)
                if (marcada) v.setBackgroundColor(Color.argb(46, 62, 158, 154))
            } else {
                val g = r.group!!
                main.text = g.name
                sub.text = groupSubtitle(g)
                right.text = "›"
            }
            bindCover(cover, s ?: r.group?.takeIf { tab != Tab.FOLDERS }?.songs?.firstOrNull())
            return v
        }

        private fun bindCover(iv: ImageView, s: Song?) {
            iv.tag = s?.albumId
            iv.setImageDrawable(null)
            iv.background = GradientDrawable().apply { cornerRadius = dp(6).toFloat(); setColor(Color.rgb(228, 224, 214)) }
            if (s == null) return
            val px = dp(44)
            Covers.load(this@LibraryActivity, s, px * 2) { b -> if (iv.tag == s.albumId && b != null) iv.setImageBitmap(b) }
        }
    }
}
