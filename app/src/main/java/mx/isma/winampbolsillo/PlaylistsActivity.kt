package mx.isma.winampbolsillo

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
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
        /** La persona quiere revisar las canciones de la cola activa: lo hace la pantalla principal, que tiene el reproductor. */
        const val EXTRA_REVIEW_QUEUE = "reviewQueue"
    }

    private class Fila(val nombre: String, val canciones: Int, val primera: String?, val archivo: String?, val porRevisar: Int, val sinRegistro: Boolean)

    private var filas: List<Fila> = emptyList()
    private lateinit var list: ListView
    private lateinit var status: TextView
    private lateinit var botonRevisar: android.widget.Button

    private fun dp(v: Int) = K.dp(this, v)

    private val editor = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        // Si en el editor se eligió reproducir, el resultado sube tal cual hasta la pantalla principal.
        if (r.resultCode == RESULT_OK && r.data != null) { setResult(RESULT_OK, r.data); finish() }
    }

    // ---------- Importar M3U: nada se escribe hasta «Crear playlist» ----------

    private var m3uUri: Uri? = null
    private var m3uArchivo: String? = null

    private val elegirM3u = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) { m3uUri = u; leerM3u { m -> vistaPrevia(m) } }
    }

    private val elegirCarpeta = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) leerM3u { m -> buscar(m, tree) }
    }

    /** Lee la lista en segundo plano (otra vez tras elegir carpeta, por si la pantalla se recreó). */
    private fun leerM3u(listo: (M3u) -> Unit) {
        val u = m3uUri ?: return
        Thread {
            val r = runCatching {
                val nombre = contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                m3uArchivo = nombre
                if (nombre != null && !nombre.lowercase().let { it.endsWith(".m3u") || it.endsWith(".m3u8") })
                    throw M3uException("Elige un archivo .m3u o .m3u8.")
                contentResolver.openInputStream(u)?.use { LectorM3u.leer(it) } ?: throw M3uException("No pude abrir el archivo.")
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val m = r.getOrNull()
                if (m != null) listo(m)
                else aviso("No se importó nada", (r.exceptionOrNull() as? M3uException)?.message ?: "No pude leer ese archivo.")
            }
        }.start()
    }

    private fun aviso(titulo: String, texto: String) {
        AlertDialog.Builder(this).setTitle(titulo).setMessage(texto).setPositiveButton("Cerrar", null).show()
    }

    private fun vistaPrevia(m: M3u) {
        val sb = StringBuilder("Nombre propuesto: ${ImportacionM3u.nombreSugerido(m, m3uArchivo) { PlaylistStore.exists(this, it) }}\n")
        sb.append("Entradas: ${m.entradas.size}\n")
        if (m.repetidas > 0) sb.append("Repetidas (se conservan): ${m.repetidas}\n")
        if (m.deWindows > 0) sb.append("Con rutas de Windows: ${m.deWindows}\n")
        if (m.deRed > 0) sb.append("De red, no compatibles (no se abren): ${m.deRed}\n")
        if (m.metadatosMalos > 0) sb.append("Líneas #EXTINF mal formadas (se ignoran sus datos): ${m.metadatosMalos}\n")
        sb.append("\nLas rutas de una lista hecha en una computadora normalmente no se pueden abrir en el celular. ")
        sb.append("Elige la carpeta donde está la música para buscar los archivos por nombre; cada uno lo confirmas tú.")
        AlertDialog.Builder(this).setTitle("Importar lista").setMessage(sb.toString())
            .setPositiveButton("Elegir carpeta") { _, _ -> elegirCarpeta.launch(null) }
            .setNeutralButton("Sin buscar") { _, _ -> confirmarImportacion(m, ImportacionM3u.planificar(m, emptyMap()), null) }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun buscar(m: M3u, tree: Uri) {
        Toast.makeText(this, "Buscando en la carpeta…", Toast.LENGTH_SHORT).show()
        Thread {
            val r = runCatching { ImportacionM3u.planificar(m, Backup.archivosPorNombre(this, tree)) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val plan = r.getOrNull()
                if (plan != null) confirmarImportacion(m, plan, tree) else aviso("No se importó nada", "No pude revisar esa carpeta.")
            }
        }.start()
    }

    private fun confirmarImportacion(m: M3u, plan: PlanImportacion, tree: Uri?, nombre: String? = null, error: String? = null) {
        val input = EditText(this).apply {
            setText(nombre ?: ImportacionM3u.nombreSugerido(m, m3uArchivo) { PlaylistStore.exists(this@PlaylistsActivity, it) }); setSingleLine()
        }
        val texto = (if (error != null) "$error\n\n" else "") +
            "${plan.doc.uris.size} entradas, en su orden.\nCon un archivo posible: ${plan.conUna}\nCon varios posibles: ${plan.conVarias}\n" +
            "Sin archivo: ${plan.sinArchivo}\nDe red (no compatibles): ${plan.deRed}\n\nNinguna canción se asigna sola y no se toca lo que está sonando."
        AlertDialog.Builder(this).setTitle("Crear playlist").setMessage(texto).setView(input)
            .setPositiveButton("Crear playlist") { _, _ -> crearImportada(m, plan, tree, input.text.toString()) }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun crearImportada(m: M3u, plan: PlanImportacion, tree: Uri?, nombre: String) {
        Thread {
            // El acceso a la carpeta se guarda solo al crear: cancelar antes no deja nada.
            val sinPermiso = tree != null && runCatching {
                contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.isFailure
            val r = runCatching { Backup.importarM3u(this, nombre, plan) }
                .getOrElse { ResultadoImportacion.Fallo("No pude crear la playlist (${it.message}).") }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                when (r) {
                    is ResultadoImportacion.Fallo -> confirmarImportacion(m, plan, tree, nombre, r.motivo)
                    is ResultadoImportacion.Creada -> { recargar(); importada(r, sinPermiso) }
                }
            }
        }.start()
    }

    private fun importada(r: ResultadoImportacion.Creada, sinPermiso: Boolean) {
        val texto = "Se creó «${r.nombre}». Por revisar: ${r.porRevisar}." +
            (if (sinPermiso) "\n\nAndroid no guardó el acceso a la carpeta: revisa ahora, o usa «Reconectar música» después." else "")
        val b = AlertDialog.Builder(this).setTitle("Lista importada").setMessage(texto).setNegativeButton("Cerrar", null)
        if (r.porRevisar > 0) b.setPositiveButton("Revisar canciones") { _, _ ->
            retomar(r.archivo)
        }
        b.show()
    }

    /** La revisión de una lista importada nunca llega a la cola en curso. */
    private val sinCola = object : BackupUi.CambioEnCola {
        override fun enMemoria(): List<String>? = null
        override val irAlReproductor: (() -> Unit) = { setResult(RESULT_OK, Intent().putExtra(EXTRA_REVIEW_QUEUE, true)); finish() }
        override fun cambiar(p: Pendiente, mostrada: Candidate, alTerminar: (Motivo?) -> Unit) = alTerminar(Motivo.SERVICIO_NO_CONECTADO)
        override fun reintentar(p: Pendiente, alTerminar: (Motivo?) -> Unit) = alTerminar(Motivo.SERVICIO_NO_CONECTADO)
    }

    // ---------- Pendientes: retomar la revisión NO busca de nuevo; buscar es una acción aparte ----------

    private var listaBuscada: String? = null

    private val carpetaParaLista = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        val archivo = listaBuscada
        if (tree != null && archivo != null) buscarDeNuevo(archivo, tree)
    }

    private fun retomar(archivo: String?) = BackupUi.revisarPendientes(this, sinCola, archivo) { recargar() }

    private fun buscarDeNuevo(archivo: String, tree: Uri) {
        Toast.makeText(this, "Buscando en la carpeta…", Toast.LENGTH_SHORT).show()
        Thread {
            runCatching { contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val r = runCatching {
                if (Backup.restauracionBloquea(this)) throw BackupException("ocupado", PlaylistStore.RESTAURANDO)
                Backup.reconnect(this, tree, archivo)
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                recargar()
                val res = r.getOrNull()
                if (res == null) aviso("No se buscó", (r.exceptionOrNull() as? BackupException)?.message ?: "No pude revisar esa carpeta.")
                else if (res.pending == 0) aviso("Búsqueda terminada", "No quedó ninguna canción por revisar en esta lista.")
                else retomar(archivo)
            }
        }.start()
    }

    private fun rehacerRevision(archivo: String) {
        AlertDialog.Builder(this).setTitle("Rehacer la revisión")
            .setMessage("Vuelve a anotar las canciones importadas sin localizar de esta lista, incluidas las que habías quitado de la revisión. La lista no cambia.")
            .setPositiveButton("Rehacer") { _, _ ->
                Thread {
                    val n = runCatching { AccesoPendientes.rehacer(java.io.File(filesDir, "playlists"), filesDir, archivo) }.getOrNull()
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        recargar()
                        if (n == null) aviso("No se rehízo", PlaylistStore.RESTAURANDO) else retomar(archivo)
                    }
                }.start()
            }
            .setNegativeButton("Cancelar", null).show()
    }

    // ---------- Exportar: se prepara completo ANTES de elegir destino; no toca la lista ni la cola ----------

    private var exportArchivo: String? = null
    private var exportNombre: String? = null
    private var exportando = false
    private fun temporalExport() = java.io.File(cacheDir, "exportar.m3u8")

    private val carpetaRaiz = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) prepararExportacion(tree)
    }

    private val destinoExport = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { u ->
        if (u != null) escribirExportacion(u) else temporalExport().delete()
    }

    private fun exportar(archivo: String, nombre: String) {
        exportArchivo = archivo; exportNombre = nombre
        AlertDialog.Builder(this).setTitle("Exportar «$nombre»")
            .setMessage("Se crea un archivo .m3u8 (UTF-8). Si eliges la carpeta donde está tu música, las canciones que estén dentro se escriben con ruta relativa a ella.")
            .setPositiveButton("Elegir carpeta") { _, _ -> carpetaRaiz.launch(null) }
            .setNeutralButton("Sin carpeta") { _, _ -> prepararExportacion(null) }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun prepararExportacion(raiz: Uri?) {
        val archivo = exportArchivo ?: return
        val nombre = exportNombre ?: return
        if (exportando) return
        exportando = true
        Toast.makeText(this, "Preparando la lista…", Toast.LENGTH_SHORT).show()
        Thread {
            val r = runCatching {
                Backup.prepararExportacion(this, archivo, nombre, raiz)?.also { temporalExport().writeBytes(it.bytes) }
            }
            runOnUiThread {
                exportando = false
                if (isFinishing || isDestroyed) return@runOnUiThread
                val x = r.getOrNull()
                if (x == null) aviso("No se exportó", (r.exceptionOrNull() as? BackupException)?.message ?: "No pude preparar esa lista.")
                else AlertDialog.Builder(this).setTitle("Antes de guardar").setMessage(x.resumen())
                    .setPositiveButton("Guardar archivo") { _, _ -> destinoExport.launch(ExportacionM3u.nombreArchivo(nombre)) }
                    .setNegativeButton("Cancelar") { _, _ -> temporalExport().delete() }.show()
            }
        }.start()
    }

    private fun escribirExportacion(destino: Uri) {
        Thread {
            val bytes = runCatching { temporalExport().readBytes() }.getOrNull()
            val error = if (bytes == null || bytes.isEmpty()) "Se perdió la copia preparada. La exportación no se completó; vuelve a intentarlo."
                else ExportacionM3u.escribir(bytes) { contentResolver.openOutputStream(destino, "wt") }
            temporalExport().delete()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (error != null) aviso("No se exportó", error) else Toast.makeText(this, "Playlist exportada", Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        m3uUri?.let { outState.putString("m3u", it.toString()) }
        listaBuscada?.let { outState.putString("buscada", it) }
        exportArchivo?.let { outState.putString("exportArchivo", it) }
        exportNombre?.let { outState.putString("exportNombre", it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getString("m3u")?.let { m3uUri = Uri.parse(it) }
        listaBuscada = savedInstanceState?.getString("buscada")
        exportArchivo = savedInstanceState?.getString("exportArchivo")
        exportNombre = savedInstanceState?.getString("exportNombre")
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
        root.addView(K.button(this, "Importar lista (.m3u)") { elegirM3u.launch(arrayOf("*/*")) }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        botonRevisar = K.button(this, "Canciones por revisar", primary = false) { retomar(null) }.apply { visibility = View.GONE }
        root.addView(botonRevisar, LinearLayout.LayoutParams(-1, -2))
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
            val repo = PlaylistRepo(java.io.File(filesDir, "playlists"), filesDir)
            val pend = runCatching { AccesoPendientes.resumen(repo, filesDir) }.getOrNull()
            val nuevas = PlaylistStore.names(this).map { n ->
                val l = PlaylistStore.load(this, n)
                val a = repo.archivoDeNombre(n)
                Fila(n, l?.uris?.size ?: 0, l?.uris?.firstOrNull(), a, pend?.porArchivo?.get(a) ?: 0, a != null && a in pend?.sinRegistro.orEmpty())
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                filas = nuevas
                val total = pend?.total ?: 0
                botonRevisar.text = "Canciones por revisar ($total)"
                botonRevisar.visibility = if (total > 0) View.VISIBLE else View.GONE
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
        if (f.porRevisar > 0) m.menu.add(0, 6, 5, "Revisar canciones (${f.porRevisar})")
        if (f.sinRegistro) m.menu.add(0, 7, 6, "Rehacer revisión (sin buscar)…")
        if (f.canciones > 0 && f.archivo != null) m.menu.add(0, 8, 7, "Buscar archivos en una carpeta…")
        if (f.canciones > 0 && f.archivo != null) m.menu.add(0, 9, 8, "Exportar playlist…")
        m.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> devolver(f.nombre, LibraryActivity.PLAY)
                2 -> devolver(f.nombre, LibraryActivity.APPEND)
                3 -> abrir(f.nombre)
                4 -> askRename(f)
                5 -> askDelete(f)
                6 -> retomar(f.archivo)
                7 -> f.archivo?.let { rehacerRevision(it) }
                8 -> { listaBuscada = f.archivo; carpetaParaLista.launch(null) }
                9 -> f.archivo?.let { exportar(it, f.nombre) }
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
            (t.getChildAt(1) as TextView).text = if (f.canciones == 0) getString(R.string.pl_vacia)
                else resources.getQuantityString(R.plurals.pl_n_canciones, f.canciones, f.canciones) +
                    (if (f.porRevisar > 0) " · ${f.porRevisar} por revisar" else "")
            v.getChildAt(2).setOnClickListener { menu(it, f) }
            return v
        }
    }
}
