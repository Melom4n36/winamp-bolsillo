package mx.isma.winampbolsillo

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuffXfermode
import android.graphics.PorterDuff
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import kotlin.math.roundToInt

/**
 * Ventana del ecualizador de Winamp 2 (EQMAIN.BMP, 275×116): ON, PRESETS,
 * preamp, 10 bandas y la gráfica de la curva. Coordenadas del original (vía Webamp).
 */
class EqWindowView(context: Context) : View(context) {

    interface Listener {
        fun onEqChanged()
        fun onPresets(anchor: View)
        fun onClose()
    }

    var listener: Listener? = null
    var skin: Skin? = null
        set(v) { field = v; invalidate() }

    private var k = 1
    private var off = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
    private var oc = Canvas(off)
    private val pixel = Paint().apply { isFilterBitmap = false; isAntiAlias = false }
    private val smooth = Paint().apply { isFilterBitmap = true; isAntiAlias = false }

    private fun ensureCanvas(scale: Int) {
        if (scale == k && off.width == W * scale) return
        k = scale
        off = Bitmap.createBitmap(W * k, H * k, Bitmap.Config.ARGB_8888)
        oc = Canvas(off)
    }
    private val line = Paint()
    private val ayudas = DibujoAyudas()
    private var ayuda: AyudaControles.Ayuda? = null
    private val src = Rect()
    private val dst = Rect()
    private val full = Rect()
    private var pressed: String? = null
    private var fuera = false // el dedo salió del botón: se ve sin pulsar y al soltar no actúa
    private var dragBand = -2 // -1 = preamp, 0..9 = bandas

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, (w * H.toFloat() / W).roundToInt())
    }

    private fun blit(b: Skin.Src?, sx: Int, sy: Int, w: Int, h: Int, dx: Int, dy: Int) {
        if (b == null) return
        val f = b.f
        if ((sx + w) * f > b.bmp.width || (sy + h) * f > b.bmp.height) return
        src.set(sx * f, sy * f, (sx + w) * f, (sy + h) * f); dst.set(dx * k, dy * k, (dx + w) * k, (dy + h) * k)
        oc.drawBitmap(b.bmp, src, dst, pixel)
    }

    /** dB (-12..12) → valor de Winamp (0..100, 100 = arriba). */
    private fun dbToValue(db: Float) = ((db / EqSettings.MAX_DB) * 50f + 50f).coerceIn(0f, 100f)

    private fun drawSlider(eq: Skin.Src?, value: Float, x: Int, selected: Boolean) {
        val n = (value / 100f * 27).roundToInt().coerceIn(0, 27)
        val a = ayuda
        if (a?.carrilLimpio == true) {
            // Cuadro 27, filas 20..62: las únicas sin chip pintado. Se repiten para cubrir los 63 px.
            blit(eq, 208, 249, 14, 20, x, 38)
            blit(eq, 208, 249, 14, 43, x, 58)
            ayudas.neutro(oc, k, a, x)
        } else blit(eq, 13 + (n % 14) * 15, 164 + (n / 14) * 65, 14, 63, x, 38)
        if (a != null) {
            if (a.calma) ayudas.velo(oc, k, a, x)
            if (a.teclas) ayudas.atenuarTeclas(oc, k, x)
            if (a.guias) ayudas.guia(oc, k, a, x)
            if (a.topes) ayudas.topes(oc, k, a, x)
        }
        val thumbY = 38 + ((1f - value / 100f) * (62 - 11)).roundToInt()
        blit(eq, 0, if (selected) 176 else 164, 11, 11, x + 1, thumbY)
        if (a != null) {
            if (a.marcas) ayudas.marca(oc, k, a, x, thumbY, selected)
            if (a.aro) ayudas.aro(oc, k, a, x, thumbY, selected)
            if (a.teclas) ayudas.resaltar(oc, k, a, x, thumbY, selected)
            if (a.calma) ayudas.contornoPerilla(oc, k, x, thumbY, selected)
            if (a.carrilLimpio) ayudas.contornoChip(oc, k, a, x, thumbY, selected)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val s = skin ?: return
        ensureCanvas(s.eqScale)
        val visto = if (fuera) null else pressed
        val eq = s.src("eqmain.bmp", k)
        val a = s.ayuda
        ayuda = a
        blit(eq, 0, 0, W, H, 0, 0)
        blit(eq, 0, 134, 275, 14, 0, 0)
        a?.parches?.forEach {
            if (it.aclarar) pixel.xfermode = PorterDuffXfermode(PorterDuff.Mode.LIGHTEN)
            pixel.alpha = it.alfa
            blit(s.src(it.hoja, k), it.sx, it.sy, it.ancho, it.alto, it.dx, it.dy)
            pixel.alpha = 255
            pixel.xfermode = null
        }
        // ON
        val on = EqSettings.enabled
        val onX = if (on) (if (visto == "on") 187 else 69) else (if (visto == "on") 128 else 10)
        blit(eq, onX, 119, 26, 12, 14, 18)
        // AUTO (sin función en el celular, se dibuja apagado)
        blit(eq, 36, 119, 32, 12, 40, 18)
        // PRESETS
        blit(eq, 224, if (visto == "presets") 176 else 164, 44, 12, 217, 18)
        // Gráfica
        blit(eq, 0, 294, 113, 19, 86, 17)
        val preY = 17 + ((1f - dbToValue(EqSettings.preampDb) / 100f) * 18).roundToInt()
        if (a?.grafica == true) {
            ayudas.panelGrafica(oc, k, a)
            line.color = 0xFFC4C4C4.toInt()
            oc.drawRect((86 * k).toFloat(), ((preY + 0.25f) * k), (199 * k).toFloat(), ((preY + 0.75f) * k), line)
        } else {
            blit(eq, 0, 314, 113, 1, 86, preY)
        }
        drawCurve(eq)
        // Preamp y bandas
        drawSlider(eq, dbToValue(EqSettings.preampDb), 21, dragBand == -1)
        for (i in 0 until 10) drawSlider(eq, dbToValue(EqSettings.gainsDb[i]), 78 + i * 18, dragBand == i)
        if (a != null) {
            if (a.bandas) ayudas.bandas(oc, k, a)
            ayudas.botonOn(oc, k, a, on, visto == "on")
            ayudas.botonPresets(oc, k, a, visto == "presets")
        }

        full.set(0, 0, width, height)
        canvas.drawBitmap(off, null, full, if (k > 1) smooth else pixel)
    }

    private fun drawCurve(eq: Skin.Src?) {
        val colors = IntArray(19)
        for (y in 0 until 19) {
            val propio = ayuda?.takeIf { it.grafica || it.curva }
            if (propio != null) { colors[y] = propio.acento; continue }
            val f = eq?.f ?: 1
            colors[y] = if (eq != null && 115 * f < eq.bmp.width && (294 + y) * f < eq.bmp.height)
                eq.bmp.getPixel(115 * f + f / 2, (294 + y) * f + f / 2) else 0xFF00FF00.toInt()
        }
        var prevY = -1
        for (px in 0 until 113) {
            // Interpolación lineal entre las 10 bandas, repartidas a lo ancho de la gráfica
            val pos = px / 112f * 9f
            val i = pos.toInt().coerceAtMost(8)
            val t = pos - i
            val db = EqSettings.gainsDb[i] * (1 - t) + EqSettings.gainsDb[i + 1] * t
            val y = ((1f - dbToValue(db) / 100f) * 18).roundToInt().coerceIn(0, 18)
            val y0 = if (prevY < 0) y else minOf(y, prevY)
            val y1 = if (prevY < 0) y else maxOf(y, prevY)
            for (yy in y0..y1) {
                line.color = colors[yy]
                oc.drawRect(((86 + px) * k).toFloat(), ((17 + yy) * k).toFloat(), ((87 + px) * k).toFloat(), ((18 + yy) * k).toFloat(), line)
            }
            prevY = y
        }
    }

    private fun sliderAt(sx: Float, sy: Float): Int {
        if (sy < 34 || sy > 104) return -2
        if (sx >= 17 && sx < 39) return -1
        for (i in 0 until 10) { val x = 78 + i * 18; if (sx >= x - 2 && sx < x + 16) return i }
        return -2
    }

    private fun setFromY(band: Int, sy: Float) {
        val v = (1f - ((sy - 38 - 5.5f) / (62 - 11))).coerceIn(0f, 1f) * 100f
        var db = (v - 50f) / 50f * EqSettings.MAX_DB
        if (kotlin.math.abs(db) < 0.8f) db = 0f // imán en 0 dB, como el original
        if (band == -1) EqSettings.preampDb = db else EqSettings.gainsDb[band] = db
        EqSettings.changed()
        listener?.onEqChanged()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val sx = e.x * W / width
        val sy = e.y * H / height
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressed = ZonasTactiles.botonEq(sx, sy)
                dragBand = if (pressed != null) -2 else sliderAt(sx, sy)
                fuera = false
                if (dragBand > -2) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    setFromY(dragBand, sy)
                }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> if (dragBand > -2) {
                setFromY(dragBand, sy); invalidate()
            } else if (pressed != null) {
                val salio = ZonasTactiles.botonEq(sx, sy) != pressed
                if (salio != fuera) { fuera = salio; invalidate() }
            }
            MotionEvent.ACTION_UP -> {
                when (pressed.takeIf { it == ZonasTactiles.botonEq(sx, sy) }) {
                    "on" -> { EqSettings.enabled = !EqSettings.enabled; EqSettings.changed(); listener?.onEqChanged() }
                    "presets" -> listener?.onPresets(this)
                    "close" -> listener?.onClose()
                }
                pressed = null; dragBand = -2
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { pressed = null; dragBand = -2; invalidate() }
        }
        return true
    }

    companion object {
        const val W = 275
        const val H = 116
    }
}
