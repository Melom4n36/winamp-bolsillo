package mx.isma.winampbolsillo

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View

/**
 * El mapa dibujado: arrastrar, pellizcar y tocar un país. No es accesible con lector de pantalla; la misma elección
 * está en la lista de continentes y países.
 */
class MapaVista(
    context: Context,
    private val mapa: MapaMundi,
    private val conEmisoras: Set<String>,
    private val alTocar: (String) -> Unit,
) : View(context) {

    var elegido: String? = null
        set(v) { field = v; invalidate() }

    private var zoom = 0f          // 0 = todavía no se midió
    private var cx = MapaMundi.ANCHO / 2
    private var cy = MapaMundi.ALTO / 2
    private val densidad = resources.displayMetrics.density

    private val formas: List<Pair<String, Path>> = mapa.paises.map { p ->
        p.codigo to Path().apply {
            for (a in p.anillos) {
                moveTo(a[0].toFloat(), a[1].toFloat())
                for (k in 2 until a.size step 2) lineTo(a[k].toFloat(), a[k + 1].toFloat())
                close()
            }
        }
    }
    private val relleno = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val borde = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = K.MARINO }

    private val pellizco = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean { acercar(d.scaleFactor); return true }
    })
    private val gestos = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onScroll(a: MotionEvent?, b: MotionEvent, dx: Float, dy: Float): Boolean {
            if (zoom > 0f && b.pointerCount == 1 && !pellizco.isInProgress) { cx += dx / zoom; cy += dy / zoom; limitar(); invalidate() }
            return true
        }
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            if (zoom <= 0f) return true
            val x = cx + (e.x - width / 2f) / zoom
            val y = cy + (e.y - height / 2f) / zoom
            mapa.paisEn(x, y, 12 * densidad / zoom)?.let { performClick(); alTocar(it) }
            return true
        }
    })

    init { contentDescription = "Mapa del mundo. Para elegir un país con lector de pantalla usa la lista." }

    private fun minimo() = maxOf(width / MapaMundi.ANCHO, 0.01f)

    fun acercar(factor: Float) {
        if (zoom <= 0f) return
        zoom = (zoom * factor).coerceIn(minimo(), minimo() * 40)
        limitar(); invalidate()
    }

    private fun limitar() {
        cx = cx.coerceIn(0f, MapaMundi.ANCHO); cy = cy.coerceIn(0f, MapaMundi.ALTO)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        // En vertical el mundo entero quedaría como una franja: se empieza llenando el alto.
        if (zoom <= 0f && w > 0 && h > 0) zoom = maxOf(w / MapaMundi.ANCHO, h / MapaMundi.ALTO * 0.8f)
        acercar(1f)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(K.CREMA)
        canvas.save()
        canvas.translate(width / 2f, height / 2f)
        canvas.scale(zoom, zoom)
        canvas.translate(-cx, -cy)
        borde.strokeWidth = densidad * 0.7f / maxOf(zoom, 0.01f)
        for ((codigo, forma) in formas) {
            relleno.color = when {
                codigo == elegido -> K.TERRACOTA
                codigo in conEmisoras -> K.TURQUESA
                else -> K.PAPEL
            }
            canvas.drawPath(forma, relleno)
            canvas.drawPath(forma, borde)
        }
        canvas.restore()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        pellizco.onTouchEvent(event)
        gestos.onTouchEvent(event)      // recibe el gesto entero; con dos dedos no arrastra
        parent?.requestDisallowInterceptTouchEvent(true)
        return true
    }
}
