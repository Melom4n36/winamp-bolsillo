package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class AyudaControlesTest {
    // Gradle ejecuta las pruebas desde app/; la corrida local con kotlinc, desde la raíz.
    private val carpeta = listOf("src/main/assets/skins_bundled", "app/src/main/assets/skins_bundled")
        .map(::File).first { it.isDirectory }

    private fun firma(f: File) = MessageDigest.getInstance("SHA-256").digest(f.readBytes())
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    @Test fun cada_ayuda_corresponde_a_un_archivo_empaquetado_exacto() {
        val porNombre = carpeta.listFiles()!!.filter { it.name.endsWith(".wsz") }.associateBy { it.name.lowercase() }
        assertEquals(67, porNombre.size)
        assertEquals(34, AyudaControles.archivos.size)
        for (nombre in AyudaControles.archivos) {
            val f = porNombre[nombre]
            assertNotNull("no está empaquetada: $nombre", f)
            assertNotNull("firma distinta: $nombre", AyudaControles.identificar(f!!.name, firma(f)))
        }
    }

    @Test fun no_interviene_copias_renombradas_o_editadas() {
        val f = File(carpeta, "Cold-Pak.wsz")
        val buena = firma(f)
        assertTrue(AyudaControles.candidato("COLD-PAK.WSZ"))
        assertNotNull(AyudaControles.identificar("COLD-PAK.WSZ", buena.uppercase()))
        assertNull(AyudaControles.identificar("Cold-Pak.wsz", "0".repeat(64)))
        assertNull(AyudaControles.identificar("Cold-Pak (1).wsz", buena))
        assertFalse(AyudaControles.candidato("Mi Cold-Pak.wsz"))
    }

    @Test fun las_skins_de_referencia_no_se_tocan() {
        val referencias = listOf("24k", "AMPBOY", "AmpTech", "ascii", "Bento", "Bionica", "Blue Jeans", "Calculator",
            "EXPENSIVE")
        val archivos = carpeta.listFiles()!!.map { it.name }
        for (r in referencias) {
            val coinciden = archivos.filter { it.lowercase().replace('_', ' ').startsWith(r.lowercase()) }
            assertTrue("no se encontró la referencia $r en $archivos", coinciden.isNotEmpty())
            for (n in coinciden) assertFalse("la referencia $n no debe tener ayudas", AyudaControles.candidato(n))
        }
    }

    @Test fun la_skin_clasica_queda_sin_ayudas() {
        assertFalse(AyudaControles.candidato("base.wsz"))
    }
}
