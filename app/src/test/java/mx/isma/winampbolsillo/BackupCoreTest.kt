package mx.isma.winampbolsillo

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Pruebas de fallos, duplicados e interrupciones del respaldo y las listas (JVM puro, carpetas temporales). */
class BackupCoreTest {
    private val tmps = ArrayList<File>()
    private fun tmp(): File = Files.createTempDirectory("kos").toFile().also { tmps.add(it) }
    @After fun limpiar() { tmps.forEach { it.deleteRecursively() }; ColaGuard.reiniciar() }
    @org.junit.Before fun antes() { ColaGuard.reiniciar() }

    // ---------------- ayudas
    private fun ajustesJson(prefs: Map<String, Pref>) = SettingsCodec.file(prefs, 2)

    /** Construye un .zip de respaldo. [manifiesto]: true = v2 con sumas correctas. [tocar] permite estropear algo. */
    private fun zip(
        archivos: Map<String, ByteArray>, prefs: Map<String, Pref> = mapOf("quality" to Pref.S("AHORRO")),
        manifiesto: Boolean = true, stored: Boolean = false, ajustesTxt: String? = null,
        extra: List<Pair<String, ByteArray>> = emptyList(), manifiestoTxt: String? = null, version: Int = 3,
        ajustesEnZip: ByteArray? = null,
    ): File {
        val f = File(tmp(), "r.zip")
        ZipOutputStream(f.outputStream()).use { z ->
            fun put(n: String, b: ByteArray) {
                val e = ZipEntry(n)
                if (stored) { e.method = ZipEntry.STORED; e.size = b.size.toLong(); e.compressedSize = b.size.toLong(); e.crc = java.util.zip.CRC32().also { it.update(b) }.value }
                z.putNextEntry(e); z.write(b); z.closeEntry()
            }
            val aj = (ajustesTxt ?: ajustesJson(prefs)).toByteArray()
            if (manifiesto) {
                val datos = archivos.mapValues { EntryInfo(it.value.size.toLong(), AtomicFiles.sha256(it.value)) }.toMutableMap()
                if (version >= 3) datos["ajustes.json"] = EntryInfo(aj.size.toLong(), AtomicFiles.sha256(aj))   // el manifiesto se calcula con el ajustes.json ORIGINAL
                put("manifest.json", (manifiestoTxt ?: BackupValidator.manifiesto(datos, "test", mapOf("archivos" to archivos.size), version)).toByteArray())
            }
            put("ajustes.json", ajustesEnZip ?: aj)
            for ((n, b) in archivos) put(n, b)
            for ((n, b) in extra) put(n, b)
        }
        return f
    }

    private fun listaV1(vararg u: String) = """{"uris":[${u.joinToString(",") { "\"$it\"" }}],"index":0,"position":0}""".toByteArray()
    private fun validar(f: File) = BackupValidator.abrir(f).use { BackupValidator.validar(it) }
    private fun codigo(bloque: () -> Unit): String = try { bloque(); "NINGUNO" } catch (e: BackupException) { e.codigo }

    // ---------------- JSON
    @Test fun json_ida_y_vuelta_y_errores() {
        val v = MiniJson.obj("""{"a":[1,2.5,"x\n\u00e9",true,null],"b":{"c":-3}}""")
        assertEquals(listOf(1L, 2.5, "x\né", true, null), v["a"])
        assertEquals(v, MiniJson.obj(MiniJson.write(v)))
        for (malo in listOf("""{"a":""", """{"a":1} basura""", "[1,2", """{"a" 1}""", "", "\"sin cerrar", "{\"a\":\"\u0001\"}"))
            assertEquals("json:" + malo, "json", codigo { MiniJson.parse(malo) })
        assertEquals("json", codigo { MiniJson.parse("[".repeat(100) + "]".repeat(100)) })
    }

    // ---------------- Validación del zip
    @Test fun respaldo_v2_valido_se_verifica() {
        val v = validar(zip(mapOf("playlists/a.json" to listaV1("u1"), "skins/s.wsz" to ByteArray(500) { it.toByte() })))
        assertEquals(3, v.version); assertTrue(v.verificado); assertEquals(2, v.entradas.size)
    }

    @Test fun respaldo_v1_sin_manifiesto_sigue_aceptandose_pero_no_se_marca_verificado() {
        val v = validar(zip(mapOf("playlists/a.json" to listaV1("u1")), manifiesto = false))
        assertEquals(1, v.version); assertFalse(v.verificado)
        assertTrue(v.advertencias.any { it.contains("sin manifiesto") })
    }

    @Test fun zip_truncado_se_rechaza_con_mensaje_claro() {
        val f = zip(mapOf("playlists/a.json" to ByteArray(20_000) { (it * 7).toByte() }))
        val corto = File(f.parentFile, "corto.zip"); corto.writeBytes(f.readBytes().copyOf((f.length() * 0.6).toInt()))
        assertEquals("dañado", codigo { validar(corto) })
    }

    @Test fun archivo_que_no_es_zip_se_rechaza() {
        val f = File(tmp(), "x.zip"); f.writeText("esto no es un zip")
        assertEquals("dañado", codigo { validar(f) })
    }

    @Test fun byte_alterado_dentro_del_zip_se_detecta() {
        val payload = ByteArray(5000) { 7 }
        val f = zip(mapOf("playlists/a.json" to payload), stored = true)
        val b = f.readBytes()
        val pos = String(b, Charsets.ISO_8859_1).indexOf(String(ByteArray(50) { 7 }, Charsets.ISO_8859_1))
        b[pos + 10] = 9; f.writeBytes(b)
        assertEquals("dañado", codigo { validar(f) })
    }

    @Test fun suma_distinta_en_manifiesto_se_rechaza() {
        val original = mapOf("playlists/a.json" to listaV1("u1"))
        val mani = BackupValidator.manifiesto(mapOf("playlists/a.json" to EntryInfo(original["playlists/a.json"]!!.size.toLong(), "0".repeat(64))), "t", emptyMap(), version = 2)
        assertEquals("suma", codigo { validar(zip(original, manifiestoTxt = mani)) })
    }

    @Test fun entrada_sobrante_o_faltante_respecto_al_manifiesto() {
        assertEquals("sobrante", codigo { validar(zip(mapOf("playlists/a.json" to listaV1("u")), extra = listOf("skins/oculto.wsz" to ByteArray(10)))) })
        val a = listaV1("u")
        val m = BackupValidator.manifiesto(mapOf("playlists/a.json" to EntryInfo(a.size.toLong(), AtomicFiles.sha256(a)), "playlists/b.json" to EntryInfo(5, "b".repeat(64))), "t", emptyMap(), version = 2)
        assertEquals("faltante", codigo { validar(zip(mapOf("playlists/a.json" to listaV1("u")), manifiestoTxt = m)) })
    }

    @Test fun rutas_peligrosas_se_rechazan() {
        for (n in listOf("playlists/../../x", "../x", "/etc/x", "C:evil.txt", "playlists/./a.json", "playlists\\..\\a"))
            assertEquals("ruta:" + n, "ruta", codigo { validar(zip(emptyMap(), manifiesto = false, extra = listOf(n to ByteArray(1)))) })
    }

    @Test fun carpetas_anidadas_o_desconocidas_se_ignoran_sin_romper() {
        val v = validar(zip(mapOf("playlists/a.json" to listaV1("u")), manifiesto = false, extra = listOf("otra/x.bin" to ByteArray(3), "skins/sub/y.wsz" to ByteArray(3))))
        assertEquals(1, v.entradas.size); assertEquals(2, v.ignoradas.size)
    }

    @Test fun entradas_duplicadas_por_mayusculas_se_rechazan() {
        assertEquals("duplicado", codigo { validar(zip(mapOf("playlists/A.json" to listaV1("u"), "playlists/a.json" to listaV1("v")), manifiesto = false)) })
    }

    @Test fun manifiesto_con_archivo_repetido_se_rechaza() {
        val e = """{"ruta":"playlists/a.json","bytes":5,"sha256":"${"a".repeat(64)}"}"""
        val m = """{"formato":"kosmofonic-respaldo","version":2,"archivos":[$e,$e]}"""
        assertEquals("duplicado", codigo { BackupValidator.verificarManifiesto(m, mapOf("playlists/a.json" to EntryInfo(5, "a".repeat(64)))) })
    }

    @Test fun respaldo_de_version_futura_se_rechaza_sin_adivinar() {
        val m = """{"formato":"kosmofonic-respaldo","version":4,"archivos":[]}"""
        assertEquals("version", codigo { BackupValidator.verificarManifiesto(m, emptyMap()) })
    }

    @Test fun bomba_de_compresion_se_rechaza() {
        val f = zip(mapOf("textures/grande.bin" to ByteArray(8 * 1024 * 1024)), manifiesto = false)   // ceros: razón > 1000:1
        assertEquals("limite", codigo { validar(f) })
    }

    @Test fun demasiadas_entradas_se_rechazan() {
        val m = (0..BackupLimits.MAX_ENTRADAS).associate { "playlists/l$it.json" to ByteArray(1) }
        assertEquals("limite", codigo { validar(zip(m, manifiesto = false)) })
    }

    @Test fun ajustes_con_tipos_incorrectos_no_se_aplican() {
        val txt = """{"app":"Kosmofonic","version":1,"prefs":{
            "quality":{"t":"b","v":true},"shuffle":{"t":"b","v":true},"beatBoost":{"t":"i","v":8},
            "mala clave":{"t":"s","v":"x"},"diagEnabled":{"t":"b","v":true},"favorites":{"t":"set","v":["a","b"]},
            "raro":{"t":"zzz","v":1}}}"""
        val p = SettingsCodec.parse(txt)
        assertEquals(setOf("shuffle", "beatBoost", "favorites"), p.valores.keys)
        assertEquals(Pref.F(8f), p.valores["beatBoost"])                       // entero donde se espera decimal: se convierte
        assertEquals(listOf("diagEnabled"), p.omitidas)                           // ajuste local del diagnóstico: no se lleva
        assertEquals(3, p.rechazadas.size)                                        // quality mal tipado, clave no válida, tipo desconocido
    }

    @Test fun ajustes_sin_seccion_prefs_es_fatal() {
        assertEquals("ajustes", codigo { SettingsCodec.parse("""{"app":"Kosmofonic"}""") })
        assertEquals("json", codigo { SettingsCodec.parse("{roto") })
    }

    @Test fun falta_ajustes_json_no_es_un_respaldo() {
        val f = File(tmp(), "n.zip"); ZipOutputStream(f.outputStream()).use { it.putNextEntry(ZipEntry("playlists/a.json")); it.write(listaV1("u")); it.closeEntry() }
        assertEquals("estructura", codigo { validar(f) })
    }

    // ---------------- Listas
    @Test fun lista_v1_se_lee_y_v2_conserva_uris_y_campos_desconocidos() {
        val v1 = PlaylistCodec.parse("""{"uris":["a","b"],"index":1,"position":1234,"futuro":{"x":1}}""")
        assertNull(v1.pistas); assertEquals(1, v1.index); assertEquals(1234L, v1.positionMs)
        val v2 = PlaylistDoc("Mi lista", v1.uris, 1, 1234, listOf(TrackMeta("a", "a.mp3", 10), TrackMeta("b")), v1.extra)
        val txt = PlaylistCodec.write(v2)
        val otra = PlaylistCodec.parse(txt)
        assertEquals(listOf("a", "b"), otra.uris); assertEquals("a.mp3", otra.pistas!![0].nombre); assertEquals(mapOf("x" to 1L), otra.extra["futuro"])
        // lo que haría una versión anterior: leer solo «uris»
        assertEquals(listOf("a", "b"), (MiniJson.obj(txt)["uris"] as List<*>))
    }

    @Test fun metadatos_desalineados_se_ignoran_en_vez_de_aplicarse_a_otra_cancion() {
        val d = PlaylistCodec.parse("""{"uris":["a","b"],"pistas":[{"uri":"b","nombre":"b.mp3"},{"uri":"a","nombre":"a.mp3"}]}""")
        assertNull(d.pistas!![0].nombre); assertNull(d.pistas!![1].nombre)
        assertNull(PlaylistCodec.parse("""{"uris":["a","b"],"pistas":[{"uri":"a"}]}""").pistas)
    }

    @Test fun listas_danadas_se_rechazan() {
        for (m in listOf("""{"uris":"x"}""", """{"uris":[1]}""", """{"uris":[""]}""", "{", """{"index":1}"""))
            assertTrue(m, runCatching { PlaylistCodec.parse(m) }.isFailure)
    }

    @Test fun nombres_de_lista_que_colisionan_no_se_pisan() {
        val ex = mutableMapOf<String, String?>()
        val a = PlaylistNames.fileFor("rock/pop", ex); ex[a] = "rock/pop"
        val b = PlaylistNames.fileFor("rock:pop", ex); ex[b] = "rock:pop"
        assertEquals("rock_pop.json", a); assertEquals("rock_pop (2).json", b)
        assertEquals(a, PlaylistNames.fileFor("rock/pop", ex))             // la misma lista se actualiza
        assertEquals("-oculta.json", PlaylistNames.fileFor("_oculta", emptyMap()))
        assertEquals("vieja.json", PlaylistNames.fileFor("vieja", mapOf("vieja.json" to null)))   // lista antigua sin nombre guardado
    }

    @Test fun escritura_atomica_conserva_copia_y_recupera_de_archivo_danado() {
        val f = File(tmp(), "lista.json")
        AtomicFiles.write(f, """{"uris":["a"]}""", conCopia = true)
        AtomicFiles.write(f, """{"uris":["a","b"]}""", conCopia = true)
        assertEquals(2, AtomicFiles.read(f) { PlaylistCodec.parse(it) }!!.valor.uris.size)
        f.writeText("""{"uris":["a","b""")                                 // corrupción (corte a medias)
        val l = AtomicFiles.read(f) { PlaylistCodec.parse(it) }!!
        assertEquals("copia", l.origen); assertEquals(1, l.valor.uris.size)   // vuelve a la versión anterior buena
        File(f.parentFile, "lista.json.bak").writeText("basura")
        assertNull(AtomicFiles.read(f) { PlaylistCodec.parse(it) })
        assertTrue(f.parentFile.listFiles()!!.any { it.name.contains(".danada-") })   // el dañado se aparta, no se borra
    }

    // ---------------- Huella parcial y reconocimiento
    private fun blob(n: Int, sem: Int = 1) = ByteArray(n) { ((it * 31 + sem) % 251).toByte() }

    @Test fun huella_parcial_distingue_extremos_pero_NO_el_centro() {
        val a = blob(400_000); val b = a.copyOf(); b[200_000] = (b[200_000] + 1).toByte()
        val c = a.copyOf(); c[10] = (c[10] + 1).toByte()                  // «reetiquetado»: cambia el inicio
        assertEquals(Fingerprint.ofBytes(a), Fingerprint.ofBytes(a.copyOf()))
        assertEquals("limitación documentada: un cambio solo en el centro no se ve", Fingerprint.ofBytes(a), Fingerprint.ofBytes(b))
        assertNotEquals(Fingerprint.ofBytes(a), Fingerprint.ofBytes(c))
        assertNotEquals(Fingerprint.ofBytes(a), Fingerprint.ofBytes(a.copyOf(399_999)))   // el tamaño cuenta
        assertNotNull(Fingerprint.ofBytes(ByteArray(10))); assertNull(Fingerprint.ofBytes(ByteArray(0)))
    }

    private val esperada = TrackMeta("old", "01 Intro.mp3", 1000, 180_000, huella = "H1")
    private fun cand(u: String, n: String = "01 Intro.mp3", b: Long? = 1000, d: Long? = 180_000, h: String? = "H1") = Candidate(u, n, b, d, h)

    @Test fun evidencia_fuerte_y_unica_solo_se_propone_nunca_se_aplica_sola() {
        val r = TrackMatcher.evaluar(esperada, listOf(cand("n1")))
        assertEquals(Veredicto.CONFIRMAR, r.veredicto); assertEquals(Nivel.FUERTE, r.nivel); assertEquals("n1", r.elegida!!.uri)
    }

    @Test fun mismo_nombre_pero_otro_tamano_o_huella_o_duracion_no_es_la_cancion() {
        for (c in listOf(cand("x", b = 999), cand("x", h = "H2"), cand("x", d = 200_000))) {
            val r = TrackMatcher.evaluar(esperada, listOf(c))
            assertEquals(Veredicto.PERDIDA, r.veredicto); assertNull(r.elegida)
        }
    }

    @Test fun dos_copias_con_la_misma_evidencia_son_ambiguas_no_se_elige_una() {
        val r = TrackMatcher.evaluar(esperada, listOf(cand("n1"), cand("n2")))
        assertEquals(Veredicto.AMBIGUA, r.veredicto); assertNull(r.elegida); assertEquals(2, r.candidatas.size)
    }

    @Test fun solo_el_nombre_requiere_confirmacion_nunca_sustitucion_automatica() {
        val soloNombre = TrackMeta("old", "01 Intro.mp3")                      // respaldo antiguo: solo se conoce el nombre
        val r = TrackMatcher.evaluar(soloNombre, listOf(cand("n1", b = null, d = null, h = null)))
        assertEquals(Veredicto.CONFIRMAR, r.veredicto)
        assertEquals(Veredicto.AMBIGUA, TrackMatcher.evaluar(soloNombre, listOf(cand("n1", b = null, d = null, h = null), cand("n2", b = null, d = null, h = null))).veredicto)
    }

    @Test fun huella_igual_sin_coincidir_nombre_ni_ser_unica_prueba_no_basta() {
        val renombrado = cand("n1", n = "intro.mp3")
        assertEquals(Veredicto.CONFIRMAR, TrackMatcher.evaluar(esperada, listOf(renombrado)).veredicto)   // probable, pero lo confirma la persona
        val sinTamano = esperada.copy(bytes = null)
        assertEquals(Veredicto.CONFIRMAR, TrackMatcher.evaluar(sinTamano, listOf(cand("n1"))).veredicto)   // sin tamaño no llega a «fuerte»
    }

    @Test fun un_candidato_contradictorio_no_estorba_a_uno_fuerte_pero_dos_vivos_si() {
        val r = TrackMatcher.evaluar(esperada, listOf(cand("bueno"), cand("otra", b = 5)))
        assertEquals(Veredicto.CONFIRMAR, r.veredicto); assertEquals(Nivel.FUERTE, r.nivel); assertEquals("bueno", r.elegida!!.uri)
        assertEquals(Veredicto.AMBIGUA, TrackMatcher.evaluar(esperada, listOf(cand("bueno"), cand("parecido", h = null))).veredicto)
    }

    @Test fun sin_candidatos_es_perdida_y_no_se_toca_la_entrada() {
        assertEquals(Veredicto.PERDIDA, TrackMatcher.evaluar(esperada, emptyList()).veredicto)
    }

    // ---------------- Protección del ecualizador (eqProtect)
    private val eqLocal = mapOf<String, Pref>("eqOn" to Pref.B(true), "eqPre" to Pref.F(7f), "balance" to Pref.F(0.3f), "eq0" to Pref.F(8f))

    private fun restaurarAjustes(crudo: Map<String, Map<String, Any?>>, local: Map<String, Pref>): Pair<SettingsCodec.Parsed, Map<String, Pref>> {
        val f = zip(mapOf("playlists/n.json" to listaV1("n")), manifiesto = false, ajustesTxt = ajustesV1Crudo(crudo))
        val prefs = FakePrefs(local.toMutableMap())
        restaurar(tmp(), prefs, f)
        return SettingsCodec.parse(ajustesTxtDe(f)) to prefs.datos
    }

    @Test fun la_proteccion_activada_o_desactivada_sobrevive_al_respaldo() {
        for (valor in listOf(true, false)) {
            val origen = eqLocal + ("eqProtect" to Pref.B(valor))
            val f = zip(mapOf("playlists/n.json" to listaV1("n")), prefs = origen)
            val destino = FakePrefs(mutableMapOf("eqProtect" to Pref.B(!valor)))
            restaurar(tmp(), destino, f)
            assertEquals(origen, destino.datos)
        }
    }

    @Test fun un_respaldo_sin_la_clave_conserva_la_eleccion_local_y_el_ecualizador() {
        val (_, datos) = restaurarAjustes(mapOf("quality" to s("AHORRO")), eqLocal + ("eqProtect" to Pref.B(false)))
        assertEquals(eqLocal + ("eqProtect" to Pref.B(false)) + ("quality" to Pref.S("AHORRO")), datos)
        val (_, nueva) = restaurarAjustes(mapOf("quality" to s("AHORRO")), eqLocal)
        assertTrue("sin elección previa no se inventa: la app la toma como activada", "eqProtect" !in nueva)
    }

    @Test fun la_clave_con_tipo_incorrecto_se_rechaza_antes_de_aplicar() {
        val local = eqLocal + ("eqProtect" to Pref.B(false))
        for (mala in listOf(s("true"), mapOf("t" to "i", "v" to 1), mapOf("t" to "b", "v" to "true"))) {
            val (p, datos) = restaurarAjustes(mapOf("eqProtect" to mala), local)
            assertTrue("eqProtect" !in p.valores)
            assertTrue(p.rechazadas.toString(), p.rechazadas.single().startsWith("eqProtect:"))
            assertEquals(local, datos)
        }
    }

    // ---------------- Restauración con diario
    /** [fallar] = la PRIMERA escritura de ajustes falla (la reversión posterior sí puede escribir); [fallarSiempre] = todas fallan. */
    private class FakePrefs(var datos: MutableMap<String, Pref>, var fallar: Boolean = false, var fallarSiempre: Boolean = false) : PrefsPort {
        override fun snapshot(): Map<String, Pref> = datos.toMap()
        override fun reemplazar(valores: Map<String, Pref>, quitar: Set<String>): Boolean {
            if (fallarSiempre) return false
            if (fallar) { fallar = false; return false }
            val n = datos.toMutableMap(); quitar.forEach { n.remove(it) }; n.putAll(valores); datos = n; return true
        }
    }

    private fun arbol(base: File): Map<String, String> {
        val m = TreeMap<String, String>()
        for (d in BackupLimits.DIRS) File(base, d).walkTopDown().filter { it.isFile }.forEach { m[it.relativeTo(base).path] = AtomicFiles.sha256(it.readBytes()) }
        return m
    }
    private class TreeMap<K : Comparable<K>, V> : java.util.TreeMap<K, V>()

    private fun montarInstalacion(): File {
        val base = tmp()
        File(base, "playlists").mkdirs(); File(base, "skins").mkdirs(); File(base, "textures").mkdirs()
        File(base, "playlists/propia.json").writeBytes(listaV1("mia1", "mia2"))
        File(base, "playlists/comun.json").writeBytes(listaV1("original"))
        File(base, "skins/mi.wsz").writeBytes(blob(3000, 5))
        File(base, "textures/t.png").writeBytes(blob(100, 9))
        return base
    }
    private val prefsOriginales get() = mutableMapOf<String, Pref>("quality" to Pref.S("ULTRA"), "shuffle" to Pref.B(false), "diagEnabled" to Pref.B(true), "solo_local" to Pref.I(3))

    private fun respaldoNuevo(): File = zip(mapOf(
        "playlists/comun.json" to listaV1("del-respaldo"), "playlists/nueva.json" to listaV1("n1", "n2"),
        "skins/otro.wsz" to blob(2000, 3),
    ), prefs = mapOf("quality" to Pref.S("AHORRO"), "shuffle" to Pref.B(true), "favorites" to Pref.SET(setOf("p1"))))

    private class Corrida(val base: File, val prefs: FakePrefs, val engine: RestoreEngine)
    private fun nuevoMotor(base: File, prefs: PrefsPort, punto: (String) -> Unit = {}, libre: () -> Long = { Long.MAX_VALUE }) =
        RestoreEngine(base, prefs, libre, punto, ahora = { 1_000_000L })

    private fun restaurar(base: File, prefs: FakePrefs, zipF: File, libre: () -> Long = { Long.MAX_VALUE }, punto: (String) -> Unit = {}): RestoreEngine.Resumen {
        val v = validar(zipF)
        val eng = nuevoMotor(base, prefs, punto, libre)
        val id = eng.preparar(zipF, v, ajustesTxtDe(zipF))
        return eng.aplicar(id, v)
    }
    private fun ajustesTxtDe(f: File) = java.util.zip.ZipFile(f).use { z -> z.getInputStream(z.getEntry("ajustes.json")).readBytes().toString(Charsets.UTF_8) }

    @Test fun restauracion_completa_mezcla_conserva_lo_anterior_y_aplica_ajustes() {
        val base = montarInstalacion(); val prefs = FakePrefs(prefsOriginales)
        val antes = arbol(base)
        val r = restaurar(base, prefs, respaldoNuevo())
        val ahora = arbol(base)
        assertEquals(String(listaV1("del-respaldo")), File(base, "playlists/comun.json").readText())   // el respaldo sobrescribe lo del mismo nombre
        assertTrue(File(base, "playlists/nueva.json").exists())
        assertEquals(antes["playlists/propia.json"], ahora["playlists/propia.json"])                   // lo que el respaldo no menciona se conserva
        assertEquals(antes["skins/mi.wsz"], ahora["skins/mi.wsz"])
        assertEquals(Pref.S("AHORRO"), prefs.datos["quality"]); assertEquals(Pref.I(3), prefs.datos["solo_local"]); assertEquals(Pref.B(true), prefs.datos["diagEnabled"])
        // lo anterior sigue en «previo» para rescatarlo
        assertEquals(String(listaV1("original")), File(r.previo, "playlists/comun.json").readText())
        assertTrue(File(r.previo, "ajustes-previos-completo.json").exists())
        val rec = nuevoMotor(base, prefs).recuperar()
        assertFalse(rec.huboInterrupcion)
    }

    @Test fun interrupcion_en_CUALQUIER_punto_deja_todo_como_estaba() {
        // 1) se registran los puntos de una corrida normal
        val puntos = ArrayList<String>()
        run { val b = montarInstalacion(); restaurar(b, FakePrefs(prefsOriginales), respaldoNuevo(), punto = { puntos.add(it) }) }
        assertTrue("debe haber varios puntos: $puntos", puntos.size >= 10)
        val sinBorrado = puntos.toList()
        // 2) en cada punto, el proceso «muere» y al reabrir se recupera
        for ((k, p) in sinBorrado.withIndex()) {
            val base = montarInstalacion(); val prefs = FakePrefs(prefsOriginales)
            val antes = arbol(base); val prefsAntes = prefs.datos.toMap()
            val zipF = respaldoNuevo()
            var n = 0
            try { restaurar(base, prefs, zipF, punto = { if (n++ == k) throw SimulatedCrash(it) }); fail("debió interrumpirse en $p") } catch (_: SimulatedCrash) { }
            val rec = nuevoMotor(base, prefs).recuperar()
            if (p == "terminado") {                      // ya estaba completa: no se revierte
                assertFalse("punto $p", rec.revertida); assertEquals(Pref.S("AHORRO"), prefs.datos["quality"]); continue
            }
            assertEquals("árbol tras interrupción en $p", antes, arbol(base))
            assertEquals("ajustes tras interrupción en $p", prefsAntes, prefs.datos)
            assertFalse("sin restos de staging en $p", File(base, "restauracion/staging").exists() && File(base, "restauracion/staging").walkTopDown().any { it.isFile })
            assertEquals("segunda recuperación sin efecto en $p", antes, arbol(base).also { nuevoMotor(base, prefs).recuperar() })
        }
    }

    @Test fun caida_durante_la_propia_reversion_se_puede_reintentar() {
        val base = montarInstalacion(); val prefs = FakePrefs(prefsOriginales)
        val antes = arbol(base); val pa = prefs.datos.toMap()
        var n = 0
        try { restaurar(base, prefs, respaldoNuevo(), punto = { if (it == "ajustes_aplicados") throw SimulatedCrash(it) }) } catch (_: SimulatedCrash) { }
        try { nuevoMotor(base, prefs, { if (it.startsWith("revertida:") && n++ == 1) throw SimulatedCrash(it) }).recuperar(); fail("debía caerse") } catch (_: SimulatedCrash) { }
        nuevoMotor(base, prefs).recuperar()
        assertEquals(antes, arbol(base)); assertEquals(pa, prefs.datos)
    }

    @Test fun si_no_se_pueden_guardar_los_ajustes_se_revierte_solo() {
        val base = montarInstalacion(); val prefs = FakePrefs(prefsOriginales, fallar = true)
        val antes = arbol(base); val pa = prefs.datos.toMap()
        assertEquals("ajustes", codigo { restaurar(base, prefs, respaldoNuevo()) })
        assertEquals(antes, arbol(base)); assertEquals(pa, prefs.datos)
    }

    @Test fun archivo_cambiado_en_staging_antes_de_aplicar_se_detecta_y_revierte() {
        val base = montarInstalacion(); val prefs = FakePrefs(prefsOriginales)
        val antes = arbol(base)
        val zipF = respaldoNuevo(); val v = validar(zipF); val eng = nuevoMotor(base, prefs)
        val id = eng.preparar(zipF, v, ajustesTxtDe(zipF))
        File(base, "restauracion/staging/$id/playlists/nueva.json").writeText("""{"uris":["manipulada"]}""")
        assertEquals("verificacion", codigo { eng.aplicar(id, v) })
        assertEquals(antes, arbol(base)); assertEquals(prefsOriginales, prefs.datos)
    }

    @Test fun espacio_conservador_no_cuenta_cache_recuperable_ni_ignora_cuota() {
        assertEquals(100L, espacioConservador(100L, 200L))
        assertEquals(100L, espacioConservador(200L, 100L))
        assertEquals(0L, espacioConservador(0L, 200L))
        assertEquals(0L, espacioConservador(100L, -1L))
    }

    @Test fun sin_espacio_no_se_toca_nada() {
        val base = montarInstalacion(); val prefs = FakePrefs(prefsOriginales); val antes = arbol(base)
        assertEquals("espacio", codigo { restaurar(base, prefs, respaldoNuevo(), libre = { 1000L }) })
        assertEquals(antes, arbol(base)); assertFalse(File(base, "restauracion/staging").exists() && File(base, "restauracion/staging").listFiles()!!.isNotEmpty())
    }

    @Test fun respaldo_danado_se_rechaza_ANTES_de_crear_nada() {
        val base = montarInstalacion(); val antes = arbol(base)
        val f = zip(mapOf("playlists/a.json" to ByteArray(20_000) { (it * 3).toByte() }))
        val corto = File(f.parentFile, "c.zip"); corto.writeBytes(f.readBytes().copyOf((f.length() / 2).toInt()))
        assertEquals("dañado", codigo { validar(corto) })
        assertEquals(antes, arbol(base)); assertFalse(File(base, "restauracion").exists())
    }

    @Test fun restaurar_dos_veces_el_mismo_respaldo_es_idempotente_y_conserva_el_estado_previo_de_cada_vez() {
        val base = montarInstalacion(); val prefs = FakePrefs(prefsOriginales)
        val z = respaldoNuevo()
        val r1 = restaurar(base, prefs, z); val tras1 = arbol(base)
        val m = base.let { File(it, "restauracion") }
        val r2 = restaurar(base, prefs, z)
        assertEquals(tras1, arbol(base)); assertNotEquals(r1.id, r2.id)   // cada restauración usa carpetas propias
        assertTrue(File(r2.previo, "playlists/comun.json").exists())
        assertTrue(m.exists())
    }

    @Test fun diario_de_restauracion_ya_terminada_no_revierte_y_limpia_lo_antiguo_a_los_7_dias() {
        val base = montarInstalacion(); val prefs = FakePrefs(prefsOriginales)
        val r = restaurar(base, prefs, respaldoNuevo())
        assertTrue(r.previo.exists())
        assertTrue(nuevoMotor(base, prefs).recuperar().let { !it.huboInterrupcion }); assertTrue(r.previo.exists())
        val tarde = RestoreEngine(base, prefs, espacioLibre = { Long.MAX_VALUE }, ahora = { 1_000_000L + RestoreEngine.RETENCION_MS + 1 })
        tarde.recuperar()
        assertFalse(r.previo.exists())
        assertEquals(Pref.S("AHORRO"), prefs.datos["quality"])
    }

    @Test fun primera_instalacion_sin_carpetas_previas_tambien_se_revierte_limpia() {
        val base = tmp(); val prefs = FakePrefs(mutableMapOf())
        try { restaurar(base, prefs, respaldoNuevo(), punto = { if (it == "colocada:skins") throw SimulatedCrash(it) }); fail() } catch (_: SimulatedCrash) { }
        nuevoMotor(base, prefs).recuperar()
        for (d in BackupLimits.DIRS) assertFalse("no debe quedar «$d»", File(base, d).exists())
        assertTrue(prefs.datos.isEmpty())
    }

    // ---------------- Reconexión: nunca sustituir en silencio
    private fun doc(vararg u: String, pistas: List<TrackMeta>? = null) = PlaylistDoc("L", u.toList(), 0, 0, pistas, emptyMap())
    private fun plan(d: PlaylistDoc, carpeta: List<Candidate>, legibles: Set<String> = emptySet(), choca: Set<String> = emptySet(), huella: (Candidate) -> String? = { it.huella }) =
        Reconectar.planificar("L.json", d, carpeta.groupBy { TrackMatcher.norm(it.nombre)!! }, { it in legibles }, { _, u -> u in choca }, huella, { it.substringAfterLast('/') })

    @Test fun v1_con_un_solo_candidato_por_nombre_queda_por_confirmar_y_la_entrada_no_se_toca() {
        val d = doc("old/a.mp3", "old/b.mp3")
        val p = plan(d, listOf(cand("n/a.mp3", n = "a.mp3", b = 10, d = null, h = null)))
        assertEquals(2, p.pendientes.size); assertEquals(Veredicto.CONFIRMAR, p.pendientes[0].veredicto); assertEquals(Nivel.DUDOSA, p.pendientes[0].nivel); assertEquals(1, p.perdidas)
        assertEquals(Veredicto.PERDIDA, p.pendientes[1].veredicto); assertTrue(p.pendientes[1].candidatas.isEmpty())
        assertEquals(listOf("old/a.mp3", "old/b.mp3"), d.uris)                     // el planificador ni siquiera produce una lista nueva
    }

    @Test fun mismo_nombre_en_dos_carpetas_es_ambiguo_y_no_se_elige_el_primero() {
        val p = plan(doc("old/a.mp3"), listOf(cand("x/a.mp3", n = "a.mp3", b = 1, d = null, h = null), cand("y/a.mp3", n = "a.mp3", b = 2, d = null, h = null)))
        assertEquals(Veredicto.AMBIGUA, p.pendientes.single().veredicto); assertEquals(2, p.pendientes[0].candidatas.size)
    }

    @Test fun ni_con_nombre_tamano_y_huella_iguales_se_sustituye_sola_solo_se_propone_como_fuerte() {
        val m = TrackMeta("old/a.mp3", "a.mp3", 500, 1000, huella = "HH")
        val p = plan(doc("old/a.mp3", pistas = listOf(m)), listOf(cand("n/a.mp3", n = "a.mp3", b = 500, d = null, h = null)), huella = { "HH" })
        val x = p.pendientes.single()
        assertEquals(Veredicto.CONFIRMAR, x.veredicto); assertEquals(Nivel.FUERTE, x.nivel); assertEquals("n/a.mp3", x.candidatas.single().uri)
        assertTrue(x.motivo.contains("parcial"))
        // la huella cambió: no hay ni propuesta
        val q = plan(doc("old/a.mp3", pistas = listOf(m)), listOf(cand("n/a.mp3", n = "a.mp3", b = 500, d = null, h = null)), huella = { "OTRA" })
        assertTrue(q.pendientes.single().candidatas.isEmpty()); assertEquals(1, q.perdidas)
    }

    @Test fun no_existe_ningun_camino_automatico_en_el_codigo() {
        assertEquals(setOf("CONFIRMAR", "AMBIGUA", "PERDIDA"), Veredicto.values().map { it.name }.toSet())
    }

    @Test fun una_uri_legible_se_respeta_salvo_que_apunte_a_otra_cosa_y_aun_asi_no_se_pierde() {
        val d = doc("ok/a.mp3", "ok/b.mp3")
        val p = plan(d, listOf(cand("n/b.mp3", n = "b.mp3", b = null, d = null, h = null)), legibles = setOf("ok/a.mp3", "ok/b.mp3"), choca = setOf("ok/b.mp3"))
        assertEquals(1, p.pendientes.size)                                  // b: hay una candidata por confirmar; a no se toca
        assertEquals(1, p.pendientes[0].indice)
        val sin = plan(d, emptyList(), legibles = setOf("ok/a.mp3", "ok/b.mp3"), choca = setOf("ok/b.mp3"))
        assertEquals(1, sin.sospechosas)
    }

    @Test fun la_cantidad_de_entradas_nunca_baja_aunque_todo_se_pierda() {
        val d = doc("o/1.mp3", "o/2.mp3", "o/3.mp3", "o/1.mp3")           // incluye una repetida
        assertEquals(4, plan(d, emptyList()).perdidas)      // las 4 se cuentan y ninguna se elimina (la lista ni se reescribe)
    }

    @Test fun confirmar_aplica_solo_entre_candidatas_propuestas_y_si_la_lista_no_cambio() {
        val d = doc("old/a.mp3"); val p = plan(d, listOf(cand("n/a.mp3", n = "a.mp3", b = null, d = null, h = null))).pendientes.single()
        assertNull(Reconectar.aplicar(d, p, cand("otra/cosa.mp3")))                       // no propuesta
        assertNull(Reconectar.aplicar(doc("distinta.mp3"), p, p.candidatas[0]))           // la lista ya cambió
        val ok = Reconectar.aplicar(d, p, p.candidatas[0])!!
        assertEquals(listOf("n/a.mp3"), ok.uris); assertEquals("a.mp3", ok.pistas!![0].nombre)
    }

    @Test fun pendientes_se_guardan_mezclan_y_sobreviven_a_archivo_dañado() {
        val base = tmp()
        val a = Pendiente("L.json", 0, "o", "a.mp3", Veredicto.CONFIRMAR, listOf(cand("n", n = "a.mp3", b = 3, d = null, h = null)), "m")
        val b = Pendiente("M.json", 2, "p", null, Veredicto.AMBIGUA, listOf(cand("x"), cand("y")), "m")
        PendientesStore.guardar(base, listOf(a)); PendientesStore.mezclar(base, listOf(b), setOf("M.json"))
        assertEquals(listOf("L.json", "M.json"), PendientesStore.cargar(base).map { it.lista })
        assertEquals(3L, PendientesStore.cargar(base)[0].candidatas[0].bytes)
        PendientesStore.mezclar(base, emptyList(), setOf("L.json"))                          // la lista L se revisó y ya no tiene pendientes
        assertEquals(listOf("M.json"), PendientesStore.cargar(base).map { it.lista })
        File(base, "restauracion/pendientes.json").writeText("{roto")
        assertEquals(listOf("L.json", "M.json"), PendientesStore.cargar(base).map { it.lista })   // vuelve a la copia anterior (puede reaparecer algo ya resuelto; Reconectar.aplicar lo descarta si la lista cambió)
        PendientesStore.quitar(base, PendientesStore.cargar(base)); assertTrue(PendientesStore.cargar(base).isEmpty())
    }

    // ================= Punto 2: ajustes.json dentro de la verificación
    private fun ajustesAlterado(): ByteArray = ajustesJson(mapOf("quality" to Pref.S("ULTRA"))).toByteArray()   // JSON válido, otro valor

    @Test fun v3_detecta_ajustes_json_alterado_aunque_siga_siendo_json_valido() {
        val f = zip(mapOf("playlists/a.json" to listaV1("u")), ajustesEnZip = ajustesAlterado())
        assertEquals("suma", codigo { validar(f) })
    }

    @Test fun v3_exige_que_el_manifiesto_declare_ajustes_json() {
        val a = listaV1("u")
        val sinAjustes = BackupValidator.manifiesto(mapOf("playlists/a.json" to EntryInfo(a.size.toLong(), AtomicFiles.sha256(a))), "t", emptyMap(), version = 3)
        assertEquals("faltante", codigo { validar(zip(mapOf("playlists/a.json" to a), manifiestoTxt = sinAjustes)) })
    }

    @Test fun v2_generado_con_el_formato_anterior_se_acepta_pero_NO_se_marca_verificado_y_avisa() {
        val v = validar(zip(mapOf("playlists/a.json" to listaV1("u")), version = 2))
        assertEquals(2, v.version); assertFalse(v.verificado)
        assertTrue(v.advertencias.any { it.contains("formato 2") && it.contains("ajustes.json") })
        // sigue comprobando sus archivos
        assertEquals("suma", codigo { validar(zip(mapOf("playlists/a.json" to listaV1("u")), version = 2, manifiestoTxt = BackupValidator.manifiesto(mapOf("playlists/a.json" to EntryInfo(listaV1("u").size.toLong(), "0".repeat(64))), "t", emptyMap(), 2))) })
    }

    @Test fun v2_anterior_no_puede_detectar_ajustes_alterados_y_eso_queda_documentado_en_la_prueba() {
        val v = validar(zip(mapOf("playlists/a.json" to listaV1("u")), version = 2, ajustesEnZip = ajustesAlterado()))
        assertFalse(v.verificado)                                   // por eso nunca se presenta como verificado
        assertEquals(Pref.S("ULTRA"), v.ajustes.valores["quality"]) // limitación real: el cambio pasa; solo tipos y límites
    }

    @Test fun v1_sigue_aceptandose_y_la_version_futura_se_rechaza() {
        assertEquals(1, validar(zip(mapOf("playlists/a.json" to listaV1("u")), manifiesto = false)).version)
        assertEquals("version", codigo { validar(zip(emptyMap(), version = 4, manifiestoTxt = """{"formato":"kosmofonic-respaldo","version":4,"archivos":[]}""")) })
    }

    @Test fun el_texto_de_ajustes_que_se_aplica_es_el_validado_no_otro() {
        val base = montarInstalacion(); val prefs = FakePrefs(prefsOriginales)
        val zipF = respaldoNuevo(); val v = validar(zipF); val eng = nuevoMotor(base, prefs)
        assertEquals("suma", codigo { eng.preparar(zipF, v, ajustesAlterado().toString(Charsets.UTF_8)) })
        assertFalse(File(base, "restauracion/staging").exists() && File(base, "restauracion/staging").listFiles()!!.isNotEmpty())
        eng.preparar(zipF, v)                                       // con el texto validado sí
    }

    // ================= Punto 3: escritura concurrente de la cola durante la restauración
    private fun conCola(base: File, backupCola: String = "RESTAURADA"): Pair<File, File> {
        File(base, "playlists/_en_curso.json").writeText("""{"uris":["cola-vieja"]}""")
        val z = zip(mapOf("playlists/_en_curso.json" to """{"uris":["$backupCola"]}""".toByteArray(), "playlists/nueva.json" to listaV1("n1")))
        return File(base, "playlists/_en_curso.json") to z
    }

    @Test fun control_sin_compuerta_la_cola_vieja_en_memoria_pisa_la_restaurada() {
        val base = montarInstalacion(); val (cola, z) = conCola(base)
        restaurar(base, FakePrefs(prefsOriginales), z)
        assertTrue(cola.readText().contains("RESTAURADA"))
        cola.writeText("""{"uris":["cola-vieja-en-memoria"]}""")           // lo que haría el servicio con su cola vieja
        assertTrue("reproduce el problema: se perdió la cola restaurada", cola.readText().contains("cola-vieja"))
    }

    @Test fun con_compuerta_el_escritor_viejo_no_pisa_la_cola_restaurada_hasta_que_se_libera() {
        val base = montarInstalacion(); val (cola, z) = conCola(base)
        ColaGuard.congelar { restaurar(base, FakePrefs(prefsOriginales), z) }
        val escribio = ColaGuard.intentarEscribir { AtomicFiles.write(cola, """{"uris":["cola-vieja-en-memoria"]}""") }
        assertFalse(escribio); assertTrue(cola.readText().contains("RESTAURADA")); assertTrue(ColaGuard.omitidas > 0)
        ColaGuard.liberar()                                                 // la app ya recargó la cola restaurada en el reproductor
        assertTrue(ColaGuard.intentarEscribir { AtomicFiles.write(cola, """{"uris":["RESTAURADA","otra"]}""") })
    }

    @Test fun un_escritor_en_otro_hilo_durante_el_intercambio_de_carpetas_no_rompe_ni_pisa_nada() {
        val base = montarInstalacion(); val (cola, z) = conCola(base)
        val fin = java.util.concurrent.atomic.AtomicBoolean(false); val errores = java.util.concurrent.CopyOnWriteArrayList<Throwable>()
        val omitidasAntes = ColaGuard.omitidas
        val t = Thread {
            var n = 0
            while (!fin.get()) {
                try { ColaGuard.intentarEscribir { AtomicFiles.write(cola, """{"uris":["vieja-${n++}"]}""") } } catch (x: Throwable) { errores.add(x) }
                Thread.sleep(1)
            }
        }
        t.start(); Thread.sleep(30)
        ColaGuard.congelar { restaurar(base, FakePrefs(prefsOriginales), z, punto = { if (it == "apartada:playlists") Thread.sleep(80) }) }   // ventana: carpeta viva apartada, mezcla aún no colocada
        Thread.sleep(80); fin.set(true); t.join()
        assertTrue("el escritor no debe fallar por la carpeta ausente: $errores", errores.isEmpty())
        assertTrue(cola.readText().contains("RESTAURADA")); assertTrue(ColaGuard.omitidas > omitidasAntes)
        assertTrue(File(base, "playlists/nueva.json").exists())
    }

    @Test fun congelar_espera_a_que_termine_una_escritura_en_curso() {
        val orden = java.util.concurrent.CopyOnWriteArrayList<String>()
        val dentro = java.util.concurrent.CountDownLatch(1)
        val t = Thread { ColaGuard.intentarEscribir { dentro.countDown(); Thread.sleep(120); orden.add("escritura_termina") } }
        t.start(); assertTrue(dentro.await(2, java.util.concurrent.TimeUnit.SECONDS))
        ColaGuard.congelar { orden.add("restauracion_empieza") }
        t.join(); assertEquals(listOf("escritura_termina", "restauracion_empieza"), orden.toList())
    }

    @Test fun si_la_restauracion_falla_la_compuerta_sigue_cerrada_sin_recarga_pendiente_hasta_liberar() {
        try { ColaGuard.congelar { throw BackupException("x", "falló") } } catch (_: BackupException) { }
        assertTrue(ColaGuard.congelada()); assertFalse(ColaGuard.recargaPendiente())     // no hay cola restaurada que cargar
        assertFalse(ColaGuard.intentarEscribir { })
        ColaGuard.liberar()                                       // quien llama decide: la restauración no cambió nada
        assertTrue(ColaGuard.intentarEscribir { })
    }

    // ---- Recorrido: «Sí, elegir carpeta» → la persona CANCELA el selector (o la pantalla se recrea) → la cola restaurada gana
    private class Reproductor(var cola: String)          // la cola EN MEMORIA del reproductor/servicio
    private fun servicioGuardaSuCola(r: Reproductor, f: File): Boolean = ColaGuard.intentarEscribir { AtomicFiles.write(f, """{"uris":["${r.cola}"]}""") }

    private fun restauradoYEsperando(): Triple<File, Reproductor, File> {
        val base = montarInstalacion(); val (cola, z) = conCola(base)
        val player = Reproductor("cola-vieja")
        ColaGuard.congelar { restaurar(base, FakePrefs(prefsOriginales), z) }
        return Triple(cola, player, base)
    }

    @Test fun cancelar_el_selector_recarga_la_cola_restaurada_y_solo_entonces_abre_la_compuerta() {
        val (cola, player, _) = restauradoYEsperando()
        assertTrue(ColaGuard.recargaPendiente())
        assertFalse(servicioGuardaSuCola(player, cola)); assertTrue(cola.readText().contains("RESTAURADA"))        // antes de recargar: bloqueado
        // la persona cancela el selector: la pantalla hace lo mismo que «Ahora no»
        assertTrue(ColaGuard.completarRecarga { player.cola = Regex("\"([^\"]+)\"\\]").find(cola.readText())!!.groupValues[1]; true })
        assertEquals("RESTAURADA", player.cola)
        assertTrue(servicioGuardaSuCola(player, cola))                                                              // ya puede guardar...
        assertTrue("...y lo que guarda es la cola restaurada, no la vieja", cola.readText().contains("RESTAURADA") && !cola.readText().contains("cola-vieja"))
    }

    @Test fun si_no_hay_controlador_al_cancelar_la_compuerta_sigue_cerrada_y_la_recarga_se_completa_al_conectar() {
        val (cola, player, _) = restauradoYEsperando()
        assertFalse(ColaGuard.completarRecarga { false })                                  // cancelar el selector con el controlador aún sin conectar
        assertTrue(ColaGuard.recargaPendiente()); assertFalse(servicioGuardaSuCola(player, cola)); assertTrue(cola.readText().contains("RESTAURADA"))
        assertFalse(ColaGuard.completarRecarga { throw IllegalStateException("el reproductor rechazó la cola") })       // un fallo tampoco abre
        assertFalse(servicioGuardaSuCola(player, cola))
        assertTrue(ColaGuard.completarRecarga { player.cola = "RESTAURADA"; true })        // se conecta el controlador (pantalla recreada)
        assertTrue(servicioGuardaSuCola(player, cola)); assertFalse(cola.readText().contains("cola-vieja"))
    }

    @Test fun la_recarga_no_corre_durante_la_restauracion_ni_sin_restauracion_ni_dos_veces() {
        var llamadas = 0
        assertFalse(ColaGuard.completarRecarga { llamadas++; true })                       // nada pendiente
        ColaGuard.congelar { assertFalse(ColaGuard.completarRecarga { llamadas++; true }) }   // restauración todavía en curso (p. ej. conexión del controlador a mitad)
        assertEquals(0, llamadas)
        assertTrue(ColaGuard.completarRecarga { llamadas++; true }); assertFalse(ColaGuard.completarRecarga { llamadas++; true })
        assertEquals(1, llamadas)                                                           // idempotente
    }

    @Test fun dos_hilos_que_completan_la_recarga_a_la_vez_la_hacen_una_sola_vez() {
        ColaGuard.congelar { }
        val n = java.util.concurrent.atomic.AtomicInteger(0); val inicio = java.util.concurrent.CountDownLatch(1)
        val hilos = (1..4).map { Thread { inicio.await(); ColaGuard.completarRecarga { n.incrementAndGet(); Thread.sleep(20); true } }.also { it.start() } }
        inicio.countDown(); hilos.forEach { it.join() }
        assertEquals(1, n.get()); assertFalse(ColaGuard.congelada())
    }

    @Test fun cancelar_un_selector_de_reconexion_normal_sin_restauracion_pendiente_no_toca_la_compuerta() {
        assertFalse(ColaGuard.completarRecarga { true }); assertFalse(ColaGuard.congelada())
    }

    // ================= Mensajes de fallo: nunca afirmar más de lo que se sabe
    @Test fun el_mensaje_de_fallo_distingue_intactos_revertidos_e_inciertos() {
        val (ti, mi) = FalloRestauracion.mensaje(BackupException("dañado", "zip incompleto", EstadoDatos.INTACTOS))
        assertTrue(mi.contains("siguen como estaban")); assertFalse(ti.contains("ATENCIÓN"))
        val (_, mr) = FalloRestauracion.mensaje(BackupException("aplicar", "x", EstadoDatos.REVERTIDOS))
        assertTrue(mr.contains("se devolvió a como estaba")); assertFalse(mr.contains("siguen como estaban"))
        for (e in listOf<Throwable>(BackupException("reversion_fallida", "x", EstadoDatos.INCIERTOS), java.io.IOException("raro"), IllegalStateException())) {
            val (t, m) = FalloRestauracion.mensaje(e)
            assertTrue(t.contains("ATENCIÓN")); assertTrue(m.contains("NO se pudo confirmar"))
            assertFalse("no debe prometer nada: $m", m.contains("siguen como estaban") || m.contains("se devolvió") || m.contains("se revirtió"))
        }
    }

    @Test fun clasificar_es_prudente_ante_pendientes_o_registro_ilegible() {
        val v = BackupException("dañado", "x")
        assertEquals(EstadoDatos.INTACTOS, FalloRestauracion.clasificar(v, FaseRestauracion.ANTES_DE_APLICAR, null, false).estadoDatos)
        assertEquals(EstadoDatos.INTACTOS, FalloRestauracion.clasificar(java.io.IOException("lectura"), FaseRestauracion.ANTES_DE_APLICAR, null, false).estadoDatos)
        assertEquals(EstadoDatos.REVERTIDOS, FalloRestauracion.clasificar(BackupException("a", "x", EstadoDatos.REVERTIDOS), FaseRestauracion.APLICANDO, null, false).estadoDatos)
        // el registro dice que algo quedó sin deshacer: aunque el error original pareciera inocuo, los datos son INCIERTOS
        assertEquals(EstadoDatos.INCIERTOS, FalloRestauracion.clasificar(v, FaseRestauracion.ANTES_DE_APLICAR, "pendiente", false).estadoDatos)
        assertEquals(EstadoDatos.INCIERTOS, FalloRestauracion.clasificar(BackupException("a", "x", EstadoDatos.REVERTIDOS), FaseRestauracion.APLICANDO, null, true).estadoDatos)
        assertEquals(EstadoDatos.INCIERTOS, FalloRestauracion.clasificar(IllegalStateException("?"), FaseRestauracion.APLICANDO, null, false).estadoDatos)
    }

    @Test fun el_motor_reporta_el_estado_real_de_los_datos_en_cada_fallo() {
        // 1) validación: intactos
        val base = montarInstalacion(); val prefs = FakePrefs(prefsOriginales)
        val corto = File(tmp(), "c.zip").also { it.writeText("no es zip") }
        val e1 = try { validar(corto); null } catch (x: BackupException) { x }
        assertEquals(EstadoDatos.INTACTOS, e1!!.estadoDatos)
        // 2) falla al aplicar y la reversión termina: revertidos
        val e2 = try { restaurar(base, FakePrefs(prefsOriginales, fallar = true), respaldoNuevo()); null } catch (x: BackupException) { x }
        assertEquals(EstadoDatos.REVERTIDOS, e2!!.estadoDatos)
        // 3) falla al aplicar y la reversión también falla: inciertos (y el registro lo confirma)
        val z = respaldoNuevo(); val v = validar(z)
        val eng = nuevoMotor(base, FakePrefs(prefsOriginales, fallar = true), { if (it.startsWith("revertida:")) throw java.io.IOException("x") })
        val e3 = try { eng.aplicar(eng.preparar(z, v), v); null } catch (x: BackupException) { x }
        assertEquals(EstadoDatos.INCIERTOS, e3!!.estadoDatos)
        assertNotNull(nuevoMotor(base, prefs).pendienteSinResolver())
        // 4) intentar restaurar encima mientras sigue sin resolverse: el error es de «antes de aplicar», pero el registro lo vuelve INCIERTO
        val e4 = try { nuevoMotor(base, prefs).preparar(z, v); null } catch (x: BackupException) { x }
        val c4 = FalloRestauracion.clasificar(e4!!, FaseRestauracion.ANTES_DE_APLICAR, nuevoMotor(base, prefs).pendienteSinResolver(), false)
        assertEquals(EstadoDatos.INCIERTOS, c4.estadoDatos)
    }

    // ================= Punto 4: un fallo de recuperación es visible y bloquea
    private fun restauracionQueSeCaeAlColocar(base: File, prefs: FakePrefs) {
        try { restaurar(base, prefs, respaldoNuevo(), punto = { if (it == "colocada:skins") throw SimulatedCrash(it) }); fail() } catch (_: SimulatedCrash) { }
    }

    @Test fun recuperacion_que_no_puede_deshacer_se_reporta_como_fallida_y_no_como_exito() {
        val base = montarInstalacion(); val prefs = FakePrefs(prefsOriginales); val antes = arbol(base)
        restauracionQueSeCaeAlColocar(base, prefs)
        val r1 = nuevoMotor(base, prefs, { if (it.startsWith("revertida:")) throw java.io.IOException("disco lleno") }).recuperar()
        assertTrue(r1.fallida); assertTrue(r1.huboInterrupcion); assertFalse(r1.revertida); assertTrue(r1.detalle.contains("disco lleno"))
        // sigue sin resolver: no se puede restaurar otro respaldo encima ni se reporta nada como bueno
        val eng = nuevoMotor(base, prefs)
        assertNotNull(eng.pendienteSinResolver())
        val z = respaldoNuevo()
        assertEquals("recuperacion", codigo { eng.preparar(z, validar(z)) })
        // al reintentar (ya sin el fallo) se deshace y todo queda como estaba
        val r2 = eng.recuperar()
        assertFalse(r2.fallida); assertTrue(r2.revertida); assertNull(eng.pendienteSinResolver())
        assertEquals(antes, arbol(base)); assertEquals(prefsOriginales, prefs.datos)
    }

    @Test fun si_falla_la_reversion_durante_aplicar_el_error_lo_dice_y_el_diario_sigue_pendiente() {
        val base = montarInstalacion(); val prefs = FakePrefs(prefsOriginales, fallar = true); val antes = arbol(base)
        val z = respaldoNuevo(); val v = validar(z)
        val eng = nuevoMotor(base, prefs, { if (it.startsWith("revertida:")) throw java.io.IOException("no se pudo mover") })
        val id = eng.preparar(z, v)
        val e = try { eng.aplicar(id, v); null } catch (x: BackupException) { x }
        assertNotNull(e); assertEquals("reversion_fallida", e!!.codigo)
        assertTrue(e.message!!.contains("NO se pudo deshacer"))
        assertNotNull(nuevoMotor(base, prefs).pendienteSinResolver())
        val r = nuevoMotor(base, prefs).recuperar()          // siguiente arranque, ahora sin el fallo
        assertTrue(r.revertida); assertFalse(r.fallida); assertEquals(antes, arbol(base)); assertEquals(prefsOriginales, prefs.datos)
    }
    
    @Test fun registro_ilegible_con_restos_es_fallo_visible_y_sin_restos_se_limpia() {
        val base = montarInstalacion(); val prefs = FakePrefs(prefsOriginales)
        val r = restaurar(base, prefs, respaldoNuevo())
        File(base, "restauracion/diario.json").writeText("{roto")
        val eng = nuevoMotor(base, prefs)
        assertTrue(eng.recuperar().fallida); assertNotNull(eng.pendienteSinResolver())     // hay datos anteriores en previo/: no se adivina
        r.previo.deleteRecursively(); File(base, "restauracion/previo").deleteRecursively()
        assertFalse(eng.recuperar().fallida); assertNull(eng.pendienteSinResolver())       // sin restos no hay nada que temer
    }

    @Test fun una_excepcion_inesperada_en_recuperar_nunca_se_propaga_ni_se_oculta() {
        val base = montarInstalacion(); val prefs = FakePrefs(prefsOriginales)
        restauracionQueSeCaeAlColocar(base, prefs)
        val r = nuevoMotor(base, object : PrefsPort { override fun snapshot() = throw IllegalStateException("prefs rotas"); override fun reemplazar(valores: Map<String, Pref>, quitar: Set<String>): Boolean = throw IllegalStateException("prefs rotas") }).recuperar()
        assertTrue(r.fallida); assertTrue(r.detalle.contains("prefs rotas") || r.detalle.contains("No se pudo"))
        assertNotNull(nuevoMotor(base, prefs).pendienteSinResolver())
    }

    @Test fun reversion_que_falla_por_ajustes_tambien_es_fallida() {
        val base = montarInstalacion(); val prefs = FakePrefs(prefsOriginales)
        restauracionQueSeCaeAlColocar(base, prefs); prefs.fallarSiempre = true
        val r = nuevoMotor(base, prefs).recuperar()
        assertTrue(r.fallida); assertFalse(r.revertida)
    }

    // ================================================================= Conteo e informe de la restauración (seguimiento EXP 56)

    @Test fun cadaAjusteQueEscribeLaAppTieneSuTipo() {
        val esperados = mapOf("eqOn" to "b", "eqPre" to "f", "balance" to "f", "rgMode" to "s", "audioShuffle" to "b",
            "audioRepeatAll" to "b", "audioVolumen" to "f", "radioAviso" to "b", "welcomeVersion" to "i") +
            (0 until 10).associate { "eq$it" to "f" }
        for ((k, t) in esperados) assertEquals(k, t, SettingsCodec.TIPOS[k])
        // Un tipo equivocado (respaldo alterado) se rechaza en vez de guardarse y cerrar la app al leerlo.
        val p = SettingsCodec.parse("""{"app":"Kosmofonic","version":2,"prefs":{"welcomeVersion":{"t":"s","v":"x"},"eqOn":{"t":"b","v":true}}}""")
        assertEquals(setOf("eqOn"), p.valores.keys)
        assertEquals(1, p.rechazadas.size)
    }

    /** ajustes.json como lo escribía la exportación v1 (sin filtrar nada): {app, version:1, prefs:{clave:{t,v}}}. */
    private fun ajustesV1Crudo(prefs: Map<String, Map<String, Any?>>) =
        MiniJson.write(mapOf("app" to "Kosmofonic", "version" to 1, "prefs" to prefs), indent = true)
    private fun b(v: Boolean) = mapOf("t" to "b", "v" to v)
    private fun s(v: String) = mapOf("t" to "s", "v" to v)

    /** Las claves conocidas + [otras] genéricas + las [locales] indicadas = total de claves del respaldo. */
    private fun clavesV1(locales: List<String>, total: Int): Map<String, Map<String, Any?>> {
        val m = LinkedHashMap<String, Map<String, Any?>>()
        // Las claves que ganaron tipo después entran aquí como genéricas: los totales de estos casos no cambian.
        val despues = setOf("eqOn", "eqPre", "balance", "rgMode", "audioShuffle", "audioRepeatAll", "audioVolumen", "radioAviso", "welcomeVersion", "skinsFavoritos") +
            (0 until 10).map { "eq$it" }
        for ((k, t) in SettingsCodec.TIPOS.filterKeys { it !in despues }) m[k] = when (t) { "b" -> b(true); "f" -> mapOf("t" to "f", "v" to 8.0); "s" -> s("x"); else -> mapOf("t" to "set", "v" to listOf("a")) }
        for (k in locales) m[k] = s("SECRETO-$k")
        var i = 0
        while (m.size < total) { m["extra$i"] = mapOf("t" to "i", "v" to i); i++ }
        return m
    }
    private fun archivos140(): Map<String, ByteArray> {
        val m = LinkedHashMap<String, ByteArray>()
        for (i in 0 until 100) m["playlists/l$i.json"] = listaV1("u$i")
        for (i in 0 until 30) m["skins/s$i.wsz"] = blob(40, i)
        for (i in 0 until 10) m["textures/t$i.png"] = blob(30, i)
        return m
    }
    private fun zipV1(prefs: Map<String, Map<String, Any?>>, extra: List<Pair<String, ByteArray>> = emptyList()) =
        zip(archivos140(), manifiesto = false, ajustesTxt = ajustesV1Crudo(prefs), extra = extra)

    private fun informeDe(f: File, base: File = tmp()): Pair<InformeRestauracion, RestoreEngine.Resumen> {
        val v = validar(f)
        val prefs = FakePrefs(mutableMapOf())
        val eng = nuevoMotor(base, prefs)
        val id = eng.preparar(f, v, ajustesTxtDe(f))
        val r = eng.aplicar(id, v)
        return InformeRestauracion.de(v, r.archivos, r.ajustes) to r
    }

    @Test fun v1_de_37_claves_con_las_4_locales_da_33_ajustes_y_4_omitidos() {
        val (inf, r) = informeDe(zipV1(clavesV1(listOf("bundledSkinsVersion", "failedTracks", "crashSeen", "exitSeen"), 37)))
        assertEquals(33, r.ajustes); assertEquals(140, r.archivos)
        assertEquals(37, inf.ajustesEnRespaldo); assertEquals(33, inf.ajustesAplicados)
        assertEquals(4, inf.total); assertEquals(4, inf.cuantos(TipoOmision.AJUSTE_LOCAL))
    }

    /** La combinación que reproduce EXACTAMENTE lo que mostró la pantalla en EXP 56: 34 ajustes, 140 archivos, 9 ignorados. */
    @Test fun una_combinacion_posible_da_exactamente_34_ajustes_140_archivos_y_9_ignorados() {
        val locales = listOf("bundledSkinsVersion", "crashSeen", "diagEnabled")   // 3 de las claves locales presentes en el zip (no 4)
        val extra = (1..6).map { "otra/archivo$it.bin" to ByteArray(3) }          // 6 entradas fuera de las carpetas de la app
        val (inf, r) = informeDe(zipV1(clavesV1(locales, 37), extra))
        assertEquals(34, r.ajustes); assertEquals(140, r.archivos)
        assertEquals(9, inf.total)
        assertEquals(3, inf.cuantos(TipoOmision.AJUSTE_LOCAL)); assertEquals(0, inf.cuantos(TipoOmision.AJUSTE_RECHAZADO)); assertEquals(6, inf.cuantos(TipoOmision.ARCHIVO))
        // El resumen ya no mezcla las categorías en un solo «9».
        val t = inf.resumen()
        assertTrue(t, t.contains("34 de 37 ajustes") && t.contains("140 archivos"))
        assertTrue(t, t.contains("3 ajustes propios") && t.contains("6 archivos del respaldo fuera"))
        assertFalse(t, t.contains("rechazados"))
    }

    @Test fun un_ajuste_rechazado_y_uno_local_suman_aparte_y_cuadran_con_el_total() {
        val p = clavesV1(listOf("diagX"), 37).toMutableMap()
        p["quality"] = b(true)                         // tipo equivocado (se espera «s»)
        p["clave con espacios"] = s("v")                // nombre no válido
        val (inf, r) = informeDe(zipV1(p))
        assertEquals(1, inf.cuantos(TipoOmision.AJUSTE_LOCAL)); assertEquals(2, inf.cuantos(TipoOmision.AJUSTE_RECHAZADO))
        assertEquals(inf.ajustesEnRespaldo, inf.ajustesAplicados + inf.cuantos(TipoOmision.AJUSTE_LOCAL) + inf.cuantos(TipoOmision.AJUSTE_RECHAZADO))
        assertEquals(r.ajustes, inf.ajustesAplicados)
        val d = inf.detalle()
        assertTrue(d, d.contains("quality — se esperaba") && d.contains("clave con espacios — nombre no válido") && d.contains("diagX — ajuste del diagnóstico"))
    }

    @Test fun cada_entrada_del_zip_cae_en_una_sola_cuenta_en_v1_y_en_v3() {
        val extra = listOf("skins/sub/a.png" to ByteArray(2), "suelto.txt" to ByteArray(2), "raro/b.bin" to ByteArray(2))
        for (conManifiesto in listOf(false, true)) {
            val f = zip(archivos140(), manifiesto = conManifiesto, ajustesTxt = ajustesV1Crudo(clavesV1(emptyList(), 20)), extra = if (conManifiesto) emptyList() else extra)
            val v = validar(f); val inf = InformeRestauracion.de(v, v.entradas.size, v.ajustes.valores.size)
            val entradasReales = java.util.zip.ZipFile(f).use { z -> z.entries().toList().count { !it.isDirectory } }
            assertEquals("manifiesto=$conManifiesto", entradasReales, inf.entradasEnZip)
            assertEquals(inf.entradasEnZip, inf.archivosRestaurados + inf.cuantos(TipoOmision.ARCHIVO) + 1 + (if (conManifiesto) 1 else 0))
        }
    }

    @Test fun el_detalle_nunca_muestra_valores_de_ajustes_ni_contenido() {
        val p = clavesV1(listOf("diagSecreto", "failedTracks"), 20).toMutableMap()
        p["quality"] = mapOf("t" to "b", "v" to true)
        p["shuffle"] = s("VALOR-PRIVADO-9981")
        val (inf, _) = informeDe(zipV1(p, listOf("otra/foto-privada.jpg" to "CONTENIDO-SECRETO".toByteArray())))
        val todo = inf.resumen() + inf.detalle()
        assertFalse(todo, todo.contains("SECRETO-diagSecreto") || todo.contains("VALOR-PRIVADO") || todo.contains("CONTENIDO-SECRETO"))
        assertTrue(todo, todo.contains("otra/foto-privada.jpg") && todo.contains("shuffle"))     // sí el nombre y el motivo
    }

    @Test fun nombres_hostiles_se_limpian_y_se_acotan_en_el_detalle() {
        val largo = "x".repeat(300)
        val p = clavesV1(emptyList(), 20).toMutableMap()
        p["mala\nclave"] = s("v")                       // salto de línea dentro del nombre
        val (inf, _) = informeDe(zipV1(p, listOf("raro/$largo.bin" to ByteArray(1))))
        val d = inf.detalle()
        assertFalse(d, d.contains("mala\nclave"))        // el salto de línea no llega al diálogo
        assertTrue(d, d.lines().all { it.length < 260 })
        assertTrue(d, d.contains("…"))
    }

    @Test fun con_muchos_omitidos_el_detalle_se_acota_pero_la_cuenta_sigue_exacta() {
        val extra = (1..200).map { "otra/f$it.bin" to ByteArray(1) }
        val (inf, _) = informeDe(zipV1(clavesV1(emptyList(), 20), extra))
        assertEquals(200, inf.total)
        assertTrue(inf.resumen().contains("200 archivos del respaldo fuera"))
        val d = inf.detalle()
        assertEquals(InformeRestauracion.MAX_DETALLE, d.lines().count { it.startsWith("• ") })
        assertTrue(d, d.contains("y ${200 - InformeRestauracion.MAX_DETALLE} más"))
    }

    @Test fun sin_omitidos_el_resumen_no_inventa_advertencias() {
        val (inf, _) = informeDe(zipV1(clavesV1(emptyList(), 20)))
        assertEquals(0, inf.total)
        assertFalse(inf.resumen().contains("No se restauraron")); assertEquals("No se omitió nada.", inf.detalle())
        assertTrue(inf.resumen().contains("20 de 20 ajustes"))
    }

    @Test fun los_motivos_de_archivo_distinguen_suelto_carpeta_ajena_y_subcarpeta() {
        val (inf, _) = informeDe(zipV1(clavesV1(emptyList(), 20), listOf("leeme.txt" to ByteArray(1), "otra/x.bin" to ByteArray(1), "skins/sub/y.wsz" to ByteArray(1))))
        val m = inf.omitidos.filter { it.tipo == TipoOmision.ARCHIVO }.associate { it.nombre to it.motivo }
        assertTrue(m["leeme.txt"]!!.contains("suelto")); assertTrue(m["otra/x.bin"]!!.contains("no restaura")); assertTrue(m["skins/sub/y.wsz"]!!.contains("subcarpeta"))
    }

    @Test fun lo_restaurado_coincide_con_la_cuenta_y_las_claves_locales_no_entran() {
        val base = tmp(); val prefs = FakePrefs(mutableMapOf())
        val f = zipV1(clavesV1(listOf("diagA", "bundledSkinsVersion"), 37))
        val r = restaurar(base, prefs, f)
        assertEquals(35, r.ajustes); assertEquals(35, prefs.datos.size)
        assertFalse(prefs.datos.containsKey("diagA") || prefs.datos.containsKey("bundledSkinsVersion"))
        assertEquals(140, arbol(base).size)
    }

    // ================================================================= Playlists independientes y respaldos

    @Test fun una_playlist_vacia_y_otra_con_repetidas_viajan_por_el_respaldo_y_no_pisan_las_existentes() {
        val origen = tmp(); val rOrigen = PlaylistRepo(File(origen, "playlists"))
        rOrigen.crear("Vacía"); rOrigen.crear("Mix"); rOrigen.save("Mix", listOf("a", "b", "a", "c"))
        val archivos = rOrigen.files().associate { "playlists/${it.name}" to it.readBytes() }
        val base = montarInstalacion(); val propiaAntes = File(base, "playlists/propia.json").readBytes()
        val r = restaurar(base, FakePrefs(mutableMapOf()), zip(archivos))
        assertEquals(2, r.archivos)
        val repo = PlaylistRepo(File(base, "playlists"))
        assertEquals(listOf("comun", "Mix", "propia", "Vacía"), repo.names())          // «propia» y «comun» (de la instalación) siguen ahí
        assertEquals(listOf("a", "b", "a", "c"), repo.load("Mix")!!.uris)               // la repetida intencional se conserva
        assertTrue(repo.load("Vacía")!!.uris.isEmpty())
        org.junit.Assert.assertArrayEquals(propiaAntes, File(base, "playlists/propia.json").readBytes())
    }

    @Test fun un_respaldo_v1_con_una_lista_de_formato_antiguo_se_restaura_y_se_puede_editar_en_el_mismo_archivo() {
        val base = montarInstalacion()
        val vieja = """{"uris":["x","y"],"index":0,"position":0}""".toByteArray()
        restaurar(base, FakePrefs(mutableMapOf()), zip(mapOf("playlists/antigua.json" to vieja), manifiesto = false))
        val repo = PlaylistRepo(File(base, "playlists"))
        assertTrue("antigua" in repo.names()); assertEquals(listOf("x", "y"), repo.load("antigua")!!.uris)
        val e = PlaylistEditor(repo.load("antigua")!!.uris); e.anadir(listOf("x"), Repetidas.CONSERVAR); repo.save("antigua", e.uris)
        assertEquals(listOf("x", "y", "x"), PlaylistRepo(File(base, "playlists")).load("antigua")!!.uris)
        assertEquals(1, File(base, "playlists").listFiles()!!.count { it.name.startsWith("antigua") && it.name.endsWith(".json") })
    }
}
