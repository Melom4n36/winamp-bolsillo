package mx.isma.winampbolsillo

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * Confirmación contra otros escritores de la misma lista (JVM, archivos reales, [PlaylistRepo] y [PuertosArchivo] reales).
 * El otro escritor arranca ENTRE la lectura y la escritura, y la prueba espera a verlo en cola antes de seguir: no depende
 * de tiempos. NO prueba Android ni las pantallas.
 */
class ListasConcurrentesTest {
    private val dir: File = Files.createTempDirectory("listas").toFile()
    private val base: File = Files.createTempDirectory("pend").toFile()
    @After fun limpiar() { ColaGuard.liberar(); dir.deleteRecursively(); base.deleteRecursively() }

    private val repo = PlaylistRepo(dir)
    private val original = listOf("uno", "rota", "tres")
    private val elegida = Candidate("nueva", "a.mp3", 1000, null, "H1")
    private val confirmada = listOf("uno", "nueva", "tres")
    private val lista: String
    private val pendiente: Pendiente

    init {
        repo.save("Viaje", original)
        lista = repo.files().single().name
        pendiente = Pendiente(lista, 1, "rota", "a.mp3", Veredicto.CONFIRMAR, listOf(elegida), "m", Nivel.FUERTE,
            TrackMeta("rota", "a.mp3", 1000, huella = "H1"), firma = ColaFirma.de(original), copias = 1)
        PendientesStore.guardar(base, listOf(pendiente))
    }

    private fun puertos(antesDeEscribir: () -> Unit = {}) = object : RevisionPendientes.Puertos {
        val real = PuertosArchivo(dir) { _, _ -> elegida }
        override fun leer(lista: String) = real.leer(lista)
        override fun escribir(lista: String, doc: PlaylistDoc): Boolean { antesDeEscribir(); return real.escribir(lista, doc) }
        override fun consultar(c: Candidate, referencia: TrackMeta?) = real.consultar(c, referencia)
    }

    /** Confirma; a mitad arranca [otro], que tiene que quedar esperando hasta que la confirmación termine. */
    private fun confirmarCon(otro: () -> Unit): RevisionPendientes.Resultado {
        var fallo: Throwable? = null
        val hilo = Thread { runCatching(otro).onFailure { fallo = it } }
        var seColo = true
        val r = RevisionPendientes.confirmarGuardada(base, pendiente, elegida, puertos {
            hilo.start()
            val limite = System.currentTimeMillis() + 5000
            while (!CandadoListas.esperando(hilo) && hilo.isAlive && System.currentTimeMillis() < limite) Thread.yield()
            seColo = !CandadoListas.esperando(hilo)
        })
        hilo.join(5000)
        assertFalse("el otro escritor no esperó su turno", seColo)
        assertFalse(hilo.isAlive)
        assertNull(fallo)
        return r
    }

    private fun motivo(r: RevisionPendientes.Resultado) = (r as RevisionPendientes.Resultado.NoAplicada).motivo

    @Test fun anadir_con_copia_vieja_se_rechaza_y_se_conserva_la_confirmacion() {
        var guardada = true
        val r = confirmarCon { guardada = repo.guardarSiNoCambio("Viaje", original, original + "cuatro") }
        assertTrue(r is RevisionPendientes.Resultado.Aplicada)
        assertFalse(guardada)
        assertEquals(confirmada, repo.load("Viaje")!!.uris)
        // Tras releer, repetir el añadido conserva las dos cosas.
        assertTrue(repo.guardarSiNoCambio("Viaje", confirmada, confirmada + "cuatro"))
        assertEquals(confirmada + "cuatro", repo.load("Viaje")!!.uris)
    }

    @Test fun cambiar_la_entrada_objetivo_con_copia_vieja_se_rechaza() {
        var guardada = true
        confirmarCon { guardada = repo.guardarSiNoCambio("Viaje", original, listOf("uno", "otra", "tres")) }
        assertFalse(guardada)
        assertEquals(confirmada, repo.load("Viaje")!!.uris)
    }

    @Test fun guardar_como_posterior_se_conserva() {
        confirmarCon { repo.save("Viaje", listOf("x", "y")) }
        assertEquals(listOf("x", "y"), repo.load("Viaje")!!.uris)
    }

    @Test fun borrar_entre_lectura_y_escritura_no_hace_reaparecer_la_lista() {
        confirmarCon { repo.borrar("Viaje") }
        assertFalse(File(dir, lista).exists())
        assertFalse(File(dir, "$lista.bak").exists())
    }

    @Test fun renombrar_entre_lectura_y_escritura_conserva_nombre_y_confirmacion() {
        var error: String? = "sin correr"
        confirmarCon { error = repo.renombrar("Viaje", "Playa") }
        assertNull(error)
        assertEquals(listOf("Playa"), repo.names())
        assertEquals(confirmada, repo.load("Playa")!!.uris)
    }

    @Test fun cambio_de_la_entrada_antes_de_confirmar_se_rechaza_sin_escribir() {
        repo.save("Viaje", listOf("uno", "otra", "tres"))
        assertEquals(Motivo.ENTRADA_CAMBIADA, motivo(RevisionPendientes.confirmarGuardada(base, pendiente, elegida, puertos())))
        assertEquals(listOf("uno", "otra", "tres"), repo.load("Viaje")!!.uris)
    }

    @Test fun borrada_antes_de_confirmar_no_se_recrea() {
        repo.borrar("Viaje")
        assertEquals(Motivo.LISTA_NO_ENCONTRADA, motivo(RevisionPendientes.confirmarGuardada(base, pendiente, elegida, puertos())))
        assertTrue(repo.names().isEmpty())
    }

    @Test fun anadida_y_renombrada_antes_de_confirmar_se_conservan() {
        repo.save("Viaje", original + "cuatro")
        repo.renombrar("Viaje", "Playa")
        assertTrue(RevisionPendientes.confirmarGuardada(base, pendiente, elegida, puertos()) is RevisionPendientes.Resultado.Aplicada)
        assertEquals(confirmada + "cuatro", repo.load("Playa")!!.uris)
    }

    @Test fun el_editor_no_recrea_una_lista_borrada() {
        repo.borrar("Viaje")
        assertFalse(repo.guardarSiNoCambio("Viaje", original, original + "cuatro"))
        assertTrue(repo.names().isEmpty())
    }

    @Test fun una_restauracion_espera_a_que_termine_la_confirmacion() {
        var corrio = false
        var corrioAntes = true
        val restauracion = Thread { ColaGuard.congelar { corrio = true } }
        val r = RevisionPendientes.confirmarGuardada(base, pendiente, elegida, puertos {
            restauracion.start()
            val limite = System.currentTimeMillis() + 5000
            while (restauracion.state != Thread.State.WAITING && System.currentTimeMillis() < limite) Thread.yield()
            corrioAntes = corrio
        })
        restauracion.join(5000)
        assertTrue(r is RevisionPendientes.Resultado.Aplicada)
        assertFalse(corrioAntes)
        assertTrue(corrio)
    }

    @Test fun con_restauracion_sin_terminar_no_se_escribe() {
        ColaGuard.congelar { }
        assertEquals(Motivo.RESTAURACION_EN_CURSO, motivo(RevisionPendientes.confirmarGuardada(base, pendiente, elegida, puertos())))
        ColaGuard.liberar()
        assertEquals(original, repo.load("Viaje")!!.uris)
    }
}
