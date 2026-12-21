package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Orden de selección de skins: prevalece la última elegida aunque las cargas terminen en orden inverso (ADD-04). */
class SkinSwitchTest {

    @Test fun esActual_solo_para_la_ultima_seleccion() {
        val s = SkinSwitch()
        val a = s.begin()
        assertTrue(s.esActual(a))
        val b = s.begin()
        assertFalse("A quedó obsoleta al elegir B", s.esActual(a))
        assertTrue(s.esActual(b))
    }

    @Test fun cargas_en_orden_inverso_gana_la_ultima_elegida() {
        // Elijo A y luego B. Aunque A termine de cargar DESPUÉS de B, A se descarta y prevalece B.
        val s = SkinSwitch()
        val a = s.begin()
        val b = s.begin()
        // B termina primero y se aplica:
        assertEquals(SkinSwitch.Accion.APLICAR, SkinSwitch.decidir(s.esActual(b), true))
        // A termina después: es obsoleta → se descarta (no pisa a B ni cambia la preferencia).
        assertEquals(SkinSwitch.Accion.DESCARTAR_OBSOLETA, SkinSwitch.decidir(s.esActual(a), true))
    }

    @Test fun carga_fallida_de_la_ultima_se_reporta_y_conserva_lo_anterior() {
        val s = SkinSwitch()
        val b = s.begin()
        assertEquals(SkinSwitch.Accion.REPORTAR_FALLO, SkinSwitch.decidir(s.esActual(b), false))
    }

    @Test fun una_obsoleta_que_falla_se_descarta_sin_avisar() {
        val s = SkinSwitch()
        val a = s.begin()
        s.begin()   // B reemplaza a A
        assertEquals(SkinSwitch.Accion.DESCARTAR_OBSOLETA, SkinSwitch.decidir(s.esActual(a), false))
    }
}
