package mx.isma.winampbolsillo

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Colores de las barras del reproductor (identidad Kosmofonic sobre fondo oscuro). */
object Bar {
    val FONDO = Color.rgb(14, 24, 40)          // azul marino muy oscuro
    val FONDO_ALTO = Color.rgb(24, 40, 64)     // tarjetas sobre el fondo
    val ICONO = Color.argb(225, 241, 239, 233) // crema
    val ETIQUETA = Color.argb(165, 241, 239, 233)
    val APAGADO = Color.argb(110, 241, 239, 233)
}

/**
 * Botón de la barra: ícono arriba y etiqueta corta abajo. [on] lo pinta con el color de acento
 * para que se vea de un vistazo qué está activado (azar, cortes, bloqueo, captura, temporizador).
 */
class BarButton(context: Context, icon: Int, label: String, private val accent: Int = K.TURQUESA, compact: Boolean = false) : LinearLayout(context) {
    private val img = ImageView(context)
    private val txt = TextView(context)
    private val d = context.resources.displayMetrics.density

    var text: CharSequence
        get() = txt.text
        set(v) {
            // El lector de pantalla sigue a la etiqueta visible, salvo en los botones con descripción propia.
            if (v.isNotEmpty() && (contentDescription.isNullOrEmpty() || contentDescription.toString() == txt.text.toString())) contentDescription = v
            txt.text = v; txt.visibility = if (v.isEmpty()) GONE else VISIBLE
        }

    /** true = activado (color de acento); false = normal; null = atenuado (función apagada). */
    var on: Boolean? = false
        set(v) { field = v; isSelected = v == true; paint() }

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        isClickable = true
        isFocusable = true
        // Versión compacta (barra de abajo): un poco más baja para dejarle espacio a la ventana con skin.
        minimumHeight = ((if (compact) 44 else 48) * d).toInt()
        if (compact) setPadding((2 * d).toInt(), (3 * d).toInt(), (2 * d).toInt(), (2 * d).toInt())
        else setPadding((2 * d).toInt(), (5 * d).toInt(), (2 * d).toInt(), (4 * d).toInt())
        background = RippleDrawable(ColorStateList.valueOf(Color.argb(60, 255, 255, 255)), null,
            GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = 10 * d })
        img.setImageResource(icon)
        val icon = ((if (compact) 20 else 22) * d).toInt()
        addView(img, LayoutParams(icon, icon))
        txt.textSize = if (compact) 9.5f else 10f
        txt.isSingleLine = true
        txt.ellipsize = TextUtils.TruncateAt.END
        txt.gravity = Gravity.CENTER
        txt.setPadding(0, ((if (compact) 1 else 2) * d).toInt(), 0, 0)
        addView(txt, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        text = label
        contentDescription = label
        paint()
    }

    fun setIcon(res: Int) = img.setImageResource(res)

    private fun paint() {
        val c = when (on) { true -> accent; false -> Bar.ICONO; null -> Bar.APAGADO }
        img.imageTintList = ColorStateList.valueOf(c)
        txt.setTextColor(if (on == true) accent else if (on == null) Bar.APAGADO else Bar.ETIQUETA)
    }
}
