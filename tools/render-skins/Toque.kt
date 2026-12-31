import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.View
import mx.isma.winampbolsillo.*
import java.io.File

/** Comprueba los gestos con las vistas reales sobre los sustitutos de Android (no es una prueba en teléfono). */
fun main(args: Array<String>) {
    val assets = File(args[0]); BitmapFactory.cache = File(args[1])
    val ctx = Context(assets, File(args[2]).apply { mkdirs() })
    var fallos = 0; var total = 0
    fun comprobar(que: String, ok: Boolean) { total++; if (!ok) { fallos++; println("FALLA $que") } }

    val llamadas = mutableListOf<String>()
    fun gesto(v: View, vararg pasos: Pair<Int, Pair<Float, Float>>) {
        for ((accion, p) in pasos) v.onTouchEvent(MotionEvent(accion, p.first * v.width / 275, p.second * v.height / 116))
    }
    val abajo = MotionEvent.ACTION_DOWN; val mover = MotionEvent.ACTION_MOVE
    val arriba = MotionEvent.ACTION_UP; val cancela = MotionEvent.ACTION_CANCEL

    for (nombre in listOf("24kwinamp", "Cold-Pak", "super_mario_bros_3", "Yunaofffx")) {
        val s = Skin.fromFile(ctx, File(assets, "skins_bundled/$nombre.wsz"))!!
        val m = MainWindowView(ctx).apply { skin = s }
        m.listener = object : MainWindowView.Listener {
            override fun onPrev() {}; override fun onPlay() {}; override fun onPause() {}; override fun onStop() {}
            override fun onNext() {}; override fun onEject() {}; override fun onSeek(fraction: Float) { llamadas += "seek" }
            override fun onVolume(v: Float) { llamadas += "volume" }; override fun onBalance(b: Float) { llamadas += "balance" }
            override fun onShuffle() {}; override fun onRepeat() {}
            override fun onEq() { llamadas += "eq" }; override fun onPlaylist() { llamadas += "pl" }
            override fun onTitleTap() {}
        }
        m.medir(1220); m.dibujar(Canvas(Bitmap.createBitmap(m.width, m.height, Bitmap.Config.ARGB_8888)))
        fun caso(que: String, esperado: List<String>, vararg pasos: Pair<Int, Pair<Float, Float>>) {
            llamadas.clear(); gesto(m, *pasos); comprobar("$nombre: $que -> $llamadas", llamadas == esperado)
        }
        for ((p, id) in listOf((230f to 62f) to "eq", (253f to 62f) to "pl", (219f to 37f) to "eq", (270f to 66f) to "pl")) {
            caso("toque $id en $p", listOf(id), abajo to p, arriba to p)
        }
        caso("arrastrar fuera de EQ", emptyList(), abajo to (230f to 62f), mover to (230f to 100f), arriba to (230f to 100f))
        caso("cancelar PL", emptyList(), abajo to (253f to 62f), cancela to (253f to 62f))

        val e = EqWindowView(ctx).apply { skin = s }
        e.listener = object : EqWindowView.Listener {
            override fun onEqChanged() { llamadas += "cambio" }
            override fun onPresets(anchor: View) { llamadas += "presets" }
            override fun onClose() { llamadas += "cerrar" }
        }
        e.medir(1220); e.dibujar(Canvas(Bitmap.createBitmap(e.width, e.height, Bitmap.Config.ARGB_8888)))
        fun eq(que: String, esperado: List<String>, vararg pasos: Pair<Int, Pair<Float, Float>>) {
            llamadas.clear(); gesto(e, *pasos); comprobar("$nombre: $que -> $llamadas", llamadas == esperado)
        }
        EqSettings.aplicarPreset(0); EqSettings.preampDb = 0f; EqSettings.enabled = false
        eq("ON", listOf("cambio"), abajo to (27f to 24f), arriba to (27f to 24f))
        comprobar("$nombre: ON activa", EqSettings.enabled)
        // El rótulo de abajo no debe mover el preamp ni las bandas
        eq("borde inferior de ON", listOf("cambio"), abajo to (27f to 36f), arriba to (27f to 36f))
        comprobar("$nombre: preamp intacto", EqSettings.preampDb == 0f)
        eq("borde inferior de PRESETS", listOf("presets"), abajo to (245f to 36f), arriba to (245f to 36f))
        comprobar("$nombre: banda intacta", EqSettings.gainsDb.all { it == 0f })
        val antes = EqSettings.enabled
        eq("arrastrar fuera de ON", emptyList(), abajo to (27f to 24f), mover to (100f to 24f), arriba to (100f to 24f))
        comprobar("$nombre: ON sin cambio", EqSettings.enabled == antes)
        eq("cancelar PRESETS", emptyList(), abajo to (239f to 24f), cancela to (239f to 24f))
        eq("cerrar", listOf("cerrar"), abajo to (260f to 6f), arriba to (260f to 6f))
        eq("preamp sigue deslizando", listOf("cambio"), abajo to (27f to 45f), arriba to (27f to 45f))
        comprobar("$nombre: preamp arriba", EqSettings.preampDb > 0f)
        EqSettings.aplicarPreset(0); EqSettings.preampDb = 0f
    }
    println(if (fallos == 0) "TOQUES OK ($total comprobaciones)" else "TOQUES: $fallos de $total fallan")
    if (fallos > 0) kotlin.system.exitProcess(1)
}
