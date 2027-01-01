package mx.isma.winampbolsillo

import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.Executors

/**
 * Radio mundial: explorar por lugar, buscar, guardar favoritas y escuchar. No tiene reproductor propio: le pide a la
 * misma sesión que ponga la emisora, y desde aquí se puede volver a la lista de canciones.
 */
class RadioActivity : ComponentActivity() {

    private enum class Pestana(val titulo: String) {
        LUGAR("Por lugar"), BUSCAR("Buscar"), POPULARES("Populares"), VARIADAS("Variadas"),
        FAVORITAS("Favoritas"), RECIENTES("Recientes"),
    }

    /** Una fila de la lista: una emisora, un lugar/opción que se toca, un encabezado o un aviso. */
    private sealed class Fila {
        class De(val emisora: Emisora) : Fila()
        class Opcion(val titulo: String, val detalle: String, val alTocar: () -> Unit) : Fila()
        class Titulo(val texto: String) : Fila()
        class Aviso(val texto: String) : Fila()
    }

    // Sin tope: una búsqueda vieja que aún espera al servidor no debe retrasar la emisora que se acaba de tocar.
    private val hilos = Executors.newCachedThreadPool()
    private val turnos = Turnos()              // búsquedas: solo vale la última
    private val sintonias = Turnos()           // emisoras tocadas: solo vale la última
    private lateinit var directorio: DirectorioRadio

    private var pestana = Pestana.LUGAR
    private var continente: RadioLugares.Continente? = null
    private var pais: PaisRadio? = null
    private var region: String? = null
    private var todasDelPais = false
    private var texto = ""
    private var genero = ""
    private var idioma = ""

    private var paises: List<PaisRadio> = emptyList()
    private var regionesDe: String? = null                       // código del país de [regionesVistas]
    private val regionesVistas = java.util.TreeSet<String>(String.CASE_INSENSITIVE_ORDER)
    private var regionesDesde = 0
    private var masRegiones = false
    private var mapaAbierto: android.app.Dialog? = null
    private var filas: List<Fila> = emptyList()
    private var halladas: List<Emisora> = emptyList()
    private var sinCifrar = 0
    private var hayMas = false
    private var desde = 0
    private var libro = LibroRadio()

    private lateinit var pestanas: LinearLayout
    private lateinit var cabeza: TextView
    private lateinit var buscador: LinearLayout
    private lateinit var campo: EditText
    private lateinit var filtros: LinearLayout
    private lateinit var botonGenero: Button
    private lateinit var botonIdioma: Button
    private val adaptador = Adaptador()
    private lateinit var tira: LinearLayout
    private lateinit var tiraNombre: TextView
    private lateinit var tiraEstado: TextView
    private lateinit var tiraPlay: BarButton
    private var conectando: String? = null

    private var futuro: ListenableFuture<MediaController>? = null
    private var control: MediaController? = null
    private val atras = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { subir() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?"
        directorio = directorioDe("Kosmofonic/$version (Android)")
        construir()
        onBackPressedDispatcher.addCallback(this, atras)
        mostrar()
        avisoInicial()
    }

    override fun onStart() {
        super.onStart()
        val f = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java))).buildAsync()
        futuro = f
        f.addListener({
            if (futuro !== f) return@addListener
            control = runCatching { f.get() }.getOrNull()
            control?.addListener(oyente)
            actualizarTira()
        }, ContextCompat.getMainExecutor(this))
        RadioAlmacen.cargar(this) { l ->
            if (isDestroyed) return@cargar
            if (l == null) toast("No pude leer tus emisoras guardadas; no las toqué.") else libro = l
            if (pestana == Pestana.FAVORITAS || pestana == Pestana.RECIENTES) mostrar() else adaptador.notifyDataSetChanged()
        }
    }

    override fun onStop() {
        control?.removeListener(oyente)
        control = null
        futuro?.let { MediaController.releaseFuture(it) }
        futuro = null
        super.onStop()
    }

    override fun onDestroy() {
        mapaAbierto?.dismiss(); mapaAbierto = null
        turnos.cancelar(); sintonias.cancelar()
        hilos.shutdownNow()
        super.onDestroy()
    }

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_LONG).show()

    /** La primera vez: qué es el directorio y que escuchar gasta datos. */
    private fun avisoInicial() {
        val prefs = getSharedPreferences("winamp", Context.MODE_PRIVATE)
        if (prefs.getBoolean(CLAVE_AVISO, false)) return
        AlertDialog.Builder(this)
            .setTitle("Radio mundial")
            .setMessage("Las emisoras salen de Radio Browser, un directorio que mantiene su comunidad: puede haber datos " +
                "incompletos o emisoras caídas. Cada transmisión pertenece a su emisora.\n\nBuscar y escuchar usa internet; " +
                "sin Wi‑Fi consume tus datos móviles (una hora suele ir de 30 a 150 MB según la calidad).\n\nSolo se " +
                "reproducen transmisiones cifradas (https). La app no usa tu ubicación ni crea cuentas.")
            .setPositiveButton("Entendido") { _, _ -> prefs.edit { putBoolean(CLAVE_AVISO, true) } }
            .show()
    }

    // ---------- Pantalla ----------
    private fun construir() {
        val raiz = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(K.CREMA) }

        val barra = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(8), dp(12), 0) }
        barra.addView(K.title(this, "Radio mundial"), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        barra.addView(chico("Añadir dirección") { pedirDireccion() })
        barra.addView(chico("Cerrar") { finish() })
        raiz.addView(barra)

        pestanas = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(8), dp(4), dp(8), dp(4)) }
        raiz.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(pestanas) })

        buscador = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), 0, dp(12), 0) }
        campo = EditText(this).apply {
            hint = "Nombre de la emisora"; setSingleLine(); imeOptions = EditorInfo.IME_ACTION_SEARCH
            inputType = InputType.TYPE_CLASS_TEXT; setTextColor(K.TINTA); setHintTextColor(K.GRIS)
            contentDescription = "Nombre de la emisora a buscar"
            setOnEditorActionListener { _, accion, _ -> if (accion == EditorInfo.IME_ACTION_SEARCH) { buscarTexto(); true } else false }
        }
        buscador.addView(campo, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        buscador.addView(chico("Buscar") { buscarTexto() })
        raiz.addView(buscador)

        filtros = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(8), 0, dp(8), 0) }
        botonGenero = chico("") { elegirFiltro("Género", { directorio.generos(it) }) { genero = it; recargar() } }
        botonIdioma = chico("") { elegirFiltro("Idioma", { directorio.idiomas(it) }) { idioma = it; recargar() } }
        filtros.addView(botonGenero, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        filtros.addView(botonIdioma, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        raiz.addView(filtros)

        cabeza = TextView(this).apply { textSize = 13f; setTextColor(K.MARINO); typeface = Typeface.DEFAULT_BOLD; setPadding(dp(16), dp(6), dp(16), dp(2)) }
        raiz.addView(cabeza)

        val lista = ListView(this).apply { adapter = adaptador; cacheColorHint = Color.TRANSPARENT }
        raiz.addView(lista, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        tira = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Bar.FONDO); setPadding(dp(12), dp(6), dp(8), dp(6)); visibility = View.GONE
        }
        val textos = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tiraNombre = TextView(this).apply { setTextColor(K.CREMA); textSize = 15f; typeface = Typeface.DEFAULT_BOLD; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        tiraEstado = TextView(this).apply { setTextColor(K.TURQUESA); textSize = 12f; maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
        textos.addView(tiraNombre); textos.addView(tiraEstado)
        tira.addView(textos, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        tiraPlay = BarButton(this, R.drawable.ic_k_player_pause_f, "Pausar").apply { setOnClickListener { playPausa() } }
        tira.addView(tiraPlay, LinearLayout.LayoutParams(dp(64), ViewGroup.LayoutParams.WRAP_CONTENT))
        tira.addView(BarButton(this, R.drawable.ic_k_books, "Mi música", K.MOSTAZA).apply {
            contentDescription = "Volver a mi música"
            setOnClickListener { volver() }
        }, LinearLayout.LayoutParams(dp(72), ViewGroup.LayoutParams.WRAP_CONTENT))
        raiz.addView(tira)

        setContentView(raiz)
        ViewCompat.setOnApplyWindowInsetsListener(raiz) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            v.setPadding(b.left, b.top, b.right, b.bottom); insets
        }
    }

    private fun chico(t: String, alTocar: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 13f; minHeight = dp(48); minimumHeight = dp(48); minWidth = 0; minimumWidth = 0
        setPadding(dp(10), 0, dp(10), 0)
        setOnClickListener { alTocar() }
    }

    private fun pintarPestanas() {
        pestanas.removeAllViews()
        for (p in Pestana.values()) {
            pestanas.addView(chico(p.titulo) { cambiarPestana(p) }.apply {
                setTextColor(if (p == pestana) K.TERRACOTA else K.TINTA)
                typeface = if (p == pestana) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                isSelected = p == pestana
                contentDescription = if (p == pestana) "${p.titulo}, seleccionado" else p.titulo
            })
        }
    }

    private fun cambiarPestana(p: Pestana) {
        pestana = p; continente = null; pais = null; region = null; todasDelPais = false
        mostrar()
    }

    /** Un nivel hacia arriba dentro de «Por lugar». */
    private fun subir() {
        when {
            region != null || todasDelPais -> { region = null; todasDelPais = false }
            pais != null -> pais = null
            continente != null -> continente = null
        }
        mostrar()
    }

    private fun recargar() { mostrar() }

    private fun mostrar() {
        turnos.cancelar()
        pintarPestanas()
        atras.isEnabled = pestana == Pestana.LUGAR && continente != null
        buscador.visibility = if (pestana == Pestana.BUSCAR) View.VISIBLE else View.GONE
        val conFiltros = pestana == Pestana.BUSCAR || pestana == Pestana.POPULARES || pestana == Pestana.VARIADAS || region != null || todasDelPais
        filtros.visibility = if (conFiltros) View.VISIBLE else View.GONE
        botonGenero.text = "Género: ${genero.ifEmpty { "todos" }}"
        botonIdioma.text = "Idioma: ${idioma.ifEmpty { "todos" }}"
        halladas = emptyList(); desde = 0; hayMas = false; sinCifrar = 0
        when (pestana) {
            Pestana.FAVORITAS -> guardadas("Favoritas", libro.favoritas, "Toca la estrella de una emisora para guardarla aquí. Se ven sin conexión; para escucharlas hace falta internet.")
            Pestana.RECIENTES -> guardadas("Recientes", libro.recientes, "Aquí quedan las últimas emisoras que escuches.")
            Pestana.LUGAR -> porLugar()
            Pestana.BUSCAR -> if (texto.isBlank() && genero.isEmpty() && idioma.isEmpty()) {
                poner("Buscar en todo el mundo", listOf(Fila.Aviso("Escribe un nombre o elige un género o un idioma.")))
            } else buscar(if (texto.isBlank()) "Resultados" else "Resultados para «$texto»", false)
            Pestana.POPULARES -> buscar("Las más escuchadas en el directorio", false)
            Pestana.VARIADAS -> buscar("Una selección al azar", false)
        }
    }

    private fun poner(titulo: String, nuevas: List<Fila>) {
        cabeza.text = titulo
        filas = nuevas
        adaptador.notifyDataSetChanged()
    }

    private fun guardadas(titulo: String, l: List<Emisora>, vacio: String) =
        poner(titulo, if (l.isEmpty()) listOf(Fila.Aviso(vacio)) else l.map { Fila.De(it) })

    /** Pide algo al directorio en segundo plano; lo que llegue de una pantalla anterior se descarta. */
    private fun <T> pedir(titulo: String, pedido: (Turno) -> T, listo: (T) -> Unit) {
        val turno = turnos.nuevo()
        if (halladas.isEmpty()) poner(titulo, listOf(Fila.Aviso("Buscando…")))
        hilos.execute {
            val r = runCatching { pedido(turno) }
            runOnUiThread {
                if (!turno.vigente || isDestroyed) return@runOnUiThread
                r.onSuccess(listo).onFailure { x ->
                    val motivo = (x as? RadioSinConexion)?.message ?: "No pude consultar el directorio"
                    poner(titulo, halladas.map { Fila.De(it) } +
                        Fila.Opcion("Reintentar", "$motivo. Tus favoritas siguen visibles en su pestaña.") { pedir(titulo, pedido, listo) })
                }
            }
        }
    }

    private fun porLugar() {
        val p = pais
        when {
            p == null && paises.isEmpty() -> pedir("Explorar el mundo", { directorio.paises(it) }) {
                paises = it
                if (it.isEmpty()) poner("Explorar el mundo", listOf(Fila.Aviso("El directorio no devolvió países."))) else porLugar()
            }
            p == null -> {
                val grupos = RadioLugares.agrupar(paises)
                val c = continente
                if (c == null) poner("Elige una parte del mundo", listOf(Fila.Opcion("🗺 Ver en el mapa", "Toca un país sobre el mapa del mundo") { abrirMapa() }) + grupos.map { (k, l) ->
                    Fila.Opcion(k.nombre, "${l.size} países · ${l.sumOf { it.emisoras }} emisoras en el directorio") { continente = k; mostrar() }
                }) else poner(c.nombre, listOf(Fila.Opcion("‹ Todo el mundo", "") { subir() }) +
                    grupos.firstOrNull { it.first == c }?.second.orEmpty().map { x ->
                        Fila.Opcion(x.nombre, "${x.emisoras} en el directorio") { pais = x; mostrar() }
                    })
            }
            region == null && !todasDelPais -> if (regionesDe == p.codigo) ponerRegiones(p) else cargarRegiones(p, 0)
            else -> buscar(region?.let { "$it · ${p.nombre}" } ?: p.nombre, true)
        }
    }

    private fun cargarRegiones(p: PaisRadio, desde: Int) {
        pedir(p.nombre, { directorio.muestraRegiones(p.codigo, desde, it) }) { m ->
            if (desde == 0) regionesVistas.clear()
            regionesDe = p.codigo
            m.grupos.forEach { regionesVistas.add(it.nombre) }
            regionesDesde = desde + DirectorioRadio.MUESTRA_REGIONES
            masRegiones = m.llena && regionesDesde < MAX_MUESTRA_REGIONES
            ponerRegiones(p)
        }
    }

    private fun ponerRegiones(p: PaisRadio) {
        val l = ArrayList<Fila>()
        l.add(Fila.Opcion("‹ Países", "") { subir() })
        l.add(Fila.Opcion("Todo ${p.nombre}", "Las emisoras del país, las más escuchadas primero") { todasDelPais = true; mostrar() })
        if (regionesVistas.isEmpty()) l.add(Fila.Aviso("Las emisoras consultadas no indican región."))
        else {
            l.add(Fila.Titulo("Regiones de sus emisoras más escuchadas"))
            regionesVistas.forEach { n -> l.add(Fila.Opcion(n, "") { region = n; mostrar() }) }
        }
        if (masRegiones) l.add(Fila.Opcion("Buscar más regiones", "Revisa otras ${DirectorioRadio.MUESTRA_REGIONES} emisoras") { cargarRegiones(p, regionesDesde) })
        poner("${p.nombre}: elige una región", l)
    }

    /** El mapa a pantalla completa. Elegir un país lleva al mismo sitio que elegirlo en la lista. */
    private fun abrirMapa() {
        val mapa = runCatching {
            MapaMundi.leer(resources.openRawResource(R.raw.mapa_paises).bufferedReader().use { it.readText() })
        }.getOrNull() ?: return toast("No pude cargar el mapa. La lista de países sigue disponible.")
        val porCodigo = paises.associateBy { it.codigo }
        val d = android.app.Dialog(this, android.R.style.Theme_Material_Light_NoActionBar)
        val caja = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(K.CREMA) }
        val nombre = TextView(this).apply {
            textSize = 15f; setTextColor(K.TINTA); setPadding(dp(16), dp(10), dp(16), dp(6))
            text = "Toca un país. En color, los que tienen emisoras en el directorio."
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        var elegido: PaisRadio? = null
        val explorar = chico("Explorar") {
            elegido?.let { x ->
                d.dismiss()
                continente = RadioLugares.continente(x.codigo); pais = x; region = null; todasDelPais = false
                mostrar()
            }
        }.apply { isEnabled = false }
        lateinit var vista: MapaVista
        vista = MapaVista(this, mapa, porCodigo.keys) { codigo ->
            val x = porCodigo[codigo]
            elegido = x
            vista.elegido = codigo
            explorar.isEnabled = x != null
            nombre.text = if (x != null) "${x.nombre} · ${x.emisoras} emisoras en el directorio"
                else "${java.util.Locale("", codigo).getDisplayCountry(java.util.Locale("es"))}: sin emisoras en el directorio"
        }
        caja.addView(nombre)
        caja.addView(vista, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val botones = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(8), dp(4), dp(8), dp(4)) }
        botones.addView(chico("−") { vista.acercar(1 / 1.6f) }.apply { contentDescription = "Alejar" })
        botones.addView(chico("+") { vista.acercar(1.6f) }.apply { contentDescription = "Acercar" })
        botones.addView(explorar, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        botones.addView(chico("Cerrar") { d.dismiss() })
        caja.addView(botones)
        d.setContentView(caja)
        mapaAbierto = d
        ViewCompat.setOnApplyWindowInsetsListener(caja) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(b.left, b.top, b.right, b.bottom); insets
        }
        d.show()
    }

    private fun buscarTexto() {
        texto = campo.text.toString().trim()
        (getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)?.hideSoftInputFromWindow(campo.windowToken, 0)
        mostrar()
    }

    private fun criterio(porLugar: Boolean) = BusquedaRadio(
        nombre = if (pestana == Pestana.BUSCAR) texto else "",
        codigoPais = if (porLugar) pais?.codigo.orEmpty() else "",
        region = if (porLugar) region.orEmpty() else "",
        genero = genero, idioma = idioma,
        orden = if (pestana == Pestana.VARIADAS) BusquedaRadio.Orden.VARIADAS else BusquedaRadio.Orden.POPULARES,
        desde = desde,
    )

    private fun buscar(titulo: String, porLugar: Boolean) {
        val b = criterio(porLugar)
        pedir(titulo, { directorio.buscar(b, it) }) { pagina ->
            halladas = (halladas + pagina.emisoras).distinctBy { it.id }
            sinCifrar += pagina.sinCifrar
            desde = b.desde + BusquedaRadio.LIMITE
            hayMas = pagina.recibidas >= BusquedaRadio.LIMITE && halladas.size < MAX_EN_PANTALLA
            val l = ArrayList<Fila>()
            if (porLugar) l.add(Fila.Opcion("‹ Regiones", "") { subir() })
            halladas.forEach { l.add(Fila.De(it)) }
            if (halladas.isEmpty()) l.add(Fila.Aviso("No hay emisoras cifradas con esos datos. Prueba con menos filtros."))
            if (sinCifrar > 0) l.add(Fila.Aviso("$sinCifrar emisoras no se muestran porque solo transmiten sin cifrar (http)."))
            // En «Variadas» cada petición es otra muestra al azar: «más» trae otras tantas.
            if (hayMas) l.add(Fila.Opcion("Ver más", "") { buscar(titulo, porLugar) })
            poner(titulo, l)
        }
    }

    private fun elegirFiltro(titulo: String, pedido: (Turno) -> List<GrupoRadio>, alElegir: (String) -> Unit) {
        val turno = Turnos().nuevo()
        val espera = AlertDialog.Builder(this).setTitle(titulo).setMessage("Consultando el directorio…").setNegativeButton("Cancelar", null).show()
        hilos.execute {
            val r = runCatching { pedido(turno) }
            runOnUiThread {
                if (isDestroyed || !espera.isShowing) return@runOnUiThread
                espera.dismiss()
                val l = r.getOrNull() ?: return@runOnUiThread toast((r.exceptionOrNull() as? RadioSinConexion)?.message ?: "No pude consultar el directorio")
                val opciones = (listOf("Todos") + l.map { it.nombre }).toTypedArray()
                AlertDialog.Builder(this).setTitle(titulo).setItems(opciones) { _, i -> alElegir(if (i == 0) "" else opciones[i]) }.show()
            }
        }
    }

    // ---------- Escuchar ----------
    private fun escuchar(e: Emisora) {
        val turno = sintonias.nuevo()
        conectando = e.nombre
        actualizarTira()
        hilos.execute {
            val r = runCatching { directorio.resolver(e, turno) }
            runOnUiThread {
                if (!turno.vigente || isDestroyed) return@runOnUiThread
                val res = r.getOrNull()
                if (res == null) {
                    conectando = null; actualizarTira()
                    return@runOnUiThread toast((r.exceptionOrNull() as? RadioSinConexion)?.message ?: "No pude abrir la emisora")
                }
                val radio = PlaybackService.radio
                if (radio == null) {
                    conectando = null; actualizarTira()
                    return@runOnUiThread toast("El reproductor no está listo. Inténtalo otra vez.")
                }
                radio.sintonizar(e, res.url, res.hls) { motivo ->
                    if (turno.vigente) conectando = null
                    if (motivo == null) {
                        hilos.takeUnless { it.isShutdown }?.execute { directorio.anotarClic(e) }
                        if (!isDestroyed) RadioAlmacen.cargar(this) { l -> if (l != null) { libro = l; if (pestana == Pestana.RECIENTES) mostrar() } }
                    } else if (motivo != ControlRadio.SUSTITUIDA && !isDestroyed) toast(motivo)
                    actualizarTira()
                }
            }
        }
    }

    private fun volver() {
        sintonias.cancelar(); conectando = null
        if (!RadioReglas.esRadio(control?.currentMediaItem?.mediaId)) {
            // Todavía no había entrado la emisora: tu música sigue como estaba (no se pausa ni se mueve).
            PlaybackService.radio?.volverAMiMusica()
            toast("Cancelé la conexión con la emisora. Tu música sigue como estaba.")
            actualizarTira()
            return
        }
        val problema = PlaybackService.radio?.volverAMiMusica()
        if (problema != null) toast(problema) else toast("Saliste de la radio. Tu música quedó en pausa donde la dejaste.")
        actualizarTira()
    }

    private fun playPausa() {
        val c = control ?: return
        if (c.playWhenReady && c.playbackState != Player.STATE_IDLE && c.playbackState != Player.STATE_ENDED) c.pause()
        else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    private val oyente = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = actualizarTira()
    }

    private fun actualizarTira() {
        val c = control
        val id = c?.currentMediaItem?.mediaId
        val enRadio = RadioReglas.esRadio(id)
        val pendiente = conectando
        if (!enRadio && pendiente == null) { tira.visibility = View.GONE; adaptador.notifyDataSetChanged(); return }
        tira.visibility = View.VISIBLE
        if (pendiente != null) {
            tiraNombre.text = pendiente
            tiraEstado.text = "Conectando…"
        } else {
            val nombre = NombresRadio.de(id.orEmpty())
            tiraNombre.text = nombre
            val cancion = c?.mediaMetadata?.title?.toString()?.takeIf { it.isNotBlank() && it != nombre }
            val estado = DeckModelo.estado(true, c?.isPlaying == true, c?.playbackState == Player.STATE_BUFFERING,
                c?.playWhenReady == true, c?.playerError != null, true)
            tiraEstado.text = if (cancion != null && c?.isPlaying == true) "$estado · $cancion" else estado
        }
        val suena = c != null && c.playWhenReady && c.playbackState != Player.STATE_IDLE && c.playbackState != Player.STATE_ENDED
        tiraPlay.text = if (suena) "Pausar" else "Escuchar"
        tiraPlay.setIcon(if (suena) R.drawable.ic_k_player_pause_f else R.drawable.ic_k_player_play_f)
        tiraPlay.isEnabled = enRadio
        adaptador.notifyDataSetChanged()
    }

    // ---------- Favoritas y direcciones escritas ----------
    private fun alternarFavorita(e: Emisora) {
        val quitar = libro.esFavorita(e)
        // Se decide aquí qué se quería hacer: dos toques seguidos no deben deshacerse entre sí.
        RadioAlmacen.cambiar(this, { l -> if (l.esFavorita(e) == quitar) l.alternarFavorita(e) else l }) { r ->
            if (isDestroyed) return@cambiar
            r.problema?.let { toast(it) }
            r.libro?.let { libro = it }
            if (pestana == Pestana.FAVORITAS) mostrar() else adaptador.notifyDataSetChanged()
        }
    }

    private fun pedirDireccion() {
        val caja = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val dir = EditText(this).apply { hint = "https://…"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI; contentDescription = "Dirección de la emisora" }
        val nombre = EditText(this).apply { hint = "Nombre (opcional)"; inputType = InputType.TYPE_CLASS_TEXT; contentDescription = "Nombre de la emisora" }
        val guardar = CheckBox(this).apply { text = "Guardar en favoritas"; isChecked = true }
        caja.addView(dir); caja.addView(nombre); caja.addView(guardar)
        val d = AlertDialog.Builder(this)
            .setTitle("Añadir una emisora por su dirección")
            .setView(caja)
            .setPositiveButton("Escuchar", null)
            .setNegativeButton("Cancelar", null)
            .show()
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val t = dir.text.toString().trim()
            val problema = RadioReglas.motivoDireccionInvalida(t)
            if (problema != null) { dir.error = problema; return@setOnClickListener }
            val e = RadioReglas.manual(t, nombre.text.toString())
            d.dismiss()
            if (RadioReglas.eraSinCifrar(t)) toast("Es una dirección sin cifrar: la probaré por https.")
            if (guardar.isChecked && !libro.esFavorita(e)) alternarFavorita(e)
            escuchar(e)
        }
    }

    // ---------- Lista ----------
    private inner class Adaptador : BaseAdapter() {
        override fun getCount() = filas.size
        override fun getItem(position: Int) = filas[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(position: Int) = if (filas[position] is Fila.De) 0 else 1
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val f = filas[position]
            if (f is Fila.De) return ((convertView as? FilaEmisora) ?: FilaEmisora()).apply { enlazar(f.emisora) }
            val v = (convertView as? FilaTexto) ?: FilaTexto()
            when (f) {
                is Fila.Opcion -> v.enlazar(f.titulo, f.detalle, K.TINTA, true, f.alTocar)
                is Fila.Titulo -> v.enlazar(f.texto, "", K.TERRACOTA, true, null)
                is Fila.Aviso -> v.enlazar("", f.texto, K.GRIS, false, null)
                is Fila.De -> {}
            }
            return v
        }
    }

    private inner class FilaTexto : LinearLayout(this@RadioActivity) {
        private val titulo = TextView(context).apply { textSize = 16f }
        private val detalle = TextView(context).apply { textSize = 12.5f; setTextColor(K.GRIS) }

        init {
            orientation = VERTICAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(10)); minimumHeight = dp(52)
            addView(titulo); addView(detalle)
        }

        fun enlazar(t: String, d: String, color: Int, negrita: Boolean, alTocar: (() -> Unit)?) {
            titulo.text = t; titulo.setTextColor(color)
            titulo.typeface = if (negrita) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            titulo.visibility = if (t.isEmpty()) View.GONE else View.VISIBLE
            detalle.text = d
            detalle.visibility = if (d.isEmpty()) View.GONE else View.VISIBLE
            if (alTocar == null) { setOnClickListener(null); isClickable = false } else setOnClickListener { alTocar() }
        }
    }

    private inner class FilaEmisora : LinearLayout(this@RadioActivity) {
        private val nombre = TextView(context).apply { textSize = 15.5f; maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
        private val detalle = TextView(context).apply { textSize = 12f; setTextColor(K.GRIS); maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
        private val estrella = BarButton(context, R.drawable.ic_k_star, "", K.TERRACOTA)

        init {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(8), dp(8), dp(8)); minimumHeight = dp(60)
            val textos = LinearLayout(context).apply { orientation = VERTICAL }
            textos.addView(nombre); textos.addView(detalle)
            addView(textos, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            estrella.setBackgroundColor(Bar.FONDO_ALTO)
            addView(estrella, LayoutParams(dp(48), dp(48)))
        }

        fun enlazar(e: Emisora) {
            val sonando = control?.currentMediaItem?.mediaId == RadioReglas.mediaId(e)
            nombre.text = e.nombre
            nombre.setTextColor(if (sonando) K.TERRACOTA else K.TINTA)
            nombre.typeface = if (sonando) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            val tecnico = listOfNotNull(e.codec.takeIf { it.isNotBlank() && it != "UNKNOWN" }, e.kbps.takeIf { it > 0 }?.let { "$it kbps" }).joinToString(" ")
            detalle.text = listOf(if (sonando) "En el reproductor" else "", e.detalle(), tecnico, if (e.manual) "Añadida por ti" else "")
                .filter { it.isNotBlank() }.joinToString(" · ")
            val fav = libro.esFavorita(e)
            estrella.setIcon(if (fav) R.drawable.ic_k_star_f else R.drawable.ic_k_star)
            estrella.on = fav
            estrella.contentDescription = if (fav) "Quitar ${e.nombre} de favoritas" else "Guardar ${e.nombre} en favoritas"
            estrella.setOnClickListener { alternarFavorita(e) }
            contentDescription = "Escuchar ${e.nombre}. ${detalle.text}"
            setOnClickListener { escuchar(e) }
        }
    }

    companion object {
        private const val CLAVE_AVISO = "radioAviso"
        private const val MAX_EN_PANTALLA = 500
        private const val MAX_MUESTRA_REGIONES = 2000
        private var compartido: DirectorioRadio? = null
        /** Uno por proceso: los servidores se descubren una vez. */
        private fun directorioDe(agente: String) = compartido ?: DirectorioRadio(agente).also { compartido = it }
    }
}
