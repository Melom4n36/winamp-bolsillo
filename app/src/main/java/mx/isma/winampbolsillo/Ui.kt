package mx.isma.winampbolsillo

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Identidad visual de Kosmofonic (la paleta del logo de papel recortado). */
object K {
    val CREMA = Color.rgb(241, 239, 233)
    val PAPEL = Color.rgb(250, 248, 243)
    val MARINO = Color.rgb(31, 58, 95)
    val TERRACOTA = Color.rgb(214, 112, 76)
    val MOSTAZA = Color.rgb(232, 180, 74)
    val TURQUESA = Color.rgb(62, 158, 154)
    val TINTA = Color.rgb(40, 44, 52)
    val GRIS = Color.rgb(110, 112, 118)

    fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()

    fun title(c: Context, text: String, size: Float = 26f) = TextView(c).apply {
        this.text = text; textSize = size; setTextColor(MARINO); typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    fun body(c: Context, text: String, size: Float = 16f) = TextView(c).apply {
        this.text = text; textSize = size; setTextColor(TINTA); setLineSpacing(0f, 1.2f)
    }

    fun hint(c: Context, text: String) = TextView(c).apply {
        this.text = text; textSize = 13f; setTextColor(GRIS); setLineSpacing(0f, 1.15f)
    }

    fun section(c: Context, text: String) = TextView(c).apply {
        this.text = text; textSize = 13f; setTextColor(TERRACOTA); typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(c, 22), 0, dp(c, 6))
    }

    /** Botón con la paleta: primario (marino) o secundario (contorno). */
    fun button(c: Context, text: String, primary: Boolean = true, onClick: (View) -> Unit) = Button(c).apply {
        this.text = text; isAllCaps = false; textSize = 15f; stateListAnimator = null
        minHeight = dp(c, 48); minimumHeight = dp(c, 48)
        setTextColor(if (primary) Color.WHITE else MARINO)
        background = GradientDrawable().apply {
            cornerRadius = dp(c, 14).toFloat()
            if (primary) setColor(MARINO) else { setColor(Color.TRANSPARENT); setStroke(dp(c, 2), MARINO) }
        }
        setOnClickListener(onClick)
    }

    /** Tarjeta de papel con borde suave. */
    fun card(c: Context) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 14))
        background = GradientDrawable().apply { cornerRadius = dp(c, 16).toFloat(); setColor(PAPEL); setStroke(dp(c, 1), Color.rgb(222, 218, 208)) }
    }

    /** Franja de colores del logo, como separador decorativo. */
    fun stripes(c: Context) = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL
        for (col in listOf(MOSTAZA, TERRACOTA, MARINO, TURQUESA)) addView(View(c).apply { setBackgroundColor(col) },
            LinearLayout.LayoutParams(0, dp(c, 6), 1f))
        gravity = Gravity.CENTER
    }
}
