package mx.isma.winampbolsillo

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Volver a la revisión desde Mis playlists (JVM, archivos reales). NO prueba pantallas, reproductor ni reinicio de Android. */
class AccesoPendientesTest {
    private val base: File = Files.createTempDirectory("acceso").toFile()
    private val dir = File(base, "playlists").apply { mkdirs() }
    private val repo get() = PlaylistRepo(dir, base)            // instancia nueva = como al volver a abrir la app
    @After fun limpiar() { ColaGuard.liberar(); base.deleteRecursively() }

    private fun importar(nombre: String, texto: String, porNombre: Map<String, List<Candidate>> = emptyMap()) =
        ImportacionM3u.guardar(dir, base, nombre, ImportacionM3u.planificar(LectorM3u.leer(texto.toByteArray().inputStream()), porNombre))
            as ResultadoImportacion.Creada
    private fun pendientes() = PendientesStore.cargar(base)
    private fun resumen() = AccesoPendientes.resumen(repo, base)

    @Test fun se_retoma_tras_reabrir_con_posiciones_repetidas_y_sin_candidatas() {
        val r = importar("Viaje", "a.mp3\nb.mp3\na.mp3", mapOf("a.mp3" to listOf(Candidate("c", "a.mp3", 1))))
        val antes = File(base, "restauracion/pendientes.json").readText()
        val s = resumen()
        assertEquals(mapOf(r.archivo to 3), s.porArchivo)
        assertTrue(s.sinRegistro.isEmpty())
        assertEquals(listOf(0, 1, 2), AccesoPendientes.vigentes(pendientes(), repo, r.archivo).map { it.indice })
        assertEquals(antes, File(base, "restauracion/pendientes.json").readText())      // retomar no escribe nada
    }

    @Test fun renombrar_conserva_los_pendientes_y_muestra_el_nombre_nuevo() {
        val r = importar("Viaje", "a.mp3")
        assertNull(repo.renombrar("Viaje", "Carretera"))
        assertEquals(r.archivo, repo.archivoDeNombre("Carretera"))
        assertEquals("Carretera", AccesoPendientes.nombreVisible(repo, r.archivo))
        assertEquals(mapOf(r.archivo to 1), resumen().porArchivo)
    }

    @Test fun borrar_quita_sus_pendientes_y_una_lista_nueva_no_los_hereda() {
        importar("Viaje", "a.mp3"); val otra = importar("Otra", "z.mp3")
        repo.borrar("Viaje")
        assertEquals(listOf(otra.archivo), pendientes().map { it.lista })
        PendientesStore.guardar(base, pendientes() + Pendiente("Viaje.json", 0, "x", "x", Veredicto.PERDIDA, emptyList(), "huérfano"))
        assertEquals(mapOf(otra.archivo to 1), resumen().porArchivo)                   // la borrada no cuenta
        assertNull(repo.crear("Viaje"))
        assertEquals(listOf(otra.archivo), pendientes().map { it.lista })               // y la nueva no lo hereda
        PendientesStore.guardar(base, pendientes() + Pendiente("Cola.json", 0, "x", "x", Veredicto.PERDIDA, emptyList(), "huérfano"))
        repo.save("Cola", listOf("u"))
        assertEquals(listOf(otra.archivo), pendientes().map { it.lista })
    }

    @Test fun guardar_cambios_en_una_lista_existente_no_borra_sus_pendientes() {
        val r = importar("Viaje", "a.mp3\nb.mp3")
        val uris = repo.load("Viaje")!!.uris
        repo.save("Viaje", uris.reversed())
        assertEquals(2, pendientes().count { it.lista == r.archivo })
    }

    @Test fun sin_pendientes() {
        repo.save("Normal", listOf("content://x"))
        val s = resumen()
        assertEquals(0, s.total); assertTrue(s.sinRegistro.isEmpty())
    }

    @Test fun se_rehace_la_revision_perdida_por_un_cierre_sin_tocar_otras_listas() {
        val r = importar("Viaje", "C:\\m\\a.mp3\nhttp://x.invalid/r.mp3\nC:\\m\\a.mp3")
        val otra = importar("Otra", "z.mp3", mapOf("z.mp3" to listOf(Candidate("cz", "z.mp3", 1))))
        PendientesStore.mezclar(base, emptyList(), setOf(r.archivo))                   // como si el proceso muriera antes
        val listaAntes = File(dir, r.archivo).readText()
        assertEquals(setOf(r.archivo), resumen().sinRegistro)
        assertEquals(2, AccesoPendientes.rehacer(dir, base, r.archivo))                // la de red no
        val p = pendientes().filter { it.lista == r.archivo }
        assertEquals(listOf(0, 2), p.map { it.indice })
        assertEquals(listOf("a.mp3", "a.mp3"), p.map { it.nombre })
        assertEquals(2, p[0].copias)
        assertEquals("cz", pendientes().single { it.lista == otra.archivo }.candidatas.single().uri)
        assertEquals(listaAntes, File(dir, r.archivo).readText())
        assertEquals(0, AccesoPendientes.rehacer(dir, base, r.archivo))                // repetir no duplica
        assertEquals(3, pendientes().size)
    }

    @Test fun tras_reordenar_se_rehace_conservando_las_candidatas() {
        val r = importar("Viaje", "a.mp3\nb.mp3", mapOf("a.mp3" to listOf(Candidate("ca", "a.mp3", 1))))
        repo.save("Viaje", repo.load("Viaje")!!.uris.reversed())
        assertEquals(setOf(r.archivo), resumen().sinRegistro)
        assertEquals(2, AccesoPendientes.rehacer(dir, base, r.archivo))
        val p = pendientes().sortedBy { it.indice }
        assertEquals(listOf(0, 1), p.map { it.indice })
        assertEquals("ca", p[1].candidatas.single().uri)
        assertTrue(resumen().sinRegistro.isEmpty())
        assertTrue(RevisionPendientes.vigente(p[1], repo.load("Viaje")!!.uris))
    }

    @Test fun rehacer_no_actua_con_restauracion_en_curso_ni_sin_la_lista() {
        val r = importar("Viaje", "a.mp3"); PendientesStore.guardar(base, emptyList())
        ColaGuard.congelar { }
        assertNull(AccesoPendientes.rehacer(dir, base, r.archivo))
        ColaGuard.liberar()
        assertNull(AccesoPendientes.rehacer(dir, base, "NoExiste.json"))
        assertTrue(pendientes().isEmpty())
    }

    @Test fun un_cambio_pedido_a_la_cola_no_se_suelta_sin_conocer_la_memoria() {
        val p = Pendiente(PlaylistRepo.CURRENT, 0, "vieja", "a", Veredicto.CONFIRMAR, listOf(Candidate("nueva", "a", 1)), "m", solicitada = "nueva")
        PendientesStore.guardar(base, listOf(p))
        RevisionPendientes.reconciliar(base, listOf("vieja"), null)
        assertEquals("nueva", pendientes().single().solicitada)
        assertEquals(mapOf(PlaylistRepo.CURRENT to 1), resumen().porArchivo)
        assertEquals("Cola actual", AccesoPendientes.nombreVisible(repo, PlaylistRepo.CURRENT))
        RevisionPendientes.reconciliar(base, listOf("vieja"), listOf("vieja"))         // con el reproductor: sí se suelta
        assertNull(pendientes().single().solicitada)
    }

    @Test fun un_cambio_ya_guardado_en_disco_se_cierra_aunque_no_haya_memoria() {
        PendientesStore.guardar(base, listOf(Pendiente(PlaylistRepo.CURRENT, 0, "vieja", "a", Veredicto.CONFIRMAR, emptyList(), "m", solicitada = "nueva")))
        RevisionPendientes.reconciliar(base, listOf("nueva"), null)
        assertTrue(pendientes().isEmpty())
    }

    // ------------------------------------------------------------ rehacer usa la misma vigencia que confirmar

    private val ca = Candidate("content://c/a", "a.mp3", 1)
    private val cb = Candidate("content://c/b", "b.mp3", 1)
    private fun editar(nombre: String, orden: List<Int>) {
        val u = repo.load(nombre)!!.uris
        repo.save(nombre, orden.map { u[it] })
    }
    /** Tras rehacer: una entrada por posición sin localizar, TODAS aplicables; ninguna bloqueada por una firma vieja. */
    private fun todasVigentes(nombre: String, archivo: String) {
        val uris = repo.load(nombre)!!.uris
        val p = pendientes().filter { it.lista == archivo }.sortedBy { it.indice }
        assertEquals(uris.indices.toList(), p.map { it.indice })
        for (x in p) assertTrue("posición ${x.indice}", RevisionPendientes.vigente(x, uris))
        assertTrue(resumen().sinRegistro.isEmpty())
    }

    @Test fun quitar_una_repetida_y_rehacer_no_deja_entradas_bloqueadas() {
        val r = importar("Viaje", "a.mp3\na.mp3\nb.mp3", mapOf("a.mp3" to listOf(ca), "b.mp3" to listOf(cb)))
        editar("Viaje", listOf(0, 2))                                    // [a,a,b] -> [a,b]
        assertEquals(setOf(r.archivo), resumen().sinRegistro)
        AccesoPendientes.rehacer(dir, base, r.archivo)
        todasVigentes("Viaje", r.archivo)
        val uris = repo.load("Viaje")!!.uris
        assertTrue("nada se cambia solo", uris.all { ReferenciaM3u.es(it) })
        val a = pendientes().single { it.indice == 0 }
        assertTrue(RevisionPendientes.confirmarGuardada(base, a, a.candidatas.single(), PuertosArchivo(dir) { c, _ -> c }) is RevisionPendientes.Resultado.Aplicada)
        assertEquals(ca.uri, repo.load("Viaje")!!.uris[0])
    }

    @Test fun mover_una_repetida_y_rehacer_actualiza_las_dos_copias() {
        val r = importar("Viaje", "a.mp3\nb.mp3\na.mp3", mapOf("a.mp3" to listOf(ca), "b.mp3" to listOf(cb)))
        editar("Viaje", listOf(0, 2, 1))                                 // [a,b,a] -> [a,a,b]
        assertEquals("la copia que no se movió también quedó obsoleta", setOf(r.archivo), resumen().sinRegistro)
        AccesoPendientes.rehacer(dir, base, r.archivo)
        todasVigentes("Viaje", r.archivo)
        assertEquals(listOf(2, 2, 1), pendientes().sortedBy { it.indice }.map { it.copias })
    }

    @Test fun solo_cambia_la_firma_de_las_repetidas() {
        val r = importar("Viaje", "a.mp3\na.mp3\nb.mp3\nc.mp3")
        editar("Viaje", listOf(0, 1, 3, 2))                              // las «a» no se mueven
        assertEquals(setOf(r.archivo), resumen().sinRegistro)
        AccesoPendientes.rehacer(dir, base, r.archivo)
        todasVigentes("Viaje", r.archivo)
    }

    @Test fun lo_que_se_decidio_de_una_copia_no_pasa_a_la_otra() {
        val otra = Candidate("content://c/a2", "a.mp3", 2)
        val r = importar("Viaje", "a.mp3\na.mp3\nb.mp3", mapOf("a.mp3" to listOf(ca, otra)))
        // la primera copia perdió una candidata al revalidar; la segunda conserva las dos
        val p0 = pendientes().single { it.indice == 0 }
        PendientesStore.actualizar(base, p0.copy(candidatas = listOf(ca), anteriores = listOf(otra)))
        editar("Viaje", listOf(0, 2, 1))
        AccesoPendientes.rehacer(dir, base, r.archivo)
        todasVigentes("Viaje", r.archivo)
        for (p in pendientes().filter { it.lista == r.archivo && it.nombre == "a.mp3" }) {
            assertEquals(listOf(ca.uri), p.candidatas.map { it.uri })     // solo lo que valía para todas las copias
            assertEquals(listOf(otra.uri), p.anteriores.map { it.uri })
            assertEquals(Nivel.DUDOSA, p.nivel)
        }
    }
}
