package mx.isma.winampbolsillo

import android.os.Bundle
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/** Bienvenida corta la primera vez: qué es Kosmofonic y los gestos que no son obvios. */
class WelcomeActivity : ComponentActivity() {

    private data class Page(val title: String, val text: String)

    private val pages = listOf(
        Page("Bienvenido a Kosmofonic",
            "Tu música local con el alma de los reproductores de los 2000: skins clásicos, ecualizador de 10 bandas " +
            "y el visualizador MilkDrop con miles de presets."),
        Page("La ventana clásica",
            "Arriba está la ventana del reproductor, dibujada con el skin que elijas.\n\n" +
            "• Toca la barra de título para cambiar de skin.\n" +
            "• Toca el reloj para ver el tiempo restante.\n" +
            "• EQ abre el ecualizador y PL tu lista de reproducción.\n" +
            "• ⏏ abre canciones del celular."),
        Page("El visualizador",
            "En medio vive MilkDrop.\n\n" +
            "• Toca a la derecha: siguiente preset. A la izquierda: anterior.\n" +
            "• Toca el centro: oculta los controles y queda solo el visual.\n" +
            "• Mantén presionado: bloquea el preset que te gustó.\n" +
            "• La estrella lo guarda en tus favoritos."),
        Page("Música de otras apps",
            "Con el botón Otra app (los audífonos), MilkDrop también dibuja lo que suena en Spotify o YouTube. " +
            "Android te pedirá permiso para \"compartir\" el audio; no se graba ni se guarda.\n\n" +
            "En Ajustes (el engrane) puedes respaldar tu configuración, ajustar la batería y ver esta guía otra vez."),
    )
    private var i = 0
    private lateinit var title: TextView
    private lateinit var text: TextView
    private lateinit var dots: TextView
    private lateinit var next: android.widget.Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = K.CREMA
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(K.CREMA); gravity = Gravity.CENTER_HORIZONTAL }
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars())
            root.setPadding(dp(28) + b.left, dp(24) + b.top, dp(28) + b.right, dp(24) + b.bottom); ins
        }
        root.addView(ImageView(this).apply {
            setImageResource(R.drawable.artwork_default); scaleType = ImageView.ScaleType.CENTER_CROP
        }, LinearLayout.LayoutParams(dp(180), dp(180)).apply { topMargin = dp(12) })
        title = K.title(this, "").apply { gravity = Gravity.CENTER }
        root.addView(title, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })
        text = K.body(this, "", 17f)
        root.addView(text, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(16) })
        dots = TextView(this).apply { gravity = Gravity.CENTER; textSize = 18f; setTextColor(K.TERRACOTA) }
        root.addView(dots, LinearLayout.LayoutParams(-1, -2))
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(K.button(this, "Saltar", primary = false) { done() }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(10) })
        next = K.button(this, "Siguiente") { if (i < pages.lastIndex) { i++; show() } else done() }
        buttons.addView(next, LinearLayout.LayoutParams(0, -2, 1.4f))
        root.addView(buttons, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        setContentView(root)
        show()
    }

    private fun show() {
        title.text = pages[i].title
        text.text = pages[i].text
        dots.text = pages.indices.joinToString("  ") { if (it == i) "●" else "○" }
        next.text = if (i == pages.lastIndex) "Empezar" else "Siguiente"
    }

    private fun done() {
        getSharedPreferences("winamp", MODE_PRIVATE).edit().putBoolean("welcomeDone", true).apply()
        finish()
    }

    private fun dp(v: Int) = K.dp(this, v)
}
