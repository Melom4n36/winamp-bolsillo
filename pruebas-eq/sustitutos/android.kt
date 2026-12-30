// SUSTITUTO de Context/SharedPreferences (en memoria), solo para guardar y leer ajustes.
package android.content

class SharedPreferences(val mapa: HashMap<String, Any> = HashMap()) {
    fun getBoolean(k: String, d: Boolean) = mapa[k] as? Boolean ?: d
    fun getFloat(k: String, d: Float) = mapa[k] as? Float ?: d
    fun getString(k: String, d: String?) = mapa[k] as? String ?: d
    fun edit() = Editor(mapa)
    class Editor(private val m: HashMap<String, Any>) {
        fun putBoolean(k: String, v: Boolean) = apply { m[k] = v }
        fun putFloat(k: String, v: Float) = apply { m[k] = v }
        fun putString(k: String, v: String) = apply { m[k] = v }
        fun apply() {}
    }
}
class Context {
    val prefs = SharedPreferences()
    fun getSharedPreferences(n: String, m: Int) = prefs
    companion object { const val MODE_PRIVATE = 0 }
}
