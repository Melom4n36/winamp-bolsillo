package mx.isma.winampbolsillo

import android.content.Context
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.view.Choreographer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/** Pantalla de MilkDrop: projectM dibujando sobre OpenGL ES 3 con el audio de AudioTap. */
class VisualizerView(
    context: Context,
    private val library: PresetLibrary,
    private val texturePath: String,
    private val onPresetChanged: (index: Int) -> Unit,
) : GLSurfaceView(context) {

    @Volatile private var handle = 0L
    private val pcm = ShortArray(4096)
    @Volatile private var pendingPreset = -1
    @Volatile private var pendingSmooth = true
    @Volatile var presetSeconds = 25.0
        set(v) { field = v; queueEvent { if (handle != 0L) ProjectM.nSetPresetDuration(handle, v) } }
    @Volatile var hardCuts = false
        set(v) { field = v; queueEvent { if (handle != 0L) ProjectM.nSetHardCuts(handle, v) } }
    @Volatile var locked = false
        set(v) { field = v; queueEvent { if (handle != 0L) ProjectM.nSetLocked(handle, v) } }

    /**
     * Calidad: resolución interna (fracción de la pantalla) y cuadros por segundo.
     * La pantalla del celular es de 120 Hz; MilkDrop original corría a 30–60 cps en ventanas pequeñas.
     */
    // La malla es la rejilla de puntos donde se calculan las ecuaciones del preset en el procesador:
    // de 64×48 (3,072 puntos) a 48×32 (1,536) la mitad del trabajo, casi sin diferencia visible.
    enum class Quality(val label: String, val scale: Float, val fps: Int, val meshW: Int, val meshH: Int) {
        AHORRO("Ahorro", 0.34f, 30, 32, 24), NORMAL("Normal", 0.5f, 30, 48, 32), ALTA("Alta", 0.75f, 60, 64, 48)
    }

    var quality = Quality.NORMAL
        set(v) {
            field = v
            applyScale()
            queueEvent { if (handle != 0L) ProjectM.nSetQuality(handle, v.meshW, v.meshH, v.fps) }
        }

    /** false cuando MilkDrop está tapado (lista abierta) o la app no se ve: no se dibuja nada. */
    var active = true
        set(v) { field = v; if (v) startLoop() }

    /** Con la música en pausa, MilkDrop se mueve a pocos cuadros por segundo. */
    var playing = true

    private var looping = false
    private var lastFrameNs = 0L
    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!active || !isAttachedToWindow) { looping = false; return }
            val fps = if (playing) quality.fps else 5
            val interval = 1_000_000_000L / fps
            if (frameTimeNanos - lastFrameNs >= interval - 2_000_000L) {
                lastFrameNs = frameTimeNanos
                requestRender()
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun startLoop() {
        if (looping || !active) return
        looping = true
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun applyScale() {
        if (width > 0 && height > 0) {
            holder.setFixedSize((width * quality.scale).toInt().coerceAtLeast(64), (height * quality.scale).toInt().coerceAtLeast(64))
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        applyScale()
    }

    override fun onResume() { super.onResume(); startLoop() }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); startLoop() }

    init {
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
        val data = library.read(i) ?: return
        ProjectM.nLoadPreset(handle, data, smooth)
        post { onPresetChanged(i) }
    }

    private inner class Renderer : GLSurfaceView.Renderer {
        override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
            // Si Android perdió el contexto OpenGL, se rehace projectM desde cero.
            if (handle != 0L) {
                ProjectM.nDestroy(handle)
                handle = 0L
            }
        }

        override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
            GLES30.glViewport(0, 0, width, height)
            if (handle == 0L) {
                handle = ProjectM.nCreate(width, height, texturePath)
                ProjectM.nSetPresetDuration(handle, presetSeconds)
                ProjectM.nSetQuality(handle, quality.meshW, quality.meshH, quality.fps)
                ProjectM.nSetHardCuts(handle, hardCuts)
                ProjectM.nSetLocked(handle, locked)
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
            if (frames > 0) ProjectM.nAddPcm(h, pcm, frames, AudioTap.channels)

            ProjectM.nRender(h)
        }
    }
}
