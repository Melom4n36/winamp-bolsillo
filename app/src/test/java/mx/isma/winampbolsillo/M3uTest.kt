package mx.isma.winampbolsillo

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Importación M3U (JVM, archivos sintéticos reales). NO prueba Android, el selector, las pantallas ni el reproductor. */
class M3uTest {
    private val raiz: File = Files.createTempDirectory("m3u").toFile()
    private val listas = File(raiz, "playlists").apply { mkdirs() }
    private val repo = PlaylistRepo(listas)
    @After fun limpiar() { ColaGuard.liberar(); raiz.deleteRecursively() }

    private fun leer(texto: String) = LectorM3u.leer(texto.toByteArray(Charsets.UTF_8).inputStream())
    private fun leer(b: ByteArray) = LectorM3u.leer(b.inputStream())
    private fun error(f: () -> Unit): String = try { f(); throw AssertionError("debía fallar") } catch (e: M3uException) { e.message!! }
    private fun cand(u: String, n: String) = Candidate(u, n, 1000)
    private val vacio = emptyMap<String, List<Candidate>>()
    private fun crear(nombre: String, m: M3u, porNombre: Map<String, List<Candidate>> = vacio) =
        ImportacionM3u.guardar(listas, raiz, nombre, ImportacionM3u.planificar(m, porNombre))
    private fun creada(r: ResultadoImportacion) = r as? ResultadoImportacion.Creada ?: throw AssertionError((r as ResultadoImportacion.Fallo).motivo)
    private fun motivo(r: ResultadoImportacion) = (r as ResultadoImportacion.Fallo).motivo

    // ------------------------------------------------------------ lectura

    @Test fun utf8_con_bom_saltos_mezclados_y_comentarios() {
        val m = leer("\uFEFF# comentario\r\nuno.mp3\r\n\r\n   \ndos.mp3\rtres.mp3\n")
        assertEquals(listOf("uno.mp3", "dos.mp3", "tres.mp3"), m.entradas.map { it.original })
    }

    @Test fun m3u_extendido_con_nombre_duracion_titulo_y_atributos() {
        val m = leer("#EXTM3U\n#PLAYLIST:Viaje largo\n#EXTINF:215,Artista - Canción, parte 2\na.mp3\n#EXTINF:-1 tvg-name=\"x,y\",Sin duración\nb.mp3\nc.mp3")
        assertEquals("Viaje largo", m.nombre)
        assertEquals(listOf("Artista - Canción, parte 2", "Sin duración", null), m.entradas.map { it.titulo })
        assertEquals(listOf(215000L, null, null), m.entradas.map { it.duracionMs })
        assertEquals(0, m.metadatosMalos)
    }

    @Test fun extinf_mal_formado_conserva_la_cancion_sin_heredar_datos() {
        val m = leer("#EXTINF:100,Bueno\n#EXTINF:abc\na.mp3\n")
        assertEquals("a.mp3", m.entradas.single().original)
        assertNull(m.entradas.single().titulo)
        assertEquals(1, m.metadatosMalos)
    }

    @Test fun rutas_relativas_windows_android_espacios_y_acentos() {
        val rutas = listOf("..\\Música\\Canción número 1.mp3", "C:\\Users\\Isma\\Mi música\\Año+1 100%.mp3",
            "/storage/emulated/0/Music/ñandú #2.flac", "file:///C:/M%C3%BAsica/uno%20dos.mp3", "\\\\servidor\\musica\\tres.mp3")
        val m = leer(rutas.joinToString("\n") { it })
        assertEquals(rutas, m.entradas.map { it.original })
        assertEquals(listOf("Canción número 1.mp3", "Año+1 100%.mp3", "ñandú #2.flac", "uno dos.mp3", "tres.mp3"),
            rutas.map { ReferenciaM3u.nombreDeArchivo(it) })
        for (r in rutas) {
            val u = ReferenciaM3u.uri(r)
            assertTrue(u.startsWith("kosmofonic-m3u://ruta/"))
            assertEquals(r, ReferenciaM3u.original(u))
        }
        assertEquals(3, m.deWindows)
        assertEquals(0, m.deRed)
    }

    @Test fun las_entradas_de_red_se_marcan_y_no_quedan_como_direccion_abrible() {
        val m = leer("http://ejemplo.invalid/a.mp3?k=1\nHTTPS://ejemplo.invalid/radio.m3u8\nrtsp://x.invalid/y\nlocal.mp3")
        assertEquals(3, m.deRed)
        val plan = ImportacionM3u.planificar(m, mapOf("a.mp3" to listOf(cand("c1", "a.mp3"))))
        assertEquals(3, plan.deRed)
        assertEquals(listOf(3), plan.pendientes.map { it.indice })            // solo la local se revisa
        for (u in plan.doc.uris.take(3)) {
            assertTrue(u.startsWith("kosmofonic-m3u://red/"))
            assertTrue(runCatching { java.net.URL(u) }.exceptionOrNull() is java.net.MalformedURLException)
            assertTrue(!u.substringAfterLast('/').endsWith(".m3u8"))
            assertTrue(ReferenciaM3u.etiqueta(u).startsWith("Red (no compatible)"))
        }
    }

    @Test fun vacio_binario_otra_codificacion_y_hls_se_rechazan() {
        assertTrue(error { leer("") }.contains("ninguna"))
        assertTrue(error { leer("#EXTM3U\n# nada\n") }.contains("ninguna"))
        assertTrue(error { leer(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00, 0x00)) }.contains("no son texto"))
        assertTrue(error { leer("Canción.mp3".toByteArray(Charsets.ISO_8859_1)) }.contains("UTF-8"))
        assertTrue(error { leer(byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x61, 0x00)) }.contains("UTF-16"))
        assertTrue(error { leer("#EXTM3U\n#EXT-X-VERSION:3\nseg.ts\n") }.contains("HLS"))
    }

    @Test fun limites_de_tamano_linea_y_entradas() {
        assertTrue(error { leer(ByteArray(LectorM3u.MAX_BYTES + 1) { 'a'.code.toByte() }) }.contains("MB"))
        assertTrue(error { leer("a".repeat(LectorM3u.MAX_LINEA + 1)) }.contains("caracteres"))
        assertTrue(error { leer("é".repeat(1000) + ".mp3") }.contains("demasiado larga"))
        assertTrue(error { leer("a.mp3\n".repeat(LectorM3u.MAX_ENTRADAS + 1)) }.contains("entradas"))
        assertEquals(LectorM3u.MAX_ENTRADAS, leer("a.mp3\n".repeat(LectorM3u.MAX_ENTRADAS)).entradas.size)
    }

    @Test fun la_lista_guardada_cabe_en_un_respaldo() {
        val larga = "é".repeat(300) + ".mp3"
        assertTrue(error { leer("$larga\n".repeat(2000)) }.contains("respaldo"))
        val grande = leer("$larga\n".repeat(1000))
        creada(crear("Grande", grande))
        assertTrue(repo.files().single().length() < BackupLimits.MAX_JSON / 2)
    }

    // ------------------------------------------------------------ propuestas y guardado

    @Test fun conserva_orden_repetidas_ausentes_y_nada_se_sustituye() {
        val m = leer("b.mp3\nno-esta.mp3\na.mp3\nb.mp3\n")
        assertEquals(1, m.repetidas)
        val r = creada(crear("Viaje", m, mapOf("b.mp3" to listOf(cand("c-b", "b.mp3")), "a.mp3" to listOf(cand("x/a", "a.mp3"), cand("y/a", "a.mp3")))))
        val l = PlaylistRepo(listas).load("Viaje")!!                              // vuelta a cargar
        assertEquals(listOf("b.mp3", "no-esta.mp3", "a.mp3", "b.mp3"), l.uris.map { ReferenciaM3u.original(it) })
        assertTrue(l.uris.all { ReferenciaM3u.es(it) })                           // ni siquiera la única candidata se asigna
        val p = PendientesStore.cargar(raiz)
        assertEquals(4, p.size); assertEquals(r.porRevisar, 4)
        assertEquals(listOf(1, 0, 2, 1), p.map { it.candidatas.size })
        assertEquals(Veredicto.AMBIGUA, p[2].veredicto)
        assertEquals(2, p[0].copias)
        assertTrue(p.all { it.lista == r.archivo })
    }

    @Test fun confirmar_despues_cambia_solo_esa_posicion_y_muestra_la_ruta_original() {
        val c = cand("content://elegida", "b.mp3")
        val r = creada(crear("Viaje", leer("#EXTINF:10,Titulo B\nC:\\x\\b.mp3\nC:\\x\\b.mp3\n"), mapOf("b.mp3" to listOf(c))))
        val p = PendientesStore.cargar(raiz).first { it.indice == 1 }
        val texto = Presentacion.texto(Presentacion.referencia(p))
        assertTrue(texto, texto.contains("C:\\x\\b.mp3"))
        val primera = PendientesStore.cargar(raiz).first { it.indice == 0 }
        assertTrue(Presentacion.texto(Presentacion.referencia(primera)).contains("Titulo B"))
        assertTrue(Presentacion.detalle(1, p.referencia, p.referencia!!, c).contains("la lista M3U solo aporta la ruta"))
        val puertos = PuertosArchivo(listas) { x, _ -> x }
        assertTrue(RevisionPendientes.confirmarGuardada(raiz, p, c, puertos) is RevisionPendientes.Resultado.Aplicada)
        val uris = repo.load("Viaje")!!.uris
        assertEquals("content://elegida", uris[1])
        assertEquals("C:\\x\\b.mp3", ReferenciaM3u.original(uris[0]))
        assertEquals(listOf(0), PendientesStore.cargar(raiz).filter { it.lista == r.archivo }.map { it.indice })
    }

    @Test fun reconectar_reutiliza_la_lista_importada_y_omite_la_red() {
        creada(crear("Viaje", leer("http://x.invalid/a.mp3\nC:\\a.mp3")))
        val doc = PlaylistCodec.parse(repo.files().single().readText())
        val plan = Reconectar.planificar("Viaje.json", doc, mapOf("a.mp3" to listOf(cand("n", "a.mp3"))), { false }, { _, _ -> false }, { null }, { null })
        assertEquals(listOf(1), plan.pendientes.map { it.indice })
        assertEquals(listOf("n"), plan.pendientes.single().candidatas.map { it.uri })
    }

    @Test fun no_toca_la_cola_ni_los_pendientes_de_otras_listas() {
        val cola = File(listas, PlaylistRepo.CURRENT).apply { writeText("{\"uris\":[\"q\"],\"index\":0,\"position\":5}") }
        val antes = cola.readBytes()
        val ajeno = Pendiente("Otra.json", 0, "u", "u.mp3", Veredicto.PERDIDA, emptyList(), "m")
        PendientesStore.guardar(raiz, listOf(ajeno))
        ImportacionM3u.planificar(leer("a.mp3"), vacio)                           // cancelar: planificar no escribe
        assertEquals(listOf(ajeno), PendientesStore.cargar(raiz))
        assertTrue(repo.names().isEmpty())
        creada(crear("Viaje", leer("a.mp3")))
        assertArrayEquals(antes, cola.readBytes())
        assertEquals(listOf("Otra.json", "Viaje.json"), PendientesStore.cargar(raiz).map { it.lista })
    }

    @Test fun nombre_ocupado_no_sobrescribe_y_se_sugiere_otro() {
        repo.save("Viaje", listOf("original"))
        assertTrue(motivo(crear("viaje", leer("a.mp3"))).contains("Ya existe"))
        assertEquals(listOf("original"), repo.load("Viaje")!!.uris)
        assertEquals("Viaje (2)", ImportacionM3u.nombreSugerido(leer("a.mp3"), "Viaje.m3u8") { repo.existe(it) })
        assertTrue(PendientesStore.cargar(raiz).isEmpty())
    }

    @Test fun una_lista_antigua_sin_nombre_guardado_no_se_pisa() {
        val vieja = File(listas, "a_b.json").apply { writeText("{\"uris\":[\"vieja\"]}") }
        val r = creada(crear("a/b", leer("n.mp3")))
        assertEquals("a_b (2).json", r.archivo)
        assertEquals(listOf("vieja"), PlaylistCodec.parse(vieja.readText()).uris)
    }

    @Test fun un_archivo_reutilizado_no_hereda_revisiones_viejas() {
        PendientesStore.guardar(raiz, listOf(Pendiente("Viaje.json", 0, ReferenciaM3u.uri("a.mp3"), "a.mp3", Veredicto.CONFIRMAR,
            listOf(cand("vieja", "a.mp3")), "m")))
        creada(crear("Viaje", leer("a.mp3")))
        val p = PendientesStore.cargar(raiz).single()
        assertTrue(p.candidatas.isEmpty() && p.anteriores.isEmpty())
    }

    @Test fun si_falla_la_escritura_de_la_lista_no_queda_nada() {
        File(listas, "Viaje.json.tmp").mkdirs()
        assertTrue(motivo(crear("Viaje", leer("a.mp3"))).contains("No se creó nada"))
        assertTrue(repo.names().isEmpty())
        assertTrue(PendientesStore.cargar(raiz).isEmpty())
    }

    @Test fun si_fallan_los_pendientes_la_lista_se_retira() {
        File(raiz, "restauracion").writeText("esto impide crear la carpeta")
        assertTrue(motivo(crear("Viaje", leer("a.mp3"))).contains("La playlist no se creó"))
        assertTrue(repo.names().isEmpty())
    }

    @Test fun con_restauracion_en_curso_no_se_crea() {
        ColaGuard.congelar { }
        assertEquals(ImportacionM3u.RESTAURANDO, motivo(crear("Viaje", leer("a.mp3"))))
        ColaGuard.liberar()
        assertTrue(repo.names().isEmpty())
        creada(crear("Viaje", leer("a.mp3")))
    }
}
