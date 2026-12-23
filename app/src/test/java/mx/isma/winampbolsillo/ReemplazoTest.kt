package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reemplazo recuperable (lógica pura con operaciones inyectadas). Prueba el fallo en CADA paso (escritura, reemplazo),
 * el orden, las excepciones y la recuperación de temporales huérfanos. El original nunca se toca antes del rename
 * atómico, así que "preservar el original" = no renombrar si falla antes, y limpiar el temporal siempre que algo falle.
 */
class ReemplazoTest {

    @Test fun exito_cuando_escritura_y_reemplazo_funcionan() {
        var limpio = false
        val ok = Reemplazo.reemplazar(
            escribirTemporal = { true },
            renombrarAtomico = { true },
            limpiarTemporal = { limpio = true }
        )
        assertTrue(ok)
        assertFalse("en éxito no se limpia el temporal (ya es el destino)", limpio)
    }

    @Test fun fallo_de_escritura_no_renombra_y_limpia() {
        var renombrado = false
        var limpio = false
        val ok = Reemplazo.reemplazar(
            escribirTemporal = { false },
            renombrarAtomico = { renombrado = true; true },
            limpiarTemporal = { limpio = true }
        )
        assertFalse(ok)
        assertFalse("si falla la escritura NO se debe renombrar (destino intacto)", renombrado)
        assertTrue("el temporal se limpia", limpio)
    }

    @Test fun fallo_de_reemplazo_limpia_y_preserva_destino() {
        var escrito = false
        var limpio = false
        val ok = Reemplazo.reemplazar(
            escribirTemporal = { escrito = true; true },
            renombrarAtomico = { false },               // el rename falla → destino original intacto
            limpiarTemporal = { limpio = true }
        )
        assertFalse(ok)
        assertTrue(escrito)
        assertTrue("el temporal se limpia tras un reemplazo fallido", limpio)
    }

    @Test fun orden_escribir_antes_de_renombrar() {
        val pasos = mutableListOf<String>()
        Reemplazo.reemplazar(
            escribirTemporal = { pasos += "escribir"; true },
            renombrarAtomico = { pasos += "renombrar"; true },
            limpiarTemporal = { pasos += "limpiar" }
        )
        assertEquals(listOf("escribir", "renombrar"), pasos)
    }

    @Test fun excepcion_en_escritura_se_trata_como_fallo_y_limpia() {
        var limpio = false
        val ok = Reemplazo.reemplazar(
            escribirTemporal = { throw java.io.IOException("disco lleno") },
            renombrarAtomico = { true },
            limpiarTemporal = { limpio = true }
        )
        assertFalse(ok)
        assertTrue(limpio)
    }

    @Test fun excepcion_en_reemplazo_se_trata_como_fallo_y_limpia() {
        var limpio = false
        val ok = Reemplazo.reemplazar(
            escribirTemporal = { true },
            renombrarAtomico = { throw java.io.IOException("rename interrumpido") },
            limpiarTemporal = { limpio = true }
        )
        assertFalse(ok)
        assertTrue(limpio)
    }

    @Test fun recupera_borra_cada_temporal_huerfano() {
        val borrados = mutableListOf<String>()
        Reemplazo.recuperar(
            temporalesHuerfanos = { listOf("a.wsz.tmp", "b.wsz.tmp") },
            borrar = { borrados += it }
        )
        assertEquals(listOf("a.wsz.tmp", "b.wsz.tmp"), borrados)
    }

    @Test fun recupera_tolera_errores_y_lista_vacia() {
        // Una lista vacía no hace nada; un borrado que falla no detiene a los demás.
        var noCrash = true
        Reemplazo.recuperar(temporalesHuerfanos = { emptyList() }, borrar = { noCrash = false })
        assertTrue(noCrash)
        val borrados = mutableListOf<String>()
        Reemplazo.recuperar(
            temporalesHuerfanos = { listOf("x.wsz.tmp", "y.wsz.tmp") },
            borrar = { if (it == "x.wsz.tmp") throw RuntimeException("ocupado") else borrados += it }
        )
        assertEquals(listOf("y.wsz.tmp"), borrados)   // sigue con el resto pese al fallo
    }
}
