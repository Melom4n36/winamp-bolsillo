package mx.isma.winampbolsillo

import android.content.Context
import java.io.File
import kotlin.random.Random

/**
 * Los ~9,800 presets .milk de "Cream of the Crop" viajan dentro del APK (assets/presets).
 * La lista se genera al compilar (assets/presets_index.txt) para no recorrer carpetas al abrir.
 */
class PresetLibrary(private val context: Context) {

    val paths: List<String> = runCatching {
        context.assets.open("presets_index.txt").bufferedReader().readLines().filter { it.endsWith(".milk") }
    }.getOrDefault(emptyList())

    private val history = ArrayDeque<Int>()
    var current: Int = -1
        private set
    var shuffle = true

    val size get() = paths.size

    fun nameOf(i: Int): String =
        paths.getOrNull(i)?.substringAfterLast('/')?.removeSuffix(".milk") ?: ""

    fun categoryOf(i: Int): String =
        paths.getOrNull(i)?.removePrefix("presets/")?.substringBefore('/') ?: ""

    fun read(i: Int): String? = runCatching {
        context.assets.open(paths[i]).bufferedReader(Charsets.ISO_8859_1).readText()
    }.getOrNull()

    @Synchronized fun next(): Int {
        if (paths.isEmpty()) return -1
        if (current >= 0) history.addLast(current)
        if (history.size > 200) history.removeFirst()
        current = if (shuffle) Random.nextInt(paths.size) else (current + 1) % paths.size
        return current
    }

    @Synchronized fun previous(): Int {
        if (paths.isEmpty()) return -1
        current = history.removeLastOrNull() ?: ((current - 1 + paths.size) % paths.size)
        return current
    }

    @Synchronized fun select(i: Int): Int {
        if (i !in paths.indices) return current
        if (current >= 0) history.addLast(current)
        current = i
        return current
    }

    companion object {
        /** Copia las texturas de MilkDrop a almacenamiento interno (una sola vez) y devuelve la carpeta. */
        fun ensureTextures(context: Context): String {
            val dir = File(context.filesDir, "textures")
            val names = runCatching { context.assets.list("textures") }.getOrNull().orEmpty()
            if (!dir.exists()) dir.mkdirs()
            for (n in names) {
                val out = File(dir, n)
                if (out.exists() && out.length() > 0) continue
                runCatching {
                    context.assets.open("textures/$n").use { input -> out.outputStream().use { input.copyTo(it) } }
                }
            }
            return dir.absolutePath
        }
    }
}
