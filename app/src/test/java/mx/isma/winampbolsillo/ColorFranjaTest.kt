package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Colores de la franja externa por skin (lógica pura). Comprueba que cada skin de franja recibe un color PROPIO,
 * distinto del gris por defecto y distinto entre sí; que las dos indicadas tienen tono verde; y la normalización.
 */
class ColorFranjaTest {

    private val skinsFranja = listOf(
        "SoundLair_v1_21", "Usage_Sacrificiel", "Necromech", "expensivehifi11", "CarnivalNight",
        "Commander_Keen_4", "Microchip_2", "Super_Mario_Land", "Super_Mario_Land_First_GB_Model", "VGACHIP",
        "Bionica_v2_classic_green", "snes_sim_city_by_hankola"
    )

    private fun r(c: Int) = (c shr 16) and 0xFF
    private fun g(c: Int) = (c shr 8) and 0xFF
    private fun b(c: Int) = c and 0xFF

    @Test fun una_skin_sin_asignacion_usa_el_gris_por_defecto() {
        assertEquals(ColorFranja.DEFECTO, ColorFranja.de("Purple Glow"))
        assertEquals(ColorFranja.DEFECTO, ColorFranja.de("una skin cualquiera"))
    }

    @Test fun cada_skin_de_franja_tiene_color_propio_distinto_del_gris() {
        for (n in skinsFranja) {
            assertNotEquals("$n no debe usar el gris por defecto", ColorFranja.DEFECTO, ColorFranja.de(n))
        }
    }

    @Test fun los_colores_de_progreso_son_distintos_entre_skins() {
        val progresos = skinsFranja.map { ColorFranja.de(it).progreso }
        assertEquals("todos los progresos distintos", progresos.size, progresos.toSet().size)
    }

    @Test fun las_dos_indicadas_tienen_tono_verde() {
        // Sound Lair (marrón/verde) y Usage Sacrificiel (metálico/verde): el verde domina el canal de progreso.
        for (n in listOf("SoundLair_v1_21", "Usage_Sacrificiel")) {
            val p = ColorFranja.de(n).progreso
            assertTrue("$n progreso verde (g=${g(p)} ≥ r=${r(p)} y g ≥ b=${b(p)})", g(p) >= r(p) && g(p) >= b(p))
        }
    }

    @Test fun ningun_progreso_es_el_morado_generico() {
        // No debe reaparecer un morado neón (azul y rojo altos con verde bajo) en ninguna franja.
        for (n in skinsFranja) {
            val p = ColorFranja.de(n).progreso
            val moradoNeon = b(p) > 150 && r(p) > 120 && g(p) < 110
            assertTrue("$n no debe ser morado neón", !moradoNeon)
        }
    }

    @Test fun todos_los_colores_son_opacos() {
        for (n in skinsFranja + "x") {
            val c = ColorFranja.de(n)
            for (v in listOf(c.fondo, c.fondoProgreso, c.progreso, c.thumb)) {
                assertEquals("alfa opaco", 0xFF, (v ushr 24) and 0xFF)
            }
        }
    }

    @Test fun el_nombre_se_normaliza() {
        assertEquals(ColorFranja.de("soundlairv121"), ColorFranja.de("  SOUND lair v1.21  "))
        assertEquals(ColorFranja.de("usagesacrificiel"), ColorFranja.de("Usage_Sacrificiel"))
    }
}
