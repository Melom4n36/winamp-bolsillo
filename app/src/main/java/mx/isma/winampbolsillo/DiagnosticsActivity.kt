package mx.isma.winampbolsillo

import android.content.Intent
import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pantalla de diagnóstico. No tiene acceso desde los menús normales: se abre con una pulsación
 * larga sobre "Kosmofonic … versión de prueba" (Ajustes → Acerca de).
 *
 * Se trabaja por BLOQUES: cada bloque empieza desde cero y se exporta solo. Si cambias entre Ultra y
 * Ahorro, el bloque se cierra solo y se abre otro, para no mezclar cifras.
 */
class DiagnosticsActivity : ComponentActivity() {
    private var pendingJson: String? = null
    private var pendingName: String? = null
    private lateinit var status: TextView
    private lateinit var label: EditText

    private val saveFile = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val json = pendingJson
        pendingJson = null
        if (uri != null && json != null) {
            val ok = runCatching { contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) } }.isSuccess
            Toast.makeText(this, if (ok) "Diagnóstico guardado" else "No pude guardar el archivo", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(K.dp(this@DiagnosticsActivity, 18), K.dp(this@DiagnosticsActivity, 24), K.dp(this@DiagnosticsActivity, 18), K.dp(this@DiagnosticsActivity, 24))
        }
        fun lp(top: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = K.dp(this@DiagnosticsActivity, top) }
        col.addView(K.title(this, "Diagnóstico"))
        col.addView(K.hint(this,
            "Mide el rendimiento sin cambiar nada de cómo funciona la app. Está apagado de fábrica. " +
            "El archivo incluye modelo del celular, tiempos, memoria, temperatura, batería y nombres de visuales; " +
            "no incluye tu música ni tus búsquedas."))
        val sw = Switch(this).apply {
            setText(R.string.diag_activar_medicion)
            textSize = 16f
            isChecked = Diagnostics.on
            setOnCheckedChangeListener { _, on ->
                Diagnostics.setEnabled(this@DiagnosticsActivity, on)
                refreshStatus()
            }
        }
        col.addView(sw, lp(16))
        status = K.body(this, "")
        col.addView(status, lp(12))
        col.addView(K.hint(this,
            "Un bloque = una condición de prueba. Ponle nombre (por ejemplo «ultra» o «ahorro»), toca «Iniciar bloque nuevo», " +
            "haz la prueba y guarda el archivo. Cada bloque empieza en cero y se guarda aparte."), lp(16))
        label = EditText(this).apply {
            setHint(R.string.diag_etiqueta_bloque)
            setSingleLine(true)
        }
        col.addView(label, lp(4))
        col.addView(K.button(this, "Iniciar bloque nuevo (desde cero)") {
            if (!Diagnostics.on) Toast.makeText(this, "Primero activa la medición", Toast.LENGTH_SHORT).show()
            else { Diagnostics.startBlock(label.text.toString(), "manual"); refreshStatus(); Toast.makeText(this, "Bloque nuevo en cero", Toast.LENGTH_SHORT).show() }
        }, lp(8))
        col.addView(K.button(this, "Guardar bloque actual (JSON)…") { export(share = false) }, lp(16))
        col.addView(K.button(this, "Guardar bloque anterior (JSON)…", primary = false) { exportPrevious() }, lp(8))
        col.addView(K.button(this, "Compartir bloque actual como texto", primary = false) { export(share = true) }, lp(8))
        setContentView(ScrollView(this).apply { setBackgroundColor(K.CREMA); addView(col) })
        refreshStatus()
    }

    override fun onResume() { super.onResume(); refreshStatus() }

    private fun refreshStatus() {
        status.text = if (Diagnostics.on) getString(R.string.diag_medicion_activa, Diagnostics.blockSummary()) else getString(R.string.diag_medicion_apagada)
    }

    private fun stamp() = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).format(Date())

    private fun export(share: Boolean) {
        Toast.makeText(this, "Preparando…", Toast.LENGTH_SHORT).show()
        Thread {
            val json = runCatching { Diagnostics.exportJson(this) }.getOrElse { "{\"error\":${Json.quote(it.toString())}}" }
            val name = Diagnostics.fileStem() + "-" + stamp() + ".json"
            runOnUiThread {
                if (share) {
                    val i = Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, "Diagnóstico de Kosmofonic")
                        .putExtra(Intent.EXTRA_TEXT, json)
                    startActivity(Intent.createChooser(i, "Compartir diagnóstico"))
                } else {
                    pendingJson = json
                    pendingName = name
                    saveFile.launch(name)
                }
            }
        }.start()
    }

    private fun exportPrevious() {
        val f = Diagnostics.archivedBlocks(this).firstOrNull()
        if (f == null) { Toast.makeText(this, "Todavía no hay bloques anteriores", Toast.LENGTH_SHORT).show(); return }
        Thread {
            val json = runCatching { f.readText() }.getOrNull()
            runOnUiThread {
                if (json == null) Toast.makeText(this, "No pude leer el bloque anterior", Toast.LENGTH_SHORT).show()
                else { pendingJson = json; pendingName = f.name; saveFile.launch(f.name) }
            }
        }.start()
    }
}
