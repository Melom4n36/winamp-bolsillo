package mx.isma.winampbolsillo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.media.MediaMetadataRetriever
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.core.net.toUri
import java.util.concurrent.Executors

/**
 * La portada de Deck: la imagen de la canción completa y sin deformar, o un dibujo propio (las barras de papel recortado
 * de Kosmofonic) que dice que no hay portada. Nunca muestra el logo como si fuera la portada del disco.
 */
class DeckPortada(context: Context) : View(context) {
    private val pintura = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val letra = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val destino = RectF()

    var imagen: Bitmap? = null
        set(v) { field = v; describir(); invalidate() }

    /** Texto del dibujo propio: «Sin portada», o lo que corresponda (por ejemplo «En directo»). */
    var leyenda = "Sin portada"
        set(v) { if (v != field) { field = v; describir(); invalidate() } }

    init { setBackgroundColor(Bar.FONDO); describir() }

    // Tapa al visualizador: sin esto, un deslizamiento sobre la portada cambiaría de preset sin que se viera.
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: android.view.MotionEvent?): Boolean = true

    private fun describir() { contentDescription = if (imagen != null) "Portada de la canción" else leyenda }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val d = resources.displayMetrics.density
        val w = width.toFloat(); val h = height.toFloat()
        val margen = 12 * d
        if (w <= 2 * margen || h <= 2 * margen) return
        val b = imagen
        if (b != null) {
            val escala = minOf((w - 2 * margen) / b.width, (h - 2 * margen) / b.height)
            val an = b.width * escala; val al = b.height * escala
            destino.set((w - an) / 2, (h - al) / 2, (w + an) / 2, (h + al) / 2)
            canvas.drawBitmap(b, null, destino, pintura)
            return
        }
        val lado = minOf(w, h) - 2 * margen
        val x0 = (w - lado) / 2; val y0 = (h - lado) / 2
        pintura.color = Bar.FONDO_ALTO
        canvas.drawRoundRect(x0, y0, x0 + lado, y0 + lado, 18 * d, 18 * d, pintura)
        val colores = intArrayOf(K.MOSTAZA, K.TERRACOTA, K.TURQUESA, K.CREMA, K.TERRACOTA)
        val alturas = floatArrayOf(0.30f, 0.52f, 0.40f, 0.58f, 0.24f)
        val ancho = lado * 0.09f; val paso = lado * 0.13f
        val inicio = x0 + (lado - (paso * 4 + ancho)) / 2
        val base = y0 + lado * 0.70f
        for (i in alturas.indices) {
            pintura.color = colores[i]
            canvas.drawRoundRect(inicio + paso * i, base - lado * alturas[i], inicio + paso * i + ancho, base, ancho / 3, ancho / 3, pintura)
        }
        letra.color = Color.argb(190, 241, 239, 233)
        letra.textSize = (lado * 0.065f).coerceAtLeast(12 * d)
        canvas.drawText(leyenda, w / 2, y0 + lado * 0.85f, letra)
    }
}

/** Lo que Deck enseña de una canción. Nulo = el archivo no lo dice; no se rellena con suposiciones. */
class FichaCancion(val titulo: String, val artista: String?, val album: String?, val portada: Bitmap?)

/** Lee etiquetas y portada incrustada en segundo plano. Solo lee; quien pide comprueba que la respuesta siga vigente. */
object DeckMetadatos {
    private val hilo = Executors.newSingleThreadExecutor { r -> Thread(r, "deck-datos").apply { isDaemon = true } }
    private val principal = Handler(Looper.getMainLooper())
    private const val LADO_PX = 1080

    fun cargar(context: Context, uri: String, vigente: () -> Boolean, listo: (FichaCancion) -> Unit) {
        val app = context.applicationContext
        hilo.execute {
            val ficha = leer(app, uri)
            principal.post { if (vigente()) listo(ficha) }
        }
    }

    private fun leer(app: Context, uri: String): FichaCancion {
        val r = MediaMetadataRetriever()
        var titulo: String? = null; var artista: String? = null; var album: String? = null; var portada: Bitmap? = null
        try {
            r.setDataSource(app, uri.toUri())
            fun dato(clave: Int) = r.extractMetadata(clave)?.takeIf { it.isNotBlank() }
            titulo = dato(MediaMetadataRetriever.METADATA_KEY_TITLE)
            artista = dato(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            album = dato(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            portada = r.embeddedPicture?.let { decodificar(it) }
        } catch (_: Exception) {
            // Sin permiso, archivo movido o formato que Android no entiende: se queda con el nombre del archivo.
        } catch (_: OutOfMemoryError) {
        } finally { runCatching { r.release() } }
        return FichaCancion(titulo ?: TrackInfo.fileName(app, uri), artista, album, portada)
    }

    private fun decodificar(bytes: ByteArray): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        if (o.outWidth <= 0 || o.outHeight <= 0) return null
        val o2 = BitmapFactory.Options().apply { inSampleSize = CoverMath.muestreo(o.outWidth, o.outHeight, LADO_PX) }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o2)
    }
}
