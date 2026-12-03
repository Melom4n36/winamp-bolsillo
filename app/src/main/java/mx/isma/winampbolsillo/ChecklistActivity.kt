package mx.isma.winampbolsillo

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Lista de verificación para probar cada compilación en el celular real.
 * Se guarda por versión y se copia como texto para pegarla en el chat.
 */
class ChecklistActivity : ComponentActivity() {

    private val items = listOf(
        // ---- Arreglos que faltan por confirmar ----
        "ARREGLO · Pon una canción, adelántala a la mitad, pausa y quítala de recientes. Al volver y dar Play sigue desde la mitad (no desde 0)",
        "ARREGLO · Presets al azar: 10 min sin bloquear; no se repite ninguno",
        "ARREGLO · Pausa una canción y reinicia el celular sin abrir Kosmofonic: ¿aparece su tarjeta en el centro de control y suena al darle ▶? (si no, ¿aparece la de Spotify?)",
        // ---- Biblioteca ----
        "BIBLIOTECA · PL → + → 📚 Biblioteca: pide \"Música y audio\"; al aceptar, ¿aparece tu música (también la de Download)? ¿cuántos segundos tarda en abrir?",
        "BIBLIOTECA · Artistas, Álbumes y Carpetas agrupan bien; un álbum sale en orden de pista",
        "BIBLIOTECA · Buscar sin acentos encuentra; tocar una canción suena esa y siguen las de esa lista",
        "BIBLIOTECA · Las portadas aparecen al desplazarte, sin trabarse; las que no tienen quedan en gris",
        "BIBLIOTECA · Mantener presionada: \"Reproducir después\" la pone justo después de la actual; \"Sumar\" al final",
        "BIBLIOTECA · Carpetas → tu carpeta → Reproducir todo → guárdala como lista nueva en la PL (tu #18)",
        "BIBLIOTECA · Con la biblioteca abierta, descarga o copia una canción nueva: aparece sola en unos segundos",
        "BIBLIOTECA · Cierra la app y vuelve: la lista guardada sigue sonando, y Ajustes → Permisos no la cuenta como sin acceso",
        // ---- MilkDrop ----
        "REACCIÓN · Ajustes → Reacción al ritmo en \"Mucha\": con la misma canción y preset, ¿se mueve más con los golpes que en \"Normal\"? ¿Algún preset se ve peor?",
        "MilkDrop: dos toques rápidos a la derecha avanzan dos presets, sin esperar",
        // ---- Pendientes de antes ----
        "PENDIENTE · Renombra una canción de tu lista con el explorador: la salta con aviso y queda marcada con ⚠",
        "PENDIENTE · 🎧 Otra app (botón de captura): sal de Kosmofonic; la notificación dice \"en pausa\"; al volver, MilkDrop retoma solo",
        // ---- Que nada se haya roto ----
        "Al instalar encima: abre sin pedir reconectar y suena tu lista",
        "Skin a la vista con música: el espectro, el tiempo y el título se mueven normal; EQ, PL, SHUF y REP se distinguen",
        "Respaldar → Restaurar → la lista en curso sigue ahí y suena",
        "Pausa, siguiente, anterior, posición y volumen desde la ventana",
        "Con la pantalla apagada sigue sonando; controles en el bloqueo y en los audífonos",
        "Al desconectar audífonos, la música se pausa",
        "PL: tocar, mover, quitar, guardar y buscar sin acentos",
        "EQ: un preset se nota; ON lo apaga",
        "Cambiar de skin y de colección de presets; marcar un favorito",
        "Horizontal: MilkDrop completo y la barra flotante aparece y se esconde",
        "Temporizador (luna): baja el volumen poco a poco y se detiene",
        "Ajustes → \"Simular un cierre de MilkDrop\": al reabrir ofrece un reporte",
    )
    private val states = arrayOf("—", "✓", "✗")
    private val prefs by lazy { getSharedPreferences("checklist", MODE_PRIVATE) }
    private val version by lazy { runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = K.CREMA
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
        val scroll = ScrollView(this).apply { setBackgroundColor(K.CREMA) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(col)
        setContentView(scroll)
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { _, ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars())
            col.setPadding(dp(20) + b.left, dp(16) + b.top, dp(20) + b.right, dp(24) + b.bottom); ins
        }
        col.addView(K.title(this, "Verificación $version", 22f))
        col.addView(K.hint(this, "Toca cada punto para marcarlo: — sin probar, ✓ bien, ✗ falla. Escribe una nota si algo falla."))
        col.addView(K.stripes(this), LinearLayout.LayoutParams(-1, dp(6)).apply { topMargin = dp(12); bottomMargin = dp(6) })

        items.forEachIndexed { i, label ->
            val card = K.card(this)
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val mark = TextView(this).apply { textSize = 20f; gravity = Gravity.CENTER; minWidth = dp(40) }
            fun paint() {
                val s = prefs.getInt(key(i), 0)
                mark.text = states[s]
                mark.setTextColor(when (s) { 1 -> K.TURQUESA; 2 -> K.TERRACOTA; else -> K.GRIS })
            }
            line.addView(mark)
            line.addView(K.body(this, "${i + 1}. $label", 15f), LinearLayout.LayoutParams(0, -2, 1f))
            card.addView(line)
            val note = EditText(this).apply {
                hint = "Nota (opcional)"; textSize = 14f; setText(prefs.getString(key(i) + "_n", ""))
                setTextColor(K.TINTA); setHintTextColor(K.GRIS); background = null
                setOnFocusChangeListener { _, has -> if (!has) prefs.edit().putString(key(i) + "_n", text.toString()).apply() }
            }
            card.addView(note)
            card.setOnClickListener { prefs.edit().putInt(key(i), (prefs.getInt(key(i), 0) + 1) % 3).apply(); paint() }
            line.setOnClickListener { card.performClick() }
            paint()
            col.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            notes.add(note)
        }

        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        bar.addView(K.button(this, "Borrar marcas", primary = false) { clear(); recreate() }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(10) })
        bar.addView(K.button(this, "Copiar resultado") { copy() }, LinearLayout.LayoutParams(0, -2, 1.3f))
        col.addView(bar, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })
    }

    private val notes = ArrayList<EditText>()
    private fun key(i: Int) = "v${version}_$i"

    private fun saveNotes() = notes.forEachIndexed { i, n -> prefs.edit().putString(key(i) + "_n", n.text.toString()).apply() }

    override fun onPause() { saveNotes(); super.onPause() }

    private fun clear() {
        val e = prefs.edit()
        items.indices.forEach { e.remove(key(it)); e.remove(key(it) + "_n") }
        e.apply()
    }

    private fun copy() {
        saveNotes()
        val sb = StringBuilder(CrashLog.header(this)).append("\nVerificación:\n")
        items.forEachIndexed { i, label ->
            val n = prefs.getString(key(i) + "_n", "").orEmpty()
            sb.append("${states[prefs.getInt(key(i), 0)]} ${i + 1}. $label").append(if (n.isNotBlank()) " — $n" else "").append('\n')
        }
        val crashes = CrashLog.pending(this).size
        sb.append("\nCierres inesperados registrados: $crashes\n")
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Verificación Kosmofonic", sb))
        Toast.makeText(this, "Copiado: pégalo en el chat", Toast.LENGTH_SHORT).show()
    }

    private fun dp(v: Int) = K.dp(this, v)

}
