package mx.isma.winampbolsillo

import android.content.Intent
import android.os.Bundle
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
 */
class DiagnosticsActivity : ComponentActivity() {
    private var pendingJson: String? = null
    private lateinit var status: TextView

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
        col.addView(K.title(this, "Diagnóstico"))
        col.addView(K.hint(this,
            "Mide el rendimiento sin cambiar nada de cómo funciona la app. Está apagado de fábrica. " +
            "El archivo incluye modelo del celular, tiempos, memoria, temperatura, batería y nombres de visuales; " +
            "no incluye tu música ni tus búsquedas."))
        val sw = Switch(this).apply {
            text = "Activar medición"
            textSize = 16f
            isChecked = Diagnostics.on
            setOnCheckedChangeListener { _, on ->
                Diagnostics.setEnabled(this@DiagnosticsActivity, on)
                refreshStatus()
            }
        }
        col.addView(sw, LinearLayout.LayoutParams(-1, -2).apply { topMargin = K.dp(this@DiagnosticsActivity, 16) })
        status = K.body(this, "")
        col.addView(status, LinearLayout.LayoutParams(-1, -2).apply { topMargin = K.dp(this@DiagnosticsActivity, 12) })
        col.addView(K.button(this, "Guardar archivo JSON…") { export(share = false) },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = K.dp(this@DiagnosticsActivity, 16) })
        col.addView(K.button(this, "Compartir como texto", primary = false) { export(share = true) },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = K.dp(this@DiagnosticsActivity, 8) })
        col.addView(K.button(this, "Reiniciar contadores", primary = false) {
            Diagnostics.reset(); Toast.makeText(this, "Contadores en cero", Toast.LENGTH_SHORT).show()
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = K.dp(this@DiagnosticsActivity, 8) })
        setContentView(ScrollView(this).apply { setBackgroundColor(K.CREMA); addView(col) })
        refreshStatus()
    }

    private fun refreshStatus() {
        status.text = if (Diagnostics.on) "Medición activa. Usa la app con normalidad y exporta al terminar."
        else "Medición apagada."
    }

    private fun export(share: Boolean) {
        Toast.makeText(this, "Preparando…", Toast.LENGTH_SHORT).show()
        Thread {
            val json = runCatching { Diagnostics.exportJson(this) }.getOrElse { "{\"error\":${Json.quote(it.toString())}}" }
            runOnUiThread {
                if (share) {
                    val i = Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, "Diagnóstico de Kosmofonic")
                        .putExtra(Intent.EXTRA_TEXT, json)
                    startActivity(Intent.createChooser(i, "Compartir diagnóstico"))
                } else {
                    pendingJson = json
                    val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).format(Date())
                    saveFile.launch("kosmofonic-diagnostico-$stamp.json")
                }
            }
        }.start()
    }
}
