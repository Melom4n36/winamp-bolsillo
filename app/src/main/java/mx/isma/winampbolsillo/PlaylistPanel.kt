package mx.isma.winampbolsillo

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

/**
 * Ventana de lista de reproducción (PL), con los colores del pledit.txt del skin:
 * texto normal, canción actual, fondo y fondo de selección.
 */
class PlaylistPanel(context: Context, private val host: Host) : LinearLayout(context) {

    interface Host {
        fun count(): Int
        fun uriAt(i: Int): String
        fun currentIndex(): Int
        fun play(i: Int)
        fun onLongPress(i: Int, anchor: View)
        fun onAdd(anchor: View)
        fun onRemove(anchor: View)
        fun onLists(anchor: View)
        fun onClose()
    }

    private var colors = Skin.PlColors(Color.GREEN, Color.WHITE, Color.BLACK, Color.rgb(0, 0, 198))
    private val coloresLegibles = HashMap<Pair<Int, Int>, Int>()
    private fun legible(texto: Int, fondo: Int) = coloresLegibles.getOrPut(texto to fondo) {
        ContrasteLista.legible(texto, fondo)
    }
    private val header = TextView(context)
    private val tip = TextView(context)
    private val emptyText = TextView(context)
    private val search = EditText(context)
    private var filter = ""
    /** Posiciones reales (en la cola) de las canciones que se ven con el filtro actual. */
    private var shown = IntArray(0)
    private val list = ListView(context)
    private val footer = LinearLayout(context)
    private val totalText = TextView(context)
    private var selected = -1

    private val adapter = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(position: Int): Any = host.uriAt(shown[position])
        override fun getItemId(position: Int) = shown[position].toLong()
        override fun getView(row0: Int, convertView: View?, parent: ViewGroup?): View {
            val position = shown.getOrElse(row0) { 0 }
            val row = (convertView as? LinearLayout) ?: LinearLayout(context).apply {
                orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(7), dp(8), dp(7))
                addView(ImageView(context), LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(9) })
                addView(TextView(context).apply {
                    textSize = 14f; isSingleLine = true; ellipsize = TextUtils.TruncateAt.END
                }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
                addView(TextView(context).apply { textSize = 13f; setPadding(dp(8), 0, 0, 0) })
            }
            val uri = host.uriAt(position)
            val info = TrackInfo.peek(uri)
            if (info == null) TrackInfo.load(context, uri) { notifyDataSetChanged(); updateTotal() }
            val cur = position == host.currentIndex()
            val fondo = if (position == selected) colors.selectedBg else colors.normalBg
            val color = legible(if (cur) colors.current else colors.normal, fondo)
            row.setBackgroundColor(fondo)
            // La portada se enlaza por URI: una fila reciclada nunca muestra la carátula de otra canción (ver PlaylistCovers).
            PlaylistCovers.enlazar(row.getChildAt(0) as ImageView, uri, dp(34) * 2)
            (row.getChildAt(1) as TextView).apply {
                val bad = FailedTracks.has(context, uri)
                text = (if (bad) "⚠ " else "") + "${position + 1}. ${TrackInfo.label(context, uri)}"
                alpha = 1f // el aviso ⚠ distingue el fallo sin sacrificar legibilidad
                setTextColor(color)
                typeface = if (cur) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
            (row.getChildAt(2) as TextView).apply {
                text = info?.durationMs?.takeIf { it > 0 }?.let { fmt(it) } ?: ""
                setTextColor(color)
            }
            return row
        }
    }

    init {
        orientation = VERTICAL
        header.apply {
            text = "LISTA DE REPRODUCCIÓN   ✕"
            textSize = 12f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener { host.onClose() }
            minHeight = dp(44)
            contentDescription = "Lista de reproducción. Toca para cerrarla"
        }
        addView(header, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        tip.apply {
            text = "Toca una canción para oírla. Mantenla presionada para subirla, bajarla, ponerla después de la actual o quitarla."
            textSize = 11f; gravity = Gravity.CENTER
            setPadding(dp(10), dp(4), dp(10), dp(6))
        }
        addView(tip, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        emptyText.apply {
            text = "La lista está vacía.\n\n" +
                "+ AGREGAR: elige canciones sueltas o una carpeta completa.\n\n" +
                "☰ LISTAS: abre una lista que hayas guardado, o guarda la actual con un nombre para volver a ella después.\n\n" +
                "Tocar el título de arriba cierra esta ventana y vuelve MilkDrop."
            textSize = 14f; gravity = Gravity.CENTER
            setPadding(dp(24), dp(16), dp(24), dp(16))
            visibility = GONE
        }
        addView(emptyText, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        list.adapter = adapter
        list.divider = null
        list.isFastScrollEnabled = true
        list.setOnItemClickListener { _, _, row, _ -> val pos = shown[row]; selected = pos; host.play(pos); refresh() }
        list.setOnItemLongClickListener { _, v, row, _ -> val pos = shown[row]; selected = pos; refresh(); host.onLongPress(pos, v); true }
        search.apply {
            hint = "🔍  Buscar en la lista"
            textSize = 14f; isSingleLine = true
            setPadding(dp(12), dp(8), dp(12), dp(8))
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(e: android.text.Editable?) { filter = norm(e?.toString() ?: ""); refresh() }
            })
            setOnEditorActionListener { v, _, _ -> hideKeyboard(v); true }
        }
        addView(search, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { setMargins(dp(8), 0, dp(8), dp(4)) })
        addView(list, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        footer.apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val add = btn("+ AGREGAR"); add.setOnClickListener { host.onAdd(it) }; add.contentDescription = "Agregar música"
        val rem = btn("− QUITAR"); rem.setOnClickListener { host.onRemove(it) }; rem.contentDescription = "Quitar canciones o vaciar la lista"
        val lst = btn("☰ LISTAS"); lst.setOnClickListener { host.onLists(it) }; lst.contentDescription = "Guardar o abrir playlists"
        footer.addView(add, LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(4) })
        footer.addView(rem, LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(4) })
        footer.addView(lst, LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(4) })
        footer.addView(totalText, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        totalText.textSize = 12f
        totalText.setPadding(dp(4), 0, dp(4), 0)
        addView(footer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        applyColors()
    }

    val selectedIndex get() = selected

    fun setSkin(s: Skin?) {
        colors = s?.pl ?: colors
        applyColors()
    }

    private fun applyColors() {
        coloresLegibles.clear()
        setBackgroundColor(colors.normalBg)
        list.setBackgroundColor(colors.normalBg)
        list.cacheColorHint = colors.normalBg
        header.setBackgroundColor(colors.selectedBg)
        header.setTextColor(legible(colors.current, colors.selectedBg))
        tip.setTextColor(legible(colors.normal, colors.normalBg))
        search.setTextColor(legible(colors.current, colors.selectedBg))
        search.setHintTextColor(legible(colors.normal, colors.selectedBg))
        val pc = colors // dentro de GradientDrawable.apply, "colors" sería la propiedad del dibujable
        search.background = GradientDrawable().apply {
            setColor(pc.selectedBg); setStroke(dp(1), legible(pc.normal, pc.selectedBg)); cornerRadius = dp(4).toFloat()
        }
        emptyText.setTextColor(legible(colors.normal, colors.normalBg))
        footer.setBackgroundColor(colors.normalBg)
        totalText.setTextColor(legible(colors.normal, colors.normalBg))
        for (i in 0 until footer.childCount) (footer.getChildAt(i) as? Button)?.let { styleBtn(it) }
        refresh()
    }

    fun refresh() {
        val n = host.count()
        if (selected >= n) selected = -1
        shown = if (filter.isEmpty()) IntArray(n) { it }
        else (0 until n).filter { i ->
            val uri = host.uriAt(i)
            norm(TrackInfo.label(context, uri)).contains(filter) || norm(Uri.decode(uri)).contains(filter)
        }.toIntArray()
        val empty = n == 0
        list.visibility = if (empty) GONE else VISIBLE
        search.visibility = if (empty) GONE else VISIBLE
        emptyText.visibility = if (empty) VISIBLE else GONE
        adapter.notifyDataSetChanged()
        updateTotal()
    }

    fun scrollToCurrent() {
        val c = shown.indexOf(host.currentIndex())
        if (c >= 0) list.setSelection((c - 2).coerceAtLeast(0))
    }

    /** Al cerrar la lista se limpia la búsqueda, para que al volver se vea completa. */
    fun clearSearch() {
        if (search.text.isNotEmpty()) search.setText("")
        hideKeyboard(search)
    }

    private fun hideKeyboard(v: View) {
        v.clearFocus()
        context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(v.windowToken, 0)
    }

    /** minúsculas y sin acentos: "Canción" encuentra "cancion" */
    private fun norm(s: String): String =
        java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    private fun updateTotal() {
        val n = host.count()
        var total = 0L
        var known = true
        for (i in 0 until n) {
            val d = TrackInfo.peek(host.uriAt(i))?.durationMs ?: 0L
            if (d <= 0) known = false
            total += d
        }
        totalText.text = if (n == 0) "vacía" else "$n · ${fmt(total)}${if (known) "" else "+"}"
    }

    private fun btn(label: String) = Button(context).apply {
        text = label; isAllCaps = false; textSize = 12f; setPadding(dp(2), 0, dp(2), 0)
        minHeight = 0; minimumHeight = 0; stateListAnimator = null
    }

    private fun styleBtn(b: Button) {
        b.setTextColor(legible(colors.current, colors.selectedBg))
        val pc = colors
        b.background = GradientDrawable().apply {
            setColor(pc.selectedBg); setStroke(dp(1), legible(pc.normal, pc.selectedBg)); cornerRadius = dp(2).toFloat()
        }
    }

    private fun fmt(ms: Long): String {
        val s = ms / 1000
        val h = s / 3600
        return if (h > 0) "%d:%02d:%02d".format(h, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
