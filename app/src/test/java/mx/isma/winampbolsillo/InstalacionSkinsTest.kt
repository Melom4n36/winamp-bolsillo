package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import mx.isma.winampbolsillo.InstalacionSkins.Accion

/**
 * Decisión y contabilidad de instalación/actualización de skins empaquetados (lógica pura). Cubre: instalar nuevo,
 * omitir si ya está al día, actualizar CUALQUIER versión empaquetada anterior conocida (EXP 60 y 0ec0b62) sin tocar
 * lo que el usuario modificó, cambios del mismo tamaño (la firma los detecta), el manifiesto baseline con varias
 * firmas por skin, y que conservar no se registre como actualizado y una copia fallida se reintente.
 */
class InstalacionSkinsTest {

    @Test fun instala_cuando_no_existe_en_el_dispositivo() {
        assertEquals(Accion.COPIAR, InstalacionSkins.decidir("asset", firmaDispositivo = null, firmasAnteriores = emptySet()))
        assertEquals(Accion.COPIAR, InstalacionSkins.decidir("asset", firmaDispositivo = null, firmasAnteriores = setOf("vieja")))
    }

    @Test fun omite_si_ya_tiene_el_contenido_del_asset() {
        assertEquals(Accion.OMITIR, InstalacionSkins.decidir("asset", firmaDispositivo = "asset", firmasAnteriores = emptySet()))
        assertEquals(Accion.OMITIR, InstalacionSkins.decidir("asset", firmaDispositivo = "asset", firmasAnteriores = setOf("vieja")))
    }

    @Test fun actualiza_la_version_empaquetada_anterior_sin_modificar() {
        assertEquals(Accion.COPIAR, InstalacionSkins.decidir("nuevo", firmaDispositivo = "vieja", firmasAnteriores = setOf("vieja")))
    }

    @Test fun actualiza_desde_cualquiera_de_varias_versiones_anteriores() {
        // El Pip-Boy tiene dos versiones empaquetadas anteriores: EXP 60 y 0ec0b62. Desde ambas debe actualizar.
        val anteriores = setOf("exp60", "intermedia_0ec0b62")
        assertEquals(Accion.COPIAR, InstalacionSkins.decidir("nuevo", firmaDispositivo = "exp60", firmasAnteriores = anteriores))
        assertEquals(Accion.COPIAR, InstalacionSkins.decidir("nuevo", firmaDispositivo = "intermedia_0ec0b62", firmasAnteriores = anteriores))
        // Pero una modificación del usuario (no es ninguna de las anteriores) se conserva.
        assertEquals(Accion.CONSERVAR_USUARIO, InstalacionSkins.decidir("nuevo", firmaDispositivo = "mod_usuario", firmasAnteriores = anteriores))
    }

    @Test fun conserva_lo_que_el_usuario_modifico() {
        assertEquals(Accion.CONSERVAR_USUARIO, InstalacionSkins.decidir("nuevo", firmaDispositivo = "mod_usuario", firmasAnteriores = setOf("vieja")))
        // Sin registro ni baseline y difiere del asset → conservar (no se puede probar que no la tocó el usuario).
        assertEquals(Accion.CONSERVAR_USUARIO, InstalacionSkins.decidir("nuevo", firmaDispositivo = "algo", firmasAnteriores = emptySet()))
    }

    @Test fun un_cambio_del_mismo_tamano_se_detecta_por_firma() {
        val a = InstalacionSkins.firma("AAAA".toByteArray())
        val b = InstalacionSkins.firma("AAAB".toByteArray())
        assertEquals(4, "AAAA".length); assertEquals(4, "AAAB".length)
        assertNotEquals(a, b)
        assertEquals(Accion.COPIAR, InstalacionSkins.decidir(b, firmaDispositivo = a, firmasAnteriores = setOf(a)))
    }

    @Test fun la_firma_es_estable_y_hexadecimal() {
        val x = "contenido wsz".toByteArray()
        assertEquals(InstalacionSkins.firma(x), InstalacionSkins.firma(x.copyOf()))
        val f = InstalacionSkins.firma(x)
        assertEquals(64, f.length)
        assertTrue(f.all { it in "0123456789abcdef" })
    }

    @Test fun baseline_admite_varias_firmas_por_skin() {
        val txt = """
            # comentario
            Fallout_Pip-Boy_3000_Green_v4.wsz=6922eda5,3e6efe4f

            Fallout_Pip-Boy_3000_Amber_v4.wsz=cb380f48, 1dfa1ce6
            mala_sin_igual
        """.trimIndent()
        val m = InstalacionSkins.parseBaseline(txt)
        assertEquals(2, m.size)
        assertEquals(setOf("6922eda5", "3e6efe4f"), m["Fallout_Pip-Boy_3000_Green_v4.wsz"])
        assertEquals(setOf("cb380f48", "1dfa1ce6"), m["Fallout_Pip-Boy_3000_Amber_v4.wsz"])  // tolera espacios
        assertTrue(InstalacionSkins.parseBaseline(null).isEmpty())
        assertTrue(InstalacionSkins.parseBaseline("").isEmpty())
    }

    @Test fun baseline_acumula_firmas_del_mismo_skin_en_varias_lineas() {
        val txt = "s.wsz=a\ns.wsz=b\n"
        assertEquals(setOf("a", "b"), InstalacionSkins.parseBaseline(txt)["s.wsz"])
    }

    // ---- contabilidad (resultado) ----

    @Test fun copiar_con_exito_registra_firma_y_no_es_fallo() {
        val r = InstalacionSkins.resultado(Accion.COPIAR, "asset", copiaOk = true)
        assertEquals("asset", r.registrar)
        assertFalse(r.fallo)
    }

    @Test fun copiar_fallida_no_registra_y_obliga_a_reintentar() {
        val r = InstalacionSkins.resultado(Accion.COPIAR, "asset", copiaOk = false)
        assertNull(r.registrar)            // no se registra la firma
        assertTrue(r.fallo)                // se marca fallo → no se marca la versión → se reintenta
    }

    @Test fun omitir_registra_firma_sin_fallo() {
        val r = InstalacionSkins.resultado(Accion.OMITIR, "asset", copiaOk = true)
        assertEquals("asset", r.registrar)
        assertFalse(r.fallo)
    }

    @Test fun conservar_no_se_registra_como_actualizado_ni_es_fallo() {
        val r = InstalacionSkins.resultado(Accion.CONSERVAR_USUARIO, "asset", copiaOk = true)
        assertNull(r.registrar)            // una copia personal NO se registra como si se hubiera actualizado
        assertFalse(r.fallo)               // conservar no es fallo: no bloquea la versión
    }
}
