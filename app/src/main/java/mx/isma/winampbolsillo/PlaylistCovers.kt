package mx.isma.winampbolsillo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.util.Size
import android.view.View
import android.widget.ImageView
import androidx.core.net.toUri
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Miniaturas de portada para las playlists, SIEMPRE en segundo plano y con memoria acotada.
 *  - Solo lee: la imagen incrustada en la propia canción (o la miniatura que Android ya tiene de ella). No usa internet
 *    y no escribe ni modifica ningún archivo de música.
 *  - Caché en memoria por bytes (1/16 de la memoria de la app, entre 2 y 8 MB, ver [CoverMath.presupuestoBytes]); las imágenes
 *    se decodifican ya reducidas (muestreo) a ~el tamaño en que se dibujan.
 *  - Dos hilos de trabajo; una petición cuya fila ya no se muestra se descarta antes de abrir el archivo.
 *  - Las canciones sin portada se recuerdan (lista acotada) para no volver a abrir su archivo en cada fila.
 */
object PlaylistCovers {
    private class Pedido(val vigente: () -> Boolean, val listo: (Bitmap?) -> Unit)

    private val cache = object : LruCache<String, Bitmap>(CoverMath.presupuestoBytes(Runtime.getRuntime().maxMemory())) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount.coerceAtLeast(1)
    }
    private val sinPortada: MutableMap<String, Boolean> = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, Boolean>(256, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Boolean>?) = size > 3000
    })
    private val esperando = ConcurrentHashMap<String, CopyOnWriteArrayList<Pedido>>()
    private val main = Handler(Looper.getMainLooper())
    private val pool = ThreadPoolExecutor(2, 2, 30, TimeUnit.SECONDS, LinkedBlockingQueue()) { r ->
        Thread(r, "portadas").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }
    }.apply { allowCoreThreadTimeOut(true) }

    /** Dibuja ya la alternativa genérica y, si hay portada, la pone cuando esté lista (sin bloquear la pantalla). */
    fun enlazar(iv: ImageView, uri: String?, tamanoPx: Int) {
        iv.tag = uri
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        iv.clipToOutline = true
        iv.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: View, o: Outline) = o.setRoundRect(0, 0, view.width, view.height, view.resources.displayMetrics.density * 6f)
        }
        val hecha = if (uri == null) null else cache.get(uri)
        if (hecha != null) { iv.setImageBitmap(hecha); return }
        iv.setImageDrawable(GenericCover())
        if (uri == null || sinPortada.containsKey(uri)) return
        cargar(iv.context, uri, tamanoPx, { iv.tag == uri }) { b -> if (b != null && iv.tag == uri) iv.setImageBitmap(b) }
    }

    /** Debe llamarse desde el hilo principal. [vigente] se consulta en el hilo de trabajo antes de abrir el archivo. */
    fun cargar(context: Context, uri: String, tamanoPx: Int, vigente: () -> Boolean, listo: (Bitmap?) -> Unit) {
        cache.get(uri)?.let { listo(it); return }
        if (sinPortada.containsKey(uri)) { listo(null); return }
        val lista = esperando.getOrPut(uri) { CopyOnWriteArrayList() }
        val primero = lista.isEmpty()
        lista.add(Pedido(vigente, listo))
        if (!primero) return                      // ya hay un trabajo para esta canción: se avisa a todos al terminar
        val app = context.applicationContext
        pool.execute {
            val alguienLoQuiere = esperando[uri]?.any { runCatching(it.vigente).getOrDefault(false) } ?: false
            if (!alguienLoQuiere) { esperando.remove(uri); return@execute }      // la fila ya no se ve: no se abre el archivo
            val b = decodificar(app, uri, tamanoPx)
            if (b != null) cache.put(uri, b) else sinPortada[uri] = true
            val quienes = esperando.remove(uri).orEmpty()
            main.post { quienes.forEach { it.listo(b) } }
        }
    }

    private fun decodificar(app: Context, uri: String, px: Int): Bitmap? = try {
        val u = uri.toUri()
        var r: Bitmap? = null
        if (Build.VERSION.SDK_INT >= 29 && u.authority == "media")
            r = runCatching { app.contentResolver.loadThumbnail(u, Size(px, px), null) }.getOrNull()
        if (r == null) {
            val mmr = MediaMetadataRetriever()
            try {
                mmr.setDataSource(app, u)
                val bytes = mmr.embeddedPicture
                if (bytes != null) {
                    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                    val o2 = BitmapFactory.Options().apply { inSampleSize = CoverMath.muestreo(o.outWidth, o.outHeight, px); inPreferredConfig = Bitmap.Config.RGB_565 }
                    r = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o2)
                }
            } finally { runCatching { mmr.release() } }
        }
        r
    } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }

    /** Libera memoria (por ejemplo cuando el sistema la pide). */
    fun vaciar() { cache.evictAll() }
}

/** Alternativa cuando una canción no tiene imagen: cuadro suave con una nota. Se dibuja sin cargar nada. */
class GenericCover : Drawable() {
    private val fondo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(228, 224, 214) }
    private val nota = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(150, 148, 140); textAlign = Paint.Align.CENTER }

    override fun draw(canvas: Canvas) {
        val b = bounds
        canvas.drawRoundRect(RectF(b), b.width() * 0.14f, b.width() * 0.14f, fondo)
        nota.textSize = b.height() * 0.58f
        canvas.drawText("♪", b.exactCenterX(), b.exactCenterY() - (nota.ascent() + nota.descent()) / 2f, nota)
    }
    override fun setAlpha(alpha: Int) { fondo.alpha = alpha; nota.alpha = alpha }
    override fun setColorFilter(cf: ColorFilter?) { fondo.colorFilter = cf; nota.colorFilter = cf }
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
