package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AUD-08 · atenuación del temporizador. Ejercita la MISMA clase que usa SleepTimer (ControlFade), no un modelo
 * duplicado. FADE = 20 000 ms.
 */
class ControlFadeTest {
    private val FADE = 20_000L
    private fun nuevo() = ControlFade(FADE)

    @Test fun iniciar_toma_el_volumen_actual_como_base() {
        val c = nuevo(); c.iniciar(0.8f)
        assertTrue(c.atenuando)
        assertEquals(0.8f, c.volumenRestaurar(), 1e-6f)
    }

    @Test fun el_paso_escala_la_base_por_el_tiempo_restante() {
        val c = nuevo(); c.iniciar(0.8f)
        assertEquals(0.8f, c.volumenPaso(FADE), 1e-6f)         // razón 1
        assertEquals(0.4f, c.volumenPaso(FADE / 2), 1e-6f)     // razón 0.5
        assertEquals(0f, c.volumenPaso(0), 1e-6f)              // razón 0
    }

    @Test fun ignora_el_eco_del_propio_fade() {
        val c = nuevo(); c.iniciar(0.8f)
        val v = c.volumenPaso(FADE / 2)                         // el fade escribió 0.4
        assertFalse("el eco del fade no cambia la base", c.observarCambio(v))
        assertEquals(0.8f, c.volumenRestaurar(), 1e-6f)
    }

    @Test fun un_cambio_del_usuario_durante_el_fade_actualiza_la_base_y_los_pasos_siguientes() {
        val c = nuevo(); c.iniciar(0.8f)
        c.volumenPaso(FADE / 2)                                 // el fade bajó a 0.4 (eco pendiente)
        assertTrue("cambio del usuario", c.observarCambio(0.3f))
        assertEquals("la base pasa a ser la del usuario", 0.3f, c.volumenRestaurar(), 1e-6f)
        assertEquals("el siguiente paso escala desde la nueva base", 0.15f, c.volumenPaso(FADE / 2), 1e-6f)
    }

    @Test fun al_cancelar_se_restaura_la_ultima_intencion_del_usuario() {
        val c = nuevo(); c.iniciar(0.8f)
        c.volumenPaso(FADE / 2); c.observarCambio(0.3f)
        assertEquals(0.3f, c.volumenRestaurar(), 1e-6f)         // lo que SleepTimer.cancel escribe
        c.terminar(); assertFalse(c.atenuando)
    }

    @Test fun al_terminar_se_restaura_la_ultima_intencion_del_usuario() {
        val c = nuevo(); c.iniciar(0.6f)
        c.volumenPaso(1000)                                     // casi al final, muy bajo
        c.observarCambio(0.9f)                                  // el usuario subió el volumen en pleno fade
        assertEquals("fin del fade restaura 0.9, no la base inicial 0.6", 0.9f, c.volumenRestaurar(), 1e-6f)
    }

    @Test fun tras_reiniciar_la_base_coincide_con_lo_que_se_persiste() {
        // La base tras el cambio del usuario (0.3) es exactamente lo que MainActivity.onVolume persiste; al reiniciar,
        // EstadoReproductor restaura ese mismo valor. Así la última intención se respeta también tras el reinicio.
        val c = nuevo(); c.iniciar(0.8f); c.observarCambio(0.3f)
        val restaurado = EstadoReproductor.estado(false, false, c.volumenRestaurar()).volumen
        assertEquals(0.3f, restaurado, 1e-6f)
    }

    @Test fun un_cambio_sin_atenuar_actualiza_la_base() {
        val c = nuevo()
        assertTrue(c.observarCambio(0.5f))                      // el usuario fija volumen sin temporizador activo
        assertEquals(0.5f, c.volumenRestaurar(), 1e-6f)
    }

    @Test fun la_base_se_valida() {
        val c = nuevo(); c.iniciar(2f)
        assertEquals(1f, c.volumenRestaurar(), 0f)              // recortado
        c.observarCambio(Float.NaN)
        assertEquals(1f, c.volumenRestaurar(), 0f)
    }
}
