package mx.isma.winampbolsillo

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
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
    private val header = TextView(context)
    private val tip = TextView(context)
    private val emptyText = TextView(context)
    private val list = ListView(context)
    private val footer = LinearLayout(context)
    private val totalText = TextView(context)
    private var selected = -1

    private val adapter = object : BaseAdapter() {
        override fun getCount() = host.count()
        override fun getItem(position: Int): Any = host.uriAt(position)
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = (convertView as? LinearLayout) ?: LinearLayout(context).apply {
                orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(9), dp(8), dp(9))
                addView(TextView(context).apply {
                    textSize = 14f; isSingleLine = true; ellipsize = TextUtils.TruncateAt.END
                }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
                addView(TextView(context).apply { textSize = 13f; setPadding(dp(8), 0, 0, 0) })
            }
            val uri = host.uriAt(position)
            val info = TrackInfo.peek(uri)
            if (info == null) TrackInfo.load(context, uri) { notifyDataSetChanged(); updateTotal() }
            val cur = position == host.currentIndex()
            val color = if (cur) colors.current else colors.normal
            row.setBackgroundColor(if (position == selected) colors.selectedBg else colors.normalBg)
            (row.getChildAt(0) as TextView).apply {
                text = "${position + 1}. ${TrackInfo.label(context, uri)}"
                setTextColor(color)
                typeface = if (cur) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
            (row.getChildAt(1) as TextView).apply {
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
        }
        addView(header, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        tip.apply {
            text = "Toca una canción para oírla. Mantenla presionada para subirla, bajarla, ponerla después de la actual o quitarla."
            textSize = 11f; gravity = Gravity.CENTER; alpha = 0.8f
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
        list.setOnItemClickListener { _, _, pos, _ -> selected = pos; host.play(pos); refresh() }
        list.setOnItemLongClickListener { _, v, pos, _ -> selected = pos; refresh(); host.onLongPress(pos, v); true }
        addView(list, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        footer.apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val add = btn("+ AGREGAR"); add.setOnClickListener { host.onAdd(it) }
        val rem = btn("− QUITAR"); rem.setOnClickListener { host.onRemove(it) }
        val lst = btn("☰ LISTAS"); lst.setOnClickListener { host.onLists(it) }
        footer.addView(add, LayoutParams(0, dp(36), 1f).apply { marginEnd = dp(4) })
        footer.addView(rem, LayoutParams(0, dp(36), 1f).apply { marginEnd = dp(4) })
        footer.addView(lst, LayoutParams(0, dp(36), 1f).apply { marginEnd = dp(4) })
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
        setBackgroundColor(colors.normalBg)
        list.setBackgroundColor(colors.normalBg)
        list.cacheColorHint = colors.normalBg
        header.setBackgroundColor(colors.selectedBg)
        header.setTextColor(colors.current)
        tip.setTextColor(colors.normal)
        emptyText.setTextColor(colors.normal)
        footer.setBackgroundColor(colors.normalBg)
        totalText.setTextColor(colors.normal)
        for (i in 0 until footer.childCount) (footer.getChildAt(i) as? Button)?.let { styleBtn(it) }
        refresh()
    }

    fun refresh() {
        if (selected >= host.count()) selected = -1
        val empty = host.count() == 0
        list.visibility = if (empty) GONE else VISIBLE
        emptyText.visibility = if (empty) VISIBLE else GONE
        adapter.notifyDataSetChanged()
        updateTotal()
    }

    fun scrollToCurrent() {
        val c = host.currentIndex()
        if (c >= 0) list.setSelection((c - 2).coerceAtLeast(0))
    }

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
        b.setTextColor(colors.current)
        val pc = colors
        b.background = GradientDrawable().apply {
            setColor(pc.selectedBg); setStroke(dp(1), pc.normal); cornerRadius = dp(2).toFloat()
        }
    }

    private fun fmt(ms: Long): String {
        val s = ms / 1000
        val h = s / 3600
        return if (h > 0) "%d:%02d:%02d".format(h, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
