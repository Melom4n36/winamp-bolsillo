package mx.isma.winampbolsillo

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Arranque de la app: instala el registro de cierres inesperados. */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Diagnostics.init(this)
        CrashLog.install(this)
        // Antes de que nadie lea listas o ajustes: si una restauración se interrumpió, se revierte. Un fallo NO se oculta:
        // queda en [recuperacion] y la pantalla principal lo muestra (y la app rechaza restaurar/respaldar hasta resolverlo).
        recuperacion = Backup.recuperar(this)
    }

    companion object {
        /** Resultado de la comprobación de arranque; la pantalla principal lo muestra una vez. null = nada que mostrar. */
        @Volatile var recuperacion: RestoreEngine.Recuperacion? = null
            get() = field?.takeIf { it.huboInterrupcion }
    }
}

/**
 * Si la app se cierra por un error, guarda un reporte (versión, celular, error y las últimas
 * líneas del registro de la app). Al volver a abrirla se ofrece compartirlo. No se envía nada solo.
 */
object CrashLog {
    private fun dir(c: Context) = File(c.filesDir, "errores").apply { mkdirs() }

    fun install(app: Context) {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                val sw = java.io.StringWriter()
                e.printStackTrace(java.io.PrintWriter(sw))
                val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
                File(dir(app), "cierre_$stamp.txt").writeText(
                    RadioReglas.ocultarSecretos(header(app) + "Hilo: ${t.name}\n\n$sw\n\n--- Registro ---\n" + recentLog()))
            }
            prev?.uncaughtException(t, e)
        }
    }

    fun header(c: Context): String {
        val v = runCatching { c.packageManager.getPackageInfo(c.packageName, 0) }.getOrNull()
        return "Kosmofonic ${v?.versionName ?: "?"} (${c.packageName})\n" +
            "Celular: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
            "Fecha: ${Date()}\n"
    }

    /** Últimas líneas del registro de ESTA app (Android solo deja leer el propio). */
    fun recentLog(lines: Int = 250): String = runCatching {
        val p = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-t", lines.toString(), "--pid", android.os.Process.myPid().toString()))
        p.inputStream.bufferedReader().readText().takeLast(60_000)
    }.getOrDefault("(no disponible)")

    fun pending(c: Context): List<File> =
        dir(c).listFiles { f -> f.name.startsWith("cierre_") }.orEmpty().sortedByDescending { it.name }

    fun clear(c: Context) { dir(c).listFiles()?.forEach { it.delete() } }

    /** Comparte un reporte como texto (WhatsApp, correo, o para pegárselo a Claude). */
    fun share(c: Context, text: String) {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "Reporte de Kosmofonic")
            // Las direcciones de radio que aparezcan en el registro salen sin usuario, contraseña ni parámetros.
            .putExtra(Intent.EXTRA_TEXT, RadioReglas.ocultarSecretos(text).takeLast(90_000))
        c.startActivity(Intent.createChooser(i, "Compartir reporte").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Reporte del momento (sin cierre): útil cuando algo se ve raro pero la app no se cerró. */
    fun snapshot(c: Context): String = header(c) + "\n--- Últimos cierres según Android ---\n" + exitHistory(c) +
        "\n--- Registro reciente ---\n" + recentLog(400)

    // ---------- Cierres que Kotlin no alcanza a ver ----------
    // Si MilkDrop (C++) falla, si la app se congela o si Android la termina, el manejador de arriba
    // no se entera. Desde Android 11 el sistema guarda el motivo de cada cierre y lo podemos leer
    // al abrir la app. Desde Android 12, en los cierres nativos incluye el reporte técnico completo.

    private val SERIOUS = setOf(
        ApplicationExitInfo.REASON_CRASH_NATIVE, ApplicationExitInfo.REASON_ANR,
        ApplicationExitInfo.REASON_SIGNALED, ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
    )

    private val FAULT_SIGNALS = setOf(4, 5, 6, 7, 8, 11) // SIGILL, SIGTRAP, SIGABRT, SIGBUS, SIGFPE, SIGSEGV

    private fun reasonText(r: Int): String = when (r) {
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "cierre en código nativo (MilkDrop / C++)"
        ApplicationExitInfo.REASON_CRASH -> "error en Kotlin"
        ApplicationExitInfo.REASON_ANR -> "la app dejó de responder (ANR)"
        ApplicationExitInfo.REASON_SIGNALED -> "terminada por una señal del sistema"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "Android la cerró por falta de memoria"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Android la cerró por uso excesivo de recursos"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "falló al iniciar"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "detenida por el usuario (forzar detención o reinstalar)"
        ApplicationExitInfo.REASON_USER_STOPPED -> "usuario detenido"
        ApplicationExitInfo.REASON_EXIT_SELF -> "se cerró normalmente"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "falló algo de lo que dependía"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "cambió un permiso"
        ApplicationExitInfo.REASON_OTHER -> "otro motivo del sistema"
        else -> "motivo $r"
    }

    private fun exits(c: Context): List<ApplicationExitInfo> {
        if (Build.VERSION.SDK_INT < 30) return emptyList()
        val am = c.getSystemService(ActivityManager::class.java) ?: return emptyList()
        return runCatching { am.getHistoricalProcessExitReasons(c.packageName, 0, 8) }.getOrDefault(emptyList())
    }

    /** Lista corta de los últimos cierres, para el registro del momento. */
    fun exitHistory(c: Context): String {
        if (Build.VERSION.SDK_INT < 30) return "(necesita Android 11)\n"
        val f = SimpleDateFormat("dd/MM HH:mm:ss", Locale.US)
        return exits(c).joinToString("") { e ->
            "${f.format(Date(e.timestamp))} · ${reasonText(e.reason)} · estado ${e.status}" +
                (e.description?.let { " · $it" } ?: "") + "\n"
        }.ifEmpty { "(sin registros)\n" }
    }

    /**
     * Revisa si hubo cierres graves desde la última vez y guarda un reporte por cada uno
     * (el mismo formato que los cierres de Kotlin, para ofrecerlo al abrir la app).
     */
    fun collectSystemExits(c: Context) {
        if (Build.VERSION.SDK_INT < 30) return
        val prefs = c.getSharedPreferences("winamp", Context.MODE_PRIVATE)
        val seen = prefs.getLong("exitSeen", 0L)
        var newest = seen
        val f = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US)
        for (e in exits(c)) {
            if (e.timestamp <= seen) continue
            newest = maxOf(newest, e.timestamp)
            // La primera vez solo se miran las últimas 24 h, para no revivir cierres viejos
            if (seen == 0L && System.currentTimeMillis() - e.timestamp > 86_400_000L) continue
            if (e.reason !in SERIOUS) continue
            // "Terminada por señal" solo cuenta si es una falla (no SIGKILL/SIGTERM, que usa el sistema al limpiar)
            if (e.reason == ApplicationExitInfo.REASON_SIGNALED && e.status !in FAULT_SIGNALS) continue
            val sb = StringBuilder(header(c))
            sb.append("Cierre registrado por Android: ").append(reasonText(e.reason))
                .append("\nCuándo: ").append(Date(e.timestamp))
                .append("\nEstado/señal: ").append(e.status)
                .append("\nImportancia: ").append(e.importance)
            e.description?.let { sb.append("\nDescripción: ").append(it) }
            val trace = runCatching { e.traceInputStream?.use { it.readBytes() } }.getOrNull()
            when {
                trace == null -> sb.append("\n\n(Android no adjuntó traza para este cierre)")
                e.reason == ApplicationExitInfo.REASON_CRASH_NATIVE ->
                    sb.append("\n\n--- Reporte nativo ---\n").append(Tombstone.summary(trace).take(60_000))
                else -> sb.append("\n\n--- Traza ---\n").append(String(trace, Charsets.UTF_8).take(60_000))
            }
            runCatching { File(dir(c), "cierre_${f.format(Date(e.timestamp))}_sistema.txt").writeText(sb.toString()) }
        }
        if (newest != seen) prefs.edit().putLong("exitSeen", newest).apply()
    }
}
