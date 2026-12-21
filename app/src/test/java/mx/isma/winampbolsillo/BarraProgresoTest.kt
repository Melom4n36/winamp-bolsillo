package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Selección por skin del control de progreso (lógica pura; el dibujo y el tacto se prueban en el teléfono). */
class BarraProgresoTest {

    // Clasificación provisional basada en reconstrucciones de render (ver informe). Se prueba la LÓGICA, no el aspecto.
    private val externas = listOf(
        "expensivehifi11", "CarnivalNight", "Commander_Keen_4", "Kirby_Amp", "Microchip_2", "Necromech",
        "SFCommandSkin", "Super_Mario_Land", "Super_Mario_Land_First_GB_Model", "Usage_Sacrificiel",
        "v2_technics_white_resting_by_johnnyg0", "VGACHIP", "MarioAmp_DX", "joc_nightfly",
        "SoundLair_v1_21", "music-forever", "XBOX2"
    )
    private val integradas = listOf(
        "AmpTech4", "Cold-Pak", "Doritos_NachoAmp", "Fallout_Pip-Boy_3000_Amber_v4",
        "Fallout_Pip-Boy_3000_Green_v4", "GILTamp_1a", "Hitman47",
        "internet-archive-winamp-skin-by-luigihann", "MetaCon_v1_2", "NeoN_Orange_v1",
        "intolerant3D & loiden - remake"
    )

    @Test fun las_skins_de_banda_ocupada_usan_barra_externa() {
        for (n in externas) {
            assertEquals("externa: $n", ModoBarra.EXTERNA, BarraProgreso.modo(n, true))
            assertTrue("usaBarraExterna: $n", BarraProgreso.usaBarraExterna(n))
            assertFalse("no guia: $n", BarraProgreso.necesitaGuia(n, true))
        }
    }

    @Test fun las_skins_con_canal_o_banda_despejada_usan_guia_integrada() {
        for (n in integradas) {
            assertEquals("integrada: $n", ModoBarra.INTEGRADA, BarraProgreso.modo(n, true))
            assertTrue("guia: $n", BarraProgreso.necesitaGuia(n, true))
            assertFalse("no externa: $n", BarraProgreso.usaBarraExterna(n))
        }
    }

    @Test fun ninguna_skin_senalada_queda_en_dos_cubos_y_suman_27() {
        // 17 externas (incl. Expensive) + 11 integradas = 28 nombres distintos; sin Expensive son las 27 señaladas.
        assertEquals(externas.size + integradas.size, (externas + integradas).toSet().size)
        for (n in externas) assertFalse("$n no debe ser integrada", BarraProgreso.necesitaGuia(n, true))
        assertEquals(27, (externas + integradas).size - 1)   // menos Expensive Hi-Fi (ya probada)
    }

    @Test fun una_skin_normal_completa_no_recibe_nada() {
        assertEquals(ModoBarra.NORMAL, BarraProgreso.modo("Purple Glow", true))
        assertFalse(BarraProgreso.necesitaGuia("Purple Glow", true))
        assertFalse(BarraProgreso.usaBarraExterna("Purple Glow"))
    }

    @Test fun un_posbar_incompleto_en_skin_desconocida_recibe_guia_integrada() {
        assertEquals(ModoBarra.INTEGRADA, BarraProgreso.modo("Skin importada cualquiera", false))
        assertTrue(BarraProgreso.necesitaGuia("Skin importada cualquiera", false))
    }

    @Test fun la_barra_externa_gana_aunque_el_posbar_este_incompleto() {
        // Una skin de franja con recursos incompletos sigue yendo a externa, no a la guía.
        assertEquals(ModoBarra.EXTERNA, BarraProgreso.modo("CarnivalNight", false))
        assertFalse(BarraProgreso.necesitaGuia("CarnivalNight", false))
    }

    @Test fun el_nombre_se_normaliza_sin_distinguir_mayusculas_espacios_ni_signos() {
        assertTrue(BarraProgreso.usaBarraExterna("  V2 Technics White Resting by johnnyg0  "))
        assertEquals(ModoBarra.INTEGRADA, BarraProgreso.modo("INTOLERANT3D & LOIDEN - REMAKE", true))
        assertTrue(BarraProgreso.usaBarraExterna("expensive hi-fi 1.1"))
    }

    // --- intervención: qué dibuja la ventana según el recurso real de la skin

    @Test fun una_integrada_con_posbar_completo_conserva_su_perilla() {
        // Cold-Pak, Doritos, los Pip-Boy 3000, Internet Archive, MetaCon, intolerant3D: posbar 307x10 (medido).
        for (n in listOf("Cold-Pak", "Doritos_NachoAmp", "Fallout_Pip-Boy_3000_Amber_v4", "MetaCon_v1_2", "intolerant3D & loiden - remake")) {
            assertEquals("conserva: $n", Intervencion.CONSERVAR_INDICADOR, BarraProgreso.intervencion(n, true))
        }
    }

    @Test fun una_integrada_con_recurso_incompleto_usa_la_intervencion_minima() {
        // AmpTech4 (307x6), GILTamp (307x4), Hitman47 (307x3), NeoN (307x8): la perilla no se puede dibujar → guía mínima.
        for (n in listOf("AmpTech4", "GILTamp_1a", "Hitman47", "NeoN_Orange_v1")) {
            assertEquals("mínima: $n", Intervencion.GUIA_MINIMA, BarraProgreso.intervencion(n, false))
        }
    }

    @Test fun la_franja_externa_no_depende_del_recurso() {
        assertEquals(Intervencion.FRANJA_EXTERNA, BarraProgreso.intervencion("CarnivalNight", true))
        assertEquals(Intervencion.FRANJA_EXTERNA, BarraProgreso.intervencion("CarnivalNight", false))
    }

    @Test fun una_skin_normal_completa_dibuja_normal_sin_recorrido() {
        assertEquals(Intervencion.NORMAL, BarraProgreso.intervencion("Purple Glow", true))
    }

    @Test fun una_skin_desconocida_con_posbar_incompleto_cae_a_guia_minima() {
        assertEquals(Intervencion.GUIA_MINIMA, BarraProgreso.intervencion("importada rara", false))
    }
}
