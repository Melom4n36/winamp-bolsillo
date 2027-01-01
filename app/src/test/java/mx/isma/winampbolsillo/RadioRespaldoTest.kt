package mx.isma.winampbolsillo

import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipFile

/** Favoritas y recientes dentro de los respaldos: ida y vuelta, combinación, datos dañados y respaldos anteriores. */
class RadioRespaldoTest {
    private val raiz: File = Files.createTempDirectory("radio-respaldo").toFile()

    @Before fun antes() { ColaGuard.reiniciar() }
    @After fun despues() { ColaGuard.reiniciar(); raiz.deleteRecursively() }

    private class Prefs : PrefsPort {
        override fun snapshot() = emptyMap<String, Pref>()
        override fun reemplazar(valores: Map<String, Pref>, quitar: Set<String>) = true
    }

    private fun instalacion(n: String) = File(raiz, n).apply { mkdirs() }
    private fun e(id: String) = Emisora(id, "E $id", "https://s.invalid/$id")
    private fun poner(base: File, texto: String) = File(base, LibroRadio.RUTA).apply { parentFile!!.mkdirs(); writeText(texto) }
    private fun lista(base: File) = File(base, "playlists/Rock.json").apply {
        parentFile!!.mkdirs(); writeText(PlaylistCodec.write(PlaylistDoc("Rock", listOf("u1"), 0, 0, null, emptyMap())))
    }
    private fun favoritas(base: File) = LibroRadio.deDisco(base)!!.favoritas.map { it.id }

    private class Hecho(val zip: File, val armado: Armado)

    private fun armar(base: File): Hecho {
        val trabajo = File(raiz, "trabajo-${System.nanoTime()}").apply { mkdirs() }
        val foto = File(trabajo, "foto")
        val previas = ArmadoRespaldo.instantanea(base, foto)
        val carpetas = BackupLimits.DIRS.map { it to File(if (it == "playlists") foto else base, it) }
        val zip = File(trabajo, "respaldo.zip")
        val ajustes = SettingsCodec.file(mapOf("quality" to Pref.S("AHORRO"), "modo" to Pref.S("DECK")), 2).toByteArray()
        return Hecho(zip, ArmadoRespaldo.armar(zip, ajustes, carpetas, previas, "prueba", trabajo, LimitesRespaldo()))
    }

    private fun restaurar(base: File, zip: File, punto: (String) -> Unit = {}): RestoreEngine.Resumen {
        val v = ArmadoRespaldo.comprobar(zip)
        val eng = RestoreEngine(base, Prefs(), espacioLibre = { Long.MAX_VALUE }, punto = punto)
        val id = eng.preparar(zip, v, v.ajustesTexto)
        return eng.aplicar(id, v)
    }

    private fun nombres(zip: File) = ZipFile(zip).use { z -> z.entries().toList().map { it.name }.toSet() }

    @Test fun las_emisoras_viajan_en_el_respaldo_sin_copias_ni_temporales() {
        val a = instalacion("a")
        poner(a, LibroRadio(listOf(e("f")), listOf(e("r"))).aTexto())
        File(a, LibroRadio.RUTA + ".bak").writeText("viejo")
        val h = armar(a)
        assertTrue(LibroRadio.RUTA in nombres(h.zip))
        assertFalse(nombres(h.zip).any { it.endsWith(".bak") })
        val b = instalacion("b"); restaurar(b, h.zip)
        assertEquals(listOf("f"), favoritas(b))
        assertEquals(listOf("r"), LibroRadio.deDisco(b)!!.recientes.map { it.id })
    }

    @Test fun restaurar_combina_y_no_quita_las_favoritas_del_telefono() {
        val a = instalacion("a"); poner(a, LibroRadio(listOf(e("comun"), e("del_respaldo"))).aTexto())
        val h = armar(a)
        val b = instalacion("b"); poner(b, LibroRadio(listOf(e("local"), e("comun"))).aTexto())
        restaurar(b, h.zip)
        assertEquals(listOf("local", "comun", "del_respaldo"), favoritas(b))
        restaurar(b, h.zip)
        assertEquals("repetirlo no duplica", listOf("local", "comun", "del_respaldo"), favoritas(b))
    }

    @Test fun un_respaldo_anterior_sin_radio_deja_las_emisoras_como_estaban() {
        val a = instalacion("a"); lista(a)
        val h = armar(a)
        assertFalse(nombres(h.zip).any { it.startsWith("radio/") })
        val b = instalacion("b"); val antes = LibroRadio(listOf(e("local"))).aTexto(); poner(b, antes)
        restaurar(b, h.zip)
        assertEquals(antes, File(b, LibroRadio.RUTA).readText())
    }

    @Test fun si_las_del_telefono_estan_danadas_no_se_tocan_y_se_avisa() {
        val a = instalacion("a"); poner(a, LibroRadio(listOf(e("f"))).aTexto()); lista(a)
        val h = armar(a)
        val b = instalacion("b"); poner(b, "{roto")
        val r = restaurar(b, h.zip)
        assertEquals("{roto", File(b, LibroRadio.RUTA).readText())
        assertTrue(r.avisos.toString(), r.avisos.any { "emisoras" in it.lowercase() })
        assertTrue(File(b, "playlists/Rock.json").isFile)
    }

    @Test fun emisoras_danadas_no_entran_en_el_respaldo_y_se_dice() {
        val a = instalacion("a"); poner(a, "{roto"); lista(a)
        val h = armar(a)
        assertFalse(nombres(h.zip).any { it.startsWith("radio/") })
        assertTrue(h.armado.omisiones.any { it.nombre == LibroRadio.RUTA })
    }

    @Test fun si_la_restauracion_falla_las_emisoras_vuelven_a_estar_como_antes() {
        val a = instalacion("a"); poner(a, LibroRadio(listOf(e("del_respaldo"))).aTexto()); lista(a)
        val h = armar(a)
        var fallos = 0
        var puntos = 0
        restaurar(instalacion("sonda"), h.zip) { puntos++ }
        for (n in 1..puntos) {
            ColaGuard.reiniciar()
            val b = instalacion("falla$n")
            val antes = LibroRadio(listOf(e("local"))).aTexto(); poner(b, antes)
            var i = 0
            val r = runCatching { restaurar(b, h.zip) { if (++i == n) throw java.io.IOException("corte") } }
            if (r.isFailure) {
                fallos++
                RestoreEngine(b, Prefs(), espacioLibre = { Long.MAX_VALUE }).recuperar()
                // Tras deshacer (o completar) quedan las de antes, o la combinación completa; nunca un archivo a medias.
                assertTrue("punto $n", favoritas(b) == listOf("local") || favoritas(b) == listOf("local", "del_respaldo"))
            }
        }
        assertTrue(fallos > 0)
    }

    @Test fun un_respaldo_con_emisoras_mal_formadas_no_pisa_nada() {
        assertNotNull(ContenidoRadio.motivoInvalido(LibroRadio.RUTA, "{roto".toByteArray()))
        assertNotNull(ContenidoRadio.motivoInvalido("radio/otro.json", LibroRadio().aTexto().toByteArray()))
        assertNotNull(ContenidoRadio.motivoInvalido(LibroRadio.RUTA, null))
        assertNull(ContenidoRadio.motivoInvalido(LibroRadio.RUTA, LibroRadio(listOf(e("a"))).aTexto().toByteArray()))
    }

    @Test fun el_modo_deck_es_un_ajuste_con_tipo_comprobado() {
        val ok = SettingsCodec.parse(SettingsCodec.file(mapOf("modo" to Pref.S("DECK"), "deckEscena" to Pref.S("VISUAL")), 2))
        assertEquals(Pref.S("DECK"), ok.valores["modo"])
        val mal = SettingsCodec.parse(SettingsCodec.file(mapOf("modo" to Pref.B(true)), 2))
        assertNull(mal.valores["modo"]); assertTrue(mal.rechazadas.isNotEmpty())
    }
    @Test fun las_favoritas_locales_parciales_no_se_sobrescriben_al_restaurar() {
        val a = instalacion("origen-parcial"); poner(a, LibroRadio(listOf(e("respaldo"))).aTexto())
        val h = armar(a)
        val b = instalacion("destino-parcial")
        val parcial = """{"version":1,"favoritas":[{"id":"bien","nombre":"Bien","url":"https://s.invalid/bien"},{"id":"mala"}],"recientes":[]}"""
        val f = poner(b, parcial)
        val copia = File(f.path + ".bak").apply { writeText(LibroRadio(listOf(e("copia"))).aTexto()) }
        val antes = copia.readText()
        val resultado = restaurar(b, h.zip)
        assertEquals(parcial, f.readText())
        assertEquals(antes, copia.readText())
        assertTrue(resultado.avisos.any { "emisoras" in it.lowercase() })
    }

}
