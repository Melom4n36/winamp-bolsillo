package mx.isma.winampbolsillo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.core.content.edit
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
    /** Nulo para skins importadas, renombradas o editadas. */
    internal var ajusteVisual: AjusteSkin.Tipo? = null
        private set
    /** Ayudas visuales de Kosmofonic; nulo en las skins que no las necesitan y en importadas o editadas. */
    internal var ayuda: AyudaControles.Ayuda? = null
        private set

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
            // Solo se calcula para los nombres candidatos; no se carga el ZIP completo en memoria.
            val firma = if (AjusteSkin.candidato(f.name) || AyudaControles.candidato(f.name)) {
                val digest = java.security.MessageDigest.getInstance("SHA-256")
                f.inputStream().use { input ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        digest.update(buffer, 0, n)
                    }
                }
                digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
            } else null
            f.inputStream().use { read(f.nameWithoutExtension.replace('_', ' '), it, base(context)) }
                .also { skin ->
                    skin.ajusteVisual = firma?.let { AjusteSkin.identificar(f.name, it) }
                    skin.ayuda = firma?.let { AyudaControles.identificar(f.name, it) }
                }
        }.getOrNull()

        private fun read(name: String, input: InputStream, fallback: Skin?): Skin {
            val bitmaps = HashMap<String, Bitmap>()
            val hd = HashMap<String, Bitmap>()
            var visTxt: String? = null
            var plTxt: String? = null
            val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888; inScaled = false }
            ZipInputStream(input.buffered()).use { zip ->
                var cuenta = 0
                while (true) {
                    val e = runCatching { zip.nextEntry }.getOrNull() ?: break
                    if (LimitesZip.demasiadasEntradas(++cuenta)) break   // SEG-05: corta un ZIP con demasiadas entradas
                    if (e.isDirectory) continue
                    val path = e.name.replace('\\', '/').lowercase()
                    val base = path.substringAfterLast('/')
                    if (base.isEmpty()) continue
                    val target = if (path.contains("kosmofonic-hd/")) hd else bitmaps
                    // SEG-05: lectura acotada por entrada; una entrada enorme (ZIP bomba) se omite y la skin cae al respaldo.
                    when {
                        base.endsWith(".bmp") || base.endsWith(".png") || base.endsWith(".webp") -> {
                            val key = base.substringBeforeLast('.') + ".bmp"
                            if (key !in target) {
                                val bytes = LimitesZip.leerEntrada(zip) ?: continue
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.let { target[key] = it }
                            }
                        }
                        base == "viscolor.txt" -> visTxt = (LimitesZip.leerEntrada(zip) ?: continue).toString(Charsets.ISO_8859_1)
                        base == "pledit.txt" -> plTxt = (LimitesZip.leerEntrada(zip) ?: continue).toString(Charsets.ISO_8859_1)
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
            // Solo .wsz; se retiran del selector Diablo II y Doom, conservando cualquier copia ya instalada. Los
            // temporales (.wsz.tmp) de un reemplazo interrumpido nunca se listan como skins.
            return dir(context).listFiles { f ->
                f.name.endsWith(".wsz", true) && SkinRetiro.visibleEnSelector(f.name)
            }.orEmpty().sortedBy { it.name.lowercase() }
        }

        // Skins retiradas de la colección (ver SkinRetiro, lógica pura y probada): ya no se empaquetan ni aparecen en
        // el selector, y no se aplican solas. Una copia que el usuario ya tuviera instalada NO se borra.
        fun retirada(nombre: String) = SkinRetiro.retirada(nombre)

        /**
         * Copia/actualiza los skins empaquetados (assets/skins_bundled). Decide por **firma de contenido** (SHA-256,
         * ver [InstalacionSkins]): instala los nuevos, actualiza los que el usuario no tocó (coinciden con ALGUNA
         * versión empaquetada anterior conocida —de prefs y/o del manifiesto baseline, que admite varias por skin— p.
         * ej. EXP 60 y 0ec0b62) y **CONSERVA** los que el usuario modificó. Las skins importadas tienen otro nombre,
         * así que este flujo no las toca ni las borra.
         *
         * Reemplazo **recuperable** (ver [Reemplazo]): escribe un temporal con fsync y lo renombra sobre el destino
         * con `Os.rename` (= rename(2), reemplazo atómico en el mismo sistema de archivos). El original nunca se
         * pierde ni queda parcial; ante fallo de escritura o de reemplazo, el destino queda intacto. Al arrancar se
         * limpian temporales huérfanos de un reemplazo interrumpido.
         *
         * Casos que NO marcan la versión como procesada (se reintenta en el próximo arranque): no se pudo leer un
         * asset; un archivo instalado existe pero NO se pudo leer (se conserva, no se trata como inexistente ni se
         * reemplaza); una copia falló. Un CONSERVAR_USUARIO NO es fallo y NO registra firma (no se marca como
         * actualizado), pero tampoco bloquea la versión.
         */
        fun installBundled(context: Context) {
            val prefs = context.getSharedPreferences("winamp", Context.MODE_PRIVATE)
            val d = dir(context)
            recuperarPendientes(d)     // antes de la compuerta de versión: limpiar reemplazos interrumpidos
            val version = androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(
                context.packageManager.getPackageInfo(context.packageName, 0)
            )
            if (prefs.getLong("bundledSkinsVersion", -1) == version) return
            val baseline = InstalacionSkins.parseBaseline(
                runCatching { context.assets.open("skins_bundled_baseline.txt").use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
            )
            var todoOk = true
            for (n in runCatching { context.assets.list("skins_bundled") }.getOrNull().orEmpty()) {
                if (!n.endsWith(".wsz", true)) continue
                val assetBytes = runCatching { context.assets.open("skins_bundled/$n").use { it.readBytes() } }.getOrNull()
                if (assetBytes == null) { todoOk = false; continue }   // no se pudo leer el asset → reintentar luego
                val firmaAsset = InstalacionSkins.firma(assetBytes)
                val out = File(d, n)
                val existe = out.exists()
                val firmaDisp = if (existe) runCatching { InstalacionSkins.firma(out.readBytes()) }.getOrNull() else null
                if (existe && firmaDisp == null) {   // existe pero ilegible: conservar, NO reemplazar, reintentar
                    todoOk = false
                    continue
                }
                // Todas las versiones empaquetadas anteriores conocidas (registro propio + baseline con varias firmas).
                val anteriores = buildSet {
                    prefs.getString("skinFirma/$n", null)?.let { add(it) }
                    baseline[n]?.let { addAll(it) }
                }
                val accion = InstalacionSkins.decidir(firmaAsset, firmaDisp, anteriores)
                val copiaOk = if (accion == InstalacionSkins.Accion.COPIAR) instalarArchivo(assetBytes, out, d) else true
                val r = InstalacionSkins.resultado(accion, firmaAsset, copiaOk)
                r.registrar?.let { firma -> prefs.edit { putString("skinFirma/$n", firma) } }
                if (r.fallo) todoOk = false
            }
            // Solo marcar la versión como procesada si no hubo fallos (para reintentar lo que quedó pendiente).
            if (todoOk) prefs.edit { putLong("bundledSkinsVersion", version) }
        }

        /**
         * Instala [bytes] en [destino] preservando el original: escribe un temporal con fsync y lo renombra sobre el
         * destino con `Os.rename` (rename(2), reemplazo atómico en el mismo FS). Devuelve si el contenido nuevo quedó.
         */
        private fun instalarArchivo(bytes: ByteArray, destino: File, dir: File): Boolean {
            val tmp = File(dir, destino.name + ".tmp")
            return Reemplazo.reemplazar(
                escribirTemporal = {
                    runCatching {
                        java.io.FileOutputStream(tmp).use { o -> o.write(bytes); o.flush(); o.fd.sync() }
                    }.isSuccess
                },
                renombrarAtomico = {
                    runCatching { android.system.Os.rename(tmp.absolutePath, destino.absolutePath) }.isSuccess
                },
                limpiarTemporal = { runCatching { tmp.delete() } }
            )
        }

        /** Limpia temporales huérfanos de un reemplazo interrumpido. El original no se toca antes del rename atómico. */
        private fun recuperarPendientes(dir: File) {
            Reemplazo.recuperar(
                temporalesHuerfanos = {
                    dir.listFiles { f -> f.isFile && f.name.endsWith(".wsz.tmp") }?.map { it.absolutePath } ?: emptyList()
                },
                borrar = { runCatching { File(it).delete() } }
            )
        }
    }
}
