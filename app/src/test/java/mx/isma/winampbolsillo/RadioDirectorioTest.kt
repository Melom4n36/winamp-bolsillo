package mx.isma.winampbolsillo

import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

/** El directorio de radio con la red sustituida: no se consulta ningún servidor real. */
class RadioDirectorioTest {
    private class Red(val responder: (String) -> String) {
        val pedidos = ArrayList<String>()
        val agentes = HashSet<String>()
        val traer: (String, String) -> String = { u, a -> pedidos.add(u); agentes.add(a); responder(u) }
    }

    private fun directorio(red: Red, servidores: () -> List<String> = { listOf("uno.api.radio-browser.info", "dos.api.radio-browser.info") }) =
        DirectorioRadio("Kosmofonic/pruebas", red.traer, servidores, barajar = { it })

    private fun fila(id: String, url: String = "https://s.invalid/$id", extra: String = "") =
        """{"stationuuid":"$id","name":"E $id","url_resolved":"$url"$extra}"""

    @Test fun la_consulta_acota_resultados_y_escapa_lo_escrito() {
        val c = BusquedaRadio(nombre = "radio uno&limit=9999", codigoPais = "mx", genero = "Rock", desde = 50).consulta()
        assertTrue(c, c.contains("name=radio+uno%26limit%3D9999"))
        assertTrue(c.contains("countrycode=MX")); assertTrue(c.contains("tag=rock")); assertTrue(c.contains("hidebroken=true"))
        assertTrue(c.contains("is_https=true")); assertTrue(c.contains("offset=50"))
        assertEquals(1, Regex("(^|&)limit=").findAll(c).count()); assertTrue(c.contains("limit=50"))
        assertFalse(BusquedaRadio().consulta().contains("name="))
        assertTrue(BusquedaRadio(orden = BusquedaRadio.Orden.VARIADAS).consulta().contains("order=random"))
    }

    @Test fun busca_con_https_identificandose_y_aparta_lo_que_no_sirve() {
        val red = Red { "[" + listOf(fila("a"), fila("a"), fila("b", "http://s.invalid/b"), """{"name":"sin id"}""").joinToString(",") + "]" }
        val p = directorio(red).buscar(BusquedaRadio(nombre = "x"))
        assertEquals(listOf("a"), p.emisoras.map { it.id }); assertEquals(1, p.sinCifrar); assertEquals(4, p.recibidas)
        assertTrue(red.pedidos.single().startsWith("https://uno.api.radio-browser.info/json/stations/search?"))
        assertEquals(setOf("Kosmofonic/pruebas"), red.agentes)
    }

    @Test fun el_filtro_de_region_es_exacto() {
        val red = Red { "[" + fila("a", extra = ""","state":"México"""") + "," + fila("b", extra = ""","state":"Estado de México"""") + "]" }
        assertEquals(listOf("a"), directorio(red).buscar(BusquedaRadio(region = "méxico")).emisoras.map { it.id })
    }

    @Test fun una_respuesta_vacia_no_es_un_error_y_una_rara_si() {
        assertTrue(directorio(Red { "[]" }).buscar(BusquedaRadio()).emisoras.isEmpty())
        assertThrows(RadioSinConexion::class.java) { directorio(Red { "<html>mantenimiento</html>" }).buscar(BusquedaRadio()) }
        assertThrows(RadioSinConexion::class.java) { directorio(Red { "{}" }).buscar(BusquedaRadio()) }
    }

    @Test fun si_un_servidor_falla_prueba_otro_y_los_intentos_se_acotan() {
        val red = Red { if ("//uno." in it) throw IOException("caído") else "[]" }
        val d = directorio(red)
        d.buscar(BusquedaRadio())
        assertEquals(2, red.pedidos.size)
        d.buscar(BusquedaRadio())
        assertEquals("el que falló queda al final", 3, red.pedidos.size)
        val muerta = Red { throw IOException("sin red") }
        val x = assertThrows(RadioSinConexion::class.java) {
            directorio(muerta, { (1..9).map { "s$it.api.radio-browser.info" } }).buscar(BusquedaRadio())
        }
        assertEquals(3, muerta.pedidos.size); assertFalse(x.message!!.contains("https://"))
    }

    @Test fun solo_usa_servidores_del_directorio() {
        val red = Red { "[]" }
        directorio(red, { listOf("malo.invalid", "radio-browser.info.malo.invalid", "10.0.0.1") }).buscar(BusquedaRadio())
        assertTrue(red.pedidos.single().startsWith("https://all.api.radio-browser.info/"))
        assertTrue(DirectorioRadio.esDelDirectorio("de1.api.radio-browser.info"))
        assertFalse(DirectorioRadio.esDelDirectorio("de1.api.radio-browser.info.invalid"))
    }

    @Test fun una_busqueda_cancelada_no_consulta_nada() {
        val red = Red { "[]" }
        val turnos = Turnos()
        val viejo = turnos.nuevo(); val nuevo = turnos.nuevo()
        assertFalse(viejo.vigente); assertTrue(nuevo.vigente)
        assertThrows(RadioSinConexion::class.java) { directorio(red).buscar(BusquedaRadio(), viejo) }
        assertTrue(red.pedidos.isEmpty())
        turnos.cancelar(); assertFalse(nuevo.vigente)
    }

    @Test fun paises_regiones_y_filtros_ignoran_datos_incompletos() {
        val red = Red {
            when {
                "/json/countries" in it -> """[{"name":"Mexico","iso_3166_1":"mx","stationcount":"7"},{"name":"Sin código","stationcount":2},{"name":"Vacío","iso_3166_1":"VA","stationcount":0}]"""
                "/json/tags" in it -> """[{"name":"pop","stationcount":"5"},{"name":"","stationcount":5}]"""
                "/json/languages" in it -> """[{"name":"spanish","stationcount":4}]"""
                else -> "[" + fila("a", extra = ""","state":"Jalisco"""") + "," + fila("b", extra = ""","state":"Jalisco"""") + "," + fila("c") + "]"
            }
        }
        val d = directorio(red)
        assertEquals(listOf("MX"), d.paises().map { it.codigo })
        assertEquals(listOf("pop"), d.generos().map { it.nombre })
        assertEquals(listOf("spanish"), d.idiomas().map { it.nombre })
        assertEquals(listOf("Jalisco" to 2), d.regiones("mx").map { it.nombre to it.emisoras })
    }

    @Test fun resolver_cifra_y_sigue_las_listas_con_un_tope() {
        val red = Red {
            when {
                it.endsWith("/radio.pls") -> "[playlist]\nFile1=http://s.invalid:8000/vivo\n"
                it.endsWith("/bucle.m3u") -> "https://s.invalid/bucle.m3u\n"
                it.endsWith("/hls.m3u") -> "#EXTM3U\n#EXT-X-TARGETDURATION:6\n"
                it.endsWith("/local.m3u") -> "https://192.168.1.1/x\n"
                else -> throw IOException("no")
            }
        }
        val d = directorio(red)
        val r = d.resolver(Emisora("1", "n", "http://s.invalid/radio.pls"))
        assertEquals("https://s.invalid:8000/vivo", r.url); assertFalse(r.hls)
        assertTrue(red.pedidos.all { it.startsWith("https://") })
        assertTrue(d.resolver(Emisora("2", "n", "https://s.invalid/hls.m3u")).hls)
        assertThrows(RadioSinConexion::class.java) { d.resolver(Emisora("3", "n", "https://s.invalid/bucle.m3u")) }
        assertThrows(RadioSinConexion::class.java) { d.resolver(Emisora("4", "n", "https://s.invalid/local.m3u")) }
        val x = assertThrows(RadioSinConexion::class.java) { d.resolver(Emisora("5", "n", "http://s.invalid/caida.pls")) }
        assertTrue(x.message!!.contains("sin cifrar")); assertFalse(x.message!!.contains("s.invalid"))
    }

    @Test fun el_clic_solo_se_anota_para_emisoras_del_directorio() {
        val red = Red { "{}" }
        val d = directorio(red)
        d.anotarClic(RadioReglas.manual("https://s.invalid/x", "mía"))
        d.anotarClic(Emisora("../otra", "n", "https://s.invalid/x"))
        assertTrue(red.pedidos.isEmpty())
        d.anotarClic(Emisora("960e57c5-0601-11e8-ae97-52543be04c81", "n", "https://s.invalid/x"))
        assertTrue(red.pedidos.single().endsWith("/json/url/960e57c5-0601-11e8-ae97-52543be04c81"))
    }

    @Test fun la_red_real_rechaza_http_y_las_respuestas_sin_fin() {
        assertThrows(IOException::class.java) { DirectorioRadio.traerPorRed("http://s.invalid/x", "a", 10) }
        assertThrows(IOException::class.java) { DirectorioRadio.leerAcotado(ByteArray(100).inputStream(), 10) }
        assertEquals("hola", DirectorioRadio.leerAcotado("hola".toByteArray().inputStream(), 10))
    }
}
