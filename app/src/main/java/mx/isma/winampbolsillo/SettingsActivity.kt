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
        switch("Mostrar MilkDrop", "Apágalo para usarla solo como reproductor y gastar mucha menos batería.", "showViz", true)
        choice("Calidad", "quality", listOf("AHORRO" to "Ahorro", "NORMAL" to "Normal", "ALTA" to "Alta"), "NORMAL",
            "Ahorro: menos resolución y cálculo. Alta: 60 cuadros por segundo, gasta más.")
        choiceFloat("Cambiar de preset cada", "presetSeconds", listOf(10f, 15f, 25f, 40f, 60f, 120f), 25f) { "${it.toInt()} s" }
        switch("Cortes al ritmo", "Cambia de preset de golpe en los bajos fuertes, como el MilkDrop original.", "hardCuts", false)
        switch("Presets al azar", "Si lo apagas, avanzan en orden alfabético.", "shuffle", true)

        // ---------- Reproductor ----------
        col.addView(K.section(this, "REPRODUCTOR"))
        switch("Mantener la pantalla encendida", "Solo mientras suena música y la app está abierta.", "keepScreen", true)
        switch("Mostrar tiempo restante", "En la ventana principal (también se cambia tocando el reloj).", "remaining", false)

        // ---------- Datos ----------
        col.addView(K.section(this, "TUS DATOS"))
        actionRow("💾  Respaldar configuración", "backup")
        actionRow("📥  Restaurar un respaldo", "restore")
        actionRow("🔗  Reconectar música de mis listas", "reconnect")

        // ---------- Calidad ----------
        col.addView(K.section(this, "PRUEBAS Y ERRORES"))
        row("✅  Lista de verificación de esta versión", "Para probar cada compilación y copiarme el resultado.") {
            startActivity(Intent(this, ChecklistActivity::class.java))
        }
        val n = CrashLog.pending(this).size
        row("🧾  Reportes de errores (${n})", if (n == 0) "No hay cierres inesperados registrados." else "Toca para compartir el más reciente.") {
            val f = CrashLog.pending(this).firstOrNull()
            CrashLog.share(this, f?.readText() ?: CrashLog.snapshot(this))
        }
        row("📋  Compartir registro del momento", "Si algo se ve raro aunque la app no se haya cerrado.") {
            CrashLog.share(this, CrashLog.snapshot(this))
        }

        // ---------- Acerca de ----------
        col.addView(K.section(this, "ACERCA DE"))
        row("👋  Ver la bienvenida otra vez", null) { startActivity(Intent(this, WelcomeActivity::class.java)) }
        val ver = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?"
        col.addView(K.card(this).apply {
            addView(K.body(this@SettingsActivity, "Kosmofonic $ver").apply { textSize = 17f; setTextColor(K.MARINO) })
            addView(K.hint(this@SettingsActivity,
                "Visualizador: projectM (LGPL 2.1), la reimplementación libre de MilkDrop de Ryan Geiss.\n" +
                "Presets: colección Cream of the Crop y sus autores originales.\n" +
                "Skins clásicos .wsz: propiedad de sus autores; incluidos para uso personal.\n" +
                "Reproductor: AndroidX Media3."))
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
    }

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

    private fun choiceFloat(label: String, key: String, opts: List<Float>, def: Float, fmt: (Float) -> String) {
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
        paint()
    }

    private fun chip(t: TextView, on: Boolean) {
        t.setTextColor(if (on) Color.WHITE else K.MARINO)
        t.background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            if (on) setColor(K.TURQUESA) else { setColor(Color.TRANSPARENT); setStroke(dp(1), K.MARINO) }
        }
    }

    private fun row(label: String, help: String?, onClick: (View) -> Unit) {
        val box = rowBox()
        box.addView(K.body(this, label))
        help?.let { box.addView(K.hint(this, it)) }
        box.setOnClickListener(onClick)
    }

    /** Acciones que necesitan al reproductor (respaldo, etc.): se las regresamos a la pantalla principal. */
    private fun actionRow(label: String, action: String) = row(label, null) {
        setResult(RESULT_OK, Intent().putExtra(EXTRA_ACTION, action))
        finish()
    }

    companion object {
        const val EXTRA_ACTION = "accion"
    }
}
