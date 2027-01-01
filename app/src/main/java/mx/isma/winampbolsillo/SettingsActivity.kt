package mx.isma.winampbolsillo

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/** Ajustes de Kosmofonic. Lo que cambia aquí se aplica al volver al reproductor. */
class SettingsActivity : ComponentActivity() {

    private val prefs by lazy { getSharedPreferences("winamp", MODE_PRIVATE) }
    private lateinit var col: LinearLayout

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
            col.setPadding(dp(20) + b.left, dp(16) + b.top, dp(20) + b.right, dp(24) + b.bottom)
            ins
        }

        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(TextView(this).apply {
            text = "←"; textSize = 26f; setTextColor(K.MARINO); setPadding(0, 0, dp(14), 0)
            setOnClickListener { finish() }
        })
        head.addView(K.title(this, "Ajustes"))
        col.addView(head)
        col.addView(K.stripes(this), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(6)).apply { topMargin = dp(12) })

        // ---------- Visualizador ----------
        col.addView(K.section(this, "VISUALIZADOR MILKDROP"))
        switch("Mostrar MilkDrop", "Apágalo para usar Kosmofonic solo como reproductor y gastar mucha menos batería.", "showViz", true)
        choice("Calidad", "quality", listOf("ALTA" to "Ultra", "AHORRO" to "Ahorro"),
            VisualizerView.Quality.parse(prefs.getString("quality", null)).name,
            "Ultra: la máxima calidad, 60 cuadros por segundo. Ahorro: más ligero; úsalo si tu celular se calienta o se ve trabado.")
        choiceFloat("Cambiar de visual cada", "presetSeconds", listOf(10f, 15f, 25f, 40f, 60f, 120f), 25f) { "${it.toInt()} s" }
        choiceFloat("Reacción al ritmo", "beatBoost", listOf(0f, 0.6f, 1.2f), 0f,
            "Hace que el visual responda con más fuerza a los golpes de la música. No cambia lo que escuchas.") {
            when (it) { 0f -> "Normal"; 0.6f -> "Más"; else -> "Mucha" }
        }
        switch("Cortes al ritmo", "Cambia de visual de golpe con los bajos fuertes, como el MilkDrop original.", PrefHardCuts.CLAVE, PrefHardCuts.DEFECTO)
        switch("Visuales al azar", "Si lo apagas, avanzan en orden alfabético.", "shuffle", true)
        switch("Cuidar el celular", "Si hay poca batería, ahorro de energía o el celular se calienta, MilkDrop baja el ritmo solo " +
            "y vuelve a la normalidad cuando pasa. Mientras actúa verás ⚡ en el botón de calidad.", "autoSaver", true)

        // ---------- Reproductor ----------
        col.addView(K.section(this, "REPRODUCTOR"))
        switch("Mantener la pantalla encendida", "Solo mientras suena música y Kosmofonic está abierta.", "keepScreen", true)
        switch("Mostrar tiempo restante", "En el reloj de la ventana principal (también se cambia tocando el reloj).", "remaining", false)
        choice("Volumen parejo entre canciones", "rgMode",
            listOf("OFF" to "Apagado", "TRACK" to "Por canción", "ALBUM" to "Por álbum"), "TRACK",
            "Evita que una canción suene mucho más fuerte que otra, si tus archivos traen esa información (ReplayGain). " +
            "Las que no la traen suenan igual que siempre.")
        protectionRow()
        switch("Detener la música al quitarla de recientes", "Si lo apagas, sigue sonando hasta que la detengas desde la notificación.", "stopOnSwipe", true)

        // ---------- Datos ----------
        col.addView(K.section(this, "TUS DATOS"))
        actionRow("💾  Respaldar configuración", "Guarda tus listas, favoritos, ecualizador y ajustes en un archivo.", "backup")
        actionRow("📥  Restaurar un respaldo", null, "restore")
        actionRow("🔗  Reconectar música de mis listas", "Si tus listas dejaron de sonar (por ejemplo, después de mover tu música).", "reconnect")
        row("🛟  Archivos con problemas", "Si un aviso dijo que algo no se pudo leer: revísalo, guarda una copia o recupéralo.") {
            startActivity(Intent(this, RescateActivity::class.java))
        }
        row("🔐  Acceso a tu música", runCatching { Permisos.texto(Permisos.revisar(this)) }.getOrDefault("No pude revisarlo.") +
            "\nToca para comprobar archivo por archivo.") { comprobarAcceso() }

        // ---------- Ayuda ----------
        col.addView(K.section(this, "AYUDA"))
        row("👋  Ver la guía de bienvenida", "Cómo se usa cada parte de Kosmofonic.") {
            startActivity(Intent(this, WelcomeActivity::class.java))
        }
        row("💬  Reportar un problema", "Algo se ve raro o no funciona: comparte un reporte técnico con quien te pasó la app. " +
            "No incluye tu música ni datos personales.") {
            CrashLog.share(this, CrashLog.snapshot(this))
        }
        val n = CrashLog.pending(this).size
        if (n > 0) {
            row("🧾  Cierres inesperados ($n)", "Toca para compartir el más reciente.") {
                val f = CrashLog.pending(this).firstOrNull()
                CrashLog.share(this, f?.readText() ?: CrashLog.snapshot(this))
            }
            row("🗑  Borrar esos reportes", "Hazlo después de compartirlos.") {
                android.app.AlertDialog.Builder(this).setTitle("Borrar $n reporte(s)")
                    .setMessage("Solo bórralos si ya los compartiste.")
                    .setPositiveButton("Borrar") { _, _ -> CrashLog.clear(this); recreate() }
                    .setNegativeButton("Cancelar", null).show()
            }
        }

        // ---------- Acerca de ----------
        col.addView(K.section(this, "ACERCA DE"))
        val ver = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?"
        col.addView(K.card(this).apply {
            // Acceso oculto al diagnóstico (pulsación larga)
            setOnLongClickListener { startActivity(Intent(this@SettingsActivity, DiagnosticsActivity::class.java)); true }
            addView(K.body(this@SettingsActivity, "Kosmofonic $ver · versión de prueba").apply { textSize = 17f; setTextColor(K.MARINO) })
            addView(K.hint(this@SettingsActivity,
                "Visualizador: projectM (LGPL 2.1), la reimplementación libre de MilkDrop de Ryan Geiss.\n" +
                "Visuales: colección Cream of the Crop y sus autores originales.\n" +
                "Skins clásicos .wsz: propiedad de sus autores.\n" +
                "Reproductor: AndroidX Media3. Íconos: Tabler Icons (MIT).\n" +
                "Winamp y MilkDrop son marcas de sus dueños; Kosmofonic no está afiliada a ellos."))
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
    }

    // ---------- Protección contra recorte ----------

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var protectionText: TextView? = null
    private var protectionOn = true
    private val refreshProtection = object : Runnable {
        override fun run() {
            protectionText?.text = ProtectionStatus.describe(protectionOn, System.nanoTime())
            handler.postDelayed(this, 500)
        }
    }

    @Suppress("UseSwitchCompatOrMaterialCode")
    private fun protectionRow() {
        val box = rowBox()
        val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        line.addView(K.body(this, "Protección contra recorte"), LinearLayout.LayoutParams(0, -2, 1f))
        protectionOn = prefs.getBoolean(EqSettings.KEY_PROTECT, true)
        val sw = Switch(this).apply { isChecked = protectionOn }
        sw.setOnCheckedChangeListener { _, v ->
            protectionOn = v
            EqSettings.setProtection(this@SettingsActivity, v)
            protectionText?.text = ProtectionStatus.describe(v, System.nanoTime())
        }
        line.addView(sw)
        box.addView(line)
        box.addView(K.hint(this, "Si el ecualizador, el preamp o el volumen parejo llevaran el sonido más allá del máximo, " +
            "baja el volumen solo lo necesario y lo devuelve poco a poco. No mueve tus controles. Con ajustes muy fuertes " +
            "puede notarse que el volumen baja y sube."))
        protectionText = K.hint(this, "").apply { setPadding(0, dp(6), 0, 0) }
        box.addView(protectionText)
        box.addView(K.hint(this, "La medida es la del propio ecualizador de Kosmofonic: no incluye el volumen del teléfono, " +
            "la captura de otra app ni picos entre muestras."))
        box.setOnClickListener { sw.toggle() }
    }

    override fun onResume() { super.onResume(); handler.post(refreshProtection) }
    override fun onPause() { handler.removeCallbacks(refreshProtection); super.onPause() }

    // ---------- Piezas ----------
    private fun dp(v: Int) = K.dp(this, v)

    private fun rowBox(): LinearLayout = K.card(this).also {
        col.addView(it, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
    }

    @Suppress("UseSwitchCompatOrMaterialCode")
    private fun switch(label: String, help: String?, key: String, def: Boolean) {
        val box = rowBox()
        val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        line.addView(K.body(this, label), LinearLayout.LayoutParams(0, -2, 1f))
        val sw = Switch(this).apply { isChecked = prefs.getBoolean(key, def) }
        sw.setOnCheckedChangeListener { _, v -> prefs.edit().putBoolean(key, v).apply() }
        line.addView(sw)
        box.addView(line)
        help?.let { box.addView(K.hint(this, it)) }
        box.setOnClickListener { sw.toggle() }
    }

    private fun choice(label: String, key: String, opts: List<Pair<String, String>>, def: String, help: String?) {
        val box = rowBox()
        box.addView(K.body(this, label))
        val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, 0) }
        val views = ArrayList<TextView>()
        fun paint() {
            val cur = prefs.getString(key, def)
            opts.forEachIndexed { i, (v, _) -> chip(views[i], v == cur) }
        }
        for ((v, text) in opts) {
            val t = TextView(this).apply { this.text = text; gravity = Gravity.CENTER; textSize = 14f; setPadding(dp(4), dp(10), dp(4), dp(10)) }
            t.setOnClickListener { prefs.edit().putString(key, v).apply(); paint() }
            views.add(t)
            line.addView(t, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        }
        box.addView(line)
        help?.let { box.addView(K.hint(this, it).apply { setPadding(0, dp(6), 0, 0) }) }
        paint()
    }

    private fun choiceFloat(label: String, key: String, opts: List<Float>, def: Float, help: String? = null, fmt: (Float) -> String) {
        val box = rowBox()
        box.addView(K.body(this, label))
        val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, 0) }
        val views = ArrayList<TextView>()
        fun paint() { val cur = prefs.getFloat(key, def); opts.forEachIndexed { i, v -> chip(views[i], v == cur) } }
        for (v in opts) {
            val t = TextView(this).apply { text = fmt(v); gravity = Gravity.CENTER; textSize = 13f; setPadding(0, dp(10), 0, dp(10)) }
            t.setOnClickListener { prefs.edit().putFloat(key, v).apply(); paint() }
            views.add(t)
            line.addView(t, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) })
        }
        box.addView(line)
        help?.let { box.addView(K.hint(this, it).apply { setPadding(0, dp(6), 0, 0) }) }
        paint()
    }

    private fun chip(t: TextView, on: Boolean) {
        t.setTextColor(if (on) Color.WHITE else K.MARINO)
        t.background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            if (on) setColor(K.TURQUESA) else { setColor(Color.TRANSPARENT); setStroke(dp(1), K.MARINO) }
        }
    }

    /** Comprobación completa, solo cuando se pide (KOS-14): abre cada archivo en un hilo aparte. */
    private fun comprobarAcceso() {
        val espera = android.app.AlertDialog.Builder(this).setMessage("Comprobando tus archivos…").setCancelable(false).show()
        Thread {
            val texto = runCatching { Permisos.comprobarArchivos(applicationContext) }.getOrDefault("No pude terminar la comprobación.")
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                espera.dismiss()
                android.app.AlertDialog.Builder(this).setTitle("Acceso a tu música").setMessage(texto)
                    .setPositiveButton("Reconectar") { _, _ ->
                        setResult(RESULT_OK, Intent().putExtra(EXTRA_ACTION, "reconnect")); finish()
                    }
                    .setNegativeButton("Cerrar", null)
                    .show()
            }
        }.start()
    }

    private fun row(label: String, help: String?, onClick: (View) -> Unit) {
        val box = rowBox()
        box.addView(K.body(this, label))
        help?.let { box.addView(K.hint(this, it)) }
        box.setOnClickListener(onClick)
    }

    /** Acciones que necesitan al reproductor (respaldo, etc.): se las regresamos a la pantalla principal. */
    private fun actionRow(label: String, help: String?, action: String) = row(label, help) {
        setResult(RESULT_OK, Intent().putExtra(EXTRA_ACTION, action))
        finish()
    }

    companion object {
        const val EXTRA_ACTION = "accion"
    }
}
