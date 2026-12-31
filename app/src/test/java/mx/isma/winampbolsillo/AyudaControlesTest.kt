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
        // 29 propuestas aprobadas + 9 candidatas sin aprobar (SFCommandSkin y las ocho de la revisión del 31 dic).
        assertEquals(38, AyudaControles.archivos.size)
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
        // AMPBOY, ascii, Bionica y Calculator salen de la lista: tienen una candidata puntual (ver abajo).
        val referencias = listOf("24k", "AmpTech", "Bento", "Blue Jeans", "EXPENSIVE")
        val archivos = carpeta.listFiles()!!.map { it.name }
        for (r in referencias) {
            val coinciden = archivos.filter { it.lowercase().replace('_', ' ').startsWith(r.lowercase()) }
            assertTrue("no se encontró la referencia $r en $archivos", coinciden.isNotEmpty())
            for (n in coinciden) assertFalse("la referencia $n no debe tener ayudas", AyudaControles.candidato(n))
        }
    }

    private fun solo(
        acento: Long, fondo: Long,
        principal: AyudaControles.Principal = AyudaControles.Principal.NADA,
        presets: AyudaControles.Etiqueta = AyudaControles.Etiqueta.NINGUNA,
    ) = AyudaControles.Ayuda(principal = principal, presets = presets, acento = acento.toInt(), fondo = fondo.toInt())

    @Test fun las_candidatas_en_referencias_solo_anaden_lo_revisado() {
        val raya = AyudaControles.Principal.SUBRAYADO
        assertEquals(solo(0xFFE05A10, 0xFFFFFFFF, principal = raya), ayudaDe("AMPBOY.wsz"))
        assertEquals(solo(0xFF1E2AB8, 0xFFFFFFFF, principal = raya), ayudaDe("calculator.wsz"))
        assertEquals(solo(0xFFFFFF00, 0xFF000000, principal = AyudaControles.Principal.CHIPS), ayudaDe("ascii.wsz"))
        assertEquals(
            solo(0xFFD4F000, 0xFF262B12, presets = AyudaControles.Etiqueta.DEBAJO),
            ayudaDe("Bionica_v2_classic_green.wsz"),
        )
    }

    @Test fun la_skin_clasica_queda_sin_ayudas() {
        assertFalse(AyudaControles.candidato("base.wsz"))
    }

    private fun ayudaDe(nombre: String) = AyudaControles.identificar(nombre, firma(File(carpeta, nombre)))!!

    @Test fun las_que_isma_pide_conservar_solo_cambian_en_lo_revisado() {
        assertTrue(File(carpeta, "CarnivalNight.wsz").isFile)
        assertFalse(AyudaControles.candidato("CarnivalNight.wsz"))
        val rotulo = AyudaControles.Etiqueta.DEBAJO
        assertEquals(
            solo(0xFFFFC24A, 0xFF26262A, principal = AyudaControles.Principal.CHIPS, presets = rotulo),
            ayudaDe("Fruity_Loops_AMP.wsz"),
        )
        assertEquals(
            solo(0xFFE8953C, 0xFF2A1808, principal = AyudaControles.Principal.LINEA_AMBAR, presets = rotulo),
            ayudaDe("intolerant3D & loiden - remake.wsz"),
        )
        assertEquals(solo(0xFF8FD8FF, 0xFF101A20, presets = rotulo), ayudaDe("joc_nightfly.wsz"))
        assertEquals(solo(0xFFFFE14A, 0xFF101070, presets = rotulo), ayudaDe("snes_sim_city_by_hankola.wsz"))
    }

    private fun luminancia(color: Int): Double {
        fun canal(d: Int): Double {
            val v = ((color shr d) and 0xFF) / 255.0
            return if (v <= 0.04045) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * canal(16) + 0.7152 * canal(8) + 0.0722 * canal(0)
    }

    @Test fun el_presets_pulsado_de_commander_keen_se_lee_sobre_su_azul() {
        val a = ayudaDe("Commander_Keen_4.wsz")
        val (claro, oscuro) = listOf(luminancia(a.tintaPulsada!!), luminancia(a.acento)).sortedDescending()
        assertTrue("contraste insuficiente", (claro + 0.05) / (oscuro + 0.05) >= 4.5)
    }

    @Test fun cold_pak_contornea_su_perilla_sin_barras_rectangulares() {
        val a = ayudaDe("Cold-Pak.wsz")
        assertTrue(a.aro)
        assertFalse(a.marcas)
    }

    @Test fun los_parches_solo_existen_en_cuatro_skins_y_caben() {
        val con = carpeta.listFiles()!!.filter { AyudaControles.candidato(it.name) && ayudaDe(it.name).parches.isNotEmpty() }
        assertEquals(4, con.size)
        for (f in con) {
            java.util.zip.ZipFile(f).use { zip ->
                for (p in ayudaDe(f.name).parches) {
                    assertTrue("${f.name}: fuera de la ventana EQ", p.dx >= 0 && p.dy >= 0 && p.dx + p.ancho <= 275 && p.dy + p.alto <= 116)
                    assertTrue("${f.name}: mezcla inválida", p.alfa in 0..255)
                    val e = zip.entries().asSequence().first { it.name.substringAfterLast('/').equals(p.hoja, true) }
                    val cab = zip.getInputStream(e).use { s -> ByteArray(26).also { java.io.DataInputStream(s).readFully(it) } }
                    val b = java.nio.ByteBuffer.wrap(cab).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                    val ancho = b.getInt(18)
                    val alto = kotlin.math.abs(b.getInt(22))
                    assertTrue("${f.name}: recorte fuera de ${p.hoja}", p.sx >= 0 && p.sy >= 0 && p.sx + p.ancho <= ancho && p.sy + p.alto <= alto)
                }
            }
        }
    }

}
