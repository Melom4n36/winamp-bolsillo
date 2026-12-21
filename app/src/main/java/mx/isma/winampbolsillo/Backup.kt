package mx.isma.winampbolsillo

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.edit
import androidx.core.net.toUri
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Respaldo de Kosmofonic en un solo .zip: ajustes (favoritos, ecualizador, skin, calidad…),
 * listas guardadas, la lista en curso, skins importados y presets importados.
 *
 * Formato v2: igual que el v1 (`ajustes.json` y las carpetas `playlists/`, `skins/`…) más `manifest.json` con el
 * tamaño y la suma SHA-256 de cada archivo, y datos de reconocimiento dentro de cada lista (`pistas`). Una versión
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
        val previas = doc.pistas?.associateBy { it.uri }.orEmpty()
        val pistas = doc.uris.map { u ->
            cache.getOrPut(u) {
                val uri = u.toUri()
                val (n, t) = nombreYTamano(context, uri)
                val ti = TrackInfo.peek(u)
                val ant = previas[u]
                val usable = n != null          // si la URI ya no se abre, se conserva lo que el respaldo anterior sabía
                val h = if (usable && System.currentTimeMillis() < limite) huella(context, uri, t) else null
                TrackMeta(u, if (usable) n else ant?.nombre, if (usable) t else ant?.bytes,
                    ti?.durationMs?.takeIf { it > 0 } ?: ant?.duracionMs, ti?.title ?: ant?.titulo, ti?.artist ?: ant?.artista, h ?: ant?.huella)
            }
        }
        return PlaylistCodec.write(PlaylistDoc(doc.nombre, doc.uris, doc.index, doc.positionMs, pistas, doc.extra)).toByteArray() to true
    }

    // ---------------------------------------------------------------- Exportar

    fun export(context: Context, dest: Uri): Result {
        val omitidos = ArrayList<String>()
        val ajustes = SettingsCodec.file(leer(context), 2)
        val datos = HashMap<String, EntryInfo>()
        var files = 0
        val limite = System.currentTimeMillis() + TOPE_HUELLAS_MS
        val cache = HashMap<String, TrackMeta>()
        context.contentResolver.openOutputStream(dest)?.use { raw ->
            ZipOutputStream(raw.buffered()).use { zip ->
                zip.putNextEntry(ZipEntry("ajustes.json")); zip.write(ajustes.toByteArray()); zip.closeEntry()
                for (d in BackupLimits.DIRS) {
                    val dir = File(context.filesDir, d)
                    for (f in dir.listFiles()?.filter { it.isFile }?.sortedBy { it.name }.orEmpty()) {
                        val ruta = "$d/${f.name}"
                        if (BackupValidator.limpiarNombre(ruta) == null) { omitidos.add(f.name); continue }       // temporales, copias .bak…
                        if (f.length() > BackupLimits.MAX_ENTRADA) { omitidos.add("${f.name} (demasiado grande)"); continue }
                        if (d == "playlists" && !f.name.endsWith(".json")) continue
                        val md = MessageDigest.getInstance("SHA-256")
                        var n = 0L
                        zip.putNextEntry(ZipEntry(ruta))
                        if (d == "playlists") {
                            val (b, _) = listaEnriquecida(context, f, cache, limite)
                            zip.write(b); md.update(b); n = b.size.toLong()
                        } else {
                            f.inputStream().use { ins -> val b = ByteArray(64 * 1024); while (true) { val r = ins.read(b); if (r < 0) break; zip.write(b, 0, r); md.update(b, 0, r); n += r } }
                        }
                        zip.closeEntry()
                        datos[ruta] = EntryInfo(n, AtomicFiles.hex(md.digest()))
                        files++
                    }
                }
                val ver = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
                zip.putNextEntry(ZipEntry("manifest.json"))
                zip.write(BackupValidator.manifiesto(datos, ver, mapOf("archivos" to files)).toByteArray())
                zip.closeEntry()
            }
        } ?: error("No pude escribir el respaldo")
        return Result(files, SettingsCodec.parse(ajustes).valores.size, verificado = true, omitidos = omitidos)
    }

    // ---------------------------------------------------------------- Restaurar

    private fun motor(context: Context) = RestoreEngine(context.filesDir, PrefsAndroid(context))

    /**
     * Valida el respaldo ENTERO antes de tocar nada; si es válido lo aplica con diario y copia de lo anterior.
     * Lanza BackupException (mensaje en español, listo para mostrar) si el archivo está incompleto, dañado o es inseguro.
     */
    fun restore(context: Context, src: Uri): Result {
        val tmp = File(context.cacheDir, "respaldo_entrante.zip")
        try {
            if (context.cacheDir.usableSpace < 32L * 1024 * 1024) throw BackupException("espacio", "Casi no queda espacio libre en el celular")
            context.contentResolver.openInputStream(src)?.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } } ?: throw BackupException("lectura", "No pude leer el respaldo")
            val v = BackupValidator.abrir(tmp).use { BackupValidator.validar(it) }
            val ajustesTxt = ZipFile(tmp).use { z -> z.getInputStream(z.getEntry("ajustes.json")).use { it.readBytes() }.toString(Charsets.UTF_8) }
            val m = motor(context)
            val id = m.preparar(tmp, v, ajustesTxt)
            val r = m.aplicar(id, v)
            // Que los skins incluidos se vuelvan a copiar en esta instalación (igual que antes)
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit(commit = true) { remove("bundledSkinsVersion") }
            return Result(r.archivos, r.ajustes, v.verificado, v.advertencias, v.ignoradas + v.ajustes.omitidas.map { "ajuste $it" } + v.ajustes.rechazadas.map { "ajuste rechazado: $it" }, r.previo)
        } finally { tmp.delete() }
    }

    /** Al abrir la app: si una restauración quedó a medias, la revierte. Devuelve un aviso para mostrar, o null. */
    fun recuperar(context: Context): String? {
        val r = motor(context).recuperar()
        return if (r.huboInterrupcion) r.detalle else null
    }

    // ---------------------------------------------------------------- Reconectar música

    class Reconnect(val fixed: Int, val missing: Int, val pending: Int = 0, val suspicious: Int = 0)

    /**
     * Busca, dentro de la carpeta que elige la persona, las canciones de las listas cuyo permiso ya no sirve.
     * NUNCA cambia una canción por otra en silencio: solo lo hace con nombre + tamaño + huella parcial coincidentes
     * y una sola candidata. Si hay dudas la entrada se queda como estaba y se anota en «pendientes» para confirmar.
     */
    fun reconnect(context: Context, tree: Uri): Reconnect {
        val porNombre = HashMap<String, MutableList<Candidate>>()
        for (e in FolderScanner.files(context, tree)) porNombre.getOrPut(e.name.lowercase()) { ArrayList() }.add(Candidate(e.uri.toString(), e.name, e.size))
        var fixed = 0; var missing = 0; var susp = 0
        val pend = ArrayList<Pendiente>()
        val revisadas = HashSet<String>()
        val dir = File(context.filesDir, "playlists")
        val archivos = PlaylistStore.files(context) + File(dir, PlaylistStore.CURRENT)
        for (f in archivos) {
            val leido = runCatching { AtomicFiles.read(f) { PlaylistCodec.parse(it) } }.getOrNull() ?: continue
            val doc = leido.valor
            val plan = Reconectar.planificar(
                f.name, doc, porNombre,
                legible = { canRead(context, it) },
                contradice = { meta, u -> identidadContradice(context, meta, u) },
                huella = { c -> huella(context, c.uri.toUri(), c.bytes) },
                nombreDe = { fileNameOf(it) },
            )
            fixed += plan.auto; missing += plan.perdidas; susp += plan.sospechosas
            pend.addAll(plan.pendientes); revisadas.add(f.name)
            if (plan.cambiado) AtomicFiles.write(f, PlaylistCodec.write(plan.doc), conCopia = true)
        }
        PendientesStore.mezclar(context.filesDir, pend, revisadas)
        return Reconnect(fixed, missing, pend.size, susp)
    }

    // ---------------------------------------------------------------- Pendientes (confirmación de la persona)

    fun pendientes(context: Context): List<Pendiente> = PendientesStore.cargar(context.filesDir)

    /**
     * Aplica la confirmación de la persona SOLO a las canciones con una única candidata ya propuesta (CONFIRMAR).
     * Las ambiguas no se tocan (la pantalla para resolverlas una por una está diseñada, no implementada).
     * Devuelve cuántas se aplicaron.
     */
    fun confirmarUnicas(context: Context): Int {
        val todas = pendientes(context).filter { it.veredicto == Veredicto.CONFIRMAR && it.candidatas.size == 1 }
        var n = 0
        val resueltos = ArrayList<Pendiente>()
        val dir = File(context.filesDir, "playlists")
        for ((lista, ps) in todas.groupBy { it.lista }) {
            val f = File(dir, lista)
            val doc = runCatching { AtomicFiles.read(f) { PlaylistCodec.parse(it) } }.getOrNull()?.valor ?: continue
            var actual = doc
            for (p in ps.sortedBy { it.indice }) {
                val nuevo = Reconectar.aplicar(actual, p, p.candidatas[0]) ?: continue
                actual = nuevo; n++; resueltos.add(p)
            }
            if (actual !== doc) AtomicFiles.write(f, PlaylistCodec.write(actual), conCopia = true)
        }
        PendientesStore.quitar(context.filesDir, resueltos)
        return n
    }

    // ---------------------------------------------------------------- Ayudas

    private fun canRead(context: Context, uri: String): Boolean = runCatching {
        context.contentResolver.openFileDescriptor(uri.toUri(), "r")?.use { true } ?: false
    }.getOrDefault(false)

    /**
     * Una URI que SÍ se abre puede apuntar hoy a otro archivo (el original se movió y otro tomó su lugar).
     * Solo con nombre y tamaño; las URI de MediaStore (content://media) no dan un nombre estable y se omiten.
     */
    private fun identidadContradice(context: Context, meta: TrackMeta, uri: String): Boolean {
        if (uri.startsWith("content://media/")) return false
        if (meta.nombre == null && meta.bytes == null) return false
        val (n, t) = nombreYTamano(context, uri.toUri())
        return (meta.nombre != null && n != null && TrackMatcher.norm(meta.nombre) != TrackMatcher.norm(n)) ||
            (meta.bytes != null && t != null && meta.bytes != t)
    }

    /** Nombre del archivo a partir de una ruta de documento (p. ej. ".../primary%3ADownload%2Fcancion.mp3"). */
    private fun fileNameOf(uri: String): String? {
        val seg = uri.toUri().lastPathSegment ?: return null
        return Uri.decode(seg).substringAfterLast('/').substringAfterLast(':').ifEmpty { null }
    }
}
