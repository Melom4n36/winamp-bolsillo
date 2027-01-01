package mx.isma.winampbolsillo

import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Bloque 2 (KOS-04 y KOS-13): armado, comprobación, entrega y restauración de respaldos. JVM sobre archivos reales. */
class RespaldoTest {
    private val raiz: File = Files.createTempDirectory("respaldo").toFile()

    @Before fun antes() { ColaGuard.reiniciar() }
    @After fun despues() { ColaGuard.reiniciar(); raiz.deleteRecursively() }

    private class Prefs : PrefsPort {
        override fun snapshot() = emptyMap<String, Pref>()
        override fun reemplazar(valores: Map<String, Pref>, quitar: Set<String>) = true
    }

    private fun instalacion(n: String) = File(raiz, n).apply { mkdirs() }
    private fun poner(base: File, ruta: String, bytes: ByteArray) = File(base, ruta).apply { parentFile!!.mkdirs(); writeBytes(bytes) }
    private fun lista(base: File, archivo: String, vararg u: String) =
        poner(base, "playlists/$archivo", PlaylistCodec.write(PlaylistDoc(archivo.removeSuffix(".json"), u.toList(), 0, 0, null, emptyMap())).toByteArray())
    private fun uris(base: File, archivo: String) = PlaylistCodec.parse(File(base, "playlists/$archivo").readText()).uris
    private val ajustes get() = SettingsCodec.file(mapOf("quality" to Pref.S("AHORRO")), 2).toByteArray()
    private fun cand(u: String) = Candidate(u, "c.mp3", 5)
    private fun pendiente(lista: String, uris: List<String>, i: Int, vararg c: String, anteriores: List<String> = emptyList(), solicitada: String? = null) =
        Pendiente(lista, i, uris[i], "c.mp3", if (c.isEmpty()) Veredicto.PERDIDA else if (c.size > 1) Veredicto.AMBIGUA else Veredicto.CONFIRMAR, c.map { cand(it) }, "prueba",
            referencia = TrackMeta(uris[i], "c.mp3", 5, 1000, "Canción", "Artista"), anteriores = anteriores.map { cand(it) },
            solicitada = solicitada, firma = ColaFirma.de(uris), copias = uris.count { it == uris[i] })

    private class Hecho(val zip: File, val armado: Armado)

    private fun armar(base: File, limites: LimitesRespaldo = LimitesRespaldo()): Hecho {
        val trabajo = File(raiz, "trabajo-${System.nanoTime()}").apply { mkdirs() }
        val foto = File(trabajo, "foto")
        val previas = ArmadoRespaldo.instantanea(base, foto)
        val carpetas = BackupLimits.DIRS.map { it to File(if (it == "playlists") foto else base, it) }
        val zip = File(trabajo, "respaldo.zip")
        return Hecho(zip, ArmadoRespaldo.armar(zip, ajustes, carpetas, previas, "prueba", trabajo, limites))
    }

    private fun entradas(zip: File) = ZipFile(zip).use { z -> z.entries().toList().map { it.name }.toSet() }

    private fun restaurar(base: File, zip: File, punto: (String) -> Unit = {}): RestoreEngine.Resumen {
        val v = ArmadoRespaldo.comprobar(zip)
        val eng = RestoreEngine(base, Prefs(), espacioLibre = { Long.MAX_VALUE }, punto = punto)
        val id = eng.preparar(zip, v, v.ajustesTexto)
        return eng.aplicar(id, v)
    }

    // ---------- KOS-04 ----------
    @Test fun lo_exportado_pasa_su_propio_validador_y_se_puede_restaurar() {
        val a = instalacion("a")
        lista(a, "Rock.json", "u1", "u2", "u1"); lista(a, PlaylistRepo.CURRENT, "q1")
        poner(a, "playlists/_posicion.json", """{"index":0,"position":7,"huella":"x"}""".toByteArray())
        poner(a, "skins/mi.wsz", ByteArray(2000) { it.toByte() }); poner(a, "miwinamp/p.milk", "x".toByteArray())
        poner(a, "textures/t.jpg", ByteArray(10) { 1 })
        val h = armar(a)
        assertEquals(emptyList<Omision>(), h.armado.omisiones)
        val v = ArmadoRespaldo.comprobar(h.zip)
        assertTrue(v.verificado)
        assertEquals(setOf("playlists/Rock.json", "playlists/${PlaylistRepo.CURRENT}", "playlists/_posicion.json", "skins/mi.wsz", "miwinamp/p.milk", "textures/t.jpg"), v.entradas.keys)
        val b = instalacion("b"); restaurar(b, h.zip)
        assertEquals(listOf("u1", "u2", "u1"), uris(b, "Rock.json"))
        assertTrue(File(b, "textures/t.jpg").isFile)
    }

    @Test fun un_archivo_muy_comprimible_no_hace_que_el_respaldo_se_rechace_a_si_mismo() {
        val a = instalacion("a"); poner(a, "textures/negro.bmp", ByteArray(4 * 1024 * 1024))
        val h = armar(a)
        assertTrue("textures/negro.bmp" in ArmadoRespaldo.comprobar(h.zip).entradas)
    }

    @Test fun los_topes_dejan_fuera_lo_que_no_cabe_y_lo_dicen() {
        val a = instalacion("a")
        lista(a, "L.json", "u1")
        poner(a, "skins/grande.wsz", ByteArray(5000) { (it * 31).toByte() }); poner(a, "skins/chica.wsz", ByteArray(100) { 2 })
        val porEntrada = armar(a, LimitesRespaldo(entrada = 1000))
        assertEquals(listOf("skins/grande.wsz"), porEntrada.armado.omisiones.map { it.nombre })
        assertTrue("playlists/L.json" in entradas(porEntrada.zip) && "skins/chica.wsz" in entradas(porEntrada.zip))
        val porCantidad = armar(a, LimitesRespaldo(entradas = 4))          // ajustes, manifiesto, lista y un archivo más
        assertEquals(1, porCantidad.armado.omisiones.size)
        assertTrue("playlists/L.json" in entradas(porCantidad.zip))        // las listas van primero
        val porTotal = armar(a, LimitesRespaldo(total = 3000))
        assertTrue(porTotal.armado.omisiones.any { it.nombre == "skins/grande.wsz" && "tamaño máximo" in it.motivo })
        ArmadoRespaldo.comprobar(porTotal.zip)
    }

    @Test fun ajustes_demasiado_grandes_no_producen_un_respaldo_invalido() {
        val t = instalacion("t")
        assertThrows(BackupException::class.java) {
            ArmadoRespaldo.armar(File(t, "r.zip"), ByteArray(100), emptyList(), emptyList(), "p", t, LimitesRespaldo(json = 10))
        }
    }

    /** La decisión, sin disco: Windows no puede crear estos tres archivos a la vez. */
    @Test fun nombres_en_conflicto_se_deciden_sin_depender_del_disco() {
        val n = NombresRespaldo()
        assertNull(n.motivoParaOmitir("skins/Uno.wsz"))
        assertTrue("mayúsculas" in n.motivoParaOmitir("skins/uno.wsz")!!)
        assertTrue("no admitido" in n.motivoParaOmitir("skins/a:b.wsz")!!)
        assertNull(n.motivoParaOmitir("textures/uno.wsz"))
    }

    /**
     * Con archivos reales: las dos homónimas viven en carpetas de disco distintas y van a «skins/». El «:» que Windows
     * no admite en un archivo se pone en la etiqueta de la carpeta del zip, que llega igual a la ruta.
     */
    @Test fun nombres_en_conflicto_se_informan_y_no_rompen_el_respaldo() {
        val a = instalacion("a"); val b = instalacion("b")
        poner(a, "skins/Uno.wsz", "a".toByteArray()); poner(a, "otra/c.wsz", "c".toByteArray()); poner(b, "skins/uno.wsz", "b".toByteArray())
        val zip = File(a, "r.zip")
        val armado = ArmadoRespaldo.armar(zip, ajustes, listOf("skins" to File(a, "skins"), "skins" to File(b, "skins"), "a:b" to File(a, "otra")), emptyList(), "prueba", a)
        assertEquals(setOf("a:b/c.wsz", "skins/uno.wsz"), armado.omisiones.map { it.nombre }.toSet())
        assertEquals(setOf("skins/Uno.wsz"), ArmadoRespaldo.comprobar(zip).entradas.keys)
        assertEquals("a", ZipFile(zip).use { z -> z.getInputStream(z.getEntry("skins/Uno.wsz")).readBytes().decodeToString() })
        assertEquals("b", File(b, "skins/uno.wsz").readText())
    }

    @Test fun una_lista_danada_usa_su_copia_anterior_o_se_informa() {
        val a = instalacion("a")
        poner(a, "playlists/Con.json", "{roto".toByteArray())
        poner(a, "playlists/Con.json.bak", PlaylistCodec.write(PlaylistDoc("Con", listOf("viejo"), 0, 0, null, emptyMap())).toByteArray())
        poner(a, "playlists/Sin.json", "{roto".toByteArray())
        poner(a, "playlists/Apartada.json.danada-5", "x".toByteArray())
        val h = armar(a)
        assertEquals(setOf("Con.json", "Sin.json", "Apartada.json.danada-5"), h.armado.omisiones.map { it.nombre }.toSet())
        assertEquals(setOf("playlists/Con.json"), ArmadoRespaldo.comprobar(h.zip).entradas.keys)
        assertEquals("{roto", File(a, "playlists/Con.json").readText())     // el original no se toca
    }

    @Test fun un_destino_inaccesible_o_una_escritura_fallida_nunca_es_exito() {
        val a = instalacion("a"); lista(a, "L.json", "u1")
        val zip = armar(a).zip
        fun codigo(b: () -> Unit) = assertThrows(BackupException::class.java) { b() }.codigo
        assertEquals("destino", codigo { ArmadoRespaldo.entregar(zip, { null }, { null }) })
        assertEquals("destino", codigo { ArmadoRespaldo.entregar(zip, { throw SecurityException("sin permiso") }, { null }) })
        val lleno = object : OutputStream() { override fun write(b: Int) { throw IOException("sin espacio") } }
        assertEquals("destino", codigo { ArmadoRespaldo.entregar(zip, { lleno }, { null }) })
        val destino = ByteArrayOutputStream()
        assertEquals("destino", codigo { ArmadoRespaldo.entregar(zip, { destino }, { ByteArrayInputStream(destino.toByteArray().copyOf(10)) }) })
    }

    @Test fun solo_se_da_por_comprobado_lo_que_se_pudo_releer() {
        val a = instalacion("a"); lista(a, "L.json", "u1")
        val zip = armar(a).zip
        val destino = ByteArrayOutputStream()
        assertEquals(Entrega.CONFIRMADA, ArmadoRespaldo.entregar(zip, { destino }, { ByteArrayInputStream(destino.toByteArray()) }))
        assertArrayEquals(zip.readBytes(), destino.toByteArray())
        assertEquals(Entrega.SIN_COMPROBAR, ArmadoRespaldo.entregar(zip, { ByteArrayOutputStream() }, { null }))
        assertEquals(Entrega.SIN_COMPROBAR, ArmadoRespaldo.entregar(zip, { ByteArrayOutputStream() }, { throw IOException("no se puede releer") }))
    }

    @Test fun la_lectura_del_zip_entrante_esta_acotada() {
        val fuente = object : java.io.InputStream() {
            var leidos = 0L
            override fun read(): Int = 0
            override fun read(b: ByteArray, off: Int, len: Int): Int { leidos += len; return len }   // no termina nunca
        }
        val e = assertThrows(BackupException::class.java) { copiarAcotado(fuente, ByteArrayOutputStream(), 300_000) }
        assertEquals("limite", e.codigo)
        assertTrue(fuente.leidos < 500_000)
    }

    // ---------- KOS-13 ----------
    @Test fun los_pendientes_viajan_con_duplicados_decisiones_aplazadas_e_historia_pero_sin_vigencia() {
        val a = instalacion("a"); val u = listOf("p", "b", "p")
        lista(a, "L.json", *u.toTypedArray())
        PendientesStore.guardar(a, listOf(
            pendiente("L.json", u, 0, "c1", anteriores = listOf("v0"), solicitada = "c1"),
            pendiente("L.json", u, 2),                                        // repetida y sin candidatas (aplazada)
        ))
        poner(a, "restauracion/diario.json", "{}".toByteArray()); poner(a, "restauracion/previo/1/x", "x".toByteArray())
        val h = armar(a)
        assertFalse(entradas(h.zip).any { it.startsWith("restauracion") })
        val b = instalacion("b"); restaurar(b, h.zip)
        val r = PendientesStore.cargar(b).sortedBy { it.indice }
        assertEquals(listOf(0, 2), r.map { it.indice })
        assertTrue(r.all { it.candidatas.isEmpty() && it.solicitada == null && it.veredicto == Veredicto.PERDIDA })
        assertEquals(listOf("c1", "v0"), r[0].anteriores.map { it.uri })
        assertEquals("Canción", r[0].referencia!!.titulo)
        assertEquals(2, r[0].copias)
        assertFalse(File(b, PendientesRespaldo.RUTA).exists())                // no queda como si fuera una lista
        assertEquals(u, uris(b, "L.json"))
    }

    @Test fun al_mezclar_manda_lo_del_telefono_y_solo_cae_lo_que_ya_no_describe_la_lista_sustituida() {
        val a = instalacion("a"); val u = listOf("p", "q")
        lista(a, "L.json", *u.toTypedArray())
        PendientesStore.guardar(a, listOf(pendiente("L.json", u, 0, "del-respaldo"), pendiente("L.json", u, 1, "otra")))
        val zip = armar(a).zip
        val b = instalacion("b")
        lista(b, "L.json", "p", "z"); lista(b, "Mia.json", "m")
        PendientesStore.guardar(b, listOf(
            pendiente("L.json", listOf("p", "z"), 0, "del-telefono"), pendiente("L.json", listOf("p", "z"), 1, "de-z"),
            pendiente("Mia.json", listOf("m"), 0, "de-m")))
        restaurar(b, zip)
        val r = PendientesStore.cargar(b).associateBy { it.lista to it.indice }
        assertEquals(setOf("L.json" to 0, "L.json" to 1, "Mia.json" to 0), r.keys)
        assertEquals(listOf("del-telefono"), r.getValue("L.json" to 0).candidatas.map { it.uri })
        assertEquals("q", r.getValue("L.json" to 1).uriOriginal)             // el de «z» ya no describía nada
        assertEquals(listOf("de-m"), r.getValue("Mia.json" to 0).candidatas.map { it.uri })
    }

    @Test fun un_pendiente_sigue_a_su_lista_si_solo_hay_una_con_ese_contenido() {
        val u = listOf("p", "q")
        val p = pendiente("Viejo.json", u, 0, "c")
        val una = PendientesRespaldo.combinar(emptyList(), listOf(p), setOf("Nuevo.json"), mapOf("Nuevo.json" to u))
        assertEquals("Nuevo.json", una.single().lista)
        val dos = PendientesRespaldo.combinar(emptyList(), listOf(p), emptySet(), mapOf("A.json" to u, "B.json" to u))
        assertEquals("Viejo.json", dos.single().lista)                         // ambiguo: no se adivina
    }

    @Test fun un_fallo_despues_de_combinar_devuelve_los_pendientes_anteriores() {
        val a = instalacion("a"); lista(a, "L.json", "p")
        PendientesStore.guardar(a, listOf(pendiente("L.json", listOf("p"), 0, "c")))
        val zip = armar(a).zip
        val b = instalacion("b"); lista(b, "M.json", "m")
        PendientesStore.guardar(b, listOf(pendiente("M.json", listOf("m"), 0, "de-m")))
        val antes = PendientesStore.archivo(b).readText()
        assertThrows(BackupException::class.java) { restaurar(b, zip) { if (it == "pendientes_aplicados") throw IOException("corte") } }
        assertEquals(antes, PendientesStore.archivo(b).readText())
        assertFalse(File(b, "playlists/L.json").exists())
        val c = instalacion("c")
        assertThrows(BackupException::class.java) { restaurar(c, zip) { if (it == "pendientes_aplicados") throw IOException("corte") } }
        assertEquals(emptyList<Pendiente>(), PendientesStore.cargar(c))
    }

    @Test fun un_respaldo_anterior_sin_pendientes_sigue_restaurando_y_conserva_los_vivos() {
        val zip = File(raiz, "v1.zip")
        ZipOutputStream(zip.outputStream()).use { z ->
            for ((n, t) in listOf("ajustes.json" to String(ajustes), "playlists/Vieja.json" to """{"uris":["v"]}""")) {
                z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry()
            }
        }
        val b = instalacion("b"); lista(b, "M.json", "m")
        PendientesStore.guardar(b, listOf(pendiente("M.json", listOf("m"), 0, "de-m")))
        restaurar(b, zip)
        assertEquals(listOf("v"), uris(b, "Vieja.json"))
        assertEquals(listOf("de-m"), PendientesStore.cargar(b).single().candidatas.map { it.uri })
    }

    @Test fun pendientes_ilegibles_se_anuncian_como_omision() {
        val a = instalacion("a"); lista(a, "L.json", "p")
        poner(a, "restauracion/pendientes.json", "{roto".toByteArray())
        val h = armar(a)
        assertEquals(listOf("revisiones pendientes"), h.armado.omisiones.map { it.nombre })
        assertFalse(PendientesRespaldo.RUTA in entradas(h.zip))
    }
}
