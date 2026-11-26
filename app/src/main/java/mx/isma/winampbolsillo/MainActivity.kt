package mx.isma.winampbolsillo

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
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
    private var pendingQueue: List<Pair<Uri, String>>? = null

    private val green = Color.rgb(0, 226, 0)
    private val prefs by lazy { getSharedPreferences("winamp", MODE_PRIVATE) }

    // ---------- Selección de música ----------
    private val pickFiles = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { keepPermission(it) }
            setQueue(uris.map { it to displayName(it) })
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
                if (found.isEmpty()) toast("No encontré audio en esa carpeta") else setQueue(found)
            }
        }.start()
    }

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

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
        if (!ok) toast("\"Mi Winamp\" está vacía: importa tus presets. Usando Cream of the Crop")
        else toast("${library.mode.label}: ${library.size} presets")
        collectionBtn.text = shortLabel()
        viz.next()
    }

    private fun shortLabel() = when (library.mode) {
        PresetLibrary.Mode.MI_WINAMP -> "📚 Mi"
        PresetLibrary.Mode.COTC -> "📚 CotC"
        PresetLibrary.Mode.TODOS -> "📚 Todo"
    }

    private fun showCollectionMenu(anchor: View) {
        val menu = PopupMenu(this, anchor)
        menu.menu.add(0, 1, 0, "Mi Winamp (${library.mineCount})")
        menu.menu.add(0, 2, 1, "Cream of the Crop")
        menu.menu.add(0, 3, 2, "Todos")
        menu.menu.add(0, 4, 3, "Importar presets/texturas (.zip)…")
        menu.menu.add(0, 5, 4, "Importar carpeta…")
        menu.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> setCollection(PresetLibrary.Mode.MI_WINAMP)
                2 -> setCollection(PresetLibrary.Mode.COTC)
                3 -> setCollection(PresetLibrary.Mode.TODOS)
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

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        viz = VisualizerView(this, library, textures) { i -> showPreset(i) }
        viz.hardCuts = prefs.getBoolean("hardCuts", false)
        root.addView(viz, FrameLayout.LayoutParams(MATCH, MATCH))

        banner = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 14f; setShadowLayer(4f, 0f, 0f, Color.BLACK)
            setPadding(dp(14), dp(10), dp(14), dp(10)); alpha = 0f; maxLines = 2
        }
        root.addView(banner, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))

        panel = buildPanel()
        root.addView(panel, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
        setContentView(root)

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            panel.setPadding(dp(8) + bars.left, dp(6), dp(8) + bars.right, dp(8) + bars.bottom)
            banner.setPadding(dp(14) + bars.left, dp(10) + bars.top, dp(14) + bars.right, dp(10))
            insets
        }
        WindowInsetsControllerCompat(window, root).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        setupGestures()
        refreshToggles()
        connectPlayer()

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)

        if (library.size == 0) toast("No se encontraron presets en el APK")
        else if (savedMode == PresetLibrary.Mode.MI_WINAMP && library.mode != savedMode)
            toast("Toca 📚 para importar tus presets de Winamp")
    }

    override fun onStart() {
        super.onStart()
        ui.post(ticker)
    }

    override fun onResume() { super.onResume(); viz.onResume() }
    override fun onPause() { viz.onPause(); super.onPause() }

    override fun onStop() {
        ui.removeCallbacks(ticker)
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
            pendingQueue?.let { pendingQueue = null; setQueue(it) }
        }, ContextCompat.getMainExecutor(this))
    }

    // ---------- Reproducción ----------
    private val playerListener = object : Player.Listener {
        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) = updateTitle()
        override fun onIsPlayingChanged(isPlaying: Boolean) = updatePlayState()
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = updateTitle()
    }

    private val ticker = object : Runnable {
        override fun run() {
            controller?.let { c ->
                val pos = c.currentPosition.coerceAtLeast(0)
                val dur = c.duration
                timeText.text = fmt(pos)
                if (!userSeeking && dur > 0) seek.progress = (pos * 1000 / dur).toInt()
            }
            ui.postDelayed(this, 250)
        }
    }

    private fun setQueue(items: List<Pair<Uri, String>>) {
        val c = controller ?: run {
            pendingQueue = items
            toast("Conectando con el reproductor…")
            return
        }
        val media = items.map { (uri, name) ->
            MediaItem.Builder()
                .setMediaId(uri.toString())
                .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
                .setMediaMetadata(MediaMetadata.Builder().setTitle(name.substringBeforeLast('.')).build())
                .build()
        }
        c.setMediaItems(media)
        c.prepare()
        c.play()
        toast("${media.size} canción(es) en la lista")
    }

    private fun updateTitle() {
        val c = controller ?: return
        val md = c.mediaMetadata
        val t = listOfNotNull(md.artist?.toString()?.takeIf { it.isNotBlank() }, md.title?.toString()).joinToString(" - ")
        val n = if (c.mediaItemCount > 0) "${c.currentMediaItemIndex + 1}. " else ""
        titleText.text = if (t.isBlank()) "WINAMP DE BOLSILLO" else "$n$t   ***   "
        titleText.isSelected = true
    }

    private fun updatePlayState() {
        val playing = controller?.isPlaying == true
        playBtn.text = if (playing) "❚❚" else "▶"
        if (playing) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    // ---------- Presets ----------
    private fun showPreset(i: Int) {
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
        val show = panel.visibility != View.VISIBLE
        panel.visibility = if (show) View.VISIBLE else View.GONE
    }

    // ---------- Interfaz (provisional, estilo Winamp) ----------
    private fun buildPanel(): LinearLayout {
        val p = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(58, 60, 88), Color.rgb(30, 31, 46)),
            ).apply { setStroke(dp(1), Color.rgb(120, 124, 160)) }
            alpha = 0.94f
        }

        val lcd = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(8), dp(4), dp(8), dp(4))
            gravity = Gravity.CENTER_VERTICAL
        }
        timeText = TextView(this).apply {
            text = "00:00"; setTextColor(green); textSize = 26f; typeface = Typeface.MONOSPACE
            setPadding(0, 0, dp(10), 0)
        }
        titleText = TextView(this).apply {
            text = "WINAMP DE BOLSILLO"; setTextColor(green); textSize = 14f; typeface = Typeface.MONOSPACE
            isSingleLine = true; ellipsize = TextUtils.TruncateAt.MARQUEE; marqueeRepeatLimit = -1
            isSelected = true; isFocusable = true; isFocusableInTouchMode = true
        }
        lcd.addView(timeText)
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
        p.addView(seek, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(4) })

        val row = hRow()
        row.addView(btn("⏮") { controller?.seekToPreviousMediaItem() }, weight())
        playBtn = btn("▶") { controller?.let { if (it.isPlaying) it.pause() else it.play() } }
        row.addView(playBtn, weight())
        row.addView(btn("■") { controller?.let { it.pause(); it.seekTo(0) } }, weight())
        row.addView(btn("⏭") { controller?.seekToNextMediaItem() }, weight())
        row.addView(btn("⏏ Archivos") { pickFiles.launch(arrayOf("audio/*")) }, weight(1.6f))
        row.addView(btn("📁 Carpeta") { pickFolder.launch(null) }, weight(1.6f))
        p.addView(row)

        val prow = hRow()
        prow.addView(btn("◀") { viz.previous() }, weight(0.8f))
        presetText = TextView(this).apply {
            setTextColor(green); textSize = 11f; typeface = Typeface.MONOSPACE; gravity = Gravity.CENTER
            isSingleLine = true; ellipsize = TextUtils.TruncateAt.END
            setBackgroundColor(Color.BLACK); setPadding(dp(4), dp(8), dp(4), dp(8))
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
        prow.addView(collectionBtn, weight(1.3f))
        prow.addView(lockBtn, weight(0.8f)); prow.addView(shuffleBtn, weight(0.8f)); prow.addView(cutsBtn, weight(0.8f))
        p.addView(prow)
        return p
    }

    private fun hRow() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(4), 0, 0)
    }

    private fun btn(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; textSize = 13f; setTextColor(Color.rgb(20, 20, 30))
        minHeight = dp(40); minimumHeight = dp(40); setPadding(dp(2), 0, dp(2), 0)
        background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.rgb(222, 224, 236), Color.rgb(150, 154, 178)),
        ).apply { setStroke(dp(1), Color.rgb(60, 62, 84)); cornerRadius = dp(2).toFloat() }
        stateListAnimator = null
        setOnClickListener { onClick() }
    }

    private fun weight(w: Float = 1f) = LinearLayout.LayoutParams(0, dp(42), w).apply { marginEnd = dp(3) }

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
        private val AUDIO_EXT = Regex("\\.(mp3|flac|ogg|oga|opus|m4a|aac|wav|wma)$", RegexOption.IGNORE_CASE)
    }
}
