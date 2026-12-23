package mx.isma.winampbolsillo

import android.content.Context
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceHolder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/** Pantalla de MilkDrop: projectM dibujando sobre OpenGL ES 3 con el audio de AudioTap. */
class VisualizerView(
    context: Context,
    private val library: PresetLibrary,
    private val texturePath: String,
    private val onPresetChanged: (index: Int) -> Unit,
    private val onRecovered: () -> Unit = {},
) : GLSurfaceView(context) {

    @Volatile private var handle = 0L
    private val pcm = ShortArray(4096)
    /** "Reacción al ritmo" (Ajustes): exagera golpes y huecos solo para MilkDrop. */
    val boost = BeatBoost()
    @Volatile private var pendingPreset = -1
    @Volatile private var pendingSmooth = true
    @Volatile var presetSeconds = 25.0
        set(v) { field = v; queueEvent { if (handle != 0L) ProjectM.nSetPresetDuration(handle, v) } }
    @Volatile var hardCuts = PrefHardCuts.DEFECTO
        set(v) { field = v; queueEvent { if (handle != 0L) ProjectM.nSetHardCuts(handle, v) } }
    @Volatile var locked = false
        set(v) { field = v; queueEvent { if (handle != 0L) ProjectM.nSetLocked(handle, v) } }

    /**
     * Calidad: resolución interna (fracción de la pantalla) y cuadros por segundo.
     * La pantalla del celular es de 120 Hz; MilkDrop original corría a 30–60 cps en ventanas pequeñas.
     */
    // La malla es la rejilla de puntos donde se calculan las ecuaciones del preset en el procesador:
    // de 64×48 (3,072 puntos) a 48×32 (1,536) la mitad del trabajo, casi sin diferencia visible.
    // Versión para usuarios: solo dos niveles. Ultra = lo máximo que probamos estable en el POCO X7 Pro
    // (60 cps, malla fina 64×48, 85 % de resolución); Ahorro = lo más ligero, para celulares modestos.
    enum class Quality(val label: String, val scale: Float, val fps: Int, val meshW: Int, val meshH: Int) {
        AHORRO("Ahorro", 0.34f, 30, 32, 24), ALTA("Ultra", 0.85f, 60, 64, 48);

        companion object {
            /** Lee la calidad guardada; valores viejos (NORMAL) o desconocidos pasan a Ultra. */
            fun parse(s: String?): Quality = if (s == AHORRO.name) AHORRO else ALTA
        }
    }

    private data class Tune(val fps: Int, val meshW: Int, val meshH: Int, val scale: Float)

    var quality = Quality.ALTA
        set(v) { if (field != v) Diagnostics.markPause("cambio_de_calidad"); field = v; applyParams() }

    /** Tope de cuadros por segundo del ahorro automático (0 = sin tope). */
    var fpsCap = 0
        set(v) { if (field != v) { Diagnostics.markPause("cambio_tope_fps"); field = v; applyParams() } }

    private val params: Tune
        get() = Tune(quality.fps, quality.meshW, quality.meshH, quality.scale)

    /** Cuadros por segundo con la música sonando, ya con el tope del ahorro automático. */
    val targetFps: Int get() = params.fps.let { if (fpsCap > 0) minOf(it, fpsCap) else it }

    private fun applyParams() {
        applyScale()
        applyFrameRate()
        val p = params
        val f = targetFps
        queueEvent { if (handle != 0L) ProjectM.nSetQuality(handle, p.meshW, p.meshH, f) }
    }

    // ---------- Medidas (para el registro de diagnóstico) ----------
    /** Tiempo del procesador por cuadro (ms), cuadro completo con la gráfica (ms) y cuadros por segundo reales. */
    @Volatile var statCpuMs = 0f
        private set
    @Volatile var statFrameMs = 0f
        private set
    @Volatile var statFps = 0f
        private set
    /** Cambios de preset: último, promedio y peor tiempo de carga (ms). */
    @Volatile var statLoadLastMs = 0f
        private set
    @Volatile var statLoadAvgMs = 0f
        private set
    @Volatile var statLoadMaxMs = 0f
        private set
    private var loadCount = 0

    /** false cuando MilkDrop está tapado (lista abierta) o la app no se ve: no se dibuja nada. */
    var active = true
        set(v) { if (field != v) Diagnostics.markPause(if (v) "visual_activado" else "visual_desactivado"); field = v; if (v) startLoop() }

    /** Con la música en pausa, MilkDrop se mueve a pocos cuadros por segundo. */
    var playing = true
        set(v) { if (field != v) { Diagnostics.markPause("cambio_reproduccion"); field = v; applyFrameRate() } }

    private var looping = false
    private var lastFrameNs = 0L
    @Volatile private var drawnFrames = 0L
    private var lastDrawnSeen = 0L
    private var lastDrawnChangeMs = 0L

    /**
     * El reloj de la pantalla late 120 veces por segundo. En lugar de despertar al procesador en
     * cada latido para decidir si toca dibujar, se pide el siguiente aviso justo antes del cuadro.
     */
    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!active || !isAttachedToWindow) { looping = false; return }
            val fps = if (playing) targetFps else 5
            val interval = 1_000_000_000L / fps
            if (frameTimeNanos - lastFrameNs >= interval - 2_000_000L) {
                lastFrameNs = frameTimeNanos
                requestRender()
            }
            checkGlThreadAlive()
            val delayMs = ((interval - (System.nanoTime() - lastFrameNs)) / 1_000_000L - 6).coerceAtLeast(0)
            Choreographer.getInstance().postFrameCallbackDelayed(this, delayMs)
        }
    }

    /** Si se le piden cuadros al hilo de OpenGL y no dibuja ninguno en 3 s, se le despierta. */
    private fun checkGlThreadAlive() {
        if (paused) return
        val now = SystemClock.uptimeMillis()
        val d = drawnFrames
        if (d != lastDrawnSeen) { lastDrawnSeen = d; lastDrawnChangeMs = now; return }
        if (lastDrawnChangeMs == 0L) { lastDrawnChangeMs = now; return }
        if (now - lastDrawnChangeMs > 3000) {
            Log.w(TAG, "El hilo de MilkDrop no dibujó en 3 s; se reanuda")
            Diagnostics.event("hilo_gl_reanudado", "sin dibujar 3 s")
            lastDrawnChangeMs = now
            super.onResume()
            requestRender()
        }
    }

    /**
     * Le dice a Android a cuántos cuadros por segundo dibuja MilkDrop. Con eso la pantalla puede
     * bajar de 120 Hz a 60 Hz (o menos) mientras se ve el visual, lo que ahorra batería.
     */
    private fun applyFrameRate() {
        if (Build.VERSION.SDK_INT < 30) return
        val s = holder.surface ?: return
        if (!s.isValid) return
        val fps = if (playing) targetFps.toFloat() else 30f
        runCatching { s.setFrameRate(fps, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT) }
    }

    private fun startLoop() {
        if (looping || !active) return
        looping = true
        lastDrawnChangeMs = 0L
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun applyScale() {
        if (width > 0 && height > 0) {
            val sc = params.scale
            holder.setFixedSize((width * sc).toInt().coerceAtLeast(64), (height * sc).toInt().coerceAtLeast(64))
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        applyScale()
    }

    private var paused = false
    override fun onPause() { Diagnostics.markPause("vista_en_pausa"); paused = true; super.onPause() }
    override fun onResume() { Diagnostics.markPause("vista_reanudada"); paused = false; super.onResume(); startLoop() }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); startLoop() }

    init {
        holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(h: SurfaceHolder) { applyFrameRate() }
            override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) { applyFrameRate() }
            override fun surfaceDestroyed(h: SurfaceHolder) { Diagnostics.markPause("superficie_destruida") }
        })
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 0, 0) // MilkDrop no usa profundidad: menos memoria por cuadro
        preserveEGLContextOnPause = true
        setRenderer(Renderer())
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun next() = request(library.next(), smooth = true)
    fun previous() = request(library.previous(), smooth = true)
    fun select(i: Int) = request(library.select(i), smooth = true)

    private fun request(i: Int, smooth: Boolean) {
        if (i < 0) return
        pendingSmooth = smooth
        pendingPreset = i
    }

    private fun loadOnGlThread(i: Int, smooth: Boolean) {
        val t0 = System.nanoTime()
        val data = library.read(i) ?: return
        val tRead = System.nanoTime()
        ProjectM.nLoadPreset(handle, data, smooth)
        // Cuánto se detuvo el dibujo por cargar el preset (lectura + análisis + shaders)
        val ms = (System.nanoTime() - t0) / 1e6f
        if (Diagnostics.on) Diagnostics.presetLoad(library.nameOf(i), (tRead - t0) / 1e6f, (System.nanoTime() - tRead) / 1e6f)
        loadCount++
        statLoadLastMs = ms
        statLoadAvgMs += (ms - statLoadAvgMs) / minOf(loadCount, 20)
        if (ms > statLoadMaxMs) statLoadMaxMs = ms
        if (ms > 150) Log.i(TAG, "Preset lento: ${"%.0f".format(ms)} ms · ${library.nameOf(i)}")
        post { onPresetChanged(i) }
    }

    private fun createProjectM(width: Int, height: Int) {
        handle = ProjectM.nCreate(width, height, texturePath)
        ProjectM.nSetPresetDuration(handle, presetSeconds)
        params.let { ProjectM.nSetQuality(handle, it.meshW, it.meshH, targetFps) }
        ProjectM.nSetHardCuts(handle, hardCuts)
        ProjectM.nSetLocked(handle, locked)
    }

    private inner class Renderer : GLSurfaceView.Renderer {
        private var statFrames = 0
        private var fpsWindowStart = 0L
        private var fpsWindowFrames = 0
        private var surfW = 0
        private var surfH = 0

        // Detector de imagen congelada: cada segundo se miran 9 puntos de la imagen. Si con música
        // sonando no cambian en 8 s, projectM se trabó (pasa con algunos presets) y se reinicia solo.
        private val px: ByteBuffer = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder())
        private var frameNo = 0
        private var lastSig = 0L
        private var sameSinceNs = 0L
        private var lastLoudNs = 0L

        private fun imageSignature(): Long {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            var sig = 17L
            for (k in 0 until 9) {
                val x = surfW * (1 + k % 3) / 4
                val y = surfH * (1 + k / 3) / 4
                px.clear()
                GLES30.glReadPixels(x, y, 1, 1, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, px)
                sig = sig * 31 + px.getInt(0)
            }
            return sig
        }

        private fun watchdog(pcmFrames: Int) {
            val now = System.nanoTime()
            if (pcmFrames > 0) {
                var peak = 0
                val n = pcmFrames * AudioTap.channels
                var i = 0
                while (i < n) { val a = kotlin.math.abs(pcm[i].toInt()); if (a > peak) peak = a; i += 7 }
                if (peak > 800) lastLoudNs = now
            }
            if (++frameNo % 30 != 0 || surfW <= 0) return
            val sig = imageSignature()
            if (sig != lastSig || sameSinceNs == 0L) { lastSig = sig; sameSinceNs = now; return }
            val loud = now - lastLoudNs < 1_500_000_000L
            if (playing && loud && now - sameSinceNs > 8_000_000_000L) {
                Log.w(TAG, "Imagen congelada 8 s con música sonando (preset ${library.current}); reiniciando projectM")
                Diagnostics.event("watchdog_reinicio_projectm", "preset=${library.nameOf(library.current)} congelado 8 s con música")
                ProjectM.nDestroy(handle)
                createProjectM(surfW, surfH)
                val again = if (locked && library.current >= 0) library.current else library.next()
                loadOnGlThread(again, smooth = false)
                sameSinceNs = now
                post { onRecovered() }
            }
        }

        override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
            // Si Android perdió el contexto OpenGL, se rehace projectM desde cero.
            if (handle != 0L) {
                ProjectM.nDestroy(handle)
                handle = 0L
            }
        }

        override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
            GLES30.glViewport(0, 0, width, height)
            surfW = width; surfH = height
            sameSinceNs = 0L
            if (handle == 0L) {
                createProjectM(width, height)
                val start = if (library.current >= 0) library.current else library.next()
                if (start >= 0) loadOnGlThread(start, smooth = false)
            } else {
                ProjectM.nResize(handle, width, height)
            }
        }

        override fun onDrawFrame(gl: GL10?) {
            val h = handle
            if (h == 0L) return

            val p = pendingPreset
            if (p >= 0) {
                pendingPreset = -1
                loadOnGlThread(p, pendingSmooth)
            }

            when (ProjectM.nTakeSwitchRequest(h)) {
                1 -> if (!locked) loadOnGlThread(library.next(), smooth = true)
                2 -> if (!locked) loadOnGlThread(library.next(), smooth = false)
                3 -> loadOnGlThread(library.next(), smooth = false) // preset roto: saltar
            }

            val frames = AudioTap.drain(pcm)
            if (frames > 0) {
                boost.process(pcm, frames, AudioTap.channels, AudioTap.sampleRate)
                ProjectM.nAddPcm(h, pcm, frames, AudioTap.channels)
            }

            val t0 = System.nanoTime()
            ProjectM.nRender(handle)
            val cpu = (System.nanoTime() - t0) / 1e6f
            statCpuMs += (cpu - statCpuMs) * 0.05f
            // Cada 2 s se espera a que la gráfica termine, para medir el cuadro completo
            if (++statFrames % 120 == 0) {
                GLES30.glFinish()
                statFrameMs = (System.nanoTime() - t0) / 1e6f
                Diagnostics.glFrame(statFrameMs)
            }
            val now = System.nanoTime()
            if (Diagnostics.on) {
                val isPlaying = playing
                Diagnostics.frame(now, cpu, 1000f / (if (isPlaying) targetFps else 5), isPlaying)
            }
            if (fpsWindowStart == 0L) fpsWindowStart = now
            fpsWindowFrames++
            if (now - fpsWindowStart >= 1_000_000_000L) {
                statFps = fpsWindowFrames * 1e9f / (now - fpsWindowStart)
                Diagnostics.fps(statFps, playing)
                fpsWindowStart = now; fpsWindowFrames = 0
            }
            drawnFrames++
            watchdog(frames)
        }
    }

    companion object { private const val TAG = "MilkDrop" }
}
