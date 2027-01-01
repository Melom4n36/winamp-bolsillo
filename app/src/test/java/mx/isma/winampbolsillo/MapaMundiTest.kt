package mx.isma.winampbolsillo

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class MapaMundiTest {
    private val mapa by lazy {
        val f = listOf("src/main/res/raw/mapa_paises.txt", "app/src/main/res/raw/mapa_paises.txt").map(::File).first { it.isFile }
        MapaMundi.leer(f.readText())
    }

    private fun en(lon: Double, lat: Double) = mapa.paisEn(((lon + 180) * 10).toFloat(), ((90 - lat) * 10).toFloat())

    @Test fun ciudades_conocidas_caen_en_su_pais() {
        assertEquals("MX", en(-99.13, 19.43))
        assertEquals("ES", en(-3.70, 40.42))
        assertEquals("JP", en(139.69, 35.69))
        assertEquals("AR", en(-64.18, -31.42))
        assertEquals("AU", en(133.88, -23.70))
    }

    @Test fun un_pais_dentro_de_otro_gana_al_que_lo_rodea() {
        assertEquals("LS", en(28.2, -29.6))
    }

    @Test fun en_el_mar_no_hay_pais_salvo_que_se_toque_muy_cerca() {
        assertNull(en(-140.0, 0.0))
        assertNull(mapa.paisEn(400f, 900f, 5f))
    }

    @Test fun el_archivo_esta_completo_y_dentro_de_la_proyeccion() {
        assertTrue(mapa.paises.size > 200)
        assertEquals(mapa.paises.size, mapa.paises.map { it.codigo }.distinct().size)
        assertTrue(mapa.paises.all { p -> p.cajas.all { it[0] >= 0 && it[1] >= 0 && it[2] <= 3600 && it[3] <= 1800 } })
    }

    @Test fun ningun_contorno_atraviesa_todo_el_mapa() {
        for (p in mapa.paises) for (a in p.anillos) for (k in 2 until a.size step 2)
            assertTrue(p.codigo, kotlin.math.abs(a[k] - a[k - 2]) <= 1800)
        assertEquals("RU", en(-175.0, 67.0))
    }

    @Test fun las_lineas_mal_formadas_se_ignoran() {
        assertEquals(listOf("AA"), MapaMundi.leer("AA|0,0 10,0 10,10\nB|0,0 1,1 2,2\nCC|0,x 1,1 2,2\n").paises.map { it.codigo })
    }

    @Test fun las_regiones_se_piden_por_tandas() {
        val rutas = ArrayList<String>()
        val d = DirectorioRadio("a", traer = { u, _ -> rutas.add(u); "[]" }, descubrir = { emptyList() })
        assertFalse(d.muestraRegiones("mx", 200).llena)
        assertTrue(rutas.single().contains("offset=200&limit=200"))
    }
}
