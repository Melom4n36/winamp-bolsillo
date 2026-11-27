// Puente JNI entre Kotlin y libprojectM.
// Todas las llamadas (salvo addPcm) ocurren en el hilo de OpenGL del GLSurfaceView.
#include <jni.h>
#include <atomic>
#include <cstdlib>
#include <string>
#include <android/log.h>
#include <projectM-4/projectM.h>

#define TAG "pmbridge"
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, TAG, __VA_ARGS__)

namespace {
struct Ctx {
    projectm_handle pm = nullptr;
    // 0 = nada, 1 = cambio suave pedido, 2 = corte duro por golpe de bajo
    std::atomic<int> switchRequest{0};
    std::atomic<int> failed{0};
};

void onSwitchRequested(bool hardCut, void* user) {
    static_cast<Ctx*>(user)->switchRequest.store(hardCut ? 2 : 1);
}

void onSwitchFailed(const char* /*file*/, const char* message, void* user) {
    LOGW("preset falló: %s", message ? message : "?");
    static_cast<Ctx*>(user)->failed.store(1);
}

inline Ctx* ctx(jlong h) { return reinterpret_cast<Ctx*>(h); }
}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_mx_isma_winampbolsillo_ProjectM_nCreate(JNIEnv* env, jclass, jint w, jint h, jstring texturePath) {
    projectm_handle pm = projectm_create();
    if (!pm) return 0;
    auto* c = new Ctx();
    c->pm = pm;
    projectm_set_window_size(pm, (size_t) w, (size_t) h);
    projectm_set_fps(pm, 30);
    projectm_set_mesh_size(pm, 48, 32);
    projectm_set_aspect_correction(pm, true);
    projectm_set_soft_cut_duration(pm, 3.0);
    projectm_set_preset_duration(pm, 25.0);
    projectm_set_hard_cut_enabled(pm, false);
    projectm_set_hard_cut_duration(pm, 20.0);
    projectm_set_beat_sensitivity(pm, 1.0f);
    if (texturePath) {
        const char* p = env->GetStringUTFChars(texturePath, nullptr);
        const char* paths[1] = {p};
        projectm_set_texture_search_paths(pm, paths, 1);
        env->ReleaseStringUTFChars(texturePath, p);
    }
    projectm_set_preset_switch_requested_event_callback(pm, onSwitchRequested, c);
    projectm_set_preset_switch_failed_event_callback(pm, onSwitchFailed, c);
    return reinterpret_cast<jlong>(c);
}

JNIEXPORT void JNICALL
Java_mx_isma_winampbolsillo_ProjectM_nDestroy(JNIEnv*, jclass, jlong h) {
    Ctx* c = ctx(h);
    if (!c) return;
    if (c->pm) projectm_destroy(c->pm);
    delete c;
}

JNIEXPORT void JNICALL
Java_mx_isma_winampbolsillo_ProjectM_nResize(JNIEnv*, jclass, jlong h, jint w, jint hgt) {
    if (Ctx* c = ctx(h)) projectm_set_window_size(c->pm, (size_t) w, (size_t) hgt);
}

JNIEXPORT void JNICALL
Java_mx_isma_winampbolsillo_ProjectM_nRender(JNIEnv*, jclass, jlong h) {
    if (Ctx* c = ctx(h)) projectm_opengl_render_frame(c->pm);
}

JNIEXPORT void JNICALL
Java_mx_isma_winampbolsillo_ProjectM_nAddPcm(JNIEnv* env, jclass, jlong h, jshortArray data, jint frames, jint channels) {
    Ctx* c = ctx(h);
    if (!c || frames <= 0) return;
    jshort* s = env->GetShortArrayElements(data, nullptr);
    projectm_pcm_add_int16(c->pm, reinterpret_cast<const int16_t*>(s), (unsigned) frames,
                           channels >= 2 ? PROJECTM_STEREO : PROJECTM_MONO);
    env->ReleaseShortArrayElements(data, s, JNI_ABORT);
}

JNIEXPORT void JNICALL
Java_mx_isma_winampbolsillo_ProjectM_nLoadPreset(JNIEnv* env, jclass, jlong h, jstring data, jboolean smooth) {
    Ctx* c = ctx(h);
    if (!c || !data) return;
    const char* d = env->GetStringUTFChars(data, nullptr);
    projectm_load_preset_data(c->pm, d, smooth == JNI_TRUE);
    env->ReleaseStringUTFChars(data, d);
}

JNIEXPORT jint JNICALL
Java_mx_isma_winampbolsillo_ProjectM_nTakeSwitchRequest(JNIEnv*, jclass, jlong h) {
    Ctx* c = ctx(h);
    if (!c) return 0;
    if (c->failed.exchange(0)) return 3;
    return c->switchRequest.exchange(0);
}

JNIEXPORT void JNICALL
Java_mx_isma_winampbolsillo_ProjectM_nSetPresetDuration(JNIEnv*, jclass, jlong h, jdouble seconds) {
    if (Ctx* c = ctx(h)) projectm_set_preset_duration(c->pm, seconds);
}

JNIEXPORT void JNICALL
Java_mx_isma_winampbolsillo_ProjectM_nSetHardCuts(JNIEnv*, jclass, jlong h, jboolean on) {
    if (Ctx* c = ctx(h)) projectm_set_hard_cut_enabled(c->pm, on == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_mx_isma_winampbolsillo_ProjectM_nSetLocked(JNIEnv*, jclass, jlong h, jboolean on) {
    if (Ctx* c = ctx(h)) projectm_set_preset_locked(c->pm, on == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_mx_isma_winampbolsillo_ProjectM_nSetQuality(JNIEnv*, jclass, jlong h, jint meshW, jint meshH, jint fps) {
    if (Ctx* c = ctx(h)) {
        projectm_set_mesh_size(c->pm, (size_t) meshW, (size_t) meshH);
        projectm_set_fps(c->pm, fps);
    }
}

// Solo para comprobar el reporte de cierres nativos (Ajustes → Pruebas): termina la app como lo
// haría una falla real dentro de MilkDrop.
JNIEXPORT void JNICALL
Java_mx_isma_winampbolsillo_ProjectM_nCrashForTest(JNIEnv*, jclass) {
    LOGW("Cierre de prueba pedido desde Ajustes");
    abort();
}

}  // extern "C"
