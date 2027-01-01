package mx.isma.winampbolsillo

import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Bloque 2 (B4): CSV de playlists sobre el mismo reconocedor que M3U, y reanudación del completado (B5). */
class CsvTest {
    private val base: File = Files.createTempDirectory("csv").toFile()
    private val dir = File(base, "playlists").apply { mkdirs() }

    @Before fun antes() { ColaGuard.reiniciar() }
    @After fun despues() { ColaGuard.reiniciar(); base.deleteRecursively() }

    private fun leer(t: String) = LectorCsv.leer(t.toByteArray().inputStream())
    private fun error(t: String): String = assertThrows(M3uException::class.java) { leer(t) }.message!!
    private fun plan(c: Csv, vararg cands: Candidate) = ImportacionLista.planificar(c.entradas, cands.groupBy { it.nombre.lowercase() })
    private fun doc(vararg p: TrackMeta) = PlaylistDoc("L", p.map { it.uri }, 0, 0, p.toList(), emptyMap())

    @Test fun ida_y_vuelta_conserva_orden_repetidas_perdidas_acentos_comas_comillas_y_saltos() {
        val a = TrackMeta("content://x/1", "Canción, \"uno\".mp3", 10, 2000, "Línea 1\nLínea 2", "Beyoncé; y \"otros\"", "ab".repeat(32))
        val sinNada = TrackMeta(ReferenciaM3u.uri("perdida.mp3"), "perdida.mp3")
        val e = CsvLista.preparar(doc(a, sinNada, a))
        assertNull(e.noReimportable); assertEquals(3, e.total)
        val texto = String(e.bytes, Charsets.UTF_8)
        assertTrue(texto.startsWith("\uFEFFposicion,archivo,titulo,artista,duracion_ms,tamano_bytes,huella_parcial\r\n"))
        assertTrue(texto.contains("\r\n2,perdida.mp3,,,,,\r\n"))             // lo desconocido va vacío
        assertFalse(texto.contains("content://")); assertFalse(texto.contains("kosmofonic"))
        val c = LectorCsv.leer(e.bytes.inputStream())
        assertEquals(listOf(a.nombre, "perdida.mp3", a.nombre), c.entradas.map { it.nombre })
        assertEquals(a.titulo, c.entradas[0].titulo); assertEquals(a.artista, c.entradas[0].artista)
        assertEquals(2000L, c.entradas[0].duracionMs); assertEquals(10L, c.entradas[0].bytes); assertEquals(a.huella, c.entradas[0].huella)
        assertNull(c.entradas[1].titulo); assertNull(c.entradas[1].bytes); assertNull(c.entradas[1].duracionMs)
        assertEquals(1, c.repetidas)
    }

    @Test fun lo_que_parece_formula_se_neutraliza_y_vuelve_exacto() {
        val peligrosos = listOf("=HYPERLINK(\"x\")", "+1", "-A", "@SUM(A1)", "'=ya protegido", "＝ancho", "\tTab")
        for (t in peligrosos) {
            val e = CsvLista.preparar(doc(TrackMeta("content://x/1", "a.mp3", titulo = t)))
            val celda = String(e.bytes, Charsets.UTF_8).substringAfter("a.mp3,")
            assertTrue(t, celda.startsWith("'") || celda.startsWith("\"'"))
            assertEquals(t, LectorCsv.leer(e.bytes.inputStream()).entradas.single().titulo)
        }
        // En un CSV ajeno el apóstrofo es parte del dato.
        assertEquals("'=x", leer("title\n'=x\n").entradas.single().titulo)
    }

    @Test fun un_csv_generico_se_reconoce_por_sus_columnas_y_lo_explica() {
        val c = leer("#;Track Name;Artist Name(s);Duration (ms);Track URI\n2;Segunda;B;1000;s:2\n1;Primera;A;3:05;s:1\n")
        assertEquals(';', c.separador)
        assertEquals(listOf("Primera", "Segunda"), c.entradas.map { it.titulo })
        assertEquals(listOf("#", "Track Name", "Artist Name(s)", "Duration (ms)"), c.reconocidas.map { it.first })
        assertEquals(listOf("Track URI"), c.ignoradas)
        assertTrue(c.explicacion().contains("punto y coma")); assertTrue(c.explicacion().contains("Track URI"))
        assertEquals(1000L, c.entradas[1].duracionMs)
        assertNull(c.entradas[0].duracionMs)                                   // «3:05» en una columna de milisegundos no se adivina
        assertTrue(c.avisos.any { "no entendí" in it })
        assertEquals(185_000L, leer("title,duration\nx,3:05\n").entradas.single().duracionMs)
    }

    @Test fun rutas_y_campos_vacios_y_orden_dudoso() {
        val c = leer("pos,path,title\n1,C:\\Musica\\a.mp3,\n1,https://h/x.mp3,Red\n3,,\n\n")
        assertEquals(listOf("a.mp3", null, null), c.entradas.map { it.nombre })
        assertTrue(c.entradas[1].red)
        assertEquals("Entrada sin datos 3", c.entradas[2].original)
        assertTrue(c.avisos.any { "orden" in it })
    }

    @Test fun archivos_inseguros_desmesurados_o_mal_formados_se_rechazan_enteros() {
        assertTrue(error("title,artist\n\"sin cerrar,x\n").contains("comillas"))
        assertTrue(error("title\n\"a\"b\n").contains("después de cerrar"))
        assertTrue(error("title,artist\nsolo\n").contains("columnas"))
        assertTrue(error("title\na\u0000b\n").contains("no son texto"))
        assertTrue(error("a,b\n1,2\n").contains("No reconozco"))
        assertTrue(error("title\n").contains("no tiene canciones"))
        assertTrue(error("title\n" + "x".repeat(LectorCsv.MAX_CELDA + 1)).contains("celda"))
        assertTrue(error("title" + ",c".repeat(LectorCsv.MAX_COLUMNAS) + "\n").contains("columnas"))
        assertTrue(error("title\n" + "a\n".repeat(LectorCsv.MAX_FILAS + 1)).contains("${LectorCsv.MAX_FILAS}"))
        assertTrue(error("title\n" + "a".repeat(LectorCsv.MAX_BYTES)).contains("MB"))
        for (b in listOf(byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 1, 0), "title\nCanción".toByteArray(Charsets.ISO_8859_1)))
            assertThrows(M3uException::class.java) { LectorCsv.leer(b.inputStream()) }
    }

    @Test fun ambiguas_y_perdidas_quedan_para_revisar_sin_sustituir_nada() {
        val c = leer("archivo,tamano_bytes,huella_parcial\na.mp3,5,${"a".repeat(64)}\nb.mp3,,\nc.mp3,,\n")
        val p = plan(c, Candidate("u:a", "a.mp3", 5, huella = "a".repeat(64)), Candidate("u:b1", "b.mp3", 1), Candidate("u:b2", "b.mp3", 2))
        assertTrue(p.doc.uris.all { ReferenciaM3u.es(it) })                    // ni la coincidencia fuerte se aplica sola
        assertEquals(1, p.conUna); assertEquals(1, p.conVarias); assertEquals(1, p.sinArchivo)
        assertEquals(Nivel.FUERTE, p.pendientes[0].nivel)
        var pedidas = 0
        ImportacionLista.planificar(c.entradas, mapOf("a.mp3" to listOf(Candidate("u:a", "a.mp3", 5)), "b.mp3" to listOf(Candidate("u:b", "b.mp3", 1)))) { pedidas++; null }
        assertEquals(1, pedidas)                                               // solo se calcula huella donde la lista trae una
        // Solo título: no se propone ningún archivo por parecido.
        val t = plan(leer("title,artist\nCanción a,X\n"), Candidate("u:a", "Canción a.mp3", 5))
        assertEquals(1, t.sinArchivo)
    }

    @Test fun importar_crea_una_lista_independiente_conserva_pendientes_y_no_toca_la_cola() {
        ContenidoCola.guardar(dir, base, listOf("q1", "q2"), 1, 500)
        val cola = File(dir, PlaylistRepo.CURRENT); val antes = cola.readBytes()
        val p = plan(leer("archivo,titulo\na.mp3,Uno\nz.mp3,Dos\na.mp3,Uno\n"), Candidate("u:a", "a.mp3", 5))
        val r = ImportacionM3u.guardar(dir, base, "Importada", p) as ResultadoImportacion.Creada
        assertArrayEquals(antes, cola.readBytes())
        val d = PlaylistRepo(dir).documento(r.archivo)!!
        assertEquals(3, d.uris.size); assertEquals(d.uris[0], d.uris[2])
        assertEquals(listOf("Uno", "Dos", "Uno"), d.pistas!!.map { it.titulo })
        assertEquals(3, PendientesStore.cargar(base).size)                     // también la que no tiene candidatas
        val otraVez = LectorCsv.leer(CsvLista.preparar(d).bytes.inputStream())
        assertEquals(listOf("a.mp3", "z.mp3", "a.mp3"), otraVez.entradas.map { it.nombre })
    }

    @Test fun un_titulo_sin_archivo_sobrevive_a_la_ida_y_vuelta_sin_inventar_nombre() {
        val p = plan(leer("title,artist\nAC/DC en vivo,X\n"))
        val e = CsvLista.preparar(p.doc)
        assertEquals(1, e.sinNombre)
        val c = LectorCsv.leer(e.bytes.inputStream()).entradas.single()
        assertNull(c.nombre); assertEquals("AC/DC en vivo", c.titulo); assertEquals("X", c.artista)
        assertTrue(c.original.startsWith("X - AC"))
    }

    // ---------- B5 ----------
    @Test fun despues_de_cancelar_se_puede_reanudar_y_lo_anterior_no_revive() {
        val c = ControlBarrido()
        assertFalse(c.reanudar())                                              // sin cancelar no hay nada que repetir
        val antes = c.turno()
        c.cancelar()
        assertTrue(c.cancelado); assertFalse(c.vigente(antes))
        assertTrue(c.reanudar()); assertFalse(c.cancelado)
        assertFalse(c.reanudar())                                              // dos toques no lanzan dos recorridos
        assertFalse(c.vigente(antes)); assertTrue(c.vigente(c.turno()))
    }

    @Test fun comillas_sueltas_en_una_celda_sin_comillas_se_rechazan() {
        for (t in listOf("title,artist\nDisco 12\",x\n", "title\nab\"cd\"\n", "ti\"tle\nx\n", "title\n \"con espacio\"\n"))
            assertTrue(t, error(t).contains("comillas"))
        assertEquals("Disco 12\"", leer("title\n\"Disco 12\"\"\"\n").entradas.single().titulo)
    }

    @Test fun las_formulas_con_espacios_o_tabuladores_delante_tambien_se_protegen_y_vuelven_igual() {
        for (t in listOf(" =1+1", "   +2", "\t=cmd", " \t-3", "\u00A0@x", "\u3000=y")) {
            val protegido = CsvLista.protegido(t)
            assertTrue(t, protegido.startsWith("'"))
            assertEquals(t, t, CsvLista.desprotegido(protegido))
        }
        for (t in listOf("  Canción normal", " 'Round Midnight", "a =b")) assertEquals(t, CsvLista.protegido(t))
    }
}
