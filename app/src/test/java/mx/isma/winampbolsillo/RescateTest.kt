package mx.isma.winampbolsillo

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream

class RescateTest {
    private val base = File.createTempFile("rescate", "").let { it.delete(); it.mkdirs(); it }
    private fun poner(ruta: String, texto: String) = File(base, ruta).apply { parentFile!!.mkdirs(); writeText(texto) }
    private fun leer(ruta: String) = File(base, ruta).readText()
    private fun emisora(id: String, nombre: String = "Radio $id") =
        """{"id":"$id","nombre":"$nombre","url":"https://ejemplo.invalid/$id"}"""
    private fun libro(vararg f: String) = """{"version":1,"favoritas":[${f.joinToString(",")}],"recientes":[]}"""
    private fun apartadosCon(texto: String) = Rescate.apartados(base).filter { leer(it) == texto }

    @Test fun un_libro_sano_no_ofrece_reparaciones() {
        poner(LibroRadio.RUTA, libro(emisora("a")))
        assertTrue(Rescate.opcionesRadio(base).isEmpty())
    }

    @Test fun repetidas_identicas_no_bloquean_y_distintas_si() {
        assertEquals(0, LibroRadio.leer(libro(emisora("a"), emisora("a"))).descartadas)
        assertEquals(1, LibroRadio.leer(libro(emisora("a"), emisora("a", "Otra"))).descartadas)
    }

    @Test fun con_favoritas_parciales_se_recupera_la_copia_completa_y_se_conserva_el_original() {
        val danado = libro(emisora("a"), "{\"id\":\"roto\"}"); val copia = libro(emisora("a"), emisora("b"))
        poner(LibroRadio.RUTA, danado); poner(LibroRadio.RUTA + ".bak", copia)
        val opciones = Rescate.opcionesRadio(base)
        assertEquals(listOf("copia", "principal"), opciones.map { it.origen })
        assertEquals(1, opciones.last().perdidas)
        assertNull(Rescate.repararRadio(base, "copia"))
        assertEquals(2, LibroRadio.deDisco(base)!!.favoritas.size)
        assertEquals(1, apartadosCon(danado).size)
        assertTrue(Rescate.opcionesRadio(base).isEmpty())
    }

    @Test fun sin_nada_legible_solo_se_ofrece_vaciar_conservando_los_bytes() {
        poner(LibroRadio.RUTA, "{roto")
        assertEquals("vacio", Rescate.opcionesRadio(base).single().origen)
        assertNull(Rescate.repararRadio(base, "vacio"))
        assertEquals(1, apartadosCon("{roto").size)
    }

    @Test fun editar_usando_la_copia_aparta_antes_el_principal_ilegible() {
        poner(LibroRadio.RUTA, "{roto"); poner(LibroRadio.RUTA + ".bak", libro(emisora("a")))
        assertNull(LibroRadio.cambiarEnDisco(base) { it.copy(favoritas = emptyList()) }.problema)
        assertEquals(1, apartadosCon("{roto").size)
        assertEquals(libro(emisora("a")), leer(LibroRadio.RUTA + ".bak"))
    }

    @Test fun la_copia_de_rescate_lleva_lo_apartado_sin_cambiar_nada() {
        poner("restauracion/pendientes.json.danada-1", "x"); poner("playlists/L.json.danada-2", "y"); poner("playlists/Sana.json", "z")
        val salida = ByteArrayOutputStream()
        assertEquals(2, Rescate.exportar(base, salida))
        val nombres = ZipInputStream(ByteArrayInputStream(salida.toByteArray())).use { z ->
            generateSequence { z.nextEntry }.map { it.name }.toList()
        }
        assertEquals(setOf("restauracion/pendientes.json.danada-1", "playlists/L.json.danada-2"), nombres.toSet())
        assertEquals("x", leer("restauracion/pendientes.json.danada-1"))
    }

    @Test fun un_registro_ilegible_se_archiva_sin_borrar_nada_y_abre_la_puerta() {
        poner("restauracion/diario.json", "{roto"); poner("restauracion/previo/1/playlists/A.json", "anterior")
        assertTrue(Rescate.diarioIlegible(base))
        assertNull(Rescate.archivarDiario(base, ahora = 7))
        assertEquals("{roto", leer("restauracion/archivado-7/diario.json"))
        assertEquals("anterior", leer("restauracion/archivado-7/previo/1/playlists/A.json"))
        assertFalse(Rescate.diarioIlegible(base))
    }

    @Test fun un_registro_legible_no_se_archiva() {
        poner("restauracion/diario.json", """{"estado":"aplicando","id":"1"}""")
        assertNotNull(Rescate.archivarDiario(base))
        assertTrue(File(base, "restauracion/diario.json").isFile)
    }

    @Test fun un_pedido_viejo_ya_no_se_aplica() {
        var reloj = 1000L
        val p = OrdenesPendientes { reloj }
        p.anotar(Orden(ComoEntra.AL_FINAL, listOf("a" to null), marca = 1L, pedida = reloj))
        reloj += OrdenesPendientes.VIGENCIA_MS + 1
        val r = p.tomar(1L)
        assertTrue(r.vigentes.isEmpty())
        assertEquals(1, r.descartadas)
    }
}
