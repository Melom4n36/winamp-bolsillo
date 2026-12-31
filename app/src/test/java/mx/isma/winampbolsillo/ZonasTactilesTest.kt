package mx.isma.winampbolsillo

import mx.isma.winampbolsillo.ZonasTactiles.Zona
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZonasTactilesTest {
    // Copia de las zonas vecinas de MainWindowView.HITS (la barra de posición comparte y=68..70 y tiene prioridad).
    private val vecinas = mapOf(
        "volumen" to Zona(104, 54, 72, 16), "balance" to Zona(176, 54, 42, 16),
        "titulo" to Zona(108, 20, 160, 16), "barra de titulo" to Zona(0, 0, 275, 16),
        "shuffle" to Zona(164, 84, 46, 26), "repeat" to Zona(210, 84, 28, 26),
    )

    @Test fun eq_y_pl_no_se_solapan_ni_invaden_otros_controles() {
        assertFalse(ZonasTactiles.EQ.solapa(ZonasTactiles.PL))
        for ((nombre, z) in vecinas) {
            assertFalse("EQ invade $nombre", ZonasTactiles.EQ.solapa(z))
            assertFalse("PL invade $nombre", ZonasTactiles.PL.solapa(z))
        }
        assertTrue(ZonasTactiles.PL.x + ZonasTactiles.PL.ancho <= 275)
    }

    @Test fun eq_y_pl_cubren_el_dibujo_con_holgura() {
        for ((zona, x) in listOf(ZonasTactiles.EQ to 219, ZonasTactiles.PL to 242)) {
            // Sprite de 23×12 en (x, 58)
            assertTrue(zona.contiene(x.toFloat(), 58f)); assertTrue(zona.contiene(x + 22.9f, 69.9f))
            assertTrue(zona.alto >= 34); assertTrue(zona.ancho >= 24)
        }
        // En un teléfono de 393 dp de ancho, una unidad mide 1.43 dp: 34 unidades son 48 dp de alto.
        assertTrue(ZonasTactiles.EQ.alto * 393f / 275f >= 48f)
    }

    @Test fun botones_del_ecualizador() {
        assertEquals("on", ZonasTactiles.botonEq(27f, 24f))
        assertEquals("on", ZonasTactiles.botonEq(27f, 37.9f)) // rótulo dibujado debajo del botón original
        assertEquals("presets", ZonasTactiles.botonEq(239f, 24f))
        assertEquals("presets", ZonasTactiles.botonEq(239f, 37.9f))
        assertEquals("close", ZonasTactiles.botonEq(260f, 6f))
        assertNull(ZonasTactiles.botonEq(100f, 24f)) // gráfica
        assertNull(ZonasTactiles.botonEq(50f, 24f))  // AUTO no tiene función
        val zonas = listOf(ZonasTactiles.EQ_ON, ZonasTactiles.EQ_PRESETS, ZonasTactiles.EQ_CERRAR)
        for (i in zonas.indices) for (j in i + 1 until zonas.size) assertFalse(zonas[i].solapa(zonas[j]))
    }

    @Test fun la_perilla_al_maximo_sigue_alcanzable() {
        // La perilla más alta ocupa y=38..49: los botones terminan donde empieza.
        for (x in listOf(27f, 214f, 232f, 250f)) assertNull(ZonasTactiles.botonEq(x, 38f))
    }
}
