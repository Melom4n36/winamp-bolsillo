package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Preferencia "Cortes al ritmo": por defecto true cuando no hay preferencia guardada; respeta un valor guardado,
 * incluido un false explícito. Modela getBoolean(CLAVE, DEFECTO) que usan Ajustes, la pantalla principal y el visor.
 */
class PrefHardCutsTest {

    @Test fun sin_preferencia_guardada_es_true() {
        assertTrue(PrefHardCuts.DEFECTO)
        assertEquals(true, PrefHardCuts.efectivo(guardada = false, valor = false))
        assertEquals(true, PrefHardCuts.efectivo(guardada = false, valor = true))
    }

    @Test fun guardado_true_se_respeta() {
        assertEquals(true, PrefHardCuts.efectivo(guardada = true, valor = true))
    }

    @Test fun guardado_false_se_respeta() {
        assertEquals(false, PrefHardCuts.efectivo(guardada = true, valor = false))
    }

    @Test fun la_clave_es_la_esperada() {
        assertEquals("hardCuts", PrefHardCuts.CLAVE)
    }
}
