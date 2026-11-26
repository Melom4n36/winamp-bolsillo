package mx.isma.winampbolsillo

import android.content.Context
import android.opengl.GLES30
import android.opengl.GLSurfaceView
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

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        preserveEGLContextOnPause = true
        setRenderer(Renderer())
        renderMode = RENDERMODE_CONTINUOUSLY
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
