package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * AUD-02 (cola en curso): QueueStore ahora escribe el contenido y la posición con AtomicFiles (temporal + fsync + .bak,
 * y un fallback que NO borra el original), en lugar de su `atomicWrite` anterior (sin fsync y con `f.delete()` antes de
 * renombrar, que podía perder la cola). Estas pruebas ejercen el primitivo con el formato real del archivo de posición.
 */
class QueueDurabilidadTest {
    private fun tmpDir(): File = Files.createTempDirectory("cola").toFile()
    // Validador mínimo del archivo de posición (sin org.json, que no está en esta JVM): debe parecer un registro válido.
    private val parsePos: (String) -> String = { t ->
        require(t.trimStart().startsWith("{") && t.contains("\"sig\"")) { "POS dañado" }; t
    }
    private val pos1 = """{"sig":"4:abc123","index":2,"position":42000}"""
    private val pos2 = """{"sig":"4:abc123","index":3,"position":60000}"""

    @Test fun escritura_y_lectura_de_la_posicion_ida_y_vuelta() {
        val d = tmpDir(); val f = File(d, "_posicion.json")
        AtomicFiles.write(f, pos1, conCopia = true)
        assertEquals(pos1, AtomicFiles.read(f, parsePos)!!.valor)
    }

    @Test fun un_posicion_danado_se_recupera_de_la_copia_bak() {
        val d = tmpDir(); val f = File(d, "_posicion.json")
        AtomicFiles.write(f, pos1, conCopia = true)   // deja .bak=pos1 (al no existir aún, no hay copia previa)
        AtomicFiles.write(f, pos2, conCopia = true)   // ahora .bak=pos1, principal=pos2
        // El principal se corrompe (p. ej. corte justo al escribir en un sistema sin reemplazo atómico):
        f.writeText("basura a medio escribir")
        val r = AtomicFiles.read(f, parsePos)
        assertNotNull("se recupera de .bak", r)
        assertEquals("copia", r!!.origen)
        assertEquals(pos1, r.valor)   // la posición anterior, no se pierde la cola
    }

    @Test fun si_principal_y_copia_fallan_se_aparta_y_no_se_pierde_silenciosamente() {
        val d = tmpDir(); val f = File(d, "_posicion.json")
        f.writeText("basura"); File(d, "_posicion.json.bak").writeText("tambien basura")
        assertNull(AtomicFiles.read(f, parsePos))
        assertTrue("el dañado se aparta, no se borra", d.listFiles()!!.any { it.name.contains(".danada-") })
    }

    @Test fun el_fallback_de_escritura_no_deja_un_tmp_como_definitivo() {
        val d = tmpDir(); val f = File(d, "_posicion.json")
        AtomicFiles.write(f, pos1, conCopia = true)
        assertTrue("no queda .tmp tras una escritura correcta", d.listFiles()!!.none { it.name.endsWith(".tmp") })
        assertEquals(pos1, AtomicFiles.read(f, parsePos)!!.valor)
    }
}
