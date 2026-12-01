package mx.isma.winampbolsillo

import android.content.Context

/** Canciones que no se pudieron abrir (se muestran marcadas en la lista). */
object FailedTracks {
    private const val KEY = "failedTracks"
    @Volatile private var cache: MutableSet<String>? = null

    private fun set(c: Context): MutableSet<String> =
        cache ?: c.getSharedPreferences("winamp", Context.MODE_PRIVATE).getStringSet(KEY, emptySet())!!.toMutableSet().also { cache = it }

    fun has(c: Context, uri: String) = uri in set(c)
    fun add(c: Context, uri: String) { val s = set(c); if (s.add(uri)) save(c, s) }
    fun remove(c: Context, uri: String) { val s = set(c); if (s.remove(uri)) save(c, s) }
    fun count(c: Context) = set(c).size
    fun all(c: Context): Set<String> = set(c).toSet()
    fun clear(c: Context) { val s = set(c); s.clear(); save(c, s) }
    private fun save(c: Context, s: Set<String>) =
        c.getSharedPreferences("winamp", Context.MODE_PRIVATE).edit().putStringSet(KEY, s.toSet()).apply()
}
