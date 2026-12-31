package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AjusteSkinTest {
    @Test fun identifica_las_seis_copias_medidas() {
        val casos = listOf(
            Triple("Bionica_v2_classic_green.wsz", "ed4d0b713829a63c63d6067fa79fda9bec31038ef7e3b947d1b6e8352a6cf8eb", AjusteSkin.Tipo.BIONICA),
            Triple("New_Idea_3_-_Alien_Metalloid_.wsz", "631610947a3de7bfeaef19a18190bd1a96389410ca865132465b16d040af8cd2", AjusteSkin.Tipo.ALIEN),
            Triple("Deus_Ex_Amp_by_AJ.wsz", "98b831a74f444856d2ceb099210b91a89e06afbb288b0ee66ee1d3619421dd84", AjusteSkin.Tipo.DEUS),
            Triple("snes_sim_city_by_hankola.wsz", "41dd23d287f86d4d199472ef52d4048103f6aba782d4d51637ca21aaccd50595", AjusteSkin.Tipo.SIMCITY),
            Triple("Cold-Pak.wsz", "63d13e8bb8d0f4253453d05be7e04a83f792fe2ad13e77832bfd643e26c6c785", AjusteSkin.Tipo.COLDPAK),
            Triple("SFCommandSkin.wsz", "f766154ea6dd7850bbb688387e85d4bca096b669b00b9deaf96792eec290010d", AjusteSkin.Tipo.STARFLEET)
        )
        for ((nombre, firma, esperado) in casos) {
            assertTrue(AjusteSkin.candidato(nombre))
            assertEquals(esperado, AjusteSkin.identificar(nombre, firma))
            assertNull(AjusteSkin.identificar(nombre, "0".repeat(64)))
        }
    }

    @Test fun no_interviene_importaciones_renombradas_o_con_distinta_firma() {
        val firma = "ed4d0b713829a63c63d6067fa79fda9bec31038ef7e3b947d1b6e8352a6cf8eb"
        assertEquals(AjusteSkin.Tipo.BIONICA, AjusteSkin.identificar("BIONICA_V2_CLASSIC_GREEN.WSZ", firma))
        assertFalse(AjusteSkin.candidato("Mi Bionica.wsz"))
        assertNull(AjusteSkin.identificar("Mi Bionica.wsz", firma))
        assertNull(AjusteSkin.identificar("Bionica_v2_classic_green.wsz", firma.dropLast(1) + "0"))
    }

    @Test fun solo_las_tres_siluetas_tienen_mascara() {
        assertEquals("mascaras_exp65/bionica.png", AjusteSkin.Tipo.BIONICA.mascara)
        assertEquals("mascaras_exp65/alien.png", AjusteSkin.Tipo.ALIEN.mascara)
        assertEquals("mascaras_exp65/deus.png", AjusteSkin.Tipo.DEUS.mascara)
        for (tipo in listOf(AjusteSkin.Tipo.SIMCITY, AjusteSkin.Tipo.COLDPAK, AjusteSkin.Tipo.STARFLEET))
            assertNull(tipo.mascara)
    }
}
