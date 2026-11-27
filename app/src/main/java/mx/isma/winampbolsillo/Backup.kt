package mx.isma.winampbolsillo

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Respaldo de Kosmofonic en un solo .zip: ajustes (favoritos, ecualizador, skin, calidad…),
 * listas guardadas, la lista en curso, skins importados y presets importados.
 * Sirve para cambiar de celular o pasar a una versión con otro identificador.
 */
object Backup {
    private const val PREFS = "winamp"
    private val DIRS = listOf("playlists", "skins", "miwinamp", "textures")

    class Result(val files: Int, val prefs: Int)

    fun export(context: Context, dest: Uri): Result {
        var files = 0
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all
        val json = JSONObject()
        for ((k, v) in p) {
            val o = JSONObject()
            when (v) {
                is Boolean -> o.put("t", "b").put("v", v)
                is Int -> o.put("t", "i").put("v", v)
                is Long -> o.put("t", "l").put("v", v)
                is Float -> o.put("t", "f").put("v", v.toDouble())
                is String -> o.put("t", "s").put("v", v)
                is Set<*> -> o.put("t", "set").put("v", JSONArray(v.map { it.toString() }))
                else -> continue
            }
            json.put(k, o)
        }
        context.contentResolver.openOutputStream(dest)?.use { raw ->
            ZipOutputStream(raw.buffered()).use { zip ->
                zip.putNextEntry(ZipEntry("ajustes.json"))
                zip.write(JSONObject().put("app", "Kosmofonic").put("version", 1).put("prefs", json).toString(1).toByteArray())
                zip.closeEntry()
                for (d in DIRS) {
                    File(context.filesDir, d).listFiles()?.filter { it.isFile }?.forEach { f ->
                        zip.putNextEntry(ZipEntry("$d/${f.name}"))
                        f.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                        files++
                    }
                }
            }
        } ?: error("No pude escribir el respaldo")
        return Result(files, json.length())
    }

    fun restore(context: Context, src: Uri): Result {
        var files = 0
        var prefs = 0
        context.contentResolver.openInputStream(src)?.use { raw ->
            ZipInputStream(raw.buffered()).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.isDirectory) continue
                    val name = e.name.replace('\\', '/')
                    if (name == "ajustes.json") {
                        val root = JSONObject(zip.readBytes().toString(Charsets.UTF_8))
                        val pj = root.getJSONObject("prefs")
                        val ed = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                        for (k in pj.keys()) {
                            val o = pj.getJSONObject(k)
                            when (o.getString("t")) {
                                "b" -> ed.putBoolean(k, o.getBoolean("v"))
                                "i" -> ed.putInt(k, o.getInt("v"))
                                "l" -> ed.putLong(k, o.getLong("v"))
                                "f" -> ed.putFloat(k, o.getDouble("v").toFloat())
                                "s" -> ed.putString(k, o.getString("v"))
                                "set" -> { val a = o.getJSONArray("v"); ed.putStringSet(k, (0 until a.length()).map { a.getString(it) }.toSet()) }
                            }
                            prefs++
                        }
                        // Que los skins incluidos se vuelvan a copiar en esta instalación
                        ed.remove("bundledSkinsVersion")
                        ed.commit()
                    } else {
                        val dir = name.substringBefore('/')
                        val file = name.substringAfterLast('/')
                        if (dir !in DIRS || file.isEmpty() || file.startsWith("..")) continue
                        val out = File(File(context.filesDir, dir).apply { mkdirs() }, file)
                        out.outputStream().use { zip.copyTo(it) }
                        files++
                    }
                }
            }
        } ?: error("No pude leer el respaldo")
        return Result(files, prefs)
    }

    class Reconnect(val fixed: Int, val missing: Int)

    /**
     * Vuelve a enlazar las canciones de las listas guardadas buscando, dentro de la carpeta
     * que elija el usuario, archivos con el mismo nombre. Necesario cuando el permiso para leer
     * cada canción pertenecía a otra instalación.
     */
    fun reconnect(context: Context, tree: Uri): Reconnect {
        val byName = HashMap<String, String>()
        fun walk(d: DocumentFile, depth: Int) {
            if (depth > 8) return
            for (f in d.listFiles()) {
                if (f.isDirectory) walk(f, depth + 1)
                else f.name?.let { byName.putIfAbsent(it.lowercase(), f.uri.toString()) }
            }
        }
        DocumentFile.fromTreeUri(context, tree)?.let { walk(it, 0) }

        var fixed = 0
        var missing = 0
        val dir = File(context.filesDir, "playlists")
        for (f in dir.listFiles { x -> x.name.endsWith(".json") }.orEmpty()) {
            val o = runCatching { JSONObject(f.readText()) }.getOrNull() ?: continue
            val a = o.optJSONArray("uris") ?: continue
            val out = JSONArray()
            for (i in 0 until a.length()) {
                val u = a.getString(i)
                if (canRead(context, u)) { out.put(u); continue }
                val name = fileNameOf(u)
                val found = name?.let { byName[it.lowercase()] }
                if (found != null) { out.put(found); fixed++ } else { out.put(u); missing++ }
            }
            o.put("uris", out)
            f.writeText(o.toString())
        }
        return Reconnect(fixed, missing)
    }

    private fun canRead(context: Context, uri: String): Boolean = runCatching {
        context.contentResolver.openFileDescriptor(Uri.parse(uri), "r")?.use { true } ?: false
    }.getOrDefault(false)

    /** Nombre del archivo a partir de una ruta de documento (p. ej. ".../primary%3ADownload%2Fcancion.mp3"). */
    private fun fileNameOf(uri: String): String? {
        val seg = Uri.parse(uri).lastPathSegment ?: return null
        return Uri.decode(seg).substringAfterLast('/').substringAfterLast(':').ifEmpty { null }
    }
}
