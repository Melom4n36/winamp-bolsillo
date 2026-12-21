package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Importación de skins: nombres y colisiones sin sobrescribir ni borrar copias existentes (lógica pura). */
class SkinImportTest {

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

    @Test fun una_retirada_se_coloca_pero_no_se_aplica_sola() {
        // Importar Diablo/Doom: se le asigna destino (el archivo se conserva) pero NO se aplica tras importar.
        val dest = SkinImport.destinoSinColision("diablo_ii.wsz") { false }
        assertEquals("diablo_ii.wsz", dest)
        assertFalse(SkinRetiro.aplicableTrasImportar(dest))
    }

    @Test fun una_skin_normal_importada_si_se_aplica() {
        assertTrue(SkinRetiro.aplicableTrasImportar(SkinImport.nombreArchivo("AmpTech4.wsz")))
    }
}
