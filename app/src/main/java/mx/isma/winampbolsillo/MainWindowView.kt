package mx.isma.winampbolsillo

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * La ventana principal de Winamp 2 (275×116 píxeles), dibujada pieza por pieza con las imágenes
 * del skin y ampliada al ancho de la pantalla sin suavizado, para que conserve el pixel art.
 * Coordenadas tomadas del Winamp original (documentadas por el proyecto Webamp).
 */
class MainWindowView(context: Context) : View(context) {

    interface Listener {
        fun onPrev(); fun onPlay(); fun onPause(); fun onStop(); fun onNext(); fun onEject()
        fun onSeek(fraction: Float)
        fun onVolume(v: Float)
        fun onBalance(b: Float)
        fun onShuffle(); fun onRepeat()
        fun onEq(); fun onPlaylist()
        fun onTitleTap()
    }

    var listener: Listener? = null
    var skin: Skin? = null
        set(v) {
            field = v
            mascaraBordes = v?.ajusteVisual?.mascara?.let { ruta ->
                runCatching {
                    context.assets.open(ruta).use { BitmapFactory.decodeStream(it) }
                }.getOrNull()?.takeIf { it.width == W * 4 && it.height == H * 4 }
            }
            invalidate()
        }

    // ---------- Estado que se muestra ----------
    var title = "KOSMOFONIC"
        set(v) { if (v != field) { field = v; scroll = 0 } }
    var positionMs = 0L
    var durationMs = 0L
    var playState = 0 // 0 detenido, 1 reproduciendo, 2 pausa
    var volume = 1f
    var balance = 0f
    var shuffle = false
    var repeat = false
    var kbps = 0
    var khz = 0
    var stereo = true
    var eqOn = false
    var plOn = false
    var showRemaining = false

    // Lienzo de trabajo a la escala del skin (1 = original, 4 = capa HD)
    private var k = 1
    private var off = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
    private var oc = Canvas(off)
    private val smooth = Paint().apply { isFilterBitmap = true; isAntiAlias = false; isDither = false }
    private var mascaraBordes: Bitmap? = null
    private val pinturaMascara = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }

    private fun ensureCanvas(scale: Int) {
        if (scale == k && off.width == W * scale) return
        k = scale
        off = Bitmap.createBitmap(W * k, H * k, Bitmap.Config.ARGB_8888)
        oc = Canvas(off)
        needFull = true
    }

    /** Redibujo ligero desde el reloj de la pantalla: solo lo que se mueve (si nada más cambió). */
    fun tick() { isRedrawTick = true; invalidate(); isRedrawTick = false }
    private val barPaint = Paint()
    private val ayudas = DibujoAyudas()
    /** Un solo redibujado pendiente a la vez (antes se acumulaban cadenas y el gasto crecía con el tiempo). */
    // El redibujo periódico no fuerza el repintado completo; cualquier otro invalidate() sí.
    private val redraw = Runnable { isRedrawTick = true; invalidate(); isRedrawTick = false }
    private val pixel = Paint().apply { isFilterBitmap = false; isAntiAlias = false; isDither = false }
    private val seekGuide = Paint().apply { isAntiAlias = true; strokeCap = Paint.Cap.ROUND }
    private val src = Rect()
    private val dst = Rect()
    private val full = Rect()

    // Marquesina
    private var scroll = 0
    private var lastScroll = 0L

    // Analizador de espectro (19 barras de 3 px, como Winamp)
    private val samples = FloatArray(1024)
    private val bars = FloatArray(19)
    private val peaks = FloatArray(19)
    private val re = FloatArray(512)
    private val im = FloatArray(512)

    // Toque
    private var pressed: String? = null
    private val arrastre = ArrastreBarra()
    private var dragVol = -1f
    private var dragBal = -2f
    private fun balFrom(sx: Float): Float {
        val b = ((sx - 177 - 7) / 24f) * 2f - 1f
        return if (kotlin.math.abs(b) < 0.12f) 0f else b.coerceIn(-1f, 1f) // imán al centro
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, (w * H.toFloat() / W).roundToInt())
    }

    // Firma de todo lo que casi no cambia (botones, indicadores, volumen…). Si es igual a la del cuadro
    // anterior, solo se repintan las zonas que se mueven solas: espectro, tiempo, título y posición.
    // Así, con un skin HD, cada cuadro mueve unos cuantos miles de píxeles en vez de 500 mil.
    private var lastSig = ""
    private var lastSkin: Skin? = null

    private fun staticSig(): String =
        "$pressed|$playState|$volume|$balance|$shuffle|$repeat|$kbps|$khz|$stereo|$eqOn|$plOn|$showRemaining|$dragVol|$dragBal|${arrastre.arrastrando}|$width"

    override fun onDraw(canvas: Canvas) {
        val s = skin ?: return
        ensureCanvas(s.scale)
        val sig = staticSig()
        if (s !== lastSkin || sig != lastSig || needFull) {
            drawWindow(s)
            drawOverlay(s, 0, 0, W, H)
            lastSkin = s; lastSig = sig; needFull = false
        } else {
            drawMoving(s)
        }
        full.set(0, 0, width, height)
        // Original: píxel nítido. HD: suavizado al ajustar al ancho de la pantalla.
        val mascara = mascaraBordes
        if (mascara == null) {
            canvas.drawBitmap(off, null, full, if (k > 1) smooth else pixel)
        } else {
            // La máscara se aplica en una capa aislada: nunca borra el visualizador ni el fondo de la app.
            val capa = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
            canvas.drawBitmap(off, null, full, if (k > 1) smooth else pixel)
            canvas.drawBitmap(mascara, null, full, pinturaMascara)
            canvas.restoreToCount(capa)
        }
        // Máximo 30 redibujos por segundo, y solo mientras algo se mueve
        removeCallbacks(redraw)
        if (playState == 1 || pressed != null || bars.any { it > 0.01f }) postDelayed(redraw, 33)
    }

    private var needFull = true

    override fun invalidate() { needFull = needFull || !isRedrawTick; super.invalidate() }
    private var isRedrawTick = false

    private fun drawOverlay(s: Skin, x: Int, y: Int, w: Int, h: Int) {
        val o = s.overlay ?: return
        if (k == 1) return
        val f = o.width / W
        src.set(x * f, y * f, (x + w) * f, (y + h) * f); dst.set(x * k, y * k, (x + w) * k, (y + h) * k)
        oc.drawBitmap(o, src, dst, pixel)
    }

    /** Repinta una zona con el fondo del skin (main.bmp), lista para dibujar encima. */
    private fun restore(s: Skin, x: Int, y: Int, w: Int, h: Int) = blit(s.src("main.bmp", k), x, y, w, h, x, y)

    /** Solo lo que se mueve sin que nadie toque nada. */
    private fun drawMoving(s: Skin) {
        restore(s, 24, 43, 76, 16); drawSpectrum(s); drawOverlay(s, 24, 43, 76, 16)
        restore(s, 36, 26, 66, 13); drawTimeAndBlink(s); drawOverlay(s, 36, 26, 66, 13)
        restore(s, 111, 27, 154, 6); drawMarquee(s); drawOverlay(s, 111, 27, 154, 6)
        restore(s, 16, 72, 248, 10); drawPosbar(s); drawOverlay(s, 16, 72, 248, 10)
    }

    private fun drawTimeAndBlink(s: Skin) {
        val blinkOff = playState == 2 && (System.currentTimeMillis() / 500) % 2 == 0L
        if (!blinkOff) drawTime(s)
    }

    private fun drawMarquee(s: Skin) {
        val now = System.currentTimeMillis()
        val text = "$title  ***  "
        val fits = title.length * 5 <= 154
        if (!fits && now - lastScroll > 200) { scroll = (scroll + 1) % text.length; lastScroll = now }
        val shown = if (fits) title else text.substring(scroll) + text.substring(0, scroll)
        drawText(s, shown, 111, 27, 154)
    }

    private fun drawPosbar(s: Skin) {
        val pb = s.src("posbar.bmp", k)
        val completo = pb != null && pb.bmp.width >= 307 * pb.f && pb.bmp.height >= 10 * pb.f
        when (BarraProgreso.intervencion(s.name, completo)) {
            Intervencion.FRANJA_EXTERNA -> return                  // la barra va en la franja externa (MainActivity)
            Intervencion.GUIA_MINIMA -> { drawSeekGuide(s); return } // recurso incompleto: intervención mínima
            Intervencion.NORMAL, Intervencion.CONSERVAR_INDICADOR -> {
                // Se CONSERVA el indicador propio (fondo + perilla), tal cual lo diseñó la skin.
                blit(pb, 0, 0, 248, 10, 16, 72)
                val hayPos = durationMs > 0
                val f = if (arrastre.arrastrando) arrastre.fraccion
                        else if (hayPos) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
                val carril = BarraProgreso.carrilReforzado(s.name)
                if (carril != null) drawCarrilReforzado(s, carril, hayPos, f)
                if (hayPos) {
                    // El sprite se coloca con la geometría por skin (tramo de pista + ancho de perilla), de modo que
                    // la perilla permanezca dentro de la pista de principio a fin y coincida con la zona táctil.
                    val x = GeometriaBarra.perillaX(s.name, f)
                    blit(pb, if (pressed == "pos") 278 else 248, 0, 29, 10, x, 72)
                    if (carril != null) drawRealcePerilla(carril, x)
                }
                // Solo unas pocas skins conservadas cuyo indicador flota sin riel visible reciben una marca discreta.
                // Se dibuja DESPUÉS de la perilla (el sprite de 29px taparía la línea si fuera al revés) y se INTERRUMPE
                // con un hueco alrededor de la FIGURA real, de modo que nunca la atraviesa ni le añade un segundo
                // indicador. Las skins cuyo recorrido ya es claro no reciben nada (marcaRecorrido == false).
                if (BarraProgreso.marcaRecorrido(s.name)) drawRecorridoConHueco(s, hayPos, f)
            }
        }
    }

    /** Carril activo/inactivo dentro de la banda medida; la perilla original se dibuja por encima. */
    private fun drawCarrilReforzado(s: Skin, estilo: BarraProgreso.Carril, hayPos: Boolean, f: Float) {
        val t = GeometriaBarra.tramo(s.name)
        val left = (GeometriaBarra.OFF + t.izq).toFloat() * k
        val right = (GeometriaBarra.OFF + t.der).toFloat() * k
        val y = GeometriaBarra.centroY(s.name) * k
        val (base, activo) = when (estilo) {
            BarraProgreso.Carril.MORADO -> Color.rgb(60, 42, 83) to Color.rgb(205, 235, 144)
            BarraProgreso.Carril.CROMO -> Color.rgb(47, 49, 52) to Color.rgb(236, 240, 243)
            BarraProgreso.Carril.ESTELAR -> Color.rgb(22, 66, 115) to Color.rgb(100, 209, 255)
        }
        seekGuide.color = Color.BLACK
        seekGuide.strokeWidth = 2.2f * k
        oc.drawLine(left, y, right, y, seekGuide)
        seekGuide.color = base
        seekGuide.strokeWidth = 1.3f * k
        oc.drawLine(left, y, right, y, seekGuide)
        if (hayPos && f > 0f) {
            seekGuide.color = activo
            val end = if (f >= 1f) right else GeometriaBarra.centroFigura(s.name, f) * k
            oc.drawLine(left, y, end, y, seekGuide)
        }
    }

    /** Un bisel corto o dos marcas de navegación distinguen la perilla original sin sustituirla. */
    private fun drawRealcePerilla(estilo: BarraProgreso.Carril, x: Int) {
        val l = x.toFloat() * k
        seekGuide.strokeWidth = 0.85f * k
        seekGuide.color = when (estilo) {
            BarraProgreso.Carril.MORADO -> Color.rgb(196, 177, 231)
            BarraProgreso.Carril.CROMO -> Color.rgb(246, 247, 249)
            BarraProgreso.Carril.ESTELAR -> Color.rgb(143, 220, 255)
        }
        when (estilo) {
            BarraProgreso.Carril.MORADO -> oc.drawLine(l + 3 * k, 73.2f * k, l + 26 * k, 73.2f * k, seekGuide)
            BarraProgreso.Carril.CROMO -> oc.drawLine(l + 7 * k, 74f * k, l + 22 * k, 74f * k, seekGuide)
            BarraProgreso.Carril.ESTELAR -> {
                oc.drawLine(l + 2 * k, 73f * k, l + 7 * k, 73f * k, seekGuide)
                oc.drawLine(l + 22 * k, 73f * k, l + 27 * k, 73f * k, seekGuide)
                oc.drawLine(l + 2 * k, 81f * k, l + 7 * k, 81f * k, seekGuide)
                oc.drawLine(l + 22 * k, 81f * k, l + 27 * k, 81f * k, seekGuide)
            }
        }
    }

    /**
     * Marca fina del recorrido, integrada al diseño: una línea de acento con el color del skin que recorre la
     * pista pero deja un hueco alrededor de la perilla (no se dibuja bajo ella), y se actualiza al mover. Si no
     * hay posición conocida (duración desconocida) se dibuja completa, ya que entonces no hay perilla que tapar.
     */
    private fun drawRecorridoConHueco(s: Skin, hayPos: Boolean, f: Float) {
        val color = colorGuia(s)
        // La línea sigue el recorrido REAL de la figura de la perilla (no el centro del sprite de 29px) y deja un
        // hueco a su alrededor proporcional al ancho de la figura, de modo que quede alineada y cercana sin tocarla.
        val left = GeometriaBarra.centroIzq(s.name) * k
        val right = GeometriaBarra.centroDer(s.name) * k
        val y = GeometriaBarra.centroY(s.name) * k
        val hueco = GeometriaBarra.huecoMedio(s.name) * k
        fun seg(x0: Float, x1: Float) {
            if (x1 <= x0) return
            if (BarraProgreso.recorridoXp(s.name)) {
                seekGuide.color = Color.rgb(37, 51, 107)
                seekGuide.strokeWidth = 2.3f * k
                oc.drawLine(x0, y, x1, y, seekGuide)
                seekGuide.color = Color.rgb(220, 233, 255)
                seekGuide.strokeWidth = 0.7f * k
                oc.drawLine(x0, y - 0.45f * k, x1, y - 0.45f * k, seekGuide)
                return
            }
            seekGuide.color = Color.BLACK; seekGuide.alpha = 70; seekGuide.strokeWidth = 2f * k
            oc.drawLine(x0, y, x1, y, seekGuide)
            seekGuide.color = color; seekGuide.alpha = 140; seekGuide.strokeWidth = 0.9f * k
            oc.drawLine(x0, y, x1, y, seekGuide)
        }
        if (!hayPos) {
            seg(left, right)
        } else {
            val cx = GeometriaBarra.centroFigura(s.name, f) * k
            seg(left, cx - hueco)
            seg(cx + hueco, right)
        }
        seekGuide.alpha = 255
    }

    /** Color de acento para la guía, tomado del estilo del skin. */
    private fun colorGuia(s: Skin): Int {
        val name = s.name.lowercase(java.util.Locale.ROOT)
        return when {
            "fallout" in name && "amber" in name -> Color.rgb(255, 194, 105)
            "fallout" in name -> Color.rgb(164, 245, 129)
            "carnival" in name -> Color.rgb(255, 220, 122)
            "amptech" in name -> Color.rgb(169, 224, 242)
            else -> Color.rgb(224, 229, 230)
        }
    }

    /** Guía fina sobre el fondo original cuando el recurso no permite conservar la perilla; el área táctil no cambia. */
    private fun drawSeekGuide(s: Skin) {
        val color = colorGuia(s)
        val left = GeometriaBarra.centroIzq(s.name) * k
        val right = GeometriaBarra.centroDer(s.name) * k
        val y = GeometriaBarra.centroY(s.name) * k
        seekGuide.color = Color.BLACK
        seekGuide.alpha = 170
        seekGuide.strokeWidth = 2.2f * k
        oc.drawLine(left, y, right, y, seekGuide)
        seekGuide.color = color
        seekGuide.alpha = 175
        seekGuide.strokeWidth = 0.65f * k
        oc.drawLine(left, y, right, y, seekGuide)
        if (durationMs > 0) {
            val f = if (arrastre.arrastrando) arrastre.fraccion else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
            val x = GeometriaBarra.centroFigura(s.name, f) * k
            seekGuide.color = Color.BLACK
            seekGuide.alpha = 220
            oc.drawCircle(x, y, 2.2f * k, seekGuide)
            seekGuide.color = color
            seekGuide.alpha = 255
            oc.drawCircle(x, y, 1.3f * k, seekGuide)
        }
        seekGuide.alpha = 255
    }

    private fun blit(b: Skin.Src?, sx: Int, sy: Int, w: Int, h: Int, dx: Int, dy: Int) {
        if (b == null) return
        val f = b.f
        if ((sx + w) * f > b.bmp.width || (sy + h) * f > b.bmp.height) return
        src.set(sx * f, sy * f, (sx + w) * f, (sy + h) * f); dst.set(dx * k, dy * k, (dx + w) * k, (dy + h) * k)
        oc.drawBitmap(b.bmp, src, dst, pixel)
    }

    private fun drawWindow(s: Skin) {
        blit(s.src("main.bmp", k), 0, 0, W, H, 0, 0)
        blit(s.src("titlebar.bmp", k), 27, 0, 275, 14, 0, 0)

        // Botones de transporte (fila de abajo del CBUTTONS = presionados)
        val cb = s.src("cbuttons.bmp", k)
        BUTTONS.forEach { (id, sx, w, dx) -> blit(cb, sx, if (pressed == id) 18 else 0, w, 18, dx, 88) }
        blit(cb, 114, if (pressed == "eject") 16 else 0, 22, 16, 136, 89)

        // Indicador de estado
        val pp = s.src("playpaus.bmp", k)
        when (playState) {
            1 -> { blit(pp, 0, 0, 9, 9, 26, 28); blit(pp, 39, 0, 3, 9, 24, 28) }
            2 -> blit(pp, 9, 0, 9, 9, 26, 28)
            else -> blit(pp, 18, 0, 9, 9, 26, 28)
        }

        // Tiempo (en pausa parpadea, como el original)
        drawTimeAndBlink(s)

        drawSpectrum(s)

        // Marquesina, kbps, kHz
        drawMarquee(s)
        if (kbps > 0) drawText(s, kbps.toString().padStart(3).takeLast(3), 111, 43, 15)
        if (khz > 0) drawText(s, khz.toString().padStart(2).takeLast(2), 156, 43, 10)

        // Mono / estéreo
        val ms = s.src("monoster.bmp", k)
        val active = playState != 0
        blit(ms, 29, if (active && !stereo) 0 else 12, 27, 12, 212, 41)
        blit(ms, 0, if (active && stereo) 0 else 12, 29, 12, 239, 41)

        // Volumen (28 fondos apilados de 15 px) y su perilla
        val vol = s.src("volume.bmp", k)
        val v = if (dragVol >= 0) dragVol else volume
        blit(vol, 0, (v * 27).roundToInt() * 15, 68, 13, 107, 57)
        blit(vol, if (pressed == "volume") 0 else 15, 422, 14, 11, 107 + (v * 51).roundToInt(), 58)

        // Balance (-1 izquierda … 1 derecha); el fondo se colorea según qué tan descentrado está
        val bal = s.src("balance.bmp", k) ?: vol
        val b = if (dragBal > -2f) dragBal else balance
        blit(bal, 9, (kotlin.math.abs(b) * 27).roundToInt() * 15, 38, 13, 177, 57)
        blit(bal, if (pressed == "balance") 0 else 15, 422, 14, 11, 177 + ((b + 1f) / 2f * 24).roundToInt(), 58)

        // EQ / PL
        val sr = s.src("shufrep.bmp", k)
        blit(sr, if (pressed == "eq") 46 else 0, if (eqOn) 73 else 61, 23, 12, 219, 58)
        blit(sr, if (pressed == "pl") 69 else 23, if (plOn) 73 else 61, 23, 12, 242, 58)

        // Barra de posición
        drawPosbar(s)

        // Shuffle / Repeat
        blit(sr, 28, (if (shuffle) 30 else 0) + (if (pressed == "shuffle") 15 else 0), 47, 15, 164, 89)
        blit(sr, 0, (if (repeat) 30 else 0) + (if (pressed == "repeat") 15 else 0), 28, 15, 210, 89)
        drawAjusteControles(s)
        s.ayuda?.let { ayudas.principal(oc, k, it, eqOn, plOn, pressed) }
    }

    /** Recupera las etiquetas del fondo propio y conserva las zonas táctiles originales. */
    private fun drawAjusteControles(s: Skin) {
        when (s.ajusteVisual) {
            AjusteSkin.Tipo.SIMCITY, AjusteSkin.Tipo.COLDPAK -> {
                // Los sprites originales incluyen etiquetas superpuestas o duplicadas: se recupera MAIN.
                restore(s, 164, 89, 74, 15)
                val color = if (s.ajusteVisual == AjusteSkin.Tipo.SIMCITY)
                    Color.rgb(30, 104, 182) else Color.rgb(141, 218, 255)
                seekGuide.color = color
                seekGuide.strokeWidth = 1.2f * k
                if (shuffle || pressed == "shuffle") oc.drawLine(177f * k, 102f * k, 200f * k, 102f * k, seekGuide)
                if (repeat || pressed == "repeat") oc.drawLine(216f * k, 102f * k, 231f * k, 102f * k, seekGuide)
            }
            AjusteSkin.Tipo.STARFLEET -> {
                // Resalta la ubicación sin sustituir el sprite original EQ/PL ni la ilustración.
                seekGuide.color = Color.rgb(143, 220, 255)
                seekGuide.strokeWidth = 0.7f * k
                oc.drawLine(225f * k, 68.5f * k, 237f * k, 68.5f * k, seekGuide)
                oc.drawLine(248f * k, 68.5f * k, 261f * k, 68.5f * k, seekGuide)
            }
            else -> Unit
        }
    }

    private fun drawTime(s: Skin) {
        val ex = s.has("nums_ex.bmp")
        val nums = if (ex) s.src("nums_ex.bmp", k) else s.src("numbers.bmp", k)
        var ms = positionMs
        if (showRemaining && durationMs > 0) ms = (durationMs - positionMs).coerceAtLeast(0)
        if (playState == 0) ms = 0
        val sec = ms / 1000
        val m = ((sec / 60) % 100).toInt()
        val d = intArrayOf(m / 10, m % 10, ((sec % 60) / 10).toInt(), (sec % 10).toInt())
        val xs = intArrayOf(48, 60, 78, 90)
        for (i in 0..3) blit(nums, d[i] * 9, 0, 9, 13, xs[i], 26)
        if (showRemaining) {
            if (ex) blit(nums, 99, 0, 9, 13, 36, 26) else blit(nums, 20, 6, 5, 1, 38, 32)
        }
    }

    private fun drawText(s: Skin, str: String, x0: Int, y: Int, maxW: Int) {
        val t = s.src("text.bmp", k)
        var x = x0
        for (ch in str.lowercase()) {
            if (x + 5 > x0 + maxW) break
            val p = FONT[ch] ?: FONT[' ']!!
            blit(t, p.second * 5, p.first * 6, 5, 6, x, y)
            x += 5
        }
    }

    // ---------- Analizador de espectro ----------
    private fun drawSpectrum(s: Skin) {
        // Algunas skins apagan el analizador: su display usa ese recuadro para otra cosa (p. ej. Pip-Boy: VAULT-TEC).
        if (BarraProgreso.sinAnalizador(s.name)) return
        val c = s.visColors
        // Las muestras se leen directamente del grifo (sampleMono), independiente del dibujo de MilkDrop: las barras
        // siguen vivas con la lista abierta o el visual apagado. Si no hay datos frescos (pausa/seek), decaen.
        if (playState == 1 && AudioTap.sampleMono(samples)) {
            computeBands()
        } else {
            for (i in bars.indices) bars[i] = max(0f, bars[i] - 0.06f)
        }
        val p = barPaint
        for (b in bars.indices) {
            val h = (bars[b] * 16).roundToInt().coerceIn(0, 16)
            val x = 24 + b * 4
            for (row in 16 - h until 16) {
                p.color = c[(2 + row).coerceAtMost(17)]
                oc.drawRect((x * k).toFloat(), ((43 + row) * k).toFloat(), ((x + 3) * k).toFloat(), ((44 + row) * k).toFloat(), p)
            }
            peaks[b] = if (bars[b] >= peaks[b]) bars[b] else max(0f, peaks[b] - 0.02f)
            val py = 43 + 16 - (peaks[b] * 16).roundToInt().coerceIn(1, 16)
            if (peaks[b] > 0.02f) {
                p.color = c[23]
                oc.drawRect((x * k).toFloat(), (py * k).toFloat(), ((x + 3) * k).toFloat(), ((py + 1) * k).toFloat(), p)
            }
        }
    }

    private fun computeBands() {
        val n = 512
        val offset = samples.size - n
        for (i in 0 until n) {
            val w = 0.5f - 0.5f * kotlin.math.cos(2 * Math.PI * i / (n - 1)).toFloat()
            re[i] = samples[offset + i] * w; im[i] = 0f
        }
        fft(re, im)
        val half = n / 2
        // 19 bandas en escala logarítmica, de ~40 Hz a ~16 kHz
        for (b in 0 until 19) {
            val lo = (1.5 * Math.pow(half / 1.5, b / 19.0)).toInt().coerceIn(1, half - 1)
            val hi = (1.5 * Math.pow(half / 1.5, (b + 1) / 19.0)).toInt().coerceIn(lo + 1, half)
            var m = 0f
            for (k in lo until hi) m = max(m, hypot(re[k], im[k]))
            val db = (20 * ln(m + 1e-6f) / ln(10f) + 10f) / 45f
            val v = db.coerceIn(0f, 1f)
            bars[b] = if (v > bars[b]) v else max(v, bars[b] - 0.05f)
        }
    }

    private fun fft(x: FloatArray, y: FloatArray) {
        val n = x.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { var t = x[i]; x[i] = x[j]; x[j] = t; t = y[i]; y[i] = y[j]; y[j] = t }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * Math.PI / len
            val wr = kotlin.math.cos(ang).toFloat(); val wi = kotlin.math.sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var cr = 1f; var ci = 0f
                for (k in 0 until len / 2) {
                    val ar = x[i + k]; val ai = y[i + k]
                    val br = x[i + k + len / 2] * cr - y[i + k + len / 2] * ci
                    val bi = x[i + k + len / 2] * ci + y[i + k + len / 2] * cr
                    x[i + k] = ar + br; y[i + k] = ai + bi
                    x[i + k + len / 2] = ar - br; y[i + k + len / 2] = ai - bi
                    val nr = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = nr
                }
                i += len
            }
            len = len shl 1
        }
    }

    // ---------- Toque ----------
    private fun hit(x: Float, y: Float): String? {
        val nombre = skin?.name ?: ""
        for ((id, r) in HITS) {
            if (id == "pos") {
                // La barra de posición usa una zona por skin (acotada a la pista), no el rectángulo genérico.
                if (BarraProgreso.usaBarraExterna(nombre)) continue
                if (GeometriaBarra.enZonaPos(nombre, x, y)) return "pos"
                continue
            }
            if (x >= r[0] && x < r[0] + r[2] && y >= r[1] && y < r[1] + r[3]) return id
        }
        return null
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val sx = e.x * W / width
        val sy = e.y * H / height
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressed = hit(sx, sy)
                if (pressed == "pos") arrastre.inicio(skin?.name ?: "", sx, sy)
                if (pressed == "volume") dragVol = ((sx - 107 - 7) / 51f).coerceIn(0f, 1f)
                if (pressed == "balance") dragBal = balFrom(sx)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                if (pressed == "pos") arrastre.mover(skin?.name ?: "", sx)
                if (pressed == "volume") { dragVol = ((sx - 107 - 7) / 51f).coerceIn(0f, 1f); listener?.onVolume(dragVol) }
                if (pressed == "balance") { dragBal = balFrom(sx); listener?.onBalance(dragBal) }
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                val id = pressed
                val inside = hit(sx, sy) == id
                when (id) {
                    "pos" -> { val f = arrastre.soltar(); if (f >= 0f) listener?.onSeek(f) }
                    "volume" -> { volume = dragVol; listener?.onVolume(dragVol) }
                    "balance" -> { balance = dragBal; listener?.onBalance(dragBal) }
                    else -> if (inside) when (id) {
                        "prev" -> listener?.onPrev(); "play" -> listener?.onPlay(); "pause" -> listener?.onPause()
                        "stop" -> listener?.onStop(); "next" -> listener?.onNext(); "eject" -> listener?.onEject()
                        "shuffle" -> listener?.onShuffle(); "repeat" -> listener?.onRepeat()
                        "eq" -> listener?.onEq(); "pl" -> listener?.onPlaylist()
                        "time" -> showRemaining = !showRemaining
                        "title", "titlebar" -> listener?.onTitleTap()
                    }
                }
                pressed = null; arrastre.cancelar(); dragVol = -1f; dragBal = -2f
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { pressed = null; arrastre.cancelar(); dragVol = -1f; dragBal = -2f; invalidate() }
        }
        return true
    }

    companion object {
        const val W = 275
        const val H = 116

        private fun ZonasTactiles.Zona.aArreglo() = intArrayOf(x, y, ancho, alto)

        private data class Btn(val id: String, val sx: Int, val w: Int, val dx: Int)
        private val BUTTONS = listOf(
            Btn("prev", 0, 23, 16), Btn("play", 23, 23, 39), Btn("pause", 46, 23, 62),
            Btn("stop", 69, 23, 85), Btn("next", 92, 22, 108),
        )

        // Zonas táctiles: x, y, ancho, alto (en píxeles del skin). Un poco más altas que el dibujo,
        // porque un dedo es más grande que un puntero.
        private val HITS = listOf(
            "prev" to intArrayOf(16, 84, 23, 26), "play" to intArrayOf(39, 84, 23, 26),
            "pause" to intArrayOf(62, 84, 23, 26), "stop" to intArrayOf(85, 84, 23, 26),
            "next" to intArrayOf(108, 84, 22, 26), "eject" to intArrayOf(136, 84, 22, 26),
            "shuffle" to intArrayOf(164, 84, 46, 26), "repeat" to intArrayOf(210, 84, 28, 26),
            "pos" to intArrayOf(10, 68, 260, 16),
            "volume" to intArrayOf(104, 54, 72, 16), "balance" to intArrayOf(176, 54, 42, 16), "eq" to ZonasTactiles.EQ.aArreglo(), "pl" to ZonasTactiles.PL.aArreglo(),
            "time" to intArrayOf(36, 22, 70, 20), "title" to intArrayOf(108, 20, 160, 16),
            "titlebar" to intArrayOf(0, 0, 275, 16),
        )

        private val FONT: Map<Char, Pair<Int, Int>> = HashMap<Char, Pair<Int, Int>>().apply {
            "abcdefghijklmnopqrstuvwxyz\"@".forEachIndexed { i, c -> put(c, 0 to i) }
            put(' ', 0 to 30)
            "0123456789".forEachIndexed { i, c -> put(c, 1 to i) }
            val row1 = mapOf('…' to 10, '.' to 11, ':' to 12, '(' to 13, ')' to 14, '-' to 15, '\'' to 16, '!' to 17,
                '_' to 18, '+' to 19, '\\' to 20, '/' to 21, '[' to 22, ']' to 23, '^' to 24, '&' to 25, '%' to 26,
                ',' to 27, '=' to 28, '$' to 29, '#' to 30, '<' to 22, '>' to 23, '{' to 22, '}' to 23)
            row1.forEach { (c, i) -> put(c, 1 to i) }
            put('?', 2 to 3); put('*', 2 to 4)
            // Acentos: se dibujan sin acento
            "áàäâ".forEach { put(it, 0 to 0) }; "éèëê".forEach { put(it, 0 to 4) }
            "íìïî".forEach { put(it, 0 to 8) }; "óòöô".forEach { put(it, 0 to 14) }
            "úùüû".forEach { put(it, 0 to 20) }; put('ñ', 0 to 13)
        }
    }
}
