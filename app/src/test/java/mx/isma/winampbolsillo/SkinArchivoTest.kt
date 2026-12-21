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
    private val bmp = ByteArray(64) { it.toByte() }   // contenido no vacío (no hace falta que decodifique)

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
}
