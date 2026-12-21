package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContrasteListaTest {
    @Test fun conserva_colores_que_ya_son_legibles() {
        val verde = 0xff00ff00.toInt()
        val negro = 0xff000000.toInt()
        assertEquals(verde, ContrasteLista.legible(verde, negro))
    }

    @Test fun aclara_azul_oscuro_sobre_negro() {
        val negro = 0xff000000.toInt()
        val azul = 0xff124080.toInt()
        assertTrue(ContrasteLista.relacion(azul, negro) < 4.5)
        assertTrue(ContrasteLista.relacion(ContrasteLista.legible(azul, negro), negro) >= 4.5)
    }

    @Test fun ajusta_texto_claro_sobre_fondo_claro_y_fila_seleccionada() {
        val fondoClaro = 0xffeeeeee.toInt()
        val blanco = 0xffffffff.toInt()
        val fondoSeleccion = 0xff203c72.toInt()
        val azul = 0xff2454a0.toInt()
        assertTrue(ContrasteLista.relacion(ContrasteLista.legible(blanco, fondoClaro), fondoClaro) >= 4.5)
        assertTrue(ContrasteLista.relacion(ContrasteLista.legible(azul, fondoSeleccion), fondoSeleccion) >= 4.5)
    }
}
