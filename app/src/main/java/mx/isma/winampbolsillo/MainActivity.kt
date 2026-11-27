package mx.isma.winampbolsillo

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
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
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.documentfile.provider.DocumentFile
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture

/**
 * Etapa 1: MilkDrop nativo a pantalla completa + controles básicos.
 * La ventana con skins .wsz llega en la etapa 2.
 */
class MainActivity : ComponentActivity() {

    private lateinit var library: PresetLibrary
    private lateinit var viz: VisualizerView
    private lateinit var panel: LinearLayout
    private lateinit var topPanel: LinearLayout
    private lateinit var timeText: TextView
    private lateinit var titleText: TextView
    private lateinit var seek: SeekBar
    private lateinit var presetText: TextView
    private lateinit var playBtn: Button
    private lateinit var lockBtn: Button
    private lateinit var shuffleBtn: Button
    private lateinit var cutsBtn: Button
    private lateinit var collectionBtn: Button
    private lateinit var banner: TextView

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private val ui = Handler(Looper.getMainLooper())
    private var userSeeking = false
    private var appendNext = false
    private lateinit var plPanel: PlaylistPanel
    private var lastSave = 0L
    private var tick = 0
    private lateinit var qBtn: Button
    private lateinit var vizFrameRef: FrameLayout
    private lateinit var eqWin: EqWindowView
    private lateinit var mainWin: MainWindowView
    private var stopped = true
    private var curTitle = "KOSMOFONIC"
    private var kbpsFor: String? = null
    private lateinit var favBtn: Button
    private var pendingQueue: List<Pair<Uri, String>>? = null
    private lateinit var root: LinearLayout
    private lateinit var sideCol: LinearLayout
    private lateinit var sideScroll: ScrollView
    private var panelsShown = true
    private var bars = androidx.core.graphics.Insets.NONE
    private var lastCapture = false
    private var autoReason: String? = null

    private val green = Color.rgb(0, 226, 0)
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
            DocumentFile.fromTreeUri(this, tree)?.let { walk(it, found) }
            found.sortWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.second })
            runOnUiThread {
                if (found.isEmpty()) toast("No encontré audio en esa carpeta") else setQueue(found, appendNext)
                appendNext = false
            }
        }.start()
    }

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    // ---------- Visualizar otra app (Spotify, YouTube…) ----------
    private lateinit var captureBtn: Button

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
        captureBtn.text = "🎧 Detener"
        toast("Listo: pon música en Spotify o YouTube y regresa aquí")
    }

    private fun askProjection() {
        val mpm = getSystemService(android.media.projection.MediaProjectionManager::class.java)
        projectionResult.launch(mpm.createScreenCaptureIntent())
    }

    private fun toggleCapture() {
        if (CaptureService.active) {
            startService(Intent(this, CaptureService::class.java).setAction(CaptureService.ACTION_STOP))
            captureBtn.text = "🎧 Otra app"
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
                "Si aparece la opción, elige compartir \"Una sola app\" o \"Pantalla completa\"; ambas funcionan.")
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
            val r = runCatching(work).getOrNull()
            runOnUiThread {
                if (r == null) { toast("No pude leer ese archivo"); return@runOnUiThread }
                var msg = "${r.presets} preset(s) y ${r.textures} textura(s) importados"
                if (r.textures > 0) msg += ". Cierra y abre la app para usar las texturas nuevas"
                toast(msg)
                if (r.presets > 0) setCollection(PresetLibrary.Mode.MI_WINAMP)
            }
        }.start()
    }

    private fun setCollection(m: PresetLibrary.Mode) {
        val ok = library.rebuild(m)
        prefs.edit().putString("collection", library.mode.name).apply()
        if (!ok) toast("\"Mis presets\" está vacía: importa tus presets. Usando Cream of the Crop")
        else toast("${library.mode.label}: ${library.size} presets")
        collectionBtn.text = shortLabel()
        viz.next()
    }

    private fun shortLabel() = when (library.mode) {
        PresetLibrary.Mode.MI_WINAMP -> "📚 Mi"
        PresetLibrary.Mode.COTC -> "📚 CotC"
        PresetLibrary.Mode.TODOS -> "📚 Todo"
        PresetLibrary.Mode.FAVORITOS -> "📚 ★"
    }

    private fun showCollectionMenu(anchor: View) {
        val menu = PopupMenu(this, anchor)
        menu.menu.add(0, 1, 0, "Mis presets (${library.mineCount})")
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
                6 -> if (library.favoriteCount == 0) toast("Aún no tienes favoritos: toca ☆ en un preset que te guste")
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
        WindowCompat.setDecorFitsSystemWindows(window, false)

        library = PresetLibrary(this)
        library.shuffle = prefs.getBoolean("shuffle", true)
        val savedMode = runCatching { PresetLibrary.Mode.valueOf(prefs.getString("collection", "MI_WINAMP")!!) }
            .getOrDefault(PresetLibrary.Mode.MI_WINAMP)
        library.rebuild(savedMode)
        val textures = PresetLibrary.ensureTextures(this)

        // Arriba: pantalla LCD y barra de posición. En medio: MilkDrop. Abajo: botones.
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
        val vizFrame = FrameLayout(this)
        vizFrameRef = vizFrame
        viz = VisualizerView(this, library, textures, { i -> showPreset(i) }) {
            flash("♻ MilkDrop se trabó y se reinició solo")
        }
        viz.hardCuts = prefs.getBoolean("hardCuts", false)
        viz.quality = runCatching { VisualizerView.Quality.valueOf(prefs.getString("quality", "NORMAL")!!) }
            .getOrDefault(VisualizerView.Quality.NORMAL)
        vizFrame.addView(viz, FrameLayout.LayoutParams(MATCH, MATCH))

        banner = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 14f; setShadowLayer(4f, 0f, 0f, Color.BLACK)
            setPadding(dp(14), dp(10), dp(14), dp(10)); alpha = 0f; maxLines = 2
        }
        vizFrame.addView(banner, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))
        plPanel = PlaylistPanel(this, plHost).apply { visibility = View.GONE }
        vizFrame.addView(plPanel, FrameLayout.LayoutParams(MATCH, MATCH))

        buildTop() // widgets de respaldo (no se muestran)
        mainWin = MainWindowView(this).apply { listener = mainListener }
        topPanel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
        topPanel.addView(mainWin, LinearLayout.LayoutParams(MATCH, WRAP))
        EqSettings.load(this)
        eqWin = EqWindowView(this).apply { listener = eqListener; visibility = View.GONE }
        topPanel.addView(eqWin, LinearLayout.LayoutParams(MATCH, WRAP))
        mainWin.balance = EqSettings.balance
        loadSavedSkin()
        panel = buildPanel()
        sideCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
        sideScroll = ScrollView(this).apply { setBackgroundColor(Color.BLACK); isFillViewport = true; addView(sideCol) }
        root.addView(vizFrame, LinearLayout.LayoutParams(MATCH, 0, 1f))
        setContentView(root)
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
        handleViewIntent(intent)
        if (!prefs.getBoolean("welcomeDone", false)) startActivity(Intent(this, WelcomeActivity::class.java))
        else offerCrashReport()

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)

        if (library.size == 0) toast("No se encontraron presets en el APK")
        else if (savedMode == PresetLibrary.Mode.MI_WINAMP && library.mode != savedMode)
            toast("Toca 📚 para importar tus presets")
    }

    /** Si la app se cerró sola la última vez, ofrece compartir el reporte (una sola vez por cierre). */
    private fun offerCrashReport() {
        val f = CrashLog.pending(this).firstOrNull() ?: return
        if (prefs.getString("crashSeen", "") == f.name) return
        prefs.edit().putString("crashSeen", f.name).apply()
        android.app.AlertDialog.Builder(this)
            .setTitle("Kosmofonic se cerró inesperadamente")
            .setMessage("Se guardó un reporte con el error. ¿Quieres compartirlo para corregirlo? Puedes pegarlo en el chat.")
            .setPositiveButton("Compartir") { _, _ -> CrashLog.share(this, f.readText()) }
            .setNegativeButton("Ahora no", null)
            .show()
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
        if (controller == null) { pendingQueue = listOf(uri to name); return }
        setQueue(listOf(uri to name))
    }

    override fun onStart() {
        super.onStart()
        AudioTap.enabled = true
        viz.active = plPanel.visibility != View.VISIBLE && prefs.getBoolean("showViz", true)
        ui.post(ticker)
    }

    override fun onResume() {
        super.onResume()
        applySettings()
        viz.onResume()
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
        viz.presetSeconds = prefs.getFloat("presetSeconds", 25f).toDouble()
        viz.hardCuts = prefs.getBoolean("hardCuts", false)
        library.shuffle = prefs.getBoolean("shuffle", true)
        mainWin.showRemaining = prefs.getBoolean("remaining", false)
        val showViz = prefs.getBoolean("showViz", true)
        viz.visibility = if (showViz) View.VISIBLE else View.GONE
        vizFrameRef.setBackgroundColor(if (showViz) Color.BLACK else K.CREMA)
        viz.active = showViz && plPanel.visibility != View.VISIBLE
        refreshToggles()
        updatePlayState()
    }
    override fun onPause() { viz.onPause(); super.onPause() }

    // ---------- Ahorro automático ----------
    private fun chosenQuality() = runCatching { VisualizerView.Quality.valueOf(prefs.getString("quality", "NORMAL")!!) }
        .getOrDefault(VisualizerView.Quality.NORMAL)

    /** Motivo para bajar MilkDrop a Ahorro por su cuenta, o null si no hace falta. */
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

    private fun applyQuality(announce: Boolean) {
        val chosen = chosenQuality()
        val reason = autoSaverReason()?.takeIf { chosen != VisualizerView.Quality.AHORRO }
        val q = if (reason != null) VisualizerView.Quality.AHORRO else chosen
        if (q != viz.quality) viz.quality = q
        if (::qBtn.isInitialized) qBtn.text = "◐ ${q.label}" + if (reason != null) " ⚡" else ""
        if (announce && reason != autoReason) {
            if (reason != null) flash("⚡ MilkDrop en Ahorro: $reason")
            else flash("MilkDrop vuelve a calidad ${chosen.label}")
        }
        autoReason = reason
    }

    override fun onStop() {
        viz.active = false
        AudioTap.enabled = false
        ui.removeCallbacks(ticker)
        saveQueue(force = true)
        super.onStop()
    }

    override fun onDestroy() {
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        super.onDestroy()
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
            if (pendingQueue == null && c.mediaItemCount == 0) restoreQueue(c)
            pendingQueue?.let { pendingQueue = null; setQueue(it) }
            plPanel.refresh()
        }, ContextCompat.getMainExecutor(this))
    }

    // ---------- Reproducción ----------
    private val playerListener = object : Player.Listener {
        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) = updateTitle()
        override fun onIsPlayingChanged(isPlaying: Boolean) = updatePlayState()
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            updateTitle(); plPanel.refresh(); saveQueue(force = true)
        }
        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            plPanel.refresh(); saveQueue(force = true)
        }
    }

    // Título que avanza letra por letra, como en Winamp
    private var scrollSrc = ""
    private var scrollPos = 0
    private fun setScroll(text: String) {
        if (text == scrollSrc.substringBefore(SCROLL_SEP)) return
        scrollSrc = text + SCROLL_SEP
        scrollPos = 0
        titleText.text = scrollSrc
    }
    private val scroller = object : Runnable {
        override fun run() {
            if (scrollSrc.isNotEmpty()) {
                val fits = titleText.paint.measureText(scrollSrc.substringBefore(SCROLL_SEP)) <= titleText.width
                if (fits) {
                    titleText.text = scrollSrc.substringBefore(SCROLL_SEP)
                } else {
                    scrollPos = (scrollPos + 1) % scrollSrc.length
                    titleText.text = scrollSrc.substring(scrollPos) + scrollSrc.substring(0, scrollPos)
                }
            }
            ui.postDelayed(this, 220)
        }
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
                if (c.isPlaying) stopped = false
                mainWin.playState = if (c.isPlaying) 1 else if (stopped || c.mediaItemCount == 0) 0 else 2
                viz.playing = c.isPlaying || CaptureService.active
                if (CaptureService.active) {
                    mainWin.playState = 1
                    mainWin.title = "VISUALIZANDO OTRA APP (SPOTIFY, YOUTUBE...)"
                }
                mainWin.shuffle = c.shuffleModeEnabled
                mainWin.repeat = c.repeatMode != Player.REPEAT_MODE_OFF
                mainWin.volume = c.volume
                mainWin.khz = AudioTap.sampleRate / 1000
                mainWin.stereo = AudioTap.channels >= 2
                mainWin.invalidate()
            }
            // La captura de otra app puede detenerse desde su notificación
            if (CaptureService.active != lastCapture) {
                lastCapture = CaptureService.active
                captureBtn.text = if (lastCapture) "🎧 Detener" else "🎧 Otra app"
                if (!lastCapture) { mainWin.title = "KOSMOFONIC"; updateTitle() }
                updatePlayState()
            }
            if (tick % 40 == 0) applyQuality(announce = true) // cada ~10 s: batería y temperatura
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

    private fun setQueue(items: List<Pair<Uri, String>>, append: Boolean = false) {
        val c = controller ?: run {
            pendingQueue = items
            toast("Conectando con el reproductor…")
            return
        }
        val media = items.map { (uri, name) ->
            MediaItem.Builder()
                .setMediaId(uri.toString())
                .setRequestMetadata(
                    MediaItem.RequestMetadata.Builder()
                        .setMediaUri(uri)
                        .setExtras(Bundle().apply { putString(PlaybackService.EXTRA_NAME, name.substringBeforeLast('.')) })
                        .build()
                )
                .build()
        }
        if (append && c.mediaItemCount > 0) {
            c.addMediaItems(media)
            toast("${media.size} canción(es) agregada(s) a la lista")
        } else {
            c.setMediaItems(media)
            c.prepare()
            stopped = false
            c.play()
            toast("${media.size} canción(es) en la lista")
        }
        saveQueue(force = true)
    }

    private fun updateTitle() {
        val c = controller ?: return
        val md = c.mediaMetadata
        var t = listOfNotNull(
            md.artist?.toString()?.takeIf { it.isNotBlank() },
            md.title?.toString()?.takeIf { it.isNotBlank() },
        ).joinToString(" - ")
        // Respaldo: el nombre del archivo, sacado de la ruta de la canción actual
        if (t.isBlank()) t = c.currentMediaItem?.mediaId?.takeIf { it.isNotEmpty() }?.let { fileTitle(it) } ?: ""
        val n = if (c.mediaItemCount > 0) "${c.currentMediaItemIndex + 1}. " else ""
        setScroll(if (t.isBlank()) "KOSMOFONIC" else "$n$t")
        if (!CaptureService.active) mainWin.title = if (t.isBlank()) "KOSMOFONIC" else "$n$t"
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
    private val mainListener = object : MainWindowView.Listener {
        override fun onPrev() { controller?.seekToPreviousMediaItem() }
        override fun onPlay() {
            val c = controller ?: return
            if (c.mediaItemCount == 0) { pickFiles.launch(arrayOf("audio/*")); return }
            if (stopped) c.seekTo(0)
            stopped = false
            c.play()
        }
        override fun onPause() { controller?.let { if (it.isPlaying) it.pause() else if (!stopped) it.play() } }
        override fun onStop() { controller?.let { it.pause(); it.seekTo(0) }; stopped = true }
        override fun onNext() { controller?.seekToNextMediaItem() }
        override fun onEject() { pickFiles.launch(arrayOf("audio/*")) }
        override fun onSeek(fraction: Float) { controller?.let { if (it.duration > 0) it.seekTo((it.duration * fraction).toLong()) } }
        override fun onVolume(v: Float) { controller?.volume = v }
        override fun onShuffle() { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
        override fun onRepeat() {
            controller?.let { it.repeatMode = if (it.repeatMode == Player.REPEAT_MODE_OFF) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF }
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
        val id = c.currentMediaItem?.mediaId ?: return
        val dur = c.duration
        if (dur <= 0 || id == kbpsFor) return
        kbpsFor = id
        Thread {
            val len = runCatching { DocumentFile.fromSingleUri(this, Uri.parse(id))?.length() ?: 0L }.getOrDefault(0L)
            val k = if (len > 0) (len * 8 / dur).toInt() else 0 // bytes*8/ms = kbit/s
            runOnUiThread { mainWin.kbps = k.coerceIn(0, 999) }
        }.start()
    }

    // ---------- Respaldo y restauración ----------
    private val exportBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) return@registerForActivityResult
        saveQueue(force = true)
        Thread {
            val r = runCatching { Backup.export(this, uri) }
            runOnUiThread {
                r.onSuccess { toast("Respaldo listo: ${it.prefs} ajustes y ${it.files} archivos") }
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
                    android.app.AlertDialog.Builder(this)
                        .setTitle("Respaldo restaurado")
                        .setMessage("Se recuperaron ${it.prefs} ajustes y ${it.files} archivos.\n\n" +
                            "Para que tus listas vuelvan a sonar, elige la carpeta donde está tu música " +
                            "(por ejemplo \"Download\" o \"Music\"). Kosmofonic buscará cada canción por su nombre.")
                        .setPositiveButton("Elegir carpeta") { _, _ -> reconnectMusic.launch(null) }
                        .setNegativeButton("Ahora no") { _, _ -> recreate() }
                        .setCancelable(false)
                        .show()
                }.onFailure { toast("No pude leer ese respaldo: ${it.message}") }
            }
        }.start()
    }

    private val reconnectMusic = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree == null) { recreate(); return@registerForActivityResult }
        keepPermission(tree)
        toast("Buscando tus canciones…")
        Thread {
            val r = runCatching { Backup.reconnect(this, tree) }.getOrNull()
            runOnUiThread {
                if (r == null) toast("No pude revisar esa carpeta")
                else toast("Reconectadas ${r.fixed} canciones" + if (r.missing > 0) "; ${r.missing} no se encontraron" else "")
                controller?.let { c -> if (c.mediaItemCount > 0) { c.stop(); c.clearMediaItems() } }
                recreate()
            }
        }.start()
    }

    private fun showSettingsMenu(anchor: View) {
        val m = PopupMenu(this, anchor)
        m.menu.add(0, 1, 0, "💾 Respaldar configuración…")
        m.menu.add(0, 2, 1, "📥 Restaurar un respaldo…")
        m.menu.add(0, 3, 2, "🔗 Reconectar música de mis listas…")
        m.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> exportBackup.launch("kosmofonic-respaldo-" +
                    java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()) + ".zip")
                2 -> importBackup.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                3 -> reconnectMusic.launch(null)
            }
            true
        }
        m.show()
    }

    // ---------- Ecualizador ----------
    private val eqListener = object : EqWindowView.Listener {
        override fun onEqChanged() { EqSettings.save(this@MainActivity) }
        override fun onClose() = mainListener.onEq()
        override fun onPresets(anchor: View) {
            val m = PopupMenu(this@MainActivity, anchor)
            EqSettings.PRESETS.forEachIndexed { i, (name, _) -> m.menu.add(0, i, i, name) }
            m.setOnMenuItemClickListener { item ->
                val (name, g) = EqSettings.PRESETS[item.itemId]
                for (k in 0 until 10) EqSettings.gainsDb[k] = g[k].coerceIn(-EqSettings.MAX_DB, EqSettings.MAX_DB)
                EqSettings.enabled = true
                EqSettings.changed(); EqSettings.save(this@MainActivity)
                eqWin.invalidate()
                toast("Ecualizador: $name")
                true
            }
            m.show()
        }
    }

    // ---------- Lista de reproducción ----------
    private fun togglePlaylist() {
        val show = plPanel.visibility != View.VISIBLE
        plPanel.visibility = if (show) View.VISIBLE else View.GONE
        mainWin.plOn = show
        viz.active = !show && prefs.getBoolean("showViz", true) // con la lista encima, MilkDrop deja de dibujarse
        mainWin.invalidate()
        if (show) { plPanel.refresh(); plPanel.scrollToCurrent() }
    }

    private val plHost = object : PlaylistPanel.Host {
        override fun count() = controller?.mediaItemCount ?: 0
        override fun uriAt(i: Int) = controller?.getMediaItemAt(i)?.mediaId ?: ""
        override fun currentIndex() = controller?.currentMediaItemIndex ?: -1
        override fun play(i: Int) {
            val c = controller ?: return
            c.seekTo(i, 0); stopped = false; c.play()
        }
        override fun onClose() = togglePlaylist()

        override fun onLongPress(i: Int, anchor: View) {
            val c = controller ?: return
            val m = PopupMenu(this@MainActivity, anchor)
            m.menu.add(0, 1, 0, "▶ Reproducir ahora")
            m.menu.add(0, 2, 1, "⤵ Reproducir después de la actual")
            m.menu.add(0, 3, 2, "▲ Subir")
            m.menu.add(0, 4, 3, "▼ Bajar")
            m.menu.add(0, 5, 4, "✕ Quitar de la lista")
            m.setOnMenuItemClickListener { item ->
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

        override fun onAdd(anchor: View) {
            val m = PopupMenu(this@MainActivity, anchor)
            m.menu.add(0, 1, 0, "🎵 Canciones sueltas… (se suman al final)")
            m.menu.add(0, 2, 1, "📁 Una carpeta completa… (se suma al final)")
            m.setOnMenuItemClickListener { item ->
                appendNext = true
                if (item.itemId == 1) pickFiles.launch(arrayOf("audio/*")) else pickFolder.launch(null)
                true
            }
            m.show()
        }

        override fun onRemove(anchor: View) {
            val c = controller ?: return
            val sel = plPanel.selectedIndex.takeIf { it in 0 until c.mediaItemCount } ?: c.currentMediaItemIndex
            val m = PopupMenu(this@MainActivity, anchor)
            if (sel >= 0 && c.mediaItemCount > 0) m.menu.add(0, 1, 0, "Quitar: ${TrackInfo.label(this@MainActivity, uriAt(sel))}")
            m.menu.add(0, 2, 1, "Vaciar toda la lista")
            m.setOnMenuItemClickListener { item ->
                if (item.itemId == 1) c.removeMediaItem(sel)
                else { c.stop(); c.clearMediaItems(); stopped = true }
                true
            }
            m.show()
        }

        override fun onLists(anchor: View) {
            val names = PlaylistStore.names(this@MainActivity)
            val m = PopupMenu(this@MainActivity, anchor)
            m.menu.add(0, 1, 0, "💾 Guardar la lista actual con un nombre…")
            names.forEachIndexed { i, n -> m.menu.add(0, 100 + i, 1 + i, "📂 Abrir \"$n\" (reemplaza la actual)") }
            if (names.isNotEmpty()) m.menu.add(0, 2, 1000, "🗑 Borrar una lista…")
            m.setOnMenuItemClickListener { item ->
                when (val id = item.itemId) {
                    1 -> askSaveList()
                    2 -> askDeleteList(anchor, names)
                    else -> names.getOrNull(id - 100)?.let { openList(it) }
                }
                true
            }
            m.show()
        }
    }

    private fun currentUris(): List<String> {
        val c = controller ?: return emptyList()
        return List(c.mediaItemCount) { c.getMediaItemAt(it).mediaId }
    }

    private fun saveQueue(force: Boolean = false) {
        val c = controller ?: return
        val now = System.currentTimeMillis()
        if (!force && now - lastSave < 5000) return
        lastSave = now
        PlaylistStore.save(this, PlaylistStore.CURRENT, currentUris(), c.currentMediaItemIndex.coerceAtLeast(0), c.currentPosition.coerceAtLeast(0))
    }

    private fun restoreQueue(c: MediaController) {
        val l = PlaylistStore.load(this, PlaylistStore.CURRENT) ?: return
        if (l.uris.isEmpty()) return
        c.setMediaItems(l.uris.map { itemFor(it) }, l.index.coerceIn(0, l.uris.size - 1), l.positionMs)
        c.prepare()
        stopped = false // queda en pausa, lista para continuar
    }

    private fun askSaveList() {
        if (currentUris().isEmpty()) { toast("La lista está vacía"); return }
        val input = android.widget.EditText(this).apply { hint = "Nombre de la lista"; setSingleLine() }
        android.app.AlertDialog.Builder(this)
            .setTitle("Guardar lista")
            .setView(input)
            .setPositiveButton("Guardar") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) toast("Ponle un nombre")
                else { PlaylistStore.save(this, name, currentUris()); toast("Lista \"$name\" guardada") }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun askDeleteList(anchor: View, names: List<String>) {
        val m = PopupMenu(this, anchor)
        names.forEachIndexed { i, n -> m.menu.add(0, i, i, "Borrar \"$n\"") }
        m.setOnMenuItemClickListener { item ->
            val n = names[item.itemId]
            android.app.AlertDialog.Builder(this)
                .setMessage("¿Borrar la lista \"$n\"? Tus canciones no se borran, solo la lista.")
                .setPositiveButton("Borrar") { _, _ -> PlaylistStore.delete(this, n); toast("Lista borrada") }
                .setNegativeButton("Cancelar", null)
                .show()
            true
        }
        m.show()
    }

    private fun openList(name: String) {
        val c = controller ?: return
        val l = PlaylistStore.load(this, name) ?: return toast("No pude abrir esa lista")
        if (l.uris.isEmpty()) return toast("Esa lista está vacía")
        c.setMediaItems(l.uris.map { itemFor(it) })
        c.prepare(); stopped = false; c.play()
        toast("Lista \"$name\": ${l.uris.size} canciones")
    }

    // ---------- Skins ----------
    private val importSkins = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@registerForActivityResult
        Thread {
            var n = 0
            var last: java.io.File? = null
            for (u in uris) {
                val name = displayName(u).let { if (it.endsWith(".wsz", true) || it.endsWith(".zip", true)) it.substringBeforeLast('.') + ".wsz" else "$it.wsz" }
                val out = java.io.File(Skin.dir(this), name)
                val ok = runCatching {
                    contentResolver.openInputStream(u)?.use { i -> out.outputStream().use { i.copyTo(it) } }
                    Skin.fromFile(this, out) != null
                }.getOrDefault(false)
                if (ok) { n++; last = out } else out.delete()
            }
            runOnUiThread {
                toast(if (n > 0) "$n skin(s) importado(s)" else "No pude leer esos archivos como skins .wsz")
                last?.let { applySkin(it) }
            }
        }.start()
    }

    private fun applySkin(f: java.io.File?) {
        Thread {
            val s = if (f == null) Skin.base(this) else Skin.fromFile(this, f)
            runOnUiThread {
                if (s == null) { toast("Ese skin no se pudo cargar"); return@runOnUiThread }
                mainWin.skin = s
                eqWin.skin = s
                plPanel.setSkin(s)
                prefs.edit().putString("skin", f?.name ?: "").apply()
            }
        }.start()
    }

    private fun loadSavedSkin() {
        val name = prefs.getString("skin", "") ?: ""
        val f = if (name.isEmpty()) null else java.io.File(Skin.dir(this), name).takeIf { it.exists() }
        applySkin(f)
    }

    private fun showSkinMenu(anchor: View) {
        val menu = PopupMenu(this, anchor)
        val files = Skin.installed(this)
        val current = prefs.getString("skin", "") ?: ""
        menu.menu.add(0, 1, 0, "Importar skins (.wsz)…")
        menu.menu.add(0, 2, 1, (if (current.isEmpty()) "● " else "") + "Skin clásico (base)")
        files.forEachIndexed { i, f ->
            menu.menu.add(0, 100 + i, 2 + i, (if (f.name == current) "● " else "") + f.nameWithoutExtension.replace('_', ' '))
        }
        menu.setOnMenuItemClickListener { item ->
            when (val id = item.itemId) {
                1 -> importSkins.launch(arrayOf("*/*"))
                2 -> applySkin(null)
                else -> files.getOrNull(id - 100)?.let { applySkin(it) }
            }
            true
        }
        menu.show()
    }

    // ---------- Presets ----------
    private fun showPreset(i: Int) {
        favBtn.text = if (library.isFavorite(i)) "★" else "☆"
        val name = library.nameOf(i)
        presetText.text = name
        banner.text = "${library.categoryOf(i)} · $name"
        banner.animate().cancel()
        banner.alpha = 1f
        banner.animate().alpha(0f).setStartDelay(2500).setDuration(600).start()
    }

    private fun refreshToggles() {
        lockBtn.alpha = if (viz.locked) 1f else 0.5f
        shuffleBtn.alpha = if (library.shuffle) 1f else 0.5f
        cutsBtn.alpha = if (viz.hardCuts) 1f else 0.5f
    }

    private fun setupGestures() {
        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                val x = e.x / viz.width
                when {
                    x > 0.7f -> viz.next()
                    x < 0.3f -> viz.previous()
                    else -> togglePanel()
                }
                return true
            }
            override fun onDoubleTap(e: MotionEvent): Boolean { togglePanel(); return true }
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
        for (v in listOf<View>(topPanel, panel, sideScroll)) (v.parent as? ViewGroup)?.removeView(v)
        if (isLandscape()) {
            root.orientation = LinearLayout.HORIZONTAL
            sideCol.addView(topPanel, LinearLayout.LayoutParams(MATCH, WRAP))
            sideCol.addView(panel, LinearLayout.LayoutParams(MATCH, WRAP))
            val w = (resources.displayMetrics.widthPixels * 0.42f).toInt().coerceAtMost(dp(420))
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

    private fun applyPanelVisibility() {
        val v = if (panelsShown) View.VISIBLE else View.GONE
        if (isLandscape()) {
            sideScroll.visibility = v
            topPanel.visibility = View.VISIBLE
            panel.visibility = View.VISIBLE
        } else {
            topPanel.visibility = v
            panel.visibility = v
        }
    }

    private fun applyInsets() {
        val b = bars
        if (isLandscape()) {
            sideCol.setPadding(b.left, b.top, 0, b.bottom)
            topPanel.setPadding(dp(6), dp(4), dp(6), dp(4))
            panel.setPadding(dp(6), dp(2), dp(6), dp(6))
            banner.setPadding(dp(12), dp(8) + b.top, dp(12) + b.right, dp(8))
        } else {
            sideCol.setPadding(0, 0, 0, 0)
            topPanel.setPadding(dp(6) + b.left, dp(4) + b.top, dp(6) + b.right, dp(4))
            panel.setPadding(dp(6) + b.left, dp(2), dp(6) + b.right, dp(6) + b.bottom)
            banner.setPadding(dp(12) + b.left, dp(8), dp(12) + b.right, dp(8))
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        arrange()
    }

    /** Mensaje breve sobre el visual (el mismo letrero que muestra el nombre del preset). */
    private fun flash(msg: String) {
        banner.text = msg
        banner.animate().cancel()
        banner.alpha = 1f
        banner.animate().alpha(0f).setStartDelay(3500).setDuration(600).start()
    }

    // ---------- Interfaz (provisional, estilo Winamp) ----------
    private fun panelBox() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.rgb(58, 60, 88), Color.rgb(30, 31, 46)),
        ).apply { setStroke(dp(1), Color.rgb(120, 124, 160)) }
    }

    private fun buildTop(): LinearLayout {
        val p = panelBox()
        val lcd = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(8), dp(2), dp(8), dp(2))
            gravity = Gravity.CENTER_VERTICAL
        }
        timeText = TextView(this).apply {
            text = "00:00"; setTextColor(green); textSize = 24f; typeface = Typeface.MONOSPACE
            setPadding(0, 0, dp(10), 0)
        }
        titleText = TextView(this).apply {
            text = "KOSMOFONIC"; setTextColor(green); textSize = 14f; typeface = Typeface.MONOSPACE
            isSingleLine = true; setHorizontallyScrolling(true); ellipsize = null
        }
        lcd.addView(timeText, LinearLayout.LayoutParams(WRAP, WRAP))
        lcd.addView(titleText, LinearLayout.LayoutParams(0, WRAP, 1f))
        p.addView(lcd, LinearLayout.LayoutParams(MATCH, WRAP))

        seek = SeekBar(this).apply {
            max = 1000
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, v: Int, fromUser: Boolean) {
                    if (fromUser) controller?.let { c -> if (c.duration > 0) timeText.text = fmt(c.duration * v / 1000) }
                }
                override fun onStartTrackingTouch(s: SeekBar) { userSeeking = true }
                override fun onStopTrackingTouch(s: SeekBar) {
                    userSeeking = false
                    controller?.let { c -> if (c.duration > 0) c.seekTo(c.duration * s.progress / 1000) }
                }
            })
        }
        p.addView(seek, LinearLayout.LayoutParams(MATCH, dp(28)))
        return p
    }

    private fun buildPanel(): LinearLayout {
        val p = panelBox()

        val row = hRow()
        playBtn = btn("▶") { }
        val cfgBtn = btn("⚙") { }
        cfgBtn.setOnClickListener { openSettings.launch(Intent(this, SettingsActivity::class.java)) }
        row.addView(cfgBtn, weight(0.8f))
        captureBtn = btn(if (CaptureService.active) "🎧 Detener" else "🎧 Otra app") { toggleCapture() }
        row.addView(captureBtn, weight(1.8f))
        row.addView(btn("🎨 Skin") { }.also { b -> b.setOnClickListener { showSkinMenu(b) } }, weight(1.4f))
        qBtn = btn("◐ ${viz.quality.label}") { }
        qBtn.setOnClickListener {
            val all = VisualizerView.Quality.values()
            val next = all[(chosenQuality().ordinal + 1) % all.size]
            prefs.edit().putString("quality", next.name).apply()
            applyQuality(announce = false)
            if (autoReason != null) { toast("Elegiste ${next.label}, pero sigue en Ahorro: $autoReason"); return@setOnClickListener }
            toast(when (next) {
                VisualizerView.Quality.AHORRO -> "MilkDrop: ahorro (30 cps, baja resolución)"
                VisualizerView.Quality.NORMAL -> "MilkDrop: normal (30 cps, media resolución)"
                VisualizerView.Quality.ALTA -> "MilkDrop: alta (60 cps, alta resolución) — gasta más batería"
            })
        }
        row.addView(qBtn, weight(1.6f))
        p.addView(row)

        val prow = hRow()
        prow.addView(btn("◀") { viz.previous() }, weight(0.8f))
        presetText = TextView(this).apply {
            setTextColor(green); textSize = 11f; typeface = Typeface.MONOSPACE; gravity = Gravity.CENTER
            isSingleLine = true; ellipsize = TextUtils.TruncateAt.END
            setBackgroundColor(Color.BLACK); setPadding(dp(4), dp(6), dp(4), dp(6))
        }
        prow.addView(presetText, weight(3f))
        prow.addView(btn("▶") { viz.next() }, weight(0.8f))
        lockBtn = btn("🔒") {
            viz.locked = !viz.locked; refreshToggles()
            toast(if (viz.locked) "Preset bloqueado" else "Cambio automático activado")
        }
        shuffleBtn = btn("🔀") {
            library.shuffle = !library.shuffle; prefs.edit().putBoolean("shuffle", library.shuffle).apply(); refreshToggles()
            toast(if (library.shuffle) "Presets al azar" else "Presets en orden")
        }
        cutsBtn = btn("⚡") {
            viz.hardCuts = !viz.hardCuts; prefs.edit().putBoolean("hardCuts", viz.hardCuts).apply(); refreshToggles()
            toast(if (viz.hardCuts) "Cortes con el ritmo: sí" else "Cortes con el ritmo: no")
        }
        collectionBtn = btn(shortLabel()) { }
        collectionBtn.setOnClickListener { showCollectionMenu(it) }
        favBtn = btn("☆") {
            val i = library.current
            if (i < 0) return@btn
            val on = library.toggleFavorite(i)
            favBtn.text = if (on) "★" else "☆"
            toast(if (on) "★ Agregado a favoritos" else "Quitado de favoritos")
        }
        favBtn.setTextColor(Color.rgb(200, 140, 0))
        prow.addView(favBtn, weight(0.8f))
        prow.addView(collectionBtn, weight(1.3f))
        prow.addView(lockBtn, weight(0.8f))
        row.addView(shuffleBtn, weight()); row.addView(cutsBtn, weight())
        p.addView(prow)
        return p
    }

    private fun hRow() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(4), 0, 0)
    }

    private fun btn(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; textSize = 13f; setTextColor(Color.rgb(20, 20, 30))
        minHeight = dp(34); minimumHeight = dp(34); setPadding(dp(2), 0, dp(2), 0)
        background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.rgb(222, 224, 236), Color.rgb(150, 154, 178)),
        ).apply { setStroke(dp(1), Color.rgb(60, 62, 84)); cornerRadius = dp(2).toFloat() }
        stateListAnimator = null
        setOnClickListener { onClick() }
    }

    private fun weight(w: Float = 1f) = LinearLayout.LayoutParams(0, dp(36), w).apply { marginEnd = dp(3) }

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
        runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    private fun displayName(uri: Uri): String =
        DocumentFile.fromSingleUri(this, uri)?.name ?: uri.lastPathSegment ?: "Pista"

    private fun fmt(ms: Long): String {
        val s = ms / 1000
        return "%02d:%02d".format(s / 60, s % 60)
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        private const val SCROLL_SEP = "  ***  "
        private val AUDIO_EXT = Regex("\\.(mp3|flac|ogg|oga|opus|m4a|aac|wav|wma)$", RegexOption.IGNORE_CASE)
    }
}
