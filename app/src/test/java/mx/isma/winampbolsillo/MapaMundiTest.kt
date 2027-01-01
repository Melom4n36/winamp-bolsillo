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

    /** Capitales costeras que el contorno simplificado deja en el agua: antes ganaba la caja de un vecino. */
    @Test fun un_toque_junto_a_la_costa_elige_el_contorno_mas_cercano() {
        fun cerca(lon: Double, lat: Double, margen: Float) = mapa.paisEn(((lon + 180) * 10).toFloat(), ((90 - lat) * 10).toFloat(), margen)
        for (margen in listOf(8f, 33f)) {
            assertEquals("DK", cerca(12.57, 55.68, margen))     // Copenhague: daba Suecia
            assertEquals("FI", cerca(24.94, 60.17, margen))     // Helsinki: daba Noruega
            assertEquals("AO", cerca(13.23, -8.84, margen))     // Luanda: daba RD del Congo
            assertEquals("TT", cerca(-61.52, 10.65, margen))    // Puerto España: daba Venezuela
            assertEquals("UY", cerca(-56.16, -34.90, margen))
        }
        assertNull(cerca(-140.0, 0.0, 33f))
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

    @Test fun una_region_elegida_se_pide_exacta() {
        assertTrue(BusquedaRadio(codigoPais = "mx", region = "México").consulta().contains("stateExact=true"))
        assertFalse(BusquedaRadio(codigoPais = "mx").consulta().contains("stateExact"))
    }
}
