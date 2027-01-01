package mx.isma.winampbolsillo

import org.junit.Assert.*
import org.junit.Test

/** KOS-14 y 15, lógica pura. */
class AccesoTest {
    private fun c(p: Boolean, a: Apertura, x: Boolean = false) = DiagnosticoAcceso.clasificar(p, a, x)

    @Test fun distingue_permiso_apertura_y_temporal() {
        assertEquals(Acceso.DISPONIBLE, c(true, Apertura.ABRE))
        assertEquals(Acceso.TEMPORAL, c(false, Apertura.ABRE))
        assertEquals(Acceso.OTRO_ARCHIVO, c(true, Apertura.ABRE, true))
        assertEquals(Acceso.OTRO_ARCHIVO, c(false, Apertura.ABRE, true))
    }

    @Test fun no_afirma_que_se_perdio_lo_que_no_puede_saber() {
        assertEquals(Acceso.PERDIDO, c(true, Apertura.NO_EXISTE))
        assertEquals(Acceso.SIN_PERMISO, c(false, Apertura.NO_EXISTE))
        assertEquals(Acceso.SIN_PERMISO, c(true, Apertura.DENEGADO))
        assertEquals(Acceso.SIN_COMPROBAR, c(true, Apertura.FALLO))
    }

    @Test fun el_texto_solo_ofrece_recuperar_si_hay_algo_que_recuperar() {
        assertFalse("Reconectar" in DiagnosticoAcceso.texto(mapOf(Acceso.DISPONIBLE to 3), emptyList()))
        val t = DiagnosticoAcceso.texto(mapOf(Acceso.DISPONIBLE to 1, Acceso.PERDIDO to 2), listOf("Viaje"))
        assertTrue("3 canciones" in t && "2 ya no están" in t && "Viaje" in t && "Reconectar" in t)
    }

    @Test fun un_dato_de_la_cancion_anterior_no_se_aplica() {
        val s = SolicitudPorCancion()
        assertTrue(s.cambiaA("a")); val deA = s.pedir()!!
        assertNull(s.pedir())
        assertTrue(s.cambiaA("b"))
        assertFalse("llegó tarde", s.vigente(deA))
        assertTrue(s.vigente(s.pedir()!!))
        assertTrue("volver a la primera tampoco revive lo viejo", s.cambiaA("a")); assertFalse(s.vigente(deA))
        s.cambiaA(null); assertNull(s.pedir())
    }
}
