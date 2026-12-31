package androidx.core.content
inline fun android.content.SharedPreferences.edit(accion: android.content.SharedPreferences.Editor.() -> Unit) {
    edit().apply(accion).apply()
}
