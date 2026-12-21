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

    @Test fun una_importacion_anterior_no_pisa_una_seleccion_posterior() {
        // El token de la importación se toma al INICIAR. Si el usuario elige B mientras la importación de A sigue,
        // B es más nueva; al terminar la importación, la aplicación automática de A se descarta (el archivo se conserva).
        val s = SkinSwitch()
        val tokenImport = s.begin()        // inicia importación de A
        val tokenB = s.begin()             // el usuario elige B mientras tanto
        assertEquals(SkinSwitch.Accion.APLICAR, SkinSwitch.decidir(s.esActual(tokenB), true))
        assertEquals(
            SkinSwitch.Accion.DESCARTAR_OBSOLETA,
            SkinSwitch.decidir(s.esActual(tokenImport), true)   // la importación termina después: no pisa a B
        )
    }

    @Test fun una_importacion_sin_seleccion_posterior_si_aplica_su_skin() {
        val s = SkinSwitch()
        val tokenImport = s.begin()        // inicia importación; nadie elige otra cosa después
        assertEquals(SkinSwitch.Accion.APLICAR, SkinSwitch.decidir(s.esActual(tokenImport), true))
    }
}
