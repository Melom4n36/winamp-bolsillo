package mx.isma.winampbolsillo

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** El lector rechaza de verdad archivos inválidos/vacíos (no solo por el nombre): ZIP real con/ sin main.bmp. */
class SkinArchivoTest {
    private fun zip(vararg entradas: Pair<String, ByteArray>): ByteArray {
        val b = ByteArrayOutputStream()
        ZipOutputStream(b).use { z -> for ((n, c) in entradas) { z.putNextEntry(ZipEntry(n)); z.write(c); z.closeEntry() } }
        return b.toByteArray()
    }
    private val bmp = ByteArray(64) { it.toByte() }   // contenido no vacío (esValido es solo estructural)
    // Decodificador de prueba que reconoce una imagen real por su cabecera ("BM" = BMP), como lo haría BitmapFactory.
    private val decodifica: (ByteArray) -> Boolean =
        { it.size >= 2 && it[0] == 'B'.code.toByte() && it[1] == 'M'.code.toByte() }
    private fun bmpReal(n: Int = 64) = ByteArray(n) { if (it == 0) 'B'.code.toByte() else if (it == 1) 'M'.code.toByte() else it.toByte() }

    @Test fun un_zip_con_main_bmp_con_contenido_es_valido() {
        assertTrue(SkinArchivo.esValido(zip("main.bmp" to bmp, "cbuttons.bmp" to bmp)))
    }

    @Test fun acepta_mayusculas_subcarpeta_y_png() {
        assertTrue(SkinArchivo.esValido(zip("MAIN.BMP" to bmp)))
        assertTrue(SkinArchivo.esValido(zip("skins/mi/main.bmp" to bmp)))
        assertTrue(SkinArchivo.esValido(zip("main.png" to bmp)))
    }

    @Test fun un_archivo_vacio_no_es_valido() {
        assertFalse(SkinArchivo.esValido(ByteArray(0)))
    }

    @Test fun basura_que_no_es_zip_no_es_valida() {
        assertFalse(SkinArchivo.esValido("esto no es un zip".toByteArray()))
    }

    @Test fun un_zip_sin_main_no_es_valido() {
        assertFalse(SkinArchivo.esValido(zip("cbuttons.bmp" to bmp, "leeme.txt" to bmp)))
    }

    @Test fun un_zip_con_main_vacio_no_es_valido() {
        assertFalse(SkinArchivo.esValido(zip("main.bmp" to ByteArray(0))))
    }

    // ---- validar() exige que el recurso principal DECODIFIQUE, no solo que tenga bytes ----

    @Test fun validar_acepta_un_main_que_decodifica() {
        assertTrue(SkinArchivo.validar(zip("main.bmp" to bmpReal(), "cbuttons.bmp" to bmp), decodifica))
    }

    @Test fun validar_rechaza_un_main_con_bytes_que_no_decodifican() {
        // Bytes presentes pero NO son una imagen: esValido (estructural) lo aceptaría, validar NO.
        val z = zip("main.bmp" to ByteArray(64) { 0x7f })
        assertTrue("estructuralmente hay main con bytes", SkinArchivo.esValido(z))
        assertFalse("pero no decodifica → inválida", SkinArchivo.validar(z, decodifica))
    }

    @Test fun validar_respaldo_un_main_decodifica_aunque_otro_no() {
        // main.bmp no decodifica, pero main.png (respaldo) sí: basta con que uno decodifique.
        val z = zip("main.bmp" to ByteArray(32) { 0x7f }, "main.png" to bmpReal())
        assertTrue(SkinArchivo.validar(z, decodifica))
    }

    @Test fun validar_sin_main_es_invalido_aunque_el_decodificador_todo_acepte() {
        assertFalse(SkinArchivo.validar(zip("cbuttons.bmp" to bmpReal()), { true }))
    }
}
