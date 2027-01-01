package mx.isma.winampbolsillo

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Radio: reglas de direcciones, favoritas, recientes y lugares (JVM puro). */
class RadioModeloTest {
    private fun e(id: String, url: String = "https://ejemplo.invalid/$id", nombre: String = "Emisora $id") = Emisora(id, nombre, url)
    private fun carpeta() = Files.createTempDirectory("radio").toFile()

    @Test fun solo_se_admiten_http_y_https_sin_credenciales_ni_claves() {
        assertNull(RadioReglas.motivoDireccionInvalida("https://ejemplo.invalid:8443/vivo?codec=mp3"))
        assertNull(RadioReglas.motivoDireccionInvalida("http://ejemplo.invalid/vivo"))
        for (mala in listOf("", "ftp://ejemplo.invalid/a", "file:///sdcard/a.mp3", "content://medios/1", "javascript:alert(1)",
            "https://ana:clave@ejemplo.invalid/vivo", "https://ejemplo.invalid/vivo?token=abc123", "https://ejemplo.invalid/a b",
            "https:///sin-servidor", "https://ejemplo.invalid/" + "a".repeat(3000))) {
            val motivo = RadioReglas.motivoDireccionInvalida(mala)
            assertNotNull(mala.take(40), motivo)
            assertFalse("el motivo no repite la dirección", motivo!!.contains("clave@") || motivo.contains("abc123"))
        }
    }

    @Test fun una_direccion_http_solo_se_abre_cifrada() {
        assertEquals("https://ejemplo.invalid/vivo", RadioReglas.cifrada("http://ejemplo.invalid/vivo"))
        assertEquals("https://ejemplo.invalid/vivo", RadioReglas.cifrada("HTTP://ejemplo.invalid:80/vivo"))
        assertEquals("https://ejemplo.invalid:8000/x", RadioReglas.cifrada("http://ejemplo.invalid:8000/x"))
        assertEquals("https://ejemplo.invalid/x", RadioReglas.cifrada("https://ejemplo.invalid/x"))
        assertTrue(RadioReglas.eraSinCifrar("http://a.invalid"))
        assertFalse(RadioReglas.eraSinCifrar("https://a.invalid"))
    }

    @Test fun distingue_audio_directo_hls_y_listas() {
        assertEquals(TipoStream.DIRECTO, RadioReglas.tipo("https://a.invalid/vivo.mp3"))
        assertEquals(TipoStream.DIRECTO, RadioReglas.tipo("https://a.invalid:8000/stream"))
        assertEquals(TipoStream.HLS, RadioReglas.tipo("https://a.invalid/x/index.m3u8?s=1"))
        assertEquals(TipoStream.HLS, RadioReglas.tipo("https://a.invalid/x", marcadaHls = true))
        assertEquals(TipoStream.LISTA, RadioReglas.tipo("https://a.invalid/radio.PLS"))
        assertEquals(TipoStream.LISTA, RadioReglas.tipo("https://a.invalid/radio.m3u"))
    }

    @Test fun lee_la_primera_entrada_utilizable_de_una_lista() {
        assertEquals("https://a.invalid/1", RadioReglas.leerLista("[playlist]\nNumberOfEntries=2\nFile1=https://a.invalid/1\nFile2=https://a.invalid/2\n").destino)
        assertEquals("http://b.invalid/vivo", RadioReglas.leerLista("#EXTM3U\n#EXTINF:-1,Nombre\r\nfile:///no\r\nhttp://b.invalid/vivo\r\n").destino)
        assertNull(RadioReglas.leerLista("<html>no es una lista</html>").destino)
        assertTrue(RadioReglas.leerLista("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nbaja.m3u8\n").esHls)
    }

    @Test fun reconoce_servidores_de_la_red_local() {
        for (l in listOf("http://localhost/a", "http://127.0.0.1/a", "https://192.168.1.1/a", "https://10.0.0.2/a", "https://172.20.0.1/a", "https://nas.local/a"))
            assertTrue(l, RadioReglas.esServidorLocal(l))
        for (f in listOf("https://172.40.0.1/a", "https://ejemplo.invalid/a", "https://8.8.8.8/a")) assertFalse(f, RadioReglas.esServidorLocal(f))
    }

    @Test fun oculta_usuario_y_parametros_en_los_registros() {
        val t = "Error en https://ana:secreta@a.invalid/vivo y en http://b.invalid/x?token=zzz&k=1 (fin)"
        val o = RadioReglas.ocultarSecretos(t)
        assertFalse(o.contains("secreta")); assertFalse(o.contains("zzz")); assertFalse(o.contains("ana:"))
        assertTrue(o.contains("a.invalid/vivo")); assertTrue(o.contains("(fin)"))
    }

    @Test fun una_fila_del_directorio_incompleta_se_acepta_si_se_puede_escuchar() {
        val e = RadioReglas.deDirectorio(mapOf("stationuuid" to "abc-1", "name" to "  Sola  ", "url" to "https://a.invalid/s", "url_resolved" to ""))!!
        assertEquals("Sola", e.nombre); assertEquals("", e.pais); assertEquals("", e.detalle()); assertEquals(0, e.kbps)
        val c = RadioReglas.deDirectorio(mapOf("stationuuid" to "abc-2", "name" to "Dos", "url" to "https://a.invalid/lista.pls",
            "url_resolved" to "https://b.invalid/vivo", "country" to "Mexico", "countrycode" to "mx", "state" to "Jalisco",
            "tags" to "pop,rock,latina,extra", "bitrate" to 128L, "hls" to 1L))!!
        assertEquals("https://b.invalid/vivo", c.url); assertEquals("MX", c.codigoPais); assertEquals(128, c.kbps); assertTrue(c.hls)
        assertEquals("Mexico · Jalisco · pop, rock, latina", c.detalle())
    }

    @Test fun una_fila_sin_nombre_direccion_o_identificador_se_omite() {
        val base = mapOf("stationuuid" to "x", "name" to "N", "url" to "https://a.invalid/s")
        assertNotNull(RadioReglas.deDirectorio(base))
        for (mala in listOf(base - "stationuuid", base - "name", base - "url", base + ("name" to "  "), base + ("url" to "ftp://a.invalid"),
            base + ("url" to "https://192.168.0.5/s"), base + ("stationuuid" to "../../x"))) assertNull(mala.toString(), RadioReglas.deDirectorio(mala))
        assertNull(RadioReglas.deDirectorio("texto"))
    }

    @Test fun favoritas_y_recientes_se_acotan_sin_repetir() {
        var l = LibroRadio().alternarFavorita(e("a"))!!
        assertTrue(l.esFavorita(e("a")))
        l = l.alternarFavorita(e("a"))!!
        assertFalse(l.esFavorita(e("a")))
        repeat(LibroRadio.MAX_RECIENTES + 5) { l = l.anotarReciente(e("r$it")) }
        l = l.anotarReciente(e("r10"))
        assertEquals(LibroRadio.MAX_RECIENTES, l.recientes.size)
        assertEquals("r10", l.recientes.first().id)
        assertEquals(1, l.recientes.count { it.id == "r10" })
        val llena = LibroRadio(favoritas = (1..LibroRadio.MAX_FAVORITAS).map { e("f$it") })
        assertNull(llena.alternarFavorita(e("otra")))
        assertNotNull(llena.alternarFavorita(e("f1")))
    }

    @Test fun combinar_conserva_lo_local_y_solo_anade_lo_que_falta() {
        val local = LibroRadio(listOf(e("a", nombre = "Mi nombre"), e("b")))
        val c = local.combinar(LibroRadio(listOf(e("a", nombre = "Otro"), e("z", url = "https://ejemplo.invalid/b"), e("c"))))
        assertEquals(listOf("a", "b", "c"), c.libro.favoritas.map { it.id })
        assertEquals("Mi nombre", c.libro.favoritas[0].nombre)
        assertEquals(1, c.anadidas); assertEquals(2, c.yaEstaban); assertEquals(0, c.sinLugar)
    }

    @Test fun guardar_y_leer_ida_y_vuelta_y_las_entradas_malas_se_cuentan() {
        val manual = RadioReglas.manual("https://a.invalid/vivo", "Casa")
        val l = LibroRadio(listOf(manual), listOf(e("r")))
        val leido = LibroRadio.leer(l.aTexto())
        assertEquals(l, leido.libro); assertEquals(0, leido.descartadas)
        val sucio = """{"version":1,"favoritas":[{"id":"ok","nombre":"Bien","url":"https://a.invalid/1"},
            {"id":"mal","nombre":"Con clave","url":"https://u:p@a.invalid/2"},{"id":"x"}],"recientes":[]}"""
        val r = LibroRadio.leer(sucio)
        assertEquals(listOf("ok"), r.libro.favoritas.map { it.id }); assertEquals(2, r.descartadas)
        assertThrows(BackupException::class.java) { LibroRadio.leer("""{"uris":[]}""") }
    }

    @Test fun un_archivo_danado_usa_la_copia_y_sin_copia_no_se_pisa() {
        val base = carpeta()
        try {
            assertEquals(LibroRadio(), LibroRadio.deDisco(base))
            val f = File(base, LibroRadio.RUTA).apply { parentFile!!.mkdirs(); writeText("{roto") }
            assertNull("dañado y sin copia: nadie escribe encima", LibroRadio.deDisco(base))
            val r = LibroRadio.cambiarEnDisco(base) { it.anotarReciente(e("n")) }
            assertNull(r.libro); assertNotNull(r.problema); assertEquals("{roto", f.readText())
            File(f.path + ".bak").writeText(LibroRadio(listOf(e("c"))).aTexto())
            assertEquals(listOf("c"), LibroRadio.deDisco(base)!!.favoritas.map { it.id })
            ColaGuard.reiniciar()
            assertNull(LibroRadio.cambiarEnDisco(base) { it.anotarReciente(e("n")) }.problema)
            assertEquals("la copia buena no se pisó con la dañada", listOf("c"), LibroRadio.leer(File(f.path + ".bak").readText()).libro.favoritas.map { it.id })
            assertEquals(listOf("n"), LibroRadio.deDisco(base)!!.recientes.map { it.id })
        } finally { base.deleteRecursively(); ColaGuard.reiniciar() }
    }

    @Test fun cada_pais_cae_en_una_parte_del_mundo_y_se_ordenan_por_nombre() {
        assertEquals(RadioLugares.Continente.AMERICA_CENTRAL, RadioLugares.continente("mx"))
        assertEquals(RadioLugares.Continente.AMERICA_SUR, RadioLugares.continente("AR"))
        assertEquals(RadioLugares.Continente.EUROPA, RadioLugares.continente("ES"))
        assertEquals(RadioLugares.Continente.ASIA, RadioLugares.continente("JP"))
        assertEquals(RadioLugares.Continente.OTROS, RadioLugares.continente("ZZ"))
        val g = RadioLugares.agrupar(listOf(PaisRadio("ES", "Spain", 1), PaisRadio("DE", "Germany", 2), PaisRadio("MX", "Mexico", 3)))
        assertEquals(listOf(RadioLugares.Continente.AMERICA_CENTRAL, RadioLugares.continente("DE")), g.map { it.first })
        assertEquals(listOf("Germany", "Spain"), g.last().second.map { it.nombre })
        // Ningún código está en dos partes.
        val todos = ('A'..'Z').flatMap { a -> ('A'..'Z').map { "$a$it" } }.filter { RadioLugares.continente(it) != RadioLugares.Continente.OTROS }
        assertTrue(todos.size > 200)
    }
    @Test fun un_libro_parcial_no_se_reescribe_ni_se_sustituye_por_la_copia() {
        val base = carpeta()
        try {
            val parcial = """{"version":1,"favoritas":[{"id":"ok","nombre":"Bien","url":"https://a.invalid/1"},{"id":"x"}],"recientes":[]}"""
            val f = File(base, LibroRadio.RUTA).apply { parentFile!!.mkdirs(); writeText(parcial) }
            val bak = File(f.path + ".bak").apply { writeText(LibroRadio(listOf(e("antigua"))).aTexto()) }
            val antes = bak.readText()
            assertNull(LibroRadio.deDisco(base))
            val cambio = LibroRadio.cambiarEnDisco(base) { it.anotarReciente(e("nueva")) }
            assertNotNull(cambio.problema)
            assertEquals(parcial, f.readText())
            assertEquals(antes, bak.readText())
        } finally { base.deleteRecursively(); ColaGuard.reiniciar() }
    }

}
