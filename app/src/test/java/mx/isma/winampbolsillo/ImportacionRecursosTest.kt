package mx.isma.winampbolsillo

import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** KOS-05: importación de presets y texturas. El selector de archivos de Android no se ejercita aquí. */
class ImportacionRecursosTest {
    private val raiz: File = Files.createTempDirectory("recursos").toFile()
    private val presets = File(raiz, "miwinamp"); private val texturas = File(raiz, "textures")
    @After fun despues() { raiz.deleteRecursively() }

    private fun zip(vararg e: Pair<String, ByteArray>): ByteArray {
        val o = ByteArrayOutputStream()
        ZipOutputStream(o).use { z -> for ((n, d) in e) { z.putNextEntry(ZipEntry(n)); z.write(d); z.closeEntry() } }
        return o.toByteArray()
    }
    private fun importar(bytes: ByteArray, limites: LimitesImportacion = LimitesImportacion()) =
        ImportadorRecursos(presets, texturas, limites).apply { zip(ByteArrayInputStream(bytes)) }.informe()
    private fun archivos(d: File) = d.list()?.sorted() ?: emptyList()
    private val t = "preset".toByteArray()

    @Test fun importa_lo_valido_y_cuenta_solo_lo_incorporado() {
        val i = importar(zip("a/b/Uno.milk" to t, "tex/f.PNG" to byteArrayOf(1), "leeme.txt" to t, "vacio.milk" to ByteArray(0)))
        assertEquals(1, i.presets); assertEquals(1, i.texturas); assertNull(i.incompleta)
        assertEquals(listOf("Uno.milk"), archivos(presets)); assertEquals(listOf("f.PNG"), archivos(texturas))
        assertEquals(1, i.omitidos.size); assertFalse(i.limpia)
    }

    @Test fun nunca_reemplaza_y_distingue_duplicado_de_conflicto_aun_con_mayusculas() {
        presets.mkdirs(); File(presets, "Uno.milk").writeText("original")
        val i = importar(zip("uno.MILK" to "otro".toByteArray(), "x/Uno.milk" to "original".toByteArray(), "Dos.milk" to t, "y/dos.milk" to "z".toByteArray()))
        assertEquals("original", File(presets, "Uno.milk").readText())
        assertEquals("preset", File(presets, "Dos.milk").readText())
        assertEquals(1, i.presets); assertEquals(1, i.duplicados.size); assertEquals(2, i.omitidos.size)
        assertEquals(listOf("Dos.milk", "Uno.milk"), archivos(presets))
    }

    @Test fun las_rutas_del_zip_no_escapan_y_los_nombres_peligrosos_se_omiten() {
        val i = importar(zip("../../fuera.milk" to t, "..\\..\\win.milk" to t, ".oculto.milk" to t, "a:b.milk" to t, "x".repeat(200) + ".milk" to t))
        assertEquals(listOf("fuera.milk", "win.milk"), archivos(presets))
        assertEquals(2, i.presets); assertEquals(2, i.omitidos.size)
        assertFalse(File(raiz.parentFile, "fuera.milk").exists())
    }

    @Test fun los_topes_por_archivo_totales_y_por_cantidad_cortan_sin_dejar_restos() {
        val porArchivo = importar(zip("g.milk" to ByteArray(200), "ok.milk" to t), LimitesImportacion(preset = 100))
        assertEquals(1, porArchivo.presets); assertEquals(listOf("ok.milk"), archivos(presets))
        presets.deleteRecursively()
        val total = importar(zip("1.milk" to ByteArray(60) { 1 }, "2.milk" to ByteArray(60) { 2 }, "3.milk" to ByteArray(60) { 3 }), LimitesImportacion(total = 100_000))
        assertEquals(3, total.presets)
        presets.deleteRecursively()
        val corto = importar(zip("1.milk" to t, "ignorado.bin" to ByteArray(5000) { (it * 7).toByte() }, "3.milk" to t), LimitesImportacion(total = 1000))
        assertNotNull(corto.incompleta); assertEquals(listOf("1.milk"), archivos(presets))
        presets.deleteRecursively()
        val muchas = importar(zip("1.milk" to t, "2.milk" to t, "3.milk" to t), LimitesImportacion(entradas = 2))
        assertNotNull(muchas.incompleta); assertEquals(2, muchas.presets)
        assertTrue(muchas.resumen().contains("INCOMPLETA"))
    }

    @Test fun un_zip_malformado_se_informa_y_conserva_lo_que_habia() {
        presets.mkdirs(); File(presets, "mio.milk").writeText("mio")
        for (malo in listOf("no soy un zip".toByteArray(), zip("a.milk" to ByteArray(4000) { (it * 13).toByte() }).copyOf(60))) {
            val i = importar(malo)
            assertFalse(i.limpia); assertEquals(0, i.presets)
        }
        assertEquals(listOf("mio.milk"), archivos(presets))
    }

    @Test fun una_carpeta_informa_lo_que_falla_y_respeta_la_profundidad() {
        fun hoja(n: String, b: () -> java.io.InputStream?) = ImportadorRecursos.Nodo(n, false, { emptyList() }, b)
        fun dir(n: String, vararg h: ImportadorRecursos.Nodo) = ImportadorRecursos.Nodo(n, true, { h.toList() }, { null })
        val raizN = dir("raiz",
            hoja("a.milk") { ByteArrayInputStream(t) }, hoja("roto.milk") { throw IOException("lectura") }, hoja("nulo.milk") { null },
            ImportadorRecursos.Nodo("cerrada", true, { throw SecurityException("no") }, { null }),
            dir("n1", dir("n2", hoja("hondo.milk") { ByteArrayInputStream(t) })))
        val i = ImportadorRecursos(presets, texturas, LimitesImportacion(profundidad = 1)).apply { carpeta(raizN) }.informe()
        assertEquals(1, i.presets); assertEquals(3, i.errores.size); assertEquals(1, i.omitidos.size)
        assertEquals(listOf("a.milk"), archivos(presets))                    // sin temporales
    }
}
