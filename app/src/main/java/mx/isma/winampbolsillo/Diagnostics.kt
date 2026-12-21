package mx.isma.winampbolsillo

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.view.ViewTreeObserver
import androidx.core.content.edit
import java.io.File
import java.util.TreeMap
import java.util.zip.ZipFile

/**
 * Diagnóstico de rendimiento y estabilidad, opcional y fuera de la interfaz normal
 * (se abre con una pulsación larga sobre "Kosmofonic … versión de prueba" en Ajustes).
 *
 * Reglas de diseño:
 *  - Apagado por omisión. Con `on == false` cada punto de medición cuesta una lectura de una variable.
 *  - No mide con algoritmos nuevos ni cambia ninguna conducta: solo observa.
 *  - Cada sección del JSON declara su "tipo": "medido" (leído directamente), "estimado" (calculado
 *    a partir de lecturas, con supuestos) o "sistema" (cifra que da Android y que no podemos verificar).
 *  - Todo se organiza en BLOQUES: un bloque empieza desde cero (contadores, cuadros, muestras) y se exporta
 *    solo. Un bloque no mezcla calidades: si cambia la calidad (Ultra/Ahorro) se cierra y abre otro.
 *  - Lo único que se registra siempre, aunque el diagnóstico esté apagado, son los eventos raros
 *    (reinicios del watchdog), en un archivo de texto con tope de tamaño.
 *  - No guarda canciones, rutas ni búsquedas: solo nombres de presets (archivos públicos de MilkDrop).
 */
object Diagnostics {
    const val PREF_ENABLED = "diagEnabled"
    const val SCHEMA = 2
    private const val PREFS = "winamp"
    private const val K_ID = "diagBloqueId"
    private const val K_LABEL = "diagBloqueEtiqueta"
    private const val K_QUALITY = "diagBloqueCalidad"
    private const val K_PROCS = "diagBloqueProcesos"

    @Volatile @JvmField var on = false

    // Application (no un Context cualquiera): vive tanto como el proceso, por lo que guardarlo en un campo estático no retiene pantallas.
    private var app: Application? = null
    private val lock = Any()

    // ---------- Sesión (del proceso) ----------
    private var processStartElapsed = 0L
    private var appCreateElapsed = 0L
    private var sessionStartElapsed = 0L
    private var sessionStartWall = 0L

    fun init(context: Context) {
        val c = context.applicationContext
        app = c as? Application
        processStartElapsed = Process.getStartElapsedRealtime()   // minSdk 26: siempre disponible (API 24+)
        appCreateElapsed = SystemClock.elapsedRealtime()
        sessionStartElapsed = appCreateElapsed
        sessionStartWall = System.currentTimeMillis()
        app?.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivityStarted(a: Activity) { startedActivities++ }
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivityStopped(a: Activity) { if (startedActivities > 0) startedActivities-- }
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
        on = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(PREF_ENABLED, false)
        if (on) ensureBlock()
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        val c = context.applicationContext
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean(PREF_ENABLED, enabled) }
        if (enabled) {
            app = app ?: (c as? Application)
            resetFrameClock()
            on = true
            ensureBlock()
            startSampler()
        } else {
            on = false
            stopSampler()
        }
    }

    // ---------- Bloques de medición ----------
    // Un bloque = una condición de prueba (p. ej. "ultra" o "ahorro"). Su identidad (id, etiqueta, calidad,
    // cuántos procesos lo han vivido) se guarda en las preferencias; sus cifras viven en memoria del proceso
    // actual, salvo los arranques, que se guardan en archivo porque el proceso muere entre un arranque y otro.
    private var blockId = 0L
    private var blockLabel = "sin-etiqueta"
    private var blockQuality = "Ultra"
    private var blockProcesses = 0
    private var blockStartElapsed = 0L
    private var blockOpenedBy = "automatico"
    private var blockLoaded = false
    private var prefsListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    private fun qualityOf(p: SharedPreferences): String = if (p.getString("quality", null) == "AHORRO") "Ahorro" else "Ultra"

    /** Carga el bloque guardado (una vez por proceso). Si la calidad cambió mientras no había proceso, abre otro bloque. */
    private fun ensureBlock() {
        val c = app ?: return
        if (blockLoaded) return
        blockLoaded = true
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val q = qualityOf(p)
        blockStartElapsed = SystemClock.elapsedRealtime()
        val savedId = p.getLong(K_ID, 0L)
        val savedQ = p.getString(K_QUALITY, null)
        if (savedId == 0L) {
            startBlock("sin-etiqueta", "automatico")
        } else if (savedQ != q) {
            startBlock(p.getString(K_LABEL, "sin-etiqueta") + "-" + q.lowercase(), "cambio_de_calidad_entre_procesos")
        } else {
            blockId = savedId
            blockLabel = p.getString(K_LABEL, "sin-etiqueta") ?: "sin-etiqueta"
            blockQuality = q
            blockProcesses = p.getInt(K_PROCS, 0) + 1
            blockOpenedBy = "continuado"
            p.edit { putInt(K_PROCS, blockProcesses) }
        }
        val l = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            if (on && key == "quality") {
                val nq = qualityOf(sp)
                if (nq != blockQuality) startBlock(blockLabel + "-" + nq.lowercase(), "cambio_de_calidad")
            }
        }
        prefsListener = l
        p.registerOnSharedPreferenceChangeListener(l)
    }

    /**
     * Empieza un bloque desde cero. Si el bloque anterior tenía datos, se guarda antes en `diagnostico/bloques/`
     * (siguen disponibles para exportar). Desde la pantalla de diagnóstico, o solo cuando cambia la calidad.
     */
    fun startBlock(rawLabel: String?, reason: String = "manual") {
        val c = app ?: return
        val label = DiagMath.cleanLabel(rawLabel)
        if (blockId != 0L && hasData()) archiveBlock(c, reason)
        resetData()
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        blockId = System.currentTimeMillis()
        blockLabel = label
        blockQuality = qualityOf(p)
        blockProcesses = 1
        blockStartElapsed = SystemClock.elapsedRealtime()
        blockOpenedBy = reason
        p.edit {
            putLong(K_ID, blockId)
            putString(K_LABEL, label)
            putString(K_QUALITY, blockQuality)
            putInt(K_PROCS, 1)
        }
    }

    /** Prefijo para el nombre del archivo exportado: etiqueta y calidad del bloque actual. */
    fun fileStem(): String = "kosmofonic-diag-$blockLabel-${blockQuality.lowercase()}"

    fun blockSummary(): String = if (blockId == 0L) "Sin bloque todavía."
    else "Bloque «$blockLabel» · calidad $blockQuality · ${frameRing.total} cuadros medidos · desde ${(SystemClock.elapsedRealtime() - blockStartElapsed) / 1000} s en este proceso"

    private fun hasData(): Boolean = frameRing.total > 0L || synchronized(lock) { spans.isNotEmpty() || samples.isNotEmpty() }

    private fun blockDir(c: Context) = File(File(c.filesDir, "diagnostico"), "bloques").apply { mkdirs() }

    private fun archiveBlock(c: Context, closedBy: String) {
        val json = runCatching { exportJson(c, ligero = true, cerradoPor = closedBy) }.getOrNull() ?: return
        val name = "$blockId-$blockLabel-${blockQuality.lowercase()}.json"
        Thread {
            runCatching {
                val d = blockDir(c)
                File(d, name).writeText(json)
                d.listFiles()?.sortedByDescending { it.name }?.drop(12)?.forEach { it.delete() }
            }
        }.start()
    }

    /** Bloques ya cerrados, del más reciente al más antiguo. */
    fun archivedBlocks(c: Context): List<File> =
        blockDir(c.applicationContext).listFiles { f -> f.name.endsWith(".json") }.orEmpty().sortedByDescending { it.name }

    // ---------- Arranque frío, tibio y caliente ----------
    // La clasificación está en DiagMath.classifyStart (con pruebas). Se mide hasta el primer cuadro dibujado.
    // Se guardan en archivo porque la prueba consiste en matar y reabrir la app.
    private var activityEverCreated = false
    private var createFirst = false
    private var createPending = false
    private var createT0 = 0L
    private var createPrevStopConfig = false
    private var lastStopWasConfigChange = false
    @Volatile private var startedActivities = 0

    fun onActivityCreate() {
        createFirst = !activityEverCreated
        activityEverCreated = true
        createPending = true
        createT0 = SystemClock.elapsedRealtime()
        createPrevStopConfig = lastStopWasConfigChange
    }

    fun onActivityStart(a: Activity) {
        if (!on) { createPending = false; return }
        ensureBlock()
        startSampler()
        val created = createPending
        createPending = false
        val processAge = createT0 - processStartElapsed
        val kind = DiagMath.classifyStart(created, createFirst, processAge, createPrevStopConfig, startedActivities > 1)
        val t0 = if (created && kind == DiagMath.ARR_FRIO) processStartElapsed else if (created) createT0 else SystemClock.elapsedRealtime()
        val id = blockId
        val quality = blockQuality
        val decor = a.window.decorView
        decor.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val vto = decor.viewTreeObserver
                if (vto.isAlive) vto.removeOnPreDrawListener(this)
                val ms = SystemClock.elapsedRealtime() - t0
                val line = Json.toJson(linkedMapOf(
                    "bloque_id" to id, "calidad" to quality, "epoch_ms" to System.currentTimeMillis(),
                    "tipo" to kind, "cuenta_como_arranque" to DiagMath.countsAsStart(kind),
                    "hasta_primer_cuadro_ms" to ms,
                    "edad_proceso_al_crear_pantalla_ms" to (if (created) processAge else null),
                ), pretty = false)
                val c = app
                if (c != null) Thread { appendJsonl(c, "arranques.jsonl", line, 100_000, 150) }.start()
                return true
            }
        })
    }

    fun onActivityStop(a: Activity) {
        lastStopWasConfigChange = a.isChangingConfigurations
        stopSampler()
    }

    private fun appendJsonl(c: Context, name: String, line: String, maxBytes: Long, keepLines: Int) {
        runCatching {
            synchronized(lock) {
                val d = File(c.filesDir, "diagnostico").apply { mkdirs() }
                val f = File(d, name)
                if (f.length() > maxBytes) f.writeText(f.readLines().takeLast(keepLines).joinToString("\n", postfix = "\n"))
                f.appendText(line + "\n")
            }
        }
    }

    private fun jsonlLines(c: Context, name: String, keep: Int): List<String> = runCatching {
        File(File(c.filesDir, "diagnostico"), name).readLines().takeLast(keep).filter { it.startsWith("{") && it.endsWith("}") }
    }.getOrDefault(emptyList())

    private fun longField(line: String, key: String): Long? =
        Regex("\"" + key + "\":(\\d+)").find(line)?.groupValues?.get(1)?.toLongOrNull()

    private fun startsJson(c: Context): Map<String, Any?> {
        val mine = jsonlLines(c, "arranques.jsonl", 150).filter { longField(it, "bloque_id") == blockId }
        val byKind = LinkedHashMap<String, MutableList<Float>>()
        for (l in mine) {
            val kind = Regex("\"tipo\":\"([a-z_]+)\"").find(l)?.groupValues?.get(1) ?: continue
            val ms = Regex("\"hasta_primer_cuadro_ms\":(\\d+)").find(l)?.groupValues?.get(1)?.toFloatOrNull() ?: continue
            byKind.getOrPut(kind) { ArrayList() }.add(ms)
        }
        return linkedMapOf(
            "tipo" to "medido",
            "resumen_por_tipo" to byKind.mapValues { DiagMath.summary(it.value.toFloatArray()) },
            "mediciones" to mine.map { Json.Raw(it) },
            "nota" to "Se mide hasta el primer cuadro dibujado, no hasta que todo esté listo. 'frio' parte del nacimiento del proceso; " +
                "'tibio' y 'caliente' parten de que la pantalla se crea o se muestra: no son comparables con 'frio'. " +
                "'tibio_proceso_previo' = el proceso ya vivía (p. ej. por la música) más de 5 s antes de abrir la pantalla. " +
                "'recreada_por_cambio_de_configuracion' y 'regreso_desde_otra_pantalla_de_la_app' se anotan pero no cuentan como arranques. " +
                "Un arranque solo se registra si el diagnóstico ya estaba activo cuando se abrió la pantalla; los arranques sobreviven " +
                "a que el proceso muera (se guardan en archivo), por eso cuentan todos los del bloque.",
        )
    }

    // ---------- Intervalos con nombre (biblioteca, búsqueda, preparación de presets…) ----------
    private class Span {
        var count = 0L
        var total = 0.0
        var last = 0f
        var max = 0f
        val ring = DiagMath.FloatRing(512)
    }

    private val spans = LinkedHashMap<String, Span>()

    fun span(name: String, ms: Float) {
        if (!on) return
        synchronized(lock) {
            val s = spans.getOrPut(name) { Span() }
            s.count++; s.total += ms; s.last = ms
            if (ms > s.max) s.max = ms
            s.ring.add(ms)
        }
    }

    @Volatile private var librarySongs = -1

    fun libraryLoaded(songs: Int, ms: Float) { librarySongs = songs; span("biblioteca.carga_mediastore", ms) }

    fun libraryRefresh(hasQuery: Boolean, rows: Int, ms: Float) {
        span(if (hasQuery) "biblioteca.refrescar_con_busqueda" else "biblioteca.refrescar_sin_busqueda", ms)
    }

    // ---------- Cuadros (hilo de OpenGL) ----------
    private val frameRing = DiagMath.FloatRing(4096)
    private val cpuRing = DiagMath.FloatRing(4096)
    private val glFrameRing = DiagMath.FloatRing(256)
    private val fpsRing = DiagMath.FloatRing(1024)
    private val frameHist = DiagMath.Histogram(floatArrayOf(8f, 12f, 16.7f, 20f, 25f, 33.4f, 50f, 100f))

    private class Counter {
        var n = 0L
        var totalMs = 0.0
        var maxMs = 0f
        fun add(ms: Float) { n++; totalMs += ms; if (ms > maxMs) maxMs = ms }
        fun toMap(): Map<String, Any?> = linkedMapOf("veces" to n, "total_ms" to DiagMath.r2(totalMs.toFloat()), "max_ms" to DiagMath.r2(maxMs))
    }

    // Causa de pausa marcada entre dos cuadros (la ponen VisualizerView y Diagnostics; gana la primera).
    @Volatile private var pauseReason: String? = null
    @Volatile private var presetInInterval = false
    @Volatile private var fpsWindowDirty = false
    private var lastFrameNs = 0L // solo el hilo de OpenGL (y reinicios en reposo)
    private var idleFrames = 0L
    private val pauseCounts = LinkedHashMap<String, Counter>()
    private val longByPreset = Counter()
    private val blocking = Counter()
    private val blockingLast = ArrayDeque<Map<String, Any?>>()
    private val fpsTargets = TreeMap<Int, Long>()
    private var curTarget = 0
    private var curTargetFrames = 0L

    private fun resetFrameClock() { lastFrameNs = 0L; pauseReason = null; presetInInterval = false; fpsWindowDirty = false }

    /** Marca que el intervalo en curso incluye una pausa que provocó la app o el usuario (no cuenta como bloqueo). */
    fun markPause(reason: String) { if (on && pauseReason == null) pauseReason = reason }

    /**
     * Llamado por cada cuadro dibujado. Calcula el intervalo con el cuadro anterior y lo clasifica
     * (DiagMath.classifyInterval): solo los cuadros con música sonando y sin pausa marcada entran a los percentiles.
     * `cpuMs` es el tiempo de pared de la llamada a projectM en el hilo de OpenGL (no es tiempo de procesador ni de GPU).
     */
    fun frame(nowNs: Long, cpuMs: Float, expectedMs: Float, playing: Boolean) {
        val last = lastFrameNs
        lastFrameNs = nowNs
        val reason = pauseReason
        if (reason != null) pauseReason = null
        val preset = presetInInterval
        presetInInterval = false
        if (last == 0L) return
        val intervalMs = (nowNs - last) / 1e6f
        if (intervalMs <= 0f) return
        when (DiagMath.classifyInterval(intervalMs, expectedMs, playing, reason, preset)) {
            DiagMath.Intervalo.PAUSA_VOLUNTARIA -> {
                fpsWindowDirty = true
                synchronized(lock) { pauseCounts.getOrPut(reason ?: "desconocida") { Counter() }.add(intervalMs) }
            }
            DiagMath.Intervalo.INACTIVO -> { fpsWindowDirty = true; idleFrames++ }
            DiagMath.Intervalo.NORMAL -> record(intervalMs, cpuMs, expectedMs)
            DiagMath.Intervalo.LARGO_POR_PRESET -> {
                record(intervalMs, cpuMs, expectedMs)
                synchronized(lock) { longByPreset.add(intervalMs) }
            }
            DiagMath.Intervalo.BLOQUEO -> {
                record(intervalMs, cpuMs, expectedMs)
                synchronized(lock) {
                    blocking.add(intervalMs)
                    blockingLast.addLast(linkedMapOf("t_bloque_s" to (SystemClock.elapsedRealtime() - blockStartElapsed) / 1000, "intervalo_ms" to DiagMath.r2(intervalMs)))
                    while (blockingLast.size > 20) blockingLast.removeFirst()
                }
            }
        }
    }

    private fun record(intervalMs: Float, cpuMs: Float, expectedMs: Float) {
        frameRing.add(intervalMs); cpuRing.add(cpuMs); frameHist.add(intervalMs)
        val t = Math.round(1000f / expectedMs)
        if (t != curTarget) {
            if (curTarget != 0) synchronized(lock) { fpsTargets[curTarget] = (fpsTargets[curTarget] ?: 0L) + curTargetFrames }
            curTarget = t; curTargetFrames = 0L
        }
        curTargetFrames++
    }

    /** Duración del cuadro completo con glFinish (cada 2 s, ya existente en VisualizerView). */
    fun glFrame(ms: Float) { if (on) glFrameRing.add(ms) }

    /** Cuadros por segundo reales de la última ventana de 1 s; se descarta si esa ventana tuvo pausa o el visual estaba inactivo. */
    fun fps(v: Float, playing: Boolean) {
        if (!on || v <= 0f) return
        if (fpsWindowDirty) { fpsWindowDirty = false; return }
        if (playing) fpsRing.add(v)
    }

    // ---------- Presets ----------
    private class Slow(val name: String, val readMs: Float, val loadMs: Float)
    private val slowest = ArrayList<Slow>()

    /** preparación = leer el texto del preset; carga = projectM lo analiza y compila (ambos en el hilo GL). */
    fun presetLoad(name: String, readMs: Float, loadMs: Float) {
        if (!on) return
        presetInInterval = true
        span("preset.preparacion_lectura", readMs)
        span("preset.carga_projectm", loadMs)
        span("preset.total_hilo_gl", readMs + loadMs)
        synchronized(lock) {
            slowest += Slow(name, readMs, loadMs)
            slowest.sortByDescending { it.readMs + it.loadMs }
            while (slowest.size > 8) slowest.removeAt(slowest.size - 1)
        }
    }

    // ---------- Eventos raros (siempre activos, con tope) ----------
    fun event(type: String, detail: String) {
        val c = app ?: return
        val line = Json.toJson(linkedMapOf(
            "epoch_ms" to System.currentTimeMillis(), "tipo" to type, "detalle" to detail,
            "t_sesion_s" to (SystemClock.elapsedRealtime() - sessionStartElapsed) / 1000,
        ), pretty = false)
        appendJsonl(c, "eventos.jsonl", line, 200_000, 200)
    }

    // ---------- Muestreo periódico: memoria, térmico, batería (hilo propio, cada 15 s) ----------
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    @Volatile private var sampling = false
    private val samples = ArrayDeque<Map<String, Any?>>()

    private val sampleTask = object : Runnable {
        override fun run() {
            if (!on || !sampling) return
            runCatching { addSample() }
            handler?.postDelayed(this, 15_000L)
        }
    }

    fun startSampler() {
        if (!on || sampling || app == null) return
        sampling = true
        if (thread == null) {
            thread = HandlerThread("kosmofonic-diag", Process.THREAD_PRIORITY_BACKGROUND).also { it.start() }
            handler = Handler(thread!!.looper)
        }
        handler?.post(sampleTask)
    }

    fun stopSampler() {
        sampling = false
        handler?.removeCallbacks(sampleTask)
    }

    private fun okInt(v: Int?): Int? = if (v == null || v == Int.MIN_VALUE) null else v

    private fun addSample() {
        val c = app ?: return
        val bm = c.getSystemService(BatteryManager::class.java)
        val pm = c.getSystemService(PowerManager::class.java)
        val st = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val m = LinkedHashMap<String, Any?>()
        m["t_bloque_s"] = (SystemClock.elapsedRealtime() - blockStartElapsed) / 1000
        m["bateria_pct"] = okInt(bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY))
        m["corriente_ua"] = okInt(bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW))
        m["carga_restante_uah"] = okInt(bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER))
        m["temp_bateria_c"] = st?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)?.let { if (it == Int.MIN_VALUE) null else it / 10.0 }
        m["voltaje_mv"] = st?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)?.takeIf { it > 0 }
        m["enchufado"] = (st?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        m["estado_termico"] = if (Build.VERSION.SDK_INT >= 29) pm?.currentThermalStatus else null
        m["margen_termico_10s"] = if (Build.VERSION.SDK_INT >= 30) pm?.getThermalHeadroom(10)?.takeIf { !it.isNaN() } else null
        m["ahorro_energia"] = pm?.isPowerSaveMode
        val rt = Runtime.getRuntime()
        m["java_usado_mb"] = (rt.totalMemory() - rt.freeMemory()) / 1_048_576
        val mi = Debug.MemoryInfo(); Debug.getMemoryInfo(mi)
        m["pss_total_kb"] = mi.totalPss
        m["nativo_asignado_kb"] = Debug.getNativeHeapAllocatedSize() / 1024
        synchronized(lock) {
            samples.addLast(m)
            while (samples.size > 240) samples.removeFirst()
        }
    }

    // ---------- Reinicio de los datos del bloque ----------
    private fun resetData() {
        synchronized(lock) {
            spans.clear(); slowest.clear(); samples.clear(); pauseCounts.clear(); blockingLast.clear(); fpsTargets.clear()
            longByPreset.n = 0; longByPreset.totalMs = 0.0; longByPreset.maxMs = 0f
            blocking.n = 0; blocking.totalMs = 0.0; blocking.maxMs = 0f
        }
        frameRing.clear(); cpuRing.clear(); glFrameRing.clear(); fpsRing.clear(); frameHist.clear()
        idleFrames = 0L; curTarget = 0; curTargetFrames = 0L
        resetFrameClock()
    }

    // ---------- Exportación ----------
    private fun spanJson(): Map<String, Any?> = synchronized(lock) {
        val out = LinkedHashMap<String, Any?>()
        for ((k, s) in spans) {
            val sm = DiagMath.summary(s.ring.snapshot())
            out[k] = linkedMapOf(
                "veces" to s.count, "ultimo_ms" to DiagMath.r2(s.last), "max_ms" to DiagMath.r2(s.max),
                "media_ms" to DiagMath.r2((s.total / s.count).toFloat()),
                "ultimas_512" to sm,
            )
        }
        out
    }

    private fun memory(): Map<String, Any?> {
        val mi = Debug.MemoryInfo(); Debug.getMemoryInfo(mi)
        val st: Map<String, String> = mi.memoryStats   // minSdk 26: siempre disponible (API 23+)
        fun kb(k: String) = st[k]?.toLongOrNull()
        val rt = Runtime.getRuntime()
        return linkedMapOf(
            "tipo" to "medido", "unidad" to "KB",
            "java_heap_kb" to kb("summary.java-heap"),
            "nativo_kb" to kb("summary.native-heap"),
            "grafico_kb" to kb("summary.graphics"),
            "pila_kb" to kb("summary.stack"),
            "codigo_kb" to kb("summary.code"),
            "otros_kb" to kb("summary.private-other"),
            "pss_total_kb" to mi.totalPss,
            "grafico_disponible" to (kb("summary.graphics") != null),
            "java_usado_mb" to (rt.totalMemory() - rt.freeMemory()) / 1_048_576,
            "java_limite_mb" to rt.maxMemory() / 1_048_576,
            "nativo_asignado_kb" to Debug.getNativeHeapAllocatedSize() / 1024,
        )
    }

    private fun median(v: List<Double>): Double? = if (v.isEmpty()) null else v.sorted().let { it[it.size / 2] }

    private fun energySummary(list: List<Map<String, Any?>>): Map<String, Any?> {
        if (list.size < 2) return mapOf("tipo" to "estimado", "nota" to "se necesitan al menos 2 muestras (30 s con la pantalla abierta)")
        fun nums(k: String) = list.mapNotNull { (it[k] as? Number)?.toDouble() }
        val cur = nums("corriente_ua"); val v = nums("voltaje_mv")
        val pct = nums("bateria_pct"); val chg = nums("carga_restante_uah")
        val seconds = ((list.last()["t_bloque_s"] as Number).toLong() - (list.first()["t_bloque_s"] as Number).toLong())
        // Algunos fabricantes entregan mA en lugar de µA: si la mediana es menor a 20,000 se supone mA (heurística).
        val med = median(cur.map { Math.abs(it) })
        val toUa = if (med != null && med < 20_000.0) 1000.0 else 1.0
        val meanI = if (cur.isEmpty()) null else cur.sum() / cur.size * toUa
        val meanV = if (v.isEmpty()) null else v.sum() / v.size
        val plugged = list.any { it["enchufado"] == true }
        val hours = seconds / 3600.0
        val byCounter = if (!plugged && chg.size >= 2 && hours > 0) (chg.first() - chg.last()) / 1000.0 / hours else null
        return linkedMapOf(
            "tipo" to "estimado",
            "duracion_s" to seconds,
            "valido_para_comparar" to (!plugged && seconds >= 600),
            "alguna_muestra_enchufado" to plugged,
            "bateria_inicio_pct" to pct.firstOrNull(), "bateria_fin_pct" to pct.lastOrNull(),
            "carga_inicio_uah" to chg.firstOrNull(), "carga_fin_uah" to chg.lastOrNull(),
            "unidad_corriente_supuesta" to (if (toUa == 1.0) "uA" else "mA (convertida a uA)"),
            "corriente_media_ua" to meanI,
            "potencia_media_mw" to (if (meanI != null && meanV != null) Math.abs(meanI) * meanV / 1_000_000.0 else null),
            "consumo_medio_ma_por_contador_de_carga" to byCounter,
            "nota" to "Es el consumo de TODO el celular (pantalla, red, otras apps), no solo de Kosmofonic. La corriente es una lectura " +
                "instantánea cada 15 s, no una integral, y su signo y unidad dependen del fabricante. El porcentaje de batería avanza de 1 en 1. " +
                "Solo sirve comparar dos bloques de al menos 10 min, sin cargador, con el mismo brillo y conexión.",
        )
    }

    private fun exitsJson(c: Context): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        out["tipo"] = "sistema"
        out["reportes_pendientes_de_cierre"] = runCatching { CrashLog.pending(c).map { it.name } }.getOrDefault(emptyList())
        if (Build.VERSION.SDK_INT < 30) { out["historial_android"] = "necesita Android 11"; return out }
        val am = c.getSystemService(ActivityManager::class.java)
        val list = runCatching { am?.getHistoricalProcessExitReasons(c.packageName, 0, 16) }.getOrNull().orEmpty()
        out["historial_android"] = list.map { e ->
            linkedMapOf(
                "epoch_ms" to e.timestamp, "motivo" to reasonName(e.reason), "estado" to e.status,
                "importancia" to e.importance, "descripcion" to e.description,
            )
        }
        return out
    }

    private fun reasonName(r: Int) = when (r) {
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
        ApplicationExitInfo.REASON_CRASH -> "CRASH"
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INITIALIZATION_FAILURE"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED"
        ApplicationExitInfo.REASON_USER_STOPPED -> "USER_STOPPED"
        ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERMISSION_CHANGE"
        ApplicationExitInfo.REASON_OTHER -> "OTHER"
        else -> "CODE_$r"
    }

    private fun dirSize(f: File): Long = if (f.isFile) f.length() else f.listFiles()?.sumOf { dirSize(it) } ?: 0L

    private fun apkJson(c: Context): Map<String, Any?> {
        val apk = File(c.applicationInfo.sourceDir)
        val cats = java.util.TreeMap<String, LongArray>() // archivos, comprimido, original
        runCatching {
            ZipFile(apk).use { z ->
                val en = z.entries()
                while (en.hasMoreElements()) {
                    val e = en.nextElement()
                    if (e.isDirectory) continue
                    val a = cats.getOrPut(DiagMath.apkCategory(e.name)) { LongArray(3) }
                    a[0]++; a[1] += maxOf(e.compressedSize, 0L); a[2] += maxOf(e.size, 0L)
                }
            }
        }
        return linkedMapOf(
            "tipo" to "medido",
            "apk_instalado_bytes" to apk.length(),
            "categorias" to cats.mapValues { (_, a) -> linkedMapOf("archivos" to a[0], "comprimido_bytes" to a[1], "original_bytes" to a[2]) },
            "datos_internos_bytes" to dirSize(c.filesDir),
            "cache_bytes" to dirSize(c.cacheDir),
        )
    }

    @Suppress("DEPRECATION")
    private fun versionCodeOf(p: android.content.pm.PackageInfo?): Long? =
        if (p == null) null else if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else p.versionCode.toLong()

    private val LIMITACIONES = listOf(
        "Tiempos: 'intervalo_entre_cuadros_ms' es el tiempo entre dos llamadas de dibujo en el hilo de OpenGL; no es cuándo el usuario ve el cuadro (eso depende del sistema gráfico).",
        "Tiempos: 'tiempo_llamada_projectm_ms' es tiempo de reloj de pared de la llamada a projectM en ese hilo. No es tiempo de procesador ni de GPU: la GPU trabaja en paralelo y no se mide directamente.",
        "Tiempos: 'cuadro_completo_con_glfinish_ms' espera a que la GPU termine (cada 120 cuadros); esa espera altera ligeramente el cuadro medido.",
        "Cuadros: 'fps_por_segundo' cuenta cuadros dibujados, no mostrados. Los intervalos con pausa marcada, con la música en pausa o la vista detenida no entran a los percentiles.",
        "Bloqueo: un intervalo es 'bloqueo' si pasa de 100 ms y de 3 veces lo esperado, sin pausa marcada ni carga de preset. Es una convención nuestra, no una medida del sistema.",
        "Energía: ver la nota de 'termico_y_energia'. Valores de fabricante sin verificar; cifras de bloques cortos o con cargador no son comparables.",
        "Térmico: estado y margen los entrega Android (sistema); el margen es un pronóstico, no una medida.",
        "Memoria: PSS y desglose los calcula Android; 'grafico' puede faltar según el celular. Se lee cada 15 s y leerla cuesta algunos milisegundos.",
        "Costo de medir: el diagnóstico activo añade un muestreo cada 15 s y anotaciones por cuadro; su efecto sobre el rendimiento no se ha medido todavía (verificación pendiente).",
        "Alcance: cuadros, intervalos y muestras de un bloque corresponden al proceso actual; si la app murió a mitad del bloque se perdieron. Los arranques sí sobreviven.",
    )

    /**
     * Construye el JSON del bloque actual. Bloquea (lee el APK y recorre carpetas): llamar fuera del hilo de pantalla.
     * `ligero` omite las secciones estáticas (APK, cierres) y se usa al archivar un bloque.
     */
    fun exportJson(c: Context, ligero: Boolean = false, cerradoPor: String? = null): String {
        val prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val pkg = runCatching { c.packageManager.getPackageInfo(c.packageName, 0) }.getOrNull()
        val sampleList = synchronized(lock) { samples.toList() }
        val frames = frameRing.snapshot()
        val glf = glFrameRing.snapshot()
        val mean = if (frames.isEmpty()) 0f else frames.average().toFloat()
        val targets = synchronized(lock) {
            val m = TreeMap<Int, Long>(fpsTargets)
            if (curTarget != 0) m[curTarget] = (m[curTarget] ?: 0L) + curTargetFrames
            m.mapKeys { it.key.toString() }
        }
        val events = jsonlLines(c, "eventos.jsonl", 200).filter { (longField(it, "epoch_ms") ?: 0L) >= blockId }.map { Json.Raw(it) }
        val root = linkedMapOf<String, Any?>(
            "esquema" to SCHEMA,
            "leyenda" to linkedMapOf(
                "medido" to "leído directamente con un cronómetro o una API del sistema",
                "estimado" to "calculado a partir de lecturas, con supuestos (ver la nota de cada sección)",
                "sistema" to "cifra que entrega Android y no podemos verificar",
            ),
            "bloque" to linkedMapOf(
                "id" to blockId, "etiqueta" to blockLabel, "calidad" to blockQuality,
                "abierto_por" to blockOpenedBy, "cerrado_por" to cerradoPor,
                "inicio_epoch_ms" to blockId,
                "segundos_en_este_proceso" to (SystemClock.elapsedRealtime() - blockStartElapsed) / 1000,
                "procesos_que_lo_han_vivido" to blockProcesses,
                "objetivos_fps_observados" to targets,
                "mezcla_objetivos_fps" to (targets.size > 1),
            ),
            "aplicacion" to linkedMapOf(
                "version" to pkg?.versionName, "id" to c.packageName,
                "version_code" to versionCodeOf(pkg),
            ),
            "dispositivo" to linkedMapOf(
                "fabricante" to Build.MANUFACTURER, "modelo" to Build.MODEL, "android" to Build.VERSION.RELEASE,
                "api" to Build.VERSION.SDK_INT, "abis" to Build.SUPPORTED_ABIS.toList(),
                "nucleos" to Runtime.getRuntime().availableProcessors(),
            ),
            "sesion" to linkedMapOf(
                "diagnostico_activo" to on, "inicio_proceso_epoch_ms" to sessionStartWall,
                "duracion_proceso_s" to (SystemClock.elapsedRealtime() - sessionStartElapsed) / 1000,
                "exportado_epoch_ms" to System.currentTimeMillis(),
            ),
            "ajustes_relevantes" to listOf("quality", "collection", "shuffle", "autoSaver", "showViz", "rgMode", "keepScreen")
                .filter { prefs.contains(it) }.associateWith { prefs.all[it] },
            "arranque" to startsJson(c),
            "intervalos" to linkedMapOf("tipo" to "medido", "datos" to spanJson(), "canciones_en_biblioteca" to librarySongs),
            "fotogramas" to linkedMapOf(
                "tipo" to "medido",
                "intervalo_entre_cuadros_ms" to DiagMath.summary(frames),
                "fps_medio_derivado" to (if (mean > 0f) DiagMath.r2(1000f / mean) else null),
                "tiempo_llamada_projectm_ms" to DiagMath.summary(cpuRing.snapshot()),
                "cuadro_completo_con_glfinish_ms" to DiagMath.summary(glf),
                "fps_por_segundo" to DiagMath.summary(fpsRing.snapshot()),
                "histograma_intervalos_ms" to frameHist.toMap(),
                "cuadros_en_estadisticas" to frameRing.total,
                "pausas_voluntarias" to synchronized(lock) {
                    linkedMapOf("total" to pauseCounts.values.sumOf { it.n }, "por_motivo" to pauseCounts.mapValues { it.value.toMap() })
                },
                "cuadros_con_visual_inactivo" to idleFrames,
                "largos_por_carga_de_preset" to synchronized(lock) { longByPreset.toMap() },
                "bloqueos_reales" to synchronized(lock) {
                    linkedMapOf("umbral" to "mayor a 100 ms y a 3 veces el intervalo esperado, sin pausa ni preset", "resumen" to blocking.toMap(), "ultimos" to blockingLast.toList())
                },
                "nota" to "Los percentiles usan los últimos 4096 cuadros con música sonando y sin pausa marcada; el histograma cuenta todo el bloque.",
            ),
            "presets" to linkedMapOf(
                "tipo" to "medido",
                "mas_lentos" to synchronized(lock) {
                    slowest.map { linkedMapOf("nombre" to it.name, "lectura_ms" to DiagMath.r2(it.readMs), "carga_ms" to DiagMath.r2(it.loadMs)) }
                },
            ),
            "memoria" to memory(),
            "termico_y_energia" to linkedMapOf(
                "tipo" to "medido (muestras) / estimado (resumen)",
                "intervalo_muestreo_s" to 15,
                "resumen" to energySummary(sampleList),
                "muestras" to sampleList,
                "nota" to "estado_termico: 0 = ninguno … 6 = apagado de emergencia (cifra del sistema). margen_termico_10s: pronóstico del sistema, 1.0 = límite.",
            ),
            "eventos_watchdog" to linkedMapOf("tipo" to "medido", "eventos" to events, "nota" to "Solo los ocurridos desde que empezó el bloque."),
            "limitaciones" to LIMITACIONES,
        )
        if (!ligero) {
            root["cierres"] = exitsJson(c)
            root["apk"] = apkJson(c)
        }
        return Json.toJson(root)
    }
}
