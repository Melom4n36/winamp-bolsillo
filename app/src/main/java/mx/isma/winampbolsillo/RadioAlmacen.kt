package mx.isma.winampbolsillo

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

/**
 * Favoritas y recientes en `files/radio/emisoras.json`. Un solo hilo lee, cambia y escribe, así la pantalla de radio y
 * el reproductor no se pisan. Respeta la compuerta de restauración y escribe de forma atómica con copia.
 */
object RadioAlmacen {
    private val hilo = Executors.newSingleThreadExecutor { r -> Thread(r, "radio-guardadas").apply { isDaemon = true } }
    private val principal by lazy { Handler(Looper.getMainLooper()) }

    fun cargar(context: Context, listo: (LibroRadio?) -> Unit) {
        val base = context.applicationContext.filesDir
        hilo.execute { val l = runCatching { LibroRadio.deDisco(base) }.getOrNull(); principal.post { listo(l) } }
    }

    fun cambiar(context: Context, cambio: (LibroRadio) -> LibroRadio?, listo: (LibroRadio.Companion.Cambio) -> Unit = {}) {
        val base = context.applicationContext.filesDir
        hilo.execute { val r = LibroRadio.cambiarEnDisco(base, cambio); principal.post { listo(r) } }
    }
}
