// SUSTITUTOS de android.graphics sobre Java2D, SOLO para reconstruir las ventanas en escritorio.
// No son el renderizador de Android: el filtrado, el antialias de líneas y la decodificación pueden diferir.
package android.graphics

import java.awt.AlphaComposite
import java.awt.BasicStroke
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.geom.Line2D
import java.awt.geom.Rectangle2D
import java.awt.image.BufferedImage
import java.io.File
import java.io.InputStream
import javax.imageio.ImageIO

class Bitmap(val img: BufferedImage) {
    enum class Config { ARGB_8888 }
    val width get() = img.width
    val height get() = img.height
    fun getPixel(x: Int, y: Int) = img.getRGB(x, y)
    companion object {
        fun createBitmap(w: Int, h: Int, c: Config) = Bitmap(BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB))
    }
}

object BitmapFactory {
    lateinit var cache: File
    class Options {
        var inPreferredConfig: Bitmap.Config? = null
        var inScaled = true
        var inJustDecodeBounds = false
        var outWidth = 0
        var outHeight = 0
    }
    fun decodeByteArray(b: ByteArray, off: Int, len: Int, o: Options?): Bitmap? {
        val sha = java.security.MessageDigest.getInstance("SHA-1").apply { update(b, off, len) }.digest()
        val f = File(cache, sha.joinToString("") { "%02x".format(it.toInt() and 0xff) } + ".png")
        if (!f.exists()) return null
        val src = ImageIO.read(f)
        val out = BufferedImage(src.width, src.height, BufferedImage.TYPE_INT_ARGB)
        out.createGraphics().apply { drawImage(src, 0, 0, null); dispose() }
        o?.outWidth = out.width; o?.outHeight = out.height
        return Bitmap(out)
    }
    fun decodeStream(i: InputStream): Bitmap? = i.readBytes().let { decodeByteArray(it, 0, it.size, null) }
}

class Rect(var left: Int = 0, var top: Int = 0, var right: Int = 0, var bottom: Int = 0) {
    fun set(l: Int, t: Int, r: Int, b: Int) { left = l; top = t; right = r; bottom = b }
}

object Color {
    const val BLACK = 0xFF000000.toInt()
    const val WHITE = 0xFFFFFFFF.toInt()
    const val GREEN = 0xFF00FF00.toInt()
    fun rgb(r: Int, g: Int, b: Int) = argb(255, r, g, b)
    fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b
    fun parseColor(s: String) = 0xFF000000.toInt() or s.removePrefix("#").toInt(16)
}

class PorterDuff { enum class Mode { DST_IN, LIGHTEN } }
class PorterDuffXfermode(val mode: PorterDuff.Mode)

class Paint(flags: Int = 0) {
    enum class Cap { BUTT, ROUND }
    enum class Style { FILL, STROKE }
    var isFilterBitmap = flags and FILTER_BITMAP_FLAG != 0
    var isAntiAlias = false
    var isDither = false
    var color = Color.BLACK
    var alpha: Int
        get() = color ushr 24
        set(v) { color = (color and 0xFFFFFF) or (v shl 24) }
    var strokeWidth = 0f
    var strokeCap = Cap.BUTT
    var style = Style.FILL
    var xfermode: PorterDuffXfermode? = null
    companion object {
        const val FILTER_BITMAP_FLAG = 2
        const val ANTI_ALIAS_FLAG = 1
    }
}

class Canvas(bitmap: Bitmap) {
    private val pila = ArrayList<Bitmap>().apply { add(bitmap) }
    private fun g(p: Paint?) = pila.last().img.createGraphics().apply {
        if (p != null) {
            setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                if (p.isAntiAlias) RenderingHints.VALUE_ANTIALIAS_ON else RenderingHints.VALUE_ANTIALIAS_OFF)
            setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
            setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                if (p.isFilterBitmap) RenderingHints.VALUE_INTERPOLATION_BILINEAR
                else RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
            color = java.awt.Color(p.color, true)
            if (p.xfermode != null) composite = AlphaComposite.DstIn
        }
    }
    fun drawBitmap(b: Bitmap, src: Rect?, dst: Rect, p: Paint?) {
        val s = src ?: Rect(0, 0, b.width, b.height)
        if (p?.xfermode?.mode == PorterDuff.Mode.LIGHTEN) { aclarar(b, s, dst); return }
        g(p).apply {
            if (p != null && p.alpha < 255) composite = java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, p.alpha / 255f)
            drawImage(b.img, dst.left, dst.top, dst.right, dst.bottom, s.left, s.top, s.right, s.bottom, null); dispose()
        }
    }
    /** LIGHTEN: máximo por canal (vecino más próximo; suficiente para el escritorio). */
    private fun aclarar(b: Bitmap, s: Rect, d: Rect) {
        val capa = Bitmap.createBitmap(d.right - d.left, d.bottom - d.top, Bitmap.Config.ARGB_8888)
        capa.img.createGraphics().apply { drawImage(b.img, 0, 0, capa.width, capa.height, s.left, s.top, s.right, s.bottom, null); dispose() }
        val base = pila.last()
        for (y in 0 until capa.height) for (x in 0 until capa.width) {
            val bx = d.left + x; val by = d.top + y
            if (bx !in 0 until base.width || by !in 0 until base.height) continue
            val o = capa.img.getRGB(x, y); val f = base.img.getRGB(bx, by)
            if (o ushr 24 < 128) continue
            var r = 0xFF shl 24
            for (c in intArrayOf(16, 8, 0)) r = r or (maxOf((o shr c) and 0xFF, (f shr c) and 0xFF) shl c)
            base.img.setRGB(bx, by, r)
        }
    }
    fun drawRect(l: Float, t: Float, r: Float, b: Float, p: Paint) {
        g(p).apply {
            val forma = Rectangle2D.Float(l, t, r - l, b - t)
            if (p.style == Paint.Style.STROKE) { stroke = BasicStroke(p.strokeWidth); draw(forma) } else fill(forma)
            dispose()
        }
    }
    fun drawRoundRect(l: Float, t: Float, r: Float, b: Float, rx: Float, ry: Float, p: Paint) {
        g(p).apply {
            val forma = java.awt.geom.RoundRectangle2D.Float(l, t, r - l, b - t, rx * 2, ry * 2)
            if (p.style == Paint.Style.STROKE) { stroke = BasicStroke(p.strokeWidth); draw(forma) } else fill(forma)
            dispose()
        }
    }
    fun drawLine(x0: Float, y0: Float, x1: Float, y1: Float, p: Paint) {
        g(p).apply {
            stroke = BasicStroke(p.strokeWidth, if (p.strokeCap == Paint.Cap.ROUND) BasicStroke.CAP_ROUND else BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND)
            draw(Line2D.Float(x0, y0, x1, y1)); dispose()
        }
    }
    fun drawCircle(x: Float, y: Float, r: Float, p: Paint) {
        g(p).apply {
            val forma = Ellipse2D.Float(x - r, y - r, 2 * r, 2 * r)
            if (p.style == Paint.Style.STROKE) { stroke = BasicStroke(p.strokeWidth); draw(forma) } else fill(forma)
            dispose()
        }
    }
    fun saveLayer(l: Float, t: Float, r: Float, b: Float, p: Paint?): Int {
        val base = pila.last()
        pila.add(Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888))
        return pila.size - 1
    }
    fun restoreToCount(n: Int) {
        while (pila.size > n) {
            val capa = pila.removeAt(pila.size - 1)
            g(null).apply { drawImage(capa.img, 0, 0, null); dispose() }
        }
    }
}
