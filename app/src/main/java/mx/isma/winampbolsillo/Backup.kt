package mx.isma.winampbolsillo

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.OpenableColumns
import androidx.core.content.edit
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import java.io.File
import java.io.FileInputStream
import java.io.IOException

/**
 * Respaldo de Kosmofonic en un solo .zip: ajustes (favoritos, ecualizador, skin, calidad…),
 * listas guardadas, la lista en curso, skins importados y presets importados.
 *
 * Formato actual (manifiesto v3): igual que el v1 (`ajustes.json` y las carpetas `playlists/`, `skins/`…) más `manifest.json`
 * con el tamaño y la suma SHA-256 de cada archivo Y del propio `ajustes.json`. (El manifiesto v2 de la primera versión del
 * Encargo 03 no cubría `ajustes.json`: se sigue leyendo, pero sin marcarlo como verificado.) y datos de reconocimiento dentro de cada lista (`pistas`). Una versión
 * anterior puede leer un respaldo v2 (ignora lo que no conoce).
 *
 * Restaurar: primero se VALIDA todo el .zip sin tocar nada; luego se aplica por pasos con diario y copia de lo
 * anterior (ver RestoreEngine en BackupCore.kt). Si algo falla o la app se cierra a medias, se revierte.
 * La lógica pura vive en BackupCore.kt (con pruebas); este archivo solo la conecta con Android.
 */
object Backup {
    private const val PREFS = "winamp"

    class Result(
        val files: Int, val prefs: Int,
        val verificado: Boolean = false, val advertencias: List<String> = emptyList(),
        val ignoradas: List<String> = emptyList(), val previo: File? = null,
        val omitidos: List<String> = emptyList(),
        /** Cuentas y detalle por elemento de lo que no se restauró (null en una exportación). */
        val informe: InformeRestauracion? = null,
    )

    // ---------------------------------------------------------------- Ajustes <-> SharedPreferences

    private class PrefsAndroid(val context: Context) : PrefsPort {
        private val sp get() = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        override fun snapshot(): Map<String, Pref> = leer(context)
        override fun reemplazar(valores: Map<String, Pref>, quitar: Set<String>): Boolean {
            sp.edit(commit = true) {      // una sola operación: o se guarda todo o nada
                for (k in quitar) remove(k)
                for ((k, v) in valores) when (v) {
                    is Pref.B -> putBoolean(k, v.v); is Pref.I -> putInt(k, v.v); is Pref.L -> putLong(k, v.v)
                    is Pref.F -> putFloat(k, v.v); is Pref.S -> putString(k, v.v); is Pref.SET -> putStringSet(k, v.v)
                }
            }
            // La API KTX no devuelve el resultado del commit: se comprueba leyendo lo guardado.
            val ahora = leer(context)
            return valores.all { (k, v) -> ahora[k] == v } && quitar.none { it in ahora }
        }
    }

    fun leer(context: Context): Map<String, Pref> {
        val out = HashMap<String, Pref>()
        for ((k, v) in context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all) {
            when (v) {
                is Boolean -> out[k] = Pref.B(v); is Int -> out[k] = Pref.I(v); is Long -> out[k] = Pref.L(v)
                is Float -> out[k] = Pref.F(v); is String -> out[k] = Pref.S(v)
                is Set<*> -> out[k] = Pref.SET(v.map { it.toString() }.toSet())
            }
        }
        return out
    }

    // ---------------------------------------------------------------- Datos de una canción (para reconocerla después)

    private fun nombreYTamano(context: Context, uri: Uri): Pair<String?, Long?> = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (!c.moveToFirst()) return@use null to null
            c.getString(0) to (if (c.isNull(1)) null else c.getLong(1).takeIf { it >= 0 })
        } ?: (null to null)
    }.getOrDefault(null to null)

    /** Huella parcial (ver Fingerprint): primeros y últimos 64 KB + tamaño. Es una pista, no una identidad. */
    private fun huella(context: Context, uri: Uri, size: Long?): String? = runCatching {
        if (size == null || size <= 0) return null
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            FileInputStream(pfd.fileDescriptor).use { ins ->
                val ch = ins.channel
                Fingerprint.compute(size) { off, len ->
                    val buf = java.nio.ByteBuffer.allocate(len)
                    var pos = off
                    while (buf.hasRemaining()) { val r = ch.read(buf, pos); if (r < 0) return@compute null; pos += r }
                    buf.array()
                }
            }
        }
    }.getOrNull()

    private const val TOPE_HUELLAS_MS = 120_000L   // el respaldo no se queda esperando a una tarjeta lenta

    /** Copia enriquecida de una lista: la original en disco NO se modifica. */
    private fun listaEnriquecida(context: Context, f: File, cache: HashMap<String, TrackMeta>, limite: Long): Pair<ByteArray, Boolean> {
        val bruto = f.readBytes()
        val doc = runCatching { PlaylistCodec.parse(bruto.toString(Charsets.UTF_8)) }.getOrNull() ?: return bruto to false
        // Lo ya guardado manda: lo de ahora solo llena huecos, y si lo contradice (otro archivo en esa dirección) no entra.
        val pistas = Reconocimiento.alinear(doc.uris, doc.pistas).map { antes ->
            val ahora = cache.getOrPut(antes.uri) {
                val uri = antes.uri.toUri()
                val (n, t) = nombreYTamano(context, uri)
                val ti = TrackInfo.peek(antes.uri)
                val h = if (n != null && System.currentTimeMillis() < limite) huella(context, uri, t) else null
                TrackMeta(antes.uri, n, t, ti?.durationMs?.takeIf { it > 0 }, if (n != null) ti?.title else null, ti?.artist, h)
            }
            Reconocimiento.completar(antes, ahora)
        }
        return PlaylistCodec.write(PlaylistDoc(doc.nombre, doc.uris, doc.index, doc.positionMs, pistas, doc.extra)).toByteArray() to true
    }

    // ---------------------------------------------------------------- Exportar

    /**
     * Arma el respaldo en privado, lo comprueba con el validador de la restauración y solo entonces lo copia a [dest].
     * [Result.verificado] solo es true si además se pudo releer el destino y coincide.
     */
    fun export(context: Context, dest: Uri): Result {
        exigirSinPendiente(context)
        if (!restaurando.compareAndSet(false, true)) throw BackupException("ocupado", "Hay otra restauración o respaldo en curso")
        val trabajo = File(context.cacheDir, "respaldo_saliente")
        try {
            trabajo.deleteRecursively()
            if (!trabajo.mkdirs()) throw BackupException("espacio", "No pude preparar el respaldo")
            val ajustes = SettingsCodec.file(leer(context), 2)
            val foto = File(trabajo, "foto")
            var omisiones: List<Omision>? = null
            ColaGuard.intentarEscribir {
                omisiones = CandadoListas.con { synchronized(PendientesStore) { ArmadoRespaldo.instantanea(context.filesDir, foto) } }
            }
            val previas = omisiones ?: throw BackupException("ocupado", PlaylistStore.RESTAURANDO)
            val carpetas = BackupLimits.DIRS.map { it to File(if (it == "playlists") foto else context.filesDir, it) }
            val necesario = carpetas.sumOf { (_, d) -> d.listFiles()?.sumOf { it.length() } ?: 0L } + 16L * 1024 * 1024
            if (espacioDisponible(context, context.cacheDir) < necesario)
                throw BackupException("espacio", "No hay espacio para preparar el respaldo (hacen falta ${necesario / 1048576} MB libres)")
            val limite = System.currentTimeMillis() + TOPE_HUELLAS_MS
            val cache = HashMap<String, TrackMeta>()
            val ver = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
            val zip = File(trabajo, "respaldo.zip")
            val armado = ArmadoRespaldo.armar(zip, ajustes.toByteArray(), carpetas, previas, ver, trabajo) { f ->
                listaEnriquecida(context, f, cache, limite).first
            }
            ArmadoRespaldo.comprobar(zip)
            val entrega = ArmadoRespaldo.entregar(zip,
                { context.contentResolver.openOutputStream(dest, "wt") }, { context.contentResolver.openInputStream(dest) })
            return Result(armado.archivos, SettingsCodec.parse(ajustes).valores.size, verificado = entrega == Entrega.CONFIRMADA,
                omitidos = armado.omisiones.map { "${InformeRestauracion.limpiar(it.nombre)} — ${it.motivo}" })
        } finally { trabajo.deleteRecursively(); restaurando.set(false) }
    }

    // ---------------------------------------------------------------- Restaurar

    /**
     * Preflight conservador: nunca cuenta caché que tendría que desalojar el sistema.
     * Si no se puede consultar el volumen, se considera insuficiente; no se toca el respaldo vivo.
     */
    private fun espacioDisponible(context: Context, dir: File): Long = try {
        val gestor = context.getSystemService<StorageManager>()
        if (gestor == null) 0L else espacioConservador(
            StatFs(dir.absolutePath).availableBytes,
            gestor.getAllocatableBytes(gestor.getUuidForPath(dir))
        )
    } catch (_: IOException) { 0L } catch (_: RuntimeException) { 0L }

    private fun motor(context: Context) = RestoreEngine(
        context.filesDir, PrefsAndroid(context),
        espacioLibre = { espacioDisponible(context, context.filesDir) }
    )

    /** Si quedó una restauración sin deshacer, NO se permite restaurar, respaldar ni confirmar canciones hasta resolverla. */
    private fun exigirSinPendiente(context: Context) {
        motor(context).pendienteSinResolver()?.let { throw BackupException("recuperacion", it) }
    }

    private val restaurando = java.util.concurrent.atomic.AtomicBoolean(false)

    /**
     * Valida el respaldo ENTERO antes de tocar nada; si es válido lo aplica con diario y copia de lo anterior.
     * Mientras se aplica, la escritura de la cola y de las listas queda cerrada ([ColaGuard]) y SIGUE cerrada al terminar
     * hasta que la pantalla cargue la cola restaurada en el reproductor ([ColaGuard.completarRecarga]); así la cola vieja en memoria no pisa la restaurada.
     * Lanza BackupException (mensaje en español, listo para mostrar) si el archivo está incompleto, dañado o es inseguro,
     * o si una restauración anterior sigue sin resolverse.
     */
    fun restore(context: Context, src: Uri): Result {
        if (!restaurando.compareAndSet(false, true)) throw BackupException("ocupado", "Ya hay una restauración en curso")
        val tmp = File(context.cacheDir, "respaldo_entrante.zip")
        var fase = FaseRestauracion.ANTES_DE_APLICAR
        var congelado = false
        try {
            exigirSinPendiente(context)
            if (espacioDisponible(context, context.cacheDir) < 32L * 1024 * 1024) throw BackupException("espacio", "Casi no queda espacio libre en el celular")
            val tope = minOf(BackupLimits.MAX_ZIP, espacioDisponible(context, context.cacheDir) - 16L * 1024 * 1024)
            context.contentResolver.openInputStream(src)?.use { i -> tmp.outputStream().use { o -> copiarAcotado(i, o, tope) } } ?: throw BackupException("lectura", "No pude leer el respaldo")
            val v = BackupValidator.abrir(tmp).use { BackupValidator.validar(it) }
            val m = motor(context)
            val id = m.preparar(tmp, v)                  // usa el texto de ajustes ya validado, no vuelve a leer el zip
            fase = FaseRestauracion.APLICANDO
            congelado = true
            val r = ColaGuard.congelar { m.aplicar(id, v) }
            // Que los skins incluidos se vuelvan a copiar en esta instalación (igual que antes). Si esto falla, lo restaurado ya está aplicado.
            runCatching { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit(commit = true) { remove("bundledSkinsVersion") } }
            return Result(r.archivos, r.ajustes, v.verificado, v.advertencias + r.avisos, v.ignoradas + v.ajustes.omitidas.map { "ajuste $it" } + v.ajustes.rechazadas.map { "ajuste rechazado: $it" }, r.previo,
                informe = InformeRestauracion.de(v, r.archivos, r.ajustes))
        } catch (x: Throwable) {
            // El estado de los datos se decide con lo que dice el REGISTRO tras el fallo, no con lo que supone el mensaje del error.
            var pendiente: String? = null; var noComprobable = false
            try { pendiente = motor(context).pendienteSinResolver() } catch (_: Exception) { noComprobable = true }
            val e = FalloRestauracion.clasificar(x, fase, pendiente, noComprobable)
            // Datos inciertos: la compuerta de la cola SIGUE cerrada (no se escribe sobre carpetas que pueden estar a medias).
            // En los demás casos nada quedó pendiente de recargar y se abre.
            if (congelado && e.estadoDatos != EstadoDatos.INCIERTOS) ColaGuard.liberar()
            throw e
        } finally { tmp.delete(); restaurando.set(false) }
    }

    /**
     * Al abrir la app: si una restauración quedó a medias, la revierte. NUNCA lanza. El resultado trae [fallida] si algo
     * no se pudo deshacer: la pantalla debe mostrarlo de forma bloqueante y no presentar nada como restaurado.
     */
    fun recuperar(context: Context): RestoreEngine.Recuperacion =
        (try { motor(context).recuperar() } catch (x: Exception) {
            RestoreEngine.Recuperacion(true, false, "No se pudo comprobar si había una restauración interrumpida (${x.message}).", fallida = true)
        }).also { ColaGuard.trasRecuperar(it.fallida) }   // si falla no se escribe nada; si se logra tras estar cerrada, falta recargar la cola

    /** Archivar un registro ilegible, sin que a la vez corra un respaldo o una restauración. */
    fun rescatarDiario(context: Context): String {
        if (!restaurando.compareAndSet(false, true)) return "Hay otra restauración o respaldo en curso. Reintenta al terminar."
        try {
            val r = Rescate.archivarYConfirmar(context.filesDir, { recuperar(context) })
            if (r.terminado) App.recuperacion = null
            return r.mensaje
        } finally { restaurando.set(false) }
    }

    // ---------------------------------------------------------------- Reconectar música

    /** [missing]: sin archivos con ese nombre o contradichas. [pending]: propuestas que esperan confirmación. Ninguna entrada se cambió. */
    class Reconnect(val missing: Int, val pending: Int, val fuertes: Int, val suspicious: Int)

    /**
     * Busca, dentro de la carpeta que elige la persona, candidatas para las canciones de las listas cuyo permiso ya no sirve.
     * NO cambia ninguna entrada: ni siquiera con nombre + tamaño + huella parcial coincidentes (eso es evidencia, no identidad).
     * Todo lo que tiene candidatas queda en «pendientes» y solo se aplica cuando la persona lo confirma.
     */
    fun reconnect(context: Context, tree: Uri, soloLista: String? = null): Reconnect {
        exigirSinPendiente(context)
        val marca = ColaGuard.marca()
        val porNombre = archivosPorNombre(context, tree)
        // Una carpeta vacía (o un proveedor que no respondió) no es una búsqueda: guardaría «sin candidatas» sobre lo que había.
        if (porNombre.isEmpty()) throw BackupException("carpeta", "No encontré ningún archivo en esa carpeta. No cambié nada.")
        var missing = 0; var susp = 0
        val pend = ArrayList<Pendiente>()
        val revisadas = HashSet<String>()
        val dir = File(context.filesDir, "playlists")
        val archivos = (PlaylistStore.files(context) + File(dir, PlaylistStore.CURRENT)).filter { soloLista == null || it.name == soloLista }
        val previos = PendientesStore.cargar(context.filesDir).associateBy { PendientesStore.clave(it) }
        for (f in archivos) {
            val leido = runCatching { AtomicFiles.read(f) { PlaylistCodec.parse(it) } }.getOrNull() ?: continue
            val plan = Reconectar.planificar(
                f.name, leido.valor, porNombre,
                legible = { canRead(context, it) },
                contradice = { meta, u -> identidadContradice(context, meta, u) },
                huella = { c -> huella(context, c.uri.toUri(), c.bytes) },
                nombreDe = { fileNameOf(it) },
                previa = { i, u -> previos["${f.name}|$i|$u"]?.referencia },
            )
            missing += plan.perdidas; susp += plan.sospechosas
            pend.addAll(plan.pendientes); revisadas.add(f.name)
        }
        if (!ColaGuard.escribirVigente(marca) { PendientesStore.mezclar(context.filesDir, pend, revisadas) })
            throw BackupException("ocupado", PlaylistStore.RESTAURANDO)
        return Reconnect(missing, pend.size, pend.count { it.veredicto == Veredicto.CONFIRMAR && it.nivel == Nivel.FUERTE }, susp)
    }

    /** Archivos de la carpeta elegida, por nombre en minúsculas. */
    fun archivosPorNombre(context: Context, tree: Uri): Map<String, List<Candidate>> =
        FolderScanner.files(context, tree).map { Candidate(it.uri.toString(), it.name, it.size) }.groupBy { it.nombre.lowercase() }

    /** Prepara el M3U8 de una lista guardada. [raiz] opcional para rutas relativas. Solo consulta nombres; no abre canciones. */
    fun prepararExportacion(context: Context, archivo: String, nombre: String, raiz: Uri?): ExportacionLista? {
        val doc = ExportacionM3u.instantanea(PlaylistRepo(File(context.filesDir, "playlists")), archivo) ?: return null
        val enRaiz = HashMap<String, String>()
        if (raiz != null) for (e in FolderScanner.files(context, raiz)) ExportacionM3u.claveDocumento(e.uri.toString())?.let { enRaiz[it] = e.ruta }
        val nombres = HashMap<String, String?>()
        return ExportacionM3u.preparar(nombre, doc,
            rutaRelativa = { u -> ExportacionM3u.claveDocumento(u)?.let { enRaiz[it] } },
            nombreDe = { u -> nombres.getOrPut(u) { nombreYTamano(context, u.toUri()).first } },
            conocidos = { u -> TrackInfo.peek(u)?.takeIf { it.durationMs > 0 }?.let { TrackMeta(u, duracionMs = it.durationMs, titulo = it.title, artista = it.artist) } })
    }

    /** Prepara el CSV de una lista guardada. Solo consulta nombres; no abre canciones. */
    fun prepararCsv(context: Context, archivo: String): ExportacionCsv? {
        val doc = ExportacionM3u.instantanea(PlaylistRepo(File(context.filesDir, "playlists")), archivo) ?: return null
        val nombres = HashMap<String, String?>()
        return CsvLista.preparar(doc,
            nombreDe = { u -> nombres.getOrPut(u) { nombreYTamano(context, u.toUri()).first } },
            conocidos = { u -> TrackInfo.peek(u)?.takeIf { it.durationMs > 0 }?.let { TrackMeta(u, duracionMs = it.durationMs, titulo = it.title, artista = it.artist) } })
    }

    /** Huella parcial de una candidata, para compararla con la que trae una lista importada. */
    fun huellaDe(context: Context, c: Candidate): String? = huella(context, c.uri.toUri(), c.bytes)

    /** Guarda una importación M3U o CSV. No toca la cola ni reproduce. Llamar fuera del hilo de la pantalla. */
    fun importarM3u(context: Context, nombre: String, plan: PlanImportacion): ResultadoImportacion =
        if (restauracionBloquea(context)) ResultadoImportacion.Fallo(ImportacionM3u.RESTAURANDO)
        else ImportacionM3u.guardar(File(context.filesDir, "playlists"), context.filesDir, nombre, plan)

    // ---------------------------------------------------------------- Pendientes (confirmación de la persona)

    fun pendientes(context: Context): List<Pendiente> = PendientesStore.cargar(context.filesDir)

    /** Datos que tiene AHORA el archivo de una candidata (para compararlos con los que se mostraron), o null si no abre. */
    fun consultar(context: Context, c: Candidate, referencia: TrackMeta?): Candidate? {
        if (!canRead(context, c.uri)) return null
        val uri = c.uri.toUri()
        val (n, t) = nombreYTamano(context, uri)
        val h = if (c.huella != null || referencia?.huella != null) huella(context, uri, t) else null
        return Candidate(c.uri, n ?: "", t, null, h)
    }

    /** ¿Hay una restauración en marcha, sin cargar en el reproductor o sin poder deshacerse? Entonces no se cambia nada. */
    fun restauracionBloquea(context: Context): Boolean =
        ColaGuard.congelada() || runCatching { motor(context).pendienteSinResolver() != null }.getOrDefault(true)

    /**
     * Cambia UNA canción de una lista GUARDADA por la candidata que eligió la persona. Ver [RevisionPendientes.confirmarGuardada].
     * La lista en curso no se toca aquí: la posee el servicio de reproducción ([OperacionCola]). Llamar fuera del hilo de la pantalla.
     */
    fun confirmarUna(context: Context, p: Pendiente, mostrada: Candidate): RevisionPendientes.Resultado {
        if (restauracionBloquea(context)) return RevisionPendientes.Resultado.NoAplicada(Motivo.RESTAURACION_EN_CURSO)
        val puertos = PuertosArchivo(File(context.filesDir, "playlists")) { c, referencia -> consultar(context, c, referencia) }
        return RevisionPendientes.confirmarGuardada(context.filesDir, p, mostrada, puertos)
    }

    /** Las URIs de una lista (por nombre de ARCHIVO) tal como están en disco, o null si no existe o no se puede leer. */
    fun urisEnDisco(context: Context, lista: String): List<String>? = File(File(context.filesDir, "playlists"), lista).takeIf { it.exists() }
        ?.let { f -> runCatching { AtomicFiles.read(f) { PlaylistCodec.parse(it) } }.getOrNull()?.valor?.uris }

    fun colaEnDisco(context: Context): List<String>? = urisEnDisco(context, PlaylistStore.CURRENT)

    /** Quita UNA canción de la revisión sin tocar ninguna lista («no está en mi música» o entrada que ya cambió). */
    fun quitarPendiente(context: Context, p: Pendiente) {
        runCatching { PendientesStore.quitar(context.filesDir, listOf(p)) }
    }

    // ---------------------------------------------------------------- Ayudas

    private fun canRead(context: Context, uri: String): Boolean = runCatching {
        context.contentResolver.openFileDescriptor(uri.toUri(), "r")?.use { true } ?: false
    }.getOrDefault(false)

    /**
     * Una URI que SÍ se abre puede apuntar hoy a otro archivo (el original se movió y otro tomó su lugar).
     * Compara nombre y tamaño para cualquier URI, también MediaStore (content://media): que se abra no prueba que sea
     * la canción esperada. Solo puede CONTRADECIR; nunca demuestra identidad (ver [Identidad]).
     */
    fun identidadContradice(context: Context, meta: TrackMeta, uri: String): Boolean {
        val (n, t) = nombreYTamano(context, uri.toUri())
        return Identidad.contradiceDatos(meta, n, t)
    }

    /** Nombre del archivo a partir de una ruta de documento (p. ej. ".../primary%3ADownload%2Fcancion.mp3"). */
    private fun fileNameOf(uri: String): String? {
        val seg = uri.toUri().lastPathSegment ?: return null
        return Uri.decode(seg).substringAfterLast('/').substringAfterLast(':').ifEmpty { null }
    }
}
