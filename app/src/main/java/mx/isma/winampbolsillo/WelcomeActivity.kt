package mx.isma.winampbolsillo

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Guía de bienvenida: se muestra la primera vez y desde Ajustes → Ayuda.
 * Un paso por pantalla, con consejos cortos. Se avanza con los botones o deslizando.
 */
class WelcomeActivity : ComponentActivity() {

    private class Tip(val icon: Int?, val text: String)
    private class Page(val eyebrow: String, val title: String, val intro: String, val icon: Int?, val color: Int, val tips: List<Tip>, val note: String? = null)

    private val pages by lazy {
        listOf(
            Page("BIENVENIDA", "Hola, esto es Kosmofonic",
                "Un reproductor para la música de tu celular con el alma de los reproductores de los 2000. " +
                    "Esta guía toma un minuto y te enseña todo lo que hay.",
                null, K.MARINO, listOf(
                    Tip(R.drawable.ic_k_player_play, "Tu música local, sin anuncios. Solo la radio mundial usa internet."),
                    Tip(R.drawable.ic_k_palette, "Ventanas clásicas con skins de los 2000 y ecualizador de 10 bandas."),
                    Tip(R.drawable.ic_k_bolt, "Visuales MilkDrop que bailan al ritmo de lo que escuchas."),
                )),
            Page("PASO 1", "Pon tu música",
                "Lo primero es elegir qué escuchar.",
                R.drawable.ic_k_books, K.TURQUESA, listOf(
                    Tip(R.drawable.ic_k_player_play, "Toca ⏏ (expulsar) en la ventana, o Play cuando la lista esté vacía."),
                    Tip(R.drawable.ic_k_books, "\"Mi música\" muestra todo lo que tienes en el celular por canciones, artistas, álbumes y carpetas, con buscador."),
                    Tip(R.drawable.ic_k_search, "Elige reproducir ya, después de la actual o al final de la lista."),
                    Tip(null, "También puedes elegir canciones sueltas o una carpeta completa, o abrir un archivo desde tu explorador con \"Abrir con → Kosmofonic\"."),
                ),
                "Android te pedirá permiso de \"Música y audio\". Solo sirve para leer tus canciones."),
            Page("PASO 2", "La ventana clásica",
                "Arriba está el reproductor, dibujado con el skin que elijas. Funciona como el original.",
                R.drawable.ic_k_palette, K.TERRACOTA, listOf(
                    Tip(R.drawable.ic_k_player_play, "Anterior, Play, Pausa, Detener y Siguiente, como siempre."),
                    Tip(R.drawable.ic_k_palette, "Toca la barra de título (o el botón Skin de abajo) para cambiar de skin. Trae 67 incluidos y puedes buscarlos por nombre."),
                    Tip(null, "Desliza la barra larga para adelantar la canción. Las pequeñas son volumen y balance."),
                    Tip(null, "Toca el reloj para ver el tiempo restante."),
                    Tip(R.drawable.ic_k_adjustments_horizontal, "EQ abre el ecualizador; toca Presets para ajustes listos como Rock o Pop."),
                )),
            Page("PASO 3", "Tu lista de reproducción",
                "Toca PL en la ventana para abrir la lista.",
                R.drawable.ic_k_layout_sidebar, K.MOSTAZA, listOf(
                    Tip(R.drawable.ic_k_player_play, "Toca una canción para oírla."),
                    Tip(null, "Mantenla presionada para subirla, bajarla, ponerla después de la actual o quitarla."),
                    Tip(null, "+ Agregar suma música al final. − Quitar saca una canción o vacía la lista."),
                    Tip(R.drawable.ic_k_books, "☰ Listas guarda la lista con un nombre y abre las que ya guardaste."),
                    Tip(R.drawable.ic_k_search, "Usa el buscador para encontrar una canción dentro de la lista."),
                ),
                "Kosmofonic recuerda tu lista y en qué parte ibas, aunque cierres la app."),
            Page("PASO 4", "Los visuales MilkDrop",
                "En medio de la pantalla vive el visualizador. Cada animación se llama \"visual\" o preset.",
                R.drawable.ic_k_bolt, K.TURQUESA, listOf(
                    Tip(R.drawable.ic_k_chevron_right, "Toca a la derecha para el siguiente; a la izquierda, el anterior. También puedes deslizar."),
                    Tip(null, "Toca el centro para esconder los botones y verlo completo. Gira el celular para pantalla completa."),
                    Tip(R.drawable.ic_k_lock, "Mantén presionado (o toca el candado) para quedarte con el visual que te gustó."),
                    Tip(R.drawable.ic_k_star, "La estrella lo guarda en tus favoritos."),
                    Tip(R.drawable.ic_k_books, "Toca el nombre del visual para cambiar de colección: Selección Kosmofonic, Cream of the Crop, Todos o Favoritos."),
                )),
            Page("PASO 5", "Conecta otra app",
                "MilkDrop también puede bailar con lo que suena en Spotify, YouTube u otra app.",
                R.drawable.ic_k_headphones, K.TERRACOTA, listOf(
                    Tip(R.drawable.ic_k_headphones, "1. Toca Otra app (los audífonos) en la barra de abajo."),
                    Tip(null, "2. Acepta el permiso de micrófono y el aviso de compartir. Es la única forma que da Android para que una app escuche a otra."),
                    Tip(null, "3. Si te pregunta, elige \"Una sola app\" o \"Pantalla completa\"; las dos funcionan."),
                    Tip(R.drawable.ic_k_player_play, "4. Pon música en la otra app y regresa a Kosmofonic."),
                    Tip(R.drawable.ic_k_x, "Para terminar, toca Detener. Si se corta sola (por ejemplo, al bloquear el celular), vuelve a tocar Otra app."),
                ),
                "El audio no se graba ni se guarda: solo se usa para dibujar. Algunas apps no dejan que otras escuchen su audio; con esas no funcionará."),
            Page("PASO 6", "La barra de abajo",
                "Atajos para el visualizador y tu música.",
                R.drawable.ic_k_adjustments_horizontal, K.MOSTAZA, listOf(
                    Tip(R.drawable.ic_k_adjustments_horizontal, "Calidad: Ultra es la máxima, muy fluida. Ahorro es más ligero; úsalo si tu celular se calienta o se traba."),
                    Tip(R.drawable.ic_k_bolt, "Si ves ⚡ en Calidad, el celular está caliente o con poca batería y MilkDrop se está cuidando solo."),
                    Tip(R.drawable.ic_k_arrows_shuffle, "Azar mezcla los visuales. Cortes los cambia de golpe con los bajos."),
                    Tip(R.drawable.ic_k_moon, "Dormir detiene la música en 15 a 90 minutos, o al terminar la canción, bajando el volumen poco a poco."),
                    Tip(R.drawable.ic_k_settings, "Ajustes: pantalla encendida, volumen parejo, respaldos y esta guía."),
                )),
            Page("PASO 7", "Modo Deck y radio mundial",
                "La misma música con otra pantalla, y emisoras de todo el mundo.",
                R.drawable.ic_k_radio, K.TURQUESA, listOf(
                    Tip(R.drawable.ic_k_deck, "El botón Deck abre una pantalla grande con portada, cola y EQ. Arriba, \"Clásico\" te regresa."),
                    Tip(R.drawable.ic_k_radio, "Radio: explora por lugar, busca por nombre, género o idioma, y guarda favoritas con la estrella."),
                    Tip(R.drawable.ic_k_books, "Mientras suena una emisora tu lista queda guardada. \"Volver a mi música\" la recupera, en pausa."),
                    Tip(null, "La radio usa internet (y datos móviles sin Wi‑Fi). Solo se escuchan transmisiones cifradas (https)."),
                ),
                "El directorio lo mantiene una comunidad: puede haber emisoras caídas o datos incompletos."),
            Page("ÚLTIMO PASO", "¡Listo para sonar!",
                "Una cosa más: Kosmofonic usa una notificación para que la música siga con la pantalla apagada " +
                    "y puedas controlarla desde ahí o desde la pantalla de bloqueo.",
                R.drawable.ic_k_player_play_f, K.MARINO, listOf(
                    Tip(R.drawable.ic_k_settings, "Si algo falla o se ve raro, ve a Ajustes → Reportar un problema y compártelo con quien te pasó la app."),
                    Tip(R.drawable.ic_k_star, "Puedes ver esta guía otra vez en Ajustes → Ayuda."),
                ),
                "Al tocar Empezar, Android te preguntará si permites las notificaciones."),
        )
    }

    private var i = 0
    private lateinit var content: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var progress: LinearLayout
    private lateinit var back: android.widget.Button
    private lateinit var next: android.widget.Button
    private lateinit var skip: TextView

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { finishGuide() }

    private val swipe by lazy {
        GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vX: Float, vY: Float): Boolean {
                val dx = e2.x - (e1?.x ?: e2.x)
                if (kotlin.math.abs(vX) < kotlin.math.abs(vY) * 1.5f || kotlin.math.abs(dx) < dp(60)) return false
                if (dx < 0) goNext() else goBack()
                return true
            }
        })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = K.CREMA
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
        i = savedInstanceState?.getInt("page", 0) ?: 0

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(K.CREMA) }
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            root.setPadding(dp(24) + b.left, dp(12) + b.top, dp(24) + b.right, dp(18) + b.bottom); ins
        }

        // Arriba: avance (franjas con los colores del logo) y "Saltar"
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        progress = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        top.addView(progress, LinearLayout.LayoutParams(0, dp(5), 1f))
        skip = TextView(this).apply {
            text = "Saltar"; textSize = 15f; setTextColor(K.GRIS); setPadding(dp(18), dp(12), dp(2), dp(12))
            setOnClickListener { finishGuide() }
        }
        top.addView(skip)
        root.addView(top, LinearLayout.LayoutParams(-1, -2))

        scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; isFillViewport = true }
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, dp(12)) }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        back = K.button(this, "Atrás", primary = false) { goBack() }
        buttons.addView(back, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(10) })
        next = K.button(this, "Siguiente") { goNext() }
        buttons.addView(next, LinearLayout.LayoutParams(0, -2, 1.6f))
        root.addView(buttons, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        setContentView(root)

        onBackPressedDispatcher.addCallback(this) { if (i > 0) goBack() else finishGuide() }
        show(animate = false)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("page", i)
    }

    // Los gestos para pasar de página funcionan sobre toda la pantalla, aunque el texto se desplace
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        swipe.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    private fun goNext() {
        if (i < pages.lastIndex) { i++; show(animate = true, forward = true) } else start()
    }

    private fun goBack() {
        if (i > 0) { i--; show(animate = true, forward = false) }
    }

    private fun show(animate: Boolean, forward: Boolean = true) {
        val p = pages[i]
        fun fill() {
            content.removeAllViews()
            content.addView(header(p), LinearLayout.LayoutParams(-1, -2))
            content.addView(TextView(this).apply {
                text = p.eyebrow; textSize = 12f; letterSpacing = 0.12f; setTextColor(p.color)
                typeface = android.graphics.Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })
            content.addView(K.title(this, p.title, 25f).apply { gravity = Gravity.CENTER },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
            content.addView(K.body(this, p.intro, 16f).apply { gravity = Gravity.CENTER },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
            if (p.tips.isNotEmpty()) {
                val card = K.card(this)
                p.tips.forEachIndexed { n, t -> card.addView(tipRow(t, p.color), LinearLayout.LayoutParams(-1, -2).apply { if (n > 0) topMargin = dp(12) }) }
                content.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })
            }
            p.note?.let {
                content.addView(K.hint(this, it).apply { gravity = Gravity.CENTER; textSize = 13.5f },
                    LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
            }
            scroll.scrollTo(0, 0)
        }
        paintProgress()
        back.visibility = if (i == 0) android.view.View.INVISIBLE else android.view.View.VISIBLE
        skip.visibility = if (i == pages.lastIndex) android.view.View.INVISIBLE else android.view.View.VISIBLE
        next.text = when (i) { 0 -> "Empezar la guía"; pages.lastIndex -> "Empezar"; else -> "Siguiente" }
        if (!animate) { fill(); return }
        val shift = dp(40).toFloat() * if (forward) 1 else -1
        content.animate().cancel()
        content.animate().alpha(0f).translationX(-shift).setDuration(120).withEndAction {
            fill()
            content.translationX = shift
            content.animate().alpha(1f).translationX(0f).setDuration(200).start()
        }.start()
    }

    /** Ícono del paso en un círculo de color (la primera página lleva el logo). */
    private fun header(p: Page): LinearLayout {
        val box = LinearLayout(this).apply { gravity = Gravity.CENTER }
        if (p.icon == null) {
            box.addView(ImageView(this).apply {
                setImageResource(R.drawable.artwork_default); scaleType = ImageView.ScaleType.CENTER_CROP
                clipToOutline = true
                background = GradientDrawable().apply { cornerRadius = dp(28).toFloat(); setColor(K.PAPEL) }
            }, LinearLayout.LayoutParams(dp(150), dp(150)).apply { topMargin = dp(8) })
        } else {
            box.addView(ImageView(this).apply {
                setImageResource(p.icon)
                imageTintList = ColorStateList.valueOf(Color.WHITE)
                setPadding(dp(24), dp(24), dp(24), dp(24))
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(p.color) }
            }, LinearLayout.LayoutParams(dp(96), dp(96)).apply { topMargin = dp(14) })
        }
        return box
    }

    private fun tipRow(t: Tip, color: Int): LinearLayout {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP }
        val bubble = ImageView(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }
            if (t.icon != null) {
                setImageResource(t.icon); imageTintList = ColorStateList.valueOf(Color.WHITE)
                setPadding(dp(6), dp(6), dp(6), dp(6))
            }
        }
        val size = if (t.icon != null) dp(30) else dp(10)
        row.addView(bubble, LinearLayout.LayoutParams(size, size).apply {
            if (t.icon == null) { marginStart = dp(10); marginEnd = dp(10); topMargin = dp(8) } else topMargin = dp(1)
        })
        row.addView(K.body(this, t.text, 15f), LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(12) })
        return row
    }

    private fun paintProgress() {
        val colors = listOf(K.MOSTAZA, K.TERRACOTA, K.MARINO, K.TURQUESA)
        progress.removeAllViews()
        pages.indices.forEach { n ->
            progress.addView(android.view.View(this).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(3).toFloat()
                    setColor(if (n <= i) colors[n % colors.size] else Color.rgb(222, 218, 208))
                }
            }, LinearLayout.LayoutParams(0, -1, 1f).apply { if (n > 0) marginStart = dp(4) })
        }
    }

    /** Último paso: pedir el permiso de notificaciones (si hace falta) y cerrar la guía. */
    private fun start() {
        val need = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (need) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else finishGuide()
    }

    private fun finishGuide() {
        getSharedPreferences("winamp", MODE_PRIVATE).edit().putInt(KEY, GUIDE_VERSION).apply()
        finish()
    }

    private fun dp(v: Int) = K.dp(this, v)

    companion object {
        /**
         * Versión de la guía. Al cambiar la guía se sube este número y se vuelve a mostrar una vez,
         * aunque ya se hubiera visto la anterior (o Android la haya marcado vista al restaurar un respaldo).
         * 1 = guía corta original (marcada con "welcomeDone"); 2 = guía completa de 8 pasos.
         */
        const val GUIDE_VERSION = 2
        private const val KEY = "welcomeVersion"

        fun isDone(prefs: android.content.SharedPreferences) = prefs.getInt(KEY, 0) >= GUIDE_VERSION
    }
}
