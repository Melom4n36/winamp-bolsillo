package mx.isma.winampbolsillo

import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** KOS-32: con la cola cerrada no se acepta nada que no se vaya a poder guardar. */
class PuertaColaTest {
    @Before fun antes() = ColaGuard.reiniciar()
    @After fun despues() = ColaGuard.reiniciar()

    private fun orden(como: ComoEntra, vararg u: String) = Orden(como, u.map { it to null })

    @Test fun una_orden_pedida_con_la_cola_cerrada_no_se_aplica_al_conectar_cerrada() {
        ColaGuard.bloquear()
        val p = OrdenesPendientes()
        p.anotar(orden(ComoEntra.REEMPLAZAR, "content://a"))
        assertTrue(p.tomar(ColaGuard.marca()).vigentes.isEmpty())
    }

    @Test fun cerrada_no_anota_ni_borra_lo_valido_de_antes_y_avisa() {
        val p = OrdenesPendientes()
        assertTrue(p.anotar(orden(ComoEntra.AL_FINAL, "content://antes")))
        ColaGuard.bloquear()
        assertEquals(PuertaCola.CERRADA, PuertaCola.motivoParaNoCambiar { fail("no hay nada que cargar") })
        assertFalse(p.anotar(orden(ComoEntra.REEMPLAZAR, "content://a")))
        assertFalse(p.hayReemplazo(ColaGuard.marca()))
        val e = p.tomar(ColaGuard.marca())
        assertTrue(e.vigentes.isEmpty()); assertEquals(1, e.descartadas)
    }

    @Test fun durante_la_restauracion_no_se_cambia_nada() {
        var motivo: String? = null
        ColaGuard.congelar { motivo = PuertaCola.motivoParaNoCambiar { fail("aún no terminó") } }
        assertEquals(PuertaCola.CERRADA, motivo)
    }

    @Test fun recarga_que_falla_sigue_cerrada_y_la_que_entra_pide_repetir() {
        ColaGuard.congelar { }
        assertEquals(PuertaCola.SIN_CARGAR, PuertaCola.motivoParaNoCambiar { ColaGuard.completarRecarga { false } })
        assertEquals(PuertaCola.SIN_CARGAR, PuertaCola.motivoParaNoCambiar { ColaGuard.completarRecarga { error("sin reproductor") } })
        assertTrue(ColaGuard.recargaPendiente())
        assertFalse(OrdenesPendientes().anotar(orden(ComoEntra.REEMPLAZAR, "content://a")))
        assertEquals(PuertaCola.RECIEN_CARGADA, PuertaCola.motivoParaNoCambiar { ColaGuard.completarRecarga { true } })
        assertNull(PuertaCola.motivoParaNoCambiar { fail("ya está abierta") })
    }

    @Test fun un_reemplazo_anterior_a_una_restauracion_no_impide_cargar_la_restaurada() {
        val p = OrdenesPendientes()
        p.anotar(orden(ComoEntra.REEMPLAZAR, "content://vieja"))
        ColaGuard.congelar { }
        assertFalse(p.hayReemplazo(ColaGuard.marca()))                      // con recarga pendiente
        ColaGuard.completarRecarga { true }
        assertFalse(p.hayReemplazo(ColaGuard.marca()))                      // y ya cargada
        assertEquals(1, p.tomar(ColaGuard.marca()).descartadas)
    }

    @Test fun abierta_conserva_reemplazar_anadir_y_despues_con_duplicados_en_orden() {
        val p = OrdenesPendientes()
        p.anotar(orden(ComoEntra.REEMPLAZAR, "content://a", "content://a"))
        p.anotar(orden(ComoEntra.AL_FINAL, "content://b"))
        p.anotar(orden(ComoEntra.AL_FINAL, "content://b"))
        p.anotar(orden(ComoEntra.SIGUIENTE, "content://c"))
        assertTrue(p.hayReemplazo(ColaGuard.marca()))
        val e = p.tomar(ColaGuard.marca())
        assertEquals(listOf(ComoEntra.REEMPLAZAR, ComoEntra.AL_FINAL, ComoEntra.AL_FINAL, ComoEntra.SIGUIENTE), e.vigentes.map { it.como })
        assertEquals(listOf("content://a", "content://a"), e.vigentes[0].items.map { it.first })
        assertEquals(0, e.descartadas)
        assertTrue(p.tomar(ColaGuard.marca()).vigentes.isEmpty())           // una sola entrega
    }

    @Test fun cada_cambio_de_generacion_invalida_lo_anterior_aunque_la_restauracion_se_interrumpa() {
        val p = OrdenesPendientes()
        p.anotar(orden(ComoEntra.AL_FINAL, "content://1"))
        runCatching { ColaGuard.congelar { throw SimulatedCrash("a medias") } }   // queda cerrada
        assertFalse(p.anotar(orden(ComoEntra.AL_FINAL, "content://2")))
        ColaGuard.liberar()                                                       // falló sin dañar nada: se reabre
        p.anotar(orden(ComoEntra.AL_FINAL, "content://3"))
        val e = p.tomar(ColaGuard.marca())
        assertEquals(listOf("content://3"), e.vigentes.flatMap { o -> o.items.map { it.first } })
        assertEquals(1, e.descartadas)
        ColaGuard.trasRecuperar(fallida = true)
        assertEquals(PuertaCola.CERRADA, PuertaCola.motivoParaNoCambiar { })
        ColaGuard.trasRecuperar(fallida = false)                                  // se logró: falta cargar
        assertEquals(PuertaCola.SIN_CARGAR, PuertaCola.motivoParaNoCambiar { })
    }
}
