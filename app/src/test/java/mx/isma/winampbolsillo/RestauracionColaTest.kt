package mx.isma.winampbolsillo

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ADD-03: orden de arranque de servicio y pantalla. No se reprodujo un defecto en esta rama (la pantalla no escribe la
 * cola —saveQueue es no-op— y la restauración usa setMediaItems, que reemplaza). Estas pruebas fijan el invariante del
 * guardado que usa MainActivity.connectPlayer: la pantalla solo restaura si el reproductor está vacío y no hay cola
 * pendiente, de modo que el servicio es la fuente de verdad y no hay doble restauración ni sobrescritura.
 */
class RestauracionColaTest {

    @Test fun servicio_restauro_primero_la_pantalla_no_restaura() {
        // El servicio restauró en onCreate → el reproductor ya tiene elementos → la pantalla se abstiene.
        assertFalse(RestauracionCola.pantallaDebeRestaurar(hayColaPendiente = false, itemsEnReproductor = 5))
    }

    @Test fun reproductor_vacio_y_sin_pendiente_la_pantalla_restaura_de_respaldo() {
        assertTrue(RestauracionCola.pantallaDebeRestaurar(hayColaPendiente = false, itemsEnReproductor = 0))
    }

    @Test fun con_cola_entrante_pendiente_la_pantalla_no_restaura() {
        // Hay una cola que el usuario acaba de pedir: no se pisa con la guardada.
        assertFalse(RestauracionCola.pantallaDebeRestaurar(hayColaPendiente = true, itemsEnReproductor = 0))
    }

    @Test fun reapertura_con_cola_viva_no_restaura() {
        // El servicio seguía vivo tocando: el controlador ve la cola viva y no restaura nada encima.
        assertFalse(RestauracionCola.pantallaDebeRestaurar(hayColaPendiente = false, itemsEnReproductor = 3))
    }

    @Test fun tras_actualizar_el_servicio_restaura_y_la_pantalla_se_abstiene() {
        // Al actualizar, el servicio restaura vía QueueStore.load (que acepta el POS viejo, AUD-01) → items > 0 →
        // la pantalla no vuelve a restaurar. Una sola restauración, sin duplicar ni mover la posición.
        assertFalse(RestauracionCola.pantallaDebeRestaurar(hayColaPendiente = false, itemsEnReproductor = 8))
    }
}
