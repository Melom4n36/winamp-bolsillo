package mx.isma.winampbolsillo

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Recorrido completo del bloque de playlists con las piezas puras (JVM). NO ejecuta pantallas ni reproductor. */
class RecorridoPlaylistsTest {
    private val base: File = Files.createTempDirectory("recorrido").toFile()
    private val dir = File(base, "playlists").apply { mkdirs() }
    private val repo get() = PlaylistRepo(dir, base)
    @After fun limpiar() { ColaGuard.liberar(); base.deleteRecursively() }

    private fun importar(nombre: String, texto: String) = ImportacionM3u.guardar(dir, base, nombre,
        ImportacionM3u.planificar(LectorM3u.leer(texto.toByteArray().inputStream()), mapOf("a.mp3" to listOf(Candidate("ca", "a.mp3", 1)), "b.mp3" to listOf(Candidate("content://p/b", "b.mp3", 1)))))
    private fun originales(nombre: String) = repo.load(nombre)!!.uris.map { ReferenciaM3u.original(it) ?: it }
    private fun puertos() = PuertosArchivo(dir) { c, _ -> c }

    @Test fun crear_importar_aplazar_reabrir_editar_renombrar_exportar_y_reimportar() {
        val cola = File(dir, PlaylistRepo.CURRENT).apply { writeText("{\"uris\":[\"q1\",\"q2\"],\"index\":1,\"position\":4321}") }
        val colaAntes = cola.readBytes()
        File(dir, "Mi_lista.json").writeText("{\"uris\":[\"antigua\"]}")
        assertNull(repo.crear("Mi/lista"))
        val r = importar("Viaje", "a.mp3\nb.mp3\na.mp3\nc.mp3") as ResultadoImportacion.Creada

        // aplazar = no hacer nada; reabrir = leer de nuevo
        assertEquals(4, AccesoPendientes.resumen(repo, base).porArchivo[r.archivo])

        // editar: quitar la primera y pasar c al principio
        val e = PlaylistEditor(repo.load("Viaje")!!.uris)
        val antesDeEditar = e.uris
        e.quitar(setOf(0)); e.mover(2, 0)
        assertTrue(repo.guardarSiNoCambio("Viaje", antesDeEditar, e.uris))
        assertEquals(listOf("c.mp3", "b.mp3", "a.mp3"), originales("Viaje"))
        // una copia vieja no puede pisar ese cambio
        assertTrue(!repo.guardarSiNoCambio("Viaje", antesDeEditar, antesDeEditar))
        // un pendiente de una repetida anterior a la edición no se aplica, aunque coincida la posición
        val viejoA = PendientesStore.cargar(base).first { it.indice == 2 }
        assertEquals(originales("Viaje")[2], ReferenciaM3u.original(viejoA.uriOriginal))
        assertTrue(RevisionPendientes.confirmarGuardada(base, viejoA, viejoA.candidatas.single(), puertos()) is RevisionPendientes.Resultado.NoAplicada)
        assertEquals(listOf("c.mp3", "b.mp3", "a.mp3"), originales("Viaje"))

        AccesoPendientes.rehacer(dir, base, r.archivo)
        assertNull(repo.renombrar("Viaje", "Carretera"))
        val b = PendientesStore.cargar(base).single { it.lista == r.archivo && it.indice == 1 }
        assertEquals("content://p/b", b.candidatas.single().uri)
        assertTrue(RevisionPendientes.confirmarGuardada(base, b, b.candidatas.single(), puertos()) is RevisionPendientes.Resultado.Aplicada)

        val x = ExportacionM3u.preparar("Carretera", ExportacionM3u.instantanea(repo, r.archivo)!!, nombreDe = { "b.mp3" })
        val v = importar("Vuelta", x.bytes.toString(Charsets.UTF_8)) as ResultadoImportacion.Creada
        assertEquals(listOf("c.mp3", "b.mp3", "a.mp3"), originales("Vuelta"))
        assertEquals(3, PendientesStore.cargar(base).count { it.lista == v.archivo })

        assertEquals(listOf("antigua"), repo.load("Mi_lista")!!.uris)
        assertArrayEquals(colaAntes, cola.readBytes())
        assertEquals(setOf("_en_curso.json", "Mi_lista.json", "Mi_lista (2).json", r.archivo, v.archivo),
            dir.list()!!.filter { it.endsWith(".json") }.toSet())
    }

    @Test fun con_restauracion_en_curso_no_se_crea_importa_ni_rehace() {
        val r = importar("Viaje", "a.mp3") as ResultadoImportacion.Creada
        PendientesStore.guardar(base, emptyList())
        val antes = dir.list()!!.toSet()
        ColaGuard.congelar { }
        assertTrue(importar("Otra", "a.mp3") is ResultadoImportacion.Fallo)
        assertNull(AccesoPendientes.rehacer(dir, base, r.archivo))
        assertEquals(antes, dir.list()!!.toSet())
    }

    @Test fun rehacer_a_la_vez_que_se_resuelven_otras_no_pierde_cambios() {
        val r = importar("Viaje", "a.mp3\n".repeat(200)) as ResultadoImportacion.Creada
        val otra = importar("Otra", "z.mp3\n".repeat(200)) as ResultadoImportacion.Creada
        PendientesStore.mezclar(base, emptyList(), setOf(r.archivo))
        val quitar = PendientesStore.cargar(base).filter { it.lista == otra.archivo }.take(20)
        val h = kotlin.concurrent.thread { quitar.forEach { PendientesStore.quitar(base, listOf(it)) } }
        AccesoPendientes.rehacer(dir, base, r.archivo)
        h.join()
        val p = PendientesStore.cargar(base)
        assertEquals(200, p.count { it.lista == r.archivo })
        assertEquals(180, p.count { it.lista == otra.archivo })
    }
}
