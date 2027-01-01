package mx.isma.winampbolsillo

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReglasPantallaTest {
    @Test fun trasUnErrorHayQuePreparar() {
        assertTrue(Arranque.preparar(Arranque.INACTIVO))
        assertFalse(Arranque.volverAlInicio(Arranque.INACTIVO))
    }

    @Test fun conLaListaTerminadaSeVuelveAlInicio() {
        assertTrue(Arranque.volverAlInicio(Arranque.TERMINADO))
        assertFalse(Arranque.preparar(Arranque.TERMINADO))
    }

    @Test fun cargandoOListoSoloSuena() {
        for (estado in 2..3) {
            assertFalse(Arranque.preparar(estado))
            assertFalse(Arranque.volverAlInicio(estado))
        }
    }

    @Test fun abrirConSeAtiendeLaPrimeraVez() {
        assertTrue(AperturaExterna.esPedidoNuevo(pantallaRecreada = false, banderas = 0x10000000))
    }

    @Test fun unPedidoViejoNoVuelveAReemplazarLaLista() {
        assertFalse(AperturaExterna.esPedidoNuevo(pantallaRecreada = true, banderas = 0))
        assertFalse(AperturaExterna.esPedidoNuevo(pantallaRecreada = false, banderas = 0x10000000 or AperturaExterna.DESDE_RECIENTES))
    }

    @Test fun desdeAyudaLaGuiaSeCierraSinPedirPermisos() {
        org.junit.Assert.assertEquals("Cerrar", ReglasBienvenida.botonFinal(true))
        org.junit.Assert.assertEquals("Empezar", ReglasBienvenida.botonFinal(false))
        assertFalse(ReglasBienvenida.pedirPermiso(yaVista = true, falta = true))
        assertTrue(ReglasBienvenida.pedirPermiso(yaVista = false, falta = true))
    }
}
