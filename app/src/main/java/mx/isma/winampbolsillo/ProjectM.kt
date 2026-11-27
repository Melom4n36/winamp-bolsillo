package mx.isma.winampbolsillo

/** Funciones nativas de libprojectM (ver app/src/main/cpp/pm_jni.cpp). */
object ProjectM {
    init {
        System.loadLibrary("pmbridge")
    }

    @JvmStatic external fun nCreate(width: Int, height: Int, texturePath: String?): Long
    @JvmStatic external fun nDestroy(handle: Long)
    @JvmStatic external fun nResize(handle: Long, width: Int, height: Int)
    @JvmStatic external fun nRender(handle: Long)
    @JvmStatic external fun nCrashForTest()
    @JvmStatic external fun nAddPcm(handle: Long, data: ShortArray, frames: Int, channels: Int)
    @JvmStatic external fun nLoadPreset(handle: Long, data: String, smooth: Boolean)

    /** 0 = nada, 1 = cambio suave, 2 = corte duro (golpe), 3 = el preset falló al cargar. */
    @JvmStatic external fun nTakeSwitchRequest(handle: Long): Int
    @JvmStatic external fun nSetPresetDuration(handle: Long, seconds: Double)
    @JvmStatic external fun nSetHardCuts(handle: Long, enabled: Boolean)
    @JvmStatic external fun nSetLocked(handle: Long, locked: Boolean)
    @JvmStatic external fun nSetQuality(handle: Long, meshW: Int, meshH: Int, fps: Int)
}
