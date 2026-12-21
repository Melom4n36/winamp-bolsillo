package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Importación de skins: nombres y colisiones sin sobrescribir ni borrar copias existentes (lógica pura). */
class SkinImportTest {

    private fun skinValida(): ByteArray {
        val b = ByteArrayOutputStream()
        ZipOutputStream(b).use { z -> z.putNextEntry(ZipEntry("main.bmp")); z.write(ByteArray(64)); z.closeEntry() }
        return b.toByteArray()
    }

    // --- decidir(): el flujo real con bytes (válido, inválido/vacío, colisión, retirada con colisión)

    @Test fun decidir_un_archivo_valido_sin_colision_lo_importa() {
        val r = SkinImport.decidir("Mi Skin.wsz", skinValida()) { false }
        assertEquals(SkinImport.Resultado.Importar("Mi Skin.wsz"), r)
    }

    @Test fun decidir_un_archivo_invalido_o_vacio_lo_rechaza() {
        assertEquals(SkinImport.Resultado.Rechazar, SkinImport.decidir("x.wsz", ByteArray(0)) { false })
        assertEquals(SkinImport.Resultado.Rechazar, SkinImport.decidir("x.wsz", "basura".toByteArray()) { false })
    }

    @Test fun decidir_con_colision_elige_nombre_nuevo_y_conserva_la_copia() {
        val existen = setOf("Rock.wsz")
        val r = SkinImport.decidir("Rock.wsz", skinValida()) { it in existen }
        assertEquals(SkinImport.Resultado.Importar("Rock (2).wsz"), r)
    }

    @Test fun decidir_una_retirada_se_salta_aunque_el_nombre_colisione() {
        // CLAVE: Diablo/Doom se descartan por la identidad del ORIGEN, ANTES de resolver la colisión.
        // No debe volverse "diablo_ii (2).wsz" ni aplicarse ni aparecer.
        assertEquals(SkinImport.Resultado.SaltarRetirada, SkinImport.decidir("diablo_ii.wsz", skinValida()) { it == "diablo_ii.wsz" })
        assertEquals(SkinImport.Resultado.SaltarRetirada, SkinImport.decidir("DOOM_II_AMP_update.wsz", skinValida()) { false })
    }

    @Test fun decidir_una_retirada_se_salta_aun_si_el_contenido_fuera_invalido() {
        // La identidad se evalúa antes que el contenido: una retirada nunca llega a validarse ni a renombrarse.
        assertEquals(SkinImport.Resultado.SaltarRetirada, SkinImport.decidir("diablo_ii.wsz", ByteArray(0)) { false })
    }

    @Test fun el_nombre_de_destino_asegura_extension_wsz() {
        assertEquals("Cool Skin.wsz", SkinImport.nombreArchivo("Cool Skin.wsz"))
        assertEquals("Cool Skin.wsz", SkinImport.nombreArchivo("Cool Skin.zip"))
        assertEquals("Cool Skin.wsz", SkinImport.nombreArchivo("Cool Skin"))
        assertEquals("skin.wsz", SkinImport.nombreArchivo(""))
    }

    @Test fun sin_colision_conserva_el_nombre() {
        val existen = emptySet<String>()
        assertEquals("rock.wsz", SkinImport.destinoSinColision("rock.wsz") { it in existen })
    }

    @Test fun un_nombre_repetido_no_sobrescribe_sino_que_usa_uno_nuevo() {
        val existen = setOf("rock.wsz")
        val dest = SkinImport.destinoSinColision("rock.wsz") { it in existen }
        assertEquals("rock (2).wsz", dest)
        assertFalse("nunca devuelve uno existente", dest in existen)   // la copia del usuario se conserva
    }

    @Test fun colisiones_sucesivas_incrementan_el_sufijo() {
        val existen = setOf("rock.wsz", "rock (2).wsz", "rock (3).wsz")
        assertEquals("rock (4).wsz", SkinImport.destinoSinColision("rock.wsz") { it in existen })
    }

    @Test fun importar_la_misma_skin_dos_veces_crea_una_copia_no_pisa_la_anterior() {
        val existen = mutableSetOf<String>()
        val a = SkinImport.destinoSinColision("mi.wsz") { it in existen }; existen += a
        val b = SkinImport.destinoSinColision("mi.wsz") { it in existen }; existen += b
        assertEquals("mi.wsz", a)
        assertEquals("mi (2).wsz", b)
        assertEquals(2, existen.size)   // las dos conviven
    }

    @Test fun una_skin_normal_importada_si_se_aplica() {
        assertTrue(SkinRetiro.aplicableTrasImportar(SkinImport.nombreArchivo("AmpTech4.wsz")))
        assertEquals(SkinImport.Resultado.Importar("AmpTech4.wsz"), SkinImport.decidir("AmpTech4.wsz", skinValida()) { false })
    }
}
