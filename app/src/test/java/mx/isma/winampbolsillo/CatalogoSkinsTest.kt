package mx.isma.winampbolsillo

import org.junit.Assert.*
import org.junit.Test

class CatalogoSkinsTest {
    private val archivos = listOf("Aqua_Años.wsz", "Mi_Skin.wsz", "Rojo.wsz")
    private val incluidos = setOf("Aqua_Años.wsz", "Rojo.wsz")
    private fun l(q: String = "", f: FiltroSkins = FiltroSkins.TODAS, actual: String = "Rojo.wsz") =
        CatalogoSkins.lista(archivos, incluidos, actual, q, f)

    @Test fun estan_todas_en_orden_con_la_base_y_la_actual_marcada() {
        assertEquals(listOf(null, "Aqua_Años.wsz", "Mi_Skin.wsz", "Rojo.wsz"), l().map { it.archivo })
        assertEquals(listOf("Rojo"), l().filter { it.actual }.map { it.titulo })
        assertTrue(l(actual = "").first().actual)
    }

    @Test fun distingue_incluidas_de_importadas() {
        assertEquals(listOf("Mi Skin"), l(f = FiltroSkins.IMPORTADAS).map { it.titulo })
        assertEquals(listOf(CatalogoSkins.BASE, "Aqua Años", "Rojo"), l(f = FiltroSkins.INCLUIDAS).map { it.titulo })
    }

    @Test fun busca_sin_acentos_y_con_todas_las_palabras() {
        assertEquals(listOf("Aqua Años"), l("anos AQUA").map { it.titulo })
        assertTrue(l("anos rojo").isEmpty())
        assertTrue(l("skin", FiltroSkins.INCLUIDAS).isNotEmpty())
    }
}
