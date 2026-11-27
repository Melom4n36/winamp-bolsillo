package mx.isma.winampbolsillo

import android.app.Application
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
        CrashLog.install(this)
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
                File(dir(app), "cierre_$stamp.txt").writeText(header(app) + "Hilo: ${t.name}\n\n$sw\n\n--- Registro ---\n" + recentLog())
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
            .putExtra(Intent.EXTRA_TEXT, text.takeLast(90_000))
        c.startActivity(Intent.createChooser(i, "Compartir reporte").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Reporte del momento (sin cierre): útil cuando algo se ve raro pero la app no se cerró. */
    fun snapshot(c: Context): String = header(c) + "\n--- Registro reciente ---\n" + recentLog(400)
}
