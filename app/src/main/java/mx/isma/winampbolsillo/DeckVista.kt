package mx.isma.winampbolsillo

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView

/** Lo que la pantalla principal le cuenta a Deck en cada refresco. Deck no guarda estado de reproducción propio. */
class EstadoVistaDeck(
    val titulo: String,
    val favorita: Boolean = false,
    val artista: String?,
    val album: String?,
    val estado: String,
    val progreso: ProgresoDeck,
    val hayCancion: Boolean,
    val sonando: Boolean,
    val enVivo: Boolean,
    val azar: Boolean,
    val repetir: Boolean,
    val volumen: Float,
    val eq: String,
    val escena: EscenaDeck,
    val hayVisual: Boolean,
)

/**
 * Las piezas del modo Deck (cabecera y controles). El escenario (portada o visualizador) es el mismo hueco donde ya
 * vive MilkDrop, para no crear un segundo motor: la pantalla principal coloca estas piezas alrededor de él.
 */
class DeckVista(private val context: Context, private val host: Host) {

    interface Host {
        fun anterior()
        fun playPausa()
        fun siguiente()
        fun azar()
        fun repetir()
        /** Devuelve una marca de la canción que suena al empezar a arrastrar; [buscar] solo actúa si no cambió. */
        fun marcaDeCancion(): String?
        fun buscar(fraccion: Float, marca: String?)
        fun volumen(v: Float)
        fun modoClasico()
        fun escena()
        fun cola()
        fun biblioteca()
        fun playlists()
        fun ecualizador()
        fun mas(ancla: View)
        fun radio()
        fun favorita()
        fun volverAMiMusica()
    }

    val cabecera: View
    val controles: View

    private lateinit var titulo: TextView
    private lateinit var artista: TextView
    private lateinit var album: TextView
    private lateinit var estado: TextView
    private lateinit var barra: SeekBar
    private lateinit var transcurrido: TextView
    private lateinit var total: TextView
    private lateinit var anterior: BarButton
    private lateinit var siguiente: BarButton
    private lateinit var azar: BarButton
    private lateinit var repetir: BarButton
    private lateinit var play: ImageView
    private lateinit var volumen: SeekBar
    private lateinit var eq: BarButton
    private lateinit var escena: BarButton
    private lateinit var volver: Button
    private lateinit var estrella: ImageView
    private var arrastrando = false
    private var marca: String? = null
    private var arrastrandoVolumen = false

    private fun dp(v: Int) = (v * context.resources.displayMetrics.density).toInt()

    init {
        cabecera = crearCabecera()
        controles = crearControles()
    }

    private fun texto(tam: Float, color: Int, negrita: Boolean = false, lineas: Int = 1) = TextView(context).apply {
        textSize = tam; setTextColor(color); gravity = Gravity.CENTER
        maxLines = lineas; ellipsize = TextUtils.TruncateAt.END
        if (negrita) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    private fun segmento(etiqueta: String, elegido: Boolean, alTocar: () -> Unit) = Button(context).apply {
        text = etiqueta; isAllCaps = false; textSize = 14f; stateListAnimator = null
        minHeight = dp(48); minimumHeight = dp(48); minWidth = dp(88); minimumWidth = dp(88)
        setTextColor(if (elegido) Bar.FONDO else K.CREMA)
        background = RippleDrawable(ColorStateList.valueOf(Color.argb(60, 255, 255, 255)),
            GradientDrawable().apply { cornerRadius = dp(24).toFloat(); setColor(if (elegido) K.CREMA else Color.TRANSPARENT) }, null)
        isSelected = elegido
        contentDescription = if (elegido) "Modo $etiqueta, seleccionado" else "Cambiar a modo $etiqueta"
        setOnClickListener { alTocar() }
    }

    private fun boton(icono: Int, etiqueta: String, accent: Int = K.TURQUESA, alTocar: (View) -> Unit) =
        BarButton(context, icono, etiqueta, accent).apply { setOnClickListener(alTocar) }

    private fun crearCabecera(): View {
        val fila = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val selector = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply { cornerRadius = dp(24).toFloat(); setColor(Bar.FONDO_ALTO) }
        }
        selector.addView(segmento("Clásico", false) { host.modoClasico() })
        selector.addView(segmento("Deck", true) {})
        fila.addView(selector)
        fila.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        estrella = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER
            isClickable = true; isFocusable = true
            setOnClickListener { host.favorita() }
        }
        fila.addView(estrella, LinearLayout.LayoutParams(dp(48), dp(48)))
        fila.addView(boton(R.drawable.ic_k_radio, "Radio") { host.radio() }.apply { contentDescription = "Radio mundial" },
            LinearLayout.LayoutParams(dp(56), dp(48)))
        fila.addView(boton(R.drawable.ic_k_dots, "") { host.mas(it) }.apply { contentDescription = "Más opciones" },
            LinearLayout.LayoutParams(dp(48), dp(48)))
        return fila
    }

    private fun crearControles(): View {
        val c = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(6), dp(16), dp(8)) }
        fun fila(vararg hijos: Pair<View, LinearLayout.LayoutParams>) = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            hijos.forEach { (v, p) -> addView(v, p) }
        }
        fun ancho() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        fun reparto() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

        titulo = texto(22f, K.CREMA, negrita = true, lineas = 2)
        artista = texto(16f, K.MOSTAZA)
        album = texto(13f, Bar.ETIQUETA)
        estado = texto(12f, K.TURQUESA).apply { setPadding(0, dp(4), 0, 0) }
        listOf(titulo, artista, album, estado).forEach { c.addView(it, ancho()) }
        volver = Button(context).apply {
            text = "Volver a mi música"; isAllCaps = false; textSize = 14f; stateListAnimator = null
            minHeight = dp(48); minimumHeight = dp(48)
            setTextColor(Bar.FONDO)
            background = RippleDrawable(ColorStateList.valueOf(Color.argb(80, 14, 24, 40)),
                GradientDrawable().apply { cornerRadius = dp(24).toFloat(); setColor(K.TURQUESA) }, null)
            visibility = View.GONE
            setOnClickListener { host.volverAMiMusica() }
        }
        c.addView(volver, ancho())

        barra = SeekBar(context).apply {
            max = DeckModelo.PASOS
            contentDescription = "Posición de la canción"
            progressTintList = ColorStateList.valueOf(K.TERRACOTA)
            thumbTintList = ColorStateList.valueOf(K.CREMA)
            progressBackgroundTintList = ColorStateList.valueOf(Bar.APAGADO)
            minimumHeight = dp(40)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onStartTrackingTouch(b: SeekBar) { arrastrando = true; marca = host.marcaDeCancion() }
                override fun onProgressChanged(b: SeekBar, v: Int, delUsuario: Boolean) {
                    // Un lector de pantalla cambia el valor sin iniciar un arrastre.
                    if (delUsuario && !arrastrando) host.buscar(v.toFloat() / DeckModelo.PASOS, host.marcaDeCancion())
                }
                override fun onStopTrackingTouch(b: SeekBar) {
                    arrastrando = false
                    host.buscar(b.progress.toFloat() / DeckModelo.PASOS, marca)
                }
            })
        }
        c.addView(barra, ancho())
        transcurrido = texto(12f, Bar.ETIQUETA).apply { gravity = Gravity.START }
        total = texto(12f, Bar.ETIQUETA).apply { gravity = Gravity.END }
        c.addView(fila(transcurrido to reparto(), total to reparto()), ancho())

        azar = boton(R.drawable.ic_k_arrows_shuffle, "Aleatorio") { host.azar() }
        anterior = boton(R.drawable.ic_k_player_skip_back, "Anterior") { host.anterior() }
        siguiente = boton(R.drawable.ic_k_player_skip_forward, "Siguiente") { host.siguiente() }
        repetir = boton(R.drawable.ic_k_repeat, "Repetir") { host.repetir() }
        play = ImageView(context).apply {
            setImageResource(R.drawable.ic_k_player_play_f)
            imageTintList = ColorStateList.valueOf(Bar.FONDO)
            setPadding(dp(20), dp(20), dp(20), dp(20))
            background = RippleDrawable(ColorStateList.valueOf(Color.argb(80, 14, 24, 40)),
                GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(K.MOSTAZA) }, null)
            isClickable = true; isFocusable = true
            contentDescription = "Reproducir"
            setOnClickListener { host.playPausa() }
        }
        c.addView(fila(azar to reparto(), anterior to reparto(), play to LinearLayout.LayoutParams(dp(72), dp(72)),
            siguiente to reparto(), repetir to reparto()), ancho())

        volumen = SeekBar(context).apply {
            max = 100
            contentDescription = "Volumen"
            progressTintList = ColorStateList.valueOf(K.TURQUESA)
            thumbTintList = ColorStateList.valueOf(K.TURQUESA)
            progressBackgroundTintList = ColorStateList.valueOf(Bar.APAGADO)
            minimumHeight = dp(40)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onStartTrackingTouch(b: SeekBar) { arrastrandoVolumen = true }
                override fun onProgressChanged(b: SeekBar, v: Int, delUsuario: Boolean) { if (delUsuario) host.volumen(v / 100f) }
                override fun onStopTrackingTouch(b: SeekBar) { arrastrandoVolumen = false }
            })
        }
        val etiquetaVolumen = texto(12f, Bar.ETIQUETA).apply { text = "Volumen" }
        c.addView(fila(etiquetaVolumen to LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            volumen to reparto()), ancho())

        eq = boton(R.drawable.ic_k_adjustments_horizontal, "EQ", K.MOSTAZA) { host.ecualizador() }
        escena = boton(R.drawable.ic_k_bolt, "Visualizador") { host.escena() }
        c.addView(fila(
            boton(R.drawable.ic_k_list, "Cola") { host.cola() } to reparto(),
            boton(R.drawable.ic_k_books, "Biblioteca") { host.biblioteca() } to reparto(),
            boton(R.drawable.ic_k_deck, "Playlists") { host.playlists() } to reparto(),
            eq to reparto(), escena to reparto(),
        ), ancho())

        return ScrollView(context).apply { isFillViewport = true; addView(c) }
    }

    private fun poner(v: TextView, t: String?) {
        val s = t.orEmpty()
        if (v.text.toString() != s) v.text = s
        v.visibility = if (s.isEmpty()) View.GONE else View.VISIBLE
    }

    fun actualizar(e: EstadoVistaDeck) {
        poner(titulo, e.titulo)
        estrella.visibility = if (e.hayCancion && !e.enVivo) View.VISIBLE else View.INVISIBLE
        estrella.setImageResource(if (e.favorita) R.drawable.ic_k_star_f else R.drawable.ic_k_star)
        estrella.imageTintList = ColorStateList.valueOf(if (e.favorita) K.MOSTAZA else K.CREMA)
        estrella.contentDescription = if (e.favorita) "Quitar de favoritas" else "Añadir a favoritas"
        poner(artista, e.artista)
        poner(album, e.album)
        poner(estado, e.estado)

        volver.visibility = if (e.enVivo) View.VISIBLE else View.GONE
        barra.isEnabled = e.progreso.habilitado
        barra.visibility = if (e.enVivo) View.INVISIBLE else View.VISIBLE
        if (!arrastrando) barra.progress = (e.progreso.fraccion * DeckModelo.PASOS).toInt()
        poner(transcurrido, e.progreso.transcurrido)
        poner(total, e.progreso.total)

        val hayCola = e.hayCancion && !e.enVivo
        anterior.isEnabled = hayCola; anterior.on = if (hayCola) false else null
        siguiente.isEnabled = hayCola; siguiente.on = if (hayCola) false else null
        azar.isEnabled = !e.enVivo; azar.on = if (e.enVivo) null else e.azar
        repetir.isEnabled = !e.enVivo; repetir.on = if (e.enVivo) null else e.repetir
        azar.contentDescription = if (e.azar) "Aleatorio activado" else "Aleatorio desactivado"
        repetir.contentDescription = if (e.repetir) "Repetir la lista activado" else "Repetir la lista desactivado"

        val descripcion = if (e.sonando) "Pausar" else "Reproducir"
        if (play.contentDescription != descripcion) {
            play.contentDescription = descripcion
            play.setImageResource(if (e.sonando) R.drawable.ic_k_player_pause_f else R.drawable.ic_k_player_play_f)
        }
        if (!arrastrandoVolumen) volumen.progress = (e.volumen * 100).toInt().coerceIn(0, 100)

        if (eq.text.toString() != e.eq) eq.text = e.eq
        val destino = if (e.escena == EscenaDeck.PORTADA) "Visualizador" else "Portada"
        if (escena.text.toString() != destino) escena.text = destino
        escena.isEnabled = e.hayVisual
        escena.on = if (!e.hayVisual) null else e.escena == EscenaDeck.VISUAL
    }
}
