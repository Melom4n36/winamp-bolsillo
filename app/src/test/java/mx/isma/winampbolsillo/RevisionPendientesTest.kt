package mx.isma.winampbolsillo

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * Revisión individual de canciones pendientes (JVM, lógica pura). NO prueban Android: el disco se simula con [Puertos].
 * Cubren: confirmación individual, candidatas ambiguas, cancelar sin modificar, duplicados por posición, candidata
 * inaccesible, lista modificada desde el análisis, fallo de escritura, restauración en curso, verificación de lectura,
 * lista en curso delegada al servicio, evidencia de MediaStore, presentación de datos desconocidos y persistencia.
 */
class RevisionPendientesTest {

    private val tmps = mutableListOf<File>()
    @After fun limpiar() { tmps.forEach { it.deleteRecursively() } }
    private fun carpeta(): File = Files.createTempDirectory("rev").toFile().also { tmps.add(it) }

    private val media = "content://media/external/audio/media/"
    private fun cand(u: String, n: String = "01 Intro.mp3", b: Long? = 1000, d: Long? = 180_000, h: String? = "H1") = Candidate(u, n, b, d, h)
    private fun pend(lista: String, indice: Int, uri: String, vararg c: Candidate, veredicto: Veredicto = Veredicto.CONFIRMAR, ref: TrackMeta? = null) =
        Pendiente(lista, indice, uri, ref?.nombre ?: "01 Intro.mp3", veredicto, c.toList(), "motivo", Nivel.FUERTE, ref)

    /** Disco simulado: un mapa de lista → doc, con contadores de escrituras para demostrar que NO se tocó nada. */
    private class Disco(val listas: MutableMap<String, PlaylistDoc?>, val accesibles: MutableSet<String>? = null) : RevisionPendientes.Puertos {
        var escrituras = 0
        var escribirDevuelve: Boolean = true
        var escribirLanza: Boolean = false
        var ignorarEscritura: Boolean = false
        override fun leer(lista: String): PlaylistDoc? = listas[lista]
        override fun escribir(lista: String, doc: PlaylistDoc): Boolean {
            escrituras++
            if (escribirLanza) throw java.io.IOException("disco lleno")
            if (!escribirDevuelve) return false
            if (!ignorarEscritura) listas[lista] = doc
            return true
        }
        override fun accesible(uri: String): Boolean = accesibles?.contains(uri) ?: true
    }

    private fun doc(vararg u: String) = PlaylistDoc("L", u.toList(), 0, 0, null, emptyMap())

    // ---------------- Confirmación individual

    @Test fun confirmar_una_cambia_solo_esa_entrada_y_deja_las_demas() {
        val d = Disco(mutableMapOf("L.json" to doc("a", "b", "c")))
        val p = pend("L.json", 1, "b", cand("nb"))
        assertEquals(RevisionPendientes.Resultado.Aplicada, RevisionPendientes.confirmarUna(p, cand("nb"), d))
        assertEquals(listOf("a", "nb", "c"), d.listas["L.json"]!!.uris)
        assertEquals(1, d.escrituras)
    }

    @Test fun ambiguas_no_se_aplican_sin_una_eleccion_valida() {
        val d = Disco(mutableMapOf("L.json" to doc("a")))
        val p = pend("L.json", 0, "a", cand("n1"), cand("n2"), veredicto = Veredicto.AMBIGUA)
        // Una candidata que NO estaba propuesta no se acepta nunca.
        assertEquals(Motivo.NO_PROPUESTA, (RevisionPendientes.confirmarUna(p, cand("otra"), d) as RevisionPendientes.Resultado.NoAplicada).motivo)
        assertEquals(0, d.escrituras)
        // Una de las dos propuestas sí, y solo cuando la persona la elige.
        assertEquals(RevisionPendientes.Resultado.Aplicada, RevisionPendientes.confirmarUna(p, cand("n2"), d))
        assertEquals(listOf("n2"), d.listas["L.json"]!!.uris)
    }

    // ---------------- Cancelar sin modificar

    @Test fun cancelar_no_escribe_nada_y_quitar_solo_saca_la_revision() {
        val d = Disco(mutableMapOf("L.json" to doc("a", "b")))
        val p1 = pend("L.json", 0, "a", cand("na")); val p2 = pend("L.json", 1, "b", cand("nb"))
        val quitadas = RevisionPendientes.quitar(listOf(p1, p2), p1)
        assertEquals(listOf(p2), quitadas)                             // p1 sale de la revisión
        assertEquals(0, d.escrituras)                                  // y la lista no se tocó
        assertEquals(listOf("a", "b"), d.listas["L.json"]!!.uris)
    }

    // ---------------- Duplicados por posición

    @Test fun duplicados_por_posicion_cada_decision_afecta_solo_su_posicion() {
        val d = Disco(mutableMapOf("L.json" to doc("x", "y", "x")))
        val p0 = pend("L.json", 0, "x", cand("n0")); val p2 = pend("L.json", 2, "x", cand("n2"))
        assertEquals(RevisionPendientes.Resultado.Aplicada, RevisionPendientes.confirmarUna(p2, cand("n2"), d))
        assertEquals(listOf("x", "y", "n2"), d.listas["L.json"]!!.uris)          // la primera «x» NO cambió
        assertEquals(RevisionPendientes.Resultado.Aplicada, RevisionPendientes.confirmarUna(p0, cand("n0"), d))
        assertEquals(listOf("n0", "y", "n2"), d.listas["L.json"]!!.uris)
    }

    // ---------------- Candidata inaccesible

    @Test fun candidata_inaccesible_no_escribe_y_lo_dice() {
        val d = Disco(mutableMapOf("L.json" to doc("a")), accesibles = mutableSetOf())   // nada es accesible
        val p = pend("L.json", 0, "a", cand("na"))
        val r = RevisionPendientes.confirmarUna(p, cand("na"), d) as RevisionPendientes.Resultado.NoAplicada
        assertEquals(Motivo.CANDIDATA_NO_ACCESIBLE, r.motivo)
        assertEquals(0, d.escrituras)
        assertEquals(listOf("a"), d.listas["L.json"]!!.uris)
    }

    // ---------------- Playlist modificada desde el análisis

    @Test fun entrada_cambiada_desde_el_analisis_no_se_aplica() {
        val d = Disco(mutableMapOf("L.json" to doc("otra", "b")))        // en la posición 0 ya no está «a»
        val p = pend("L.json", 0, "a", cand("na"))
        assertEquals(Motivo.ENTRADA_CAMBIADA, (RevisionPendientes.confirmarUna(p, cand("na"), d) as RevisionPendientes.Resultado.NoAplicada).motivo)
        assertEquals(0, d.escrituras)
        assertEquals(listOf("otra", "b"), d.listas["L.json"]!!.uris)
    }

    @Test fun lista_borrada_desde_el_analisis_no_se_crea_de_nuevo() {
        val d = Disco(mutableMapOf("L.json" to null))
        val p = pend("L.json", 0, "a", cand("na"))
        assertEquals(Motivo.LISTA_NO_ENCONTRADA, (RevisionPendientes.confirmarUna(p, cand("na"), d) as RevisionPendientes.Resultado.NoAplicada).motivo)
        assertEquals(0, d.escrituras)
    }

    // ---------------- Fallos de escritura, restauración y verificación

    @Test fun fallo_de_escritura_deja_la_lista_intacta_y_la_cancion_pendiente() {
        val d = Disco(mutableMapOf("L.json" to doc("a")))
        d.escribirLanza = true
        val p = pend("L.json", 0, "a", cand("na"))
        assertEquals(Motivo.ESCRITURA_FALLIDA, (RevisionPendientes.confirmarUna(p, cand("na"), d) as RevisionPendientes.Resultado.NoAplicada).motivo)
        assertEquals(listOf("a"), d.listas["L.json"]!!.uris)
    }

    @Test fun restauracion_en_curso_con_compuerta_cerrada_no_escribe_y_sigue_pendiente() {
        val d = Disco(mutableMapOf("L.json" to doc("a")))
        d.escribirDevuelve = false                                       // la compuerta está cerrada
        val p = pend("L.json", 0, "a", cand("na"))
        assertEquals(Motivo.RESTAURACION_EN_CURSO, (RevisionPendientes.confirmarUna(p, cand("na"), d) as RevisionPendientes.Resultado.NoAplicada).motivo)
        assertEquals(listOf("a"), d.listas["L.json"]!!.uris)
    }

    @Test fun exito_solo_si_la_lectura_de_vuelta_confirma_el_cambio() {
        val d = Disco(mutableMapOf("L.json" to doc("a")))
        d.ignorarEscritura = true                                        // «escribe» pero el disco no cambia
        val p = pend("L.json", 0, "a", cand("na"))
        assertEquals(Motivo.VERIFICACION_FALLIDA, (RevisionPendientes.confirmarUna(p, cand("na"), d) as RevisionPendientes.Resultado.NoAplicada).motivo)
    }

    // ---------------- Cola en curso: la posee el servicio

    @Test fun la_lista_en_curso_nunca_se_escribe_desde_la_revision() {
        val d = Disco(mutableMapOf(PlaylistRepo.CURRENT to doc("a")))
        val p = pend(PlaylistRepo.CURRENT, 0, "a", cand("na"))
        assertEquals(Motivo.COLA_EN_CURSO, (RevisionPendientes.confirmarUna(p, cand("na"), d) as RevisionPendientes.Resultado.NoAplicada).motivo)
        assertEquals(0, d.escrituras)
    }

    @Test fun cola_activa_bloquea_si_no_hay_servicio_o_la_entrada_cambio_o_suena() {
        val p = pend(PlaylistRepo.CURRENT, 2, "b", cand("nb"))
        assertEquals(Motivo.SERVICIO_NO_CONECTADO, ColaActiva.bloqueo(p, conectado = false, totalEnReproductor = 5, uriEnReproductor = "b", indiceActual = 0))
        assertEquals(Motivo.ENTRADA_CAMBIADA, ColaActiva.bloqueo(p, conectado = true, totalEnReproductor = 2, uriEnReproductor = "b", indiceActual = 0))   // índice fuera
        assertEquals(Motivo.ENTRADA_CAMBIADA, ColaActiva.bloqueo(p, conectado = true, totalEnReproductor = 5, uriEnReproductor = "otra", indiceActual = 0)) // otra URI
        assertEquals(Motivo.CANCION_SONANDO, ColaActiva.bloqueo(p, conectado = true, totalEnReproductor = 5, uriEnReproductor = "b", indiceActual = 2))     // no interrumpir
        assertNull(ColaActiva.bloqueo(p, conectado = true, totalEnReproductor = 5, uriEnReproductor = "b", indiceActual = 0))
    }

    @Test fun cola_activa_solo_se_confirma_si_el_disco_tiene_la_candidata_en_esa_posicion() {
        val p = pend(PlaylistRepo.CURRENT, 1, "b", cand("nb"))
        assertTrue(ColaActiva.confirmada(listOf("a", "nb"), p, cand("nb")))
        assertFalse(ColaActiva.confirmada(listOf("a", "b"), p, cand("nb")))   // el servicio aún no guardó
        assertFalse(ColaActiva.confirmada(null, p, cand("nb")))                 // no se pudo leer
    }

    // ---------------- Evidencia e identidad (incluye MediaStore)

    private val refCompleta = TrackMeta(media + "7", "01 Intro.mp3", 1000, 180_000, huella = "H1")

    @Test fun mediastore_con_otro_nombre_contradice_aunque_la_uri_se_abra() {
        assertTrue(Identidad.contradiceDatos(TrackMeta(media + "7", "01 Intro.mp3", 1000), "otra.mp3", 1000))
    }

    @Test fun mediastore_con_otro_tamano_contradice() {
        assertTrue(Identidad.contradiceDatos(TrackMeta(media + "7", "01 Intro.mp3", 1000), "01 Intro.mp3", 999))
    }

    @Test fun mediastore_sin_datos_guardados_no_contradice_pero_tampoco_prueba_nada() {
        val sinDatos = TrackMeta(media + "7", "01 Intro.mp3")                     // respaldo antiguo: solo el nombre
        assertFalse(Identidad.contradiceDatos(TrackMeta(media + "7"), "cualquier.mp3", 5))   // nada que comparar
        // Con solo el nombre coincidente la evidencia es insuficiente, no «comprobada».
        val ev = EvidenciaIdentidad.de(sinDatos, cand("n", b = null, d = null, h = null))
        assertEquals(Evidencia.INSUFICIENTE, ev)
        val texto = EvidenciaIdentidad.texto(ev, sinDatos)
        assertTrue(texto.contains("NO confirmada"))
        assertFalse(texto.lowercase().contains("comprobad"))
    }

    @Test fun huella_fuerte_es_parcial_y_nunca_se_llama_comprobada() {
        val ev = EvidenciaIdentidad.de(refCompleta, cand("n"))
        assertEquals(Evidencia.PARCIAL, ev)
        val texto = EvidenciaIdentidad.texto(ev, refCompleta).lowercase()
        assertFalse(texto.contains("comprobad"))
        assertTrue(texto.contains("no una prueba total"))
    }

    @Test fun datos_que_no_coinciden_son_contradiccion_no_evidencia() {
        assertEquals(Evidencia.CONTRADICE, EvidenciaIdentidad.de(refCompleta, cand("n", b = 5)))
    }

    @Test fun nombre_y_duracion_sin_tamano_ni_huella_es_insuficiente() {
        val probable = TrackMeta(media + "7", "01 Intro.mp3", null, 180_000)
        assertEquals(Evidencia.INSUFICIENTE, EvidenciaIdentidad.de(probable, cand("n", b = null, h = null)))
    }

    // ---------------- Presentación con datos desconocidos

    @Test fun referencia_sin_datos_muestra_desconocido_en_lugar_de_inventar() {
        val p = pend("Rock.json", 4, "u", cand("n"), ref = null)
        val lineas = Presentacion.referencia(p).associateBy { it.etiqueta }
        assertEquals("5", lineas["Posición"]!!.valor)
        assertEquals("Rock", lineas["Lista"]!!.valor)
        assertEquals("desconocido", lineas["Tamaño"]!!.valor)
        assertEquals("desconocida", Presentacion.duracion(null))
        assertEquals(EstadoDato.DESCONOCIDO, lineas["Huella parcial"]!!.estado)
    }

    @Test fun candidata_compara_con_la_referencia_y_marca_lo_desconocido() {
        val ref = TrackMeta(media + "7", "01 Intro.mp3", 1_048_576, null, huella = "H1")   // sin duración
        val c = cand("n", n = "01 Intro.mp3", b = 1_048_576, d = 185_000, h = "H2")
        val l = Presentacion.candidata(ref, c).associateBy { it.etiqueta }
        assertEquals(EstadoDato.COINCIDE, l["Nombre"]!!.estado)
        assertEquals(EstadoDato.COINCIDE, l["Tamaño"]!!.estado)
        assertEquals("1.0 MB", l["Tamaño"]!!.valor)
        assertEquals(EstadoDato.DESCONOCIDO, l["Duración"]!!.estado)        // la referencia no la guardó
        assertEquals("3:05", l["Duración"]!!.valor)
        assertEquals(EstadoDato.NO_COINCIDE, l["Huella parcial"]!!.estado)
    }

    @Test fun candidata_sin_referencia_es_toda_desconocida() {
        val l = Presentacion.candidata(null, cand("n"))
        assertTrue(l.all { it.estado == EstadoDato.DESCONOCIDO })
    }

    // ---------------- Persistencia de la referencia

    @Test fun la_referencia_sobrevive_a_guardar_y_cargar_y_los_archivos_viejos_siguen_cargando() {
        val base = carpeta()
        val ref = TrackMeta(media + "7", "01 Intro.mp3", 1000, 180_000, "T", "A", "H1")
        val p = pend("L.json", 0, media + "7", cand("n"), ref = ref)
        PendientesStore.guardar(base, listOf(p))
        val cargado = PendientesStore.cargar(base).single()
        assertEquals(ref.copy(uri = media + "7"), cargado.referencia)
        // Un archivo anterior, sin «referencia», sigue cargando y la referencia queda nula.
        File(base, "restauracion/pendientes.json").writeText("""{"version":1,"pendientes":[{"lista":"L.json","indice":0,"uriOriginal":"u","nombre":"a.mp3","veredicto":"CONFIRMAR","motivo":"m","nivel":"FUERTE","candidatas":[{"uri":"n","nombre":"a.mp3"}]}]}""")
        val viejo = PendientesStore.cargar(base).single()
        assertNull(viejo.referencia)
        assertEquals("n", viejo.candidatas.single().uri)
    }

    // ---------------- Editar una lista guardada no toca la cola activa

    @Test fun editar_una_lista_guardada_no_altera_la_lista_en_curso() {
        val dir = carpeta()
        val repo = PlaylistRepo(dir)
        repo.save(PlaylistRepo.CURRENT, listOf("cola1", "cola2"), 1, 500)     // la cola en curso existe en disco
        val antes = File(dir, PlaylistRepo.CURRENT).readBytes()
        repo.save("Mezcla", listOf("otra1"), 0, 0)                            // se edita una lista guardada
        repo.save("Mezcla", listOf("otra1", "otra2"), 1, 0)
        assertTrue(File(dir, PlaylistRepo.CURRENT).readBytes().contentEquals(antes))
        assertEquals(listOf("cola1", "cola2"), PlaylistCodec.parse(File(dir, PlaylistRepo.CURRENT).readText()).uris)
    }
}
