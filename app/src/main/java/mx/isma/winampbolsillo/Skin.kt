package mx.isma.winampbolsillo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Un skin clásico de Winamp 2 (.wsz = un .zip con imágenes BMP).
 * Si al skin le falta alguna imagen, se toma la del skin base de Winamp (assets/skins/base.wsz).
 */
class Skin private constructor(
    val name: String,
    private val bitmaps: Map<String, Bitmap>,
    private val fallback: Skin?,
    val visColors: IntArray,
    val pl: PlColors,
) {
    /** Colores de la lista de reproducción (pledit.txt). */
    data class PlColors(val normal: Int, val current: Int, val normalBg: Int, val selectedBg: Int)

    fun bmp(file: String): Bitmap? = bitmaps[file] ?: fallback?.bmp(file)
    fun has(file: String): Boolean = bitmaps.containsKey(file)

    companion object {
        private var base: Skin? = null

        fun base(context: Context): Skin = base ?: context.assets.open("skins/base.wsz").use {
            read("Base", it, null)
        }.also { base = it }

        fun fromFile(context: Context, f: File): Skin? = runCatching {
            f.inputStream().use { read(f.nameWithoutExtension.replace('_', ' '), it, base(context)) }
        }.getOrNull()

        private fun read(name: String, input: InputStream, fallback: Skin?): Skin {
            val bitmaps = HashMap<String, Bitmap>()
            var visTxt: String? = null
            var plTxt: String? = null
            val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888; inScaled = false }
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val e = runCatching { zip.nextEntry }.getOrNull() ?: break
                    if (e.isDirectory) continue
                    val base = e.name.replace('\\', '/').substringAfterLast('/').lowercase()
                    if (base.isEmpty()) continue
                    when {
                        base.endsWith(".bmp") || base.endsWith(".png") -> {
                            val key = base.substringBeforeLast('.') + ".bmp"
                            if (key !in bitmaps) {
                                val bytes = zip.readBytes()
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.let { bitmaps[key] = it }
                            }
                        }
                        base == "viscolor.txt" -> visTxt = zip.readBytes().toString(Charsets.ISO_8859_1)
                        base == "pledit.txt" -> plTxt = zip.readBytes().toString(Charsets.ISO_8859_1)
                    }
                }
            }
            val colors = parseVisColors(visTxt) ?: fallback?.visColors ?: IntArray(24) { Color.GREEN }
            val def = fallback?.pl ?: PlColors(Color.GREEN, Color.WHITE, Color.BLACK, Color.rgb(0, 0, 198))
            return Skin(name, bitmaps, fallback, colors, parsePl(plTxt, def))
        }

        private fun parsePl(txt: String?, def: PlColors): PlColors {
            if (txt == null) return def
            val map = HashMap<String, Int>()
            for (line in txt.lineSequence()) {
                val k = line.substringBefore('=').trim().lowercase()
                val v = line.substringAfter('=', "").trim().removePrefix("#")
                if (v.length >= 6) runCatching { map[k] = Color.parseColor("#" + v.take(6)) }
            }
            return PlColors(
                map["normal"] ?: def.normal, map["current"] ?: def.current,
                map["normalbg"] ?: def.normalBg, map["selectedbg"] ?: def.selectedBg,
            )
        }

        private fun parseVisColors(txt: String?): IntArray? {
            if (txt == null) return null
            val out = ArrayList<Int>()
            val num = Regex("\\d+")
            for (line in txt.lineSequence()) {
                val n = num.findAll(line).take(3).map { it.value.toInt().coerceIn(0, 255) }.toList()
                if (n.size == 3) out.add(Color.rgb(n[0], n[1], n[2]))
                if (out.size == 24) break
            }
            if (out.size < 18) return null
            while (out.size < 24) out.add(out.last())
            return out.toIntArray()
        }

        // ---------- Biblioteca de skins guardados en el celular ----------
        fun dir(context: Context) = File(context.filesDir, "skins").apply { mkdirs() }

        fun installed(context: Context): List<File> {
            installBundled(context)
            return dir(context).listFiles { f -> f.name.endsWith(".wsz", true) }.orEmpty()
                .sortedBy { it.name.lowercase() }
        }

        /** Copia los skins que vienen dentro del APK (assets/skins_bundled) la primera vez. */
        fun installBundled(context: Context) {
            val prefs = context.getSharedPreferences("winamp", Context.MODE_PRIVATE)
            val version = androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(
                context.packageManager.getPackageInfo(context.packageName, 0)
            )
            if (prefs.getLong("bundledSkinsVersion", -1) == version) return
            val d = dir(context)
            for (n in runCatching { context.assets.list("skins_bundled") }.getOrNull().orEmpty()) {
                if (!n.endsWith(".wsz", true)) continue
                val out = File(d, n)
                if (out.exists()) continue
                runCatching { context.assets.open("skins_bundled/$n").use { i -> out.outputStream().use { i.copyTo(it) } } }
            }
            prefs.edit().putLong("bundledSkinsVersion", version).apply()
        }
    }
}
