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
 * Quien ya la completó no la vuelve a ver sola aunque cambien sus textos: solo subir [GUIDE_VERSION] la repite.
 * Un paso por pantalla, con consejos cortos. Se avanza con los botones o deslizando.
 */
class WelcomeActivity : ComponentActivity() {

    private class Tip(val icon: Int?, val text: String)
    private class Page(val eyebrow: String, val title: String, val intro: String, val icon: Int?, val color: Int, val tips: List<Tip>, val note: String? = null)

    private val pages by lazy {
        listOf(
            Page("BIENVENIDA", "Hola, esto es Kosmofonic",
                "Un reproductor para la música de tu celular con el aire de los reproductores de los 2000. Tiene dos pantallas para la misma música.",
                null, K.MARINO, listOf(
                    Tip(R.drawable.ic_k_palette, "Clásico: la ventana con skins, la lista y los visuales MilkDrop."),
                    Tip(R.drawable.ic_k_deck, "Deck: una pantalla grande con portada, controles y accesos directos. Cambia con los botones Deck y Clásico; la música no se corta."),
                )),
            Page("PASO 1", "Pon tu música",
                "Elige qué escuchar desde donde te acomode.",
                R.drawable.ic_k_books, K.TURQUESA, listOf(
                    Tip(R.drawable.ic_k_books, "Mi música: tus canciones por artista, álbum y carpeta, con buscador. En Deck es el botón Biblioteca."),
                    Tip(null, "Archivos sueltos o una carpeta completa: toca ⏏ en Clásico, o Play si la lista está vacía."),
                    Tip(null, "Desde tu explorador de archivos: «Abrir con → Kosmofonic». Eso reemplaza la lista actual."),
                ),
                "Para «Mi música», Android pide permiso de «Música y audio»: solo sirve para leer tus canciones."),
            Page("PASO 2", "La ventana clásica",
                "Arriba está el reproductor, dibujado con la skin que elijas.",
                R.drawable.ic_k_player_play, K.TERRACOTA, listOf(
                    Tip(R.drawable.ic_k_player_play, "Anterior, Play, Pausa, Detener y Siguiente."),
                    Tip(null, "La barra larga adelanta la canción; las cortas son volumen y balance. Toca el reloj para ver el tiempo que falta."),
                    Tip(R.drawable.ic_k_adjustments_horizontal, "La barra de abajo tiene Ajustes, Otra app, Radio, Skin, calidad, presets y temporizador para dormir."),
                )),
            Page("PASO 3", "Cola no es lo mismo que playlist",
                "La cola es lo que está sonando ahora. Una playlist es una lista guardada con nombre.",
                R.drawable.ic_k_list, K.MOSTAZA, listOf(
                    Tip(R.drawable.ic_k_list, "Ver la cola: PL en Clásico, o Cola en Deck. Toca una canción para oírla; mantenla presionada (o usa sus tres puntos en Deck) para moverla o quitarla."),
                    Tip(R.drawable.ic_k_books, "Puedes sumar canciones después de la actual o al final. Vaciar la cola pide confirmación."),
                    Tip(R.drawable.ic_k_star, "Favoritas: la estrella en Deck, o mantén presionada una canción de la cola. Se guardan en la playlist «★ Favoritas»."),
                    Tip(R.drawable.ic_k_deck, "Para conservar la cola: ☰ Listas → Guardar la cola actual (en Deck: Cola → Guardar)."),
                ),
                "Kosmofonic recuerda la cola y dónde ibas, aunque cierres la app."),
            Page("PASO 4", "Tus playlists",
                "En Mis playlists (☰ Listas en Clásico, Playlists en Deck) nada cambia lo que suena hasta que tú lo pidas.",
                R.drawable.ic_k_books, K.TURQUESA, listOf(
                    Tip(null, "Crea una, ábrela para añadir, quitar u ordenar canciones, y usa Deshacer o Rehacer mientras sigas en el editor."),
                    Tip(null, "Su menú permite reproducir, sumar a la cola, renombrar, borrar, y exportar en .m3u8 o CSV. También puedes importar listas .m3u o CSV."),
                    Tip(R.drawable.ic_k_search, "Si moviste tu música: Ajustes → Reconectar música. Te propone archivos y tú confirmas cada canción; nada se cambia solo."),
                )),
            Page("PASO 5", "Skins y ecualizador",
                "Cambian el aspecto y el sonido, y se conservan al pasar de Clásico a Deck.",
                R.drawable.ic_k_palette, K.TERRACOTA, listOf(
                    Tip(R.drawable.ic_k_palette, "Toca Skin (o la barra de título). Hay 67 incluidas, la base y las que importes en .wsz. Marca tus preferidas con la estrella y fíltralas en Favoritas."),
                    Tip(R.drawable.ic_k_adjustments_horizontal, "Abre EQ y toca ON para activarlo: apagado, no cambia el sonido."),
                    Tip(null, "PRESETS ofrece ajustes listos. En Deck, el botón EQ abre el mismo ecualizador."),
                )),
            Page("PASO 6", "Visualizador MilkDrop",
                "Dibujos que se mueven con la música. Cada uno es un «preset».",
                R.drawable.ic_k_bolt, K.TURQUESA, listOf(
                    Tip(R.drawable.ic_k_chevron_right, "Toca a la derecha o izquierda, o desliza, para cambiar. En Clásico, toca el centro para verlo completo."),
                    Tip(R.drawable.ic_k_star, "La estrella guarda el preset en favoritos; el candado evita que cambie solo."),
                    Tip(R.drawable.ic_k_books, "Toca su nombre para elegir colección. En Deck, usa Visualizador y el menú de tres puntos."),
                ),
                "Si el celular se calienta o se traba, elige la calidad Ahorro."),
            Page("PASO 7", "Visualizar otra app",
                "MilkDrop puede intentar dibujar lo que suena en YouTube, Spotify u otra app (Android 10 o más reciente).",
                R.drawable.ic_k_headphones, K.TERRACOTA, listOf(
                    Tip(R.drawable.ic_k_headphones, "Toca Otra app, acepta los permisos de Android, pon música en la otra app y regresa. Toca Detener para terminar."),
                    Tip(null, "Depende de Android y de la app de origen: algunas no dejan capturar su audio. Con Spotify la señal puede ser solo parcial, incluir otros sonidos del celular o no llegar."),
                    Tip(null, "Mantén presionado Otra app o Detener para ver si está llegando señal. No graba ni reconoce canciones."),
                )),
            Page("PASO 8", "Radio mundial",
                "Emisoras de un directorio que mantiene su comunidad (Radio Browser).",
                R.drawable.ic_k_radio, K.MOSTAZA, listOf(
                    Tip(R.drawable.ic_k_radio, "Toca Radio y busca por lugar (en lista o sobre el mapa), nombre, género o idioma. Guarda emisoras con la estrella."),
                    Tip(R.drawable.ic_k_books, "Tu cola queda guardada. «Volver a mi música» (o «Mi música» en la pantalla de radio) la recupera en pausa."),
                    Tip(null, "Necesita internet y gasta datos sin Wi‑Fi. Solo transmisiones https; una emisora puede estar caída o no abrir."),
                )),
            Page("PASO 9", "Respalda antes de cambios grandes",
                "Antes de cambiar de celular, borrar la app o reorganizar tus listas.",
                R.drawable.ic_k_settings, K.TURQUESA, listOf(
                    Tip(R.drawable.ic_k_settings, "Ajustes → Respaldar configuración guarda listas, favoritos, ecualizador, ajustes y lo que hayas importado."),
                    Tip(null, "Ajustes → Restaurar un respaldo lo recupera. Lee los avisos: ahí se dice si algo quedó fuera."),
                    Tip(null, "El respaldo no incluye tus archivos de música: consérvalos aparte."),
                    Tip(null, "Si algo no se puede leer: Ajustes → Archivos con problemas lo conserva, lo exporta y explica qué se puede recuperar."),
                )),
            Page("ÚLTIMO PASO", "¡Listo para sonar!",
                "La notificación permite que la música siga con la pantalla apagada y controlarla desde ahí.",
                R.drawable.ic_k_player_play_f, K.MARINO, listOf(
                    Tip(R.drawable.ic_k_star, "Puedes ver esta guía otra vez en Ajustes → Ayuda → Ver la guía de bienvenida."),
                    Tip(R.drawable.ic_k_settings, "Si algo falla, usa Ajustes → Reportar un problema."),
                ),
                if (ReglasBienvenida.pedirPermiso(yaVista, pideNotificaciones())) "Al tocar Empezar, Android te preguntará si permites las notificaciones." else null),
        )
    }

    private var i = 0
    private lateinit var content: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var progress: LinearLayout
    private lateinit var back: android.widget.Button
    private lateinit var next: android.widget.Button
    private lateinit var skip: android.widget.Button
    private var yaVista = false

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
        yaVista = isDone(getSharedPreferences("winamp", MODE_PRIVATE))
        i = (savedInstanceState?.getInt("page", 0) ?: 0).coerceIn(0, pages.lastIndex)

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(K.CREMA) }
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            root.setPadding(dp(24) + b.left, dp(12) + b.top, dp(24) + b.right, dp(18) + b.bottom); ins
        }

        // Arriba: avance (franjas con los colores del logo) y "Saltar"
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        progress = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        top.addView(progress, LinearLayout.LayoutParams(0, dp(5), 1f))
        skip = android.widget.Button(this, null, android.R.attr.borderlessButtonStyle).apply {
            // Quien ya la vio solo la está consultando: «Cerrar».
            text = if (yaVista) "Cerrar" else "Saltar"
            isAllCaps = false; textSize = 15f; setTextColor(K.GRIS); minWidth = 0; minimumWidth = dp(48)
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
            content.addView(K.title(this, p.title, 25f).apply { gravity = Gravity.CENTER; if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true },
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
            // TalkBack anuncia la página nueva.
            if (Build.VERSION.SDK_INT >= 28) scroll.accessibilityPaneTitle = "Página ${i + 1} de ${pages.size}: ${p.title}"
        }
        paintProgress()
        progress.contentDescription = "Página ${i + 1} de ${pages.size}"
        back.visibility = if (i == 0) android.view.View.INVISIBLE else android.view.View.VISIBLE
        skip.visibility = if (i == pages.lastIndex) android.view.View.INVISIBLE else android.view.View.VISIBLE
        next.text = when (i) { 0 -> "Empezar la guía"; pages.lastIndex -> ReglasBienvenida.botonFinal(yaVista); else -> "Siguiente" }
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

    private fun pideNotificaciones() = Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    /** Último paso: pedir el permiso de notificaciones (si hace falta) y cerrar la guía. */
    private fun start() {
        if (ReglasBienvenida.pedirPermiso(yaVista, pideNotificaciones())) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else finishGuide()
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
         * 1 = guía corta original (marcada con "welcomeDone"); 2 = guía completa. Los textos actualizados conservan el 2.
         */
        const val GUIDE_VERSION = 2
        private const val KEY = "welcomeVersion"

        fun isDone(prefs: android.content.SharedPreferences) = prefs.getInt(KEY, 0) >= GUIDE_VERSION
    }
}
