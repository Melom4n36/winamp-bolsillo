package mx.isma.winampbolsillo

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** KOS-27, 28 y 29: un respaldo con sumas correctas no basta para pisar lo que hay, y lo ilegible no es «vacío». */
class RespaldoSemanticoTest {
    private val base = File.createTempFile("kos27", "").let { it.delete(); it.mkdirs(); it }

    private class Prefs : PrefsPort {
        override fun snapshot(): Map<String, Pref> = emptyMap()
        override fun reemplazar(valores: Map<String, Pref>, quitar: Set<String>) = true
    }

    private val AJUSTES = MiniJson.write(mapOf("app" to "Kosmofonic", "version" to 1, "prefs" to emptyMap<String, Any?>()), indent = true)
    private fun lista(vararg u: String) = "{\"uris\":[${u.joinToString(",") { "\"$it\"" }}],\"index\":0,\"position\":0}"
    private fun pendientes(vararg u: String) = PendientesStore.aTexto(u.mapIndexed { i, x ->
        Pendiente("Viaje.json", i, x, "c$i.mp3", Veredicto.PERDIDA, emptyList(), "sin buscar") })

    /** Respaldo antiguo (sin manifiesto): las sumas del ZIP son correctas diga lo que diga el contenido. */
    private fun zip(vararg entradas: Pair<String, String>): File {
        val f = File.createTempFile("kos27", ".zip")
        ZipOutputStream(f.outputStream()).use { z ->
            for ((n, t) in listOf("ajustes.json" to AJUSTES) + entradas) { z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() }
        }
        return f
    }

    private fun validar(z: File) = BackupValidator.abrir(z).use { BackupValidator.validar(it) }
    private fun motor(punto: (String) -> Unit = {}) = RestoreEngine(base, Prefs(), { Long.MAX_VALUE }, punto)
    private fun restaurar(z: File, punto: (String) -> Unit = {}): RestoreEngine.Resumen {
        val v = validar(z); val m = motor(punto)
        return m.aplicar(m.preparar(z, v, AJUSTES), v)
    }
    private fun vivo(ruta: String, texto: String) = File(base, ruta).apply { parentFile!!.mkdirs(); writeText(texto) }
    private fun texto(ruta: String) = File(base, ruta).takeIf { it.exists() }?.readText()

    @Test fun una_lista_malformada_no_pisa_la_sana_y_las_demas_entran() {
        vivo("playlists/Viaje.json", lista("content://sana"))
        val z = zip("playlists/Viaje.json" to "{\"nombre\":\"sin canciones\"}", "playlists/Otra.json" to lista("content://b"))
        assertEquals(setOf("playlists/Viaje.json"), validar(z).invalidas.keys)
        val r = restaurar(z)
        assertEquals(lista("content://sana"), texto("playlists/Viaje.json"))
        assertEquals(lista("content://b"), texto("playlists/Otra.json"))
        assertEquals(1, r.archivos)
        val inf = InformeRestauracion.de(validar(z), r.archivos, r.ajustes)
        assertEquals(1, inf.cuantos(TipoOmision.LISTA_DANADA))
    }

    @Test fun cola_danada_arrastra_su_posicion_y_posicion_danada_no_entra() {
        vivo("playlists/_en_curso.json", lista("content://x")); vivo("playlists/_posicion.json", "{\"index\":0,\"position\":7}")
        val z = zip("playlists/_en_curso.json" to "[1,2]", "playlists/_posicion.json" to "{\"index\":3,\"position\":9}")
        restaurar(z)
        assertEquals(lista("content://x"), texto("playlists/_en_curso.json"))
        assertEquals("{\"index\":0,\"position\":7}", texto("playlists/_posicion.json"))
        assertEquals(setOf("playlists/_posicion.json"), validar(zip("playlists/_posicion.json" to "{}")).invalidas.keys)
    }

    @Test fun respaldo_antiguo_valido_entra_entero() {
        val z = zip("playlists/A.json" to lista("content://a"), "playlists/_en_curso.json" to lista("content://q"),
            "playlists/_posicion.json" to "{\"sig\":\"1:2\",\"index\":0,\"position\":5}")
        assertTrue(validar(z).invalidas.isEmpty())
        assertEquals(3, restaurar(z).archivos)
    }

    @Test fun pendientes_locales_ilegibles_no_se_combinan_ni_se_pierden() {
        vivo("restauracion/pendientes.json", "{roto")
        val r = restaurar(zip("playlists/_pendientes.json" to pendientes("content://p")))
        val dir = File(base, "restauracion")
        assertTrue(dir.listFiles()!!.any { it.name.startsWith("pendientes.json") && it.readText() == "{roto" })
        assertTrue(File(r.previo, "pendientes-del-respaldo.json").readText().contains("content://p"))
        assertTrue(r.avisos.any { "no se pudieron leer" in it })
    }

    @Test fun una_entrada_invalida_importada_se_cuenta_y_el_original_se_guarda() {
        val z = zip("playlists/Viaje.json" to lista("content://p"),
            "playlists/_pendientes.json" to pendientes("content://p").substringBeforeLast(']') + ",{\"lista\":\"../x\",\"indice\":-1}]}")
        val r = restaurar(z)
        assertEquals(1, PendientesStore.cargarCompletos(base)!!.size)
        assertTrue(r.avisos.any { "no son válidas" in it })
        assertTrue(File(r.previo, "pendientes-del-respaldo.json").readText().contains("../x"))
    }

    @Test fun guardar_sobre_un_archivo_ilegible_lo_aparta_antes_y_no_pisa_la_copia() {
        vivo("restauracion/pendientes.json", "{roto"); vivo("restauracion/pendientes.json.bak", pendientes("content://copia"))
        PendientesStore.guardar(base, PendientesStore.deTexto(pendientes("content://nuevo")))
        val dir = File(base, "restauracion")
        assertTrue(dir.listFiles()!!.any { ".danada-" in it.name && it.readText() == "{roto" })
        assertTrue(texto("restauracion/pendientes.json.bak")!!.contains("content://copia"))
        assertTrue(texto("restauracion/pendientes.json")!!.contains("content://nuevo"))
    }

    private fun conPrincipalYCopia(punto: String, fallo: () -> Throwable) {
        val antes = pendientes("content://viejo"); val anterior = pendientes("content://mas-viejo")
        vivo("restauracion/pendientes.json", antes); vivo("restauracion/pendientes.json.bak", anterior)
        val z = zip("playlists/Viaje.json" to lista("content://p"), "playlists/_pendientes.json" to pendientes("content://p"))
        var tirado = false
        try { restaurar(z) { if (it == punto) { tirado = true; throw fallo() } } } catch (_: Throwable) { }
        assertTrue("el punto existe", tirado)
        motor().recuperar()
        assertEquals(antes, texto("restauracion/pendientes.json"))
        assertEquals(anterior, texto("restauracion/pendientes.json.bak"))
    }

    @Test fun un_fallo_de_escritura_devuelve_principal_y_copia() = conPrincipalYCopia("pendientes_aplicados") { java.io.IOException("disco lleno") }
    @Test fun un_cierre_tras_escribir_pendientes_devuelve_principal_y_copia() = conPrincipalYCopia("pendientes_aplicados") { SimulatedCrash("cierre simulado") }
    @Test fun un_cierre_antes_de_escribirlos_no_los_toca() = conPrincipalYCopia("pendientes_copiados") { SimulatedCrash("cierre simulado") }

    @Test fun lo_que_no_se_podria_restaurar_no_entra_al_respaldo() {
        vivo("playlists/Grande.json", lista("content://" + "a".repeat(400)))
        vivo("playlists/Chica.json", lista("content://a"))
        vivo("restauracion/pendientes.json", pendientes("content://" + "b".repeat(400)))
        val destino = File(base, "copia")
        val fuera = ArmadoRespaldo.instantanea(base, destino, maxJson = 200).map { it.nombre }
        assertEquals(listOf("Chica.json"), File(destino, "playlists").list()!!.toList())
        assertTrue("Grande.json" in fuera && "revisiones pendientes" in fuera)
    }

    @Test fun una_entrada_mayor_que_el_tope_json_queda_marcada_sin_guardarse_en_memoria() {
        assertNotNull(ContenidoRespaldo.motivoInvalido("Enorme.json", null))
        val azar = java.util.Random(7); val letras = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        val relleno = String(CharArray(BackupLimits.MAX_JSON) { letras[azar.nextInt(letras.length)] })
        val enorme = "{\"uris\":[\"$relleno\"]}"
        assertEquals(setOf("playlists/Enorme.json"), validar(zip("playlists/Enorme.json" to enorme)).invalidas.keys)
    }

    @Test fun restaurar_solo_listas_conserva_skins_favoritos_presets_y_ajustes() {
        val locales = linkedMapOf<String, Pref>("skin" to Pref.S("Mia.wsz"), "favorites" to Pref.SET(setOf("a.milk")),
            "eqProtect" to Pref.B(true), "presetSeconds" to Pref.F(40f))
        val antes = HashMap(locales)
        val prefs = object : PrefsPort {
            override fun snapshot(): Map<String, Pref> = HashMap(locales)
            override fun reemplazar(valores: Map<String, Pref>, quitar: Set<String>): Boolean {
                quitar.forEach { locales.remove(it) }; locales.putAll(valores); return true
            }
        }
        vivo("skins/Mia.wsz", "skin propia")
        val z = zip("playlists/A.json" to lista("content://a"))
        val v = validar(z); val m = RestoreEngine(base, prefs, { Long.MAX_VALUE })
        m.aplicar(m.preparar(z, v, AJUSTES), v)
        assertEquals("skin propia", texto("skins/Mia.wsz"))
        assertEquals(antes, locales)
    }

    // ---- KOS-33: lo que faltó al CREAR el respaldo se dice al restaurarlo

    private fun crear(origen: File): File {
        val foto = File.createTempFile("kos33", "").let { it.delete(); it.mkdirs(); it }
        val previas = ArmadoRespaldo.instantanea(origen, foto)
        val zip = File(foto, "r.zip")
        ArmadoRespaldo.armar(zip, AJUSTES.toByteArray(), listOf("playlists" to File(foto, "playlists")), previas, "prueba", foto)
        return zip
    }

    private fun informe(z: File): InformeRestauracion {
        val v = validar(z); val r = restaurar(z)
        return InformeRestauracion.de(v, r.archivos, r.ajustes)
    }

    @Test fun un_respaldo_creado_sin_una_lista_ilegible_no_se_presenta_como_completo() {
        val origen = File(base, "origen")
        File(origen, "playlists").mkdirs()
        File(origen, "playlists/Sana.json").writeText(lista("content://a"))
        File(origen, "playlists/Rota.json").writeText("{roto")
        val inf = informe(crear(origen))
        assertEquals(1, inf.incidenciasAlCrear)
        assertTrue(inf.conAvisos)
        assertTrue(inf.resumen(), "NO es una copia completa" in inf.resumen())
        assertFalse("la lista sana sí entró: no se cuenta como no restaurada", "No se restauraron" in inf.resumen())
        assertTrue(inf.detalle(), "Rota.json" in inf.detalle())
        assertEquals(lista("content://a"), texto("playlists/Sana.json"))
    }

    @Test fun un_respaldo_completo_o_anterior_no_inventa_incidencias() {
        val origen = File(base, "origen")
        File(origen, "playlists").mkdirs()
        File(origen, "playlists/Sana.json").writeText(lista("content://a"))
        for (z in listOf(crear(origen), zip("playlists/Vieja.json" to lista("content://b")))) {
            val inf = informe(z)
            assertEquals(0, inf.incidenciasAlCrear)
            assertFalse(inf.conAvisos)
            assertFalse("copia completa" in inf.resumen())
        }
    }

    @Test fun las_incidencias_se_acotan_sin_perder_la_cuenta_y_un_dato_raro_se_ignora() {
        val muchas = (1..IncidenciasRespaldo.MAX + 7).map { Omision("f$it\n", "demasiado grande") }
        val man = BackupValidator.manifiesto(emptyMap(), "prueba", IncidenciasRespaldo.conteos(muchas))
        val (detalle, total) = IncidenciasRespaldo.leer(man)
        assertEquals(IncidenciasRespaldo.MAX, detalle.size)
        assertEquals(IncidenciasRespaldo.MAX + 7, total)
        assertFalse(detalle.any { '\n' in it.first })
        assertEquals(0, IncidenciasRespaldo.leer("{\"conteos\":{\"incidencias\":\"x\"}}").second)
        assertEquals(0, IncidenciasRespaldo.leer("{\"conteos\":7}").second)
    }
}
