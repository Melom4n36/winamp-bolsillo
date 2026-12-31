// SUSTITUTOS mínimos de Context, View y MotionEvent para ejecutar las ventanas fuera de Android.
package android.content

import java.io.File
import java.io.InputStream

class SharedPreferences(val mapa: HashMap<String, Any> = HashMap()) {
    fun getBoolean(k: String, d: Boolean) = mapa[k] as? Boolean ?: d
    fun getFloat(k: String, d: Float) = mapa[k] as? Float ?: d
    fun getLong(k: String, d: Long) = mapa[k] as? Long ?: d
    fun getString(k: String, d: String?) = mapa[k] as? String ?: d
    fun edit() = Editor(mapa)
    class Editor(private val m: HashMap<String, Any>) {
        fun putBoolean(k: String, v: Boolean) = apply { m[k] = v }
        fun putFloat(k: String, v: Float) = apply { m[k] = v }
        fun putLong(k: String, v: Long) = apply { m[k] = v }
        fun putString(k: String, v: String) = apply { m[k] = v }
        fun apply() {}
    }
}

class AssetManager(private val raiz: File) {
    fun open(p: String): InputStream = File(raiz, p).inputStream()
    fun list(p: String): Array<String>? = File(raiz, p).list()
}

class Context(assetsDir: File = File("."), val filesDir: File = File(".")) {
    val assets = AssetManager(assetsDir)
    private val prefs = SharedPreferences()
    fun getSharedPreferences(n: String, m: Int) = prefs
    val packageManager = android.content.pm.PackageManager()
    val packageName = "render"
    companion object { const val MODE_PRIVATE = 0 }
}
