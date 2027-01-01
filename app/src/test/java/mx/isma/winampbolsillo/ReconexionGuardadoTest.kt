package mx.isma.winampbolsillo

import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * Bloque 2, parte A: KOS-25, KOS-11, KOS-26, KOS-09 y KOS-18.
 * JVM pura sobre archivos reales. El selector, el reproductor y los permisos de Android no se ejercitan aquí.
 */
class ReconexionGuardadoTest {
    private val base: File = Files.createTempDirectory("reconexion").toFile()
    private val dir = File(base, "playlists").apply { mkdirs() }
    private val repo = PlaylistRepo(dir, base)

    @Before fun antes() { ColaGuard.reiniciar() }
    @After fun despues() { ColaGuard.reiniciar(); base.deleteRecursively() }

    private fun poner(archivo: String, nombre: String, vararg u: String) =
        File(dir, archivo).writeText(PlaylistCodec.write(PlaylistDoc(nombre, u.toList(), 0, 0, null, emptyMap())))
    private fun uris(archivo: String) = PlaylistCodec.parse(File(dir, archivo).readText()).uris
    private fun cambio(r: ResultadoGuardado) = (r as ResultadoGuardado.CambioElDestino).ahora

    // ---------- KOS-25 ----------
    @Test fun recien_restaurado_no_se_puede_escribir_hasta_recargar_la_cola() {
        ColaGuard.congelar { }
        assertNull("este era el fallo: la reconexión tomaba la marca aquí", ColaGuard.marca())
        val estado = PreparacionReconexion.preparar { ColaGuard.completarRecarga { true } }
        assertEquals(PreparacionReconexion.Estado.LISTA, estado)
        assertTrue(ColaGuard.escribirVigente(ColaGuard.marca()) { })
    }

    @Test fun si_la_recarga_falla_no_se_reconecta_ni_se_abre_la_compuerta() {
        ColaGuard.congelar { }
        val estado = PreparacionReconexion.preparar { ColaGuard.completarRecarga { false } }
        assertEquals(PreparacionReconexion.Estado.FALTA_RECARGAR, estado)
        assertTrue(ColaGuard.congelada()); assertNull(ColaGuard.marca())
    }

    @Test fun con_datos_inciertos_ni_siquiera_se_intenta_recargar() {
        ColaGuard.trasRecuperar(true)
        val estado = PreparacionReconexion.preparar { fail("no hay recarga pendiente") }
        assertEquals(PreparacionReconexion.Estado.BLOQUEADA, estado)
        assertTrue(ColaGuard.congelada())
    }

    @Test fun una_reconexion_normal_no_recarga_la_cola() {
        assertEquals(PreparacionReconexion.Estado.LISTA, PreparacionReconexion.preparar { fail("no toca") })
    }

    // ---------- KOS-11 ----------
    @Test fun una_reconexion_fallida_conserva_los_indicadores() {
        var needReconnect = true; var diagnosticos = true; var exito = false; var mensaje: String? = null
        PreparacionReconexion.terminar<Int>(Result.failure(BackupException("carpeta", "vacía")),
            exito = { needReconnect = false; diagnosticos = false; exito = true }, fallo = { mensaje = it.message })
        assertTrue(needReconnect); assertTrue(diagnosticos); assertFalse(exito); assertEquals("vacía", mensaje)
        PreparacionReconexion.terminar(Result.success(3), exito = { needReconnect = false }, fallo = { fail() })
        assertFalse(needReconnect)
    }

    // ---------- KOS-26 ----------
    @Test fun renombrar_con_exito_se_distingue_de_los_fallos() {
        poner("A.json", "A", "x"); poner("B.json", "B", "y")
        assertEquals("C", (repo.renombrarArchivo("A.json", " C ") as ResultadoRenombrar.Renombrada).nombre)
        assertEquals(listOf("B", "C"), repo.names().sorted())
        val repetido = repo.renombrarArchivo("A.json", "B") as ResultadoRenombrar.NoRenombrada
        assertTrue(repetido.motivo.isNotBlank())
        for (a in listOf(null, "no-existe.json", PlaylistRepo.CURRENT))
            assertEquals("No encontré esa playlist", (repo.renombrarArchivo(a, "Z") as ResultadoRenombrar.NoRenombrada).motivo)
    }

    // ---------- KOS-09 ----------
    @Test fun una_creacion_no_pisa_una_playlist_aparecida_entretanto() {
        val autorizado = repo.destinoPara("Viaje")
        assertTrue(autorizado is DestinoGuardado.Nueva)
        poner("Viaje.json", "Viaje", "ajena")
        val ahora = cambio(repo.guardarAutorizado(autorizado, listOf("cola")))
        assertTrue("pide autorizar el reemplazo", ahora is DestinoGuardado.Reemplazo)
        assertEquals(listOf("ajena"), uris("Viaje.json"))
        assertTrue(repo.guardarAutorizado(ahora, listOf("cola")) is ResultadoGuardado.Guardada)
        assertEquals(listOf("cola"), uris("Viaje.json"))
    }

    @Test fun el_reemplazo_se_ata_al_archivo_autorizado_y_a_su_contenido() {
        poner("Rock.json", "Rock", "a")
        val autorizado = repo.destinoPara("rock") as DestinoGuardado.Reemplazo
        assertEquals("Rock.json", autorizado.archivo)
        poner("Rock.json", "Rock", "a", "añadida")                                   // cambió
        assertTrue(cambio(repo.guardarAutorizado(autorizado, listOf("n"))) is DestinoGuardado.Reemplazo)
        assertEquals(listOf("a", "añadida"), uris("Rock.json"))
        poner("Rock.json", "Jazz", "a")                                              // sustituido por otra lista
        assertTrue(cambio(repo.guardarAutorizado(autorizado, listOf("n"))) is DestinoGuardado.Nueva)
        assertEquals(listOf("a"), uris("Rock.json"))
    }

    @Test fun si_el_destino_desaparece_no_se_vuelve_a_crear_solo() {
        poner("Rock.json", "Rock", "a")
        val autorizado = repo.destinoPara("Rock")
        File(dir, "Rock.json").delete()
        assertTrue(cambio(repo.guardarAutorizado(autorizado, listOf("n"))) is DestinoGuardado.Nueva)
        assertTrue(repo.names().isEmpty())
    }

    @Test fun si_el_nombre_pasa_a_otro_archivo_no_se_escribe_en_el() {
        poner("Rock.json", "Rock", "a")
        val autorizado = repo.destinoPara("Rock")
        File(dir, "Rock.json").delete(); poner("Rock (2).json", "Rock", "a")
        assertTrue(cambio(repo.guardarAutorizado(autorizado, listOf("n"))) is DestinoGuardado.Reemplazo)
        assertEquals(listOf("a"), uris("Rock (2).json"))
    }

    @Test fun las_reglas_de_nombres_se_mantienen_al_guardar() {
        for (n in listOf("", "_en_curso.json", "x".repeat(101))) {
            val d = repo.destinoPara(n)
            assertTrue(n, d is DestinoGuardado.NoValido)
            assertTrue(repo.guardarAutorizado(d, listOf("n")) is ResultadoGuardado.CambioElDestino)
        }
        assertTrue(repo.names().isEmpty())
    }

    // ---------- KOS-18 ----------
    private fun soltar(confirma: Boolean = true, vararg persistidas: String): Int =
        LiberacionPermisos.soltar(dir, base, { persistidas.toList() }) { confirma }

    @Test fun pendientes_ilegibles_impiden_soltar_ahora_y_despues() {
        val f = File(base, "restauracion/pendientes.json").apply { parentFile!!.mkdirs(); writeText("{roto") }
        assertEquals(0, soltar(true, "k18-p"))
        assertFalse("AtomicFiles lo apartó", f.exists())
        assertNull(PendientesStore.cargarCompletos(base))
        assertEquals(0, soltar(true, "k18-p"))
    }

    @Test fun una_entrada_de_pendientes_que_no_se_entiende_impide_soltar() {
        File(base, "restauracion/pendientes.json").apply { parentFile!!.mkdirs()
            writeText("{\"pendientes\":[{\"veredicto\":\"DE_OTRA_VERSION\",\"uriOriginal\":\"k18-p\"}]}") }
        assertEquals(0, soltar(true, "k18-p"))
    }

    @Test fun un_permiso_que_android_no_libera_no_se_cuenta() {
        assertEquals(0, soltar(false, "k18-falla"))
        assertEquals(1, soltar(true, "k18-falla"))
    }

    @Test fun la_limpieza_automatica_esta_desactivada() { assertFalse(LiberacionPermisos.AUTOMATICA) }
}
