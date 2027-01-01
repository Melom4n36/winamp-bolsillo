package mx.isma.winampbolsillo

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** KOS-31: «se leyó» no es «se leyó entero». Una candidata o un campo descartado al convertir cuenta como ilegible. */
class PendientesIntegrosTest {
    private val base = File.createTempFile("kos31", "").let { it.delete(); it.mkdirs(); it }
    private val vivo = File(base, "restauracion/pendientes.json")
    private val copia = File(base, "restauracion/pendientes.json.bak")

    private fun escribir(texto: String, bak: String? = null) {
        vivo.parentFile!!.mkdirs(); vivo.writeText(texto); bak?.let { copia.writeText(it) }
    }

    private fun archivo(extra: String) =
        "{\"version\":1,\"pendientes\":[{\"lista\":\"Viaje.json\",\"indice\":0,\"uriOriginal\":\"content://o\",\"veredicto\":\"CONFIRMAR\"$extra}]}"

    private val BUENA = "{\"uri\":\"content://c\",\"nombre\":\"c.mp3\",\"bytes\":10,\"duracionMs\":2000,\"huella\":\"h\"}"

    /** Cada uno pierde algo al convertirse. */
    private val PARCIALES = mapOf(
        "candidata sin uri" to ",\"candidatas\":[$BUENA,{\"nombre\":\"sin-uri.mp3\"}]",
        "candidata anterior inválida" to ",\"candidatas\":[$BUENA],\"anteriores\":[{\"uri\":7}]",
        "candidata que no es objeto" to ",\"candidatas\":[\"content://c\"]",
        "candidatas que no es lista" to ",\"candidatas\":{\"uri\":\"content://c\"}",
        "anteriores que no es lista" to ",\"anteriores\":\"content://c\"",
        "bytes de candidata como texto" to ",\"candidatas\":[{\"uri\":\"content://c\",\"bytes\":\"10\"}]",
        "duración con decimales" to ",\"candidatas\":[{\"uri\":\"content://c\",\"duracionMs\":2.5}]",
        "huella que no es texto" to ",\"candidatas\":[{\"uri\":\"content://c\",\"huella\":5}]",
        "nombre de candidata que no es texto" to ",\"candidatas\":[{\"uri\":\"content://c\",\"nombre\":[]}]",
        "referencia que no es objeto" to ",\"referencia\":\"c.mp3\"",
        "dato de referencia de otro tipo" to ",\"referencia\":{\"titulo\":3}",
        "nivel desconocido" to ",\"nivel\":\"SEGURÍSIMA\"",
        "motivo que no es texto" to ",\"motivo\":1",
        "nombre que no es texto" to ",\"nombre\":{}",
        "cambio sin confirmar que no es texto" to ",\"solicitada\":true",
        "firma que no es texto" to ",\"firma\":12",
        "copias que no es entero" to ",\"copias\":\"2\"",
    )

    @Test fun una_lectura_que_pierde_algo_no_cuenta_como_completa() {
        for ((caso, extra) in PARCIALES) {
            escribir(archivo(extra))
            assertNull(caso, PendientesStore.cargarCompletos(base))
            assertEquals(caso, 1, PendientesStore.deTextoEstricto(archivo(extra)).descartadas)
        }
        escribir("{\"version\":1,\"pendientes\":[{\"lista\":\"Viaje.json\",\"indice\":1.5,\"uriOriginal\":\"content://o\",\"veredicto\":\"CONFIRMAR\"}]}")
        assertNull(PendientesStore.cargarCompletos(base))
    }

    @Test fun los_tres_formatos_anteriores_y_los_opcionales_ausentes_o_nulos_siguen_completos() {
        val validos = mapOf(
            "mínimo" to "",
            "primer formato" to ",\"nombre\":\"o.mp3\",\"motivo\":\"m\",\"candidatas\":[{\"uri\":\"content://c\",\"nombre\":\"c.mp3\",\"bytes\":null,\"duracionMs\":null,\"huella\":null}]",
            "segundo formato" to ",\"nombre\":null,\"motivo\":\"m\",\"nivel\":\"FUERTE\",\"candidatas\":[$BUENA],\"referencia\":null",
            "formato actual" to ",\"nivel\":\"DUDOSA\",\"candidatas\":[],\"referencia\":{\"nombre\":\"o.mp3\",\"bytes\":10,\"titulo\":null},\"anteriores\":[$BUENA],\"solicitada\":null,\"firma\":\"1:2\",\"copias\":3",
            "todo nulo" to ",\"nombre\":null,\"motivo\":null,\"nivel\":null,\"candidatas\":null,\"anteriores\":null,\"referencia\":null,\"solicitada\":null,\"firma\":null,\"copias\":null",
        )
        for ((caso, extra) in validos) {
            escribir(archivo(extra))
            assertEquals(caso, 1, PendientesStore.cargarCompletos(base)?.size)
            assertEquals(caso, 0, PendientesStore.deTextoEstricto(archivo(extra)).descartadas)
        }
        // Lo que escribe la app hoy se vuelve a leer completo e igual.
        val p = Pendiente("Viaje.json", 2, "content://o", "o.mp3", Veredicto.AMBIGUA,
            listOf(Candidate("content://c", "c.mp3", 10, 2000, "h"), Candidate("content://d", "")), "m", Nivel.FUERTE,
            TrackMeta("content://o", "o.mp3", 10, 2000, "T", "A", "h"), anteriores = listOf(Candidate("content://v", "v.mp3")),
            solicitada = "content://c", firma = "1:2", copias = 2)
        PendientesStore.guardar(base, listOf(p))
        assertEquals(PendientesStore.aTexto(listOf(p)), PendientesStore.aTexto(PendientesStore.cargarCompletos(base)!!))
    }

    @Test fun reescribir_encima_de_algo_parcial_lo_aparta_y_no_toca_la_copia() {
        val parcial = archivo(PARCIALES.getValue("candidata sin uri"))
        escribir(parcial, bak = "copia anterior")
        PendientesStore.guardar(base, PendientesStore.cargar(base))
        assertEquals("copia anterior", copia.readText())
        assertTrue(vivo.parentFile!!.listFiles()!!.any { it.name.startsWith("pendientes.json.danada-") && it.readText() == parcial })
    }

    @Test fun vaciar_la_revision_desde_algo_parcial_no_borra_la_copia_ni_el_original() {
        val parcial = archivo(PARCIALES.getValue("candidata sin uri"))
        escribir(parcial, bak = "copia anterior")
        PendientesStore.guardar(base, emptyList())
        assertEquals("copia anterior", copia.readText())
        assertEquals(emptyList<Pendiente>(), PendientesStore.cargarCompletos(base))
        val apartados = vivo.parentFile!!.listFiles()!!.filter { ".danada-" in it.name }.map { it.readText() }.toSet()
        assertEquals(setOf(parcial, "copia anterior"), apartados)
    }

    @Test fun un_fallo_de_escritura_deja_principal_y_copia_como_estaban() {
        val parcial = archivo(PARCIALES.getValue("candidata sin uri"))
        for (nueva in listOf(emptyList(), PendientesStore.deTexto(DEL_RESPALDO))) {
            escribir(parcial, bak = "copia anterior")
            File(vivo.path + ".tmp").mkdirs()                // el temporal no se puede crear: falla la escritura
            assertTrue(runCatching { PendientesStore.guardar(base, nueva) }.isFailure)
            intactos()
            assertFalse(PendientesStore.actualizar(base, PendientesStore.cargar(base).single()))
            intactos()
        }
    }

    @Test fun una_copia_sin_principal_no_se_borra_al_vaciar() {
        vivo.parentFile!!.mkdirs(); copia.writeText("copia anterior")
        PendientesStore.guardar(base, emptyList())
        assertEquals("copia anterior", copia.readText())
    }

    // ---------- Restaurar sobre pendientes parciales ----------
    private class Prefs : PrefsPort {
        override fun snapshot(): Map<String, Pref> = emptyMap()
        override fun reemplazar(valores: Map<String, Pref>, quitar: Set<String>) = true
    }
    private val AJUSTES = MiniJson.write(mapOf("app" to "Kosmofonic", "version" to 1, "prefs" to emptyMap<String, Any?>()), indent = true)
    private val DEL_RESPALDO = PendientesStore.aTexto(listOf(Pendiente("Viaje.json", 5, "content://r", "r.mp3",
        Veredicto.PERDIDA, emptyList(), "del respaldo")))
    private val PARCIAL = archivo(",\"candidatas\":[$BUENA,{\"nombre\":\"sin-uri.mp3\"}]")

    private fun zip(): File {
        val f = File.createTempFile("kos31", ".zip")
        ZipOutputStream(f.outputStream()).use { z ->
            for ((n, t) in listOf("ajustes.json" to AJUSTES, "playlists/_pendientes.json" to DEL_RESPALDO)) {
                z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry()
            }
        }
        return f
    }
    private fun motor(punto: (String) -> Unit = {}) = RestoreEngine(base, Prefs(), { Long.MAX_VALUE }, punto)
    private fun restaurar(punto: (String) -> Unit = {}): RestoreEngine.Resumen {
        val z = zip()
        val v = BackupValidator.abrir(z).use { BackupValidator.validar(it) }
        val m = motor(punto)
        return m.aplicar(m.preparar(z, v, AJUSTES), v)
    }
    private fun intactos() { assertEquals(PARCIAL, vivo.readText()); assertEquals("copia anterior", copia.readText()) }

    @Test fun restaurar_no_combina_y_deja_principal_y_copia() {
        escribir(PARCIAL, bak = "copia anterior")
        val r = restaurar()
        intactos()
        assertTrue(File(r.previo, "pendientes-del-respaldo.json").readText().contains("content://r"))
        assertTrue(r.avisos.any { "no se pudieron leer completas" in it })
    }

    private fun puntosDeUnaRestauracion(): List<String> {
        val vistos = ArrayList<String>()
        escribir(PARCIAL, bak = "copia anterior"); restaurar { vistos.add(it) }
        return vistos
    }

    @Test fun interrumpida_o_con_fallo_de_escritura_en_cualquier_punto_se_recupera_sin_tocarlos() {
        val puntos = puntosDeUnaRestauracion()
        assertTrue(puntos.size > 3)
        for (corte in puntos) for (fallo in listOf(SimulatedCrash(corte), java.io.IOException("sin espacio"))) {
            escribir(PARCIAL, bak = "copia anterior")
            runCatching { restaurar { if (it == corte) throw fallo } }
            motor().recuperar()
            assertEquals("$corte ${fallo.javaClass.simpleName}", PARCIAL, vivo.readText())
            assertEquals("$corte ${fallo.javaClass.simpleName}", "copia anterior", copia.readText())
        }
    }

    @Test fun si_no_se_puede_apartar_lo_del_respaldo_la_restauracion_falla_sin_tocarlos() {
        escribir(PARCIAL, bak = "copia anterior")
        val r = runCatching {
            restaurar { p -> if (p == "ajustes_aplicados") File(base, "restauracion").walkTopDown()
                .filter { it.isDirectory && it.name == "previo" }.forEach { d -> d.listFiles()!!.forEach { File(it, "pendientes-del-respaldo.json").mkdirs() } } }
        }
        assertTrue(r.isFailure)
        motor().recuperar()
        intactos()
    }
}
