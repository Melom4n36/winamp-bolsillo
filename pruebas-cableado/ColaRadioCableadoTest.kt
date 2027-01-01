package mx.isma.winampbolsillo

import android.content.Context
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** La cola local frente a la radio, sobre el QueueStore real y archivos reales (Android sustituido). */
class ColaRadioCableadoTest {
    // QueueStore es uno por proceso y recuerda la carpeta de la primera vez: todas las pruebas usan la misma, vaciada.
    companion object { private val base: File = Files.createTempDirectory("cola-radio").toFile().apply { deleteOnExit() } }

    private val c = Context().apply { filesDir = base }
    private val mias = listOf("content://m/1", "content://m/2", "content://m/1")
    private val radio = listOf(RadioReglas.PREFIJO + "x")

    @Before fun antes() { ColaGuard.reiniciar(); base.listFiles()?.forEach { it.deleteRecursively() } }
    @After fun despues() { ColaGuard.reiniciar() }

    private fun guardar(uris: List<String>, i: Int, ms: Long) {
        val fin = CountDownLatch(1)
        QueueStore.saveContent(c, uris, i, ms) { fin.countDown() }
        assertTrue(fin.await(10, TimeUnit.SECONDS))
    }

    private fun resguardar(uris: List<String>, i: Int, ms: Long): Boolean {
        val fin = CountDownLatch(1)
        var ok = false
        QueueStore.resguardar(c, uris, i, ms) { ok = it; fin.countDown() }
        assertTrue(fin.await(10, TimeUnit.SECONDS))
        return ok
    }

    private fun enDisco() = QueueStore.load(c)!!.let { Triple(it.uris, it.index, it.positionMs) }

    @Test fun resguardar_confirma_orden_repetidas_indice_y_posicion() {
        assertTrue(resguardar(mias, 2, 41_000))
        assertEquals(Triple(mias, 2, 41_000L), enDisco())
    }

    @Test fun lo_que_suena_en_la_radio_nunca_sobrescribe_la_cola() {
        assertTrue(resguardar(mias, 1, 7_000))
        guardar(radio, 0, 999)
        QueueStore.savePosition(c, radio, 0, 12_345)
        guardar(mias.take(0) + radio + mias, 0, 0)
        assertEquals(Triple(mias, 1, 7_000L), enDisco())
        assertFalse(resguardar(radio, 0, 0))
        assertEquals(Triple(mias, 1, 7_000L), enDisco())
    }

    @Test fun con_una_restauracion_en_curso_no_se_resguarda() {
        guardar(mias, 0, 0)
        ColaGuard.bloquear()
        assertFalse(resguardar(mias, 2, 5_000))
        ColaGuard.reiniciar()
        assertEquals(Triple(mias, 0, 0L), enDisco())
    }

    @Test fun si_no_se_puede_escribir_resguardar_dice_que_no() {
        // Una carpeta donde debe ir el archivo temporal hace fallar la escritura.
        File(base, "playlists/${PlaylistStore.CURRENT}.tmp").mkdirs()
        assertFalse(resguardar(mias, 0, 0))
    }
}
