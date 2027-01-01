package mx.isma.winampbolsillo

import java.io.File

/*
 * Conservar lo que permite RECONOCER una canción más adelante (nombre de archivo, tamaño, duración, título, artista y la
 * huella parcial que ya existiera). Lógica pura: sin Android, para poder probarla en la JVM.
 *
 * Reglas:
 *  - Un dato guardado nunca se reemplaza por otro ni por un vacío. Los datos nuevos solo llenan huecos.
 *  - Si lo nuevo CONTRADICE lo guardado (otra canción detrás de la misma dirección), no se mezcla nada.
 *  - Estos datos sirven para proponer candidatas. Nunca cambian una canción por otra.
 *  - «original» (qué era la entrada antes de que la persona confirmara otra) no es un dato del archivo: pertenece a UNA
 *    entrada. Nunca se presta a otra; cuando solo hay direcciones, lo decide [Historial].
 */
object Reconocimiento {
    private fun texto(s: String?) = s?.takeIf { it.isNotBlank() }
    private fun numero(n: Long?) = n?.takeIf { it > 0 }

    fun vacia(m: TrackMeta): Boolean = texto(m.nombre) == null && numero(m.bytes) == null && numero(m.duracionMs) == null &&
        texto(m.titulo) == null && texto(m.artista) == null && texto(m.huella) == null && m.original == null

    /** Falta lo mínimo para proponer candidatas con fundamento: nombre de archivo y tamaño. */
    fun incompleta(m: TrackMeta): Boolean = texto(m.nombre) == null || numero(m.bytes) == null

    /** ¿Nada de lo que ambas saben se contradice? Lo desconocido no contradice. */
    fun compatibles(a: TrackMeta, b: TrackMeta): Boolean {
        val na = texto(a.nombre); val nb = texto(b.nombre)
        if (na != null && nb != null && TrackMatcher.norm(na) != TrackMatcher.norm(nb)) return false
        val ta = numero(a.bytes); val tb = numero(b.bytes)
        if (ta != null && tb != null && ta != tb) return false
        val ha = texto(a.huella); val hb = texto(b.huella)
        if (ha != null && hb != null && ha != hb) return false
        val da = numero(a.duracionMs); val db = numero(b.duracionMs)
        return da == null || db == null || Math.abs(da - db) <= TrackMatcher.TOLERANCIA_DURACION_MS
    }

    /**
     * [propia] manda: [otra] solo llena sus huecos, y solo si no la contradice. La dirección y el «original» siguen siendo
     * los de [propia]: el historial de otra entrada no se toma nunca.
     */
    fun completar(propia: TrackMeta, otra: TrackMeta?): TrackMeta {
        if (otra == null || !compatibles(propia, otra)) return propia
        return propia.copy(
            nombre = texto(propia.nombre) ?: texto(otra.nombre), bytes = numero(propia.bytes) ?: numero(otra.bytes),
            duracionMs = numero(propia.duracionMs) ?: numero(otra.duracionMs), titulo = texto(propia.titulo) ?: texto(otra.titulo),
            artista = texto(propia.artista) ?: texto(otra.artista), huella = texto(propia.huella) ?: texto(otra.huella),
        )
    }

    /**
     * Los datos que corresponden a [uris], tomados de [previas]. Si las direcciones no cambiaron se devuelven tal cual. Si
     * cambiaron, los datos del ARCHIVO pasan por orden de aparición (la primera copia de una dirección recibe los de la
     * primera anterior, etc.; una copia de más, los de la última) y el «original» lo asigna [Historial].
     */
    fun alinear(uris: List<String>, previas: List<TrackMeta>?): List<TrackMeta> {
        if (previas.isNullOrEmpty()) return uris.map { TrackMeta(it) }
        if (previas.size == uris.size && uris.indices.all { previas[it].uri == uris[it] }) return previas
        val porUri = previas.groupBy { it.uri }
        val usadas = HashMap<String, Int>()
        val historial = Historial.asignar(previas, uris)
        return uris.mapIndexed { i, u ->
            val copias = porUri[u] ?: return@mapIndexed TrackMeta(u)
            val k = usadas[u] ?: 0; usadas[u] = k + 1
            copias.getOrElse(k) { copias.last() }.copy(original = historial[i])
        }
    }

    /** Lo que se sabe de cada dirección juntando varias listas. Si dos fuentes se contradicen, de esa dirección no se usa nada. */
    fun indice(fuentes: Iterable<List<TrackMeta>>): Map<String, TrackMeta> {
        val out = HashMap<String, TrackMeta>(); val dudosas = HashSet<String>()
        for (f in fuentes) for (entrada in f) {
            val m = entrada.copy(original = null)     // lo que se junta por dirección describe el archivo, no una entrada
            if (vacia(m) || m.uri in dudosas) continue
            val antes = out[m.uri]
            when {
                antes == null -> out[m.uri] = m
                compatibles(antes, m) -> out[m.uri] = completar(antes, m)
                else -> { out.remove(m.uri); dudosas.add(m.uri) }
            }
        }
        return out
    }

    /** Sin ningún dato no se escribe la sección «pistas» (el archivo queda como el formato anterior). */
    fun oNada(pistas: List<TrackMeta>): List<TrackMeta>? = pistas.takeIf { l -> l.any { !vacia(it) } }
}

/**
 * A qué entrada nueva le corresponde cada «original» cuando solo se conocen las direcciones (la cola). Se reconocen UNA
 * operación a la vez, que es como se guarda la cola: quitar una canción, insertar un bloque, mover una o reemplazar una.
 * Se prueban TODAS las formas de explicar el cambio y una posición conserva el historial solo si todas dan el mismo; si no
 * (por ejemplo, dos copias seguidas de la misma canción), o el cambio no es una de esas operaciones, se queda sin él:
 * es preferible perder el historial a presentar una suposición como cierta.
 */
object Historial {
    /** Más formas de explicar un movimiento que estas (tramos largos de la misma canción) se tratan como «no se sabe». */
    private const val MAX_MOVIMIENTOS = 64

    fun asignar(previas: List<TrackMeta>, uris: List<String>): List<TrackMeta?> {
        val m = previas.size; val n = uris.size
        if (previas.all { it.original == null }) return List(n) { null }
        val antes = previas.map { it.uri }
        if (antes == uris) return previas.map { it.original }
        var pre = 0; while (pre < m && pre < n && antes[pre] == uris[pre]) pre++
        var suf = 0; while (suf < m && suf < n && antes[m - 1 - suf] == uris[n - 1 - suf]) suf++

        val historial = MutableList<TrackMeta?>(n) { null }
        val firme = BooleanArray(n) { true }
        var explicaciones = 0
        /** [de]: para cada posición nueva, de qué posición anterior viene (-1 = entrada nueva). */
        fun explicar(de: (Int) -> Int) {
            for (j in 0 until n) {
                val i = de(j); val h = if (i < 0) null else previas[i].original
                if (explicaciones == 0) historial[j] = h else if (historial[j] != h) firme[j] = false
            }
            explicaciones++
        }

        // Quitar una o insertar un tramo: el punto k puede ser cualquiera de [desde, hasta]. Probarlos todos costaba
        // longitud × longitud con muchas repetidas seguidas (KOS-23); por posición solo hay tres casos posibles.
        if (n == m - 1) {
            val desde = maxOf(0, m - 1 - suf); val hasta = minOf(pre, m - 1)
            if (desde > hasta) return List(n) { null }
            return List(n) { j ->
                unico(hasta > j, { previas[j].original }, false, desde <= j, { previas[j + 1].original })
            }
        }
        if (n > m) {
            val d = n - m; val desde = maxOf(0, m - suf); val hasta = minOf(pre, m)
            if (desde > hasta) return List(n) { null }
            return List(n) { j ->
                unico(hasta > j, { previas[j].original }, maxOf(desde, j - d + 1) <= minOf(hasta, j),
                    desde <= j - d, { previas[j - d].original })
            }
        }
        when {
            n == m -> {
                val f = pre; val l = n - 1 - suf      // primera y última posición que cambiaron
                if (f == l) explicar { j -> if (j == f) -1 else j }
                else movimientos(antes, uris, f, l)?.forEach { (p, q) ->
                    explicar { j -> when {
                        j == q -> p
                        p < q && j >= p && j < q -> j + 1
                        p > q && j > q && j <= p -> j - 1
                        else -> j
                    } }
                }
            }
        }
        return List(n) { if (explicaciones > 0 && firme[it]) historial[it] else null }
    }

    /**
     * El historial de una posición entre las tres formas de explicarla (se queda donde estaba, es nueva, o se desplazó):
     * solo se conserva si todas las posibles dan lo mismo.
     */
    private inline fun unico(igual: Boolean, deIgual: () -> TrackMeta?, nueva: Boolean, corrida: Boolean, deCorrida: () -> TrackMeta?): TrackMeta? {
        val a = if (igual) deIgual() else null
        val b = if (corrida) deCorrida() else null
        return when {
            nueva -> null                          // una explicación dice «entrada nueva»: cualquier otro valor discrepa
            igual && corrida -> a.takeIf { it == b }
            igual -> a
            else -> b
        }
    }

    /** Todos los «mover de p a q» que convierten [antes] en [uris]. null si son demasiados para revisarlos. */
    private fun movimientos(antes: List<String>, uris: List<String>, f: Int, l: Int): List<Pair<Int, Int>>? {
        val n = antes.size
        fun tramoAbajo(desde: Int): Int { var i = desde; while (i > 0 && antes[i - 1] == antes[i]) i--; return i }
        fun tramoArriba(desde: Int): Int { var i = desde; while (i < n - 1 && antes[i + 1] == antes[i]) i++; return i }
        val haciaAbajo = (tramoAbajo(f)..f) to (l..tramoArriba(minOf(l + 1, n - 1)))     // p <= f, q >= l
        val haciaArriba = (l..tramoArriba(l)) to (tramoAbajo(maxOf(f - 1, 0))..f)        // p >= l, q <= f
        val pares = listOf(haciaAbajo, haciaArriba)
        if (pares.sumOf { (ps, qs) -> (ps.last - ps.first + 1).toLong() * (qs.last - qs.first + 1) } > MAX_MOVIMIENTOS) return null
        val out = ArrayList<Pair<Int, Int>>()
        for ((ps, qs) in pares) for (p in ps) for (q in qs) {
            if (p == q) continue
            val vale = uris.indices.all { j ->
                uris[j] == antes[when {
                    j == q -> p
                    p < q && j >= p && j < q -> j + 1
                    p > q && j > q && j <= p -> j - 1
                    else -> j
                }]
            }
            if (vale) out.add(p to q)
        }
        return out
    }
}

/**
 * Lo aprendido durante una sesión de edición, por dirección: así «Quitar» y «Deshacer» no pierden datos que llegaron al
 * disco después de abrir la pantalla. Solo llena huecos. No es segura entre hilos: la usa un solo hilo.
 */
class MemoriaReconocimiento {
    private val porUri = HashMap<String, TrackMeta>()
    fun aprender(pistas: List<TrackMeta>?) {
        for (m in pistas.orEmpty()) if (!Reconocimiento.vacia(m)) porUri[m.uri] = porUri[m.uri]?.let { Reconocimiento.completar(m, it) } ?: m
    }
    fun completar(entradas: List<TrackMeta>): List<TrackMeta> = entradas.map { Reconocimiento.completar(it, porUri[it.uri]) }
}

/** El archivo de la cola en curso. Lo escribe solo su dueño (QueueStore, en nombre de PlaybackService). */
/** Cancelar y reanudar el completado de datos (KOS-07). Lo pedido antes de cancelar ya no vale después. */
class ControlBarrido {
    private val cancelaciones = java.util.concurrent.atomic.AtomicInteger()
    /** La persona canceló: no se vuelve a recorrer todo solo hasta que lo reanude o reabra la app. */
    @Volatile var cancelado = false
        private set
    fun turno(): Int = cancelaciones.get()
    fun vigente(turno: Int) = turno == cancelaciones.get()
    fun cancelar() { cancelado = true; cancelaciones.incrementAndGet() }
    /** true si de verdad estaba cancelado: solo entonces hay que volver a recorrer. */
    @Synchronized fun reanudar(): Boolean = cancelado.also { cancelado = false }
}

object ContenidoCola {
    /**
     * Guarda las direcciones de la cola conservando lo que se sabía de cada una. Si la persona acaba de confirmar una
     * candidata para una posición, esa entrada pasa a describir el archivo elegido y guarda lo anterior en «original».
     * Devuelve true si a alguna entrada todavía le falta nombre o tamaño.
     */
    fun guardar(
        dirListas: File, base: File, uris: List<String>, index: Int, positionMs: Long,
        escribir: (File, String) -> Unit = { f, t -> AtomicFiles.write(f, t, conCopia = true) },
    ): Boolean = CandadoListas.con {
        val f = File(dirListas, PlaylistRepo.CURRENT)
        val previo = if (f.exists()) runCatching { AtomicFiles.read(f) { PlaylistCodec.parse(it) } }.getOrNull()?.valor else null
        val pistas = Reconocimiento.alinear(uris, previo?.pistas).toMutableList()
        val pedidos = runCatching { PendientesStore.cargar(base) }.getOrDefault(emptyList())
            .filter { it.lista == PlaylistRepo.CURRENT && it.solicitada != null }
        for (p in pedidos) {
            if (uris.getOrNull(p.indice) != p.solicitada) continue
            val elegida = p.candidatas.firstOrNull { it.uri == p.solicitada } ?: continue
            val estabaLaOriginal = previo?.uris?.getOrNull(p.indice) == p.uriOriginal
            if (!estabaLaOriginal && !Reconocimiento.vacia(pistas[p.indice])) continue      // ya se había anotado
            // La referencia del pendiente solo vale si trae algo más que un nombre deducido de la dirección.
            val referencia = p.referencia?.takeIf { it.bytes != null || it.huella != null || it.titulo != null || it.duracionMs != null }
                ?.copy(uri = p.uriOriginal)
            val antes = if (estabaLaOriginal) Reconocimiento.completar(PlaylistCodec.metaAt(previo, p.indice), referencia)
                else referencia ?: TrackMeta(p.uriOriginal)
            pistas[p.indice] = Reconectar.metaElegida(antes, elegida)
        }
        escribir(f, PlaylistCodec.write(PlaylistDoc(null, uris, index, positionMs, Reconocimiento.oNada(pistas), previo?.extra.orEmpty())))
        pistas.any { Reconocimiento.incompleta(it) }
    }
}

enum class EstadoCompletado { HECHO, CANCELADO, RESTAURANDO, FALLO, NO_EXISTE }

/** [consultadas] de [total] direcciones preguntadas; [completadas] entradas que ganaron datos; [sinAcceso] no se pudieron consultar. */
class ResultadoCompletado(val estado: EstadoCompletado, val consultadas: Int, val total: Int, val completadas: Int, val sinAcceso: Int)

/**
 * Completa los datos de reconocimiento de UNA lista (o de la cola) sin cambiar direcciones, orden ni duplicados.
 * Primero pregunta (lento, sin candados) y después escribe bajo la compuerta de restauración y el candado de listas,
 * releyendo el archivo: lo que cambió mientras tanto se respeta. Escribe por tandas, así que interrumpir conserva lo
 * avanzado y volver a ejecutarlo continúa. [consultar] devuelve null si hoy no se puede preguntar por esa dirección.
 */
class CompletarReconocimiento(
    private val dirListas: File,
    private val consultar: (String) -> TrackMeta?,
    private val escribir: (File, String) -> Unit = { f, t -> AtomicFiles.write(f, t, conCopia = true) },
    private val tanda: Int = 100,
) {
    private fun leer(f: File): PlaylistDoc? =
        if (f.exists()) runCatching { AtomicFiles.read(f) { PlaylistCodec.parse(it) } }.getOrNull()?.valor else null

    private fun otrasListas(menos: String): Map<String, TrackMeta> = Reconocimiento.indice(
        dirListas.listFiles { f -> f.isFile && f.name.endsWith(".json") && f.name != "_posicion.json" }.orEmpty()
            .filter { it.name != menos }.sortedBy { it.name }.mapNotNull { leer(it)?.pistas })

    fun archivo(nombre: String, cancelado: () -> Boolean = { false }, progreso: (Int, Int) -> Unit = { _, _ -> }): ResultadoCompletado {
        val marca = ColaGuard.marca()          // si hay una restauración por medio, lo averiguado ya no vale (KOS-17)
        val f = File(dirListas, nombre)
        val doc = leer(f) ?: return ResultadoCompletado(EstadoCompletado.NO_EXISTE, 0, 0, 0, 0)
        val actuales = Reconocimiento.alinear(doc.uris, doc.pistas)
        val faltan = actuales.filter { Reconocimiento.incompleta(it) }.map { it.uri }.distinct()
        if (faltan.isEmpty()) return ResultadoCompletado(EstadoCompletado.HECHO, 0, 0, 0, 0)
        // Lo que ya saben las otras listas y las copias de esta misma (sirve aunque el archivo ya no abra).
        val sabidas = Reconocimiento.indice(listOf(actuales) + listOf(otrasListas(nombre).values.toList()))
        val halladas = HashMap<String, TrackMeta>()
        var consultadas = 0; var sinAcceso = 0; var completadas = 0
        fun fin(e: EstadoCompletado) = ResultadoCompletado(e, consultadas, faltan.size, completadas, sinAcceso)

        fun volcar(): EstadoCompletado? {
            if (halladas.isEmpty()) return null
            var estado: EstadoCompletado? = null
            val abierta = ColaGuard.escribirVigente(marca) {
                CandadoListas.con {
                    val ahora = leer(f) ?: run { estado = EstadoCompletado.NO_EXISTE; return@con }   // borrada: no reaparece
                    val antes = Reconocimiento.alinear(ahora.uris, ahora.pistas)
                    val despues = antes.map { Reconocimiento.completar(it, halladas[it.uri]) }
                    val cambiadas = despues.indices.count { despues[it] != antes[it] }
                    if (cambiadas > 0) {
                        try {
                            escribir(f, PlaylistCodec.write(PlaylistDoc(ahora.nombre, ahora.uris, ahora.index, ahora.positionMs, despues, ahora.extra)))
                            completadas += cambiadas
                        } catch (_: Exception) { estado = EstadoCompletado.FALLO }
                    }
                }
            }
            if (!abierta) return EstadoCompletado.RESTAURANDO
            if (estado == null) halladas.clear()
            return estado
        }

        progreso(0, faltan.size)
        for (uri in faltan) {
            if (cancelado()) return fin(volcar() ?: EstadoCompletado.CANCELADO)
            val viva = if (ReferenciaM3u.es(uri)) null else runCatching { consultar(uri) }.getOrNull()
            if (viva == null && !ReferenciaM3u.es(uri)) sinAcceso++
            val sabida = sabidas[uri]
            val dato = when {
                viva == null -> sabida
                sabida == null -> viva
                Reconocimiento.compatibles(sabida, viva) -> Reconocimiento.completar(sabida, viva)
                else -> null                          // dos versiones distintas: no se anota ninguna
            }
            if (dato != null && !Reconocimiento.vacia(dato)) halladas[uri] = dato.copy(uri = uri)
            consultadas++
            progreso(consultadas, faltan.size)
            if (halladas.size >= tanda) volcar()?.let { return fin(it) }
        }
        return fin(volcar() ?: EstadoCompletado.HECHO)
    }
}
