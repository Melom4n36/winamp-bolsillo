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

/**
 * Revisión de pendientes (JVM, lógica pura). Los archivos de listas y de pendientes son reales; el REPRODUCTOR es simulado
 * ([Cola]). NO prueban Android, Media3, PlaybackService ni MainActivity.
 */
class RevisionPendientesTest {

    private val tmps = mutableListOf<File>()
    @After fun limpiar() { ColaGuard.liberar(); tmps.forEach { it.deleteRecursively() } }
    private fun carpeta(): File = Files.createTempDirectory("rev").toFile().also { tmps.add(it) }

    private val media = "content://media/external/audio/media/"
    private val CUR = PlaylistRepo.CURRENT
    private fun cand(u: String, n: String = "a.mp3", b: Long? = 1000, d: Long? = null, h: String? = "H1") = Candidate(u, n, b, d, h)
    private val ref = TrackMeta("viejo", "a.mp3", 1000, huella = "H1")

    private fun pend(lista: String, indice: Int, uris: List<String>, vararg c: Candidate, ref: TrackMeta? = this.ref) =
        Pendiente(lista, indice, uris[indice], "a.mp3", if (c.size > 1) Veredicto.AMBIGUA else Veredicto.CONFIRMAR, c.toList(), "m",
            Nivel.FUERTE, ref, firma = ColaFirma.de(uris), copias = uris.count { it == uris[indice] })

    private fun doc(uris: List<String>) = PlaylistDoc("L", uris, 0, 0, null, emptyMap())

    private class Disco(val lista: MutableMap<String, PlaylistDoc?>, val archivos: MutableMap<String, Candidate?>) : RevisionPendientes.Puertos {
        var escrituras = 0; var lanza = false; var cerrada = false; var ignora = false
        override fun leer(lista: String) = this.lista[lista]
        override fun escribir(lista: String, doc: PlaylistDoc): Boolean {
            escrituras++
            if (lanza) throw java.io.IOException("disco lleno")
            if (cerrada) return false
            if (!ignora) this.lista[lista] = doc
            return true
        }
        override fun consultar(c: Candidate, referencia: TrackMeta?) = archivos[c.uri]
    }

    /** Cola en memoria simulada: guarda en un archivo real y permite guardar tarde o fallar. */
    private inner class Cola(val base: File, var lista: MutableList<String>, var actual: Int = 0) : ReproductorCola {
        var falla = false; var tarde = false
        val enEspera = mutableListOf<() -> Unit>()
        var reemplazos = 0
        private val archivo = File(File(base, "playlists").apply { mkdirs() }, CUR)
        init { escribirAhora(lista.toList()) }
        fun escribirAhora(u: List<String>) = AtomicFiles.write(archivo, PlaylistCodec.write(doc(u)), conCopia = true)
        fun disco(): List<String> = PlaylistCodec.parse(archivo.readText()).uris
        override fun uris() = lista.toList()
        override fun indiceActual() = actual
        override fun reemplazar(indice: Int, uri: String) { reemplazos++; lista[indice] = uri }
        override fun guardar(alTerminar: () -> Unit) {
            val copia = lista.toList()
            val tarea = { if (!falla) escribirAhora(copia); alTerminar() }
            if (tarde) enEspera.add(tarea) else tarea()
        }
    }

    private class Res { var r: RevisionPendientes.Resultado? = null
        val motivo get() = (r as? RevisionPendientes.Resultado.NoAplicada)?.motivo
        val aplicada get() = r == RevisionPendientes.Resultado.Aplicada }

    private fun cambiar(base: File, p: Pendiente, c: Candidate, cola: Cola?, actualDeArchivo: Candidate? = c): Res {
        val res = Res()
        OperacionCola.cambiar(base, p, c, Revalidacion.de(p.referencia, c, actualDeArchivo), cola, { cola?.disco() }) { res.r = it }
        return res
    }

    private fun montaje(uris: List<String> = listOf("u0", "u1", "u2"), indice: Int = 1): Triple<File, Cola, Pendiente> {
        val base = carpeta()
        val cola = Cola(base, uris.toMutableList(), actual = 0)
        val p = pend(CUR, indice, uris, cand("nueva"))
        PendientesStore.guardar(base, listOf(p))
        return Triple(base, cola, p)
    }

    // ---------------- Listas guardadas

    @Test fun confirmar_cambia_solo_esa_entrada() {
        val base = carpeta(); val uris = listOf("a", "b", "c")
        val d = Disco(mutableMapOf("L.json" to doc(uris)), mutableMapOf("nb" to cand("nb")))
        val p = pend("L.json", 1, uris, cand("nb")); PendientesStore.guardar(base, listOf(p))
        assertEquals(RevisionPendientes.Resultado.Aplicada, RevisionPendientes.confirmarGuardada(base, p, cand("nb"), d))
        assertEquals(listOf("a", "nb", "c"), d.lista["L.json"]!!.uris)
        assertTrue(PendientesStore.cargar(base).isEmpty())
    }

    @Test fun candidata_borrada_despues_del_analisis_no_escribe_y_deja_de_ser_vigente() {
        val base = carpeta(); val uris = listOf("a")
        val d = Disco(mutableMapOf("L.json" to doc(uris)), mutableMapOf("na" to null))
        val p = pend("L.json", 0, uris, cand("na")); PendientesStore.guardar(base, listOf(p))
        val r = RevisionPendientes.confirmarGuardada(base, p, cand("na"), d) as RevisionPendientes.Resultado.NoAplicada
        assertEquals(Motivo.CANDIDATA_NO_ACCESIBLE, r.motivo)
        assertEquals(0, d.escrituras)
        val q = PendientesStore.cargar(base).single()
        assertTrue(q.candidatas.isEmpty()); assertEquals("na", q.anteriores.single().uri); assertEquals(Veredicto.PERDIDA, q.veredicto)
    }

    @Test fun candidata_modificada_sin_contradecir_invalida_y_muestra_los_datos_nuevos() {
        val base = carpeta(); val uris = listOf("a")
        val sinRef = TrackMeta("a", "a.mp3")                      // respaldo antiguo: solo nombre
        val mostrada = cand("na", b = 1000, h = null)
        val d = Disco(mutableMapOf("L.json" to doc(uris)), mutableMapOf("na" to cand("na", b = 2000, h = null)))
        val p = pend("L.json", 0, uris, mostrada, ref = sinRef); PendientesStore.guardar(base, listOf(p))
        val r = RevisionPendientes.confirmarGuardada(base, p, mostrada, d) as RevisionPendientes.Resultado.NoAplicada
        assertEquals(Motivo.CANDIDATA_CAMBIO, r.motivo); assertEquals(0, d.escrituras)
        val q = PendientesStore.cargar(base).single()
        assertEquals(2000L, q.candidatas.single().bytes)          // ahora se ve lo actual y se puede volver a decidir
    }

    @Test fun candidata_modificada_que_contradice_ya_no_se_puede_elegir() {
        val base = carpeta(); val uris = listOf("a")
        val d = Disco(mutableMapOf("L.json" to doc(uris)), mutableMapOf("na" to cand("na", h = "OTRA")))
        val p = pend("L.json", 0, uris, cand("na")); PendientesStore.guardar(base, listOf(p))
        RevisionPendientes.confirmarGuardada(base, p, cand("na"), d)
        assertEquals(0, d.escrituras)
        assertTrue(PendientesStore.cargar(base).single().candidatas.isEmpty())
    }

    @Test fun un_dato_que_deja_de_poder_leerse_tambien_invalida_y_lo_desconocido_no() {
        val mostrada = cand("n", b = 1000, h = null)
        assertTrue(Revalidacion.de(null, mostrada, cand("n", b = null, h = null)) is Revalidacion.Cambio)
        assertEquals(Revalidacion.Vigente, Revalidacion.de(null, cand("n", b = null, h = null), cand("n", b = 5, h = null)))
    }

    @Test fun entrada_modificada_o_lista_borrada_no_se_aplica() {
        val base = carpeta(); val uris = listOf("a", "b")
        val d = Disco(mutableMapOf("L.json" to doc(listOf("otra", "b"))), mutableMapOf("na" to cand("na")))
        val p = pend("L.json", 0, uris, cand("na"))
        assertEquals(Motivo.ENTRADA_CAMBIADA, (RevisionPendientes.confirmarGuardada(base, p, cand("na"), d) as RevisionPendientes.Resultado.NoAplicada).motivo)
        d.lista["L.json"] = null
        assertEquals(Motivo.LISTA_NO_ENCONTRADA, (RevisionPendientes.confirmarGuardada(base, p, cand("na"), d) as RevisionPendientes.Resultado.NoAplicada).motivo)
        assertEquals(0, d.escrituras)
    }

    @Test fun fallo_de_escritura_compuerta_cerrada_y_verificacion_fallida_conservan_el_pendiente() {
        val base = carpeta(); val uris = listOf("a")
        val d = Disco(mutableMapOf("L.json" to doc(uris)), mutableMapOf("na" to cand("na")))
        val p = pend("L.json", 0, uris, cand("na")); PendientesStore.guardar(base, listOf(p))
        fun motivo() = (RevisionPendientes.confirmarGuardada(base, p, cand("na"), d) as RevisionPendientes.Resultado.NoAplicada).motivo
        d.lanza = true; assertEquals(Motivo.ESCRITURA_FALLIDA, motivo()); d.lanza = false
        d.cerrada = true; assertEquals(Motivo.RESTAURACION_EN_CURSO, motivo()); d.cerrada = false
        d.ignora = true; assertEquals(Motivo.VERIFICACION_FALLIDA, motivo())
        assertEquals(uris, d.lista["L.json"]!!.uris)
        assertEquals(1, PendientesStore.cargar(base).size)
    }

    @Test fun duplicados_cada_decision_afecta_solo_su_posicion() {
        val base = carpeta(); val uris = listOf("x", "y", "x")
        val d = Disco(mutableMapOf("L.json" to doc(uris)), mutableMapOf("n0" to cand("n0"), "n2" to cand("n2")))
        PendientesStore.guardar(base, listOf(pend("L.json", 0, uris, cand("n0")), pend("L.json", 2, uris, cand("n2"))))
        fun p(i: Int) = PendientesStore.cargar(base).single { it.indice == i }
        assertEquals(RevisionPendientes.Resultado.Aplicada, RevisionPendientes.confirmarGuardada(base, p(2), cand("n2"), d))
        assertEquals(listOf("x", "y", "n2"), d.lista["L.json"]!!.uris)
        // El cambio fue nuestro: la otra copia sigue siendo confirmable.
        assertEquals(RevisionPendientes.Resultado.Aplicada, RevisionPendientes.confirmarGuardada(base, p(0), cand("n0"), d))
        assertEquals(listOf("n0", "y", "n2"), d.lista["L.json"]!!.uris)
    }

    @Test fun duplicados_con_la_lista_modificada_no_se_trasladan_a_la_otra_copia() {
        val analizada = listOf("x", "x", "z")
        val p = pend("L.json", 0, analizada, cand("n"))
        assertTrue(RevisionPendientes.vigente(p, analizada))
        assertFalse(RevisionPendientes.vigente(p, listOf("x", "z")))       // se borró una copia: ¿cuál es esta?
        assertFalse(RevisionPendientes.vigente(p, listOf("x", "z", "x")))
        val unica = pend("L.json", 0, listOf("a", "b"), cand("n"))
        assertTrue(RevisionPendientes.vigente(unica, listOf("a", "c", "d")))  // única y en su sitio: sigue siendo ella
    }

    @Test fun la_cola_en_curso_no_se_escribe_desde_la_ruta_de_listas() {
        val base = carpeta()
        val d = Disco(mutableMapOf(CUR to doc(listOf("a"))), mutableMapOf("na" to cand("na")))
        val p = pend(CUR, 0, listOf("a"), cand("na"))
        assertEquals(Motivo.COLA_EN_CURSO, (RevisionPendientes.confirmarGuardada(base, p, cand("na"), d) as RevisionPendientes.Resultado.NoAplicada).motivo)
        assertEquals(0, d.escrituras)
    }

    // ---------------- Cola en curso

    @Test fun cambio_en_cola_confirmado_conserva_el_resto_y_la_actual() {
        val (base, cola, p) = montaje()
        assertTrue(cambiar(base, p, cand("nueva"), cola).aplicada)
        assertEquals(listOf("u0", "nueva", "u2"), cola.disco())
        assertEquals(0, cola.actual)
        assertTrue(PendientesStore.cargar(base).isEmpty())
    }

    @Test fun cola_con_candidata_borrada_o_modificada_no_se_toca() {
        val (base, cola, p) = montaje()
        assertEquals(Motivo.CANDIDATA_NO_ACCESIBLE, cambiar(base, p, cand("nueva"), cola, actualDeArchivo = null).motivo)
        PendientesStore.guardar(base, listOf(p))
        assertEquals(Motivo.CANDIDATA_CAMBIO, cambiar(base, p, cand("nueva"), cola, actualDeArchivo = cand("nueva", b = 9)).motivo)
        assertEquals(0, cola.reemplazos)
    }

    @Test fun cola_bloqueada_durante_restauracion_y_con_recarga_pendiente() {
        val (base, cola, p) = montaje()
        var durante: Motivo? = null
        ColaGuard.congelar { durante = cambiar(base, p, cand("nueva"), cola).motivo }
        assertEquals(Motivo.RESTAURACION_EN_CURSO, durante)
        assertTrue(ColaGuard.recargaPendiente())
        assertEquals(Motivo.RESTAURACION_EN_CURSO, cambiar(base, p, cand("nueva"), cola).motivo)
        assertEquals(0, cola.reemplazos)
    }

    @Test fun cola_entrada_cambiada_cancion_actual_o_sin_servicio() {
        val (base, cola, p) = montaje()
        assertEquals(Motivo.SERVICIO_NO_CONECTADO, cambiar(base, p, cand("nueva"), null).motivo)
        cola.actual = 1; assertEquals(Motivo.CANCION_SONANDO, cambiar(base, p, cand("nueva"), cola).motivo)
        cola.actual = 0; cola.lista.add(0, "antes"); assertEquals(Motivo.ENTRADA_CAMBIADA, cambiar(base, p, cand("nueva"), cola).motivo)
        assertEquals(0, cola.reemplazos)
    }

    @Test fun guardado_fallido_deja_el_cambio_reintentable() {
        val (base, cola, p) = montaje()
        cola.falla = true
        assertEquals(Motivo.SIN_GUARDAR, cambiar(base, p, cand("nueva"), cola).motivo)
        val q = PendientesStore.cargar(base).single()
        assertEquals("nueva", q.solicitada)
        assertEquals(EstadoCambio.SOLO_EN_MEMORIA, RevisionPendientes.estado(q, cola.disco(), cola.uris()))
        cola.falla = false
        val res = Res()
        OperacionCola.reintentar(base, q, cola, { cola.disco() }) { res.r = it }
        assertTrue(res.aplicada); assertEquals(1, cola.reemplazos)
        assertTrue(PendientesStore.cargar(base).isEmpty())
    }

    @Test fun guardado_tardio_no_declara_exito_antes_y_se_cierra_al_llegar() {
        val (base, cola, p) = montaje()
        cola.tarde = true
        val res = cambiar(base, p, cand("nueva"), cola)
        assertNull(res.r)                                                    // ni éxito ni fracaso todavía
        assertNotNull(PendientesStore.cargar(base).single().solicitada)
        cola.enEspera.single()()
        assertTrue(res.aplicada)
        assertTrue(PendientesStore.cargar(base).isEmpty())
    }

    @Test fun guardado_tardio_sin_aviso_lo_cierra_la_reconciliacion() {
        val (base, cola, p) = montaje()
        cola.falla = true; cambiar(base, p, cand("nueva"), cola)
        cola.escribirAhora(cola.uris())                                      // otro guardado del servicio llega después
        assertTrue(RevisionPendientes.reconciliar(base, cola.disco(), cola.uris()).isEmpty())
    }

    @Test fun app_cerrada_antes_de_guardar_vuelve_a_pendiente_normal() {
        val (base, cola, p) = montaje()
        cola.falla = true; cambiar(base, p, cand("nueva"), cola)
        val trasReiniciar = cola.disco()                                     // memoria = disco viejo
        val q = RevisionPendientes.reconciliar(base, trasReiniciar, trasReiniciar).single()
        assertNull(q.solicitada); assertEquals("u1", q.uriOriginal)
    }

    @Test fun cambios_posteriores_del_usuario_no_se_revierten() {
        val (base, cola, p) = montaje()
        cola.falla = true; cambiar(base, p, cand("nueva"), cola)
        cola.lista = mutableListOf("u0", "elegida-por-el-usuario", "u2", "u3")
        val q = PendientesStore.cargar(base).single()
        val res = Res()
        OperacionCola.reintentar(base, q, cola, { cola.disco() }) { res.r = it }
        assertEquals(Motivo.ENTRADA_CAMBIADA, res.motivo)
        assertEquals(listOf("u0", "elegida-por-el-usuario", "u2", "u3"), cola.uris())
        assertEquals(EstadoCambio.ENTRADA_CAMBIADA, RevisionPendientes.estado(q, cola.disco(), cola.uris()))
    }

    @Test fun si_no_se_puede_anotar_la_solicitud_no_se_cambia_la_cola() {
        val (base, cola, p) = montaje()
        val dir = File(base, "restauracion")
        val tmp = File(dir, "pendientes.json.tmp"); tmp.mkdirs(); File(tmp, "x").writeText("x")   // estorba la escritura atómica
        assertEquals(Motivo.ESCRITURA_FALLIDA, cambiar(base, p, cand("nueva"), cola).motivo)
        assertEquals(0, cola.reemplazos)
    }

    // ---------------- Reanalizar (segunda reconexión)

    private fun planificar(uris: List<String>, carpetaElegida: List<Candidate>, base: File, legibles: Set<String> = emptySet()): PlanReconexion {
        val previos = PendientesStore.cargar(base).associateBy { PendientesStore.clave(it) }
        val plan = Reconectar.planificar("L.json", PlaylistDoc("L", uris, 0, 0, null, emptyMap()),
            carpetaElegida.groupBy { TrackMatcher.norm(it.nombre)!! }, { it in legibles }, { _, _ -> false }, { null },
            { "a.mp3" }, previa = { i, u -> previos["L.json|$i|$u"]?.referencia })
        PendientesStore.mezclar(base, plan.pendientes, setOf("L.json"))
        return plan
    }

    @Test fun segunda_reconexion_sin_candidatas_conserva_lo_aplazado_y_marca_lo_viejo_como_anterior() {
        val base = carpeta()
        planificar(listOf("u"), listOf(cand("n1", h = null)), base)
        assertEquals("n1", PendientesStore.cargar(base).single().candidatas.single().uri)
        val plan = planificar(listOf("u"), emptyList(), base)
        assertEquals(1, plan.perdidas)
        val q = PendientesStore.cargar(base).single()
        assertTrue(q.candidatas.isEmpty()); assertEquals("n1", q.anteriores.single().uri)
        // Una propuesta anterior no se puede confirmar.
        val d = Disco(mutableMapOf("L.json" to doc(listOf("u"))), mutableMapOf("n1" to cand("n1")))
        assertEquals(Motivo.NO_PROPUESTA, (RevisionPendientes.confirmarGuardada(base, q, cand("n1"), d) as RevisionPendientes.Resultado.NoAplicada).motivo)
    }

    @Test fun reanalizar_mantiene_duplicados_separados_y_no_traslada_a_otra_posicion() {
        val base = carpeta()
        planificar(listOf("x", "x"), emptyList(), base)
        assertEquals(listOf(0, 1), PendientesStore.cargar(base).map { it.indice })
        planificar(listOf("nuevo-legible", "x"), emptyList(), base, legibles = setOf("nuevo-legible"))
        assertEquals(listOf(1), PendientesStore.cargar(base).map { it.indice })
    }

    @Test fun reanalizar_sin_metadatos_conserva_la_referencia_recordada() {
        val base = carpeta()
        val previo = pend("L.json", 0, listOf("u"), ref = TrackMeta("u", "a.mp3", 777, huella = "H"))
        PendientesStore.guardar(base, listOf(previo))
        planificar(listOf("u"), emptyList(), base)
        assertEquals(777L, PendientesStore.cargar(base).single().referencia!!.bytes)
    }

    @Test fun las_listas_no_revisadas_se_conservan() {
        val base = carpeta()
        PendientesStore.guardar(base, listOf(pend("Otra.json", 0, listOf("o"))))
        planificar(listOf("u"), emptyList(), base)
        assertEquals(setOf("Otra.json", "L.json"), PendientesStore.cargar(base).map { it.lista }.toSet())
    }

    @Test fun tras_confirmar_los_datos_guardados_describen_el_archivo_elegido() {
        val d = PlaylistDoc("L", listOf("u"), 0, 0, listOf(TrackMeta("u", "a.mp3", 1000, huella = "VIEJA", titulo = "T")), emptyMap())
        val elegida = cand("n", b = 2000, h = null)
        val p = pend("L.json", 0, listOf("u"), elegida)
        val m = Reconectar.aplicar(d, p, elegida)!!.pistas!![0]
        assertEquals(2000L, m.bytes); assertNull(m.huella)
        assertNull(m.titulo); assertEquals("T", m.original!!.titulo)       // el título era del otro archivo (KOS-06)
    }

    // ---------------- Cancelar y compatibilidad

    @Test fun cancelar_o_quitar_de_la_revision_no_cambia_la_lista() {
        val (base, cola, p) = montaje()
        PendientesStore.quitar(base, listOf(p))
        assertEquals(listOf("u0", "u1", "u2"), cola.uris()); assertEquals(listOf("u0", "u1", "u2"), cola.disco())
        assertEquals(0, cola.reemplazos)
    }

    @Test fun pendientes_de_la_version_anterior_siguen_cargando() {
        val base = carpeta()
        File(base, "restauracion").mkdirs()
        File(base, "restauracion/pendientes.json").writeText("""{"version":1,"pendientes":[{"lista":"L.json","indice":0,"uriOriginal":"u","nombre":"a.mp3","veredicto":"CONFIRMAR","motivo":"m","nivel":"FUERTE","candidatas":[{"uri":"n","nombre":"a.mp3"}]}]}""")
        val v = PendientesStore.cargar(base).single()
        assertNull(v.referencia); assertNull(v.solicitada); assertNull(v.firma); assertEquals(1, v.copias); assertTrue(v.anteriores.isEmpty())
        assertTrue(RevisionPendientes.vigente(v, listOf("u", "v")))
    }

    // ---------------- Evidencia, identidad y presentación

    @Test fun mediastore_contradice_por_nombre_o_tamano_y_sin_datos_no_prueba_nada() {
        assertTrue(Identidad.contradiceDatos(TrackMeta(media + "7", "a.mp3", 1000), "otra.mp3", 1000))
        assertTrue(Identidad.contradiceDatos(TrackMeta(media + "7", "a.mp3", 1000), "a.mp3", 999))
        assertFalse(Identidad.contradiceDatos(TrackMeta(media + "7"), "x.mp3", 5))
        val solo = TrackMeta(media + "7", "a.mp3")
        assertEquals(Evidencia.INSUFICIENTE, EvidenciaIdentidad.de(solo, cand("n", b = null, h = null)))
    }

    @Test fun ningun_texto_de_evidencia_dice_comprobada() {
        for (e in Evidencia.values()) assertFalse(EvidenciaIdentidad.texto(e, ref).lowercase().contains("comprobad"))
    }

    @Test fun lo_desconocido_se_marca_como_desconocido() {
        val l = Presentacion.candidata(null, cand("n"))
        assertTrue(l.all { it.estado == EstadoDato.DESCONOCIDO })
        val r = Presentacion.referencia(pend("Rock.json", 0, listOf("u"), ref = null)).associateBy { it.etiqueta }
        assertEquals("desconocido", r["Tamaño"]!!.valor); assertEquals("Rock", r["Lista"]!!.valor)
    }

    @Test fun editar_una_lista_guardada_no_altera_la_cola_en_curso() {
        val dir = carpeta()
        val repo = PlaylistRepo(dir)
        ContenidoCola.guardar(dir, dir.parentFile, listOf("c1", "c2"), 1, 500)      // la cola solo la escribe este camino
        val antes = File(dir, CUR).readBytes()
        repo.save("Mezcla", listOf("o1"), 0, 0)
        assertTrue(File(dir, CUR).readBytes().contentEquals(antes))
    }

    // ------------------------------------------------------------ distinguir candidatas

    private fun saf(ruta: String, vol: String = "primary") = "content://com.android.externalstorage.documents/tree/$vol%3AMusic/document/$vol%3A" +
        java.net.URLEncoder.encode(ruta, "UTF-8").replace("+", "%20")

    @Test fun gemelas_en_carpetas_distintas_se_distinguen_y_se_elige_la_correcta() {
        val uris = listOf("rota")
        val rock = cand(saf("Music/Rock/a.mp3"))
        val copias = cand(saf("Music/Copias + extra/a.mp3"))
        val p = pend("l.json", 0, uris, rock, copias)
        val textos = listOf<(Int, Candidate) -> String>(
            { n, c -> Presentacion.detalle(n, p.referencia, ref, c) },
            { n, c -> Presentacion.opcion(n, ref, c) },
            { n, c -> Presentacion.confirmacion(p, ref, n, c) },
        )
        for (t in textos) {
            val a = t(1, rock); val b = t(2, copias)
            assertTrue(a, a.contains("Carpeta: Almacenamiento interno/Music/Rock") && a.contains("a.mp3"))
            assertTrue(b, b.contains("Carpeta: Almacenamiento interno/Music/Copias + extra") && b.contains("a.mp3"))
        }
        val disco = Disco(mutableMapOf("l.json" to doc(uris)), mutableMapOf(rock.uri to rock, copias.uri to copias))
        RevisionPendientes.confirmarGuardada(carpeta(), p, copias, disco)
        assertEquals(listOf(copias.uri), disco.lista["l.json"]!!.uris)
    }

    @Test fun sin_ruta_legible_se_muestra_el_identificador_completo() {
        assertEquals("Carpeta: Tarjeta 1A2B-3C4D", Ubicacion.de(saf("a.mp3", "1A2B-3C4D")))
        for (u in listOf("content://otro.proveedor/document/abc%2F123", media + "77", saf("a.mp3", "home"),
            "content://com.android.externalstorage.documents/document/primary%ZZ")) {
            assertEquals("Ruta no disponible. Identificador: $u", Ubicacion.de(u))
        }
    }
}
