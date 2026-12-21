package mx.isma.winampbolsillo

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BarraProgresoTest {
    @Test fun skin_senalada_usa_guia_aunque_tenga_recursos_completos() {
        assertTrue(BarraProgreso.necesitaGuia("Fallout Pip-Boy 3000 Green v4", true))
        assertTrue(BarraProgreso.necesitaGuia("intolerant3D & loiden - remake", true))
    }

    @Test fun recursos_incompletos_usan_guia_incluso_en_skin_importada() {
        assertTrue(BarraProgreso.necesitaGuia("Mi skin", false))
    }

    @Test fun skin_completa_no_senalada_conserva_su_barra() {
        assertFalse(BarraProgreso.necesitaGuia("Purple Glow", true))
    }
}
