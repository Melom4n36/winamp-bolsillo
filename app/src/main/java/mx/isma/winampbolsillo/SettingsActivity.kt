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
        choiceFloat("Reacción al ritmo", "beatBoost", listOf(0f, 0.6f, 1.2f), 0f,
            "Exagera los golpes de la música solo para MilkDrop (no cambia lo que escuchas). " +
                "Úsalo si los presets se ven flojos con música muy comprimida.") {
            when (it) { 0f -> "Normal"; 0.6f -> "Más"; else -> "Mucha" }
        }
        switch("Cortes al ritmo", "Cambia de preset de golpe en los bajos fuertes, como el MilkDrop original.", "hardCuts", false)
        switch("Presets al azar", "Si lo apagas, avanzan en orden alfabético.", "shuffle", true)
        switch("Ahorro automático", "Si el celular está en ahorro de batería, por debajo del 15 % o tibio, MilkDrop baja a 30 cps " +
            "sin perder resolución. Solo si se calienta de verdad baja a Ahorro, para protegerlo. Vuelve solo cuando pasa; " +
            "mientras actúa, el botón de calidad muestra ⚡.", "autoSaver", true)

        // ---------- Reproductor ----------
        col.addView(K.section(this, "REPRODUCTOR"))
        switch("Mantener la pantalla encendida", "Solo mientras suena música y la app está abierta.", "keepScreen", true)
        switch("Mostrar tiempo restante", "En la ventana principal (también se cambia tocando el reloj).", "remaining", false)
        choice("Volumen parejo entre canciones", "rgMode",
            listOf("OFF" to "Apagado", "TRACK" to "Por canción", "ALBUM" to "Por álbum"), "TRACK",
            "Usa las etiquetas ReplayGain que guardan foobar2000, Mp3tag o Picard para que ninguna canción suene " +
            "mucho más fuerte que otra. \"Por álbum\" respeta las diferencias dentro de un disco. " +
            "Las canciones sin etiqueta suenan igual que siempre.\n" + rgStatus())
        switch("Detener la música al quitarla de recientes", "Si lo apagas, sigue sonando hasta que la detengas desde la notificación, como Spotify.", "stopOnSwipe", true)

        // ---------- Datos ----------
        col.addView(K.section(this, "TUS DATOS"))
        actionRow("💾  Respaldar configuración", "backup")
        actionRow("📥  Restaurar un respaldo", "restore")
        actionRow("🔗  Reconectar música de mis listas", "reconnect")
        row("🔐  Permisos de acceso a tu música", runCatching { Permisos.texto(Permisos.revisar(this)) }.getOrDefault("No pude revisarlos.")) { }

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
        if (n > 0) row("🗑  Borrar reportes ya revisados", "Para que el contador solo muestre cierres nuevos.") {
            android.app.AlertDialog.Builder(this).setTitle("Borrar ${n} reporte(s)")
                .setMessage("Solo bórralos si ya me los compartiste o eran pruebas.")
                .setPositiveButton("Borrar") { _, _ -> CrashLog.clear(this); recreate() }
                .setNegativeButton("Cancelar", null).show()
        }
        meterRow()
        col.addView(K.section(this, "LABORATORIO DE ALTA"))
        col.addView(K.hint(this, "Para que Alta gaste menos sin que se note: bloquea un preset que te guste (candado), cambia una opción a la vez " +
            "y compara con tus ojos. Lo que no notes es ahorro gratis. Luego confirma con el medidor de consumo.").apply {
            setPadding(dp(4), 0, dp(4), dp(8))
        })
        choice("Cuadros por segundo", "altaFps", listOf("60" to "60", "45" to "45", "30" to "30"), "60",
            "Fluidez del movimiento. 30 hace la mitad de trabajo que 60.")
        choice("Malla de deformación", "altaMesh", listOf("64x48" to "Fina", "48x36" to "Media", "32x24" to "Ligera"), "64x48",
            "Cuadrícula con la que MilkDrop dobla la imagen; la calcula el procesador. Fina 64×48 · Media 48×36 · Ligera 32×24.")
        choice("Resolución", "altaScale", listOf("85" to "85 %", "75" to "75 %", "65" to "65 %"), "75",
            "Porcentaje de la resolución de la pantalla con que se dibuja. 65 % hace 25 % menos trabajo que 75 %.")
        switch("Mostrar medidas sobre MilkDrop", "Cuadros por segundo reales, tiempo de cada cuadro y cuánto tarda cada cambio de preset. " +
            "Los cambios de preset de más de 150 ms quedan anotados en el registro.", "labStats", false)
        row("💥  Simular un cierre de MilkDrop", "Prueba que los cierres dentro de MilkDrop (C++) queden registrados. " +
            "La app se cerrará; al abrirla de nuevo debe ofrecerte el reporte.") {
            android.app.AlertDialog.Builder(this)
                .setTitle("Simular un cierre")
                .setMessage("Kosmofonic se cerrará de golpe, como si MilkDrop fallara. Ábrela otra vez y debería ofrecerte el reporte.")
                .setPositiveButton("Cerrar ahora") { _, _ -> ProjectM.nCrashForTest() }
                .setNegativeButton("Cancelar", null)
                .show()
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

    private fun rgStatus(): String {
        val db = ReplayGain.appliedDb
        return when {
            ReplayGain.mode == ReplayGain.Mode.OFF -> "Ahora: apagado."
            db != null -> "Canción actual: ${if (db >= 0) "+" else "−"}${"%.1f".format(kotlin.math.abs(db))} dB (${ReplayGain.appliedFrom})."
            ReplayGain.appliedFrom.isNotEmpty() -> "Canción actual: sin etiqueta, suena igual."
            else -> "Pon una canción para ver qué ajuste recibe."
        }
    }

    // ---------- Medidor de consumo ----------
    // Mide cuánto baja la batería del celular entero en un rato de uso. No es exacto al
    // decimal (Android da la batería en % enteros), por eso pide al menos 15 minutos.
    private fun meterRow() {
        val box = rowBox()
        box.addView(K.body(this, "🔋  Medidor de consumo"))
        val info = K.hint(this, "")
        box.addView(info)
        fun paint() { info.text = meterText() }
        box.setOnClickListener {
            val bm = getSystemService(android.os.BatteryManager::class.java)
            if (bm.isCharging) { android.widget.Toast.makeText(this, "Desconecta el cargador para medir", android.widget.Toast.LENGTH_SHORT).show(); return@setOnClickListener }
            prefs.edit()
                .putLong("meterStart", android.os.SystemClock.elapsedRealtime())
                .putInt("meterLevel", bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY))
                .putString("meterSetup", setupLabel())
                .putLong("meterFgMs", 0L)
                .apply()
            paint()
            android.widget.Toast.makeText(this, "Medición iniciada. Usa Kosmofonic y vuelve aquí en 20–30 min", android.widget.Toast.LENGTH_LONG).show()
        }
        paint()
    }

    private fun setupLabel(): String {
        if (!prefs.getBoolean("showViz", true)) return "MilkDrop apagado"
        val q = prefs.getString("quality", "NORMAL")!!.lowercase().replaceFirstChar { it.uppercase() }
        return "MilkDrop en $q"
    }

    private fun meterText(): String {
        val start = prefs.getLong("meterStart", 0L)
        val now = android.os.SystemClock.elapsedRealtime()
        if (start == 0L || start > now) return "Toca para empezar a medir. Desconecta el cargador, usa solo Kosmofonic 20–30 min " +
            "con el brillo de siempre y vuelve aquí. Mide la batería de todo el celular en ese rato."
        val bm = getSystemService(android.os.BatteryManager::class.java)
        val level = bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val used = prefs.getInt("meterLevel", level) - level
        val min = (now - start) / 60_000.0
        val setup = prefs.getString("meterSetup", "") ?: ""
        // Cuánto de la medición estuvo Kosmofonic a la vista (MilkDrop solo dibuja entonces)
        val fgMin = prefs.getLong("meterFgMs", 0L) / 60_000.0
        val fgNote = "\nKosmofonic a la vista: ${"%.0f".format(fgMin)} de ${"%.0f".format(min)} min" +
            if (min >= 15 && fgMin < min * 0.8) ". Ojo: mide sobre todo el celular en segundo plano, no a MilkDrop." else "."
        val changed = if (setup != setupLabel()) "\n⚠ Empezó con $setup y ahora está en ${setupLabel()}: la cifra mezcla ambos." else ""
        return when {
            bm.isCharging -> "Está cargando: la medición no vale. Desconéctalo y toca para empezar de nuevo."
            used < 0 -> "Se cargó durante la medición. Toca para empezar de nuevo."
            min < 15 -> "Midiendo ($setup): ${"%.0f".format(min)} min, bajó $used %. Espera al menos 15 min para una cifra útil.$changed$fgNote"
            else -> "$setup: bajó $used % en ${"%.0f".format(min)} min ≈ ${"%.1f".format(used * 60 / min)} % por hora.$changed$fgNote\nToca para empezar otra medición."
        }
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
