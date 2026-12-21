package mx.isma.winampbolsillo

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Playlists independientes de la cola: creación, edición, persistencia, repetidas y conservación de la cola (JVM puro). */
class PlaylistEditorTest {
    private val tmps = ArrayList<File>()
    @After fun limpiar() { tmps.forEach { it.deleteRecursively() }; ColaGuard.reiniciar() }
    private fun carpeta(): File = Files.createTempDirectory("pl").toFile().also { tmps.add(it) }
    private fun repo(d: File = carpeta()) = PlaylistRepo(d)
    private fun u(n: Int) = "content://media/external/audio/media/$n"
    private fun ed(vararg n: Int) = PlaylistEditor(n.map { u(it) })
    private fun lista(vararg n: Int) = n.map { u(it) }

    // ------------------------------------------------------------------ editor (sesión de edición)

    @Test fun anadir_va_al_final_y_conserva_el_orden_elegido() {
        val e = ed(1, 2)
        val r = e.anadir(lista(9, 5, 7), Repetidas.CONSERVAR)
        assertEquals(3, r.anadidas); assertEquals(0, r.omitidas)
        assertEquals(lista(1, 2, 9, 5, 7), e.uris)
    }

    @Test fun anadir_en_una_posicion_y_posicion_fuera_de_rango_se_acota() {
        val e = ed(1, 2, 3)
        e.anadir(lista(8), Repetidas.CONSERVAR, posicion = 1)
        assertEquals(lista(1, 8, 2, 3), e.uris)
        e.anadir(lista(9), Repetidas.CONSERVAR, posicion = 99)
        assertEquals(lista(1, 8, 2, 3, 9), e.uris)
        e.anadir(lista(7), Repetidas.CONSERVAR, posicion = -4)
        assertEquals(lista(7, 1, 8, 2, 3, 9), e.uris)
    }

    @Test fun una_repetida_intencional_se_conserva_y_se_puede_omitir_si_la_persona_lo_decide() {
        val e = ed(1, 2)
        assertEquals(1, e.yaEstan(lista(2, 3)))
        val conservar = e.anadir(lista(2, 3), Repetidas.CONSERVAR)
        assertEquals(2, conservar.anadidas); assertEquals(lista(1, 2, 2, 3), e.uris)           // la 2 queda dos veces
        val omitir = e.anadir(lista(1, 4), Repetidas.OMITIR)
        assertEquals(1, omitir.anadidas); assertEquals(1, omitir.omitidas); assertEquals(lista(1, 2, 2, 3, 4), e.uris)
    }

    @Test fun dentro_de_una_misma_seleccion_una_cancion_no_se_duplica() {
        val e = ed()
        val r = e.anadir(lista(5, 5, 6, 5), Repetidas.CONSERVAR)
        assertEquals(2, r.anadidas); assertEquals(lista(5, 6), e.uris)
    }

    @Test fun entradas_vacias_o_enormes_se_ignoran() {
        val e = ed(1)
        val r = e.anadir(listOf("", "x".repeat(PlaylistEditor.MAX_URI + 1), u(2)), Repetidas.CONSERVAR)
        assertEquals(1, r.anadidas); assertEquals(lista(1, 2), e.uris)
    }

    @Test fun pasar_del_limite_falla_y_deja_la_lista_como_estaba() {
        val e = PlaylistEditor((1..PlaylistCodec.MAX_PISTAS).map { "u$it" })
        try { e.anadir(listOf("extra"), Repetidas.CONSERVAR); throw AssertionError("debió fallar") } catch (x: BackupException) { assertEquals("lista", x.codigo) }
        assertEquals(PlaylistCodec.MAX_PISTAS, e.size); assertFalse(e.puedeDeshacer)
    }

    @Test fun quitar_por_posicion_con_repetidas_solo_quita_la_elegida() {
        val e = ed(1, 2, 2, 3, 2)
        assertEquals(1, e.quitar(setOf(2)))
        assertEquals(lista(1, 2, 3, 2), e.uris)
        assertEquals(2, e.quitar(setOf(0, 3, 99, -1)))
        assertEquals(lista(2, 3), e.uris)
        assertEquals(0, e.quitar(setOf(50))); assertEquals(0, e.quitar(emptySet()))
    }

    @Test fun mover_reordena_hacia_adelante_y_hacia_atras() {
        val e = ed(1, 2, 3, 4)
        assertTrue(e.mover(0, 2)); assertEquals(lista(2, 3, 1, 4), e.uris)
        assertTrue(e.mover(3, 0)); assertEquals(lista(4, 2, 3, 1), e.uris)
        assertFalse(e.mover(1, 1)); assertFalse(e.mover(-1, 2)); assertFalse(e.mover(0, 4))
        assertEquals(lista(4, 2, 3, 1), e.uris)
    }

    @Test fun mover_con_repetidas_no_las_confunde() {
        val e = ed(7, 1, 7, 2)
        e.mover(2, 0)
        assertEquals(lista(7, 7, 1, 2), e.uris)
        e.mover(0, 3); assertEquals(lista(7, 1, 2, 7), e.uris)
    }

    @Test fun deshacer_y_rehacer_recorren_los_cambios_y_un_cambio_nuevo_borra_el_rehacer() {
        val e = ed(1, 2, 3)
        e.quitar(setOf(0)); e.anadir(lista(9), Repetidas.CONSERVAR)
        assertEquals(lista(2, 3, 9), e.uris)
        assertTrue(e.deshacer()); assertEquals(lista(2, 3), e.uris)
        assertTrue(e.deshacer()); assertEquals(lista(1, 2, 3), e.uris)
        assertFalse(e.deshacer())
        assertTrue(e.rehacer()); assertEquals(lista(2, 3), e.uris)
        e.mover(0, 1)                                                      // cambio nuevo
        assertFalse(e.puedeRehacer)
    }

    @Test fun el_historial_esta_acotado() {
        val e = ed()
        for (i in 1..PlaylistEditor.MAX_HISTORIAL + 20) e.anadir(lista(i), Repetidas.CONSERVAR)
        var n = 0; while (e.deshacer()) n++
        assertEquals(PlaylistEditor.MAX_HISTORIAL, n)
    }

    // ------------------------------------------------------------------ creación y validación de nombres

    @Test fun crear_una_playlist_vacia_con_nombre_persiste_y_se_ve_desde_otra_instancia() {
        val d = carpeta()
        assertNull(repo(d).crear("  Para correr  "))
        val otra = repo(d)                                                 // instancia nueva = «reabrir la app»
        assertEquals(listOf("Para correr"), otra.names())
        val l = otra.load("Para correr")!!
        assertTrue(l.uris.isEmpty()); assertEquals(0, l.index)
    }

    @Test fun crear_rechaza_nombres_vacios_largos_con_control_o_repetidos_y_no_pisa_la_existente() {
        val r = repo()
        r.crear("Rock"); r.save("Rock", lista(1, 2, 3))
        assertNotNull(r.crear("   ")); assertNotNull(r.crear("x".repeat(PlaylistRepo.MAX_NOMBRE + 1))); assertNotNull(r.crear("a\nb"))
        assertNotNull(r.crear("rock")); assertNotNull(r.crear("ROCK "))   // mismo nombre sin distinguir mayúsculas
        assertEquals(lista(1, 2, 3), r.load("Rock")!!.uris)               // la existente quedó intacta
        assertEquals(listOf("Rock"), r.names())
    }

    @Test fun nombres_que_solo_difieren_en_caracteres_prohibidos_son_playlists_distintas() {
        val r = repo()
        assertNull(r.crear("a/b")); assertNull(r.crear("a:b"))
        r.save("a/b", lista(1)); r.save("a:b", lista(2))
        assertEquals(lista(1), r.load("a/b")!!.uris); assertEquals(lista(2), r.load("a:b")!!.uris)
        assertEquals(2, r.files().size)
    }

    // ------------------------------------------------------------------ edición persistente

    @Test fun editar_y_guardar_persiste_orden_y_repetidas() {
        val d = carpeta(); val r = repo(d); r.crear("Mix")
        val e = PlaylistEditor(r.load("Mix")!!.uris)
        e.anadir(lista(1, 2, 3), Repetidas.CONSERVAR); r.save("Mix", e.uris)
        e.anadir(lista(2), Repetidas.CONSERVAR); r.save("Mix", e.uris)     // repetida intencional
        e.mover(3, 0); r.save("Mix", e.uris)
        e.quitar(setOf(2)); r.save("Mix", e.uris)
        assertEquals(lista(2, 1, 3), repo(d).load("Mix")!!.uris)
        assertEquals(1, repo(d).files().size)                               // siempre el mismo archivo
    }

    @Test fun guardar_conserva_los_datos_de_reconocimiento_y_los_campos_desconocidos() {
        val d = carpeta(); val r = repo(d)
        val doc = PlaylistDoc("L", lista(1, 2), 0, 0, listOf(TrackMeta(u(1), nombre = "a.mp3", bytes = 10, huella = "H1"), TrackMeta(u(2), nombre = "b.mp3")), mapOf("futuro" to "x"))
        File(d, "L.json").writeText(PlaylistCodec.write(doc))
        r.save("L", lista(2, 1, 1, 3))                                     // reordenar + repetir + añadir una nueva
        val f = AtomicFiles.read(File(d, "L.json")) { PlaylistCodec.parse(it) }!!.valor
        assertEquals(lista(2, 1, 1, 3), f.uris)
        assertEquals("H1", f.pistas!![1].huella); assertEquals("H1", f.pistas!![2].huella)     // las dos copias de la 1
        assertEquals("b.mp3", f.pistas!![0].nombre); assertNull(f.pistas!![3].nombre)
        assertEquals("x", f.extra["futuro"])
    }

    @Test fun una_playlist_se_puede_dejar_vacia_y_sigue_existiendo() {
        val r = repo(); r.crear("X"); r.save("X", lista(1, 2))
        val e = PlaylistEditor(r.load("X")!!.uris); e.quitar(setOf(0, 1)); r.save("X", e.uris)
        assertTrue(r.load("X")!!.uris.isEmpty()); assertEquals(listOf("X"), r.names())
    }

    @Test fun renombrar_cambia_el_nombre_sin_perder_canciones_y_rechaza_repetidos() {
        val d = carpeta(); val r = repo(d)
        r.crear("Uno"); r.crear("Dos"); r.save("Uno", lista(4, 5, 4))
        assertNotNull(r.renombrar("Uno", "dos"))                            // ya existe (sin distinguir mayúsculas)
        assertNull(r.renombrar("Uno", "Tres"))
        assertEquals(listOf("Dos", "Tres"), repo(d).names())
        assertEquals(lista(4, 5, 4), repo(d).load("Tres")!!.uris)
        assertNull(repo(d).load("Uno"))
        assertNull(r.renombrar("Tres", "TRES"))                             // cambiar solo mayúsculas es válido
        assertEquals(listOf("Dos", "TRES"), repo(d).names())
        assertNotNull(r.renombrar("No existe", "Otro"))
    }

    @Test fun borrar_quita_la_playlist_y_su_copia_y_no_toca_las_demas() {
        val d = carpeta(); val r = repo(d); r.crear("A"); r.crear("B"); r.save("A", lista(1)); r.save("A", lista(1, 2))
        r.borrar("A")
        assertEquals(listOf("B"), repo(d).names()); assertNull(repo(d).load("A"))
        assertFalse(d.listFiles()!!.any { it.name.startsWith("A") })
    }

    @Test fun un_archivo_principal_danado_se_recupera_de_la_copia_al_cargar() {
        val d = carpeta(); val r = repo(d); r.crear("Z"); r.save("Z", lista(1, 2)); r.save("Z", lista(1, 2, 3))
        File(d, "Z.json").writeText("{ esto no es json")
        assertEquals(lista(1, 2), r.load("Z")!!.uris)                       // la copia .bak (la versión anterior)
    }

    // ------------------------------------------------------------------ compatibilidad con lo que ya existe

    @Test fun una_lista_antigua_sin_nombre_ni_pistas_se_ve_se_carga_y_se_edita_en_el_mismo_archivo() {
        val d = carpeta()
        File(d, "vieja.json").writeText("""{"uris":["a","b"],"index":1,"position":500}""")
        val r = repo(d)
        assertEquals(listOf("vieja"), r.names())
        val l = r.load("vieja")!!; assertEquals(listOf("a", "b"), l.uris); assertEquals(1, l.index)
        r.save("vieja", listOf("b", "a", "a"))
        assertEquals(1, d.listFiles()!!.count { it.name.endsWith(".json") })
        assertEquals(listOf("b", "a", "a"), repo(d).load("vieja")!!.uris)
        assertEquals(listOf("vieja"), repo(d).names())
    }

    @Test fun el_formato_escrito_sigue_siendo_legible_por_versiones_anteriores() {
        val d = carpeta(); val r = repo(d); r.crear("N"); r.save("N", lista(1, 1, 2))
        val o = MiniJson.obj(File(d, "N.json").readText())
        assertEquals(listOf(u(1), u(1), u(2)), o["uris"]); assertNotNull(o["index"]); assertNotNull(o["position"])   // lo que lee el código v1
    }

    // ------------------------------------------------------------------ conservación de la cola

    @Test fun crear_editar_renombrar_y_borrar_no_tocan_la_cola_en_curso() {
        val d = carpeta()
        val cola = File(d, PlaylistRepo.CURRENT)
        cola.writeText("""{"uris":["cola1","cola2"],"index":1,"position":12345}""")
        val antes = cola.readBytes(); val mod = cola.lastModified()
        val r = repo(d)
        r.crear("P"); r.save("P", lista(1, 2, 3)); r.renombrar("P", "Q"); r.save("Q", lista(3, 2, 1)); r.borrar("Q")
        assertArrayEquals(antes, cola.readBytes()); assertEquals(mod, cola.lastModified())
        assertTrue(r.names().isEmpty())                                      // la cola no se ve como playlist
        assertTrue(r.files().none { it.name == PlaylistRepo.CURRENT })        // ni entra por error en respaldos de listas
    }

    @Test fun el_editor_nunca_toca_la_cola_ni_depende_de_ella() {
        val d = carpeta(); File(d, PlaylistRepo.CURRENT).writeText("""{"uris":["x"],"index":0,"position":0}""")
        val e = PlaylistEditor(emptyList()); e.anadir(lista(1, 2), Repetidas.CONSERVAR); e.mover(0, 1); e.deshacer()
        assertEquals("""{"uris":["x"],"index":0,"position":0}""", File(d, PlaylistRepo.CURRENT).readText())
    }

    @Test fun durante_una_restauracion_la_compuerta_impide_guardar_y_el_archivo_queda_intacto() {
        val d = carpeta(); val r = repo(d); r.crear("G"); r.save("G", lista(1))
        ColaGuard.congelar { }                                              // restauración terminada, a la espera de recargar la cola
        val escribio = ColaGuard.intentarEscribir { r.save("G", lista(1, 2, 3)) }
        assertFalse(escribio); assertEquals(lista(1), r.load("G")!!.uris)
        ColaGuard.liberar()
        assertTrue(ColaGuard.intentarEscribir { r.save("G", lista(1, 2, 3)) }); assertEquals(lista(1, 2, 3), r.load("G")!!.uris)
    }

    // ------------------------------------------------------------------ portadas: memoria

    @Test fun el_muestreo_reduce_sin_bajar_del_tamano_pedido() {
        assertEquals(1, CoverMath.muestreo(100, 100, 88))
        assertEquals(8, CoverMath.muestreo(1000, 1200, 88))
        assertEquals(32, CoverMath.muestreo(3000, 3000, 88))   // 3000/32 = 93 >= 88; 3000/64 = 46 < 88
        assertEquals(1, CoverMath.muestreo(0, 10, 88)); assertEquals(1, CoverMath.muestreo(500, 500, 0))
    }

    @Test fun la_cache_de_miniaturas_tiene_un_presupuesto_acotado() {
        assertEquals(2 * 1024 * 1024, CoverMath.presupuestoBytes(16L * 1024 * 1024))
        assertEquals(8 * 1024 * 1024, CoverMath.presupuestoBytes(1024L * 1024 * 1024))
        assertEquals(4 * 1024 * 1024, CoverMath.presupuestoBytes(64L * 1024 * 1024))
    }

    // ------------------------------------------------------------------ guardar la cola: no sobrescribir por accidente (punto 2)

    @Test fun existente_devuelve_el_nombre_canonico_sin_distinguir_mayusculas() {
        val r = repo(); r.crear("Rock")
        assertEquals("Rock", r.existente("rock"))
        assertEquals("Rock", r.existente("  ROCK "))
        assertNull(r.existente("Pop"))
        assertTrue(r.existe("rOcK")); assertFalse(r.existe("pop"))
    }

    @Test fun guardar_con_otra_capitalizacion_sobrescribe_la_misma_y_no_crea_duplicado() {
        val d = carpeta(); val r = repo(d)
        r.crear("Rock"); r.save("Rock", lista(1, 2, 3))
        r.save("rock", lista(9))                                            // mismo nombre, otra capitalización
        val repo2 = repo(d)
        assertEquals(listOf("Rock"), repo2.names())                        // sigue habiendo UNA sola playlist
        assertEquals(lista(9), repo2.load("Rock")!!.uris)                  // y quedó reemplazada
        assertEquals(1, d.listFiles()!!.count { it.name.endsWith(".json") })
    }

    @Test fun sobrescribir_conserva_el_nombre_guardado_anterior() {
        val d = carpeta(); val r = repo(d)
        r.crear("Fiesta"); r.save("Fiesta", lista(1))
        r.save("FIESTA", lista(2, 3))                                       // teclear otra capitalización NO renombra
        assertEquals(listOf("Fiesta"), repo(d).names())
        assertEquals(lista(2, 3), repo(d).load("FIESTA")!!.uris)
    }

    @Test fun guardar_un_nombre_que_no_existe_crea_una_playlist_aparte() {
        val d = carpeta(); val r = repo(d)
        r.crear("Rock"); r.save("Rock", lista(1))
        assertNull(r.existente("Jazz"))
        r.save("Jazz", lista(2, 2))                                         // repetida intencional en una lista nueva
        assertEquals(listOf("Jazz", "Rock"), repo(d).names())
        assertEquals(lista(2, 2), repo(d).load("Jazz")!!.uris)
        assertEquals(lista(1), repo(d).load("Rock")!!.uris)
    }

    @Test fun una_lista_antigua_se_detecta_como_existente_y_se_sobrescribe_en_su_archivo() {
        val d = carpeta()
        File(d, "vieja.json").writeText("""{"uris":["a","b"],"index":0,"position":0}""")
        val r = repo(d)
        assertEquals("vieja", r.existente("VIEJA"))                         // se reconoce aunque no guarde nombre dentro
        r.save("vieja", lista(5, 6, 5))
        assertEquals(1, d.listFiles()!!.count { it.name.endsWith(".json") })
        assertEquals(lista(5, 6, 5), repo(d).load("vieja")!!.uris)
    }

    @Test fun el_muestreo_y_el_presupuesto_cubren_la_lista_de_la_cola_igual_que_el_editor() {
        // Misma matemática de portadas para PlaylistPanel y el editor (una sola implementación).
        assertEquals(1, CoverMath.muestreo(60, 60, 68))
        assertTrue(CoverMath.presupuestoBytes(Runtime.getRuntime().maxMemory()) in (2 * 1024 * 1024)..(8 * 1024 * 1024))
    }

    // ------------------------------------------------------------------ coordinación de guardado (lógica pura del editor)
    // Modela: no confirmar «guardado» hasta que la escritura termina bien, y no reproducir cambios que fallaron sin avisar.
    // Las partes de Android (hilos, Toast, diálogo, releer disco) NO se prueban aquí; se verifican a mano en EXP.

    @Test fun un_cambio_se_confirma_solo_cuando_su_guardado_termina_bien() {
        val c = CoordinadorGuardado()
        val g = c.editar()
        assertFalse(c.sincronizada())                      // editado pero aún no guardado
        assertTrue(c.guardadoOk(g))                        // su guardado es el más reciente → se confirma
        assertTrue(c.sincronizada())
    }

    @Test fun cambios_rapidos_consecutivos_solo_confirman_el_ultimo() {
        val c = CoordinadorGuardado()
        val g1 = c.editar(); val g2 = c.editar()
        assertFalse(c.guardadoOk(g1))                      // ya hay uno más nuevo: no se confirma el intermedio
        assertFalse(c.sincronizada())                      // todavía falta el último
        assertTrue(c.guardadoOk(g2))                       // el último sí confirma
        assertTrue(c.sincronizada())
    }

    @Test fun un_fallo_bloquea_la_edicion_y_no_queda_sincronizada_hasta_recuperar() {
        val c = CoordinadorGuardado()
        c.editar()
        assertTrue(c.guardadoFallo())                      // esta llamada inicia la recuperación
        assertFalse(c.editable()); assertTrue(c.recuperando); assertFalse(c.sincronizada())
        assertFalse(c.guardadoFallo())                     // un segundo fallo en vuelo no reinicia la recuperación
        c.recuperado()
        assertTrue(c.editable()); assertFalse(c.recuperando); assertTrue(c.sincronizada())
    }

    @Test fun reproducir_tras_un_fallo_no_esta_sincronizada_mientras_no_se_recupere() {
        val c = CoordinadorGuardado()
        c.editar(); c.guardadoFallo()
        assertFalse(c.sincronizada())                      // reproducir debe avisar y pedir decisión
        c.recuperado()
        assertTrue(c.sincronizada())                       // ya con la versión del disco: reproducir directo
    }

    @Test fun si_la_relectura_de_recuperacion_falla_sigue_sin_sincronizar_pero_se_puede_editar() {
        val c = CoordinadorGuardado()
        c.editar(); c.guardadoFallo(); c.recuperacionFallo()
        assertFalse(c.recuperando); assertTrue(c.editable()); assertFalse(c.sincronizada())
    }

    @Test fun un_guardado_que_llega_tarde_durante_la_recuperacion_no_confirma() {
        val c = CoordinadorGuardado()
        val g1 = c.editar(); val g2 = c.editar()           // dos guardados ya encolados
        c.guardadoFallo()                                  // el primero falla y entra en recuperación
        assertFalse(c.guardadoOk(g2))                      // el segundo llega bien pero NO se confirma durante la recuperación
        assertFalse(c.sincronizada())                      // aunque los números coincidan, recuperando ⇒ NO sincronizada (reproducir avisa)
        c.recuperado(); assertTrue(c.sincronizada())
    }

    @Test fun reiniciar_deja_una_linea_base_sincronizada() {
        val c = CoordinadorGuardado()
        c.editar(); c.editar()
        c.reiniciar()
        assertTrue(c.sincronizada()); assertTrue(c.editable()); assertEquals(0L, c.ultimaEdicion); assertEquals(0L, c.ultimoGuardado)
    }
}
