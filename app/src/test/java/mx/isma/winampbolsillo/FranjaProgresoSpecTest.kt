package mx.isma.winampbolsillo

import org.junit.Assert.*
import org.junit.Test

class FranjaProgresoSpecTest {
    @Test fun hay_un_recurso_distinto_para_cada_franja_externa() {
        val names = listOf("expensivehifi11", "CarnivalNight", "Commander_Keen_4", "Microchip_2",
            "Necromech", "Super_Mario_Land", "Super_Mario_Land_First_GB_Model", "Usage_Sacrificiel",
            "VGACHIP", "SoundLair_v1_21")
        val paths = names.map { FranjaProgresoSpec.recurso(it) }
        assertTrue(paths.all { it != null && it.startsWith("franjas_exp63/") && it.endsWith(".png") })
        assertEquals(10, paths.toSet().size)
    }

    @Test fun normaliza_nombre_como_la_clasificacion_base() {
        assertEquals("franjas_exp63/soundlairv121.png", FranjaProgresoSpec.recurso(" SOUND lair v1.21 "))
        assertEquals("franjas_exp63/expensivehifi11.png", FranjaProgresoSpec.recurso("Expensive Hi-Fi 1.1"))
    }

    @Test fun no_aplica_recurso_a_xp_ni_a_otras_skins() {
        for (n in listOf("Windows_XP", "Kirby_Amp", "Purple Glow", "music-forever", "Otra"))
            assertNull(n, FranjaProgresoSpec.recurso(n))
    }

    @Test fun extremos_centro_simetria_y_margen_en_varios_anchos() {
        for (w in listOf(1, 275, 320, 360, 393, 720, 1080, 1440)) {
            val m = FranjaProgresoSpec.margenPx(w)
            assertEquals(m.toFloat(), FranjaProgresoSpec.centroPx(w, 0f), 0.001f)
            assertEquals(w / 2f, FranjaProgresoSpec.centroPx(w, 0.5f), 0.001f)
            assertEquals((w - m).toFloat(), FranjaProgresoSpec.centroPx(w, 1f), 0.001f)
            assertEquals(w.toFloat(), FranjaProgresoSpec.centroPx(w, 0.25f) +
                FranjaProgresoSpec.centroPx(w, 0.75f), 0.001f)
        }
    }

    @Test fun fraccion_acotada_y_atlas_compatible() {
        val s = FranjaProgresoSpec
        assertEquals(s.centroPx(393, 0f), s.centroPx(393, -1f), 0.001f)
        assertEquals(s.centroPx(393, 1f), s.centroPx(393, 2f), 0.001f)
        assertEquals(1100, s.ANCHO_ATLAS)
        assertEquals(104, s.ALTO_FILA)
        assertEquals(312, s.ALTO_ATLAS)
        assertEquals(80, s.ANCHO_THUMB)
        assertTrue(s.MARGEN >= s.MEDIO_THUMB)
    }
}
