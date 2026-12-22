package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * AUD-08 · interacción volumen/temporizador. Modela el diseño de la corrección: el volumen persistido proviene SOLO
 * del deslizante del usuario (MainActivity.onVolume); la atenuación del temporizador mueve el volumen del reproductor
 * por otro camino y NUNCA se persiste. Así, con independencia del orden/temporización de los callbacks de Media3, no
 * puede guardarse un volumen atenuado. El cableado real (onVolume persiste; el fade no) se verifica por lectura; el
 * extremo a extremo queda pendiente en Android.
 */
class SeguidorVolumenTest {
    /** Espejo puro de la regla: `usuario` fija lo persistible (recortado); `atenuacion` se ignora a propósito. */
    private class Seguidor(inicial: Float) {
        var persistible = EstadoReproductor.volumenValido(inicial); private set
        fun usuario(v: Float) { persistible = EstadoReproductor.volumenValido(v) }
        @Suppress("UNUSED_PARAMETER") fun atenuacion(v: Float) { /* el fade no persiste */ }
    }

    @Test fun el_usuario_fija_el_volumen_persistido() {
        val s = Seguidor(1f); s.usuario(0.8f)
        assertEquals(0.8f, s.persistible, 1e-6f)
    }

    @Test fun durante_la_atenuacion_no_se_persiste_el_volumen_bajo() {
        val s = Seguidor(1f); s.usuario(0.8f)
        s.atenuacion(0.6f); s.atenuacion(0.4f); s.atenuacion(0.2f); s.atenuacion(0.02f)
        assertEquals("se conserva el volumen del usuario, no el atenuado", 0.8f, s.persistible, 1e-6f)
    }

    @Test fun un_cambio_del_usuario_durante_la_atenuacion_si_se_respeta() {
        val s = Seguidor(1f); s.usuario(0.8f)
        s.atenuacion(0.5f)        // el fade bajó el volumen vivo
        s.usuario(0.3f)           // pero el usuario movió el deslizante: esa es su intención
        s.atenuacion(0.1f)        // el fade sigue bajando: no cambia lo persistible
        assertEquals(0.3f, s.persistible, 1e-6f)
    }

    @Test fun cancelar_o_terminar_no_persiste_nada_por_su_cuenta() {
        // Al cancelar/terminar, el temporizador restaura el volumen vivo, pero eso no pasa por el deslizante → no persiste.
        val s = Seguidor(1f); s.usuario(0.7f)
        s.atenuacion(0.5f); s.atenuacion(0.25f)
        s.atenuacion(0.7f)        // restauración del volumen al cancelar/terminar (vía fade): se ignora
        assertEquals(0.7f, s.persistible, 1e-6f)
    }

    @Test fun el_reinicio_restaura_un_volumen_del_usuario_valido_nunca_atenuado() {
        val s = Seguidor(1f); s.usuario(0.6f)
        s.atenuacion(0.05f)       // caída por el temporizador justo antes de un reinicio
        // El servicio restaura leyendo lo persistido a través de EstadoReproductor:
        val e = EstadoReproductor.estado(shuffle = false, repeatAll = false, volumen = s.persistible)
        assertEquals(0.6f, e.volumen, 1e-6f)
    }

    @Test fun la_intencion_del_usuario_se_valida_al_persistir() {
        val s = Seguidor(1f)
        s.usuario(Float.NaN); assertEquals(1f, s.persistible, 0f)
        s.usuario(2f); assertEquals(1f, s.persistible, 0f)
        s.usuario(-0.5f); assertEquals(0f, s.persistible, 0f)
    }
}
