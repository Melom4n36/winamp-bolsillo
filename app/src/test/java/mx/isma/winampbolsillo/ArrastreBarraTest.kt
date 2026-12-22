package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Gesto de la barra de posición (lógica pura): inicio por zona, alcance de ambos extremos al arrastrar, cancelación y
 * soltar. La conversión de coordenadas se prueba en GeometriaBarraTest.
 */
class ArrastreBarraTest {

    private val estandar = "Purple Glow"
    private val mf = "music-forever"

    @Test fun no_inicia_al_tocar_fuera_de_la_pista() {
        val a = ArrastreBarra()
        // Music Forever: tocar el panel gris (x50) NO inicia el gesto → no hay fracción, no se buscará.
        assertFalse(a.inicio(mf, 50f, 74f))
        assertFalse(a.arrastrando)
        assertEquals(-1f, a.fraccion, 0f)
        // Fuera de la banda vertical tampoco.
        assertFalse(a.inicio(mf, 120f, 95f))
    }

    @Test fun inicia_sobre_la_pista_y_fija_la_fraccion() {
        val a = ArrastreBarra()
        assertTrue(a.inicio(mf, 120f, 74f))
        assertTrue(a.arrastrando)
        assertEquals(GeometriaBarra.fraccionDeToque(mf, 120f), a.fraccion, 1e-6f)
    }

    @Test fun una_vez_iniciado_el_arrastre_alcanza_ambos_extremos() {
        val a = ArrastreBarra()
        assertTrue(a.inicio(mf, 150f, 74f))
        // Arrastrar muy a la izquierda (fuera de la pista) llega al inicio…
        a.mover(mf, 0f); assertEquals(0f, a.fraccion, 0f)
        // …y muy a la derecha, al final. El movimiento no re-exige la zona.
        a.mover(mf, 999f); assertEquals(1f, a.fraccion, 0f)
    }

    @Test fun soltar_devuelve_la_fraccion_y_termina_el_gesto() {
        val a = ArrastreBarra()
        a.inicio(estandar, 130f, 74f)
        val f = a.soltar()
        assertEquals(GeometriaBarra.fraccionDeToque(estandar, 130f), f, 1e-6f)
        assertFalse(a.arrastrando)
        assertEquals(-1f, a.fraccion, 0f)
        // Soltar sin arrastre devuelve -1 (no busca).
        assertEquals(-1f, ArrastreBarra().soltar(), 0f)
    }

    @Test fun cancelar_descarta_sin_buscar() {
        val a = ArrastreBarra()
        a.inicio(estandar, 130f, 74f)
        assertTrue(a.arrastrando)
        a.cancelar()
        assertFalse(a.arrastrando)
        assertEquals(-1f, a.fraccion, 0f)
    }

    @Test fun skin_estandar_inicia_en_casi_toda_la_barra() {
        val a = ArrastreBarra()
        assertTrue(a.inicio(estandar, 15f, 74f))   // zona genérica 10..270
        assertFalse(ArrastreBarra().inicio(estandar, 5f, 74f))  // antes del margen izquierdo
    }
}
