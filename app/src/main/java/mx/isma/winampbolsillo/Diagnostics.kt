package mx.isma.winampbolsillo

import android.app.Activity
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.view.ViewTreeObserver
import java.io.File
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
 *  - Lo único que se registra siempre, aunque el diagnóstico esté apagado, son los eventos raros
 *    (reinicios del watchdog), en un archivo de texto con tope de tamaño.
 *  - No guarda canciones, rutas ni búsquedas: solo nombres de presets (archivos públicos de MilkDrop).
 */
object Diagnostics {
    const val PREF_ENABLED = "diagEnabled"
    const val SCHEMA = 1

    @Volatile @JvmField var on = false

    private var app: Context? = null
    private val lock = Any()

    // ---------- Sesión ----------
    private var processStartElapsed = 0L
    private var appCreateElapsed = 0L
    private var sessionStartElapsed = 0L
    private var sessionStartWall = 0L

    fun init(context: Context) {
        val c = context.applicationContext
        app = c
        processStartElapsed = if (Build.VERSION.SDK_INT >= 24) Process.getStartElapsedRealtime() else SystemClock.elapsedRealtime()
        appCreateElapsed = SystemClock.elapsedRealtime()
        sessionStartElapsed = appCreateElapsed
        sessionStartWall = System.currentTimeMillis()
        on = c.getSharedPreferences("winamp", Context.MODE_PRIVATE).getBoolean(PREF_ENABLED, false)
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences("winamp", Context.MODE_PRIVATE)
            .edit().putBoolean(PREF_ENABLED, enabled).apply()
        on = enabled
        if (enabled) startSampler() else stopSampler()
    }

    // ---------- Arranque frío, tibio y caliente ----------
    // frio: el proceso nació para abrir la pantalla (se mide desde el nacimiento del proceso).
    // tibio_recreada: el proceso ya existía (p. ej. lo mantenía la música) y la pantalla se creó de nuevo.
    // caliente_reanudada: la pantalla estaba en segundo plano y vuelve (onStart → primer cuadro).
    private var activityEverCreated = false
    private var createPending = false
    private var createT0 = 0L
    private var createKind = ""
    private val starts = ArrayDeque<Map<String, Any?>>()

    fun onActivityCreate() {
        val kind = if (!activityEverCreated) "frio" else "tibio_recreada"
        activityEverCreated = true
        createPending = true
        createT0 = SystemClock.elapsedRealtime()
        createKind = kind
    }

    fun onActivityStart(a: Activity) {
        if (!on) { createPending = false; return }
        startSampler()
        val kind: String
        val t0: Long
        if (createPending) {
            createPending = false
            kind = createKind
            t0 = if (kind == "frio") processStartElapsed else createT0
        } else {
            kind = "caliente_reanudada"
            t0 = SystemClock.elapsedRealtime()
        }
        val ageAtCreate = if (kind == "frio") createT0 - processStartElapsed else -1L
        val decor = a.window.decorView
        decor.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val vto = decor.viewTreeObserver
                if (vto.isAlive) vto.removeOnPreDrawListener(this)
                val ms = SystemClock.elapsedRealtime() - t0
                synchronized(lock) {
                    starts.addLast(linkedMapOf(
                        "tipo" to kind, "hasta_primer_cuadro_ms" to ms,
                        "edad_proceso_al_crear_pantalla_ms" to (if (ageAtCreate >= 0) ageAtCreate else null),
                        "t_sesion_s" to (SystemClock.elapsedRealtime() - sessionStartElapsed) / 1000,
                    ))
                    while (starts.size > 60) starts.removeFirst()
                }
                return true
            }
        })
    }

    fun onActivityStop() { stopSampler() }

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
    @Volatile private var pauses = 0L

    /** Intervalo entre dos cuadros dibujados y lo que tardó projectM en pedir el dibujo (CPU). */
    fun frame(intervalMs: Float, cpuMs: Float) {
        if (intervalMs <= 0f) return
        if (intervalMs > 500f) { pauses++; return } // el visual estuvo detenido (lista abierta, pantalla apagada…)
        frameRing.add(intervalMs); cpuRing.add(cpuMs); frameHist.add(intervalMs)
    }

    /** Duración del cuadro completo con glFinish (cada 2 s, ya existente en VisualizerView). */
    fun glFrame(ms: Float) { if (on) glFrameRing.add(ms) }

    fun fps(v: Float) { if (on && v > 0f) fpsRing.add(v) }

    // ---------- Presets ----------
    private class Slow(val name: String, val readMs: Float, val loadMs: Float)
    private val slowest = ArrayList<Slow>()

    /** preparación = leer el texto del preset; carga = projectM lo analiza y compila (ambos en el hilo GL). */
    fun presetLoad(name: String, readMs: Float, loadMs: Float) {
        if (!on) return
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
        runCatching {
            synchronized(lock) {
                val d = File(c.filesDir, "diagnostico").apply { mkdirs() }
                val f = File(d, "eventos.jsonl")
                if (f.length() > 200_000) {
                    val keep = f.readLines().takeLast(200)
                    f.writeText(keep.joinToString("\n", postfix = "\n"))
                }
                val line = Json.toJson(linkedMapOf(
                    "epoch_ms" to System.currentTimeMillis(), "tipo" to type, "detalle" to detail,
                    "t_sesion_s" to (SystemClock.elapsedRealtime() - sessionStartElapsed) / 1000,
                ), pretty = false)
                f.appendText(line + "\n")
            }
        }
    }

    private fun eventLines(): List<Json.Raw> {
        val c = app ?: return emptyList()
        return runCatching {
            File(File(c.filesDir, "diagnostico"), "eventos.jsonl").readLines().takeLast(200)
                .filter { it.startsWith("{") && it.endsWith("}") }.map { Json.Raw(it) }
        }.getOrDefault(emptyList())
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
        m["t_sesion_s"] = (SystemClock.elapsedRealtime() - sessionStartElapsed) / 1000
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

    // ---------- Reinicio ----------
    fun reset() {
        synchronized(lock) { spans.clear(); slowest.clear(); samples.clear(); starts.clear() }
        frameRing.clear(); cpuRing.clear(); glFrameRing.clear(); fpsRing.clear(); frameHist.clear(); pauses = 0L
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
        val st: Map<String, String> = if (Build.VERSION.SDK_INT >= 23) mi.memoryStats else emptyMap()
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

    private fun energySummary(list: List<Map<String, Any?>>): Map<String, Any?> {
        if (list.size < 2) return mapOf("tipo" to "estimado", "nota" to "se necesitan al menos 2 muestras (30 s con la pantalla abierta)")
        fun nums(k: String) = list.mapNotNull { (it[k] as? Number)?.toDouble() }
        val cur = nums("corriente_ua"); val v = nums("voltaje_mv")
        val pct = nums("bateria_pct"); val chg = nums("carga_restante_uah")
        val seconds = ((list.last()["t_sesion_s"] as Number).toLong() - (list.first()["t_sesion_s"] as Number).toLong())
        val meanI = if (cur.isEmpty()) null else cur.sum() / cur.size
        val meanV = if (v.isEmpty()) null else v.sum() / v.size
        val plugged = list.any { it["enchufado"] == true }
        return linkedMapOf(
            "tipo" to "estimado",
            "duracion_s" to seconds,
            "alguna_muestra_enchufado" to plugged,
            "bateria_inicio_pct" to pct.firstOrNull(), "bateria_fin_pct" to pct.lastOrNull(),
            "carga_inicio_uah" to chg.firstOrNull(), "carga_fin_uah" to chg.lastOrNull(),
            "corriente_media_ua" to meanI,
            "potencia_media_mw" to (if (meanI != null && meanV != null) Math.abs(meanI) * meanV / 1_000_000.0 else null),
            "nota" to "La corriente y su signo dependen del fabricante; la potencia es corriente × voltaje y solo vale sin cargador. " +
                "Compara dos corridas del mismo celular, no con otros celulares.",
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

    /** Construye el JSON completo. Bloquea (lee el APK y recorre carpetas): llamar fuera del hilo de pantalla. */
    fun exportJson(c: Context): String {
        val prefs = c.getSharedPreferences("winamp", Context.MODE_PRIVATE)
        val pkg = runCatching { c.packageManager.getPackageInfo(c.packageName, 0) }.getOrNull()
        val sampleList = synchronized(lock) { samples.toList() }
        val startList = synchronized(lock) { starts.toList() }
        val frames = frameRing.snapshot()
        val glf = glFrameRing.snapshot()
        val mean = if (frames.isEmpty()) 0f else frames.average().toFloat()
        val root = linkedMapOf<String, Any?>(
            "esquema" to SCHEMA,
            "leyenda" to linkedMapOf(
                "medido" to "leído directamente con un cronómetro o una API del sistema",
                "estimado" to "calculado a partir de lecturas, con supuestos (ver la nota de cada sección)",
                "sistema" to "cifra que entrega Android y no podemos verificar",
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
                "diagnostico_activo" to on, "inicio_epoch_ms" to sessionStartWall,
                "duracion_s" to (SystemClock.elapsedRealtime() - sessionStartElapsed) / 1000,
                "exportado_epoch_ms" to System.currentTimeMillis(),
            ),
            "ajustes_relevantes" to listOf("quality", "collection", "shuffle", "autoSaver", "showViz", "rgMode", "keepScreen")
                .filter { prefs.contains(it) }.associateWith { prefs.all[it] },
            "arranque" to linkedMapOf("tipo" to "medido", "mediciones" to startList,
                "nota" to "Se mide hasta el primer cuadro dibujado. 'frio' solo se registra si el diagnóstico ya estaba activo al nacer el proceso."),
            "intervalos" to linkedMapOf("tipo" to "medido", "datos" to spanJson(), "canciones_en_biblioteca" to librarySongs),
            "fotogramas" to linkedMapOf(
                "tipo" to "medido",
                "intervalo_entre_cuadros_ms" to DiagMath.summary(frames),
                "fps_medio_derivado" to (if (mean > 0f) DiagMath.r2(1000f / mean) else null),
                "tiempo_cpu_projectm_ms" to DiagMath.summary(cpuRing.snapshot()),
                "cuadro_completo_con_glfinish_ms" to DiagMath.summary(glf),
                "fps_por_segundo" to DiagMath.summary(fpsRing.snapshot()),
                "histograma_intervalos_ms" to frameHist.toMap(),
                "cuadros_totales" to frameRing.total,
                "pausas_del_visual_mayores_a_500ms" to pauses,
                "nota" to "Los percentiles usan los últimos 4096 cuadros; el histograma cuenta toda la sesión.",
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
            "eventos_watchdog" to linkedMapOf("tipo" to "medido", "eventos" to eventLines()),
            "cierres" to exitsJson(c),
            "apk" to apkJson(c),
        )
        return Json.toJson(root)
    }
}
