package android.widget

import android.content.Context

class Toast private constructor(private val c: Context, private val texto: String) {
    fun show() { c.avisos.add(texto) }
    companion object {
        const val LENGTH_SHORT = 0
        const val LENGTH_LONG = 1
        fun makeText(c: Context, t: CharSequence, d: Int) = Toast(c, t.toString())
    }
}
