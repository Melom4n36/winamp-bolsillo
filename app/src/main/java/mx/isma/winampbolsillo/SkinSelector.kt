package mx.isma.winampbolsillo

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.LruCache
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
import java.io.File
import java.io.InputStream
import java.util.concurrent.Executors
import java.util.zip.ZipInputStream

/**
 * Selector de skins con búsqueda, filtro incluidas/importadas y una miniatura de la ventana principal de cada una
 * (su propio main.bmp; no se genera ni se modifica ningún diseño).
 */
object SkinSelector {
    private val hilo = Executors.newSingleThreadExecutor()
    private val cache = object : LruCache<String, Bitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun mostrar(a: Activity, actual: String, aplicar: (File?) -> Unit, importar: () -> Unit) {
        val archivos = Skin.installed(a)
        val porNombre = archivos.associateBy { it.name }
        val incluidos = runCatching { a.assets.list("skins_bundled") }.getOrNull().orEmpty().toHashSet()
        val d = a.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        val prefs = a.getSharedPreferences("winamp", android.content.Context.MODE_PRIVATE)
        var favoritas: Set<String> = prefs.getStringSet(CatalogoSkins.CLAVE_FAVORITOS, null).orEmpty().toSet()
        var alCambiarFavoritas: () -> Unit = {}
        var consulta = ""
        var filtro = FiltroSkins.TODAS
        var filas = emptyList<EntradaSkin>()

        val adapter = object : BaseAdapter() {
            override fun getCount() = filas.size
            override fun getItem(i: Int) = filas[i]
            override fun getItemId(i: Int) = i.toLong()
            override fun getView(i: Int, convertView: View?, parent: ViewGroup?): View {
                val fila = (convertView as? LinearLayout) ?: LinearLayout(a).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = dp(56); setPadding(0, dp(6), 0, dp(6))
                    addView(ImageView(a), LinearLayout.LayoutParams(dp(95), dp(40)).apply { marginEnd = dp(12) })
                    val textos = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
                    textos.addView(TextView(a).apply { textSize = 15f; maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
                    textos.addView(TextView(a).apply { textSize = 12f })
                    addView(textos, LinearLayout.LayoutParams(0, -2, 1f))
                    // No toma el foco de la fila: tocar la fila sigue eligiendo el skin.
                    addView(TextView(a).apply { textSize = 24f; gravity = Gravity.CENTER; isFocusable = false; isClickable = true },
                        LinearLayout.LayoutParams(dp(48), dp(48)))
                }
                val e = filas[i]
                val textos = fila.getChildAt(1) as LinearLayout
                (textos.getChildAt(0) as TextView).apply {
                    text = e.titulo
                    typeface = if (e.actual) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                }
                (textos.getChildAt(1) as TextView).text =
                    (if (e.incluida) "Incluida" else "Importada") + if (e.actual) " · En uso" else ""
                (fila.getChildAt(2) as TextView).apply {
                    text = if (e.favorita) "★" else "☆"
                    contentDescription = (if (e.favorita) "Quitar de favoritas: " else "Añadir a favoritas: ") + e.titulo
                    setOnClickListener {
                        val clave = e.archivo.orEmpty()
                        favoritas = if (clave in favoritas) favoritas - clave else favoritas + clave
                        prefs.edit().putStringSet(CatalogoSkins.CLAVE_FAVORITOS, HashSet(favoritas)).apply()
                        alCambiarFavoritas()
                    }
                }
                miniatura(a, fila.getChildAt(0) as ImageView, e.archivo?.let { porNombre[it] })
                return fila
            }
        }

        val raiz = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(4), dp(20), 0) }
        val buscar = EditText(a).apply { hint = "Buscar skin"; isSingleLine = true }
        raiz.addView(buscar)
        val chips = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
        raiz.addView(chips)
        val vacio = TextView(a).apply { text = "Ningún skin coincide."; visibility = View.GONE; setPadding(0, dp(12), 0, dp(12)) }
        raiz.addView(vacio)
        val lista = ListView(a).apply { this.adapter = adapter; isFastScrollEnabled = true }
        raiz.addView(lista, LinearLayout.LayoutParams(-1,
            // En horizontal hay poco alto: la lista se encoge para que el buscador y los botones no queden fuera.
            (a.resources.displayMetrics.heightPixels - dp(300)).coerceIn(dp(112), maxOf(dp(112), a.resources.displayMetrics.heightPixels / 2))))

        val botones = ArrayList<Button>()
        fun refrescar() {
            filas = CatalogoSkins.lista(archivos.map { it.name }, incluidos, actual, consulta, filtro, favoritas)
            vacio.visibility = if (filas.isEmpty()) View.VISIBLE else View.GONE
            botones.forEachIndexed { i, b ->
                val puesto = FiltroSkins.entries[i] == filtro
                b.isSelected = puesto
                b.typeface = if (puesto) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                b.alpha = if (puesto) 1f else 0.6f
            }
            adapter.notifyDataSetChanged()
        }
        alCambiarFavoritas = { refrescar() }
        for (f in FiltroSkins.entries) {
            val b = Button(a).apply { text = f.etiqueta; isAllCaps = false; setOnClickListener { filtro = f; refrescar(); lista.setSelection(0) } }
            botones.add(b)
            chips.addView(b, LinearLayout.LayoutParams(0, dp(48), 1f))
        }
        buscar.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, x: Int, y: Int, z: Int) {}
            override fun onTextChanged(s: CharSequence?, x: Int, y: Int, z: Int) {}
            override fun afterTextChanged(s: Editable?) { consulta = s?.toString().orEmpty(); refrescar() }
        })

        val dialogo = AlertDialog.Builder(a)
            .setTitle("Skins (${archivos.size + 1})")
            .setView(raiz)
            .setNeutralButton("Importar (.wsz)…") { _, _ -> importar() }
            .setNegativeButton("Cerrar", null)
            .create()
        lista.setOnItemClickListener { _, _, i, _ ->
            val e = filas.getOrNull(i) ?: return@setOnItemClickListener
            dialogo.dismiss()
            aplicar(e.archivo?.let { porNombre[it] })
        }
        refrescar()
        dialogo.show()
        filas.indexOfFirst { it.actual }.takeIf { it > 0 }?.let { lista.setSelection(it) }
    }

    /** Carga en segundo plano; la etiqueta de la vista evita que una fila reciclada muestre otro skin. */
    private fun miniatura(a: Activity, vista: ImageView, f: File?) {
        val clave = if (f == null) "base" else "${f.path}|${f.lastModified()}|${f.length()}"
        vista.tag = clave
        vista.scaleType = ImageView.ScaleType.FIT_CENTER
        vista.contentDescription = null
        cache.get(clave)?.let { vista.setImageBitmap(it); return }
        vista.setImageDrawable(null)
        val app = a.applicationContext
        hilo.execute {
            if (vista.tag != clave) return@execute          // ya pasó de largo al desplazarse
            val b = runCatching { (f?.inputStream() ?: app.assets.open("skins/base.wsz")).use(::ventana) }.getOrNull() ?: return@execute
            cache.put(clave, b)
            vista.post { if (vista.tag == clave) vista.setImageBitmap(b) }
        }
    }

    private fun ventana(entrada: InputStream): Bitmap? = ZipInputStream(entrada.buffered()).use { zip ->
        var cuenta = 0
        while (true) {
            val e = zip.nextEntry ?: break
            if (LimitesZip.demasiadasEntradas(++cuenta)) break
            val ruta = e.name.replace('\\', '/').lowercase()
            val nombre = ruta.substringAfterLast('/')
            if (e.isDirectory || "kosmofonic-hd/" in ruta || (nombre != "main.bmp" && nombre != "main.png")) continue
            val bytes = LimitesZip.leerEntrada(zip) ?: break
            val medidas = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, medidas)
            if (medidas.outWidth !in 1..2200 || medidas.outHeight !in 1..928) break
            return@use BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }
        null
    }
}
