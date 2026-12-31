import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.view.MotionEvent
import mx.isma.winampbolsillo.*
import java.io.File
import javax.imageio.ImageIO

/** Ancho en píxeles del POCO X7 Pro en vertical. */
const val ANCHO = 1220

fun ventanaPrincipal(v: MainWindowView): Bitmap {
    v.medir(ANCHO)
    val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
    v.invalidate(); v.dibujar(Canvas(b))
    return b
}

fun ventanaEq(v: EqWindowView): Bitmap {
    v.medir(ANCHO)
    val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
    v.invalidate(); v.dibujar(Canvas(b))
    return b
}

fun guardar(b: Bitmap, f: File) { ImageIO.write(b.img, "png", f) }

/** Envía DOWN en coordenadas lógicas (275×116) sin soltar, para capturar el estado pulsado. */
fun pulsar(v: android.view.View, x: Float, y: Float) {
    v.onTouchEvent(MotionEvent(MotionEvent.ACTION_DOWN, x * v.width / 275, y * v.height / 116))
}
fun cancelar(v: android.view.View) { v.onTouchEvent(MotionEvent(MotionEvent.ACTION_CANCEL, 0f, 0f)) }

fun main(args: Array<String>) {
    val assets = File(args[0]); BitmapFactory.cache = File(args[1]); val salida = File(args[2]).apply { mkdirs() }
    val ctx = Context(assets, salida)
    val skins = File(assets, "skins_bundled").listFiles { f -> f.name.endsWith(".wsz") }!!.sortedBy { it.name.lowercase() }
    val todos: List<Pair<String, () -> Skin>> =
        listOf("00_Clasico" to { Skin.base(ctx) }) +
        skins.mapIndexed { i, f -> "%02d_%s".format(i + 1, f.nameWithoutExtension) to { Skin.fromFile(ctx, f)!! } }
    for ((id, cargar) in todos) {
        val s = cargar()
        val dir = File(salida, id).apply { mkdirs() }
        val m = MainWindowView(ctx).apply {
            skin = s; title = "KOSMOFONIC - LA MUSICA DE ISMA"; positionMs = 207_000; durationMs = 690_000
            playState = 1; volume = 0.75f; kbps = 320; khz = 44; repeat = true
        }
        fun principal(n: String) { guardar(ventanaPrincipal(m), File(dir, "$n.png")) }
        principal("m_normal")
        m.eqOn = true; m.plOn = true; principal("m_activos")
        m.eqOn = false; m.plOn = false
        pulsar(m, 230f, 62f); principal("m_pulsado_eq"); cancelar(m)
        pulsar(m, 253f, 62f); principal("m_pulsado_pl"); cancelar(m)

        val e = EqWindowView(ctx).apply { skin = s }
        fun eq(n: String) { guardar(ventanaEq(e), File(dir, "$n.png")) }
        EqSettings.aplicarPreset(0); EqSettings.enabled = false; eq("e_plano_off")
        EqSettings.enabled = true; eq("e_plano_on")
        EqSettings.aplicarPreset(EqSettings.PRESETS.indexOfFirst { it.first == "Rock" }); EqSettings.preampDb = -3f; eq("e_rock_on")
        EqSettings.enabled = false; eq("e_rock_off"); EqSettings.enabled = true
        pulsar(e, 27f, 24f); eq("e_pulsado_on"); cancelar(e)
        pulsar(e, 239f, 24f); eq("e_pulsado_presets"); cancelar(e)
        EqSettings.preampDb = 0f
        println("$id\t${s.name}\tescala=${s.scale}\teqEscala=${s.eqScale}\teqmain=${s.has("eqmain.bmp")}\tshufrep=${s.has("shufrep.bmp")}" +
            "\teqSize=${s.bmp("eqmain.bmp")?.let { "${it.width}x${it.height}" }}\tajuste=${s.ajusteVisual}\tayuda=${s.ayuda != null}")
    }
}
