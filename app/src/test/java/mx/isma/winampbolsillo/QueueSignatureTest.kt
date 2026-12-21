package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
}
