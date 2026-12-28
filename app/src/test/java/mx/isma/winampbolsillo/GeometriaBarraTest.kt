package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

/**
 * Geometría de la barra de progreso (lógica pura). Comprueba: retrocompatibilidad para skins estándar; que la perilla
 * de Music Forever permanece dentro de la pista medida (incl. su ancho) de principio a fin; que el hueco de la marca
 * de Mario se centra en el fueguito real (8px), no en el sprite de 29; y que DIBUJO y TOQUE coinciden por construcción.
 */
class GeometriaBarraTest {

    private val estandar = "Purple Glow"
    private val mf = "music-forever"
    private val mario = "MarioAmp_DX"

    @Test fun skin_estandar_reproduce_exactamente_la_geometria_anterior() {
        // Antes: perilla en 16 + f*(248-29); centro en 30.5..249.5; toque (sx-30.5)/219.
        assertEquals(16, GeometriaBarra.perillaX(estandar, 0f))
        assertEquals(16 + 219, GeometriaBarra.perillaX(estandar, 1f))
        assertEquals(219, GeometriaBarra.recorrido(estandar))
        assertEquals(30.5f, GeometriaBarra.centroIzq(estandar), 0.01f)
        assertEquals(249.5f, GeometriaBarra.centroDer(estandar), 0.01f)
        assertEquals(77f, GeometriaBarra.centroY(estandar), 0.01f)
        for (f in listOf(0f, 0.3f, 0.5f, 0.84f, 1f)) {
            val sx = 30.5f + f * 219   // donde la fórmula anterior ponía el centro
            assertEquals("toque estándar f=$f", f, GeometriaBarra.fraccionDeToque(estandar, sx), 0.004f)
        }
    }

    @Test fun music_forever_mantiene_la_perilla_dentro_de_la_pista_morada() {
        // Ranura morada medida: fondo x96..247 → ventana x112..263. La perilla (29px) no debe salirse por ningún extremo.
        val pistaIzq = GeometriaBarra.OFF + 96          // 112
        val pistaDer = GeometriaBarra.OFF + 247         // 263
        for (f in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
            val x = GeometriaBarra.perillaX(mf, f)
            assertTrue("inicio dentro de pista f=$f ($x≥$pistaIzq)", x >= pistaIzq)
            assertTrue("fin dentro de pista f=$f (${x + GeometriaBarra.ANCHO_SPRITE}≤$pistaDer)",
                x + GeometriaBarra.ANCHO_SPRITE <= pistaDer)
        }
        assertEquals("inicio: borde izq en el arranque de la pista", pistaIzq, GeometriaBarra.perillaX(mf, 0f))
        assertEquals("fin: borde der en el final de la pista", pistaDer,
            GeometriaBarra.perillaX(mf, 1f) + GeometriaBarra.ANCHO_SPRITE)
        assertEquals(122, GeometriaBarra.recorrido(mf))  // (247-96)-29
    }

    @Test fun mario_centra_el_hueco_en_el_fueguito_de_8px_no_en_el_sprite() {
        // El sprite sigue recorriendo igual (no se mueve el dibujo de la perilla), pero la figura es de 8px a la izq.
        assertEquals("el dibujo del sprite no cambia", 16, GeometriaBarra.perillaX(mario, 0f))
        assertEquals("el dibujo del sprite no cambia", 16 + 219, GeometriaBarra.perillaX(mario, 1f))
        // Centro del fueguito: sprite_izq + offIzq(1) + ancho/2(4) = +5 respecto a la esquina del sprite.
        assertEquals(21f, GeometriaBarra.centroIzq(mario), 0.01f)      // 16 + 5
        assertEquals(240f, GeometriaBarra.centroDer(mario), 0.01f)     // 16 + 219 + 5
        assertEquals("hueco proporcional al fueguito", 6.5f, GeometriaBarra.huecoMedio(mario), 0.01f) // 8/2 + 2.5
        assertEquals("altura del fueguito", 77.5f, GeometriaBarra.centroY(mario), 0.01f)
        // El estándar tiene hueco mayor (perilla de 29): 29/2 + 2.5 = 17.
        assertEquals(17f, GeometriaBarra.huecoMedio(estandar), 0.01f)
    }

    @Test fun el_dibujo_y_el_toque_coinciden_en_toda_skin() {
        for (n in listOf(estandar, mf, mario, "PlayStation Amp", "MetaCon_v1_2")) {
            for (f in listOf(0f, 0.2f, 0.5f, 0.8f, 1f)) {
                val centro = GeometriaBarra.centroFigura(n, f)
                // Tocar donde se dibuja la figura devuelve la misma fracción (±1px de redondeo sobre el recorrido).
                val back = GeometriaBarra.fraccionDeToque(n, centro)
                assertEquals("round-trip $n f=$f", f, back, 1.5f / GeometriaBarra.recorrido(n))
                // Y el borde del sprite coincide con la fracción tocada.
                val xDibujo = GeometriaBarra.perillaX(n, f)
                val xDesdeToque = GeometriaBarra.perillaX(n, back)
                assertTrue("dibujo≈toque $n f=$f", kotlin.math.abs(xDibujo - xDesdeToque) <= 1)
            }
        }
    }

    @Test fun el_toque_fuera_de_la_pista_se_acota_a_los_extremos() {
        // Tocar muy a la izquierda/derecha de la pista morada no saca la perilla de la pista.
        assertEquals(0f, GeometriaBarra.fraccionDeToque(mf, 0f), 0f)
        assertEquals(1f, GeometriaBarra.fraccionDeToque(mf, 999f), 0f)
        val xIzq = GeometriaBarra.perillaX(mf, GeometriaBarra.fraccionDeToque(mf, 0f))
        assertEquals(GeometriaBarra.OFF + 96, xIzq)
    }

    @Test fun la_zona_de_inicio_del_gesto_se_acota_a_la_pista() {
        // Estándar: zona genérica (10..270), como antes.
        assertEquals(10, GeometriaBarra.zonaX0(estandar))
        assertEquals(270, GeometriaBarra.zonaX1(estandar))
        // Music Forever: la zona NO abarca el panel gris izquierdo (ventana x16..107). Empieza con margen cómodo.
        assertEquals(107, GeometriaBarra.zonaX0(mf)) // x112 menos 5
        assertTrue("el panel gris queda fuera", GeometriaBarra.zonaX0(mf) > 16)
        // Dentro/fuera de la zona (y en banda vertical correcta):
        assertTrue(GeometriaBarra.enZonaPos(mf, 120f, 74f))   // sobre la pista
        assertFalse("tocar el panel gris no inicia búsqueda", GeometriaBarra.enZonaPos(mf, 50f, 74f))
        assertFalse("fuera de la banda vertical", GeometriaBarra.enZonaPos(mf, 120f, 90f))
        // Tolerancia cómoda: un toque justo al borde de la pista sí inicia.
        assertTrue(GeometriaBarra.enZonaPos(mf, 108f, 74f))
    }

    @Test fun carriles_exp64_confinan_sprite_y_toque_en_cinco_posiciones() {
        for ((nombre, izq, der) in listOf(
            Triple(mf, 112, 263),
            Triple("New_Idea_3_-_Alien_Metalloid_", 19, 263),
            Triple("SFCommandSkin", 20, 240)
        )) {
            assertEquals(izq, GeometriaBarra.perillaX(nombre, 0f))
            assertEquals(der, GeometriaBarra.perillaX(nombre, 1f) + GeometriaBarra.ANCHO_SPRITE)
            for (f in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
                val x = GeometriaBarra.perillaX(nombre, f)
                assertTrue(x >= izq && x + GeometriaBarra.ANCHO_SPRITE <= der)
                val centro = x + GeometriaBarra.ANCHO_SPRITE / 2f
                assertEquals(f, GeometriaBarra.fraccionDeToque(nombre, centro), 0.5f / GeometriaBarra.recorrido(nombre) + 0.0001f)
                assertTrue(GeometriaBarra.enZonaPos(nombre, centro, 77f))
                assertFalse(GeometriaBarra.enZonaPos(nombre, centro, 69f))
                assertFalse(GeometriaBarra.enZonaPos(nombre, centro, 84f))
            }
            assertFalse(GeometriaBarra.enZonaPos(nombre, (izq - 6).toFloat(), 77f))
            assertFalse(GeometriaBarra.enZonaPos(nombre, (der + 6).toFloat(), 77f))
        }
    }

    @Test fun la_figura_por_defecto_ocupa_el_sprite_completo_centrado() {
        val fig = GeometriaBarra.figura("cualquier skin estándar")
        assertEquals(0, fig.offIzq)
        assertEquals(GeometriaBarra.ANCHO_SPRITE, fig.ancho)
        // Coincide con la posición histórica del sprite para varios f.
        for (f in listOf(0f, 0.5f, 1f)) {
            assertEquals(16 + (f * (248 - 29)).roundToInt(), GeometriaBarra.perillaX("x", f))
        }
    }
}
