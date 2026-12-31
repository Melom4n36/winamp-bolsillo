package android.view

import android.content.Context
import android.graphics.Canvas

open class View(val context: Context) {
    var width = 0
        private set
    var height = 0
        private set
    var parent: ViewParent? = null
    object MeasureSpec {
        fun getSize(s: Int) = s
    }
    protected fun setMeasuredDimension(w: Int, h: Int) { width = w; height = h }
    protected open fun onMeasure(w: Int, h: Int) {}
    protected open fun onDraw(canvas: Canvas) {}
    open fun onTouchEvent(e: MotionEvent): Boolean = false
    open fun invalidate() {}
    fun removeCallbacks(r: Runnable): Boolean = true
    fun postDelayed(r: Runnable, ms: Long): Boolean = true
    fun medir(ancho: Int) = onMeasure(ancho, 0)
    fun dibujar(c: Canvas) = onDraw(c)
}

interface ViewParent { fun requestDisallowInterceptTouchEvent(d: Boolean) }

class MotionEvent(val actionMasked: Int, val x: Float, val y: Float) {
    companion object {
        const val ACTION_DOWN = 0
        const val ACTION_UP = 1
        const val ACTION_MOVE = 2
        const val ACTION_CANCEL = 3
    }
}
