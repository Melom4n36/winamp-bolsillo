package mx.isma.winampbolsillo

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.PopupMenu
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.documentfile.provider.DocumentFile
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture

/**
 * Pantalla principal: ventana con skin de Winamp 2 (y ecualizador), MilkDrop en medio y la barra
 * de Kosmofonic abajo. En horizontal, MilkDrop a pantalla completa con barra flotante.
 */
class MainActivity : ComponentActivity() {

    private lateinit var library: PresetLibrary
    private lateinit var viz: VisualizerView
    private lateinit var panel: LinearLayout
    private lateinit var topPanel: LinearLayout
    private lateinit var presetText: TextView
    private lateinit var playBtn: Button
    private lateinit var lockBtn: BarButton
    private lateinit var shuffleBtn: BarButton
    private lateinit var cutsBtn: BarButton
    private lateinit var collectionBtn: BarButton
    private lateinit var sleepBtn: BarButton
    private lateinit var presetCat: TextView
    private lateinit var overlay: LinearLayout
    private lateinit var ovTitle: TextView
    private lateinit var ovPreset: TextView
    private lateinit var ovPlay: BarButton
    private lateinit var ovFav: BarButton
    private var songText = ""
    private lateinit var banner: TextView

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private val ui = Handler(Looper.getMainLooper())
    private var appendNext = false
    private lateinit var plPanel: PlaylistPanel
    private var lastSave = 0L
    private var tick = 0
    private lateinit var qBtn: BarButton
    private lateinit var vizFrameRef: FrameLayout
    private lateinit var eqWin: EqWindowView
    private lateinit var mainWin: MainWindowView
    private lateinit var progresoExterno: FranjaProgresoView
    private var arrastrandoProgreso = false
    private var indiceAlArrastrar = -1
    private var mediaAlArrastrar: String? = null
    private var stopped = true
    private val kbpsPedido = SolicitudPorCancion()
    private lateinit var favBtn: BarButton
    private lateinit var root: LinearLayout
    private lateinit var sideCol: LinearLayout
    private lateinit var sideScroll: ScrollView
    private var panelsShown = true
    private var bars = androidx.core.graphics.Insets.NONE
    private var lastCapture = false
    private var autoReason: String? = null

    // ---------- Modo Deck: otra presentación de la MISMA sesión, cola y ecualizador ----------
    private var modo = ModoPantalla.CLASICO
    private var escena = EscenaDeck.PORTADA
    private var actividadVisible = false
    private lateinit var deck: DeckVista
    private lateinit var deckCola: DeckCola
    private lateinit var deckPortada: DeckPortada
    private lateinit var deckLado: LinearLayout
    private val deckSolicitud = SolicitudPorCancion()
    private var ficha: FichaCancion? = null
    private var eqDialogo: android.app.AlertDialog? = null

    private val prefs by lazy { getSharedPreferences("winamp", MODE_PRIVATE) }

    // ---------- Selección de música ----------
    private val pickFiles = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { keepPermission(it) }
            setQueue(uris.map { it to displayName(it) }, appendNext)
            appendNext = false
        }
    }

    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree == null) return@registerForActivityResult
        keepPermission(tree)
        toast("Buscando canciones…")
        Thread {
            val found = ArrayList<Pair<Uri, String>>()
            runCatching { FolderScanner.files(this, tree) }.getOrDefault(emptyList()).forEach { e ->
                // .wma: Android no lo decodifica, así que no se agrega
                val wma = e.name.endsWith(".wma", true) || e.mime == "audio/x-ms-wma"
                if (!wma && (e.mime.startsWith("audio/") || AUDIO_EXT.containsMatchIn(e.name))) found.add(e.uri to e.name)
            }
            found.sortWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.second })
            runOnUiThread {
                if (found.isEmpty()) toast("No encontré audio en esa carpeta") else setQueue(found, appendNext)
                appendNext = false
            }
        }.start()
    }

    /** Lo que se eligió en la Biblioteca: reproducir ya, después de la actual o al final. */
    private val openLibrary = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val d = r.data
        if (r.resultCode != RESULT_OK || d == null) return@registerForActivityResult
        val sel = LibraryActivity.seleccion(this, d)
            ?: return@registerForActivityResult toast("No pude recuperar la selección; vuelve a elegirla. No cambié la cola.")
        val items = sel.uris.mapIndexed { i, u -> Uri.parse(u) to (sel.nombres.getOrNull(i) ?: "Pista") }
        if (items.isEmpty()) return@registerForActivityResult
        when (d.getStringExtra(LibraryActivity.EXTRA_HOW)) {
            LibraryActivity.APPEND -> setQueue(items, append = true, stripExt = false)
            LibraryActivity.NEXT -> playNext(items)
            else -> setQueue(items, start = d.getIntExtra(LibraryActivity.EXTRA_START, 0), stripExt = false)
        }
    }

    /** Mis playlists: qué playlist reproducir y cómo (reemplazar la cola, añadir al final o una sola canción). Nada suena sin esta decisión explícita. */
    private val openPlaylists = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val d = r.data
        if (r.resultCode != RESULT_OK || d == null) return@registerForActivityResult
        if (d.getBooleanExtra(PlaylistsActivity.EXTRA_REVIEW_QUEUE, false)) { revisarCola(); return@registerForActivityResult }
        val name = d.getStringExtra(PlaylistsActivity.EXTRA_PLAYLIST) ?: return@registerForActivityResult
        playPlaylist(name, d.getStringExtra(LibraryActivity.EXTRA_HOW), d.getIntExtra(LibraryActivity.EXTRA_START, 0), d.getIntExtra(PlaylistsActivity.EXTRA_ONLY, -1))
    }

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    // ---------- Visualizar otra app (Spotify, YouTube…) ----------
    private lateinit var captureBtn: BarButton

    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) askProjection()
        else toast("Sin ese permiso Android no deja que MilkDrop escuche otras apps")
    }

    private val projectionResult = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val data = r.data
        if (r.resultCode != RESULT_OK || data == null) { toast("Cancelado"); return@registerForActivityResult }
        controller?.pause()
        val i = Intent(this, CaptureService::class.java)
            .putExtra(CaptureService.EXTRA_CODE, r.resultCode)
            .putExtra(CaptureService.EXTRA_DATA, data)
        ContextCompat.startForegroundService(this, i)
        setCaptureUi(true)
        toast("Conectando: pon música en la otra app y regresa aquí")
    }

    private fun askProjection() {
        val mpm = getSystemService(android.media.projection.MediaProjectionManager::class.java)
        projectionResult.launch(mpm.createScreenCaptureIntent())
    }

    private fun toggleCapture() {
        if (CaptureService.active) {
            startService(Intent(this, CaptureService::class.java).setAction(CaptureService.ACTION_STOP))
            setCaptureUi(false)
            mainWin.title = "KOSMOFONIC"
            updateTitle()
            return
        }
        if (Build.VERSION.SDK_INT < 29) { toast("Necesita Android 10 o más reciente"); return }
        android.app.AlertDialog.Builder(this)
            .setTitle("Visualizar otra app")
            .setMessage("MilkDrop dibujará la música de Spotify, YouTube u otra app.\n\n" +
                "Android te pedirá permiso de micrófono y te avisará que se \"compartirá\" el audio: es la única forma que da Android " +
                "para que una app escuche a otra. El audio no se graba ni se guarda; solo se usa para dibujar.\n\n" +
                "Android solo entrega el audio que las otras apps permiten capturar. Si no hay señal, mantén pulsado el botón Otra app o Detener para consultar el estado.")
            .setPositiveButton("Continuar") { _, _ ->
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) askProjection()
                else askMic.launch(Manifest.permission.RECORD_AUDIO)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // ---------- Importar presets / texturas ----------
    private val importZip = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runImport { library.importZip(uri) }
    }
    private val importFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) runImport { library.importFolder(uri) }
    }

    private fun runImport(work: () -> PresetLibrary.ImportResult) {
        toast("Importando…")
        Thread {
            // Escribe en carpetas que una restauración intercambia: no se importa mientras haya una en curso o sin resolver.
            var r: PresetLibrary.ImportResult? = null
            val abierta = ColaGuard.intentarEscribir { r = runCatching(work).getOrNull() }
            runOnUiThread {
                val r = r
                if (!abierta) { toast(PlaylistStore.RESTAURANDO); return@runOnUiThread }
                if (r == null) { toast("No pude leer ese archivo"); return@runOnUiThread }
                val reinicio = if (r.textures > 0) "Cierra y abre la app para usar las texturas nuevas." else ""
                if (r.informe.limpia) toast("${r.presets} preset(s) y ${r.textures} textura(s) importados. $reinicio")
                else if (!isFinishing && !isDestroyed) android.app.AlertDialog.Builder(this).setTitle("Importación")
                    .setMessage(r.informe.resumen() + (if (reinicio.isEmpty()) "" else "\n$reinicio")).setPositiveButton("Cerrar", null).show()
                if (r.presets > 0) setCollection(PresetLibrary.Mode.MI_WINAMP)
            }
        }.start()
    }

    private fun setCollection(m: PresetLibrary.Mode) {
        val ok = library.rebuild(m)
        prefs.edit().putString("collection", library.mode.name).apply()
        if (!ok) toast("La Selección está vacía: importa presets. Usando Cream of the Crop")
        else toast("${library.mode.label}: ${library.size} presets")
        collectionBtn.text = shortLabel()
        viz.next()
    }

    private fun shortLabel() = when (library.mode) {
        PresetLibrary.Mode.MI_WINAMP -> "Selección"
        PresetLibrary.Mode.COTC -> "CotC"
        PresetLibrary.Mode.TODOS -> "Todos"
        PresetLibrary.Mode.FAVORITOS -> "Favoritos"
    }

    private fun showCollectionMenu(anchor: View) {
        val menu = PopupMenu(this, anchor)
        menu.menu.add(0, 1, 0, "Selección Kosmofonic (${library.mineCount})")
        menu.menu.add(0, 2, 1, "Cream of the Crop")
        menu.menu.add(0, 3, 2, "Todos")
        menu.menu.add(0, 6, 3, "★ Favoritos (${library.favoriteCount})")
        menu.menu.add(0, 4, 3, "Importar presets/texturas (.zip)…")
        menu.menu.add(0, 5, 4, "Importar carpeta…")
        menu.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> setCollection(PresetLibrary.Mode.MI_WINAMP)
                2 -> setCollection(PresetLibrary.Mode.COTC)
                3 -> setCollection(PresetLibrary.Mode.TODOS)
                6 -> if (library.favoriteCount == 0) toast("Aún no tienes favoritos: toca la estrella en un preset que te guste")
                     else setCollection(PresetLibrary.Mode.FAVORITOS)
                4 -> importZip.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                5 -> importFolder.launch(null)
            }
            true
        }
        menu.show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Diagnostics.onActivityCreate()
        WindowCompat.setDecorFitsSystemWindows(window, false)

        // Las versiones de prueba tenían tres calidades (Ahorro/Normal/Alta); ahora solo Ultra y Ahorro
        prefs.edit().putString("quality", chosenQuality().name).apply()
        val diagT0 = System.nanoTime()
        library = PresetLibrary(this)
        library.shuffle = prefs.getBoolean("shuffle", true)
        val savedMode = runCatching { PresetLibrary.Mode.valueOf(prefs.getString("collection", "MI_WINAMP")!!) }
            .getOrDefault(PresetLibrary.Mode.MI_WINAMP)
        library.rebuild(savedMode)
        val diagT1 = System.nanoTime()
        val textures = PresetLibrary.ensureTextures(this)
        if (Diagnostics.on) {
            Diagnostics.span("arranque.biblioteca_de_presets_en_onCreate", (diagT1 - diagT0) / 1e6f)
            Diagnostics.span("arranque.texturas_en_onCreate", (System.nanoTime() - diagT1) / 1e6f)
        }

        // Arriba: pantalla LCD y barra de posición. En medio: MilkDrop. Abajo: botones.
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
        val vizFrame = FrameLayout(this)
        vizFrameRef = vizFrame
        viz = VisualizerView(this, library, textures, { i -> showPreset(i) }) {
            flash("♻ MilkDrop se trabó y se reinició solo")
        }
        viz.hardCuts = prefs.getBoolean(PrefHardCuts.CLAVE, PrefHardCuts.DEFECTO)
        viz.boost.amount = prefs.getFloat("beatBoost", 0f)
        viz.quality = chosenQuality()
        vizFrame.addView(viz, FrameLayout.LayoutParams(MATCH, MATCH))
        // La portada de Deck tapa a MilkDrop en el mismo hueco: así el visualizador no se mueve ni se reinicia.
        deckPortada = DeckPortada(this).apply { visibility = View.GONE }
        vizFrame.addView(deckPortada, FrameLayout.LayoutParams(MATCH, MATCH))

        banner = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 14f; setShadowLayer(4f, 0f, 0f, Color.BLACK)
            setPadding(dp(14), dp(10), dp(14), dp(10)); alpha = 0f; maxLines = 2
        }
        vizFrame.addView(banner, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))
        overlay = buildOverlay()
        vizFrame.addView(overlay, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM).apply { setMargins(dp(12), 0, dp(12), dp(12)) })
        plPanel = PlaylistPanel(this, plHost).apply { visibility = View.GONE }
        vizFrame.addView(plPanel, FrameLayout.LayoutParams(MATCH, MATCH))
        // Atrás (gesto o botón) cierra la lista sobre MilkDrop reusando el mismo cierre que la «✕»; solo activo
        // mientras la lista está visible, así que con la lista cerrada el atrás sigue su comportamiento normal.
        // Si el teclado de búsqueda está abierto, el sistema lo cierra con el primer atrás antes de llegar aquí.
        onBackPressedDispatcher.addCallback(this, cerrarListaAtras)

        mainWin = MainWindowView(this).apply { listener = mainListener }
        topPanel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
        topPanel.addView(mainWin, LinearLayout.LayoutParams(MATCH, WRAP))
        progresoExterno = crearProgresoExterno()
        topPanel.addView(progresoExterno, LinearLayout.LayoutParams(MATCH, dp(36)))
        EqSettings.load(this)
        eqWin = EqWindowView(this).apply { listener = eqListener; visibility = View.GONE }
        topPanel.addView(eqWin, LinearLayout.LayoutParams(MATCH, WRAP))
        mainWin.balance = EqSettings.balance
        prepararAccesibilidad()
        loadSavedSkin()
        panel = buildPanel()
        sideCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
        sideScroll = ScrollView(this).apply { setBackgroundColor(Color.BLACK); isFillViewport = true; addView(sideCol) }
        modo = ModoPantalla.de(prefs.getString(ModoPantalla.CLAVE, null))
        escena = EscenaDeck.de(prefs.getString(EscenaDeck.CLAVE, null))
        deck = DeckVista(this, deckHost)
        deckCola = DeckCola(this, deckColaHost)
        deckLado = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(vizFrame, LinearLayout.LayoutParams(MATCH, 0, 1f))
        setContentView(root)
        panelsShown = !isLandscape() // en horizontal se empieza viendo MilkDrop completo
        arrange()

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            applyInsets()
            insets
        }
        WindowInsetsControllerCompat(window, root).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        setupGestures()
        refreshToggles()
        connectPlayer()
        appendNext = savedInstanceState?.getBoolean(ESTADO_SUMAR) ?: false
        if (AperturaExterna.esPedidoNuevo(savedInstanceState != null, intent?.flags ?: 0)) handleViewIntent(intent)
        if (!WelcomeActivity.isDone(prefs)) startActivity(Intent(this, WelcomeActivity::class.java))
        else Thread({
            // Primero se leen los cierres que registró Android (MilkDrop, congelamientos), luego se ofrece el reporte
            runCatching { CrashLog.collectSystemExits(this) }
            runOnUiThread { if (!isFinishing) offerCrashReport() }
        }, "cierres").start()

        // Si una restauración se interrumpió la última vez, App ya la revirtió al abrir: se le cuenta a la persona
        App.recuperacion?.let { rec -> App.recuperacion = null; showRecovery(rec) }

        // La primera vez, el permiso de notificaciones lo pide la guía de bienvenida (explicando para qué es)
        if (WelcomeActivity.isDone(prefs) && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)

        if (library.size == 0) toast("No se encontraron presets en el APK")
        else if (savedMode == PresetLibrary.Mode.MI_WINAMP && library.mode != savedMode)
            toast("Toca el botón de los libros para elegir otra colección de presets")
    }

    /** Si la app se cerró sola la última vez, ofrece compartir el reporte (una sola vez por cierre). */
    private fun offerCrashReport() {
        val f = CrashLog.pending(this).firstOrNull() ?: return
        if (prefs.getString("crashSeen", "") == f.name) return
        prefs.edit().putString("crashSeen", f.name).apply()
        android.app.AlertDialog.Builder(this)
            .setTitle("Kosmofonic se cerró inesperadamente")
            .setMessage("Se guardó un reporte técnico de lo que pasó. ¿Lo compartes con quien te pasó la app? " +
                "Así se puede corregir. No incluye tu música ni datos personales.")
            .setPositiveButton("Compartir") { _, _ -> CrashLog.share(this, f.readText()) }
            .setNegativeButton("Ahora no", null)
            .show()
    }

    // El selector de archivos puede volver a una pantalla recreada: sin esto, «añadir» terminaba reemplazando la lista.
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(ESTADO_SUMAR, appendNext)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleViewIntent(intent)
    }

    /** "Abrir con Kosmofonic" desde otra app: agrega la canción y la reproduce. */
    private fun handleViewIntent(i: Intent?) {
        if (i?.action != Intent.ACTION_VIEW) return
        val uri = i.data ?: return
        i.action = null // no repetir al girar la pantalla
        keepPermission(uri)
        val name = runCatching { displayName(uri) }.getOrDefault("Pista")
        setQueue(listOf(uri to name))
    }

    override fun onStart() {
        CaptureService.instance?.setPaused(false)
        super.onStart()
        Diagnostics.onActivityStart(this)
        AudioTap.enabled = true
        actividadVisible = true
        actualizarEscenario()
        ui.post(ticker)
    }

    override fun onResume() {
        super.onResume()
        applySettings()
        viz.onResume()
        recargarFavoritas()     // pudieron cambiar en Mis playlists
        maybeAskFirstMusic()
    }

    /** Recién terminada la bienvenida y sin música en la lista: ofrecer elegirla (una sola vez). */
    private fun maybeAskFirstMusic() {
        val c = controller ?: return
        if (!WelcomeActivity.isDone(prefs) || prefs.getBoolean("firstMusicAsked", false)) return
        prefs.edit().putBoolean("firstMusicAsked", true).apply()
        if (c.mediaItemCount > 0) return
        android.app.AlertDialog.Builder(this)
            .setTitle("¿Ponemos música?")
            .setMessage("Elige tus canciones para empezar. \"Mi música\" muestra todo lo que tienes en el celular, " +
                "ordenado por artista, álbum y carpeta.")
            .setPositiveButton("Mi música") { _, _ -> openLibrary.launch(Intent(this, LibraryActivity::class.java)) }
            .setNeutralButton("Otras formas") { _, _ -> showAddMenu(ancla(), append = false) }
            .setNegativeButton("Después", null)
            .show()
    }

    // ---------- Ajustes ----------
    private val openSettings = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        when (r.data?.getStringExtra(SettingsActivity.EXTRA_ACTION)) {
            "backup" -> exportBackup.launch("kosmofonic-respaldo-" +
                java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()) + ".zip")
            "restore" -> importBackup.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
            "reconnect" -> reconnectMusic.launch(null)
        }
    }

    /** Lee los ajustes guardados y los aplica (al abrir y al volver de la pantalla de Ajustes). */
    private fun applySettings() {
        applyQuality(announce = false)
        ReplayGain.load(this)
        viz.presetSeconds = prefs.getFloat("presetSeconds", 25f).toDouble()
        viz.hardCuts = prefs.getBoolean(PrefHardCuts.CLAVE, PrefHardCuts.DEFECTO)
        viz.boost.amount = prefs.getFloat("beatBoost", 0f)
        library.shuffle = prefs.getBoolean("shuffle", true)
        mainWin.showRemaining = prefs.getBoolean("remaining", false)
        val showViz = prefs.getBoolean("showViz", true)
        viz.visibility = if (showViz) View.VISIBLE else View.GONE
        vizFrameRef.setBackgroundColor(if (showViz) Color.BLACK else K.CREMA)
        val guardado = ModoPantalla.de(prefs.getString(ModoPantalla.CLAVE, null))
        if (guardado != modo) cambiarModo(guardado)     // por ejemplo, tras restaurar un respaldo
        actualizarEscenario()
        refreshToggles()
        updatePlayState()
    }
    override fun onPause() { viz.onPause(); super.onPause() }

    // ---------- Ahorro automático ----------
    private fun chosenQuality() = VisualizerView.Quality.parse(prefs.getString("quality", null))

    /** El celular se está calentando de verdad: solo entonces se baja la resolución. */
    private fun overheated(): Boolean {
        val pm = getSystemService(android.os.PowerManager::class.java) ?: return false
        return Build.VERSION.SDK_INT >= 29 && pm.currentThermalStatus >= android.os.PowerManager.THERMAL_STATUS_SEVERE
    }

    /** Motivo para que MilkDrop ahorre por su cuenta, o null si no hace falta. */
    private fun autoSaverReason(): String? {
        if (!prefs.getBoolean("autoSaver", true)) return null
        val pm = getSystemService(android.os.PowerManager::class.java) ?: return null
        if (pm.isPowerSaveMode) return "el ahorro de batería del celular está activo"
        if (Build.VERSION.SDK_INT >= 29 && pm.currentThermalStatus >= android.os.PowerManager.THERMAL_STATUS_MODERATE)
            return "el celular está caliente"
        val bm = getSystemService(android.os.BatteryManager::class.java) ?: return null
        val level = bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (level in 1..15 && !bm.isCharging) return "batería al $level %"
        return null
    }

    /**
     * Ahorro automático en dos niveles, para que Ultra se mantenga lo más posible:
     *  - suave (ahorro del celular, batería ≤ 15 %, calor moderado): misma resolución, 30 cps
     *  - fuerte (calor severo): baja a Ahorro para proteger el celular
     */
    private fun applyQuality(announce: Boolean) {
        val chosen = chosenQuality()
        val reason = autoSaverReason()
        val strong = reason != null && overheated() && chosen != VisualizerView.Quality.AHORRO
        val q = if (strong) VisualizerView.Quality.AHORRO else chosen
        if (q != viz.quality) viz.quality = q
        viz.fpsCap = if (reason != null) 30 else 0
        val acting = reason != null && (strong || q.fps > 30) // ¿de verdad cambió algo?
        if (::qBtn.isInitialized) { qBtn.text = q.label + if (acting) " ⚡" else ""; qBtn.on = acting }
        val key = if (acting) "$reason/$strong" else null
        if (announce && key != autoReason) {
            when {
                strong -> flash("⚡ MilkDrop en Ahorro: $reason")
                acting -> flash("⚡ MilkDrop a 30 cps: $reason")
                else -> flash("MilkDrop vuelve a calidad ${chosen.label}")
            }
        }
        autoReason = key
    }

    override fun onStop() {
        // MilkDrop deja de dibujarse, pero la captura en vivo sigue alimentando AudioTap.
        actividadVisible = false
        viz.active = false
        AudioTap.enabled = CaptureService.active
        ui.removeCallbacks(ticker)
        saveQueue(force = true)
        Diagnostics.onActivityStop(this)
        super.onStop()
    }

    override fun onDestroy() {
        eqDialogo?.dismiss()
        deckCola.cerrar()
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        super.onDestroy()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW) PlaylistCovers.vaciar()
    }

    /**
     * La conexión con el reproductor vive mientras exista la pantalla (no se suelta al abrir
     * el selector de archivos). Si eliges canciones antes de que conecte, se guardan y se
     * reproducen en cuanto esté listo.
     */
    private fun connectPlayer() {
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        controllerFuture = future
        future.addListener({
            val c = runCatching { future.get() }.getOrElse { e ->
                toast("No pude conectar con el reproductor: ${e.message}")
                return@addListener
            }
            controller = c
            c.addListener(playerListener)
            updateTitle(); updatePlayState()
            // Fuente de verdad única: el servicio ya restauró la cola. La pantalla solo restaura como respaldo si el
            // reproductor está vacío y no hay cola entrante pendiente (RestauracionCola; mismo comportamiento de antes).
            if (RestauracionCola.pantallaDebeRestaurar(ordenes.hayReemplazo(ColaGuard.marca()), c.mediaItemCount)) restoreQueue(c)
            finishQueueReload()   // si una restauración dejó la cola esperando (cancelaron el selector o se recreó la pantalla), se completa aquí
            reconexionEnEspera?.let { reconexionEnEspera = null; reconectar(it) }
            // El servicio ya restauró la cola en su posición: no es un "stop", es una pausa.
            // Sin esto, Play reiniciaba la canción desde 0 (fallo #20 del build 42).
            if (c.mediaItemCount > 0 && c.currentPosition > 0) stopped = false
            val entrega = ordenes.tomar(ColaGuard.marca())
            entrega.vigentes.forEach { aplicar(c, it) }
            if (entrega.descartadas > 0) toast("No apliqué ${entrega.descartadas} pedido(s) que quedaron atrasados. Vuelve a pedirlo.")
            if (revisarColaAlConectar) revisarCola()
            plPanel.refresh()
            checkMusicAccess()
            if (!isFinishing && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) maybeAskFirstMusic()
        }, ContextCompat.getMainExecutor(this))
    }

    // ---------- Reproducción ----------
    private val playerListener = object : Player.Listener {
        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) { updateTitle(); actualizarDeck() }
        override fun onIsPlayingChanged(isPlaying: Boolean) = updatePlayState()
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            updateTitle(); plPanel.refresh(); saveQueue(force = true)
            deckCola.refrescar(); actualizarDeck()
        }
        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            plPanel.refresh(); saveQueue(force = true)
            deckCola.refrescar(); actualizarDeck()
        }
        override fun onPlayerError(error: androidx.media3.common.PlaybackException) { plPanel.refresh() }
    }

    private val ticker = object : Runnable {
        override fun run() {
            controller?.let { c ->
                if (++tick % 4 == 0) updateTitle()
                saveQueue()
                val pos = c.currentPosition.coerceAtLeast(0)
                val dur = c.duration
                mainWin.positionMs = pos
                mainWin.durationMs = dur.coerceAtLeast(0)
                actualizarProgresoExterno()
                if (c.isPlaying) stopped = false
                mainWin.playState = if (c.isPlaying) 1 else if (stopped || c.mediaItemCount == 0) 0 else 2
                mainWin.shuffle = c.shuffleModeEnabled
                mainWin.repeat = c.repeatMode != Player.REPEAT_MODE_OFF
                mainWin.volume = c.volume
                mainWin.khz = AudioTap.sampleRate / 1000
                mainWin.stereo = AudioTap.channels >= 2
                mainWin.tick()
            }
            viz.playing = controller?.isPlaying == true || CaptureService.active
            if (CaptureService.active) {
                mainWin.playState = 1
                mainWin.title = CaptureService.status.title
            }
            // También corrige el botón si el arranque falló antes de marcar la captura como activa.
            if (CaptureService.active != lastCapture || captureBtn.on != CaptureService.active) {
                lastCapture = CaptureService.active
                setCaptureUi(lastCapture)
                if (!lastCapture) { mainWin.title = "KOSMOFONIC"; updateTitle() }
                updatePlayState()
                actualizarEscenario()
            }
            actualizarDeck()
            if (tick % 40 == 0) applyQuality(announce = true) // cada ~10 s: batería y temperatura
            if (tick % 4 == 0) { refreshSleep(); refreshOverlay() }
            ui.postDelayed(this, 250)
        }
    }

    private fun itemFor(uri: String, name: String? = null): MediaItem =
        MediaItem.Builder()
            .setMediaId(uri)
            .setRequestMetadata(
                MediaItem.RequestMetadata.Builder()
                    .setMediaUri(Uri.parse(uri))
                    .setExtras(Bundle().apply { putString(PlaybackService.EXTRA_NAME, name ?: TrackInfo.fileName(this@MainActivity, uri)) })
                    .build()
            )
            .build()

    /** stripExt: los nombres de archivo traen extensión (".mp3"); los títulos de la Biblioteca no. */
    private fun mediaOf(items: List<Pair<Uri, String>>, stripExt: Boolean): List<MediaItem> = items.map { (uri, name) ->
        MediaItem.Builder()
            .setMediaId(uri.toString())
            .setRequestMetadata(
                MediaItem.RequestMetadata.Builder()
                    .setMediaUri(uri)
                    .setExtras(Bundle().apply {
                        putString(PlaybackService.EXTRA_NAME, if (stripExt) name.substringBeforeLast('.') else name)
                    })
                    .build()
            )
            .build()
    }

    private fun playNext(items: List<Pair<Uri, String>>) =
        ordenar(Orden(ComoEntra.SIGUIENTE, items.map { it.first.toString() to it.second }))

    private fun setQueue(items: List<Pair<Uri, String>>, append: Boolean = false, start: Int = 0, stripExt: Boolean = true) =
        ordenar(Orden(if (append) ComoEntra.AL_FINAL else ComoEntra.REEMPLAZAR, items.map { it.first.toString() to it.second }, start, stripExt))

    /** Toda orden de reproducción pasa por aquí: se aplica ya o se guarda completa hasta que conecte. */
    private fun ordenar(o: Orden) {
        if (!colaAbierta()) return
        val c = controller ?: run {
            ordenes.anotar(o)
            toast("Conectando con el reproductor…")
            return
        }
        aplicar(c, o)
    }

    /** Con la cola cerrada avisa y devuelve false: nada se cambia en el reproductor (KOS-32). */
    private fun colaAbierta(): Boolean {
        val motivo = PuertaCola.motivoParaNoCambiar { finishQueueReload() } ?: return true
        toast(motivo)
        return false
    }

    private fun aplicar(c: MediaController, o: Orden) {
        if (o.items.isEmpty()) return
        val media = o.items.map { (uri, nombre) ->
            if (nombre == null) itemFor(uri)
            else mediaOf(listOf(Uri.parse(uri) to nombre), o.quitarExtension).single()
        }
        // Con la radio puesta, tu lista está guardada y no en el reproductor: sumar no se puede; reemplazarla se pregunta.
        if (RadioReglas.esRadio(c.currentMediaItem?.mediaId)) {
            if (o.como != ComoEntra.REEMPLAZAR) { toast(AVISO_RADIO); return }
            android.app.AlertDialog.Builder(this)
                .setTitle("¿Dejar la radio y cambiar tu lista?")
                .setMessage("Estas ${media.size} canción(es) reemplazarán la lista que tenías antes de la radio.")
                .setPositiveButton("Reemplazar") { _, _ -> if (colaAbierta()) controller?.let { reemplazarCola(it, media, o.inicio); saveQueue(force = true) } }
                .setNegativeButton("Cancelar", null)
                .show()
            return
        }
        val hayCola = c.mediaItemCount > 0
        when {
            o.como == ComoEntra.AL_FINAL && hayCola -> {
                c.addMediaItems(media)
                toast("${media.size} canción(es) agregada(s) a la lista")
            }
            o.como == ComoEntra.SIGUIENTE && hayCola -> {
                c.addMediaItems(c.currentMediaItemIndex + 1, media)
                toast(if (media.size == 1) "Sonará después de la actual" else "${media.size} canciones sonarán después de la actual")
            }
            else -> reemplazarCola(c, media, o.inicio)
        }
        saveQueue(force = true)
    }

    private fun reemplazarCola(c: MediaController, media: List<MediaItem>, inicio: Int) {
        c.setMediaItems(media, inicio.coerceIn(0, media.size - 1), 0)
        c.prepare()
        stopped = false
        c.play()
        toast("${media.size} canción(es) en la lista")
    }

    // ---------- Radio (el mismo reproductor; la emisora ocupa el lugar de la lista mientras suena) ----------
    private fun enRadio() = RadioReglas.esRadio(controller?.currentMediaItem?.mediaId)

    /** Para lo que cambia o guarda tu lista: con la radio puesta avisa y devuelve false. */
    private fun soloConMiMusica(): Boolean {
        if (!enRadio()) return true
        toast(AVISO_RADIO)
        return false
    }

    /** Lo que la emisora dice que suena (metadatos ICY), si lo dice. */
    private fun sonandoEnEmisora(nombre: String): String? =
        controller?.mediaMetadata?.title?.toString()?.takeIf { it.isNotBlank() && it != nombre }

    private fun abrirRadio() = startActivity(Intent(this, RadioActivity::class.java))

    private fun volverAMiMusica() {
        val radio = PlaybackService.radio ?: return toast("El reproductor no está listo")
        radio.volverAMiMusica()?.let { toast(it) } ?: run { stopped = false }
    }

    private fun updateTitle() {
        val c = controller ?: return
        // El título sale de la misma fuente que la lista (etiquetas del archivo o su nombre), no de los
        // metadatos de la sesión: esos podían quedarse con la canción anterior cuando la nueva no trae etiquetas.
        val uri = c.currentMediaItem?.mediaId?.takeIf { it.isNotEmpty() }
        val radio = RadioReglas.esRadio(uri)
        var t = ""
        if (radio) {
            val nombre = NombresRadio.de(uri.orEmpty())
            t = listOfNotNull(nombre, sonandoEnEmisora(nombre)).joinToString(" · ")
        } else if (uri != null) {
            t = TrackInfo.label(this, uri)
            if (TrackInfo.peek(uri) == null) TrackInfo.load(this, uri) { updateTitle() }
        }
        val n = if (radio) "En directo: " else if (c.mediaItemCount > 0) "${c.currentMediaItemIndex + 1}. " else ""
        if (!CaptureService.active) mainWin.title = if (t.isBlank()) "KOSMOFONIC" else "$n$t"
        songText = t
        updateKbps()
    }

    private val fileTitles = HashMap<String, String>()
    private fun fileTitle(mediaId: String): String = fileTitles.getOrPut(mediaId) {
        runCatching { displayName(Uri.parse(mediaId)).substringBeforeLast('.') }.getOrDefault("")
    }

    private fun updatePlayState() {
        val playing = controller?.isPlaying == true
        playBtn.text = if (playing) "❚❚" else "▶"
        val sounding = playing || CaptureService.active
        if (sounding && prefs.getBoolean("keepScreen", true)) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    // ---------- Ventana principal con skin ----------
    /**
     * Botón «anterior» combinado, compartido por el botón de la skin y el de la barra flotante de MilkDrop:
     * si la actual lleva más de 3 s (o no hay anterior) reinicia; si no, va a la anterior; sin canciones no hace nada.
     * Usa solo seek, así que conserva el estado de reproducción o pausa. La notificación/pantalla de bloqueo usan la
     * misma regla a través de seekToPrevious() del reproductor (ver PlaybackService.maxSeekToPreviousPositionMs).
     */
    private fun anteriorCombinado() {
        val c = controller ?: return
        when (ControlAnterior.decidir(c.mediaItemCount > 0, c.currentPosition, c.hasPreviousMediaItem())) {
            AccionAnterior.NADA -> {}
            AccionAnterior.REINICIAR -> c.seekTo(0)
            AccionAnterior.ANTERIOR -> c.seekToPreviousMediaItem()
        }
    }

    /** «Play» desde cualquier control: prepara el reproductor si hace falta (ver [Arranque]). */
    private fun sonar(c: MediaController) {
        val estado = c.playbackState
        if (Arranque.preparar(estado)) c.prepare()
        if (Arranque.volverAlInicio(estado)) c.seekTo(0)
        stopped = false
        c.play()
    }

    private val mainListener = object : MainWindowView.Listener {
        override fun onPrev() { if (enRadio()) toast(SIN_SALTOS) else anteriorCombinado() }
        override fun onPlay() {
            val c = controller ?: return
            if (c.mediaItemCount == 0) { showAddMenu(mainWin, append = false); return }
            if (stopped) c.seekTo(0)
            sonar(c)
        }
        override fun onPause() {
            // En directo, pausar también mientras conecta.
            controller?.let { if (it.isPlaying || (enRadio() && it.playWhenReady)) it.pause() else if (!stopped) sonar(it) }
        }
        override fun onStop() { controller?.let { it.pause(); it.seekTo(0) }; stopped = true }
        override fun onNext() { if (enRadio()) toast(SIN_SALTOS) else controller?.seekToNextMediaItem() }
        override fun onEject() { showAddMenu(mainWin, append = false) }
        override fun onSeek(fraction: Float) { controller?.let { if (it.duration > 0) it.seekTo((it.duration * fraction).toLong()) } }
        override fun onVolume(v: Float) {
            controller?.volume = v
            // Persistir SOLO la intención del usuario (AUD-08). La atenuación del temporizador mueve el volumen del
            // reproductor por otro camino y nunca llega aquí, así que no puede guardarse un volumen atenuado.
            prefs.edit { putFloat(EstadoReproductor.CLAVE_VOLUMEN, EstadoReproductor.volumenValido(v)) }
        }
        override fun onShuffle() { if (soloConMiMusica()) controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
        override fun onRepeat() {
            if (soloConMiMusica()) controller?.let { it.repeatMode = if (it.repeatMode == Player.REPEAT_MODE_OFF) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF }
        }
        override fun onEq() {
            val show = eqWin.visibility != View.VISIBLE
            eqWin.visibility = if (show) View.VISIBLE else View.GONE
            mainWin.eqOn = show
            mainWin.invalidate()
        }
        override fun onBalance(b: Float) { EqSettings.balance = b; EqSettings.changed(); EqSettings.save(this@MainActivity) }
        override fun onPlaylist() { togglePlaylist() }
        override fun onTitleTap() { showSkinMenu(mainWin) }
    }

    /** kbps promedio = tamaño del archivo / duración (lo mismo que muestra Winamp en VBR). */
    private fun updateKbps() {
        val c = controller ?: return
        val id = c.currentMediaItem?.mediaId
        if (kbpsPedido.cambiaA(id)) mainWin.kbps = 0          // nunca se muestra el dato de la canción anterior
        val dur = c.duration
        if (id == null || RadioReglas.esRadio(id) || dur <= 0) return
        val comprobante = kbpsPedido.pedir() ?: return
        Thread {
            val len = runCatching { DocumentFile.fromSingleUri(this, Uri.parse(id))?.length() ?: 0L }.getOrDefault(0L)
            val k = if (len > 0) (len * 8 / dur).toInt() else 0 // bytes*8/ms = kbit/s
            runOnUiThread { if (kbpsPedido.vigente(comprobante)) mainWin.kbps = k.coerceIn(0, 999) }
        }.start()
    }

    // ---------- Respaldo y restauración ----------
    /** Dice SOLO lo que se sabe de los datos (ver [FalloRestauracion]): intactos, revertidos o inciertos. */
    private fun showRestoreFailure(x: Throwable) {
        val (titulo, texto) = FalloRestauracion.mensaje(x)
        val estado = (x as? BackupException)?.estadoDatos
        val b = android.app.AlertDialog.Builder(this).setTitle(titulo).setMessage(texto)
        if (estado == EstadoDatos.INTACTOS || estado == EstadoDatos.REVERTIDOS) b.setPositiveButton("Entendido", null)
        else {                                   // INCIERTOS (o un error desconocido, que se trata igual)
            b.setCancelable(false)
            b.setPositiveButton("Reintentar deshacer") { _, _ ->
                Thread {
                    val r = Backup.recuperar(this)
                    runOnUiThread {
                        finishQueueReload()            // solo hace algo si la recuperación se logró
                        if (r.fallida || r.huboInterrupcion) showRecovery(r)
                        else android.app.AlertDialog.Builder(this).setTitle("Sin restauraciones pendientes en el registro")
                            .setMessage("El registro no muestra nada por deshacer, pero eso no prueba que todo esté bien: revisa tus listas y ajustes antes de seguir.")
                            .setPositiveButton("Entendido", null).show()
                    }
                }.start()
            }
            b.setNegativeButton("Cerrar", null)
        }
        b.show()
    }

    /**
     * Carga en el reproductor la cola que quedó en disco tras restaurar y, SOLO si lo logró, abre la compuerta de escritura.
     * Si no hay controlador todavía (o falla), la compuerta sigue cerrada y se reintenta al conectar el controlador.
     * Si la cola restaurada está vacía, se vacía también la del reproductor: la vieja no debe sobrevivir en memoria.
     */
    private fun finishQueueReload(): Boolean = ColaGuard.completarRecarga {
        val ok = controller != null && PlaybackService.recargarCola?.invoke() == true
        if (ok) stopped = false
        ok
    }

    /**
     * Resultado de comprobar al arrancar si una restauración quedó a medias. Un fallo NO es un aviso informativo: es un
     * diálogo que no se cierra tocando fuera, con «Reintentar», y mientras siga sin resolverse la app rechaza restaurar y respaldar.
     */
    private fun showRecovery(rec: RestoreEngine.Recuperacion) {
        if (rec.fallida) {
            android.app.AlertDialog.Builder(this)
                .setTitle("Una restauración interrumpida NO se pudo deshacer")
                .setMessage(rec.detalle + "\n\nTus datos pueden estar a medias. Mientras no se resuelva, la app no restaurará ni respaldará nada más. " +
                    "Lo anterior sigue guardado dentro de la app y no se guardará ningún cambio en tus listas ni en la cola. " +
                    "Toca «Reintentar»; si vuelve a fallar, mándame este texto.")
                .setPositiveButton("Reintentar") { _, _ ->
                    Thread { val r = Backup.recuperar(this); runOnUiThread { finishQueueReload(); showRecovery(r) } }.start()
                }
                .setNegativeButton("Cerrar", null)
                .setNeutralButton("Archivos con problemas") { _, _ -> startActivity(Intent(this, RescateActivity::class.java)) }
                .setCancelable(false)
                .show()
        } else if (rec.huboInterrupcion) {
            android.app.AlertDialog.Builder(this).setTitle("Se deshizo una restauración a medias")
                .setMessage(rec.detalle).setPositiveButton("Entendido", null).show()
        }
    }

    private val exportBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) return@registerForActivityResult
        saveQueue(force = true)
        Thread {
            val r = runCatching { Backup.export(this, uri) }
            runOnUiThread {
                r.onSuccess { if (!isFinishing && !isDestroyed) BackupUi.dialogoExportado(this, it) else toast("Respaldo guardado") }
                 .onFailure { toast("No pude crear el respaldo: ${it.message}") }
            }
        }.start()
    }

    private val importBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        Thread {
            val r = runCatching { Backup.restore(this, uri) }
            runOnUiThread {
                r.onSuccess {
                    EqSettings.load(this)
                    BackupUi.dialogoRestaurado(this, it,
                        BackupUi.resumen(it) + "\n" +
                            "Para que tus listas vuelvan a sonar, elige la carpeta donde está tu música " +
                            "(por ejemplo \"Download\" o \"Music\"). Kosmofonic buscará cada canción por su nombre " +
                            "y te pedirá confirmar las que no pueda identificar con seguridad.",
                        alElegir = { reconnectMusic.launch(null) },
                        alAhoraNo = { finishQueueReload(); recreate() })
                }.onFailure { showRestoreFailure(it) }
            }
        }.start()
    }

    private val reconnectMusic = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree == null) {
            // Cancelar el selector tras restaurar equivale a «Ahora no»: se carga la cola restaurada (nunca queda la vieja
            // en memoria) y recién entonces se abre la compuerta. Fuera de ese caso (reconexión desde el menú) no pasa nada.
            if (ColaGuard.recargaPendiente()) { finishQueueReload(); recreate() }
            return@registerForActivityResult
        }
        keepPermission(tree)
        reconectar(tree)
    }

    /** Carpeta elegida mientras el reproductor aún no conectaba: se busca en cuanto la cola restaurada esté cargada. */
    private var reconexionEnEspera: Uri? = null

    private fun reconectar(tree: Uri) {
        when (PreparacionReconexion.preparar { finishQueueReload() }) {
            PreparacionReconexion.Estado.FALTA_RECARGAR ->
                if (controller == null) { reconexionEnEspera = tree; toast("Cargando la cola restaurada…") }
                else toast("No pude cargar la cola restaurada, así que no busqué. Inténtalo otra vez desde Ajustes.")
            PreparacionReconexion.Estado.BLOQUEADA -> toast(PlaylistStore.RESTAURANDO)
            PreparacionReconexion.Estado.LISTA -> buscarMusica(tree)
        }
    }

    private fun buscarMusica(tree: Uri) {
        toast("Buscando tus canciones…")
        Thread {
            val res = runCatching { Backup.reconnect(this, tree) }
            runOnUiThread {
                PreparacionReconexion.terminar(res, fallo = { toast("No pude revisar esa carpeta: ${it.message}") }, exito = { r ->
                    toast("Ninguna canción se cambió sola: ${r.pending} por revisar" +
                        (if (r.missing + r.suspicious > 0) "; ${r.missing + r.suspicious} sin archivo que proponer" else ""))
                    prefs.edit().putBoolean("needReconnect", false).apply()
                    FailedTracks.clear(this)
                    TrackInfo.forgetUnreadable()
                    // Reconectar no cambia ninguna lista: la cola en memoria NO se recarga desde disco (podría tener un cambio aún
                    // sin guardar y se perdería la posición).
                    controller?.let {
                        if (it.mediaItemCount == 0) restoreQueue(it) else if (it.playbackState == Player.STATE_IDLE) it.prepare()
                    }
                    plPanel.refresh()
                    // Lo que no se pudo identificar con seguridad NO se cambió: se revisa canción por canción
                    BackupUi.revisarPendientes(this, cambiosDeCola) { plPanel.refresh() }
                })
            }
        }.start()
    }

    // ---------- Accesibilidad de las ventanas dibujadas ----------
    /**
     * Los controles se dibujan en un Canvas y TalkBack no los distingue: EQ, PL, ON y PRESETS se ofrecen además como
     * acciones de su ventana. Los deslizadores todavía no son accesibles uno por uno (pendiente).
     */
    private fun prepararAccesibilidad() {
        mainWin.contentDescription = "Reproductor"
        ViewCompat.addAccessibilityAction(mainWin, "Abrir o cerrar el ecualizador") { _, _ -> mainListener.onEq(); true }
        ViewCompat.addAccessibilityAction(mainWin, "Abrir o cerrar la lista") { _, _ -> mainListener.onPlaylist(); true }
        ViewCompat.addAccessibilityAction(mainWin, "Abrir mi música") { _, _ -> openLibrary.launch(Intent(this, LibraryActivity::class.java)); true }
        ViewCompat.addAccessibilityAction(eqWin, "Activar o desactivar el ecualizador") { _, _ ->
            EqSettings.enabled = !EqSettings.enabled
            EqSettings.changed()
            eqListener.onEqChanged()
            eqWin.invalidate()
            true
        }
        ViewCompat.addAccessibilityAction(eqWin, "Elegir un preset") { _, _ -> eqListener.onPresets(eqWin); true }
        ViewCompat.addAccessibilityAction(eqWin, "Cerrar el ecualizador") { _, _ -> eqListener.onClose(); true }
        describirEq()
    }

    private fun describirEq() {
        eqWin.contentDescription = (if (EqSettings.enabled) "Ecualizador activado" else "Ecualizador desactivado") +
            ". " + PresetActual.titulo(EqSettings.gainsDb, EqSettings.preampDb, true)
    }

    // ---------- Ecualizador ----------
    private val eqListener = object : EqWindowView.Listener {
        override fun onEqChanged() { EqSettings.save(this@MainActivity); describirEq() }
        override fun onClose() { val d = eqDialogo; if (d != null) d.dismiss() else mainListener.onEq() }
        override fun onPresets(anchor: View) {
            // Diálogo de una sola elección: marca el preset que está puesto (ninguno si el ajuste es manual).
            val nombres = EqSettings.PRESETS.map { it.first }.toTypedArray()
            android.app.AlertDialog.Builder(this@MainActivity)
                .setTitle(PresetActual.titulo(EqSettings.gainsDb, EqSettings.preampDb, EqSettings.enabled))
                .setSingleChoiceItems(nombres, PresetActual.indice(EqSettings.gainsDb, EqSettings.preampDb)) { d, i ->
                    EqSettings.aplicarPreset(i); EqSettings.save(this@MainActivity)
                    describirEq()
                    eqWin.invalidate()
                    toast("Ecualizador: ${nombres[i]}")
                    d.dismiss()
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }
    }

    // ---------- Lista de reproducción ----------
    /** Habilitado solo mientras la lista está encima de MilkDrop; cierra reusando [togglePlaylist] (la misma vía que la «✕»). */
    private val cerrarListaAtras = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { if (plPanel.isVisible) togglePlaylist() }
    }

    private fun togglePlaylist() {
        val show = plPanel.visibility != View.VISIBLE
        plPanel.visibility = if (show) View.VISIBLE else View.GONE
        mainWin.plOn = show
        actualizarEscenario() // con la lista encima, MilkDrop deja de dibujarse
        if (!show) plPanel.clearSearch()
        cerrarListaAtras.isEnabled = show   // atrás cierra la lista solo mientras está visible
        mainWin.invalidate()
        if (show) { plPanel.refresh(); plPanel.scrollToCurrent() }
    }

    private val plHost = object : PlaylistPanel.Host {
        override fun count() = controller?.mediaItemCount ?: 0
        override fun uriAt(i: Int) = controller?.getMediaItemAt(i)?.mediaId ?: ""
        override fun currentIndex() = controller?.currentMediaItemIndex ?: -1
        override fun play(i: Int) {
            val c = controller ?: return
            c.seekTo(i, 0); sonar(c)
        }
        override fun onClose() = togglePlaylist()

        override fun onLongPress(i: Int, anchor: View) {
            val c = controller ?: return
            if (!soloConMiMusica()) return
            val elegida = SeleccionCola(currentUris(), i)
            val m = PopupMenu(this@MainActivity, anchor)
            m.menu.add(0, 1, 0, "▶ Reproducir ahora")
            m.menu.add(0, 2, 1, "⤵ Reproducir después de la actual")
            m.menu.add(0, 3, 2, "▲ Subir")
            m.menu.add(0, 4, 3, "▼ Bajar")
            m.menu.add(0, 5, 4, "✕ Quitar de la lista")
            val uriElegida = currentUris().getOrNull(i)
            if (uriElegida != null) m.menu.add(0, 6, 5, if (uriElegida in favoritas) "☆ Quitar de favoritas" else "★ Añadir a favoritas")
            m.setOnMenuItemClickListener { item ->
                if (item.itemId == 6) { uriElegida?.let { alternarFavorita(it) }; return@setOnMenuItemClickListener true }
                if (item.itemId != 1 && !colaAbierta()) return@setOnMenuItemClickListener true    // 1 = oírla: no cambia la lista
                if (!elegida.vigente(currentUris())) { colaCambio(); return@setOnMenuItemClickListener true }
                val n = c.mediaItemCount
                when (item.itemId) {
                    1 -> play(i)
                    2 -> {
                        val cur = c.currentMediaItemIndex
                        val to = if (i > cur) cur + 1 else cur
                        if (i != cur) c.moveMediaItem(i, to.coerceIn(0, n - 1))
                    }
                    3 -> if (i > 0) c.moveMediaItem(i, i - 1)
                    4 -> if (i < n - 1) c.moveMediaItem(i, i + 1)
                    5 -> c.removeMediaItem(i)
                }
                true
            }
            m.show()
        }

        override fun onAdd(anchor: View) = showAddMenu(anchor, append = true)

        override fun onRemove(anchor: View) {
            val c = controller ?: return
            if (!soloConMiMusica()) return
            val sel = plPanel.selectedIndex.takeIf { it in 0 until c.mediaItemCount } ?: c.currentMediaItemIndex
            val m = PopupMenu(this@MainActivity, anchor)
            val elegida = SeleccionCola(currentUris(), sel)
            if (sel >= 0 && c.mediaItemCount > 0) m.menu.add(0, 1, 0, "Quitar: ${TrackInfo.label(this@MainActivity, uriAt(sel))}")
            m.menu.add(0, 2, 1, "Vaciar toda la lista")
            m.setOnMenuItemClickListener { item ->
                if (item.itemId != 1) confirmarVaciado()
                else if (colaAbierta()) { if (elegida.vigente(currentUris())) c.removeMediaItem(sel) else colaCambio() }
                true
            }
            m.show()
        }

        override fun onLists(anchor: View) {
            val names = PlaylistStore.names(this@MainActivity)
            val m = PopupMenu(this@MainActivity, anchor)
            m.menu.add(0, 1, 0, "💾 Guardar la cola actual como playlist…")
            m.menu.add(0, 2, 1, "🎶 Mis playlists…" + if (names.isEmpty()) "" else " (${names.size})")
            m.setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    1 -> askSaveList()
                    2 -> openPlaylists.launch(Intent(this@MainActivity, PlaylistsActivity::class.java))
                }
                true
            }
            m.show()
        }
    }

    /**
     * Agregar música: la Biblioteca es lo más cómodo (toda la música del celular, sin elegir carpetas).
     * append = true suma al final de la lista (botón + de la lista); false la reemplaza (⏏ o Play sin música).
     */
    private fun showAddMenu(anchor: View, append: Boolean) {
        if (append && !soloConMiMusica()) return
        val m = PopupMenu(this, anchor)
        val tail = if (append && (controller?.mediaItemCount ?: 0) > 0) " (se suman al final)" else ""
        m.menu.add(0, 9, 0, "📚 Mi música: artistas, álbumes, carpetas…")
        m.menu.add(0, 1, 1, "🎵 Elegir canciones sueltas…$tail")
        m.menu.add(0, 2, 2, "📁 Una carpeta completa…$tail")
        m.menu.add(0, 10, 3, "📻 Radio mundial…")
        if (enRadio()) m.menu.add(0, 11, 4, "↩ Volver a mi música")
        m.setOnMenuItemClickListener { item ->
            if (item.itemId == 10) { abrirRadio(); return@setOnMenuItemClickListener true }
            if (item.itemId == 11) { volverAMiMusica(); return@setOnMenuItemClickListener true }
            if (item.itemId == 9) { openLibrary.launch(Intent(this, LibraryActivity::class.java)); return@setOnMenuItemClickListener true }
            appendNext = append
            if (item.itemId == 1) pickFiles.launch(arrayOf("audio/*")) else pickFolder.launch(null)
            true
        }
        m.show()
    }

    private fun colaCambio() = toast("La lista cambió mientras el menú estaba abierto. No hice nada; vuelve a abrirlo.")

    /** Vaciar detiene la música y no se puede deshacer: siempre se confirma (KOS-20). «Cancelar» no toca nada. */
    private fun confirmarVaciado() {
        val n = controller?.mediaItemCount ?: 0
        if (n == 0 || !soloConMiMusica()) return
        android.app.AlertDialog.Builder(this)
            .setTitle("¿Vaciar la lista?")
            .setMessage("Se quitarán $n canciones de la cola y la música se detendrá. Tus playlists guardadas no cambian.")
            .setPositiveButton("Vaciar") { _, _ -> if (colaAbierta()) controller?.let { it.stop(); it.clearMediaItems(); stopped = true } }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun currentUris(): List<String> {
        val c = controller ?: return emptyList()
        return List(c.mediaItemCount) { c.getMediaItemAt(it).mediaId }
    }

    /** La revisión de la cola activa necesita el reproductor: si aún no conecta, se abre en cuanto lo haga. */
    private var revisarColaAlConectar = false

    private fun revisarCola() {
        if (controller == null) { revisarColaAlConectar = true; return }
        revisarColaAlConectar = false
        if (!soloConMiMusica()) return
        BackupUi.revisarPendientes(this, cambiosDeCola, PlaylistStore.CURRENT) { plPanel.refresh() }
    }

    /** La lista en curso ahora la guarda el servicio de reproducción (QueueStore); la pantalla ya no escribe. */
    @Suppress("UNUSED_PARAMETER")
    private fun saveQueue(force: Boolean = false) = Unit

    /**
     * Cambios a la lista en curso pedidos desde la revisión de pendientes. Los ejecuta el servicio ([PlaybackService.cola]);
     * aquí no se escribe ningún archivo de la cola. Los datos de la candidata se consultan en un hilo de fondo y, ya en el
     * hilo principal, [OperacionCola] comprueba y reemplaza sin nada en medio.
     */
    private val cambiosDeCola = object : BackupUi.CambioEnCola {
        private fun cola(): ReproductorCola? = if (controller == null) null else PlaybackService.cola

        override fun enMemoria(): List<String>? = cola()?.uris()

        override fun cambiar(p: Pendiente, mostrada: Candidate, alTerminar: (Motivo?) -> Unit) {
            if (enRadio()) return alTerminar(Motivo.EN_RADIO)
            val app = applicationContext
            Thread {
                val rev = runCatching { Revalidacion.de(p.referencia, mostrada, Backup.consultar(app, mostrada, p.referencia)) }
                    .getOrDefault(Revalidacion.NoAccesible)
                val bloqueada = Backup.restauracionBloquea(app)
                runOnUiThread {
                    if (bloqueada) alTerminar(Motivo.RESTAURACION_EN_CURSO)
                    else OperacionCola.cambiar(app.filesDir, p, mostrada, rev, cola(), { Backup.colaEnDisco(app) }) { r -> avisar(r, alTerminar) }
                }
            }.start()
        }

        override fun reintentar(p: Pendiente, alTerminar: (Motivo?) -> Unit) {
            if (enRadio()) return alTerminar(Motivo.EN_RADIO)
            val app = applicationContext
            OperacionCola.reintentar(app.filesDir, p, cola(), { Backup.colaEnDisco(app) }) { r -> avisar(r, alTerminar) }
        }

        private fun avisar(r: RevisionPendientes.Resultado, alTerminar: (Motivo?) -> Unit) {
            runOnUiThread { alTerminar((r as? RevisionPendientes.Resultado.NoAplicada)?.motivo) }
        }
    }

    private fun restoreQueue(c: MediaController) {
        val l = QueueStore.load(this) ?: return
        if (l.uris.isEmpty()) return
        c.setMediaItems(l.uris.map { itemFor(it) }, l.index.coerceIn(0, l.uris.size - 1), l.positionMs)
        c.prepare()
        stopped = false // queda en pausa, lista para continuar
    }

    private var favoritas: Set<String> = emptySet()

    private fun recargarFavoritas() {
        val app = applicationContext
        Thread {    // leer las listas puede tardar: fuera del hilo de la pantalla
            val f = PlaylistStore.favoritas(app)
            runOnUiThread { if (!isDestroyed) { favoritas = f; actualizarDeck() } }
        }.start()
    }

    /** Marca o desmarca una canción local. La radio no entra: no es un archivo tuyo. */
    private fun alternarFavorita(uri: String) {
        if (RadioReglas.esRadio(uri)) { toast("Las emisoras se guardan con la estrella de la pantalla de radio."); return }
        val app = applicationContext
        Thread {
            val r = runCatching {
                val meta = Reconocimiento.alinear(listOf(uri), QueueStore.load(app)?.pistas?.filter { it.uri == uri }?.take(1))?.firstOrNull()
                PlaylistStore.alternarFavorita(app, uri, meta)
            }
            runOnUiThread {
                toast(when (if (r.isSuccess) r.getOrNull() else ResultadoFavorita.FALLO) {
                    ResultadoFavorita.ANADIDA -> "Añadida a «${PlaylistRepo.FAVORITAS}»"
                    ResultadoFavorita.QUITADA -> "Quitada de tus favoritas"
                    ResultadoFavorita.FALLO -> "No pude guardar tus favoritas; no cambié nada."
                    null -> PlaylistStore.RESTAURANDO
                })
                if (!isDestroyed) recargarFavoritas()
            }
        }.start()
    }

    private fun askSaveList() {
        if (!soloConMiMusica()) return
        if (currentUris().isEmpty()) { toast("La lista está vacía"); return }
        val input = android.widget.EditText(this).apply { hint = "Nombre de la lista"; setSingleLine() }
        android.app.AlertDialog.Builder(this)
            .setTitle("Guardar la cola como playlist")
            .setView(input)
            .setPositiveButton("Guardar") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) { toast("Ponle un nombre"); return@setPositiveButton }
                decidirGuardado(PlaylistStore.destinoPara(this, name))
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /**
     * Pide la decisión que corresponda antes de escribir. Reemplazar siempre se confirma; [cambio] se antepone cuando el
     * destino dejó de ser el que la persona había autorizado.
     */
    private fun decidirGuardado(destino: DestinoGuardado, cambio: String? = null) {
        val antes = cambio?.let { "$it\n\n" }.orEmpty()
        when (destino) {
            is DestinoGuardado.NoValido -> toast(destino.motivo)
            is DestinoGuardado.Nueva ->
                if (cambio == null) guardarCola(destino)
                else android.app.AlertDialog.Builder(this)
                    .setTitle("Esa playlist ya no existe")
                    .setMessage("${antes}¿Crear una nueva llamada \"${destino.nombre}\" con la cola actual?")
                    .setPositiveButton("Crear") { _, _ -> guardarCola(destino) }
                    .setNegativeButton("Cancelar", null)
                    .show()
            is DestinoGuardado.Reemplazo -> android.app.AlertDialog.Builder(this)
                .setTitle("Ya existe esa playlist")
                .setMessage("${antes}Ya tienes una playlist llamada \"${destino.nombre}\". ¿Reemplazar su contenido con la cola actual? Esto no se puede deshacer.")
                .setPositiveButton("Reemplazar") { _, _ -> guardarCola(destino) }
                .setNegativeButton("Cancelar", null)   // conserva la playlist anterior
                .show()
        }
    }

    private fun guardarCola(destino: DestinoGuardado) {
        val uris = currentUris()
        val app = applicationContext
        val marca = ColaGuard.marca()
        Thread {
            // Primero se guarda con lo que ya se sabe de la cola; lo que falte se anota después.
            val r = runCatching {
                val datos = Reconocimiento.alinear(uris, QueueStore.load(app)?.pistas)
                PlaylistStore.guardarCola(app, destino, uris, datos, marca).also {
                    if (it is ResultadoGuardado.Guardada) Completado.pedir(app, it.archivo)
                }
            }
            runOnUiThread {
                when (val x = r.getOrNull()) {
                    is ResultadoGuardado.Guardada -> toast("Lista \"${x.nombre}\" guardada")
                    is ResultadoGuardado.CambioElDestino ->
                        if (!isFinishing && !isDestroyed) decidirGuardado(x.ahora, "La playlist cambió mientras tanto y no guardé nada.")
                    ResultadoGuardado.Restaurando -> toast(PlaylistStore.RESTAURANDO)
                    null -> toast("No pude guardar la lista. Inténtalo de nuevo.")
                }
            }
        }.start()
    }

    /**
     * Reproduce una playlist guardada SOLO cuando la persona lo pidió en Mis playlists:
     * PLAY reemplaza la cola (desde [start]); APPEND la suma al final; NEXT la pone después de la actual.
     * [only] >= 0 usa una sola canción de la playlist (por posición). La cola actual no se toca en ningún otro caso.
     */
    private fun playPlaylist(name: String, how: String?, start: Int, only: Int) {
        val l = PlaylistStore.load(this, name) ?: return toast("No pude abrir esa playlist")
        val uris = if (only in l.uris.indices) listOf(l.uris[only]) else l.uris
        if (uris.isEmpty()) return toast("Esa playlist está vacía")
        val como = when (how) {
            LibraryActivity.APPEND -> ComoEntra.AL_FINAL
            LibraryActivity.NEXT -> ComoEntra.SIGUIENTE
            else -> ComoEntra.REEMPLAZAR
        }
        ordenar(Orden(como, uris.map { it to null }, start))
    }

    // ---------- Skins ----------
    private val importSkins = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@registerForActivityResult
        // El token de aplicación se toma AL INICIAR la importación, no al terminarla: si el usuario elige otra skin
        // mientras la importación sigue, esa selección es más nueva y la aplicación automática de la importada se
        // descarta (el archivo igual se conserva). Una importación no debe pisar una selección posterior.
        val importToken = skinSwitch.begin()
        Thread {
            var n = 0
            var retiradas = 0
            var last: java.io.File? = null
            val dir = Skin.dir(this)
            var invalidas = 0
            val abierta = ColaGuard.intentarEscribir {
                for (u in uris) {
                    // Se lee el contenido (acotado) y se decide todo con la identidad del ORIGEN antes de resolver colisiones.
                    // La validez exige que el recurso principal DECODIFIQUE con BitmapFactory (decodificaImagen), no solo
                    // que tenga bytes, para rechazar una skin visualmente inválida.
                    val bytes = runCatching {
                        contentResolver.openInputStream(u)?.use { it.readBytesLimit(MAX_SKIN_BYTES) }
                    }.getOrNull() ?: continue
                    val nombreBase = SkinImport.nombreArchivo(displayName(u))
                    when (SkinImport.decidir(displayName(u), bytes, ::decodificaImagen) { java.io.File(dir, it).exists() }) {
                        is SkinImport.Resultado.SaltarRetirada -> retiradas++       // no se importa, no aparece, no se aplica
                        is SkinImport.Resultado.Rechazar -> invalidas++             // inválida/vacía: nada del usuario se toca
                        is SkinImport.Resultado.Importar -> {
                            // Se escribe el contenido en un temporal .part (que el selector NO lista) y solo cuando está
                            // completo se COLOCA con un movimiento atómico a un nombre libre. Así una escritura fallida no
                            // deja un archivo parcial en el selector, y nunca se sobrescribe ni borra una copia existente,
                            // incluso ante una colisión aparecida entre la comprobación y la escritura (Files.move sin REPLACE).
                            val out = colocarSinColision(bytes, dir, nombreBase)
                            if (out != null) { n++; last = out } else invalidas++
                        }
                    }
                }
            }
            runOnUiThread {
                val msg = when {
                    n > 0 && retiradas > 0 -> "$n skin(s) importado(s); $retiradas retirado(s) no se aplican"
                    n > 0 -> "$n skin(s) importado(s)"
                    retiradas > 0 -> "Esa skin está retirada de la colección"
                    else -> "No pude leer esos archivos como skins .wsz"
                }
                toast(if (abierta) msg else PlaylistStore.RESTAURANDO)
                last?.let { applySkin(it, importToken) }   // aplica solo si no hubo una selección posterior
            }
        }.start()
    }

    /** ¿Los bytes son una imagen decodificable? Decodificador real de Android (solo mide, no asigna el bitmap). */
    private fun decodificaImagen(bytes: ByteArray): Boolean {
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        return runCatching {
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
            o.outWidth > 0 && o.outHeight > 0
        }.getOrDefault(false)
    }

    /**
     * Escribe [bytes] en un temporal `.part` (no visible en el selector) y, ya completo, lo COLOCA con un nombre libre
     * mediante `Files.move` SIN REPLACE_EXISTING: si el destino ya existe (incluso por una carrera entre la comprobación
     * y la escritura), el movimiento falla y se prueba el siguiente nombre; nunca se sobrescribe. Si falla la escritura
     * o la colocación, el temporal se borra y no queda archivo parcial. Devuelve el archivo colocado, o null si no pudo.
     */
    private fun colocarSinColision(bytes: ByteArray, dir: java.io.File, nombreBase: String): java.io.File? {
        val tmp = java.io.File(dir, "importando-${System.nanoTime()}.part")
        if (!runCatching { tmp.writeBytes(bytes); true }.getOrDefault(false)) {
            tmp.delete(); return null
        }
        val base = nombreBase.removeSuffix(".wsz")
        var cand = java.io.File(dir, nombreBase)
        var i = 2
        while (i <= 9999) {
            try {
                java.nio.file.Files.move(tmp.toPath(), cand.toPath())   // sin REPLACE: lanza si ya existe
                return cand
            } catch (_: java.nio.file.FileAlreadyExistsException) {
                cand = java.io.File(dir, "$base ($i).wsz"); i++
            } catch (_: Exception) {
                tmp.delete(); return null
            }
        }
        tmp.delete(); return null
    }

    /** Franja con recursos propios de cada skin; conserva las proporciones y botones de la ventana. */
    private fun crearProgresoExterno() = FranjaProgresoView(this).apply {
        max = 10_000
        visibility = View.GONE
        isEnabled = false
        contentDescription = "Posición de la canción"
        ColorFranja.DEFECTO.let {
            setBackgroundColor(it.fondo)
            progressTintList = ColorStateList.valueOf(it.progreso)
            progressBackgroundTintList = ColorStateList.valueOf(it.fondoProgreso)
            thumbTintList = ColorStateList.valueOf(it.thumb)
        }
        splitTrack = false
        minimumHeight = 0
        setPadding(dp(12), 0, dp(12), 0)
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(bar: SeekBar) {
                arrastrandoProgreso = true
                indiceAlArrastrar = controller?.currentMediaItemIndex ?: -1
                mediaAlArrastrar = controller?.currentMediaItem?.mediaId
            }
            override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                // Un lector de pantalla puede cambiar el valor sin iniciar un arrastre.
                bar.invalidate() // el dibujo personalizado ocupa toda la franja
                if (fromUser && !arrastrandoProgreso && !progresoExterno.cancelandoGesto) buscarConProgresoExterno(value)
            }
            override fun onStopTrackingTouch(bar: SeekBar) {
                val c = controller
                val mismaCancion = arrastrandoProgreso && !progresoExterno.cancelandoGesto &&
                    c != null && c.currentMediaItemIndex == indiceAlArrastrar &&
                    c.currentMediaItem?.mediaId == mediaAlArrastrar
                arrastrandoProgreso = false
                indiceAlArrastrar = -1
                mediaAlArrastrar = null
                if (mismaCancion) buscarConProgresoExterno(bar.progress)
                actualizarProgresoExterno()
            }
        })
    }

    /** Selecciona el atlas propio y mantiene los colores nativos como respaldo si falta el recurso. */
    private fun aplicarColorFranja(nombre: String) {
        if (!::progresoExterno.isInitialized) return
        val col = ColorFranja.de(nombre)
        progresoExterno.setBackgroundColor(col.fondo)
        progresoExterno.progressTintList = ColorStateList.valueOf(col.progreso)
        progresoExterno.progressBackgroundTintList = ColorStateList.valueOf(col.fondoProgreso)
        progresoExterno.thumbTintList = ColorStateList.valueOf(col.thumb)
        progresoExterno.aplicarSkin(nombre)
    }

    private fun buscarConProgresoExterno(valor: Int) {
        val c = controller ?: return
        if (progresoExterno.visibility != View.VISIBLE || CaptureService.active || c.mediaItemCount == 0 ||
            c.duration <= 0 || !c.isCurrentMediaItemSeekable ||
            !c.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)) return
        c.seekTo((c.duration.toDouble() * valor.coerceIn(0, 10_000) / 10_000).toLong())
    }

    private fun actualizarProgresoExterno() {
        if (!::progresoExterno.isInitialized) return
        val c = controller
        val disponible = c != null && !CaptureService.active && c.mediaItemCount > 0 && c.duration > 0 &&
            c.isCurrentMediaItemSeekable && c.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
        if (arrastrandoProgreso && (!disponible || c?.currentMediaItemIndex != indiceAlArrastrar ||
                c?.currentMediaItem?.mediaId != mediaAlArrastrar)) {
            progresoExterno.cancelarGesto()
            arrastrandoProgreso = false
            indiceAlArrastrar = -1
            mediaAlArrastrar = null
        }
        progresoExterno.isEnabled = disponible
        if (!arrastrandoProgreso) {
            progresoExterno.progress = if (disponible && c != null)
                (c.currentPosition.coerceAtLeast(0).toDouble() / c.duration * progresoExterno.max).toInt()
                    .coerceIn(0, progresoExterno.max) else 0
        }
    }

    private val skinSwitch = SkinSwitch()

    // token: por defecto una selección NUEVA toma su token aquí. Una importación pasa el token que tomó al INICIAR,
    // para que una importación larga no pise, al terminar, una selección que el usuario hizo mientras tanto.
    private fun applySkin(f: java.io.File?, token: Long = skinSwitch.begin()) {
        // Chokepoint de retirada: una skin retirada identificada (Doom/Diablo II) nunca se aplica; cae a la base.
        // Cubre todos los caminos (import, restauración de la guardada, selector) sin borrar el archivo.
        val target = if (f != null && Skin.retirada(f.name)) null else f
        Thread {
            val s = if (target == null) Skin.base(this) else Skin.fromFile(this, target)
            runOnUiThread {
                when (SkinSwitch.decidir(skinSwitch.esActual(token), s != null)) {
                    SkinSwitch.Accion.DESCARTAR_OBSOLETA -> return@runOnUiThread   // otra selección más nueva ya ganó
                    SkinSwitch.Accion.REPORTAR_FALLO -> { toast("Ese skin no se pudo cargar"); return@runOnUiThread }
                    SkinSwitch.Accion.APLICAR -> {
                        val sk = s!!
                        progresoExterno.cancelarGesto()
                        arrastrandoProgreso = false
                        indiceAlArrastrar = -1
                        mediaAlArrastrar = null
                        mainWin.skin = sk
                        progresoExterno.visibility = if (BarraProgreso.usaBarraExterna(sk.name)) View.VISIBLE else View.GONE
                        aplicarColorFranja(sk.name)
                        actualizarProgresoExterno()
                        eqWin.skin = sk
                        plPanel.setSkin(sk)
                        prefs.edit { putString("skin", target?.name ?: "") }
                    }
                }
            }
        }.start()
    }

    private fun loadSavedSkin() {
        val name = prefs.getString("skin", "") ?: ""
        val f = if (name.isEmpty() || Skin.retirada(name)) null else java.io.File(Skin.dir(this), name).takeIf { it.exists() }
        applySkin(f)
    }

    private fun showSkinMenu(anchor: View) = SkinSelector.mostrar(
        this, prefs.getString("skin", "") ?: "", aplicar = { applySkin(it) }, importar = { importSkins.launch(arrayOf("*/*")) })

    // ---------- Presets ----------
    private fun showPreset(i: Int) {
        val fav = library.isFavorite(i)
        for (b in listOf(favBtn, ovFav)) { b.setIcon(if (fav) R.drawable.ic_k_star_f else R.drawable.ic_k_star); b.on = fav }
        val name = library.nameOf(i)
        presetText.text = name
        presetCat.text = library.categoryOf(i).uppercase()
        ovPreset.text = name
        // Con la portada de Deck encima del visualizador, el nombre del preset no tiene qué anunciar.
        if (modo == ModoPantalla.DECK && deckPortada.visibility == View.VISIBLE) return
        banner.text = "${library.categoryOf(i)} · $name"
        banner.animate().cancel()
        banner.alpha = 1f
        banner.animate().alpha(0f).setStartDelay(2500).setDuration(600).start()
    }

    private fun refreshToggles() {
        lockBtn.on = viz.locked
        lockBtn.setIcon(if (viz.locked) R.drawable.ic_k_lock else R.drawable.ic_k_lock_open)
        shuffleBtn.on = library.shuffle
        cutsBtn.on = viz.hardCuts
    }

    private fun setupGestures() {
        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            // Lados: responden al levantar el dedo, sin esperar a ver si es doble toque.
            // Un doble toque en un lado cuenta como un segundo salto. El centro sí espera.
            private fun side(e: MotionEvent): Int { val x = e.x / viz.width; return if (x > 0.7f) 1 else if (x < 0.3f) -1 else 0 }
            private fun jump(dir: Int) { if (dir > 0) viz.next() else viz.previous() }
            override fun onSingleTapUp(e: MotionEvent): Boolean { val d = side(e); if (d != 0) jump(d); return true }
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean { if (side(e) == 0) onCenterTap(); return true }
            override fun onDoubleTap(e: MotionEvent): Boolean { val d = side(e); if (d != 0) jump(d) else onCenterTap(); return true }
            override fun onLongPress(e: MotionEvent) {
                viz.locked = !viz.locked; refreshToggles()
                toast(if (viz.locked) "Preset bloqueado" else "Preset desbloqueado")
            }
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vX: Float, vY: Float): Boolean {
                if (kotlin.math.abs(vX) > kotlin.math.abs(vY)) { if (vX < 0) viz.next() else viz.previous(); return true }
                return false
            }
        })
        viz.setOnTouchListener { _, ev -> detector.onTouchEvent(ev) }
    }

    private fun togglePanel() {
        panelsShown = !panelsShown
        applyPanelVisibility()
    }

    // ---------- Vertical y horizontal ----------
    // En vertical: ventana arriba, MilkDrop en medio, botones abajo.
    // En horizontal: ventana y botones en una columna a la izquierda y MilkDrop a la derecha;
    // tocar el centro del visual esconde la columna y MilkDrop ocupa toda la pantalla.
    // MilkDrop nunca se quita de la pantalla al girar (solo cambia de tamaño), así no se reinicia.
    private fun isLandscape() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun arrange() {
        for (v in listOf<View>(topPanel, panel, sideScroll, deck.cabecera, deck.controles, deckLado)) (v.parent as? ViewGroup)?.removeView(v)
        root.setBackgroundColor(if (modo == ModoPantalla.DECK) Bar.FONDO else Color.BLACK)
        if (modo == ModoPantalla.DECK) arrangeDeck()
        else if (isLandscape()) {
            root.orientation = LinearLayout.HORIZONTAL
            sideCol.addView(topPanel, LinearLayout.LayoutParams(MATCH, WRAP))
            sideCol.addView(panel, LinearLayout.LayoutParams(MATCH, WRAP))
            val w = (resources.displayMetrics.widthPixels * 0.45f).toInt().coerceAtMost(dp(450))
            root.addView(sideScroll, 0, LinearLayout.LayoutParams(w, MATCH))
            vizFrameRef.layoutParams = LinearLayout.LayoutParams(0, MATCH, 1f)
        } else {
            root.orientation = LinearLayout.VERTICAL
            root.addView(topPanel, 0, LinearLayout.LayoutParams(MATCH, WRAP))
            root.addView(panel, LinearLayout.LayoutParams(MATCH, WRAP))
            vizFrameRef.layoutParams = LinearLayout.LayoutParams(MATCH, 0, 1f)
        }
        applyPanelVisibility()
        applyInsets()
    }

    /** Vertical: cabecera, escenario y controles. Horizontal: escenario a la izquierda y el resto a la derecha. */
    private fun arrangeDeck() {
        // Los pesos reparten el alto: con letra grande los controles se desplazan, no empujan fuera al escenario.
        if (isLandscape()) {
            root.orientation = LinearLayout.HORIZONTAL
            deckLado.addView(deck.cabecera, LinearLayout.LayoutParams(MATCH, WRAP))
            deckLado.addView(deck.controles, LinearLayout.LayoutParams(MATCH, 0, 1f))
            val w = (resources.displayMetrics.widthPixels * 0.5f).toInt().coerceAtMost(dp(440))
            root.addView(deckLado, LinearLayout.LayoutParams(w, MATCH))
            vizFrameRef.layoutParams = LinearLayout.LayoutParams(0, MATCH, 1f)
        } else {
            root.orientation = LinearLayout.VERTICAL
            root.addView(deck.cabecera, 0, LinearLayout.LayoutParams(MATCH, WRAP))
            root.addView(deck.controles, LinearLayout.LayoutParams(MATCH, 0, 0.52f))
            vizFrameRef.layoutParams = LinearLayout.LayoutParams(MATCH, 0, 0.48f)
        }
    }

    private fun applyPanelVisibility() {
        if (modo == ModoPantalla.DECK) { if (::overlay.isInitialized) applyInsets(); return }
        val v = if (panelsShown) View.VISIBLE else View.GONE
        if (isLandscape()) {
            sideScroll.visibility = v
            topPanel.visibility = View.VISIBLE
            panel.visibility = View.VISIBLE
        } else {
            topPanel.visibility = v
            panel.visibility = v
        }
        if (::overlay.isInitialized) applyInsets()
    }

    private fun applyInsets() {
        val b = bars
        if (modo == ModoPantalla.DECK) {
            val horizontal = isLandscape()
            deckLado.setPadding(0, if (horizontal) b.top else 0, if (horizontal) b.right else 0, if (horizontal) b.bottom else 0)
            deck.cabecera.setPadding(dp(10) + if (horizontal) 0 else b.left, dp(6) + if (horizontal) 0 else b.top,
                dp(10) + if (horizontal) 0 else b.right, dp(2))
            deck.controles.setPadding(if (horizontal) 0 else b.left, 0, if (horizontal) 0 else b.right, if (horizontal) 0 else b.bottom)
            banner.setPadding(dp(12), dp(8), dp(12), dp(8))
            return
        }
        if (isLandscape()) {
            sideCol.setPadding(b.left, b.top, 0, b.bottom)
            topPanel.setPadding(dp(4), dp(4), dp(4), dp(2))
            panel.setPadding(dp(6), dp(2), dp(6), dp(4))
            banner.setPadding(dp(12), dp(8) + b.top, dp(12) + b.right, dp(8))
            (overlay.layoutParams as? FrameLayout.LayoutParams)?.let {
                it.setMargins(dp(12) + if (panelsShown) 0 else b.left, 0, dp(12) + b.right, dp(12) + b.bottom); overlay.layoutParams = it
            }
        } else {
            sideCol.setPadding(0, 0, 0, 0)
            // La ventana con skin va de orilla a orilla (antes dejaba 6 dp por lado): se ve un poco más grande.
            topPanel.setPadding(b.left, dp(4) + b.top, b.right, dp(4))
            panel.setPadding(dp(6) + b.left, dp(2), dp(6) + b.right, dp(4) + b.bottom)
            banner.setPadding(dp(12) + b.left, dp(8), dp(12) + b.right, dp(8))
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        panelsShown = !isLandscape()
        hideOverlayNow()
        arrange()
        if (isLandscape() && modo == ModoPantalla.CLASICO) pokeOverlay() // que se note la barra la primera vez
    }

    /** Mensaje breve sobre el visual (el mismo letrero que muestra el nombre del preset). */
    private fun flash(msg: String) {
        banner.text = msg
        banner.animate().cancel()
        banner.alpha = 1f
        banner.animate().alpha(0f).setStartDelay(3500).setDuration(600).start()
    }

    // ---------- Barra de abajo (identidad Kosmofonic) ----------
    private fun buildPanel(): LinearLayout {
        val p = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Bar.FONDO) }
        // franja con los colores del logo
        p.addView(K.stripes(this), LinearLayout.LayoutParams(MATCH, dp(3)).apply {
            leftMargin = -dp(6); rightMargin = -dp(6); topMargin = -dp(2); bottomMargin = dp(3)
        })
        playBtn = Button(this) // solo guarda el estado; los controles de música están en la ventana con skin

        // Fila del preset: ◀ [categoría / nombre] ▶ ★ candado
        val prow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        prow.addView(BarButton(this, R.drawable.ic_k_chevron_left, "").apply { contentDescription = "Preset anterior"; setOnClickListener { viz.previous() } },
            LinearLayout.LayoutParams(dp(44), dp(48)))
        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setPadding(dp(10), dp(3), dp(10), dp(4))
            background = GradientDrawable().apply { setColor(Bar.FONDO_ALTO); cornerRadius = dp(10).toFloat() }
        }
        presetCat = TextView(this).apply {
            setTextColor(K.TURQUESA); textSize = 10f; isSingleLine = true; ellipsize = TextUtils.TruncateAt.END
            letterSpacing = 0.08f; gravity = Gravity.CENTER
        }
        presetText = TextView(this).apply {
            setTextColor(K.CREMA); textSize = 13f; isSingleLine = true; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER
        }
        info.addView(presetCat, LinearLayout.LayoutParams(MATCH, WRAP))
        info.addView(presetText, LinearLayout.LayoutParams(MATCH, WRAP))
        info.setOnClickListener { showCollectionMenu(it) }
        prow.addView(info, LinearLayout.LayoutParams(0, WRAP, 1f))
        prow.addView(BarButton(this, R.drawable.ic_k_chevron_right, "").apply { contentDescription = "Preset siguiente"; setOnClickListener { viz.next() } },
            LinearLayout.LayoutParams(dp(44), dp(48)))
        favBtn = BarButton(this, R.drawable.ic_k_star, "", K.MOSTAZA).apply { contentDescription = "Favorito"; setOnClickListener { toggleFavorite() } }
        lockBtn = BarButton(this, R.drawable.ic_k_lock_open, "", K.TERRACOTA).apply {
            contentDescription = "Bloquear preset"
            setOnClickListener {
                viz.locked = !viz.locked; refreshToggles()
                toast(if (viz.locked) "Preset bloqueado: no cambiará solo" else "Cambio automático de preset activado")
            }
        }
        prow.addView(favBtn, LinearLayout.LayoutParams(dp(44), dp(48)))
        prow.addView(lockBtn, LinearLayout.LayoutParams(dp(44), dp(48)))
        prow.addView(BarButton(this, R.drawable.ic_k_deck, "Deck", compact = true).apply {
            contentDescription = "Cambiar a modo Deck"
            setOnClickListener { cambiarModo(ModoPantalla.DECK) }
        }, LinearLayout.LayoutParams(dp(48), dp(48)))
        p.addView(prow)

        // Fila de herramientas
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(2), 0, 0) }
        fun add(b: BarButton) = row.addView(b, LinearLayout.LayoutParams(0, WRAP, 1f))
        add(BarButton(this, R.drawable.ic_k_settings, "Ajustes", compact = true).apply {
            setOnClickListener { openSettings.launch(Intent(this@MainActivity, SettingsActivity::class.java)) }
        })
        captureBtn = BarButton(this, R.drawable.ic_k_headphones, "Otra app", K.TERRACOTA, compact = true).apply {
            setOnClickListener { toggleCapture() }
            setOnLongClickListener {
                val state = CaptureService.status
                android.app.AlertDialog.Builder(this@MainActivity)
                    .setTitle(state.title)
                    .setMessage(state.detail)
                    .setPositiveButton("Cerrar", null)
                    .show()
                true
            }
        }
        add(captureBtn)
        add(BarButton(this, R.drawable.ic_k_radio, "Radio", compact = true).apply {
            contentDescription = "Radio mundial"
            setOnClickListener { abrirRadio() }
        })
        add(BarButton(this, R.drawable.ic_k_palette, "Skin", compact = true).apply { setOnClickListener { showSkinMenu(it) } })
        qBtn = BarButton(this, R.drawable.ic_k_adjustments_horizontal, viz.quality.label, K.MOSTAZA, compact = true)
        qBtn.setOnClickListener {
            val next = if (chosenQuality() == VisualizerView.Quality.ALTA) VisualizerView.Quality.AHORRO else VisualizerView.Quality.ALTA
            prefs.edit().putString("quality", next.name).apply()
            applyQuality(announce = false)
            if (qBtn.on == true) { toast("Elegiste ${next.label}; el celular está caliente o con poca batería, así que por ahora ahorra"); return@setOnClickListener }
            toast(when (next) {
                VisualizerView.Quality.AHORRO -> "MilkDrop en Ahorro: más ligero, cuida batería y temperatura"
                VisualizerView.Quality.ALTA -> "MilkDrop en Ultra: máxima calidad y fluidez"
            })
        }
        add(qBtn)
        collectionBtn = BarButton(this, R.drawable.ic_k_books, shortLabel(), compact = true).apply { setOnClickListener { showCollectionMenu(it) } }
        add(collectionBtn)
        shuffleBtn = BarButton(this, R.drawable.ic_k_arrows_shuffle, "Azar", compact = true).apply {
            setOnClickListener {
                library.shuffle = !library.shuffle; prefs.edit().putBoolean("shuffle", library.shuffle).apply(); refreshToggles()
                toast(if (library.shuffle) "Presets al azar" else "Presets en orden alfabético")
            }
        }
        add(shuffleBtn)
        cutsBtn = BarButton(this, R.drawable.ic_k_bolt, "Cortes", K.MOSTAZA, compact = true).apply {
            setOnClickListener {
                viz.hardCuts = !viz.hardCuts; prefs.edit().putBoolean("hardCuts", viz.hardCuts).apply(); refreshToggles()
                toast(if (viz.hardCuts) "Cortes con el ritmo: sí" else "Cortes con el ritmo: no")
            }
        }
        add(cutsBtn)
        sleepBtn = BarButton(this, R.drawable.ic_k_moon, "Dormir", K.MOSTAZA, compact = true).apply { setOnClickListener { showSleepMenu(it) } }
        add(sleepBtn)
        p.addView(row)
        return p
    }

    private fun toggleFavorite() {
        val i = library.current
        if (i < 0) return
        val on = library.toggleFavorite(i)
        showPreset(i)
        banner.alpha = 0f
        toast(if (on) "★ Agregado a favoritos" else "Quitado de favoritos")
    }

    private fun setCaptureUi(active: Boolean) {
        captureBtn.text = if (active) "Detener" else "Otra app"
        captureBtn.on = active
    }

    // ---------- Temporizador para dormir ----------
    private fun showSleepMenu(anchor: View) {
        val m = PopupMenu(this, anchor)
        listOf(15, 30, 45, 60, 90).forEachIndexed { i, min -> m.menu.add(0, min, i, "$min minutos") }
        m.menu.add(0, 1, 10, "Al terminar esta canción")
        if (SleepTimer.active) m.menu.add(0, 2, 11, "Cancelar temporizador")
        m.setOnMenuItemClickListener { item ->
            val hasMusic = (controller?.mediaItemCount ?: 0) > 0
            when (val id = item.itemId) {
                2 -> { SleepTimer.cancel(); toast("Temporizador cancelado") }
                1 -> if (enRadio()) toast("En radio no hay final de canción: elige unos minutos.")
                    else if (hasMusic && SleepTimer.startEndOfTrack()) toast("Se detendrá al terminar esta canción") else toast("Primero pon música")
                else -> if (hasMusic && SleepTimer.start(id)) toast("Se detendrá en $id min, bajando el volumen poco a poco") else toast("Primero pon música")
            }
            refreshSleep()
            true
        }
        m.show()
    }

    private fun refreshSleep() {
        val left = SleepTimer.remainingMs()
        sleepBtn.text = when {
            SleepTimer.endOfTrack -> "Al final"
            left >= 0 -> "${(left + 59_999) / 60_000} min"
            else -> "Dormir"
        }
        sleepBtn.on = SleepTimer.active
        sleepBtn.contentDescription = if (SleepTimer.active) "Temporizador para dormir: ${sleepBtn.text}" else "Temporizador para dormir"
    }

    // ---------- Barra flotante (horizontal, MilkDrop a pantalla completa) ----------
    private val hideOverlay = Runnable { overlay.animate().alpha(0f).setDuration(250).withEndAction { overlay.visibility = View.GONE }.start() }

    private fun buildOverlay(): LinearLayout {
        val o = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(4), dp(6), dp(4))
            background = GradientDrawable().apply { setColor(Color.argb(225, 14, 24, 40)); cornerRadius = dp(16).toFloat() }
            visibility = View.GONE
            isClickable = true // que los toques en la barra no lleguen a MilkDrop
        }
        fun icon(res: Int, desc: String, accent: Int = K.TURQUESA, act: () -> Unit) =
            BarButton(this, res, "", accent).apply { contentDescription = desc; setOnClickListener { act(); pokeOverlay() } }
        o.addView(icon(R.drawable.ic_k_player_skip_back, "Reiniciar o canción anterior") { mainListener.onPrev() }, LinearLayout.LayoutParams(dp(46), dp(46)))
        ovPlay = icon(R.drawable.ic_k_player_play_f, "Reproducir o pausar") {
            val c = controller ?: return@icon
            if (c.isPlaying) c.pause() else sonar(c)
        }
        o.addView(ovPlay, LinearLayout.LayoutParams(dp(46), dp(46)))
        o.addView(icon(R.drawable.ic_k_player_skip_forward, "Canción siguiente") { mainListener.onNext() }, LinearLayout.LayoutParams(dp(46), dp(46)))
        val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), 0, dp(10), 0) }
        ovTitle = TextView(this).apply { setTextColor(K.CREMA); textSize = 14f; isSingleLine = true; ellipsize = TextUtils.TruncateAt.END }
        ovPreset = TextView(this).apply { setTextColor(K.TURQUESA); textSize = 11f; isSingleLine = true; ellipsize = TextUtils.TruncateAt.END }
        info.addView(ovTitle); info.addView(ovPreset)
        o.addView(info, LinearLayout.LayoutParams(0, WRAP, 1f))
        ovFav = icon(R.drawable.ic_k_star, "Favorito", K.MOSTAZA) { toggleFavorite() }
        o.addView(ovFav, LinearLayout.LayoutParams(dp(46), dp(46)))
        o.addView(icon(R.drawable.ic_k_layout_sidebar, "Mostrar ventana y botones") {
            hideOverlayNow(); panelsShown = true; applyPanelVisibility()
        }, LinearLayout.LayoutParams(dp(46), dp(46)))
        return o
    }

    private fun refreshOverlay() {
        if (overlay.visibility != View.VISIBLE) return
        ovTitle.text = if (CaptureService.active) CaptureService.status.title else songText.ifBlank { "Kosmofonic" }
        val playing = controller?.isPlaying == true || CaptureService.active
        ovPlay.setIcon(if (playing) R.drawable.ic_k_player_pause_f else R.drawable.ic_k_player_play_f)
    }

    /** Muestra la barra flotante y reinicia su cuenta para esconderse. */
    private fun pokeOverlay() {
        ui.removeCallbacks(hideOverlay)
        overlay.animate().cancel()
        overlay.visibility = View.VISIBLE
        overlay.alpha = 1f
        refreshOverlay()
        ui.postDelayed(hideOverlay, 3500)
    }

    private fun hideOverlayNow() {
        ui.removeCallbacks(hideOverlay)
        overlay.animate().cancel()
        overlay.visibility = View.GONE
    }

    /** Toque al centro de MilkDrop. Vertical: esconde/muestra las barras. Horizontal: ver arriba. */
    private fun onCenterTap() {
        if (modo == ModoPantalla.DECK) return      // en Deck los controles están siempre a la vista
        if (!isLandscape()) { togglePanel(); return }
        when {
            panelsShown -> { panelsShown = false; applyPanelVisibility() } // de la columna a pantalla completa
            overlay.visibility == View.VISIBLE -> hideOverlayNow()
            else -> pokeOverlay()
        }
    }

    // ---------- Modo Deck ----------
    private fun ancla(): View = if (modo == ModoPantalla.DECK) deck.cabecera else mainWin

    /** Cambiar de modo solo reacomoda la pantalla: no toca la reproducción, la cola, el EQ ni la skin. */
    private fun cambiarModo(nuevo: ModoPantalla) {
        if (nuevo == modo) return
        if (plPanel.visibility == View.VISIBLE) togglePlaylist()
        eqDialogo?.dismiss()
        deckCola.cerrar()
        hideOverlayNow()
        modo = nuevo
        prefs.edit { putString(ModoPantalla.CLAVE, nuevo.name) }
        if (nuevo == ModoPantalla.CLASICO) panelsShown = !isLandscape()
        arrange()
        actualizarEscenario()
        actualizarDeck()
    }

    private fun actualizarEscenario() {
        val mostrarVisual = prefs.getBoolean("showViz", true)
        val efectiva = DeckModelo.escenaEfectiva(escena, CaptureService.active, mostrarVisual)
        deckPortada.visibility = if (modo == ModoPantalla.DECK && efectiva == EscenaDeck.PORTADA) View.VISIBLE else View.GONE
        viz.active = DeckModelo.vizDebeDibujar(actividadVisible, mostrarVisual, plPanel.visibility == View.VISIBLE,
            modo, escena, CaptureService.active)
    }

    /** Datos de la canción actual. Lo que llegue tarde de una anterior se descarta ([deckSolicitud]). */
    private fun actualizarDeck() {
        if (modo != ModoPantalla.DECK) return
        val c = controller
        val uri = c?.currentMediaItem?.mediaId?.takeIf { it.isNotEmpty() }
        val radio = RadioReglas.esRadio(uri)
        if (deckSolicitud.cambiaA(uri)) { ficha = null; deckPortada.imagen = null }
        deckPortada.leyenda = if (radio) "En directo" else "Sin portada"
        // Una emisora no tiene archivo que leer: no se buscan etiquetas ni portada.
        if (uri != null && !radio) deckSolicitud.pedir()?.let { turno ->
            DeckMetadatos.cargar(this, uri, { deckSolicitud.vigente(turno) }) { f ->
                ficha = f
                deckPortada.imagen = f.portada
                actualizarDeck()
            }
        }
        val capturando = CaptureService.active
        val duracion = c?.duration ?: 0L
        val buscable = c != null && c.isCurrentMediaItemSeekable && c.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
        val mostrarVisual = prefs.getBoolean("showViz", true)
        val emisora = if (radio) NombresRadio.de(uri.orEmpty()) else null
        val alAire = emisora?.let { sonandoEnEmisora(it) }
        deck.actualizar(EstadoVistaDeck(
            titulo = when {
                capturando -> CaptureService.status.title
                uri == null -> "Kosmofonic"
                emisora != null -> alAire ?: emisora
                else -> ficha?.titulo ?: TrackInfo.fileName(this, uri)
            },
            artista = if (capturando) null else if (emisora != null) emisora.takeIf { alAire != null } else ficha?.artista,
            album = if (capturando) null else if (radio) PlaybackService.emisora?.detalle()?.takeIf { it.isNotBlank() } else ficha?.album,
            estado = if (capturando) "Visualizando otra app" else DeckModelo.estado(
                hayCancion = uri != null, sonando = c?.isPlaying == true,
                cargando = c?.playbackState == Player.STATE_BUFFERING, quiereSonar = c?.playWhenReady == true,
                hayError = c?.playerError != null, enVivo = radio),
            progreso = DeckModelo.progreso(c?.currentPosition ?: 0L, if (capturando) 0L else duracion, buscable && !radio, radio),
            favorita = uri != null && uri in favoritas,
            hayCancion = uri != null,
            // El botón sigue la intención (también mientras carga); la línea de estado dice lo que de verdad pasa.
            sonando = c != null && c.playWhenReady && c.playbackState != Player.STATE_IDLE && c.playbackState != Player.STATE_ENDED,
            enVivo = radio,
            azar = c?.shuffleModeEnabled == true,
            repetir = c != null && c.repeatMode != Player.REPEAT_MODE_OFF,
            volumen = c?.volume ?: 1f,
            eq = DeckModelo.etiquetaEq(
                EqSettings.PRESETS.getOrNull(PresetActual.indice(EqSettings.gainsDb, EqSettings.preampDb))?.first, EqSettings.enabled),
            escena = DeckModelo.escenaEfectiva(escena, capturando, mostrarVisual),
            hayVisual = mostrarVisual && !capturando,
        ))
    }

    private fun marcaActual(): String? = controller?.let { c -> c.currentMediaItem?.let { "${c.currentMediaItemIndex}|${it.mediaId}" } }

    private val deckHost = object : DeckVista.Host {
        override fun anterior() = anteriorCombinado()
        override fun playPausa() {
            val c = controller ?: return
            if (c.playWhenReady && c.playbackState != Player.STATE_IDLE && c.playbackState != Player.STATE_ENDED) c.pause()
            else if (c.mediaItemCount == 0) showAddMenu(ancla(), append = false)
            else sonar(c)
        }
        override fun siguiente() { controller?.seekToNextMediaItem() }
        override fun azar() = mainListener.onShuffle()
        override fun repetir() = mainListener.onRepeat()
        override fun marcaDeCancion() = marcaActual()
        override fun buscar(fraccion: Float, marca: String?) {
            val c = controller ?: return
            // Si la canción cambió mientras se arrastraba, no se salta dentro de la nueva.
            if (marca == null || marca != marcaActual() || c.duration <= 0 || !c.isCurrentMediaItemSeekable) return
            c.seekTo((c.duration * fraccion.coerceIn(0f, 1f).toDouble()).toLong())
        }
        override fun volumen(v: Float) { mainListener.onVolume(v) }
        override fun modoClasico() = cambiarModo(ModoPantalla.CLASICO)
        override fun escena() {
            escena = if (escena == EscenaDeck.PORTADA) EscenaDeck.VISUAL else EscenaDeck.PORTADA
            prefs.edit { putString(EscenaDeck.CLAVE, escena.name) }
            actualizarEscenario(); actualizarDeck()
        }
        override fun cola() { if (enRadio()) toast("Tu lista está guardada. Vuelve a tu música para verla.") else deckCola.abrir() }
        override fun radio() = abrirRadio()
        override fun volverAMiMusica() = this@MainActivity.volverAMiMusica()
        override fun biblioteca() { openLibrary.launch(Intent(this@MainActivity, LibraryActivity::class.java)) }
        override fun playlists() { openPlaylists.launch(Intent(this@MainActivity, PlaylistsActivity::class.java)) }
        override fun ecualizador() = abrirEqDeck()
        override fun mas(ancla: View) = menuDeck(ancla)
        override fun favorita() { controller?.currentMediaItem?.mediaId?.takeIf { it.isNotEmpty() }?.let { alternarFavorita(it) } }
    }

    private val deckColaHost = object : DeckCola.Host {
        override fun uris() = currentUris()
        override fun indiceActual() = controller?.currentMediaItemIndex ?: -1
        override fun reproducir(i: Int) { plHost.play(i) }
        override fun menuDe(i: Int, ancla: View) = plHost.onLongPress(i, ancla)
        override fun anadir(ancla: View) = showAddMenu(ancla, append = true)
        override fun guardarComoPlaylist() = askSaveList()
        override fun vaciar() = confirmarVaciado()
        override fun cambio() = colaCambio()
    }

    /** El mismo ecualizador del modo clásico, prestado a un diálogo: no hay un segundo juego de controles ni de valores. */
    private fun abrirEqDeck() {
        if (eqDialogo != null) return
        val posicion = topPanel.indexOfChild(eqWin)
        if (posicion < 0) return
        val visibilidad = eqWin.visibility
        topPanel.removeView(eqWin)
        eqWin.visibility = View.VISIBLE
        val caja = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Bar.FONDO) }
        caja.addView(eqWin, LinearLayout.LayoutParams(MATCH, WRAP))
        val d = android.app.AlertDialog.Builder(this)
            .setView(ScrollView(this).apply { addView(caja) })
            .setPositiveButton("Cerrar", null)
            .create()
        d.setOnDismissListener {
            caja.removeView(eqWin)
            eqWin.visibility = visibilidad
            topPanel.addView(eqWin, posicion, LinearLayout.LayoutParams(MATCH, WRAP))
            eqDialogo = null
            actualizarDeck()
        }
        eqDialogo = d
        d.show()
        d.window?.setLayout(MATCH, WRAP)
    }

    private fun menuDeck(anchor: View) {
        val m = PopupMenu(this, anchor)
        val opciones = listOf(
            "Añadir canciones al final" to { showAddMenu(anchor, append = true) },
            "Revisar canciones pendientes de la cola" to { revisarCola() },
            "Temporizador para dormir" to { showSleepMenu(anchor) },
            (if (CaptureService.active) "Dejar de visualizar otra app" else "Visualizar otra app") to { toggleCapture() },
            "Colección de presets" to { showCollectionMenu(anchor) },
            "Marcar o quitar el preset de favoritos" to { toggleFavorite() },
            "Calidad del visualizador: ${viz.quality.label}" to { qBtn.performClick(); Unit },
            "Skin del modo clásico" to { showSkinMenu(anchor) },
            "Ajustes" to { openSettings.launch(Intent(this, SettingsActivity::class.java)) },
        )
        opciones.forEachIndexed { i, o -> m.menu.add(0, i, i, o.first) }
        m.setOnMenuItemClickListener { item -> opciones.getOrNull(item.itemId)?.second?.invoke(); true }
        m.show()
    }

    // ---------- Utilidades ----------
    private fun walk(dir: DocumentFile, out: MutableList<Pair<Uri, String>>, depth: Int = 0) {
        if (depth > 8) return
        for (f in dir.listFiles()) {
            if (f.isDirectory) walk(f, out, depth + 1)
            else {
                val name = f.name ?: continue
                if (f.type?.startsWith("audio/") == true || AUDIO_EXT.containsMatchIn(name)) out.add(f.uri to name)
            }
        }
    }

    private fun keepPermission(uri: Uri) {
        LiberacionPermisos.recienTomado(uri.toString())
        val ok = runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }.isSuccess
        if (!ok) toast("Android no guardó el permiso de esta música: dejará de sonar al cerrar la app. Revisa Ajustes → Acceso a tu música.")
    }

    /**
     * Al abrir: si tus listas se quedaron sin permiso de lectura (Android puede quitarlo, por ejemplo al
     * actualizar) o el servicio no pudo abrir varias canciones seguidas, ofrecer reconectar la carpeta.
     * La limpieza de permisos sobrantes está desactivada (ver [LiberacionPermisos]).
     */
    private var accessChecked = false
    private fun checkMusicAccess() {
        if (accessChecked) return
        accessChecked = true
        Thread {
            runCatching { Permisos.liberarSobrantes(this) }
            val r = runCatching { Permisos.revisar(this) }.getOrNull()
            val flag = prefs.getBoolean("needReconnect", false)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if ((r != null && r.canciones > 0 && r.sinAcceso * 2 >= r.canciones) || flag) {
                    val sinPermiso = r != null && r.canciones > 0 && r.sinAcceso * 2 >= r.canciones
                    android.app.AlertDialog.Builder(this)
                        .setTitle(if (sinPermiso) "Faltan permisos para leer tu música" else "No puedo abrir parte de tu música")
                        .setMessage((if (sinPermiso) "Varias canciones de tus listas no tienen un permiso guardado (puede pasar al actualizar la app). "
                            else "Algunas canciones no se pudieron abrir: puede que se hayan movido o borrado, o que falte el permiso. ") +
                            "Elige tu carpeta de música, por ejemplo \"Download\", para buscarlas; no se cambia ninguna sin que la confirmes. " +
                            "En Ajustes → «Acceso a tu música» puedes ver qué le pasa a cada grupo.")
                        .setPositiveButton("Elegir carpeta") { _, _ -> reconnectMusic.launch(null) }
                        .setNegativeButton("Ahora no", null)
                        .show()
                }
            }
        }.start()
    }

    private fun displayName(uri: Uri): String =
        DocumentFile.fromSingleUri(this, uri)?.name ?: uri.lastPathSegment ?: "Pista"

    /** Lee hasta [max] bytes; si el archivo es mayor, devuelve null (no cargamos un archivo enorme en memoria). */
    private fun java.io.InputStream.readBytesLimit(max: Int): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        var total = 0
        while (true) {
            val r = read(chunk)
            if (r < 0) break
            total += r
            if (total > max) return null
            out.write(chunk, 0, r)
        }
        return out.toByteArray()
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val AVISO_RADIO = "Estás en la radio. Para cambiar tu lista vuelve a tu música (en Clásico: Radio → «Mi música»)."
        // Lo pedido mientras el reproductor conecta (KOS-10). Del proceso: sobrevive si esta pantalla se cierra antes.
        private val ordenes = OrdenesPendientes()
        private const val ESTADO_SUMAR = "sumarAlFinal"
        private const val SIN_SALTOS = "En directo no hay anterior ni siguiente."
        /** Tope al importar una skin (los .wsz, incluso con capa HD, son pequeños); evita cargar un archivo enorme. */
        private const val MAX_SKIN_BYTES = 16 * 1024 * 1024
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        private val AUDIO_EXT = Regex("\\.(mp3|flac|ogg|oga|opus|m4a|aac|wav)$", RegexOption.IGNORE_CASE)
    }
}
