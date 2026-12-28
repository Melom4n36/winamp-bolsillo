package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Selección por skin del control de progreso (lógica pura; el dibujo y el tacto se prueban en el teléfono). */
class BarraProgresoTest {

    // Clasificación provisional basada en reconstrucciones de render (ver matriz). Se prueba la LÓGICA, no el aspecto.
    // Franja: posbar incompleto (sin perilla, medido) + banda ocupada. 9 + Expensive; EXP 64 añade dos por carril discontinuo.
    private val externas = listOf(
        "expensivehifi11", "CarnivalNight", "Commander_Keen_4", "Microchip_2", "Necromech",
        "Super_Mario_Land", "Super_Mario_Land_First_GB_Model", "Usage_Sacrificiel",
        "VGACHIP", "SoundLair_v1_21", "Bionica_v2_classic_green", "snes_sim_city_by_hankola"
    )
    // Integradas: traen una barra interna usable (posbar 307×10) o banda despejada. Incluye las 7 con perilla propia
    // que antes estaban mal puestas en franja (Kirby, SFCommand, Technics, MarioAmp DX, joc_nightfly, music-forever, XBOX2).
    private val integradas = listOf(
        "AmpTech4", "Cold-Pak", "Doritos_NachoAmp", "Fallout_Pip-Boy_3000_Amber_v4",
        "Fallout_Pip-Boy_3000_Green_v4", "GILTamp_1a", "Hitman47",
        "internet-archive-winamp-skin-by-luigihann", "MetaCon_v1_2", "NeoN_Orange_v1",
        "intolerant3D & loiden - remake",
        "Kirby_Amp", "SFCommandSkin", "v2_technics_white_resting_by_johnnyg0", "MarioAmp_DX",
        "joc_nightfly", "music-forever", "XBOX2"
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

    @Test fun ninguna_skin_senalada_queda_en_dos_cubos() {
        // 12 externas (incl. Expensive) + 18 integradas = 30 nombres distintos.
        assertEquals(externas.size + integradas.size, (externas + integradas).toSet().size)
        for (n in externas) assertFalse("$n no debe ser integrada", BarraProgreso.necesitaGuia(n, true))
        assertEquals(30, (externas + integradas).size)
        assertEquals(12, externas.size)
        assertEquals(18, integradas.size)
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
        assertTrue(BarraProgreso.usaBarraExterna("  SOUND lair v1.21  "))
        assertEquals(ModoBarra.INTEGRADA, BarraProgreso.modo("INTOLERANT3D & LOIDEN - REMAKE", true))
        assertTrue(BarraProgreso.usaBarraExterna("expensive hi-fi 1.1"))
        // Technics ya NO es externa (conserva su perilla propia):
        assertFalse(BarraProgreso.usaBarraExterna("v2_technics_white_resting_by_johnnyg0"))
    }

    // --- intervención: qué dibuja la ventana según el recurso real de la skin

    @Test fun pip_boy_oculta_el_analizador_y_el_resto_no() {
        assertTrue(BarraProgreso.sinAnalizador("Fallout_Pip-Boy_3000_Green_v4"))
        assertTrue(BarraProgreso.sinAnalizador("Fallout_Pip-Boy_3000_Amber_v4"))
        // Cualquier otra skin conserva su analizador.
        assertFalse(BarraProgreso.sinAnalizador("Purple Glow"))
        assertFalse(BarraProgreso.sinAnalizador("music-forever"))
        assertFalse(BarraProgreso.sinAnalizador("Fallout - Pip Boy 2000 1.2"))
    }

    @Test fun una_integrada_con_posbar_completo_conserva_su_perilla() {
        // Todas con posbar 307x10 (medido): conservan su indicador propio, sin línea añadida.
        for (n in listOf("Cold-Pak", "Doritos_NachoAmp", "Fallout_Pip-Boy_3000_Amber_v4", "MetaCon_v1_2",
                "intolerant3D & loiden - remake", "Kirby_Amp", "SFCommandSkin",
                "v2_technics_white_resting_by_johnnyg0", "MarioAmp_DX", "music-forever", "XBOX2", "joc_nightfly")) {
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

    @Test fun solo_las_skins_sin_riel_visible_marcan_el_recorrido() {
        // Kirby, Technics y Mario: su indicador flota sobre campo abierto → marca fina interrumpida bajo la perilla.
        assertTrue(BarraProgreso.marcaRecorrido("Kirby_Amp"))
        assertTrue(BarraProgreso.marcaRecorrido("v2_technics_white_resting_by_johnnyg0"))
        assertTrue(BarraProgreso.marcaRecorrido("MarioAmp_DX"))
        // PlayStation Amp (triángulo sobre panel liso): perilla propia que flota sin riel → sí marca.
        assertTrue(BarraProgreso.marcaRecorrido("Playstation-Amp"))
        // SFCommand usa carril específico, no marca genérica; XBOX2 (banda), joc_nightfly (perilla metálica)
        // y MetaCon (canal rayado + perilla metálica que se desplaza, revisado sobre el recurso).
        assertFalse(BarraProgreso.marcaRecorrido("SFCommandSkin"))
        assertFalse(BarraProgreso.marcaRecorrido("XBOX2"))
        assertFalse(BarraProgreso.marcaRecorrido("joc_nightfly"))
        assertFalse(BarraProgreso.marcaRecorrido("MetaCon_v1_2"))
        // Las conservadas con pista evidente (relleno/canal) tampoco; ni las normales.
        assertFalse(BarraProgreso.marcaRecorrido("Doritos_NachoAmp"))
        assertFalse(BarraProgreso.marcaRecorrido("Purple Glow"))
    }
    @Test fun exp64_separa_dos_franjas_de_tres_carriles_sin_duplicar_control() {
        for (n in listOf("Bionica_v2_classic_green", "snes_sim_city_by_hankola")) {
            assertEquals(Intervencion.FRANJA_EXTERNA, BarraProgreso.intervencion(n, true))
            assertEquals(null, BarraProgreso.carrilReforzado(n))
            assertFalse(BarraProgreso.marcaRecorrido(n))
        }
        for ((n, estilo) in listOf(
            "music-forever" to BarraProgreso.Carril.MORADO,
            "New_Idea_3_-_Alien_Metalloid_" to BarraProgreso.Carril.CROMO,
            "SFCommandSkin" to BarraProgreso.Carril.ESTELAR
        )) {
            assertEquals(estilo, BarraProgreso.carrilReforzado(n))
            assertFalse(BarraProgreso.usaBarraExterna(n))
            assertFalse(BarraProgreso.marcaRecorrido(n))
        }
        assertEquals(null, BarraProgreso.carrilReforzado("Windows_XP"))
    }

    @Test fun xpamp_conserva_perilla_y_recorrido_interno_reforzado() {
        for (n in listOf("Windows_XP", "Windows XP")) {
            assertTrue(BarraProgreso.marcaRecorrido(n))
            assertTrue(BarraProgreso.recorridoXp(n))
            assertFalse(BarraProgreso.usaBarraExterna(n))
            assertEquals(Intervencion.NORMAL, BarraProgreso.intervencion(n, true))
        }
        assertFalse(BarraProgreso.recorridoXp("Playstation-Amp"))
        assertFalse(BarraProgreso.recorridoXp("Super_Mario_Land"))
    }
}
