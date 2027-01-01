package mx.isma.winampbolsillo

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

/**
 * La cola vista desde Deck. No es otra cola: lee la del reproductor y cada acción pasa por las mismas protecciones que
 * la lista del modo clásico. Antes de actuar se comprueba que la lista mostrada siga siendo la que hay.
 */
class DeckCola(private val context: Context, private val host: Host) {

    interface Host {
        fun uris(): List<String>
        fun indiceActual(): Int
        fun reproducir(i: Int)
        fun menuDe(i: Int, ancla: View)
        fun anadir(ancla: View)
        fun guardarComoPlaylist()
        fun vaciar()
        /** La lista cambió entre que se mostró y se tocó. */
        fun cambio()
    }

    private var dialogo: AlertDialog? = null
    private var mostradas: List<String> = emptyList()
    private var marcas: List<String?> = emptyList()
    private var actual = -1
    private lateinit var lista: ListView
    private lateinit var resumen: TextView
    private val adaptador = Adaptador()

    private fun dp(v: Int) = (v * context.resources.displayMetrics.density).toInt()

    val abierta: Boolean get() = dialogo?.isShowing == true

    fun abrir() {
        if (abierta) return
        val raiz = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Bar.FONDO); setPadding(dp(8), dp(8), dp(8), dp(8)) }
        resumen = TextView(context).apply { textSize = 16f; setTextColor(K.CREMA); typeface = Typeface.DEFAULT_BOLD; setPadding(dp(8), dp(4), dp(8), dp(4)) }
        raiz.addView(resumen)
        val acciones = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        fun accion(icono: Int, etiqueta: String, alTocar: (View) -> Unit) =
            acciones.addView(BarButton(context, icono, etiqueta).apply { setOnClickListener(alTocar) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        accion(R.drawable.ic_k_books, "Añadir") { host.anadir(it) }
        accion(R.drawable.ic_k_deck, "Guardar") { host.guardarComoPlaylist() }
        accion(R.drawable.ic_k_x, "Vaciar") { host.vaciar() }
        accion(R.drawable.ic_k_chevron_left, "Volver") { cerrar() }
        raiz.addView(acciones)
        lista = ListView(context).apply {
            adapter = adaptador
            divider = ColorDrawable(Color.argb(40, 241, 239, 233)); dividerHeight = 1
            cacheColorHint = Color.TRANSPARENT
        }
        raiz.addView(lista, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val d = AlertDialog.Builder(context).setView(raiz).create()
        d.setOnDismissListener { if (dialogo === d) dialogo = null }
        dialogo = d
        refrescar()
        d.show()
        d.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, (context.resources.displayMetrics.heightPixels * 0.88f).toInt())
        if (actual >= 0) lista.setSelection((actual - 2).coerceAtLeast(0))
    }

    fun cerrar() { dialogo?.dismiss(); dialogo = null }

    /** Lo llama la pantalla principal cuando cambia la lista o la canción. */
    fun refrescar() {
        if (dialogo == null) return
        mostradas = host.uris()
        marcas = DeckModelo.repeticiones(mostradas)
        actual = host.indiceActual()
        resumen.text = if (mostradas.isEmpty()) "La cola está vacía" else "Cola · ${mostradas.size} canciones"
        adaptador.notifyDataSetChanged()
    }

    private fun vigente(i: Int): Boolean {
        if (SeleccionCola(mostradas, i).vigente(host.uris())) return true
        refrescar(); host.cambio()
        return false
    }

    private inner class Adaptador : BaseAdapter() {
        override fun getCount() = mostradas.size
        override fun getItem(position: Int) = mostradas[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val fila = convertView as? Fila ?: Fila()
            fila.enlazar(position)
            return fila
        }
    }

    private inner class Fila : LinearLayout(context) {
        private val nombre = TextView(context).apply { textSize = 15f; maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
        private val detalle = TextView(context).apply { textSize = 12f; setTextColor(Bar.ETIQUETA) }
        private val mas = BarButton(context, R.drawable.ic_k_dots, "")

        init {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), 0, dp(6)); minimumHeight = dp(56)
            val textos = LinearLayout(context).apply { orientation = VERTICAL }
            textos.addView(nombre); textos.addView(detalle)
            addView(textos, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(mas, LayoutParams(dp(48), dp(48)))
        }

        fun enlazar(i: Int) {
            val uri = mostradas.getOrNull(i) ?: return
            if (TrackInfo.peek(uri) == null) TrackInfo.load(context, uri) { refrescar() }
            val esActual = i == actual
            nombre.text = "${i + 1}. ${TrackInfo.label(context, uri)}"
            nombre.setTextColor(if (esActual) K.MOSTAZA else K.CREMA)
            nombre.typeface = if (esActual) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            val partes = listOfNotNull(
                if (esActual) "Sonando ahora" else null,
                marcas.getOrNull(i)?.let { "Repetida: $it" },
            )
            detalle.text = partes.joinToString(" · ")
            detalle.visibility = if (partes.isEmpty()) View.GONE else View.VISIBLE
            setBackgroundColor(if (esActual) Bar.FONDO_ALTO else Color.TRANSPARENT)
            mas.contentDescription = "Opciones de la canción ${i + 1}"
            mas.setOnClickListener { if (vigente(i)) host.menuDe(i, it) }
            setOnClickListener { if (vigente(i)) host.reproducir(i) }
        }
    }
}
