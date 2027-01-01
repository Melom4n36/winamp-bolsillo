package mx.isma.winampbolsillo

import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** KOS-10, 12 y 21. Lógica pura; el cableado con el reproductor no se prueba aquí. */
class OrdenesColaTest {
    private fun orden(como: ComoEntra, vararg u: String, inicio: Int = 0, marca: Long? = 1L, ext: Boolean = false) =
        Orden(como, u.map { it to "n-$it" }, inicio, ext, marca)

    @Test fun conservan_el_modo_la_posicion_los_nombres_y_el_trato_de_extensiones_en_orden() {
        val p = OrdenesPendientes()
        p.anotar(orden(ComoEntra.REEMPLAZAR, "a", "b", inicio = 1, ext = true))
        p.anotar(orden(ComoEntra.AL_FINAL, "c"))
        p.anotar(orden(ComoEntra.SIGUIENTE, "d"))
        val r = p.tomar(1L)
        assertEquals(listOf(ComoEntra.REEMPLAZAR, ComoEntra.AL_FINAL, ComoEntra.SIGUIENTE), r.vigentes.map { it.como })
        assertEquals(1, r.vigentes[0].inicio); assertTrue(r.vigentes[0].quitarExtension)
        assertEquals("n-b", r.vigentes[0].items[1].second)
        assertEquals(0, r.descartadas)
        assertTrue("se entregan una sola vez", p.tomar(1L).vigentes.isEmpty())
    }

    @Test fun una_de_reemplazo_descarta_las_anteriores() {
        val p = OrdenesPendientes()
        p.anotar(orden(ComoEntra.AL_FINAL, "a"))
        assertFalse(p.hayReemplazo(1L))
        p.anotar(orden(ComoEntra.REEMPLAZAR, "b"))
        assertTrue(p.hayReemplazo(1L))
        assertEquals(listOf("b"), p.tomar(1L).vigentes.flatMap { o -> o.items.map { it.first } })
    }

    @Test fun lo_pedido_antes_de_restaurar_no_se_ejecuta() {
        val p = OrdenesPendientes()
        p.anotar(orden(ComoEntra.AL_FINAL, "vieja", marca = 1L))
        assertFalse("pedida con la cola cerrada", p.anotar(orden(ComoEntra.AL_FINAL, "durante", marca = null)))
        p.anotar(orden(ComoEntra.AL_FINAL, "nueva", marca = 2L))
        val r = p.tomar(2L)
        assertEquals(listOf("nueva"), r.vigentes.map { it.items[0].first })
        assertEquals(1, r.descartadas)
    }

    @Test fun el_menu_no_actua_si_la_cola_cambio_aunque_haya_repetidas() {
        val s = SeleccionCola(listOf("a", "b", "a"), 2)
        assertTrue(s.vigente(listOf("a", "b", "a")))
        assertFalse(s.vigente(listOf("b", "a")))
        assertFalse("misma ruta en esa posición pero lista distinta", s.vigente(listOf("a", "a", "a")))
        assertFalse(s.vigente(emptyList()))
        assertFalse(SeleccionCola(listOf("a"), 5).vigente(listOf("a")))
    }

    private val dir = File.createTempFile("traspaso", "").let { it.delete(); it }

    @Test fun una_biblioteca_grande_pasa_entera_en_orden_y_una_sola_vez() {
        val uris = List(40_000) { "content://media/external/audio/media/${it % 900}" }
        val nombres = List(40_000) { "Canción $it 🎵 ñ" }
        val t = Traspaso(dir)
        val token = t.guardar(uris, nombres)
        val s = t.tomar(token)!!
        assertEquals(uris, s.uris); assertEquals(nombres, s.nombres)
        assertNull(t.tomar(token))
    }

    @Test fun nunca_recorta_falla_entero() {
        assertThrows(TraspasoException::class.java) { Traspaso(dir, maxElementos = 2).guardar(listOf("a", "b", "c")) }
        assertThrows(TraspasoException::class.java) { Traspaso(dir, maxBytes = 20).guardar(listOf("a".repeat(100))) }
        assertTrue(dir.list().orEmpty().isEmpty())
    }

    @Test fun un_archivo_cortado_o_un_nombre_ajeno_no_dan_una_lista_a_medias() {
        val t = Traspaso(dir)
        val token = t.guardar(listOf("a", "b", "c"))
        File(dir, token).apply { writeBytes(readBytes().copyOf(12)) }
        assertNull(t.tomar(token))
        assertNull(t.tomar("../fuera"))
    }
}
