package mx.isma.winampbolsillo

import java.io.File
import java.net.URLDecoder
import java.util.Locale

/**
 * Revisión de canciones pendientes, lógica PURA (sin Android) para poder probarla en la JVM.
 *
 * Reglas:
 *  - Ninguna canción cambia sola. Cada cambio es UNA elección de la persona, sobre UNA canción.
 *  - La evidencia nunca se llama «comprobada»: nombre + tamaño + huella PARCIAL es una buena pista, no una prueba total.
 *  - Antes de cambiar se vuelven a consultar los datos de la elegida y se comparan con los que la persona vio.
 *  - Un éxito solo se declara tras leer de vuelta del disco y ver el cambio.
 *  - La lista en curso NO se escribe desde la pantalla: la posee el servicio de reproducción (ver [OperacionCola]).
 */

/** Identidad: ¿lo que hay HOY detrás de una URI contradice lo que el respaldo recuerda? Vale para SAF y MediaStore. */
object Identidad {
    /**
     * Compara solo los datos que el respaldo SÍ guardó. Si no guardó ni nombre ni tamaño no hay nada que contradiga,
     * pero tampoco hay nada que pruebe la identidad: eso lo dice [EvidenciaIdentidad], no esta función.
     */
    fun contradiceDatos(referencia: TrackMeta, nombreActual: String?, bytesActual: Long?): Boolean {
        if (referencia.nombre == null && referencia.bytes == null) return false
        val porNombre = referencia.nombre != null && nombreActual != null &&
            TrackMatcher.norm(referencia.nombre) != TrackMatcher.norm(nombreActual)
        val porTamano = referencia.bytes != null && bytesActual != null && referencia.bytes != bytesActual
        return porNombre || porTamano
    }
}

/** Qué tanto respalda la evidencia que una candidata sea la canción esperada. */
enum class Evidencia { CONTRADICE, INSUFICIENTE, PARCIAL }

object EvidenciaIdentidad {
    fun de(referencia: TrackMeta, c: Candidate): Evidencia = when (TrackMatcher.nivel(referencia, c)) {
        Nivel.DESCARTADA -> Evidencia.CONTRADICE
        Nivel.FUERTE -> Evidencia.PARCIAL
        Nivel.PROBABLE, Nivel.DUDOSA -> Evidencia.INSUFICIENTE
    }

    /** Texto para la persona. Ninguno usa la palabra «comprobada». */
    fun texto(ev: Evidencia, referencia: TrackMeta): String = if (ev == Evidencia.INSUFICIENTE && ReferenciaM3u.es(referencia.uri))
        "Identidad NO confirmada: la lista M3U solo aporta la ruta, y coincide el nombre del archivo."
    else when (ev) {
        Evidencia.CONTRADICE -> "Hay datos que no coinciden: no parece ser esta canción."
        Evidencia.PARCIAL -> "Coinciden nombre, tamaño y huella parcial. Es una buena pista, pero no una prueba total."
        Evidencia.INSUFICIENTE ->
            if (referencia.bytes == null && referencia.huella == null)
                "Identidad NO confirmada: el respaldo no guardó tamaño ni huella de esta canción."
            else "Identidad NO confirmada: no hay suficientes datos que coincidan."
    }
}

/** ¿La candidata sigue siendo la que la persona vio? [actual] es lo que dice el archivo AHORA (null = no se puede abrir). */
sealed class Revalidacion {
    object Vigente : Revalidacion()
    object NoAccesible : Revalidacion()
    class Cambio(val actual: Candidate, val contradice: Boolean) : Revalidacion()

    companion object {
        /** Un dato que se mostró y hoy es distinto o ya no se puede leer invalida la confirmación. Desconocido sigue siendo desconocido. */
        fun de(referencia: TrackMeta?, mostrada: Candidate, actual: Candidate?): Revalidacion {
            if (actual == null) return NoAccesible
            val contradice = referencia != null && TrackMatcher.contradice(referencia, actual)
            val cambio = TrackMatcher.norm(mostrada.nombre) != TrackMatcher.norm(actual.nombre) ||
                (mostrada.bytes != null && mostrada.bytes != actual.bytes) ||
                (mostrada.duracionMs != null && mostrada.duracionMs != actual.duracionMs) ||
                (mostrada.huella != null && mostrada.huella != actual.huella)
            return if (cambio || contradice) Cambio(actual, contradice) else Vigente
        }
    }
}

/**
 * Dónde está un archivo, para DISTINGUIR candidatas. No prueba identidad. Solo se traduce a carpeta la forma conocida del
 * almacenamiento del teléfono o de una tarjeta; con cualquier otro proveedor se muestra la URI completa, sin inventar ruta.
 */
object Ubicacion {
    private const val ALMACENAMIENTO = "content://com.android.externalstorage.documents/"
    private val tarjeta = Regex("[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}")

    fun de(uri: String): String = carpeta(uri)?.let { "Carpeta: $it" } ?: "Ruta no disponible. Identificador: $uri"

    private fun carpeta(uri: String): String? {
        if (!uri.startsWith(ALMACENAMIENTO) || "/document/" !in uri) return null
        val id = runCatching { URLDecoder.decode(uri.substringAfterLast("/document/").replace("+", "%2B"), "UTF-8") }.getOrNull() ?: return null
        val volumen = id.substringBefore(':', "")
        val raiz = when {
            volumen == "primary" -> "Almacenamiento interno"
            tarjeta.matches(volumen) -> "Tarjeta $volumen"
            else -> return null
        }
        val dentro = id.substringAfter(':').substringBeforeLast('/', "")
        return if (dentro.isEmpty()) raiz else "$raiz/$dentro"
    }
}

/** Una línea de la vista: qué dato es, su valor y si coincide con la referencia. */
enum class EstadoDato { DATO, COINCIDE, NO_COINCIDE, DESCONOCIDO }
class Linea(val etiqueta: String, val valor: String, val estado: EstadoDato)

object Presentacion {
    fun texto(lineas: List<Linea>): String = lineas.joinToString("\n") { l ->
        val estado = when (l.estado) {
            EstadoDato.COINCIDE -> " (coincide)"
            EstadoDato.NO_COINCIDE -> " (no coincide)"
            EstadoDato.DATO, EstadoDato.DESCONOCIDO -> ""
        }
        "${l.etiqueta}: ${l.valor}$estado"
    }

    /** Bloque de una candidata en el detalle. [numero] empieza en 1 y es el mismo en la elección y la confirmación. */
    fun detalle(numero: Int, referencia: TrackMeta?, mostrarRef: TrackMeta, c: Candidate): String =
        "Candidata $numero: ${c.nombre}\n${Ubicacion.de(c.uri)}\n${texto(candidata(referencia, c))}\n" +
            EvidenciaIdentidad.texto(EvidenciaIdentidad.de(mostrarRef, c), mostrarRef)

    fun opcion(numero: Int, referencia: TrackMeta, c: Candidate): String {
        val corto = when (EvidenciaIdentidad.de(referencia, c)) {
            Evidencia.PARCIAL -> "pista parcial"
            Evidencia.INSUFICIENTE -> "identidad no confirmada"
            Evidencia.CONTRADICE -> "datos distintos"
        }
        return "$numero. ${c.nombre} · $corto\n${Ubicacion.de(c.uri)}"
    }

    fun confirmacion(p: Pendiente, referencia: TrackMeta, numero: Int, c: Candidate): String =
        "Solo cambiará la canción de la posición ${p.indice + 1} de «${p.lista.removeSuffix(".json")}» " +
            "(${p.nombre ?: "sin nombre"}) por la candidata $numero: «${c.nombre}».\n${Ubicacion.de(c.uri)}\n" +
            "Ninguna otra canción cambia.\n\n${EvidenciaIdentidad.texto(EvidenciaIdentidad.de(referencia, c), referencia)}"

    fun tamano(bytes: Long?): String =
        bytes?.let { String.format(Locale.ROOT, "%.1f MB", it / 1_048_576.0) } ?: "desconocido"

    fun duracion(ms: Long?): String =
        ms?.let { String.format(Locale.ROOT, "%d:%02d", it / 60_000, (it / 1000) % 60) } ?: "desconocida"

    /** Datos de la entrada original, con «desconocido» donde el respaldo no los guardó. */
    fun referencia(p: Pendiente, nombreLista: String = p.lista.removeSuffix(".json")): List<Linea> {
        val r = p.referencia
        fun dato(etiqueta: String, valor: String?) =
            if (valor == null) Linea(etiqueta, "desconocido", EstadoDato.DESCONOCIDO) else Linea(etiqueta, valor, EstadoDato.DATO)
        return listOf(
            Linea("Lista", p.lista.removeSuffix(".json"), EstadoDato.DATO),
            Linea("Posición", "${p.indice + 1}", EstadoDato.DATO),
            dato("Nombre", r?.nombre ?: p.nombre),
            dato("Tamaño", r?.bytes?.let { tamano(it) }),
            dato("Duración", r?.duracionMs?.let { duracion(it) }),
            dato("Huella parcial", if (r?.huella == null) null else "guardada"),
        ) + listOfNotNull(
            ReferenciaM3u.original(p.uriOriginal)?.let { Linea("Ruta en la lista importada", it, EstadoDato.DATO) },
            r?.titulo?.takeIf { ReferenciaM3u.es(p.uriOriginal) }?.let { Linea("Título en la lista importada", it, EstadoDato.DATO) },
        )
    }

    /** Datos de una candidata comparados con la referencia. Lo que no se puede comparar queda como desconocido. */
    fun candidata(referencia: TrackMeta?, c: Candidate): List<Linea> {
        val ref = referencia ?: TrackMeta("")
        val nombre = when {
            ref.nombre == null -> Linea("Nombre", c.nombre, EstadoDato.DESCONOCIDO)
            TrackMatcher.norm(ref.nombre) == TrackMatcher.norm(c.nombre) -> Linea("Nombre", c.nombre, EstadoDato.COINCIDE)
            else -> Linea("Nombre", c.nombre, EstadoDato.NO_COINCIDE)
        }
        val tamano = when {
            ref.bytes == null || c.bytes == null -> Linea("Tamaño", c.bytes?.let { tamano(it) } ?: "desconocido", EstadoDato.DESCONOCIDO)
            ref.bytes == c.bytes -> Linea("Tamaño", tamano(c.bytes), EstadoDato.COINCIDE)
            else -> Linea("Tamaño", tamano(c.bytes), EstadoDato.NO_COINCIDE)
        }
        val duracion = when {
            ref.duracionMs == null || c.duracionMs == null -> Linea("Duración", c.duracionMs?.let { duracion(it) } ?: "desconocida", EstadoDato.DESCONOCIDO)
            Math.abs(ref.duracionMs - c.duracionMs) <= TrackMatcher.TOLERANCIA_DURACION_MS -> Linea("Duración", duracion(c.duracionMs), EstadoDato.COINCIDE)
            else -> Linea("Duración", duracion(c.duracionMs), EstadoDato.NO_COINCIDE)
        }
        val huella = when {
            ref.huella == null || c.huella == null -> Linea("Huella parcial", if (c.huella == null) "no calculada" else "calculada", EstadoDato.DESCONOCIDO)
            ref.huella == c.huella -> Linea("Huella parcial", "coincide", EstadoDato.COINCIDE)
            else -> Linea("Huella parcial", "no coincide", EstadoDato.NO_COINCIDE)
        }
        return listOf(nombre, tamano, duracion, huella)
    }
}

/** Razones por las que un cambio NO queda hecho. Siempre se dicen a la persona; nunca se ocultan. */
enum class Motivo(val texto: String) {
    NO_PROPUESTA("Esa canción no es una de las propuestas."),
    ENTRADA_CAMBIADA("La lista cambió desde que se revisó esta canción. No cambié nada. Vuelve a reconectar la carpeta para revisarla."),
    LISTA_NO_ENCONTRADA("No encontré la lista. No cambié nada."),
    CANDIDATA_NO_ACCESIBLE("No puedo abrir ese archivo ahora. No cambié nada."),
    CANDIDATA_CAMBIO("Ese archivo cambió desde que lo viste. No cambié nada: revisa los datos actualizados."),
    RESTAURACION_EN_CURSO("Hay una restauración en curso o sin terminar de cargar. Inténtalo cuando termine."),
    ESCRITURA_FALLIDA("No pude guardar el cambio. La lista quedó como estaba."),
    VERIFICACION_FALLIDA("El cambio no quedó confirmado en disco. Sigue por revisar."),
    SIN_GUARDAR("El cambio está en la cola pero todavía no se confirmó guardado. Queda en la revisión para reintentar."),
    COLA_EN_CURSO("La lista en curso se cambia desde la reproducción."),
    SERVICIO_NO_CONECTADO("La reproducción no está conectada. Abre la app e inténtalo de nuevo."),
    CANCION_SONANDO("Esa canción está sonando. Confírmala cuando termine o cambie."),
    EN_RADIO("Estás escuchando la radio. Vuelve a tu música y revísala otra vez."),
}

/** En qué quedó un cambio pedido a la cola en curso. */
enum class EstadoCambio { PERSISTIDO, SOLO_EN_MEMORIA, NO_APLICADO, ENTRADA_CAMBIADA, SIN_DATOS }

object RevisionPendientes {

    sealed class Resultado {
        object Aplicada : Resultado()
        class NoAplicada(val motivo: Motivo) : Resultado()
    }

    /** Operaciones de disco, inyectables para probar cada fallo por separado. */
    interface Puertos {
        /** La lista tal como está en disco, o null si no existe o no se puede leer. */
        fun leer(lista: String): PlaylistDoc?
        /** Escribe la lista bajo la compuerta. false = la compuerta está cerrada (no se escribió). Lanza si la escritura falla. */
        fun escribir(lista: String, doc: PlaylistDoc): Boolean
        /** Datos que tiene AHORA el archivo de la candidata, o null si no se puede abrir. */
        fun consultar(c: Candidate, referencia: TrackMeta?): Candidate?
    }

    /**
     * ¿La entrada sigue siendo la que se analizó? Misma URI en la misma posición. Si la canción estaba repetida y la lista
     * cambió de cualquier forma, no se puede saber cuál copia es cuál: se pide revisar de nuevo.
     */
    fun vigente(p: Pendiente, uris: List<String>): Boolean {
        if (p.indice !in uris.indices || uris[p.indice] != p.uriOriginal) return false
        val repetida = p.copias > 1 || uris.count { it == p.uriOriginal } > 1
        return !(repetida && p.firma != null && p.firma != ColaFirma.de(uris))
    }

    /** La candidata [mostrada] ya no vale tal como se mostró: se actualiza con lo de ahora, o pasa a «anteriores». */
    fun conCandidataActualizada(p: Pendiente, mostrada: Candidate, r: Revalidacion): Pendiente {
        val nueva = (r as? Revalidacion.Cambio)?.takeIf { !it.contradice }?.actual
        if (r is Revalidacion.Vigente) return p
        val cands = if (nueva != null) p.candidatas.map { if (it.uri == mostrada.uri) nueva else it }
        else p.candidatas.filter { it.uri != mostrada.uri }
        val anteriores = (listOf(mostrada) + p.anteriores).distinctBy { it.uri }
            .filter { a -> cands.none { it.uri == a.uri } }
        val veredicto = when (cands.size) { 0 -> Veredicto.PERDIDA; 1 -> Veredicto.CONFIRMAR; else -> Veredicto.AMBIGUA }
        val nivel = cands.singleOrNull()?.let { c -> p.referencia?.let { TrackMatcher.nivel(it, c) } } ?: Nivel.DUDOSA
        return p.copy(candidatas = cands, anteriores = anteriores, veredicto = veredicto, nivel = nivel)
    }

    /**
     * Cambia UNA canción de una lista GUARDADA y lleva el registro de pendientes en [base]. Orden: propuesta → no es la cola
     * en curso → datos actuales de la candidata → entrada sin cambios → escritura → lectura de vuelta.
     */
    fun confirmarGuardada(base: File, p: Pendiente, mostrada: Candidate, puertos: Puertos): Resultado {
        if (p.candidatas.none { it.uri == mostrada.uri }) return Resultado.NoAplicada(Motivo.NO_PROPUESTA)
        if (p.lista == PlaylistRepo.CURRENT) return Resultado.NoAplicada(Motivo.COLA_EN_CURSO)
        val rev = Revalidacion.de(p.referencia, mostrada, puertos.consultar(mostrada, p.referencia))
        if (rev != Revalidacion.Vigente) {
            PendientesStore.actualizar(base, conCandidataActualizada(p, mostrada, rev))
            return Resultado.NoAplicada(if (rev == Revalidacion.NoAccesible) Motivo.CANDIDATA_NO_ACCESIBLE else Motivo.CANDIDATA_CAMBIO)
        }
        // Leer, validar, escribir y releer van juntos: sin restauración en medio y sin otro escritor de listas en medio.
        var resultado: Resultado = Resultado.NoAplicada(Motivo.RESTAURACION_EN_CURSO)
        ColaGuard.intentarEscribir { resultado = CandadoListas.con { cambiarEnLista(base, p, mostrada, puertos) } }
        return resultado
    }

    private fun cambiarEnLista(base: File, p: Pendiente, mostrada: Candidate, puertos: Puertos): Resultado {
        val doc = puertos.leer(p.lista) ?: return Resultado.NoAplicada(Motivo.LISTA_NO_ENCONTRADA)
        if (!vigente(p, doc.uris)) return Resultado.NoAplicada(Motivo.ENTRADA_CAMBIADA)
        val nuevo = Reconectar.aplicar(doc, p, mostrada) ?: return Resultado.NoAplicada(Motivo.ENTRADA_CAMBIADA)
        val escrito = try { puertos.escribir(p.lista, nuevo) } catch (e: Exception) { return Resultado.NoAplicada(Motivo.ESCRITURA_FALLIDA) }
        if (!escrito) return Resultado.NoAplicada(Motivo.RESTAURACION_EN_CURSO)
        val leido = puertos.leer(p.lista)
        if (leido == null || leido.uris.getOrNull(p.indice) != mostrada.uri) return Resultado.NoAplicada(Motivo.VERIFICACION_FALLIDA)
        // La lista ya quedó guardada; si falla el registro, la siguiente revisión la verá como «cambiada» y se podrá quitar.
        runCatching { PendientesStore.resuelto(base, p, leido.uris) }
        return Resultado.Aplicada
    }

    /** ¿En qué quedó el cambio pedido? [disco] y [memoria] son las URIs de la cola (null = no disponibles). */
    fun estado(p: Pendiente, disco: List<String>?, memoria: List<String>?): EstadoCambio {
        val pedida = p.solicitada
        if (pedida != null && disco?.getOrNull(p.indice) == pedida) return EstadoCambio.PERSISTIDO
        if (pedida != null && memoria?.getOrNull(p.indice) == pedida) return EstadoCambio.SOLO_EN_MEMORIA
        val actual = memoria ?: disco ?: return EstadoCambio.SIN_DATOS
        return if (vigente(p, actual)) EstadoCambio.NO_APLICADO else EstadoCambio.ENTRADA_CAMBIADA
    }

    /**
     * Antes de mostrar la revisión: cierra los cambios que ya llegaron al disco (guardado tardío) y suelta los que nunca se
     * aplicaron (por ejemplo, la app se cerró). No toca ninguna lista ni la cola.
     */
    fun reconciliar(base: File, disco: List<String>?, memoria: List<String>?): List<Pendiente> {
        for (p in PendientesStore.cargar(base)) {
            if (p.lista != PlaylistRepo.CURRENT || p.solicitada == null) continue
            // Sin conocer la memoria del reproductor no se concluye que el cambio «no se aplicó»: solo vale lo que ya está en disco.
            if (memoria == null && estado(p, disco, null) != EstadoCambio.PERSISTIDO) continue
            when (estado(p, disco, memoria)) {
                EstadoCambio.PERSISTIDO -> PendientesStore.resuelto(base, p, disco!!)
                EstadoCambio.NO_APLICADO -> PendientesStore.actualizar(base, p.copy(solicitada = null))
                EstadoCambio.SOLO_EN_MEMORIA, EstadoCambio.ENTRADA_CAMBIADA, EstadoCambio.SIN_DATOS -> Unit
            }
        }
        return PendientesStore.cargar(base)
    }
}

/** Las listas reales en [dir]. La usa la app (y las pruebas); [datos] es la única parte que necesita Android. */
class PuertosArchivo(private val dir: File, private val datos: (Candidate, TrackMeta?) -> Candidate?) : RevisionPendientes.Puertos {
    // Si la lista ya no existe no se lee su copia .bak: eso la haría reaparecer.
    override fun leer(lista: String): PlaylistDoc? = File(dir, lista).takeIf { it.exists() }
        ?.let { f -> runCatching { AtomicFiles.read(f) { PlaylistCodec.parse(it) } }.getOrNull()?.valor }

    override fun escribir(lista: String, doc: PlaylistDoc): Boolean {
        AtomicFiles.write(File(dir, lista), PlaylistCodec.write(doc), conCopia = true)
        return true
    }

    override fun consultar(c: Candidate, referencia: TrackMeta?): Candidate? = datos(c, referencia)
}

/** La cola en memoria, tal como la expone su dueño (PlaybackService). Todo se llama en el hilo del reproductor. */
interface ReproductorCola {
    fun uris(): List<String>
    fun indiceActual(): Int
    /** Sustituye solo esa entrada, sin tocar el resto, la canción actual, la posición ni el estado de reproducción. */
    fun reemplazar(indice: Int, uri: String)
    /** Guarda la cola de ahora; [alTerminar] llega (quizá tarde, en otro hilo) cuando ese guardado terminó, bien o mal. */
    fun guardar(alTerminar: () -> Unit)
}

/**
 * Cambio de UNA canción de la cola en curso, en tres estados distintos: SOLICITADO (anotado en el pendiente), APLICADO EN
 * MEMORIA y PERSISTIDO (visto en disco). Solo el tercero es éxito. Las comprobaciones y el reemplazo ocurren seguidos en
 * el hilo del reproductor y con la compuerta de restauración tomada, así que no pueden quedar obsoletos entre sí.
 */
object OperacionCola {
    fun cambiar(
        base: File, p: Pendiente, mostrada: Candidate, revalidacion: Revalidacion, cola: ReproductorCola?,
        leerDisco: () -> List<String>?, alTerminar: (RevisionPendientes.Resultado) -> Unit,
    ) {
        fun no(m: Motivo) = alTerminar(RevisionPendientes.Resultado.NoAplicada(m))
        if (p.candidatas.none { it.uri == mostrada.uri }) return no(Motivo.NO_PROPUESTA)
        if (revalidacion != Revalidacion.Vigente) {
            PendientesStore.actualizar(base, RevisionPendientes.conCandidataActualizada(p, mostrada, revalidacion))
            return no(if (revalidacion == Revalidacion.NoAccesible) Motivo.CANDIDATA_NO_ACCESIBLE else Motivo.CANDIDATA_CAMBIO)
        }
        if (cola == null) return no(Motivo.SERVICIO_NO_CONECTADO)
        if (ColaGuard.congelada()) return no(Motivo.RESTAURACION_EN_CURSO)
        if (!RevisionPendientes.vigente(p, cola.uris())) return no(Motivo.ENTRADA_CAMBIADA)
        if (p.indice == cola.indiceActual()) return no(Motivo.CANCION_SONANDO)
        val anotado = p.copy(solicitada = mostrada.uri)
        if (!PendientesStore.actualizar(base, anotado)) return no(Motivo.ESCRITURA_FALLIDA)
        if (!ColaGuard.intentarEscribir { cola.reemplazar(p.indice, mostrada.uri) }) {
            PendientesStore.actualizar(base, p)
            return no(Motivo.RESTAURACION_EN_CURSO)
        }
        persistir(base, anotado, cola, leerDisco, alTerminar)
    }

    /** Vuelve a pedir el guardado de un cambio que ya está en memoria. No modifica la cola: no puede pisar cambios posteriores. */
    fun reintentar(
        base: File, p: Pendiente, cola: ReproductorCola?, leerDisco: () -> List<String>?,
        alTerminar: (RevisionPendientes.Resultado) -> Unit,
    ) {
        fun no(m: Motivo) = alTerminar(RevisionPendientes.Resultado.NoAplicada(m))
        if (cola == null) return no(Motivo.SERVICIO_NO_CONECTADO)
        if (ColaGuard.congelada()) return no(Motivo.RESTAURACION_EN_CURSO)
        if (p.solicitada == null || cola.uris().getOrNull(p.indice) != p.solicitada) return no(Motivo.ENTRADA_CAMBIADA)
        persistir(base, p, cola, leerDisco, alTerminar)
    }

    private fun persistir(
        base: File, p: Pendiente, cola: ReproductorCola, leerDisco: () -> List<String>?,
        alTerminar: (RevisionPendientes.Resultado) -> Unit,
    ) {
        cola.guardar {
            val disco = runCatching(leerDisco).getOrNull()
            if (disco != null && disco.getOrNull(p.indice) == p.solicitada) {
                runCatching { PendientesStore.resuelto(base, p, disco) }
                alTerminar(RevisionPendientes.Resultado.Aplicada)
            } else alTerminar(RevisionPendientes.Resultado.NoAplicada(Motivo.SIN_GUARDAR))
        }
    }
}
