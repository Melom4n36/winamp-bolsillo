package mx.isma.winampbolsillo

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files

/** Exportación M3U8 y recorrido completo (JVM). El proveedor de documentos y las carpetas de Android son SIMULADOS. */
class ExportarM3uTest {
    private val base: File = Files.createTempDirectory("exportar").toFile()
    private val dir = File(base, "playlists").apply { mkdirs() }
    private val repo get() = PlaylistRepo(dir, base)
    @After fun limpiar() { base.deleteRecursively() }

    private fun doc(vararg uris: String, pistas: List<TrackMeta>? = null) = PlaylistDoc("L", uris.toList(), 0, 0, pistas, emptyMap())
    private fun texto(x: ExportacionLista) = x.bytes.toString(Charsets.UTF_8)
    private fun lineas(x: ExportacionLista) = texto(x).split('\n').filter { it.isNotEmpty() && !it.startsWith("#") }
    private fun leer(b: ByteArray) = LectorM3u.leer(b.inputStream())
    private fun importar(nombre: String, b: ByteArray, porNombre: Map<String, List<Candidate>> = emptyMap()) =
        ImportacionM3u.guardar(dir, base, nombre, ImportacionM3u.planificar(leer(b), porNombre)) as ResultadoImportacion.Creada

    @Test fun las_referencias_sin_resolver_salen_como_venian_y_nunca_el_esquema_interno() {
        val originales = listOf("C:\\Música\\Año 100% #1.mp3", "..\\otra carpeta\\b?.mp3", "http://x.invalid/radio.mp3?a=1&b=%20",
            "file:///C:/m/c%20d.mp3", "C:\\Música\\Año 100% #1.mp3", "\\\\srv\\m\\e.mp3")
        val uris = originales.map { ReferenciaM3u.uri(it) }
        val x = ExportacionM3u.preparar("Viaje", doc(*uris.toTypedArray()))
        assertEquals(originales, lineas(x))
        assertTrue("kosmofonic-m3u" !in texto(x))
        assertEquals(5, x.originales); assertEquals(1, x.deRed); assertNull(x.noReimportable)
        assertTrue(texto(x).startsWith("#EXTM3U\n#PLAYLIST:Viaje\n"))
        assertTrue(x.resumen().contains("No garantizo"))
    }

    @Test fun titulo_y_duracion_solo_si_se_conocen() {
        val x = ExportacionM3u.preparar("L", doc("content://a/document/1", "content://a/document/2", "content://a/document/3", pistas = listOf(
            TrackMeta("content://a/document/1", "uno.mp3", duracionMs = 61_600, titulo = "Título\ncon salto", artista = "Ana"),
            TrackMeta("content://a/document/2", "dos.mp3", titulo = "Solo título"),
            TrackMeta("content://a/document/3", "tres.mp3"))))
        assertEquals("#EXTM3U\n#PLAYLIST:L\n#EXTINF:62,Ana - Título con salto\nuno.mp3\n#EXTINF:-1,Solo título\ndos.mp3\ntres.mp3\n", texto(x))
    }

    @Test fun ruta_relativa_solo_para_lo_comprobado_en_la_carpeta() {
        val a = "content://p/tree/primary%3AOtra/document/primary%3AMusic%2FRock%2FA%C3%B1o%20%231.mp3"
        val comprobada = "content://p/tree/primary%3AMusic/document/primary%3AMusic%2FRock%2FA%C3%B1o%20%231.mp3"
        assertEquals(ExportacionM3u.claveDocumento(a), ExportacionM3u.claveDocumento(comprobada))
        val indice = mapOf(ExportacionM3u.claveDocumento(comprobada)!! to "Rock/Año #1.mp3", "p|primary:Music/#tag/x.mp3" to "#tag/x.mp3")
        val fuera = "content://p/document/primary%3ADownload%2Fz.mp3"
        val media = "content://media/external/audio/media/15"
        val perdida = "content://media/external/audio/media/99"
        val x = ExportacionM3u.preparar("L", doc(a, "content://p/document/primary%3AMusic%2F%23tag%2Fx.mp3", fuera, media, perdida),
            rutaRelativa = { u -> ExportacionM3u.claveDocumento(u)?.let { indice[it] } },
            nombreDe = { u -> if (u == media) "Canción con espacios.mp3" else if (u == fuera) "z.mp3" else null })
        assertEquals(listOf("Rock/Año #1.mp3", "./#tag/x.mp3", "z.mp3", "Canción con espacios.mp3", perdida), lineas(x))
        assertEquals(listOf(2, 2, 1), listOf(x.relativas, x.soloNombre, x.internas))
        assertTrue(x.resumen().contains("NO las pueden abrir"))
        assertNull(ExportacionM3u.claveDocumento(media))
    }

    @Test fun rutas_de_archivo_y_direcciones_reales() {
        val x = ExportacionM3u.preparar("L", doc("file:///sdcard/Mi%20m%C3%BAsica/a+b.mp3", "https://x.invalid/a.mp3"))
        assertEquals(listOf("/sdcard/Mi música/a+b.mp3", "https://x.invalid/a.mp3"), lineas(x))
        assertEquals(1, x.deEsteEquipo); assertEquals(1, x.deRed)
    }

    @Test fun nombre_de_archivo_propuesto() {
        assertEquals("Rock_Pop.m3u8", ExportacionM3u.nombreArchivo("Rock/Pop"))
        assertEquals("-oculta.m3u8", ExportacionM3u.nombreArchivo("_oculta"))
        assertEquals("playlist.m3u8", ExportacionM3u.nombreArchivo("\u0001"))
    }

    @Test fun avisa_si_no_se_podria_reimportar() {
        val larga = "content://media/" + "x".repeat(3000)
        val x = ExportacionM3u.preparar("L", doc(larga))
        assertTrue(x.noReimportable != null && x.resumen().contains("no podrá"))
    }

    @Test fun importar_confirmar_exportar_y_reimportar() {
        val origen = "#EXTM3U\n#EXTINF:200,Primera\nC:\\m\\a.mp3\nb.mp3\nC:\\m\\a.mp3\nno está.mp3\nhttp://x.invalid/r\n".toByteArray()
        val elegida = Candidate("content://p/document/primary%3AMusic%2Fa.mp3", "a.mp3", 10)
        val r = importar("Viaje", origen, mapOf("a.mp3" to listOf(elegida)))
        val p = PendientesStore.cargar(base).first { it.indice == 0 }
        assertTrue(RevisionPendientes.confirmarGuardada(base, p, elegida, PuertosArchivo(dir) { c, _ -> c }) is RevisionPendientes.Resultado.Aplicada)
        repo.renombrar("Viaje", "Carretera")

        val snap = ExportacionM3u.instantanea(repo, r.archivo)!!
        val antes = File(dir, r.archivo).readBytes()
        val x = ExportacionM3u.preparar("Carretera", snap, rutaRelativa = { if (it == elegida.uri) "a.mp3" else null })
        assertArrayEquals(antes, File(dir, r.archivo).readBytes())                  // exportar no cambia la lista
        assertEquals(listOf("a.mp3", "b.mp3", "C:\\m\\a.mp3", "no está.mp3", "http://x.invalid/r"), lineas(x))

        val m = leer(x.bytes)
        assertEquals("Carretera", m.nombre)
        val otra = importar("Carretera (2)", x.bytes, mapOf("a.mp3" to listOf(elegida)))
        val l = repo.load("Carretera (2)")!!
        assertEquals(lineas(x), l.uris.map { ReferenciaM3u.original(it) })
        assertTrue(l.uris.all { ReferenciaM3u.es(it) })                             // nada se asigna solo al volver
        assertEquals(4, PendientesStore.cargar(base).count { it.lista == otra.archivo })
        assertEquals(3, PendientesStore.cargar(base).count { it.lista == r.archivo })
        assertEquals(2, repo.files().size)
    }

    @Test fun un_fallo_del_destino_se_informa_y_no_se_declara_exito() {
        val b = "x".toByteArray()
        assertTrue(ExportacionM3u.escribir(b) { null }!!.contains("no se completó"))
        assertTrue(ExportacionM3u.escribir(b) { throw SecurityException("sin permiso") }!!.contains("no se completó"))
        val aMedias = object : OutputStream() { override fun write(x: Int) { throw IOException("disco lleno") } }
        assertTrue(ExportacionM3u.escribir(b) { aMedias }!!.contains("disco lleno"))
        val alCerrar = object : ByteArrayOutputStream() { override fun close() { throw IOException("nube caída") } }
        assertTrue(ExportacionM3u.escribir(b) { alCerrar }!!.contains("nube caída"))
        val ok = ByteArrayOutputStream()
        assertNull(ExportacionM3u.escribir(b) { ok }); assertArrayEquals(b, ok.toByteArray())
    }

    @Test fun una_lista_borrada_no_se_exporta() {
        assertNull(ExportacionM3u.instantanea(repo, "no.json"))
    }
}
