package mx.isma.winampbolsillo

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.util.zip.ZipInputStream
import kotlin.random.Random

/**
 * Colecciones de presets:
 *  - Mi Winamp: los presets del Winamp de escritorio. Vienen dentro del APK
 *    (assets/miwinamp, si se incluyeron al compilar) y/o importados desde el celular.
 *  - Cream of the Crop: ~9,800 presets curados por projectM (assets/presets).
 *  - Todos: ambas; si un preset existe en las dos, gana la versión de Mi Winamp.
 */
class PresetLibrary(private val context: Context) {

    enum class Mode(val label: String) {
        MI_WINAMP("Selección Kosmofonic"), COTC("Cream of the Crop"), TODOS("Todos"), FAVORITOS("Favoritos")
    }

    private class Entry(val name: String, val category: String, val asset: String?, val file: File?) {
        /** Identificador estable para favoritos: los de Mi Winamp por nombre, los demás por ruta. */
        val key: String = if (category == MINE) "mi:" + norm(name) else "cc:" + (asset ?: name)
    }

    private val prefs = context.getSharedPreferences("winamp", Context.MODE_PRIVATE)
    private val favorites: MutableSet<String> = HashSet(prefs.getStringSet("favorites", emptySet()).orEmpty())
    val favoriteCount get() = favorites.size

    private val cotc: List<Entry> = runCatching {
        context.assets.open("presets_index.txt").bufferedReader().readLines()
            .filter { it.endsWith(".milk") }
            .map { p ->
                Entry(
                    name = p.substringAfterLast('/').removeSuffix(".milk"),
                    category = p.removePrefix("presets/").substringBefore('/'),
                    asset = p, file = null,
                )
            }
    }.getOrDefault(emptyList())

    private val bundledMine: List<Entry> = runCatching {
        context.assets.open("miwinamp_index.txt").bufferedReader().readLines()
            .filter { it.endsWith(".milk") }
            .map { p -> Entry(p.substringAfterLast('/').removeSuffix(".milk"), MINE, p, null) }
    }.getOrDefault(emptyList())

    private val importDir = File(context.filesDir, "miwinamp")

    @Volatile private var entries: List<Entry> = emptyList()
    private val history = ArrayDeque<Int>()
    /** Bolsa barajada: en modo azar cada preset sale una vez antes de que alguno se repita. */
    private val bag = ArrayDeque<Int>()
    private var bagFor = -1
    @Volatile var current: Int = -1
        private set
    var shuffle = true
    @Volatile var mode: Mode = Mode.MI_WINAMP
        private set

    val size get() = entries.size
    val mineCount get() = mine().size

    init { rebuild(Mode.MI_WINAMP) }

    private fun mine(): List<Entry> {
        val imported = importDir.listFiles { f -> f.name.endsWith(".milk", true) }.orEmpty()
            .map { Entry(it.name.substring(0, it.name.length - 5), MINE, null, it) }
        val names = imported.map { norm(it.name) }.toHashSet()
        return (imported + bundledMine.filter { norm(it.name) !in names }).sortedBy { it.name.lowercase() }
    }

    /** Cambia de colección. Devuelve false si "Mi Winamp" está vacía (entonces usa Cream of the Crop). */
    @Synchronized fun rebuild(m: Mode): Boolean {
        val my = mine()
        var ok = true
        entries = when (m) {
            Mode.MI_WINAMP -> if (my.isNotEmpty()) my else { ok = false; cotc }
            Mode.COTC -> cotc
            Mode.FAVORITOS -> (my + cotc).filter { it.key in favorites }.distinctBy { it.key }
            Mode.TODOS -> {
                val mineNames = my.map { norm(it.name) }.toHashSet()
                my + cotc.filter { norm(it.name) !in mineNames }
            }
        }
        mode = if (!ok) Mode.COTC else m
        history.clear()
        bag.clear(); bagFor = -1
        current = -1
        return ok
    }

    fun isFavorite(i: Int): Boolean = entries.getOrNull(i)?.key in favorites

    /** Marca o desmarca el preset como favorito. Devuelve el nuevo estado. */
    @Synchronized fun toggleFavorite(i: Int): Boolean {
        val k = entries.getOrNull(i)?.key ?: return false
        val now = if (favorites.remove(k)) false else { favorites.add(k); true }
        prefs.edit().putStringSet("favorites", HashSet(favorites)).apply()
        return now
    }

    fun nameOf(i: Int): String = entries.getOrNull(i)?.name ?: ""
    fun categoryOf(i: Int): String = entries.getOrNull(i)?.category ?: ""

    fun read(i: Int): String? = runCatching {
        val e = entries[i]
        val f = e.file
        val stream = if (f != null) f.inputStream() else context.assets.open(e.asset!!)
        stream.bufferedReader(Charsets.ISO_8859_1).use { it.readText() }
    }.getOrNull()

    @Synchronized fun next(): Int {
        val n = entries.size
        if (n == 0) return -1
        if (current >= 0) history.addLast(current)
        if (history.size > 200) history.removeFirst()
        current = if (shuffle) fromBag(n) else (current + 1) % n
        return current
    }

    private fun fromBag(n: Int): Int {
        if (n == 1) return 0
        if (bag.isEmpty() || bagFor != n) {
            val order = (0 until n).shuffled(Random)
            bag.clear(); bag.addAll(order); bagFor = n
            // Al empezar una vuelta nueva, que no repita el que acaba de sonar.
            if (bag.first() == current) bag.addLast(bag.removeFirst())
        }
        return bag.removeFirst()
    }

    @Synchronized fun previous(): Int {
        val n = entries.size
        if (n == 0) return -1
        current = history.removeLastOrNull()?.takeIf { it < n } ?: ((current - 1 + n) % n)
        return current
    }

    @Synchronized fun select(i: Int): Int {
        if (i !in entries.indices) return current
        if (current >= 0) history.addLast(current)
        current = i
        return current
    }

    // ---------- Importar desde el celular ----------
    class ImportResult(val presets: Int, val textures: Int)

    /** Importa un .zip con presets .milk y/o texturas (jpg, png, tga, bmp, dds). */
    fun importZip(uri: Uri): ImportResult {
        var p = 0
        var t = 0
        importDir.mkdirs()
        val texDir = File(context.filesDir, "textures").apply { mkdirs() }
        context.contentResolver.openInputStream(uri)?.use { raw ->
            ZipInputStream(raw.buffered()).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.isDirectory) continue
                    val base = e.name.replace('\\', '/').substringAfterLast('/')
                    if (base.isEmpty() || base.startsWith(".")) continue
                    if (base.endsWith(".milk", true)) {
                        File(importDir, base).outputStream().use { zip.copyTo(it) }; p++
                    } else if (TEX_EXT.containsMatchIn(base)) {
                        File(texDir, base).outputStream().use { zip.copyTo(it) }; t++
                    }
                }
            }
        }
        return ImportResult(p, t)
    }

    /** Importa una carpeta del celular (con subcarpetas). */
    fun importFolder(tree: Uri): ImportResult {
        var p = 0
        var t = 0
        importDir.mkdirs()
        val texDir = File(context.filesDir, "textures").apply { mkdirs() }
        fun walk(d: DocumentFile, depth: Int) {
            if (depth > 6) return
            for (f in d.listFiles()) {
                if (f.isDirectory) { walk(f, depth + 1); continue }
                val name = f.name ?: continue
                val target: File = if (name.endsWith(".milk", true)) {
                    p++; File(importDir, name)
                } else if (TEX_EXT.containsMatchIn(name)) {
                    t++; File(texDir, name)
                } else continue
                runCatching {
                    context.contentResolver.openInputStream(f.uri)?.use { i -> target.outputStream().use { i.copyTo(it) } }
                }
            }
        }
        DocumentFile.fromTreeUri(context, tree)?.let { walk(it, 0) }
        return ImportResult(p, t)
    }

    companion object {
        const val MINE = "Selección"
        private val TEX_EXT = Regex("\\.(jpg|jpeg|png|tga|bmp|dds)$", RegexOption.IGNORE_CASE)
        private val NON_ALNUM = Regex("[^a-z0-9]")
        fun norm(n: String) = n.lowercase().replace(NON_ALNUM, "")

        /** Copia las texturas incluidas en el APK a almacenamiento interno (una vez) y devuelve la carpeta. */
        fun ensureTextures(context: Context): String {
            val dir = File(context.filesDir, "textures")
            if (!dir.exists()) dir.mkdirs()
            for (folder in listOf("textures", "miwinamp_textures")) {
                val names = runCatching { context.assets.list(folder) }.getOrNull().orEmpty()
                for (n in names) {
                    val out = File(dir, n)
                    if (out.exists() && out.length() > 0) continue
                    runCatching {
                        context.assets.open("$folder/$n").use { input -> out.outputStream().use { input.copyTo(it) } }
                    }
                }
            }
            return dir.absolutePath
        }
    }
}
