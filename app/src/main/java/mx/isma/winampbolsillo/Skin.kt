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
 *
 * Capa HD opcional: la carpeta `kosmofonic-hd/` dentro del .wsz trae las mismas imágenes a 4x
 * (PNG) y, si existe, `overlay.png` (detalles que se dibujan al final, como reflejos de vidrio).
 * Winamp de escritorio la ignora; Kosmofonic la usa si está completa la ventana principal.
 */
class Skin private constructor(
    val name: String,
    private val bitmaps: Map<String, Bitmap>,
    private val hd: Map<String, Bitmap>,
    private val fallback: Skin?,
    val visColors: IntArray,
    val pl: PlColors,
) {
    /** Colores de la lista de reproducción (pledit.txt). */
    data class PlColors(val normal: Int, val current: Int, val normalBg: Int, val selectedBg: Int)

    /** Una imagen y su escala: 1 = original de 1999, 4 = capa HD. */
    class Src(val bmp: Bitmap, val f: Int)

    /** 4 si el skin trae capa HD de la ventana principal; 1 si no. */
    val scale: Int = if (hd.containsKey("main.bmp")) HD_SCALE else 1
    /** 4 si el skin trae capa HD del ecualizador; 1 si no. */
    val eqScale: Int = if (hd.containsKey("eqmain.bmp")) HD_SCALE else 1
    val overlay: Bitmap? get() = hd["overlay.bmp"]

    fun bmp(file: String): Bitmap? = bitmaps[file] ?: fallback?.bmp(file)
    fun has(file: String): Boolean = bitmaps.containsKey(file)

    /** La mejor versión disponible para dibujar a escala k: la HD si existe; si no, la original. */
    fun src(file: String, k: Int): Src? {
        if (k > 1) hd[file]?.let { return Src(it, HD_SCALE) }
        return bmp(file)?.let { Src(it, 1) }
    }

    companion object {
        const val HD_SCALE = 4
        private var base: Skin? = null

        fun base(context: Context): Skin = base ?: context.assets.open("skins/base.wsz").use {
            read("Base", it, null)
        }.also { base = it }

        fun fromFile(context: Context, f: File): Skin? = runCatching {
            f.inputStream().use { read(f.nameWithoutExtension.replace('_', ' '), it, base(context)) }
        }.getOrNull()

        private fun read(name: String, input: InputStream, fallback: Skin?): Skin {
            val bitmaps = HashMap<String, Bitmap>()
            val hd = HashMap<String, Bitmap>()
            var visTxt: String? = null
            var plTxt: String? = null
            val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888; inScaled = false }
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val e = runCatching { zip.nextEntry }.getOrNull() ?: break
                    if (e.isDirectory) continue
                    val path = e.name.replace('\\', '/').lowercase()
                    val base = path.substringAfterLast('/')
                    if (base.isEmpty()) continue
                    val target = if (path.contains("kosmofonic-hd/")) hd else bitmaps
                    when {
                        base.endsWith(".bmp") || base.endsWith(".png") || base.endsWith(".webp") -> {
                            val key = base.substringBeforeLast('.') + ".bmp"
                            if (key !in target) {
                                val bytes = zip.readBytes()
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.let { target[key] = it }
                            }
                        }
                        base == "viscolor.txt" -> visTxt = zip.readBytes().toString(Charsets.ISO_8859_1)
                        base == "pledit.txt" -> plTxt = zip.readBytes().toString(Charsets.ISO_8859_1)
                    }
                }
            }
            val colors = parseVisColors(visTxt) ?: fallback?.visColors ?: IntArray(24) { Color.GREEN }
            val def = fallback?.pl ?: PlColors(Color.GREEN, Color.WHITE, Color.BLACK, Color.rgb(0, 0, 198))
            return Skin(name, bitmaps, hd, fallback, colors, parsePl(plTxt, def))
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
            // Se retiran del selector Diablo II y Doom, conservando cualquier copia ya instalada en el dispositivo.
            return dir(context).listFiles { f -> f.name.endsWith(".wsz", true) && !retirada(f.name) }.orEmpty()
                .sortedBy { it.name.lowercase() }
        }

        // Skins retiradas de la colección: ya no se empaquetan ni aparecen en el selector. Una copia que el usuario
        // ya tuviera instalada NO se borra (installBundled nunca borra); solo deja de ofrecerse.
        private val RETIRADAS = setOf("diablo_ii.wsz", "doom_ii_amp_update.wsz")
        fun retirada(nombre: String) = nombre.lowercase(java.util.Locale.ROOT) in RETIRADAS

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
                // Si el skin incluido cambió (p. ej. una versión con botones claros y HD), se reemplaza.
                val size = runCatching { context.assets.openFd("skins_bundled/$n").use { it.length } }
                    .getOrElse { runCatching { context.assets.open("skins_bundled/$n").use { it.available().toLong() } }.getOrDefault(-1L) }
                if (out.exists() && out.length() == size) continue
                runCatching { context.assets.open("skins_bundled/$n").use { i -> out.outputStream().use { i.copyTo(it) } } }
            }
            prefs.edit().putLong("bundledSkinsVersion", version).apply()
        }
    }
}
