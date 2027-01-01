package mx.isma.winampbolsillo

import android.app.AlertDialog
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/** «Archivos con problemas»: ver qué no se pudo leer, guardar una copia y, si es seguro, recuperarlo. */
class RescateActivity : ComponentActivity() {
    private lateinit var col: LinearLayout

    private val destino = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) return@registerForActivityResult
        enFondo({
            val n = contentResolver.openOutputStream(uri, "wt")!!.use { Rescate.exportar(filesDir, it) }
            "Copié $n archivo(s). No cambié nada en la app."
        })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = K.CREMA
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
        val scroll = ScrollView(this).apply { setBackgroundColor(K.CREMA) }
        col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(col)
        setContentView(scroll)
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { _, ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars())
            col.setPadding(K.dp(this, 20) + b.left, K.dp(this, 16) + b.top, K.dp(this, 20) + b.right, K.dp(this, 24) + b.bottom)
            ins
        }
        pintar()
    }

    private fun pintar() {
        col.removeAllViews()
        col.addView(K.title(this, "Archivos con problemas"))
        val apartados = Rescate.apartados(filesDir)
        val radio = Rescate.opcionesRadio(filesDir)
        val diario = Rescate.diarioIlegible(filesDir)
        if (apartados.isEmpty() && radio.isEmpty() && !diario) col.addView(K.body(this, "No encontré archivos con problemas."))

        if (apartados.isNotEmpty()) tarjeta("Se guardaron aparte ${apartados.size} archivo(s) que no se pudieron leer:\n" +
            apartados.take(20).joinToString("\n") { "• $it" } + if (apartados.size > 20) "\n…" else "")

        if (radio.isNotEmpty()) {
            tarjeta("Tus emisoras guardadas no se pueden leer completas. Elige qué recuperar; antes guardo aparte los originales.")
            for (o in radio) boton(when (o.origen) {
                "copia" -> "Usar la copia anterior (${o.favoritas} favoritas)"
                "principal" -> "Usar lo legible (${o.favoritas} favoritas)"
                else -> "Empezar sin emisoras"
            }) {
                confirmar(when (o.origen) {
                    "copia" -> "La copia es anterior al último cambio: puede faltar lo más reciente."
                    "vacio" -> "No hay nada legible. La lista empieza vacía."
                    else -> "Se usa lo que sí se puede leer."
                } + (if (o.perdidas > 0) " Quedan fuera ${o.perdidas} entrada(s) ilegibles." else "") +
                    " Los archivos originales se conservan aparte.") { Rescate.repararRadio(filesDir, o.origen) ?: "Emisoras recuperadas." }
            }
        }

        if (diario) {
            tarjeta("El registro de la última restauración está dañado y la app no puede saber si quedó algo a medias. " +
                "Por eso no restaura, respalda ni guarda cambios.")
            boton("Archivar el registro y seguir") {
                confirmar("Guarda antes una copia. Esto NO deshace nada: tus listas y ajustes se quedan como están ahora. " +
                    "El registro y los datos anteriores se mueven a una carpeta de archivo, sin borrarse. Revisa tus listas después.") {
                    Rescate.archivarDiario(filesDir) ?: run {
                        Backup.recuperar(this)
                        "Registro archivado. Cierra y vuelve a abrir Kosmofonic."
                    }
                }
            }
        }

        boton("Guardar una copia de estos archivos") { destino.launch("kosmofonic-rescate.zip") }
        col.addView(K.hint(this, "La copia puede incluir nombres de tus listas y canciones: compártela solo con quien confíes."))
    }

    private fun tarjeta(texto: String) = col.addView(K.card(this).apply { addView(K.body(this@RescateActivity, texto)) },
        LinearLayout.LayoutParams(-1, -2).apply { topMargin = K.dp(this@RescateActivity, 12) })

    private fun boton(texto: String, accion: () -> Unit) = col.addView(K.button(this, texto, primary = false) { accion() },
        LinearLayout.LayoutParams(-1, -2).apply { topMargin = K.dp(this@RescateActivity, 8) })

    private fun confirmar(mensaje: String, accion: () -> String) {
        AlertDialog.Builder(this).setTitle("Confirmar").setMessage(mensaje)
            .setPositiveButton("Continuar") { _, _ -> enFondo(accion) }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun enFondo(accion: () -> String) {
        Thread {
            val r = runCatching(accion).getOrElse { "No se pudo: ${it.message}" }
            runOnUiThread {
                Toast.makeText(applicationContext, r, Toast.LENGTH_LONG).show()
                if (!isDestroyed) pintar()
            }
        }.start()
    }
}
