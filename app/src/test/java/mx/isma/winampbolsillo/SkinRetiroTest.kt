package mx.isma.winampbolsillo

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Retirada de Doom y Diablo II en todos los caminos: selector, aplicación e importación (lógica pura). */
class SkinRetiroTest {

    @Test fun diablo_y_doom_se_identifican_sin_distinguir_mayusculas() {
        assertTrue(SkinRetiro.retirada("diablo_ii.wsz"))
        assertTrue(SkinRetiro.retirada("DIABLO_II.WSZ"))
        assertTrue(SkinRetiro.retirada("DOOM_II_AMP_update.wsz"))
        assertTrue(SkinRetiro.retirada("doom_ii_amp_update.wsz"))
    }

    @Test fun una_retirada_no_aparece_en_el_selector() {
        assertFalse(SkinRetiro.visibleEnSelector("diablo_ii.wsz"))
        assertFalse(SkinRetiro.visibleEnSelector("DOOM_II_AMP_update.wsz"))
    }

    @Test fun una_retirada_no_se_aplica_directamente_tras_importarla() {
        // Esta es la prueba clave: importar Diablo II o Doom NO debe aplicarlas solas.
        assertFalse(SkinRetiro.aplicableTrasImportar("diablo_ii.wsz"))
        assertFalse(SkinRetiro.aplicableTrasImportar("DOOM_II_AMP_update.wsz"))
    }

    @Test fun una_skin_normal_se_ve_y_se_aplica() {
        assertFalse(SkinRetiro.retirada("AmpTech4.wsz"))
        assertTrue(SkinRetiro.visibleEnSelector("AmpTech4.wsz"))
        assertTrue(SkinRetiro.aplicableTrasImportar("AmpTech4.wsz"))
    }

    @Test fun un_archivo_renombrado_no_se_puede_identificar_y_no_se_bloquea() {
        // Si el usuario renombró su copia (identidad no determinable por nombre), NO se bloquea: se trata como normal.
        assertFalse(SkinRetiro.retirada("mi_favorito.wsz"))          // aunque por dentro fuera Doom, no se sabe por el nombre
        assertTrue(SkinRetiro.aplicableTrasImportar("mi_favorito.wsz"))
        assertTrue(SkinRetiro.visibleEnSelector("mi_favorito.wsz"))
    }

    @Test fun solo_los_wsz_son_visibles_en_el_selector() {
        assertFalse(SkinRetiro.visibleEnSelector("diablo_ii.wsz.bak"))
        assertFalse(SkinRetiro.visibleEnSelector("notas.txt"))
        assertTrue(SkinRetiro.visibleEnSelector("algo.wsz"))
    }
}
