package mx.isma.winampbolsillo

import kotlin.math.abs

/**
 * Lógica pura de la atenuación del temporizador de sueño (AUD-08), probable en JVM. SleepTimer la usa de verdad.
 *
 * Opera SOLO sobre el volumen interno del reproductor (0..1), no sobre el volumen del sistema (teclas de hardware /
 * stream de Android, que gestiona el propio Android).
 *
 * Modelo: el deslizante del usuario fija la **base**. Durante la atenuación, el volumen activo es `base × razón`, donde
 * `razón = restante/FADE`. Si el usuario mueve el volumen a media atenuación, la base se actualiza y los pasos
 * siguientes escalan desde la **nueva** base; al cancelar o terminar se restaura esa base (la última intención del
 * usuario). Así el ajuste más reciente se respeta durante la sesión, y como MainActivity.onVolume ya persiste ese
 * mismo valor, también tras reiniciar.
 *
 * Distinguir la intención del usuario del propio eco del fade: cada paso registra el valor que escribe
 * (`ultimoAplicado`); un cambio observado igual a ese valor es el eco del fade y se ignora; cualquier otro es del
 * usuario y actualiza la base. No depende de banderas con temporización, que fallan ante la entrega asíncrona de
 * callbacks de Media3.
 */
class ControlFade(private val fadeMs: Long) {
    var base: Float = 1f
        private set
    var atenuando: Boolean = false
        private set
    private var ultimoAplicado: Float = Float.NaN

    /** Comienza la atenuación tomando el volumen actual como base. */
    fun iniciar(volumenActual: Float) {
        base = valido(volumenActual)
        atenuando = true
        ultimoAplicado = Float.NaN
    }

    /** Volumen a aplicar ahora según el tiempo restante; se registra como escrito por el fade (para ignorar su eco). */
    fun volumenPaso(restanteMs: Long): Float {
        val razon = (restanteMs.toFloat() / fadeMs).coerceIn(0f, 1f)
        val v = valido(base * razon)
        ultimoAplicado = v
        return v
    }

    /**
     * Procesa un cambio de volumen observado. Devuelve true si fue del usuario (actualizó la base) y false si fue el
     * eco del propio fade. Un cambio del usuario que coincida exactamente con el último valor del fade se trata como
     * eco (su valor ya es el activo; la base no cambia): caso límite documentado y benigno.
     */
    fun observarCambio(v: Float): Boolean {
        if (atenuando && !ultimoAplicado.isNaN() && abs(v - ultimoAplicado) < 1e-6f) return false
        base = valido(v)
        return true
    }

    /** Volumen a restaurar al cancelar o terminar: la última intención del usuario. */
    fun volumenRestaurar(): Float = base

    fun terminar() {
        atenuando = false
        ultimoAplicado = Float.NaN
    }

    private fun valido(v: Float): Float = if (v.isNaN() || v.isInfinite()) 1f else v.coerceIn(0f, 1f)
}
