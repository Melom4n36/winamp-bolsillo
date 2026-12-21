package mx.isma.winampbolsillo

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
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

/**
 * Mis playlists: crear, abrir para editar, renombrar y borrar, SIN tocar la cola que está sonando.
 * Reproducir es una decisión explícita: «Reproducir» reemplaza la cola; «Añadir a la cola» la conserva y suma al final.
 * No reproduce por su cuenta: devuelve a la pantalla principal el nombre de la playlist y qué hacer con ella.
 */
class PlaylistsActivity : ComponentActivity() {

    companion object {
        const val EXTRA_PLAYLIST = "playlist"
        /** Posición única dentro de la playlist (para «siguiente» o «al final» de UNA canción); -1 = toda la playlist. */
        const val EXTRA_ONLY = "only"
    }

    private class Fila(val nombre: String, val canciones: Int, val primera: String?)

    private var filas: List<Fila> = emptyList()
    private lateinit var list: ListView
    private lateinit var status: TextView

    private fun dp(v: Int) = K.dp(this, v)

    private val editor = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        // Si en el editor se eligió reproducir, el resultado sube tal cual hasta la pantalla principal.
        if (r.resultCode == RESULT_OK && r.data != null) { setResult(RESULT_OK, r.data); finish() }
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
        root.addView(K.title(this, "Mis playlists", 22f))
        root.addView(K.stripes(this), LinearLayout.LayoutParams(-1, dp(6)).apply { topMargin = dp(8); bottomMargin = dp(10) })
        root.addView(K.hint(this, "Crea y edita playlists sin tocar lo que está sonando. La cola solo cambia cuando eliges reproducir."))
        root.addView(K.button(this, "+ Nueva playlist") { askNew() }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10); bottomMargin = dp(6) })
        status = K.hint(this, "").apply { setPadding(0, dp(12), 0, dp(12)) }
        root.addView(status)
        list = ListView(this).apply {
            divider = null; clipToPadding = false; adapter = rows
            setOnItemClickListener { _, _, i, _ -> filas.getOrNull(i)?.let { abrir(it.nombre) } }
        }
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    override fun onResume() { super.onResume(); recargar() }

    private fun recargar() {
        Thread {
            val nuevas = PlaylistStore.names(this).map { n ->
                val l = PlaylistStore.load(this, n)
                Fila(n, l?.uris?.size ?: 0, l?.uris?.firstOrNull())
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                filas = nuevas
                status.text = getString(R.string.pl_sin_playlists)
                status.visibility = if (nuevas.isEmpty()) View.VISIBLE else View.GONE
                rows.notifyDataSetChanged()
            }
        }.start()
    }

    private fun abrir(nombre: String) {
        editor.launch(Intent(this, PlaylistEditorActivity::class.java).putExtra(EXTRA_PLAYLIST, nombre))
    }

    private fun devolver(nombre: String, how: String) {
        setResult(RESULT_OK, Intent().putExtra(EXTRA_PLAYLIST, nombre).putExtra(LibraryActivity.EXTRA_HOW, how).putExtra(LibraryActivity.EXTRA_START, 0).putExtra(EXTRA_ONLY, -1))
        finish()
    }

    private fun askNew() {
        val input = EditText(this).apply { hint = "Nombre de la playlist"; setSingleLine() }
        AlertDialog.Builder(this).setTitle("Nueva playlist").setView(input)
            .setPositiveButton("Crear") { _, _ ->
                val err = PlaylistStore.create(this, input.text.toString())
                if (err != null) Toast.makeText(this, err, Toast.LENGTH_LONG).show() else abrir(input.text.toString().trim())
            }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun askRename(f: Fila) {
        val input = EditText(this).apply { setText(f.nombre); setSingleLine(); setSelection(f.nombre.length) }
        AlertDialog.Builder(this).setTitle("Renombrar playlist").setView(input)
            .setPositiveButton("Guardar") { _, _ ->
                val err = PlaylistStore.rename(this, f.nombre, input.text.toString())
                if (err != null) Toast.makeText(this, err, Toast.LENGTH_LONG).show() else recargar()
            }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun askDelete(f: Fila) {
        AlertDialog.Builder(this)
            .setMessage("¿Borrar la playlist \"${f.nombre}\"? Tus canciones no se borran, solo la playlist.")
            .setPositiveButton("Borrar") { _, _ ->
                Toast.makeText(this, if (PlaylistStore.delete(this, f.nombre)) "Playlist borrada" else PlaylistStore.RESTAURANDO, Toast.LENGTH_LONG).show()
                recargar()
            }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun menu(anchor: View, f: Fila) {
        val m = PopupMenu(this, anchor)
        if (f.canciones > 0) {
            m.menu.add(0, 1, 0, "▶ Reproducir (reemplaza la cola actual)")
            m.menu.add(0, 2, 1, "+ Añadir al final de la cola actual")
        }
        m.menu.add(0, 3, 2, "✎ Editar")
        m.menu.add(0, 4, 3, "Renombrar…")
        m.menu.add(0, 5, 4, "🗑 Borrar…")
        m.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> devolver(f.nombre, LibraryActivity.PLAY)
                2 -> devolver(f.nombre, LibraryActivity.APPEND)
                3 -> abrir(f.nombre)
                4 -> askRename(f)
                5 -> askDelete(f)
            }
            true
        }
        m.show()
    }

    private val rows = object : BaseAdapter() {
        override fun getCount() = filas.size
        override fun getItem(i: Int) = filas[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, convert: View?, parent: ViewGroup?): View {
            val v = (convert as? LinearLayout) ?: LinearLayout(this@PlaylistsActivity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), dp(8), dp(4), dp(8))
                addView(ImageView(context), LinearLayout.LayoutParams(dp(52), dp(52)).apply { rightMargin = dp(12) })
                val t = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                t.addView(TextView(context).apply { textSize = 16f; setTextColor(K.TINTA); isSingleLine = true; ellipsize = android.text.TextUtils.TruncateAt.END })
                t.addView(TextView(context).apply { textSize = 12f; setTextColor(K.GRIS) })
                addView(t, LinearLayout.LayoutParams(0, -2, 1f))
                addView(TextView(context).apply { setText(R.string.pl_mas); textSize = 22f; setTextColor(K.MARINO); gravity = Gravity.CENTER; contentDescription = "Más opciones" },
                    LinearLayout.LayoutParams(dp(44), dp(44)))
            }
            val f = filas[i]
            PlaylistCovers.enlazar(v.getChildAt(0) as ImageView, f.primera, dp(52) * 2)
            val t = v.getChildAt(1) as LinearLayout
            (t.getChildAt(0) as TextView).text = f.nombre
            (t.getChildAt(1) as TextView).text = when (f.canciones) { 0 -> getString(R.string.pl_vacia); 1 -> getString(R.string.pl_una_cancion); else -> getString(R.string.pl_n_canciones, f.canciones) }
            v.getChildAt(2).setOnClickListener { menu(it, f) }
            return v
        }
    }
}
