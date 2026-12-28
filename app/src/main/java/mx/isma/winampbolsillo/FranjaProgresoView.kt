package mx.isma.winampbolsillo

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.widget.SeekBar
import androidx.core.graphics.withClip
import androidx.core.graphics.withScale
import java.io.IOException

/**
 * Solo cambia el aspecto del SeekBar existente. Conserva su gesto, teclado, accesibilidad, max y listener.
 * Un atlas por skin: pista inactiva, pista activa, perilla normal y pulsada en transparencias independientes.
 * Si falta el recurso, conserva exactamente el SeekBar nativo teñido por ColorFranja.
 */
internal class FranjaProgresoView(context: Context) : SeekBar(context) {
    private var atlas: Bitmap? = null
    private var recursoActual: String? = null
    private var medioThumb = FranjaProgresoSpec.MEDIO_THUMB.toFloat()
    private val source = Rect()
    private val target = RectF()
    private val art = Paint(Paint.FILTER_BITMAP_FLAG)
    private val focus = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
    }
    private var gestoActivo = false
    private var ignorarHastaDown = false
    private var downTime = 0L
    var cancelandoGesto = false
        private set

    init { layoutDirection = View.LAYOUT_DIRECTION_LTR }

    fun aplicarSkin(nombre: String) {
        val recurso = FranjaProgresoSpec.recurso(nombre)
        if (recurso == recursoActual) return
        recursoActual = recurso
        medioThumb = FranjaProgresoSpec.medioThumb(nombre)
        atlas = recurso?.let { ruta ->
            try {
                val bmp = context.assets.open(ruta).use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inScaled = false })
                }
                if (bmp != null && bmp.width == FranjaProgresoSpec.ANCHO_ATLAS &&
                    bmp.height == FranjaProgresoSpec.ALTO_ATLAS) bmp
                else { Log.w("FranjaProgreso", "Atlas inválido: $ruta"); null }
            } catch (e: IOException) {
                Log.w("FranjaProgreso", "Atlas no disponible: $ruta", e)
                null
            }
        }
        ajustarMargen(width)
        invalidate()
    }

    private fun ajustarMargen(ancho: Int) {
        val m = if (atlas != null && ancho > 0) FranjaProgresoSpec.margenPx(ancho, medioThumb)
                else (12 * resources.displayMetrics.density + 0.5f).toInt()
        if (paddingLeft != m || paddingRight != m) setPadding(m, 0, m, 0)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        ajustarMargen(w)
    }

    override fun onDraw(canvas: Canvas) {
        val bmp = atlas
        if (bmp == null) { super.onDraw(canvas); return }
        if (width <= 0 || height <= 0) return

        val spec = FranjaProgresoSpec
        val sx = width.toFloat() / spec.ANCHO
        val sy = height.toFloat() / spec.ALTO
        val fraccion = if (max > 0) (progress.toFloat() / max).coerceIn(0f, 1f) else 0f
        // Se usa la misma geometría de padding que AbsSeekBar para que el dedo y el indicador coincidan.
        val x = spec.centroPx(width, fraccion, medioThumb) / sx
        canvas.withScale(sx, sy) {
            art.alpha = if (isEnabled) 255 else 135
            source.set(0, 0, spec.ANCHO_ATLAS, spec.ALTO_FILA)
            target.set(0f, 0f, spec.ANCHO.toFloat(), spec.ALTO.toFloat())
            canvas.drawBitmap(bmp, source, target, art)

            if (isEnabled) {
                if (fraccion > 0f) {
                    canvas.withClip(0f, 0f, if (fraccion >= 1f) spec.ANCHO.toFloat() else x, spec.ALTO.toFloat()) {
                        source.set(0, spec.ALTO_FILA, spec.ANCHO_ATLAS, spec.ALTO_FILA * 2)
                        canvas.drawBitmap(bmp, source, target, art)
                    }
                }
                val anchoThumb = (medioThumb * 2 * spec.ESCALA).toInt()
                val thumbL = if (isPressed) anchoThumb else 0
                source.set(thumbL, spec.ALTO_FILA * 2, thumbL + anchoThumb, spec.ALTO_ATLAS)
                target.set(x - medioThumb, 0f, x + medioThumb, spec.ALTO.toFloat())
                canvas.drawBitmap(bmp, source, target, art)
                if (hasFocus() && !isInTouchMode) {
                    focus.strokeWidth = 0.7f
                    canvas.drawRect(0.6f, 0.6f, spec.ANCHO - 0.6f, spec.ALTO - 0.6f, focus)
                }
            }
        }
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        invalidate()
    }

    // SeekBar implementa la interacción accesible de rango; se delegan todos los gestos a su implementación.
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            ignorarHastaDown = false
            gestoActivo = isEnabled
            downTime = event.downTime
        } else if (ignorarHastaDown) return true

        // ACTION_CANCEL nativo puede llamar onStopTrackingTouch: nunca se confirma una búsqueda cancelada.
        cancelandoGesto = action == MotionEvent.ACTION_CANCEL
        return try {
            super.onTouchEvent(event)
        } finally {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) gestoActivo = false
            cancelandoGesto = false
            invalidate()
        }
    }

    /** Cancela un arrastre activo al cambiar de skin/canción o perder disponibilidad. */
    fun cancelarGesto() {
        if (!gestoActivo) return
        gestoActivo = false
        ignorarHastaDown = true
        val evento = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
        cancelandoGesto = true
        try {
            super.onTouchEvent(evento)
        } finally {
            cancelandoGesto = false
            evento.recycle()
            invalidate()
        }
    }
}
