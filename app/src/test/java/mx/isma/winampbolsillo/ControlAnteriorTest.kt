package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Test

/** Regla combinada del botón «anterior» (lógica pura; el seek y el estado play/pausa se prueban a mano en el teléfono). */
class ControlAnteriorTest {
    private fun d(hay: Boolean, pos: Long, anterior: Boolean) = ControlAnterior.decidir(hay, pos, anterior)

    @Test fun sin_canciones_no_hace_nada() {
        assertEquals(AccionAnterior.NADA, d(false, 0, false))
        assertEquals(AccionAnterior.NADA, d(false, 10_000, true))   // aunque los demás datos parezcan válidos
    }

    @Test fun pasado_el_umbral_reinicia_la_actual() {
        assertEquals(AccionAnterior.REINICIAR, d(true, 3001, true))
        assertEquals(AccionAnterior.REINICIAR, d(true, 10_000, true))
    }

    @Test fun dentro_del_umbral_con_anterior_va_a_la_anterior() {
        assertEquals(AccionAnterior.ANTERIOR, d(true, 0, true))
        assertEquals(AccionAnterior.ANTERIOR, d(true, 2999, true))
    }

    @Test fun justo_en_el_umbral_cuenta_como_dentro_y_va_a_la_anterior() {
        // "3.000 ms o menos → anterior"; "más de 3.000 → reinicia". El límite exacto va a ANTERIOR.
        assertEquals(AccionAnterior.ANTERIOR, d(true, 3000, true))
    }

    @Test fun sin_anterior_siempre_reinicia_este_la_posicion_que_sea() {
        assertEquals(AccionAnterior.REINICIAR, d(true, 0, false))      // primera canción, recién empezada
        assertEquals(AccionAnterior.REINICIAR, d(true, 1500, false))
        assertEquals(AccionAnterior.REINICIAR, d(true, 9000, false))
    }

    @Test fun el_umbral_es_configurable_para_igualar_al_del_reproductor() {
        // La notificación usa el maxSeekToPreviousPositionMs del ExoPlayer; si algún día cambia, esta regla lo acompaña.
        assertEquals(AccionAnterior.ANTERIOR, ControlAnterior.decidir(true, 4000, true, umbralMs = 5000))
        assertEquals(AccionAnterior.REINICIAR, ControlAnterior.decidir(true, 6000, true, umbralMs = 5000))
        assertEquals(3000L, ControlAnterior.UMBRAL_MS)
    }
}
