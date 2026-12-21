package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Firma de la lista en curso (AUD-01). Antes era `tamaño:hash(primero):hash(último)` y NO detectaba cambios en
 * medio ni reordenamientos; la corrección (ColaFirma) la hace sensible a todos los elementos y a su orden.
 */
class QueueSignatureTest {
    private val a = "content://media/external/audio/media/1"
    private val b = "content://media/external/audio/media/2"
    private val c = "content://media/external/audio/media/3"
    private val d = "content://media/external/audio/media/4"

    @Test fun igual_si_la_lista_es_identica() {
        assertEquals(ColaFirma.de(listOf(a, b, c)), ColaFirma.de(listOf(a, b, c)))
    }

    @Test fun cambia_si_cambian_los_extremos_o_el_tamano() {
        assertNotEquals(ColaFirma.de(listOf(a, b, c)), ColaFirma.de(listOf(b, c)))
        assertNotEquals(ColaFirma.de(listOf(a, b, c)), ColaFirma.de(listOf(c, b, a)))
    }

    /** Corrección de AUD-01: reordenar lo de en medio ahora SÍ cambia la firma (antes colisionaba). */
    @Test fun detecta_reordenar_el_medio() {
        assertNotEquals(ColaFirma.de(listOf(a, b, c, d)), ColaFirma.de(listOf(a, c, b, d)))
    }

    /** Un cambio de un solo elemento en medio cambia la firma. */
    @Test fun detecta_cambiar_un_elemento_del_medio() {
        assertNotEquals(ColaFirma.de(listOf(a, b, c, d)), ColaFirma.de(listOf(a, b, "content://x", d)))
    }

    /** Mismos extremos y mismo tamaño pero medio distinto: el caso exacto que antes colisionaba. */
    @Test fun mismos_extremos_y_tamano_pero_medio_distinto_no_colisiona() {
        val x = ColaFirma.de(listOf(a, b, c, d))
        val y = ColaFirma.de(listOf(a, d, c, d))   // mismo primero (a), mismo último (d), mismo tamaño (4)
        assertNotEquals(x, y)
    }

    @Test fun la_lista_vacia_tiene_firma_estable() {
        assertEquals(ColaFirma.de(emptyList()), ColaFirma.de(emptyList()))
        assertNotEquals(ColaFirma.de(emptyList()), ColaFirma.de(listOf(a)))
    }

    // ---- Compatibilidad al actualizar (QueueStore.load usa ColaFirma.coincide) ----

    @Test fun reinicios_posteriores_la_firma_nueva_coincide_con_su_lista() {
        val lista = listOf(a, b, c, d)
        assertTrue(ColaFirma.coincide(ColaFirma.de(lista), lista))                 // POS ya en formato nuevo
    }

    @Test fun primera_apertura_tras_actualizar_acepta_la_firma_del_formato_anterior() {
        val lista = listOf(a, b, c, d)
        val posViejo = ColaFirma.formatoAnterior(lista)                            // POS escrito por la versión vieja
        assertTrue("no se pierde la posición al actualizar", ColaFirma.coincide(posViejo, lista))
    }

    @Test fun una_firma_nueva_no_se_confunde_con_el_formato_anterior() {
        val lista = listOf(a, b, c, d)
        assertNotEquals("distinto número de partes", ColaFirma.de(lista), ColaFirma.formatoAnterior(lista))
    }

    @Test fun tras_actualizar_una_lista_distinta_no_hereda_la_posicion() {
        val guardadaVieja = ColaFirma.formatoAnterior(listOf(a, b, c, d))
        assertFalse(ColaFirma.coincide(guardadaVieja, listOf(b, c)))               // otro tamaño/extremos
        val guardadaNueva = ColaFirma.de(listOf(a, b, c, d))
        assertFalse(ColaFirma.coincide(guardadaNueva, listOf(a, c, b, d)))         // reordenada
    }

    @Test fun cambiar_una_cancion_intermedia_invalida_la_posicion_guardada() {
        val guardada = ColaFirma.de(listOf(a, b, c, d))
        assertFalse(ColaFirma.coincide(guardada, listOf(a, b, "content://x", d)))
    }

    @Test fun reordenar_invalida_la_posicion_guardada() {
        val guardada = ColaFirma.de(listOf(a, b, c, d))
        assertFalse(ColaFirma.coincide(guardada, listOf(a, c, b, d)))
    }

    /**
     * LIMITACIÓN documentada: la rama del formato anterior conserva la colisión histórica de AUD-01 (mismos extremos y
     * tamaño, medio distinto) SOLO para un POS viejo y hasta el primer guardado nuevo. Con la firma nueva ya no colisiona.
     */
    @Test fun limitacion_formato_anterior_mismos_extremos_colisiona_una_vez() {
        val posViejo = ColaFirma.formatoAnterior(listOf(a, b, c, d))
        assertTrue("colisión histórica, solo en la ventana transitoria", ColaFirma.coincide(posViejo, listOf(a, c, b, d)))
        // Pero con el formato nuevo esa misma confusión ya no ocurre:
        assertFalse(ColaFirma.coincide(ColaFirma.de(listOf(a, b, c, d)), listOf(a, c, b, d)))
    }
}
