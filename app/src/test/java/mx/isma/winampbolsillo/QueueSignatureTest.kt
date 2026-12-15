package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * Pruebas de CARACTERIZACIÓN de la compilación 54: documentan cómo se comporta hoy la firma de
 * la cola (hallazgo AUD-01). No son un deseo: si se mejora la firma, estas pruebas se actualizan
 * junto con el cambio, y deben seguir pasando mientras no se toque.
 */
class QueueSignatureTest {
    private val a = "content://media/external/audio/media/1"
    private val b = "content://media/external/audio/media/2"
    private val c = "content://media/external/audio/media/3"
    private val d = "content://media/external/audio/media/4"

    @Test fun igualSiLaListaEsIdentica() {
        assertEquals(QueueStore.signature(listOf(a, b, c)), QueueStore.signature(listOf(a, b, c)))
    }

    @Test fun cambiaSiCambianLosExtremosOElTamano() {
        assertNotEquals(QueueStore.signature(listOf(a, b, c)), QueueStore.signature(listOf(b, c)))
        assertNotEquals(QueueStore.signature(listOf(a, b, c)), QueueStore.signature(listOf(c, b, a)))
    }

    /** AUD-01: reordenar o cambiar lo de en medio NO cambia la firma (tamaño + primero + último). */
    @Test fun noDetectaCambiosEnElMedioHallazgoAUD01() {
        assertEquals(QueueStore.signature(listOf(a, b, c, d)), QueueStore.signature(listOf(a, c, b, d)))
    }
}
