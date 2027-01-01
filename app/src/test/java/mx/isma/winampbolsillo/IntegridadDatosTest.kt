package mx.isma.winampbolsillo

import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * Bloque 1 de la consolidación: integridad de playlists y cola (KOS-01, 02, 03, 06, 08, 09, 17, 18).
 * JVM pura sobre archivos reales. Android (SAF, permisos, servicio, reproductor) no se ejercita aquí.
 */
class IntegridadDatosTest {
    private val base: File = Files.createTempDirectory("integridad").toFile()
    private val dir = File(base, "playlists").apply { mkdirs() }
    private val repo = PlaylistRepo(dir, base)

    @Before fun antes() { ColaGuard.reiniciar() }
    @After fun despues() { ColaGuard.reiniciar(); base.deleteRecursively() }

    private fun cola() = File(dir, PlaylistRepo.CURRENT)
    private fun ponerCola(vararg u: String) { ContenidoCola.guardar(dir, base, u.toList(), 0, 0) }
    private fun poner(archivo: String, nombre: String, vararg u: String) =
        File(dir, archivo).writeText(PlaylistCodec.write(PlaylistDoc(nombre, u.toList(), 0, 0, null, emptyMap())))
    private fun pendiente(lista: String, uri: String, candidata: String) = Pendiente(
        lista, 0, uri, "c.mp3", Veredicto.CONFIRMAR, listOf(Candidate(candidata, "c.mp3", 1)), "prueba")

    // ---------- KOS-01 ----------
    @Test fun una_recuperacion_fallida_cierra_la_escritura_de_listas_y_cola() {
        File(base, "restauracion/previo/1").mkdirs()
        File(base, "restauracion/diario.json").writeText("{roto")
        val prefs = object : PrefsPort {
            override fun snapshot() = emptyMap<String, Pref>()
            override fun reemplazar(valores: Map<String, Pref>, quitar: Set<String>) = true
        }
        val rec = RestoreEngine(base, prefs, espacioLibre = { Long.MAX_VALUE }).recuperar()
        assertTrue(rec.fallida)
        ColaGuard.trasRecuperar(rec.fallida)
        assertTrue(ColaGuard.congelada()); assertFalse(ColaGuard.recargaPendiente())
        assertNull(ColaGuard.marca())
        var escrito = false
        assertFalse(ColaGuard.intentarEscribir { escrito = true })
        assertFalse(ColaGuard.completarRecarga { true })        // nada que recargar: sigue bloqueada
        assertFalse(escrito); assertTrue(ColaGuard.congelada())
    }

    @Test fun una_recuperacion_lograda_despues_espera_a_que_se_recargue_la_cola() {
        ColaGuard.trasRecuperar(true)
        ColaGuard.trasRecuperar(false)
        assertTrue(ColaGuard.recargaPendiente())
        assertFalse(ColaGuard.intentarEscribir { fail("la cola vieja sigue en el reproductor") })
        assertFalse(ColaGuard.completarRecarga { false })
        assertTrue(ColaGuard.congelada())
        assertTrue(ColaGuard.completarRecarga { true })
        assertTrue(ColaGuard.intentarEscribir { })
    }

    @Test fun en_un_arranque_normal_la_escritura_queda_abierta() {
        ColaGuard.trasRecuperar(false)
        assertTrue(ColaGuard.intentarEscribir { })
    }

    // ---------- KOS-02 ----------
    @Test fun el_nombre_de_la_cola_no_se_puede_usar_para_una_playlist() {
        ponerCola("q1")
        val antes = cola().readBytes()
        repo.crear("Otra")
        for (n in listOf("_en_curso.json", "  _EN_CURSO.JSON ")) {
            assertNotNull(n, repo.validarNombre(n).error)
            assertNotNull(n, repo.crear(n))
            assertNotNull(n, repo.renombrar("Otra", n))
            assertThrows(BackupException::class.java) { repo.save(n, listOf("x")) }
            assertNull(n, repo.load(n))
            assertEquals(n, Borrado.NO_EXISTE, repo.borrar(n))
        }
        assertArrayEquals(antes, cola().readBytes())
        assertEquals(listOf("Otra"), repo.names())
        assertEquals(listOf("q1"), repo.cargarCola()!!.uris)
    }

    @Test fun una_lista_antigua_con_ese_nombre_se_maneja_sin_tocar_la_cola() {
        ponerCola("q1")
        val antes = cola().readBytes()
        poner("-en_curso.json.json", "_en_curso.json", "a")
        assertEquals(listOf("a"), repo.load("_en_curso.json")!!.uris)
        repo.save("_en_curso.json", listOf("a", "b"))
        assertNull(repo.renombrar("_en_curso.json", "Rescatada"))
        assertEquals(listOf("a", "b"), repo.load("Rescatada")!!.uris)
        assertEquals(Borrado.BORRADA, repo.borrar("Rescatada"))
        assertArrayEquals(antes, cola().readBytes())
    }

    // ---------- KOS-03 ----------
    private class Disco { var falla = false; val hechas = ArrayList<String>(); var avisos = 0 }
    private fun guardado(d: Disco) = GuardadoCola(
        guardarTodo = { p -> if (d.falla) throw java.io.IOException("lleno"); d.hechas.add("todo ${p.uris} ${p.positionMs}") },
        guardarPosicion = { p -> if (d.falla) throw java.io.IOException("lleno"); d.hechas.add("pos ${p.positionMs}") },
        alFallar = { d.avisos++ })
    private fun pedido(ms: Long, vararg u: String) = PedidoCola(u.toList(), 0, ms, ColaGuard.marca())

    @Test fun un_fallo_de_la_cola_queda_pendiente_avisa_una_vez_y_se_recupera() {
        val d = Disco(); val g = guardado(d)
        d.falla = true
        g.contenido(pedido(1, "a")); g.posicion(pedido(2, "a")); g.reintentar()
        assertTrue(g.hayPendiente); assertEquals(1, d.avisos); assertTrue(d.hechas.isEmpty())
        d.falla = false
        g.posicion(pedido(3, "a"))                                  // un guardado de posición basta para recuperar TODO
        assertFalse(g.hayPendiente); assertEquals(listOf("todo [a] 3"), d.hechas)
        g.posicion(pedido(4, "a"))
        assertEquals("pos 4", d.hechas.last())
        d.falla = true; g.posicion(pedido(5, "a"))
        assertEquals("una racha nueva vuelve a avisar", 2, d.avisos)
        d.falla = false; g.reintentar()
        assertEquals("todo [a] 5", d.hechas.last())
    }

    @Test fun lo_pendiente_de_antes_de_restaurar_se_descarta() {
        val d = Disco(); val g = guardado(d)
        d.falla = true; g.contenido(pedido(1, "vieja"))
        ColaGuard.congelar { }; assertTrue(ColaGuard.completarRecarga { true })
        d.falla = false; g.reintentar()
        assertFalse(g.hayPendiente); assertTrue(d.hechas.isEmpty())
    }

    @Test fun un_fallo_real_de_disco_se_nota_y_se_reintenta() {
        var avisos = 0
        val g = GuardadoCola({ p -> ContenidoCola.guardar(dir, base, p.uris, p.index, p.positionMs) }, { }, { avisos++ })
        val estorbo = File(dir, PlaylistRepo.CURRENT + ".tmp").apply { mkdirs() }
        g.contenido(pedido(0, "a"))
        assertTrue(g.hayPendiente); assertEquals(1, avisos); assertFalse(cola().exists())
        estorbo.delete()
        g.reintentar()
        assertFalse(g.hayPendiente); assertEquals(listOf("a"), repo.cargarCola()!!.uris)
    }

    // ---------- KOS-06 ----------
    @Test fun al_elegir_otro_archivo_no_se_arrastran_titulo_ni_artista() {
        val m = TrackMeta("u1", "vieja.mp3", 10, 1000, "Título viejo", "Artista viejo")
        val r = Reconectar.metaElegida(m, Candidate("u2", "nueva.mp3", 20))
        assertNull(r.titulo); assertNull(r.artista)
        assertEquals("Título viejo", r.original!!.titulo); assertEquals("Artista viejo", r.original!!.artista)
    }

    @Test fun al_reconectar_el_mismo_archivo_se_conservan() {
        val m = TrackMeta("u1", "a.mp3", 10, 1000, "T", "A")
        val r = Reconectar.metaElegida(m, Candidate("u2", "a.mp3", 10))
        assertEquals("T", r.titulo); assertEquals("A", r.artista); assertNull(r.original)
    }

    // ---------- KOS-08 ----------
    @Test fun un_borrado_que_falla_no_se_da_por_hecho_ni_limpia_nada() {
        repo.crear("Fija"); repo.save("Fija", listOf("u"))
        PendientesStore.guardar(base, listOf(pendiente("Fija.json", "u", "n")))
        val terco = PlaylistRepo(dir, base) { }
        assertEquals(Borrado.FALLO, terco.borrar("Fija"))
        assertEquals(Borrado.FALLO, terco.borrarArchivo("Fija.json"))
        assertTrue(File(dir, "Fija.json").exists()); assertTrue(File(dir, "Fija.json.bak").exists())
        assertEquals(1, PendientesStore.cargar(base).size)
        assertEquals(Borrado.BORRADA, repo.borrar("Fija"))
        assertFalse(File(dir, "Fija.json.bak").exists()); assertTrue(PendientesStore.cargar(base).isEmpty())
        assertEquals(Borrado.NO_EXISTE, repo.borrar("Fija"))
    }

    // ---------- KOS-09 ----------
    @Test fun dos_listas_con_el_mismo_nombre_se_distinguen_sin_reescribirlas() {
        poner("Rock.json", "Rock", "a"); poner("Rock (2).json", "Rock", "b"); poner("x.json", "Rock (2)", "c")
        val antes = dir.listFiles()!!.associate { it.name to it.readText() }
        assertEquals(listOf("Rock", "Rock (2)", "Rock (3)"), repo.names())
        assertEquals(listOf("a"), repo.load("Rock")!!.uris)
        assertEquals(listOf("c"), repo.load("Rock (2)")!!.uris)
        assertEquals(listOf("b"), repo.load("Rock (3)")!!.uris)
        assertEquals("Rock (2).json", repo.archivoDeNombre("Rock (3)"))
        assertEquals("Rock (3)", repo.nombreDeArchivo("Rock (2).json"))
        assertEquals(antes, dir.listFiles()!!.associate { it.name to it.readText() })
    }

    @Test fun borrar_y_renombrar_por_archivo_afectan_solo_a_la_fila_elegida() {
        poner("Rock.json", "Rock", "a"); poner("Rock (2).json", "Rock", "b")
        assertTrue(repo.renombrarArchivo("Rock (2).json", "rock") is ResultadoRenombrar.NoRenombrada)
        assertTrue(repo.renombrarArchivo("Rock (2).json", "Pop") is ResultadoRenombrar.Renombrada)
        assertEquals(listOf("b"), repo.load("Pop")!!.uris)
        assertEquals(Borrado.BORRADA, repo.borrarArchivo("Rock (2).json"))
        assertEquals(listOf("a"), repo.load("Rock")!!.uris)
        assertEquals(Borrado.NO_EXISTE, repo.borrarArchivo(PlaylistRepo.CURRENT))
    }

    @Test fun las_reglas_de_nombre_valen_al_estrenar_pero_no_bloquean_listas_antiguas() {
        assertThrows(BackupException::class.java) { repo.save("x".repeat(101), listOf("a")) }
        assertThrows(BackupException::class.java) { repo.save("a\nb", listOf("a")) }
        assertTrue(repo.names().isEmpty())
        val largo = "y".repeat(150)
        poner("larga.json", largo, "a")
        repo.save(largo, listOf("a", "b"))
        assertEquals(listOf("a", "b"), repo.load(largo)!!.uris)
    }

    // ---------- KOS-17 ----------
    @Test fun lo_pedido_antes_de_restaurar_o_durante_no_se_escribe_despues() {
        val antes = ColaGuard.marca()
        var durante: Long? = 0L
        ColaGuard.congelar { durante = ColaGuard.marca() }
        assertTrue(ColaGuard.completarRecarga { true })
        assertNull(durante)
        assertFalse(ColaGuard.escribirVigente(antes) { fail("orden vieja") })
        assertFalse(ColaGuard.escribirVigente(durante) { fail("pedida con la compuerta cerrada") })
        assertTrue(ColaGuard.escribirVigente(ColaGuard.marca()) { })
    }

    @Test fun completar_datos_a_caballo_de_una_restauracion_no_escribe() {
        repo.crearNueva("L", listOf("u1"))
        val restaurada = PlaylistCodec.write(PlaylistDoc("L", listOf("u1"), 0, 0, null, emptyMap()))
        val r = CompletarReconocimiento(dir, {
            ColaGuard.congelar { File(dir, "L.json").writeText(restaurada) }
            ColaGuard.completarRecarga { true }
            TrackMeta(it, "de-antes.mp3", 5)
        }).archivo("L.json")
        assertEquals(EstadoCompletado.RESTAURANDO, r.estado)
        assertEquals(restaurada, File(dir, "L.json").readText())
    }

    // ---------- KOS-18 ----------
    private fun soltar(vararg persistidas: String): List<String> {
        val sueltas = ArrayList<String>()
        LiberacionPermisos.soltar(dir, base, { persistidas.toList() }) { sueltas.add(it); true }
        return sueltas
    }

    @Test fun solo_se_sueltan_los_permisos_que_nada_nombra() {
        ponerCola("k18-cola")
        File(dir, "L.json").writeText(PlaylistCodec.write(PlaylistDoc("L", listOf("k18-lista"), 0, 0,
            listOf(TrackMeta("k18-lista", "n.mp3", 2, original = TrackMeta("k18-original", "o.mp3", 1))), emptyMap())))
        PendientesStore.guardar(base, listOf(pendiente("L.json", "k18-antes", "k18-candidata")))
        LiberacionPermisos.recienTomado("k18-recien")
        assertEquals(listOf("k18-nadie"), soltar("k18-cola", "k18-lista", "k18-original", "k18-antes", "k18-candidata", "k18-recien", "k18-nadie"))
    }

    @Test fun no_se_suelta_nada_mientras_hay_restauracion_en_curso_o_sin_resolver() {
        ColaGuard.congelar { assertTrue(soltar("k18-x").isEmpty()) }
        assertTrue("restaurado y sin recargar", soltar("k18-x").isEmpty())
        ColaGuard.reiniciar(); ColaGuard.trasRecuperar(true)
        assertTrue("recuperación fallida", soltar("k18-x").isEmpty())
    }

    @Test fun una_lista_ilegible_impide_soltar_ahora_y_en_el_siguiente_arranque() {
        File(dir, "Rota.json").writeText("{roto")
        assertTrue(soltar("k18-y").isEmpty())
        assertFalse("AtomicFiles la apartó", File(dir, "Rota.json").exists())
        assertTrue(soltar("k18-y").isEmpty())
        poner("Rota.json", "Rota", "otra")                  // repuesta: ya se puede decidir
        assertEquals(listOf("k18-y"), soltar("k18-y"))
    }
}
