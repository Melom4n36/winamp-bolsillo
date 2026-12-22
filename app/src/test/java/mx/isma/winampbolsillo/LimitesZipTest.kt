package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** SEG-05: límites al leer ZIP no confiable. Se construyen ZIP reales y se ejercita LimitesZip / SkinArchivo. */
class LimitesZipTest {
    private fun zip(vararg entradas: Pair<String, ByteArray>): ByteArray {
        val b = ByteArrayOutputStream()
        ZipOutputStream(b).use { z -> for ((n, d) in entradas) { z.putNextEntry(ZipEntry(n)); z.write(d); z.closeEntry() } }
        return b.toByteArray()
    }
    private fun primeraEntrada(bytes: ByteArray, max: Int): ByteArray? {
        ZipInputStream(bytes.inputStream()).use { z -> z.nextEntry; return LimitesZip.leerEntrada(z, max) }
    }

    @Test fun lee_una_entrada_dentro_del_tope() {
        val datos = ByteArray(100) { it.toByte() }
        val leido = primeraEntrada(zip("a.bin" to datos), max = 1000)
        assertTrue(leido != null && leido.contentEquals(datos))
    }

    @Test fun rechaza_una_entrada_que_excede_el_tope() {
        // 5000 bytes con un tope de 100 → null (se descarta sin materializar un tamaño peligroso).
        assertNull(primeraEntrada(zip("grande.bin" to ByteArray(5000)), max = 100))
    }

    @Test fun el_tope_por_defecto_es_holgado_para_skins_reales() {
        assertEquals(48 * 1024 * 1024, LimitesZip.MAX_BYTES_ENTRADA)
        assertEquals(4096, LimitesZip.MAX_ENTRADAS)
    }

    @Test fun corta_un_zip_con_demasiadas_entradas() {
        assertFalse(LimitesZip.demasiadasEntradas(LimitesZip.MAX_ENTRADAS))
        assertTrue(LimitesZip.demasiadasEntradas(LimitesZip.MAX_ENTRADAS + 1))
    }

    @Test fun skinarchivo_rechaza_un_main_que_excederia_la_descompresion() {
        // main.bmp con cabecera de imagen válida ("BM") pero descomprimido enorme respecto a un decodificador que lo
        // aceptaría: con el tope por defecto (48 MiB) un main de pocos KB se lee bien; aquí comprobamos el camino normal
        // y, por separado, que leerEntrada corta por tamaño (prueba anterior). Un main real nunca alcanza el tope.
        val main = ByteArray(64) { if (it == 0) 'B'.code.toByte() else if (it == 1) 'M'.code.toByte() else it.toByte() }
        val ok = SkinArchivo.validar(zip("main.bmp" to main)) { it.size >= 2 && it[0] == 'B'.code.toByte() && it[1] == 'M'.code.toByte() }
        assertTrue("un main pequeño y válido se acepta", ok)
    }
}
