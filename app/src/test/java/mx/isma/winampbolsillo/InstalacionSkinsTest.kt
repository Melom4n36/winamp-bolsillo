package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import mx.isma.winampbolsillo.InstalacionSkins.Accion

/**
 * Decisión de instalación/actualización de skins empaquetados (lógica pura). Cubre: instalar nuevo, omitir si ya está
 * al día, actualizar la versión empaquetada anterior sin tocar lo que el usuario modificó, cambios del mismo tamaño
 * (la firma los detecta) y el manifiesto baseline.
 */
class InstalacionSkinsTest {

    @Test fun instala_cuando_no_existe_en_el_dispositivo() {
        assertEquals(Accion.COPIAR, InstalacionSkins.decidir("asset", firmaDispositivo = null, firmaRegistrada = null))
        assertEquals(Accion.COPIAR, InstalacionSkins.decidir("asset", firmaDispositivo = null, firmaRegistrada = "vieja"))
    }

    @Test fun omite_si_ya_tiene_el_contenido_del_asset() {
        assertEquals(Accion.OMITIR, InstalacionSkins.decidir("asset", firmaDispositivo = "asset", firmaRegistrada = null))
        assertEquals(Accion.OMITIR, InstalacionSkins.decidir("asset", firmaDispositivo = "asset", firmaRegistrada = "vieja"))
    }

    @Test fun actualiza_la_version_empaquetada_anterior_sin_modificar() {
        // El archivo del dispositivo es la versión anterior (registrada/baseline), el asset cambió → actualizar.
        assertEquals(Accion.COPIAR, InstalacionSkins.decidir("nuevo", firmaDispositivo = "vieja", firmaRegistrada = "vieja"))
    }

    @Test fun conserva_lo_que_el_usuario_modifico() {
        // Difiere del asset y de lo registrado → es una modificación del usuario: no sobrescribir.
        assertEquals(Accion.CONSERVAR_USUARIO, InstalacionSkins.decidir("nuevo", firmaDispositivo = "mod_usuario", firmaRegistrada = "vieja"))
        // Sin registro y difiere del asset → conservar (no se puede probar que no la tocó el usuario).
        assertEquals(Accion.CONSERVAR_USUARIO, InstalacionSkins.decidir("nuevo", firmaDispositivo = "algo", firmaRegistrada = null))
    }

    @Test fun un_cambio_del_mismo_tamano_se_detecta_por_firma() {
        // Dos contenidos distintos del mismo tamaño dan firmas distintas (lo que el tamaño solo no distinguía).
        val a = InstalacionSkins.firma("AAAA".toByteArray())
        val b = InstalacionSkins.firma("AAAB".toByteArray())
        assertEquals(4, "AAAA".length); assertEquals(4, "AAAB".length)
        assertNotEquals(a, b)
        // Y la decisión los trata como actualización si el del dispositivo era el anterior registrado.
        assertEquals(Accion.COPIAR, InstalacionSkins.decidir(b, firmaDispositivo = a, firmaRegistrada = a))
    }

    @Test fun la_firma_es_estable_y_hexadecimal() {
        val x = "contenido wsz".toByteArray()
        assertEquals(InstalacionSkins.firma(x), InstalacionSkins.firma(x.copyOf()))
        val f = InstalacionSkins.firma(x)
        assertEquals(64, f.length)                           // SHA-256 = 32 bytes = 64 hex
        assertTrue(f.all { it in "0123456789abcdef" })
    }

    @Test fun baseline_se_parsea_ignorando_comentarios_y_vacios() {
        val txt = """
            # comentario
            Fallout_Pip-Boy_3000_Green_v4.wsz=6922eda5

            Fallout_Pip-Boy_3000_Amber_v4.wsz=cb380f48
            mala_sin_igual
        """.trimIndent()
        val m = InstalacionSkins.parseBaseline(txt)
        assertEquals(2, m.size)
        assertEquals("6922eda5", m["Fallout_Pip-Boy_3000_Green_v4.wsz"])
        assertEquals("cb380f48", m["Fallout_Pip-Boy_3000_Amber_v4.wsz"])
        assertTrue(InstalacionSkins.parseBaseline(null).isEmpty())
        assertTrue(InstalacionSkins.parseBaseline("").isEmpty())
    }
}
