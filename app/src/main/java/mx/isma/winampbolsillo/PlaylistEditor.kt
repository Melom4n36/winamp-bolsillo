package mx.isma.winampbolsillo

import java.io.File

/*
 * Playlists independientes de la cola (lógica pura: sin Android, para poder probarla en la JVM).
 *
 *  - PlaylistEditor: una sesión de edición sobre la lista de URIs de UNA playlist (añadir, quitar, mover, deshacer).
 *    Nunca toca la cola de reproducción: solo produce la lista nueva, que quien llama guarda.
 *  - PlaylistRepo: las playlists guardadas en una carpeta (mismo formato y mismas reglas de nombre que antes).
 *  - CoverMath: cuenta de muestreo para decodificar portadas pequeñas sin gastar memoria.
 */

/** Qué hacer con una canción que ya está en la playlist cuando se vuelve a añadir. */
enum class Repetidas { CONSERVAR, OMITIR }

class ResultadoAnadir(val anadidas: Int, val omitidas: Int)

class PlaylistEditor(inicial: List<String>, datos: List<TrackMeta>? = null) {
    // Cada posición lleva sus datos de reconocimiento: mover, quitar, deshacer y rehacer los arrastran con ella.
    private var actual: List<TrackMeta> = Reconocimiento.alinear(inicial, datos)
    private var actualUris: List<String> = inicial.toList()
    private val deshacer = ArrayDeque<List<TrackMeta>>()
    private val rehacer = ArrayDeque<List<TrackMeta>>()

    val uris: List<String> get() = actualUris
    val pistas: List<TrackMeta> get() = actual
    val size: Int get() = actual.size
    val puedeDeshacer: Boolean get() = deshacer.isNotEmpty()
    val puedeRehacer: Boolean get() = rehacer.isNotEmpty()

    private fun poner(nueva: List<TrackMeta>) { actual = nueva; actualUris = nueva.map { it.uri } }

    private fun cambiar(nueva: List<TrackMeta>) {
        deshacer.addLast(actual); if (deshacer.size > MAX_HISTORIAL) deshacer.removeFirst()
        rehacer.clear()
        poner(nueva)
    }

    /** Cuántas de [candidatas] ya están en la lista (para avisar antes de duplicar). */
    fun yaEstan(candidatas: Collection<String>): Int { val s = actualUris.toHashSet(); return candidatas.count { it in s } }

    /**
     * Añade [nuevas] al final (o en [posicion]). Una canción repetida DENTRO de [nuevas] se añade una sola vez (es una
     * selección); las que ya estaban en la lista se conservan o se omiten según [repetidas]. Conservar es una decisión
     * explícita de quien llama: así una repetida intencional no se pierde ni se crea por accidente.
     */
    fun anadir(nuevas: List<String>, repetidas: Repetidas, posicion: Int = actual.size): ResultadoAnadir {
        val ya = actualUris.toHashSet(); val vistas = HashSet<String>(); val aAnadir = ArrayList<String>()
        for (u in nuevas) {
            if (u.isEmpty() || u.length > MAX_URI || !vistas.add(u)) continue
            if (repetidas == Repetidas.OMITIR && u in ya) continue
            aAnadir.add(u)
        }
        val omitidas = vistas.size - aAnadir.size
        if (aAnadir.isEmpty()) return ResultadoAnadir(0, omitidas)
        if (actual.size + aAnadir.size > PlaylistCodec.MAX_PISTAS) throw BackupException("lista", "Una playlist no puede pasar de ${PlaylistCodec.MAX_PISTAS} canciones")
        val p = posicion.coerceIn(0, actual.size)
        val porUri = actual.associateBy { it.uri }        // una repetida comparte los datos de la que ya estaba
        cambiar(actual.subList(0, p) + aAnadir.map { porUri[it]?.copy(original = null) ?: TrackMeta(it) } + actual.subList(p, actual.size))
        return ResultadoAnadir(aAnadir.size, omitidas)
    }

    /** Quita las posiciones indicadas (no «las canciones con esa URI»: si hay repetidas solo se quita la elegida). */
    fun quitar(posiciones: Set<Int>): Int {
        val validas = posiciones.filter { it in actual.indices }.toSet()
        if (validas.isEmpty()) return 0
        cambiar(actual.filterIndexed { i, _ -> i !in validas })
        return validas.size
    }

    /** Mueve la canción de [desde] para que quede en la posición [hasta] (0-based, sobre la lista resultante). */
    fun mover(desde: Int, hasta: Int): Boolean {
        if (desde !in actual.indices || hasta !in actual.indices || desde == hasta) return false
        val l = actual.toMutableList(); val x = l.removeAt(desde); l.add(hasta, x)
        cambiar(l); return true
    }

    fun deshacer(): Boolean {
        val a = deshacer.removeLastOrNull() ?: return false
        rehacer.addLast(actual); poner(a); return true
    }

    fun rehacer(): Boolean {
        val a = rehacer.removeLastOrNull() ?: return false
        deshacer.addLast(actual); poner(a); return true
    }

    companion object { const val MAX_HISTORIAL = 50; const val MAX_URI = 4096 }
}

/** Resultado de crear o renombrar: el nombre validado o el motivo (texto para la persona). */
class NombreValidado(val nombre: String?, val error: String?)

/**
 * Un solo candado para todo lo que LEE y luego ESCRIBE o borra listas guardadas, para que ninguna operación sobrescriba
 * lo que otra guardó entre medias. Es uno para toda la carpeta (no uno por archivo) porque crear y renombrar eligen
 * nombres mirando las demás listas. Orden fijo: primero [ColaGuard] (restauración), después este. Solo vale en un proceso.
 */
object CandadoListas {
    private val lock = java.util.concurrent.locks.ReentrantLock()
    fun <T> con(bloque: () -> T): T { lock.lock(); try { return bloque() } finally { lock.unlock() } }
    /** Solo para pruebas: ¿ese hilo está esperando su turno? */
    fun esperando(hilo: Thread): Boolean = lock.hasQueuedThread(hilo)
}

/** Qué pasó de verdad al borrar una playlist. */
enum class Borrado { BORRADA, NO_EXISTE, FALLO }

/** Lo que pasó al renombrar. Con un tipo propio, «salió bien» ya no se puede confundir con «no hay mensaje» (KOS-26). */
sealed class ResultadoRenombrar {
    class Renombrada(val nombre: String) : ResultadoRenombrar()
    class NoRenombrada(val motivo: String) : ResultadoRenombrar()
}

/** Lo que la persona autoriza al guardar la cola como playlist (KOS-09). */
sealed class DestinoGuardado {
    class Nueva(val nombre: String) : DestinoGuardado()
    /** Un archivo concreto, con el nombre y las canciones que tenía cuando la persona decidió. */
    class Reemplazo(val archivo: String, val nombre: String, val firma: String) : DestinoGuardado()
    class NoValido(val motivo: String) : DestinoGuardado()
}

sealed class ResultadoGuardado {
    class Guardada(val archivo: String, val nombre: String) : ResultadoGuardado()
    /** El destino ya no es el autorizado: no se escribió nada y hace falta decidir otra vez. */
    class CambioElDestino(val ahora: DestinoGuardado) : ResultadoGuardado()
    object Restaurando : ResultadoGuardado()
}

enum class ResultadoFavorita { ANADIDA, QUITADA, FALLO }

/** [base]: carpeta de la app donde viven los pendientes; con ella, borrar o estrenar un archivo limpia los de ese nombre. */
class PlaylistRepo(private val dir: File, private val base: File? = null, private val eliminar: (File) -> Unit = { it.delete() }) {
    init { dir.mkdirs() }

    class Cargada(val nombre: String?, val uris: List<String>, val index: Int, val positionMs: Long, val pistas: List<TrackMeta>? = null)

    private fun doc(f: File): PlaylistDoc? = runCatching { AtomicFiles.read(f) { PlaylistCodec.parse(it) }?.valor }.getOrNull()

    private fun candidatas(): List<File> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(".json") && !f.name.startsWith("_") }.orEmpty().toList()

    /** Nombre mostrado = el guardado dentro del archivo, o el del archivo en listas antiguas. */
    private fun mostrado(f: File): String = doc(f)?.nombre ?: f.name.removeSuffix(".json")

    /**
     * Cada lista con el nombre con el que se ve, que es ÚNICO sin distinguir mayúsculas. Si dos archivos guardan el mismo
     * nombre (pasa al combinar un respaldo), la segunda se muestra como «Nombre (2)» para poder alcanzarla; no se
     * escribe nada en disco. El orden es el del nombre de archivo, así que es estable (KOS-09).
     */
    private fun etiquetas(): List<Pair<File, String>> {
        val todas = candidatas().sortedBy { it.name.removeSuffix(".json") }.map { it to mostrado(it) }
        val guardados = todas.mapTo(HashSet()) { it.second.lowercase() }
        val dados = HashSet<String>()
        return todas.map { (f, m) ->
            var e = m
            if (!dados.add(m.lowercase())) {
                var n = 2
                while ("$m ($n)".lowercase() in guardados || "$m ($n)".lowercase() in dados) n++
                e = "$m ($n)"
                dados.add(e.lowercase())
            }
            f to e
        }
    }

    /**
     * El archivo de una lista, SOLO por su nombre visible (en una antigua sin nombre guardado es el del archivo). Un nombre
     * que no se ve en la lista no debe alcanzar otra por parecerse su nombre de archivo (p. ej. «a/b» y la antigua «a_b»).
     * Por nombre NUNCA se llega a la cola en curso (KOS-02): para ella está [cargarCola].
     */
    private fun archivoDe(name: String): File? {
        val todas = etiquetas()
        for (n in listOf(name, name.trim()).distinct()) {
            todas.firstOrNull { it.second == n }?.let { return it.first }                       // primero la coincidencia exacta
            todas.firstOrNull { it.second.equals(n, ignoreCase = true) }?.let { return it.first } // misma lista sin distinguir mayúsculas (igual que [existe]/[validarNombre])
        }
        return null
    }

    /**
     * Archivo para una lista NUEVA: ninguno ocupado (lista, copia .bak o cualquier otra cosa), sin distinguir mayúsculas,
     * ni el de la cola. Es la única forma de elegir archivo al crear. Quien llama tiene [CandadoListas].
     */
    private fun archivoLibre(nombre: String): File {
        val ocupados = dir.list().orEmpty().map { it.lowercase() }.toHashSet()
        ocupados.add(CURRENT)
        val base = PlaylistNames.safe(nombre)
        var n = 1; var f = "$base.json"
        while (f.lowercase() in ocupados || "$f.bak".lowercase() in ocupados) f = "$base (${++n}).json"
        return File(dir, f)
    }

    fun files(): List<File> = candidatas()
    /** Nombre visible de una lista por su ARCHIVO, o null si ya no existe. */
    fun nombreDeArchivo(archivo: String): String? = etiquetas().firstOrNull { it.first.name == archivo }?.second
    /** El archivo (identidad estable) de la lista que se ve con ese nombre. */
    fun archivoDeNombre(name: String): String? = archivoDe(name)?.takeIf { it.isFile }?.name
    fun documento(archivo: String): PlaylistDoc? = File(dir, archivo).takeIf { it.isFile }?.let { doc(it) }

    /** Un archivo borrado o recién estrenado no hereda revisiones de otra lista que usó ese nombre. */
    private fun soltarPendientes(archivo: String) { base?.let { b -> runCatching { PendientesStore.mezclar(b, emptyList(), setOf(archivo)) } } }
    fun names(): List<String> = etiquetas().map { it.second }.sortedBy { it.lowercase() }
    fun existe(name: String): Boolean = existente(name) != null
    /** El nombre mostrado tal como está guardado, encontrándolo sin distinguir mayúsculas; null si no existe. */
    fun existente(name: String): String? { val n = name.trim(); return names().firstOrNull { it.equals(n, ignoreCase = true) } }

    fun validarNombre(raw: String, ignorando: String? = null): NombreValidado {
        val n = raw.trim()
        return when {
            n.isEmpty() -> NombreValidado(null, "Ponle un nombre a la playlist")
            n.length > MAX_NOMBRE -> NombreValidado(null, "El nombre es demasiado largo (máximo $MAX_NOMBRE caracteres)")
            n.any { it.isISOControl() } -> NombreValidado(null, "El nombre tiene caracteres no válidos")
            n.equals(CURRENT, ignoreCase = true) -> NombreValidado(null, "Ese nombre está reservado por la app")
            names().any { it.equals(n, ignoreCase = true) && !it.equals(ignorando, ignoreCase = true) } -> NombreValidado(null, "Ya existe una playlist con ese nombre")
            else -> NombreValidado(n, null)
        }
    }

    /** Guarda (o actualiza) conservando los datos de reconocimiento de las canciones que siguen y los campos desconocidos. */
    fun save(name: String, uris: List<String>, index: Int = 0, positionMs: Long = 0, pistas: List<TrackMeta>? = null) =
        CandadoListas.con { escribir(name, uris, index, positionMs, pistas); Unit }

    /**
     * Guarda una copia completa SOLO si la lista sigue existiendo y contiene [base] (lo que quien guarda había leído).
     * false = otra operación la cambió, borró o renombró: no se escribe nada.
     */
    fun guardarSiNoCambio(name: String, base: List<String>, uris: List<String>): Boolean = CandadoListas.con {
        if (load(name)?.uris != base) false else { escribir(name, uris, 0, 0); true }
    }

    /**
     * Como [guardarSiNoCambio], pero con los datos de cada posición (el editor). [memoria] aprende de lo que había en
     * disco ANTES de escribir, para que quitar y deshacer no pierda datos anotados después de abrir la pantalla.
     */
    fun guardarEntradas(name: String, base: List<String>, entradas: List<TrackMeta>, memoria: MemoriaReconocimiento): Boolean = CandadoListas.con {
        if (load(name)?.uris != base) false else {
            memoria.aprender(archivoDe(name)?.let { doc(it) }?.pistas)
            val completas = memoria.completar(entradas)
            escribir(name, completas.map { it.uri }, 0, 0, completas)
            memoria.aprender(completas)
            true
        }
    }

    private fun escribir(name: String, uris: List<String>, index: Int, positionMs: Long, dadas: List<TrackMeta>? = null) {
        val existente = archivoDe(name)
        // Estrenar una lista exige las mismas reglas de nombre por cualquier camino (KOS-02, KOS-09).
        val f = existente ?: validarNombre(name).let { v -> archivoLibre(v.nombre ?: throw BackupException("nombre", v.error.orEmpty())) }
        escribirEn(f, existente == null, name, uris, index, positionMs, dadas)
    }

    private fun escribirEn(f: File, estrena: Boolean, name: String, uris: List<String>, index: Int, positionMs: Long, dadas: List<TrackMeta>?) {
        val previo = doc(f)
        // Posición por posición: lo que trae quien guarda manda, y lo ya guardado solo llena sus huecos.
        val antes = Reconocimiento.alinear(uris, previo?.pistas)
        val nuevas = dadas?.takeIf { d -> d.size == uris.size && uris.indices.all { d[it].uri == uris[it] } }
        val pistas = Reconocimiento.oNada(nuevas?.mapIndexed { i, m -> Reconocimiento.completar(m, antes[i]) } ?: antes)
        // Al sobrescribir se conserva el nombre YA guardado (no se renombra por un cambio de mayúsculas al teclear): menos sorpresa.
        val nombre = previo?.nombre ?: name.trim()
        val d = PlaylistDoc(nombre, uris, if (uris.isEmpty()) 0 else index.coerceIn(0, uris.size - 1), positionMs.coerceAtLeast(0), pistas, previo?.extra.orEmpty())
        if (estrena) soltarPendientes(f.name)
        AtomicFiles.write(f, PlaylistCodec.write(d), conCopia = true)
    }

    /** Qué habría que autorizar para guardar con el nombre [raw], según lo que hay ahora. */
    fun destinoPara(raw: String): DestinoGuardado = CandadoListas.con {
        val existente = existente(raw)
        if (existente == null) validarNombre(raw).let { v -> v.nombre?.let { DestinoGuardado.Nueva(it) } ?: DestinoGuardado.NoValido(v.error.orEmpty()) }
        else {
            val f = archivoDe(existente)
            val d = f?.let { doc(it) }
            if (f == null || d == null) DestinoGuardado.NoValido("No pude leer la playlist «$existente»")
            else DestinoGuardado.Reemplazo(f.name, existente, ColaFirma.de(d.uris))
        }
    }

    /**
     * Guarda SOLO si el destino sigue siendo el autorizado, mirado con el candado tomado: una «nueva» no pisa una lista
     * aparecida entretanto y un reemplazo no toca otro archivo ni uno que cambió.
     */
    fun guardarAutorizado(destino: DestinoGuardado, uris: List<String>, pistas: List<TrackMeta>? = null): ResultadoGuardado = CandadoListas.con {
        when (destino) {
            is DestinoGuardado.NoValido -> ResultadoGuardado.CambioElDestino(destino)
            is DestinoGuardado.Nueva -> {
                val ahora = destinoPara(destino.nombre)
                if (ahora !is DestinoGuardado.Nueva) ResultadoGuardado.CambioElDestino(ahora)
                else {
                    val f = archivoLibre(ahora.nombre)
                    escribirEn(f, true, ahora.nombre, uris, 0, 0, pistas)
                    ResultadoGuardado.Guardada(f.name, ahora.nombre)
                }
            }
            is DestinoGuardado.Reemplazo -> {
                val f = candidatas().firstOrNull { it.name == destino.archivo }
                val d = f?.let { doc(it) }
                if (f == null || d == null || nombreDeArchivo(f.name) != destino.nombre || ColaFirma.de(d.uris) != destino.firma)
                    ResultadoGuardado.CambioElDestino(destinoPara(destino.nombre))
                else {
                    escribirEn(f, false, destino.nombre, uris, 0, 0, pistas)
                    ResultadoGuardado.Guardada(f.name, destino.nombre)
                }
            }
        }
    }

    /**
     * Crea una lista nueva (vacía o importada) en un archivo libre. Quien llama ya validó el nombre y tiene [CandadoListas].
     * Guardar cambios en una lista que ya existe es otra operación ([save] / [guardarSiNoCambio]).
     */
    fun crearNueva(nombre: String, uris: List<String>, pistas: List<TrackMeta>? = null): File {
        val f = archivoLibre(nombre)
        soltarPendientes(f.name)
        AtomicFiles.write(f, PlaylistCodec.write(PlaylistDoc(nombre, uris, 0, 0, pistas, emptyMap())))
        return f
    }

    /** Crea una playlist vacía. Nunca pisa una existente. Devuelve el error (texto) o null si se creó. */
    fun crear(raw: String): String? = CandadoListas.con {
        val v = validarNombre(raw)
        if (v.nombre == null) v.error else { crearNueva(v.nombre, emptyList()); null }
    }

    /** Cambia el nombre guardado dentro del archivo (el archivo conserva su nombre: no se rompen respaldos ni copias .bak). */
    fun renombrar(actual: String, raw: String): String? = CandadoListas.con { renombrarSinCandado(actual, raw) }

    /** Como [renombrar], pero sobre un archivo concreto (la identidad de la fila que eligió la persona). */
    fun renombrarArchivo(archivo: String?, raw: String): ResultadoRenombrar = CandadoListas.con {
        val actual = archivo?.let { nombreDeArchivo(it) }
        if (archivo == null || actual == null) ResultadoRenombrar.NoRenombrada("No encontré esa playlist")
        else when (val error = renombrarEn(File(dir, archivo), actual, raw)) {
            null -> ResultadoRenombrar.Renombrada(raw.trim())
            else -> ResultadoRenombrar.NoRenombrada(error)
        }
    }

    private fun renombrarSinCandado(actual: String, raw: String): String? {
        val f = archivoDe(actual) ?: return "No encontré esa playlist"
        return renombrarEn(f, actual, raw)
    }

    private fun renombrarEn(f: File, actual: String, raw: String): String? {
        val v = validarNombre(raw, ignorando = actual)
        if (v.nombre == null) return v.error
        val d = doc(f) ?: return "No pude leer esa playlist"
        AtomicFiles.write(f, PlaylistCodec.write(PlaylistDoc(v.nombre, d.uris, d.index, d.positionMs, d.pistas, d.extra)), conCopia = true)
        return null
    }

    fun load(name: String): Cargada? {
        val f = archivoDe(name) ?: return null
        val l = runCatching { AtomicFiles.read(f) { PlaylistCodec.parse(it) } }.getOrNull() ?: return null
        return Cargada(l.valor.nombre, l.valor.uris, l.valor.index, l.valor.positionMs, l.valor.pistas)
    }

    fun borrar(name: String): Borrado = CandadoListas.con { borrarEn(archivoDe(name)) }

    /** Borra el archivo concreto que eligió la persona. */
    fun borrarArchivo(archivo: String): Borrado = CandadoListas.con { borrarEn(candidatas().firstOrNull { it.name == archivo }) }

    /** Solo si la lista desapareció de verdad se borra su copia y sus pendientes (KOS-08). */
    private fun borrarEn(f: File?): Borrado {
        if (f == null) return Borrado.NO_EXISTE
        runCatching { eliminar(f) }
        if (f.exists()) return Borrado.FALLO
        runCatching { eliminar(File(f.path + ".bak")) }
        soltarPendientes(f.name)
        return Borrado.BORRADA
    }

    /**
     * Pone o quita una canción de [FAVORITAS], que es una playlist normal: así hereda respaldo, reconexión, edición y
     * exportación. Si existe y no se puede leer, no se escribe nada. Quitar quita todas sus apariciones.
     */
    fun alternarFavorita(uri: String, meta: TrackMeta?): ResultadoFavorita = CandadoListas.con {
        val f = archivoDe(FAVORITAS)
        if (f == null) { crearNueva(FAVORITAS, listOf(uri), meta?.let { listOf(it) }); return@con ResultadoFavorita.ANADIDA }
        val d = doc(f) ?: return@con ResultadoFavorita.FALLO
        val alineadas = d.pistas?.takeIf { it.size == d.uris.size }
        val estaba = uri in d.uris
        val quedan = d.uris.indices.filter { d.uris[it] != uri }
        val uris = if (estaba) quedan.map { d.uris[it] } else d.uris + uri
        // Lista sin datos: si la nueva sí los trae, las anteriores quedan en blanco y no se pierden los suyos.
        val conocidas = alineadas ?: if (!estaba && meta != null) Reconocimiento.alinear(d.uris, d.pistas) else null
        val pistas = conocidas?.let { p -> if (estaba) quedan.map { p[it] } else p + (meta ?: TrackMeta(uri)) }
        AtomicFiles.write(f, PlaylistCodec.write(PlaylistDoc(d.nombre ?: FAVORITAS, uris, 0, 0, pistas, d.extra)), conCopia = true)
        if (estaba) ResultadoFavorita.QUITADA else ResultadoFavorita.ANADIDA
    }

    fun favoritas(): Set<String> = archivoDe(FAVORITAS)?.let { doc(it) }?.uris?.toSet() ?: emptySet()

    /** La lista en curso. Su archivo es fijo y no se alcanza por nombre de playlist. */
    fun cargarCola(): Cargada? {
        val l = runCatching { AtomicFiles.read(File(dir, CURRENT)) { PlaylistCodec.parse(it) } }.getOrNull() ?: return null
        return Cargada(l.valor.nombre, l.valor.uris, l.valor.index, l.valor.positionMs, l.valor.pistas)
    }

    companion object { const val CURRENT = "_en_curso.json"; const val MAX_NOMBRE = 100; const val FAVORITAS = "★ Favoritas" }
}

object CoverMath {
    /** Potencia de 2 más grande tal que la imagen decodificada siga siendo ≥ [objetivoPx] por su lado menor. */
    fun muestreo(ancho: Int, alto: Int, objetivoPx: Int): Int {
        if (ancho <= 0 || alto <= 0 || objetivoPx <= 0) return 1
        var s = 1; val menor = minOf(ancho, alto)
        while (menor / (s * 2) >= objetivoPx) s *= 2
        return s
    }

    /** Presupuesto de la caché de miniaturas: 1/16 de la memoria de la app, entre 2 y 8 MB. */
    fun presupuestoBytes(memoriaMaxima: Long): Int = (memoriaMaxima / 16).coerceIn(2L * 1024 * 1024, 8L * 1024 * 1024).toInt()
}

/*
 * Coordinación del guardado del editor (lógica pura, sin Android, para poder probarla en la JVM).
 *
 * El editor guarda en segundo plano. El problema que resuelve esta clase: no decir «guardado» hasta que la escritura
 * de ESE cambio terminó bien, y no reproducir una playlist cuyos últimos cambios no se guardaron sin avisar.
 *
 * Modelo: cada edición en memoria lleva un número creciente ([ultimaEdicion]). Cuando el guardado de un número
 * termina bien, ese número pasa a [ultimoGuardado]. «Sincronizada» = lo editado está en disco y no se está recuperando.
 * Un fallo de guardado entra en modo recuperación (se bloquean ediciones) hasta releer el disco, que fija una nueva
 * línea base (memoria == disco).
 *
 * Todas las llamadas ocurren en el hilo principal; no hay estado compartido entre hilos aquí.
 */
class CoordinadorGuardado {
    var ultimaEdicion = 0L; private set
    var ultimoGuardado = 0L; private set
    var recuperando = false; private set

    /** Registra una edición en memoria; devuelve su número para etiquetar el guardado que se agenda. */
    fun editar(): Long = ++ultimaEdicion

    /** El guardado de [gen] terminó bien. Devuelve true si ese cambio es el más reciente y hay que confirmarlo a la persona. */
    fun guardadoOk(gen: Long): Boolean {
        if (gen > ultimoGuardado) ultimoGuardado = gen
        return !recuperando && gen == ultimaEdicion
    }

    /** El guardado falló. Devuelve true si ESTA llamada debe iniciar la recuperación (false si ya está en curso). */
    fun guardadoFallo(): Boolean {
        if (recuperando) return false
        recuperando = true
        return true
    }

    /** La relectura del disco tras un fallo terminó bien: memoria == disco, nueva línea base limpia. */
    fun recuperado() { ultimaEdicion = 0; ultimoGuardado = 0; recuperando = false }

    /** La relectura del disco falló: se deja de recuperar pero NO queda sincronizada (hay que avisar al reproducir). */
    fun recuperacionFallo() { recuperando = false }

    /** Carga normal al abrir la pantalla: línea base limpia. */
    fun reiniciar() { ultimaEdicion = 0; ultimoGuardado = 0; recuperando = false }

    /** ¿Se puede editar ahora? No mientras se recupera de un fallo. */
    fun editable(): Boolean = !recuperando

    /** ¿Todo lo editado está confirmado en disco? Si es false, reproducir debe avisar y pedir una decisión explícita. */
    fun sincronizada(): Boolean = !recuperando && ultimaEdicion == ultimoGuardado
}
