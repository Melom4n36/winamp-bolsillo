package android.os

class Bundle {
    private val v = HashMap<String, String>()
    fun putString(k: String, s: String?) { if (s != null) v[k] = s }
    fun getString(k: String): String? = v[k]
}
