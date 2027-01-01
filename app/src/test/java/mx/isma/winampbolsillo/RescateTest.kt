package mx.isma.winampbolsillo

import org.junit.After
import org.junit.Assert.*
import org.junit.Before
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
    @Before @After fun compuerta() = ColaGuard.reiniciar()

    private class Ajustes : PrefsPort {
        override fun snapshot(): Map<String, Pref> = emptyMap()
        override fun reemplazar(nuevos: Map<String, Pref>, quitar: Set<String>) = true
    }
    /** El motor real y el mismo aviso a la compuerta que hace Backup.recuperar. */
    private fun recuperar() = RestoreEngine(base, Ajustes(), { Long.MAX_VALUE }).recuperar().also { ColaGuard.trasRecuperar(it.fallida) }

    private val originales = mapOf(
        "restauracion/diario.json" to "{roto",
        "restauracion/previo/1/playlists/A.json" to "anterior",
        "restauracion/staging/1/playlists/B.json" to "nuevo",
        "restauracion/merge/1/C.json" to "mezcla",
    )
    private fun ponerRestos() { originales.forEach { (r, t) -> poner(r, t) }; ColaGuard.bloquear() }

    /** Cada archivo sigue entero en su sitio o en una carpeta de archivo ya completa. */
    private fun nadaPerdido() {
        val completas = File(base, "restauracion").listFiles()!!.filter { it.name.startsWith("archivado-") && !it.name.endsWith(".parcial") }
        for ((ruta, texto) in originales) {
            val rel = ruta.removePrefix("restauracion/")
            val copias = (listOf(File(base, ruta)) + completas.map { File(it, rel) }).filter { it.isFile }
            assertTrue("perdido: $ruta", copias.any { it.readText() == texto })
        }
    }

    private fun repetirHastaTerminar() {
        var r = Rescate.archivarYConfirmar(base, ::recuperar, ahora = 7)
        // Si el motor del arranque ya retiró el registro, no queda nada que rescatar.
        if (Rescate.diarioIlegible(base)) r = Rescate.archivarYConfirmar(base, ::recuperar, ahora = 7)
        assertFalse(r.mensaje, File(base, "restauracion/diario.json").exists())
        nadaPerdido()
    }

    private val fases = listOf("creada", "copiado:diario.json", "copiado:previo", "copiado:staging", "copiado:merge",
        "verificada", "publicada", "retirado:previo", "retirado:staging", "retirado:merge", "por_confirmar")

    @Test fun un_cierre_en_cualquier_fase_no_pierde_nada_y_se_puede_repetir() {
        for (fase in fases) {
            File(base, "restauracion").deleteRecursively(); ColaGuard.reiniciar(); ponerRestos()
            assertThrows(fase, SimulatedCrash::class.java) {
                Rescate.archivarYConfirmar(base, ::recuperar, ahora = 7, punto = { if (it == fase) throw SimulatedCrash(it) })
            }
            assertTrue(fase, ColaGuard.congelada())
            assertTrue(fase, File(base, "restauracion/diario.json").isFile)
            nadaPerdido()
            ColaGuard.reiniciar()              // el proceso murió: al abrir, la app comprueba otra vez
            recuperar()
            nadaPerdido()
            if (File(base, "restauracion/diario.json").exists()) repetirHastaTerminar()
        }
    }

    @Test fun un_error_en_cualquier_fase_antes_de_publicar_conserva_todos_los_originales() {
        for (fase in fases.takeWhile { it != "publicada" }) {
            File(base, "restauracion").deleteRecursively(); ponerRestos()
            val r = Rescate.archivarYConfirmar(base, ::recuperar, ahora = 7, punto = { if (it == fase) throw java.io.IOException(it) })
            assertFalse(r.terminado)
            originales.forEach { (ruta, texto) -> assertEquals(fase, texto, leer(ruta)) }
            assertTrue(ColaGuard.congelada() && !ColaGuard.recargaPendiente())
            repetirHastaTerminar()
        }
    }

    @Test fun una_copia_incompleta_no_retira_los_originales() {
        ponerRestos()
        val r = Rescate.archivarYConfirmar(base, ::recuperar, ahora = 7, copiar = { o, d -> d.writeText(o.readText().dropLast(1)) })
        assertFalse(r.terminado)
        originales.forEach { (ruta, texto) -> assertEquals(texto, leer(ruta)) }
        assertTrue(ColaGuard.congelada())
        repetirHastaTerminar()
    }

    @Test fun un_borrado_que_falla_en_cada_carpeta_deja_la_proteccion_y_se_reintenta() {
        for (carpeta in listOf("previo", "staging", "merge")) {
            File(base, "restauracion").deleteRecursively(); ponerRestos()
            var llamada = false
            val r = Rescate.archivarYConfirmar(base, { llamada = true; recuperar() }, ahora = 7,
                borrar = { it.name != carpeta && it.deleteRecursively() })
            assertFalse(r.terminado); assertFalse(llamada)
            assertTrue(File(base, "restauracion/diario.json").isFile)
            assertTrue(ColaGuard.congelada())
            nadaPerdido()
            repetirHastaTerminar()
        }
    }

    @Test fun una_comprobacion_fallida_no_se_anuncia_como_terminada_y_se_puede_repetir() {
        ponerRestos()
        val fallida: () -> RestoreEngine.Recuperacion = { RestoreEngine.Recuperacion(true, false, "sin confirmar", fallida = true) }
        val lanza: () -> RestoreEngine.Recuperacion = { throw java.io.IOException("sin acceso") }
        for (mala in listOf(fallida, lanza)) {
            val r = Rescate.archivarYConfirmar(base, mala, ahora = 7)
            assertFalse(r.terminado)
            assertTrue(ColaGuard.congelada() && !ColaGuard.recargaPendiente())
            assertTrue(Rescate.diarioIlegible(base))
            nadaPerdido()
        }
        assertTrue(Rescate.archivarYConfirmar(base, ::recuperar, ahora = 7).terminado)
        assertTrue(ColaGuard.recargaPendiente())
        nadaPerdido()
    }

    @Test fun si_el_registro_sigue_ahi_no_se_da_por_terminado() {
        ponerRestos()
        val r = Rescate.archivarYConfirmar(base, { RestoreEngine.Recuperacion(false, false, "nada") })
        assertFalse(r.terminado); assertTrue(ColaGuard.congelada())
    }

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

    @Test fun un_registro_ilegible_se_archiva_sin_borrar_nada_y_deja_cargar_la_cola() {
        ponerRestos()
        assertTrue(Rescate.archivarYConfirmar(base, ::recuperar, ahora = 7).terminado)
        assertEquals("{roto", leer("restauracion/archivado-7/diario.json"))
        assertEquals("anterior", leer("restauracion/archivado-7/previo/1/playlists/A.json"))
        assertFalse(Rescate.diarioIlegible(base)); assertTrue(ColaGuard.recargaPendiente())
        nadaPerdido()
    }

    @Test fun un_registro_legible_no_se_archiva() {
        poner("restauracion/diario.json", """{"estado":"aplicando","id":"1"}""")
        assertFalse(Rescate.archivarYConfirmar(base, ::recuperar).terminado)
        assertTrue(File(base, "restauracion/diario.json").isFile)
        assertFalse(ColaGuard.congelada())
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
