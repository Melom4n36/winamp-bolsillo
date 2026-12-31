package mx.isma.winampbolsillo

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Conservar los datos para reconocer canciones en playlists y cola. Lógica pura en la JVM: la consulta a Android se
 * SUSTITUYE por una función. NO prueban MediaStore, SAF, PlaybackService, las pantallas ni la fluidez en el teléfono.
 */
class ReconocimientoTest {
    private val base: File = Files.createTempDirectory("rec").toFile()
    private val dir = File(base, "playlists").apply { mkdirs() }
    private val repo = PlaylistRepo(dir, base)

    @After fun limpiar() { ColaGuard.liberar(); base.deleteRecursively() }

    private fun uri(n: Int) = "content://media/external/audio/media/$n"
    private fun vivo(u: String): TrackMeta {
        val n = u.substringAfterLast('/')
        return TrackMeta(u, "c$n.mp3", 1000L + n.toLong(), 200_000L, "Título $n", "Artista $n")
    }
    private fun completo(u: String, huella: String? = null, titulo: String? = null) =
        vivo(u).let { it.copy(huella = huella, titulo = titulo ?: it.titulo) }
    private fun pistas(archivo: String) = repo.documento(archivo)!!.let { d -> d.uris.indices.map { PlaylistCodec.metaAt(d, it) } }
    private fun completar(consultar: (String) -> TrackMeta? = ::vivo, tanda: Int = 100) = CompletarReconocimiento(dir, consultar, tanda = tanda)

    private fun crearAntigua(nombre: String, uris: List<String>) { repo.crearNueva(nombre, uris) }
    private fun cola(uris: List<String>, index: Int = 0, pos: Long = 0) = ContenidoCola.guardar(dir, base, uris, index, pos)

    // ---------------------------------------------------------------- 1. lista nueva

    @Test fun una_lista_nueva_desde_biblioteca_queda_con_los_datos_disponibles_y_sin_huella_nueva() {
        repo.crear("Nueva")
        val e = PlaylistEditor(emptyList()); e.anadir(listOf(uri(1), uri(2)), Repetidas.CONSERVAR)
        assertTrue(repo.guardarEntradas("Nueva", emptyList(), e.pistas, MemoriaReconocimiento()))
        val r = completar().archivo("Nueva.json")
        assertEquals(EstadoCompletado.HECHO, r.estado); assertEquals(2, r.completadas)
        assertEquals(listOf(uri(1), uri(2)), repo.load("Nueva")!!.uris)
        assertEquals(listOf(vivo(uri(1)), vivo(uri(2))), pistas("Nueva.json"))
        assertTrue(pistas("Nueva.json").all { it.huella == null })
    }

    // ---------------------------------------------------------------- 2. mover, quitar, deshacer, rehacer, renombrar

    @Test fun quitar_deshacer_rehacer_y_mover_conservan_cada_posicion_aunque_haya_repetidas() {
        val a1 = completo(uri(1), "h1", "Primera copia"); val b = completo(uri(2), "h2"); val a2 = completo(uri(1), "h1", "Segunda copia")
        repo.crearNueva("L", listOf(a1.uri, b.uri, a2.uri), listOf(a1, b, a2))
        val c = repo.load("L")!!
        val e = PlaylistEditor(c.uris, c.pistas); val memoria = MemoriaReconocimiento(); var disco = e.uris
        fun guardar() { assertTrue(repo.guardarEntradas("L", disco, e.pistas, memoria)); disco = e.uris }

        e.quitar(setOf(0)); guardar(); assertEquals(listOf(b, a2), pistas("L.json"))
        e.deshacer(); guardar(); assertEquals(listOf(a1, b, a2), pistas("L.json"))
        e.rehacer(); guardar(); assertEquals(listOf(b, a2), pistas("L.json"))
        e.deshacer(); guardar()
        e.mover(2, 0); guardar(); assertEquals(listOf(a2, a1, b), pistas("L.json"))
        e.quitar(setOf(1)); e.quitar(setOf(1)); guardar(); assertEquals(listOf(a2), pistas("L.json"))
        e.deshacer(); e.deshacer(); guardar(); assertEquals(listOf(a2, a1, b), pistas("L.json"))
        repo.renombrar("L", "Otra"); assertEquals(listOf(a2, a1, b), pistas("L.json"))
    }

    @Test fun los_datos_que_llegan_con_el_editor_abierto_sobreviven_a_quitar_y_deshacer() {
        crearAntigua("L", listOf(uri(1), uri(2)))
        val c = repo.load("L")!!
        val e = PlaylistEditor(c.uris, c.pistas); val memoria = MemoriaReconocimiento(); var disco = e.uris
        completar().archivo("L.json")                                     // se anotan DESPUÉS de abrir el editor
        e.quitar(setOf(0)); assertTrue(repo.guardarEntradas("L", disco, e.pistas, memoria)); disco = e.uris
        e.deshacer(); assertTrue(repo.guardarEntradas("L", disco, e.pistas, memoria))
        assertEquals(listOf(vivo(uri(1)), vivo(uri(2))), pistas("L.json"))
    }

    // ---------------------------------------------------------------- 3. entrada inaccesible

    @Test fun una_entrada_inaccesible_conserva_su_identidad_y_ofrece_candidatas_sin_sustituir() {
        crearAntigua("L", listOf(uri(1))); completar().archivo("L.json")
        completar({ null }).archivo("L.json")                             // ya no abre: no se borra nada
        assertEquals(listOf(vivo(uri(1))), pistas("L.json"))
        val carpeta = mapOf("c1.mp3" to listOf(Candidate("content://tree/x/c1", "c1.mp3", 1001L)))
        val plan = Reconectar.planificar("L.json", repo.documento("L.json")!!, carpeta, legible = { false },
            contradice = { _, _ -> false }, huella = { null }, nombreDe = { it.substringAfterLast('/') })
        val p = plan.pendientes.single()
        assertEquals("c1.mp3", p.nombre); assertEquals("content://tree/x/c1", p.candidatas.single().uri)
        assertEquals(listOf(uri(1)), repo.load("L")!!.uris)
    }

    @Test fun si_hoy_hay_otro_archivo_detras_de_la_direccion_no_se_pisa_ni_se_mezcla_lo_guardado() {
        val guardado = TrackMeta(uri(1), "original.mp3", null)            // dato parcial: solo el nombre
        repo.crearNueva("L", listOf(uri(1)), listOf(guardado))
        val r = completar().archivo("L.json")                             // hoy se llama c1.mp3
        assertEquals(0, r.completadas); assertEquals(listOf(guardado), pistas("L.json"))
    }

    @Test fun dos_listas_que_recuerdan_cosas_distintas_de_una_direccion_no_contagian_a_una_tercera() {
        repo.crearNueva("A", listOf(uri(9)), listOf(TrackMeta(uri(9), "uno.mp3", 1L)))
        repo.crearNueva("B", listOf(uri(9)), listOf(TrackMeta(uri(9), "dos.mp3", 2L)))
        crearAntigua("C", listOf(uri(9)))
        completar({ null }).archivo("C.json")
        assertNull(pistas("C.json")[0].nombre)
    }

    @Test fun las_entradas_m3u_sin_localizar_no_se_consultan() {
        val m3u = "kosmofonic-m3u://ruta/x.mp3"
        repo.crearNueva("L", listOf(m3u), listOf(TrackMeta(m3u, "x.mp3")))
        var preguntas = 0
        completar({ preguntas++; vivo(it) }).archivo("L.json")
        assertEquals(0, preguntas)
    }

    // ---------------------------------------------------------------- 4. cola

    @Test fun la_cola_conserva_datos_indice_y_posicion_al_guardar_y_releer() {
        assertTrue(cola(listOf(uri(1), uri(2)), 1, 4200))
        completar().archivo(PlaylistRepo.CURRENT)
        var d = repo.documento(PlaylistRepo.CURRENT)!!
        assertEquals(1, d.index); assertEquals(4200L, d.positionMs); assertEquals(listOf(uri(1), uri(2)), d.uris)
        assertFalse(cola(d.uris, 0, 10))                                  // recrear el servicio: nada que volver a preguntar
        assertEquals(listOf(vivo(uri(1)), vivo(uri(2))), pistas(PlaylistRepo.CURRENT))
        cola(listOf(uri(2), uri(1), uri(2)), 2, 7)                        // reordenar y repetir
        assertEquals(listOf(vivo(uri(2)), vivo(uri(1)), vivo(uri(2))), pistas(PlaylistRepo.CURRENT))
        d = repo.documento(PlaylistRepo.CURRENT)!!; assertEquals(2, d.index); assertEquals(7L, d.positionMs)
    }

    @Test fun una_cola_antigua_sin_datos_se_lee_y_una_cancion_rota_toma_lo_que_sabe_la_playlist() {
        File(dir, PlaylistRepo.CURRENT).writeText("""{"uris":["${uri(1)}"],"index":0,"position":5}""")
        repo.crearNueva("L", listOf(uri(1)), listOf(vivo(uri(1))))
        completar({ null }).archivo(PlaylistRepo.CURRENT)
        assertEquals(vivo(uri(1)), pistas(PlaylistRepo.CURRENT)[0])
        assertEquals(5L, repo.documento(PlaylistRepo.CURRENT)!!.positionMs)
    }

    @Test fun confirmar_una_candidata_en_la_cola_describe_la_elegida_y_guarda_lo_anterior() {
        val viejo = completo(uri(1), "h1")
        File(dir, PlaylistRepo.CURRENT).writeText(PlaylistCodec.write(PlaylistDoc(null, listOf(uri(1), uri(2)), 1, 3, listOf(viejo, vivo(uri(2))), emptyMap())))
        val elegida = Candidate("content://tree/x/n", "nueva.mp3", 9L)
        PendientesStore.guardar(base, listOf(Pendiente(PlaylistRepo.CURRENT, 0, uri(1), "c1.mp3", Veredicto.CONFIRMAR, listOf(elegida), "",
            referencia = viejo, solicitada = elegida.uri)))
        cola(listOf(elegida.uri, uri(2)), 1, 3)
        val m = pistas(PlaylistRepo.CURRENT)[0]
        assertEquals("nueva.mp3", m.nombre); assertEquals(9L, m.bytes); assertNull(m.huella)
        assertEquals("h1", m.original!!.huella); assertEquals("c1.mp3", m.original!!.nombre)
        cola(listOf(elegida.uri, uri(2)), 1, 4)                           // otro guardado no lo pierde
        assertEquals(m, pistas(PlaylistRepo.CURRENT)[0])
    }

    @Test fun revisar_en_una_lista_el_mismo_archivo_conserva_huella_y_duracion() {
        val viejo = completo(uri(1), "h1")
        val m = Reconectar.metaElegida(viejo, Candidate("content://tree/x/c1", "c1.mp3", 1001L))
        assertEquals("h1", m.huella); assertEquals(200_000L, m.duracionMs); assertNull(m.original)
        val otro = Reconectar.metaElegida(viejo, Candidate("content://tree/x/z", "z.mp3", 5L))
        assertEquals(viejo, otro.original)
        val d = PlaylistCodec.parse(PlaylistCodec.write(PlaylistDoc("L", listOf(otro.uri), 0, 0, listOf(otro), emptyMap())))
        assertEquals(otro, d.pistas!![0])                                 // «original» sobrevive al guardado
    }

    // ---------------------------------------------------------------- 5. enriquecer listas antiguas

    @Test fun cancelar_conserva_lo_avanzado_y_reintentar_termina_sin_cambiar_orden_ni_repetidas() {
        val uris = listOf(uri(1), uri(2), uri(3), uri(1), uri(4))
        crearAntigua("L", uris)
        var hechas = 0
        val r = completar(tanda = 2).archivo("L.json", cancelado = { hechas >= 3 }, progreso = { h, _ -> hechas = h })
        assertEquals(EstadoCompletado.CANCELADO, r.estado)
        assertEquals(3, pistas("L.json").map { it.uri }.distinct().count { u -> pistas("L.json").first { it.uri == u }.bytes != null })
        assertEquals(uris, repo.load("L")!!.uris)
        assertEquals(EstadoCompletado.HECHO, completar().archivo("L.json").estado)
        assertEquals(uris.map { vivo(it) }, pistas("L.json"))
    }

    @Test fun una_interrupcion_brusca_deja_las_tandas_escritas_y_se_puede_reanudar() {
        crearAntigua("L", (1..5).map { uri(it) })
        val corte = runCatching { completar(tanda = 2).archivo("L.json", progreso = { h, _ -> if (h == 3) throw OutOfMemoryError("corte") }) }
        assertTrue(corte.isFailure)
        assertEquals(2, pistas("L.json").count { it.bytes != null })
        completar().archivo("L.json")
        assertEquals(5, pistas("L.json").count { it.bytes != null })
    }

    @Test fun si_falla_la_escritura_la_lista_queda_igual_y_el_reintento_funciona() {
        crearAntigua("L", listOf(uri(1)))
        val antes = File(dir, "L.json").readText()
        val r = CompletarReconocimiento(dir, ::vivo, escribir = { _, _ -> throw BackupException("io", "disco lleno") }).archivo("L.json")
        assertEquals(EstadoCompletado.FALLO, r.estado); assertEquals(0, r.completadas)
        assertEquals(antes, File(dir, "L.json").readText())
        assertEquals(1, completar().archivo("L.json").completadas)
    }

    @Test fun un_archivo_que_no_se_puede_consultar_se_cuenta_y_no_se_descarta() {
        crearAntigua("L", listOf(uri(1), uri(2)))
        val r = completar({ if (it == uri(1)) throw SecurityException("sin permiso") else vivo(it) }).archivo("L.json")
        assertEquals(1, r.sinAcceso); assertEquals(listOf(uri(1), uri(2)), repo.load("L")!!.uris)
        assertNull(pistas("L.json")[0].nombre); assertNotNull(pistas("L.json")[1].nombre)
    }

    // ---------------------------------------------------------------- 6. cambios durante el proceso y restauración

    @Test fun una_lista_modificada_mientras_se_consulta_conserva_el_cambio() {
        crearAntigua("L", listOf(uri(1), uri(2)))
        var hecho = false
        completar({ u ->
            if (!hecho) { hecho = true; repo.save("L", listOf(uri(2), uri(3))) }   // la persona edita a media consulta
            vivo(u)
        }).archivo("L.json")
        assertEquals(listOf(uri(2), uri(3)), repo.load("L")!!.uris)
        assertEquals(vivo(uri(2)), pistas("L.json")[0]); assertNull(pistas("L.json")[1].nombre)
    }

    @Test fun una_lista_borrada_mientras_se_consulta_no_reaparece() {
        crearAntigua("L", listOf(uri(1)))
        val r = completar({ repo.borrar("L"); vivo(it) }).archivo("L.json")
        assertEquals(EstadoCompletado.NO_EXISTE, r.estado); assertFalse(File(dir, "L.json").exists())
    }

    @Test fun con_una_restauracion_en_curso_no_se_escribe_nada() {
        crearAntigua("L", listOf(uri(1)))
        val restaurada = """{"uris":["${uri(7)}"],"index":0,"position":0}"""
        val r = completar({ ColaGuard.congelar { File(dir, "L.json").writeText(restaurada) }; vivo(it) }).archivo("L.json")
        assertEquals(EstadoCompletado.RESTAURANDO, r.estado); assertEquals(restaurada, File(dir, "L.json").readText())
    }

    // ---------------------------------------------------------------- 7. 500 canciones

    @Test fun con_500_canciones_se_mide_y_la_consulta_no_ocupa_al_hilo_que_la_pide() {
        val uris = (1..500).map { uri(it) }
        repo.crear("Grande")
        fun <T> ms(nombre: String, f: () -> T): T { val t = System.nanoTime(); val r = f(); println("500 · $nombre: ${(System.nanoTime() - t) / 1_000_000} ms"); return r }
        val e = PlaylistEditor(emptyList()); val memoria = MemoriaReconocimiento()
        ms("añadir en el editor") { e.anadir(uris, Repetidas.CONSERVAR) }
        ms("guardar la lista") { repo.guardarEntradas("Grande", emptyList(), e.pistas, memoria) }
        ms("completar (consulta sustituida, sin espera)") { completar().archivo("Grande.json") }
        ms("quitar, deshacer y guardar") { val d = e.uris; e.quitar(setOf(3)); e.deshacer(); repo.guardarEntradas("Grande", d, e.pistas, memoria) }
        ms("guardar la cola") { cola(uris) }
        ms("guardar la cola otra vez, ya con datos") { completar().archivo(PlaylistRepo.CURRENT); cola(uris) }
        assertEquals(500, pistas("Grande.json").count { it.bytes != null })

        // Con una consulta LENTA en otro hilo, quien guarda listas no espera: el candado solo se toma para escribir.
        crearAntigua("Lenta", uris.map { it + "0" })
        val empezo = CountDownLatch(1); val seguir = CountDownLatch(1)
        val trabajo = thread { completar({ u -> empezo.countDown(); seguir.await(5, TimeUnit.SECONDS); vivo(u) }).archivo("Lenta.json") }
        assertTrue(empezo.await(5, TimeUnit.SECONDS))
        val t = System.nanoTime(); repo.save("Grande", uris.drop(1)); val espera = (System.nanoTime() - t) / 1_000_000
        println("500 · guardar otra lista mientras se consulta: $espera ms")
        assertTrue("guardar no esperó a la consulta", trabajo.isAlive && espera < 4000)
        seguir.countDown(); trabajo.join()
    }

    // ---------------------------------------------------------------- 8. «original» pertenece a UNA entrada

    private val cc = uri(7)
    private val xx = uri(8)
    private val yy = uri(9)
    private fun antes(n: String) = TrackMeta("content://viejo/$n", "$n.mp3", 111L, huella = "h$n")
    private fun c(original: String? = null) = vivo(cc).copy(original = original?.let { antes(it) })
    private fun sembrar(archivo: String, l: List<TrackMeta>) =
        AtomicFiles.write(File(dir, archivo), PlaylistCodec.write(PlaylistDoc(null, l.map { it.uri }, 0, 0, l, emptyMap())))
    private fun historiales(archivo: String): List<String?> = PlaylistCodec.parse(File(dir, archivo).readText())
        .let { d -> d.uris.indices.map { PlaylistCodec.metaAt(d, it).original?.nombre?.removeSuffix(".mp3") } }
    /** La cola estaba como [previa] y el servicio guarda [uris]; devuelve el historial de cada posición. */
    private fun trasOperar(previa: List<TrackMeta>, vararg uris: String): List<String?> {
        sembrar(PlaylistRepo.CURRENT, previa); cola(uris.toList()); return historiales(PlaylistRepo.CURRENT)
    }

    @Test fun cola_quitar_la_copia_sin_historial_conserva_el_de_la_otra() {
        assertEquals(listOf(null, "A"), trasOperar(listOf(c(), vivo(xx), c("A")), xx, cc))
    }

    @Test fun cola_quitar_la_copia_con_historial_no_se_lo_pasa_a_la_otra() {
        assertEquals(listOf<String?>(null, null), trasOperar(listOf(c("A"), vivo(xx), c()), xx, cc))
    }

    @Test fun editor_quitar_la_copia_con_historial_no_se_lo_pasa_a_la_otra() {
        repo.crearNueva("L", listOf(cc, xx, cc), listOf(c("A"), vivo(xx), c()))
        val l = repo.load("L")!!
        val e = PlaylistEditor(l.uris, l.pistas); val memoria = MemoriaReconocimiento()
        e.quitar(setOf(0))
        assertTrue(repo.guardarEntradas("L", l.uris, e.pistas, memoria))
        assertEquals(listOf<String?>(null, null), historiales("L.json"))
        val tras = e.uris; e.deshacer()
        assertTrue(repo.guardarEntradas("L", tras, e.pistas, memoria))
        assertEquals("deshacer devuelve el historial a SU entrada", listOf("A", null, null), historiales("L.json"))
    }

    @Test fun otra_lista_no_hereda_el_historial_de_una_confirmacion_ajena() {
        sembrar("Vieja.json", listOf(c("A")))
        repo.crearNueva("Nueva", listOf(cc))
        completar().archivo("Nueva.json")
        assertEquals(listOf<String?>(null), historiales("Nueva.json"))
        assertEquals("los datos del archivo sí se comparten", vivo(cc), pistas("Nueva.json").single())
        assertEquals(listOf("A"), historiales("Vieja.json"))
    }

    @Test fun una_copia_anadida_en_el_editor_no_hereda_historial_ni_al_quitar_la_primera() {
        repo.crearNueva("L", listOf(cc), listOf(c("A")))
        val e = PlaylistEditor(listOf(cc), listOf(c("A"))); val memoria = MemoriaReconocimiento()
        e.anadir(listOf(cc), Repetidas.CONSERVAR)
        assertTrue(repo.guardarEntradas("L", listOf(cc), e.pistas, memoria))
        assertEquals(listOf("A", null), historiales("L.json"))
        e.quitar(setOf(0))
        assertTrue(repo.guardarEntradas("L", listOf(cc, cc), e.pistas, memoria))
        assertEquals(listOf<String?>(null), historiales("L.json"))
    }

    @Test fun en_la_cola_con_copias_seguidas_no_se_adivina_cual_se_quito() {
        assertEquals(listOf<String?>(null), trasOperar(listOf(c("A"), c()), cc))
        assertEquals(listOf<String?>(null), trasOperar(listOf(c(), c("A")), cc))
        assertEquals(listOf<String?>(null, null), trasOperar(listOf(c("A"), c("B"), vivo(xx)), cc, xx))
        assertEquals("si las dos dicen lo mismo, no hay nada que adivinar", listOf("A"), trasOperar(listOf(c("A"), c("A")), cc))
        assertEquals("lo que está fuera del tramo repetido se conserva",
            listOf(null, null, "B"), trasOperar(listOf(c("A"), c(), vivo(xx), c("B")), cc, xx, cc))
    }

    @Test fun insertar_en_la_cola_desplaza_cada_historial_con_su_entrada() {
        val previa = listOf(c("A"), vivo(xx), c("B"))
        assertEquals(listOf("A", null, null, null, "B"), trasOperar(previa, cc, yy, yy, xx, cc))
        assertEquals(listOf("A", null, "B", null), trasOperar(previa, cc, xx, cc, yy))
        assertEquals(listOf(null, "A", null, "B"), trasOperar(previa, yy, cc, xx, cc))
        // Una copia pegada a la que ya estaba: no se sabe cuál de las dos es la nueva.
        assertEquals(listOf<String?>(null, null, null), trasOperar(listOf(vivo(xx), c("A")), xx, cc, cc))
        // Separada de ella sí se sabe.
        assertEquals(listOf("A", null, null), trasOperar(listOf(c("A"), vivo(xx)), cc, xx, cc))
    }

    @Test fun mover_en_la_cola_lleva_el_historial_y_no_adivina_entre_copias() {
        val previa = listOf(c("A"), vivo(xx), vivo(yy), c("B"))
        assertEquals(listOf(null, "A", null, "B"), trasOperar(previa, xx, cc, yy, cc))     // A baja una posición
        assertEquals(listOf("A", null, "B", null), trasOperar(previa, cc, yy, cc, xx))     // se mueve x al final
        assertEquals(listOf(null, null, null, "A"), trasOperar(listOf(c("A"), vivo(xx), vivo(yy), vivo(uri(1))), xx, yy, uri(1), cc))
        // Al quedar pegada a su gemela hay dos explicaciones y ninguna se da por cierta.
        assertEquals(listOf<String?>(null, null, null, null), trasOperar(previa, xx, yy, cc, cc))
        assertEquals(listOf<String?>(null, null, null, null), trasOperar(previa, cc, cc, xx, yy))
    }

    /** Límite: intercambiar dos copias deja las mismas direcciones; no hay señal de que algo se movió. */
    @Test fun intercambiar_dos_copias_no_se_puede_detectar_y_el_historial_se_queda_en_su_posicion() {
        assertEquals(listOf("A", null), trasOperar(listOf(c("A"), c()), cc, cc))
    }

    @Test fun un_cambio_que_no_es_una_sola_operacion_no_reparte_historiales() {
        val previa = listOf(vivo(xx), c("A"), vivo(yy))
        assertEquals(listOf<String?>(null, null, null), trasOperar(previa, cc, uri(1), uri(2)))
        assertEquals(listOf<String?>(null), trasOperar(previa, cc))
    }

    /** Compara la regla con TODAS las operaciones posibles sobre colas cortas: conserva exactamente lo que no admite duda. */
    @Test fun la_regla_de_la_cola_coincide_con_enumerar_todas_las_operaciones() {
        val letras = listOf("a", "b", "c")
        fun colas(largo: Int): List<List<String>> = if (largo == 0) listOf(emptyList()) else colas(largo - 1).flatMap { q -> letras.map { q + it } }
        var casos = 0
        for (m in 1..5) for (vieja in colas(m)) for (conHistorial in listOf<(Int) -> Boolean>({ true }, { it % 2 == 0 }, { it == 1 })) {
            val previas = vieja.mapIndexed { i, u -> TrackMeta(u, original = if (conHistorial(i)) TrackMeta("o$i") else null) }
            // Cada resultado posible con las posiciones de origen de cada explicación (-1 = entrada nueva).
            val explicaciones = HashMap<List<String>, MutableList<List<Int>>>()
            fun anotar(de: List<Int>, nuevas: List<String>) {
                val uris = de.map { if (it < 0) "" else vieja[it] }.toMutableList()
                var k = 0; for (j in de.indices) if (de[j] < 0) uris[j] = nuevas[k++]
                explicaciones.getOrPut(uris) { ArrayList() }.add(de)
            }
            val ids = (0 until m).toList()
            for (k in ids) anotar(ids.filter { it != k }, emptyList())                                                  // quitar
            for (d in 1..2) for (k in 0..m) for (b in colas(d)) anotar(ids.take(k) + List(d) { -1 } + ids.drop(k), b)     // insertar
            for (p in ids) for (q in ids) if (p != q) anotar(ids.toMutableList().apply { add(q, removeAt(p)) }, emptyList()) // mover
            for (k in ids) for (u in letras) if (u != vieja[k]) anotar(ids.map { if (it == k) -1 else it }, listOf(u))     // reemplazar
            for ((uris, formas) in explicaciones) {
                if (uris == vieja) continue
                val esperado = uris.indices.map { j -> formas.map { de -> if (de[j] < 0) null else previas[de[j]].original }.distinct().singleOrNull() }
                assertEquals("$previas -> $uris", esperado, Historial.asignar(previas, uris)); casos++
            }
        }
        println("historial de la cola: $casos casos")
        assertTrue(casos > 10_000)
    }

    @Test fun reemplazar_una_lista_con_la_cola_no_hereda_el_historial_que_tenia() {
        repo.crearNueva("L", listOf(cc), listOf(c("A")))
        repo.save("L", listOf(cc), pistas = Reconocimiento.alinear(listOf(cc), listOf(c())))
        assertEquals(listOf<String?>(null), historiales("L.json"))
        repo.save("L", listOf(cc), pistas = Reconocimiento.alinear(listOf(cc), listOf(c("B"))))
        assertEquals("el de la cola viaja con su entrada", listOf("B"), historiales("L.json"))
    }

    @Test fun las_listas_guardadas_antes_se_leen_y_conservan_igual() {
        File(dir, "Con.json").writeText("""{"name":"Con","uris":["$cc","$xx"],"index":0,"position":0,"pistas":[{"uri":"$cc","nombre":"c7.mp3","bytes":1007,"original":{"uri":"content://viejo/A","nombre":"A.mp3"}},{"uri":"$xx","nombre":"c8.mp3","bytes":1008}]}""")
        File(dir, "Sin.json").writeText("""{"uris":["$cc","$cc"],"index":1,"position":5}""")
        val e = repo.load("Con")!!.let { PlaylistEditor(it.uris, it.pistas) }
        e.mover(1, 0)
        assertTrue(repo.guardarEntradas("Con", listOf(cc, xx), e.pistas, MemoriaReconocimiento()))
        assertEquals(listOf(null, "A"), historiales("Con.json"))
        repo.save("Sin", listOf(cc))
        assertNull("sin datos no se inventa la sección", repo.documento("Sin.json")!!.pistas)
    }
}
